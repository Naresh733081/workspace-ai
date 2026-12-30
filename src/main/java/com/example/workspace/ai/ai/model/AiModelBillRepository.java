package com.example.workspace.ai.ai.model;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowCallbackHandler;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import javax.sql.DataSource;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

@Repository
@ConditionalOnProperty(name = "app.ai.model.enabled", havingValue = "true")
public class AiModelBillRepository {
    private static final String TABLE = "works.nidhi_wms_dashboard_pr_bill";

    private static final String BASE_COLUMNS = """
            bill_no AS "billNumber",
            sap_bill_num AS "sapBillNumber",
            CONCAT_WS(' - ', exec_dept_code, exec_dept_desc) AS "executingDepartment",
            CONCAT_WS(' - ', san_dept_code, san_dept_desc) AS "sanctionDepartment",
            bill_status_desc AS "billStatus",
            NULLIF(paid_status, '') AS "paidStatus",
            gross_amount AS "grossAmount",
            total_deduction AS "totalDeduction",
            net_amount AS "netAmount",
            created_on AS "createdOn"
            """;

    /** Added to the base columns only when the user asks for them. */
    public static final Map<String, String> EXTRA_COLUMNS = Map.ofEntries(
            Map.entry("CONTRACTOR", "contractor_id AS \"contractorId\", contractor_name AS \"contractorName\""),
            Map.entry("AGREEMENT", "agg_no AS \"agreementNumber\", aggrementname_billname AS \"agreementName\", "
                    + "agreement_value AS \"agreementValue\", agg_start_date AS \"agreementStartDate\""),
            Map.entry("WORK", "as_no AS \"asNumber\", as_name AS \"asName\", as_amount AS \"asAmount\", "
                    + "tech_san_no AS \"tsNumber\", ts_workname AS \"workName\", ts_amount AS \"tsAmount\""),
            Map.entry("PAYMENT", "payment_date AS \"paymentDate\", cfms_payment_status AS \"cfmsPaymentStatus\", "
                    + "utr AS \"utr\", bill_approved_on AS \"approvedOn\""),
            Map.entry("ACCOUNT", "bill_head_of_account AS \"headOfAccount\", hoa_desc AS \"headOfAccountDescription\", "
                    + "pao AS \"pao\", pao_name AS \"paoName\""),
            Map.entry("SCHEME", "scheme AS \"scheme\", sub_scheme AS \"fundType\""),
            Map.entry("DDO", "CONCAT_WS(' - ', TRIM(bill_ddocode), bill_ddo_name) AS \"ddo\""),
            Map.entry("DISTRICT", "dist_name AS \"district\""),
            Map.entry("BILL_TYPE", "main_type_desc AS \"billType\", sub_type_desc AS \"billSubType\""),
            Map.entry("REASON", "reason AS \"reason\", blm_status_desc AS \"blmStatus\""),
            Map.entry("MEASUREMENT_BOOK", "mbook_id AS \"measurementBookId\""));

    private static final String TOTAL_COLUMNS = """
            COUNT(*) AS "billCount",
            COALESCE(SUM(gross_amount), 0) AS "grossAmount",
            COALESCE(SUM(total_deduction), 0) AS "totalDeduction",
            COALESCE(SUM(net_amount), 0) AS "netAmount",
            COUNT(*) FILTER (WHERE paid_status = 'Paid') AS "paidCount",
            COALESCE(SUM(gross_amount) FILTER (WHERE paid_status = 'Paid'), 0) AS "paidGrossAmount",
            COUNT(*) FILTER (WHERE paid_status = 'Approved Not paid') AS "unpaidCount",
            COALESCE(SUM(gross_amount) FILTER (WHERE paid_status = 'Approved Not paid'), 0) AS "unpaidGrossAmount"
            """;

    /** Names that exist in the table, keyed by the value used to filter. */
    public record Catalog(Map<Object, String> executingDepartments, Map<Object, String> sanctionDepartments,
                          Map<Object, String> districts, Map<Object, String> ddos,
                          Map<Object, String> schemes, Map<Object, String> fundTypes,
                          Map<Object, String> billTypes) { }

    public record Result(List<Map<String, Object>> rows, long total) { }

    private final NamedParameterJdbcTemplate jdbc;
    private Catalog catalog;
    private Instant catalogLoadedAt;

    public AiModelBillRepository(DataSource dataSource, AiModelProperties properties) {
        JdbcTemplate template = new JdbcTemplate(dataSource);
        template.setQueryTimeout(Math.max(1, properties.statementTimeoutMs() / 1000));
        this.jdbc = new NamedParameterJdbcTemplate(template);
    }

    public synchronized Catalog catalog() {
        if (catalog == null || catalogLoadedAt.isBefore(Instant.now().minus(Duration.ofHours(6)))) {
            catalog = new Catalog(
                    names("executing_dept_id", "exec_dept_desc"),
                    names("sanction_dept_id", "san_dept_desc"),
                    names("dist_name", "dist_name"),
                    names("bill_ddocode", "bill_ddo_name"),
                    names("TRIM(scheme)", "TRIM(scheme)"),
                    names("sub_scheme", "sub_scheme"),
                    names("main_type", "main_type_desc"));      // main_type is varchar, so it is compared as text
            catalogLoadedAt = Instant.now();
        }
        return catalog;
    }

    private Map<Object, String> names(String idColumn, String nameColumn) {
        Map<Object, String> names = new LinkedHashMap<>();
        String sql = "SELECT DISTINCT " + idColumn + ", " + nameColumn + " FROM " + TABLE
                + " WHERE " + idColumn + " IS NOT NULL AND " + nameColumn + " IS NOT NULL";
        jdbc.getJdbcTemplate().query(sql, (RowCallbackHandler) rs -> names.put(rs.getObject(1), rs.getString(2)));
        return names;
    }

    /**
     * Returns one page and the total across all pages. A count query runs only when the page cannot tell the total.
     *
     * @param lookups column name to the IDs that were resolved from the catalog
     * @param audit   receives the SQL before it runs, so that failed queries are recorded too
     */
    public Result find(BillPlan plan, Map<String, Collection<Object>> lookups, LocalDate yearStart, LocalDate today,
                       int limit, int offset, Map<String, Object> audit) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1=1");

        if (plan.status() != null) {
            where.append(switch (plan.status()) {
                case "GENERATED" -> " AND bill_status IN ('S01', 'S02', 'S03')";
                case "DRAFT" -> " AND bill_status = 'S01'";
                case "INPROCESS" -> " AND bill_status IN ('S01', 'S02')";
                case "APPROVED" -> " AND bill_status = 'S03'";
                case "PAID" -> " AND paid_status = 'Paid'";
                case "UNPAID" -> " AND paid_status = 'Approved Not paid'";
                default -> throw new AiModelException("Unsupported bill status: " + plan.status());
            });
        }

        String dateColumn = switch (Objects.requireNonNullElse(plan.dateField(), "CREATED")) {
            case "APPROVED" -> "bill_approved_on";
            case "PAYMENT" -> "payment_date";
            default -> "created_on";
        };
        LocalDate from = plan.fromDate() == null ? null : LocalDate.parse(plan.fromDate());
        LocalDate to = plan.toDate() == null ? null : LocalDate.parse(plan.toDate());

        // Only the current financial year is available, except when looking up a specific bill.
        if (plan.billNumber() == null && plan.sapBillNumber() == null) {
            if (dateColumn.equals("created_on")) {
                // The user's dates replace the defaults, so created_on is filtered once.
                if (from == null) from = yearStart;
                if (to == null) to = today;
            } else {
                where.append(" AND created_on >= :yearStart AND created_on < :tomorrow");
                params.addValue("yearStart", yearStart);
                params.addValue("tomorrow", today.plusDays(1));
            }
        }
        if (from != null) {
            where.append(" AND ").append(dateColumn).append(" >= :fromDate");
            params.addValue("fromDate", from);
        }
        if (to != null) {
            where.append(" AND ").append(dateColumn).append(" < :toDate");
            params.addValue("toDate", to.plusDays(1));
        }

        if (plan.billNumber() != null) {
            where.append(" AND bill_no = :billNumber");
            params.addValue("billNumber", plan.billNumber());
        }
        if (plan.sapBillNumber() != null) {
            where.append(" AND sap_bill_num = :sapBillNumber");
            params.addValue("sapBillNumber", plan.sapBillNumber());
        }
        if (plan.headOfAccount() != null) {
            where.append(" AND TRIM(bill_head_of_account) = :headOfAccount");
            params.addValue("headOfAccount", plan.headOfAccount());
        }
        if (plan.contractor() != null) {
            where.append(" AND contractor_id LIKE '%' || :contractor || '%'");
            params.addValue("contractor", plan.contractor());
        }
        if (plan.minAmount() != null) {
            where.append(" AND gross_amount >= :minAmount");
            params.addValue("minAmount", plan.minAmount());
        }
        if (plan.maxAmount() != null) {
            where.append(" AND gross_amount <= :maxAmount");
            params.addValue("maxAmount", plan.maxAmount());
        }
        int lookupNumber = 0;
        for (Map.Entry<String, Collection<Object>> lookup : lookups.entrySet()) {
            String parameter = "lookup" + lookupNumber++;
            where.append(" AND ").append(lookup.getKey()).append(" IN (:").append(parameter).append(")");
            params.addValue(parameter, lookup.getValue());
        }

        String direction = "ASC".equals(plan.sortDirection()) ? "ASC" : "DESC";
        String sortBy = Objects.requireNonNullElse(plan.sortBy(), "");
        String sql;
        String countSql = null;

        if ("SUMMARY".equals(plan.view())) {
            sql = "SELECT " + TOTAL_COLUMNS + " FROM " + TABLE + where;
        } else if ("GROUPED".equals(plan.view())) {
            List<String> dimensions = new ArrayList<>();
            for (String group : plan.groupBy()) {
                dimensions.add(switch (group) {
                    case "MONTH" -> "TO_CHAR(created_on, 'YYYY-MM')";
                    case "STATUS" -> "bill_status_desc";
                    case "DISTRICT" -> "dist_name";
                    case "DDO" -> "CONCAT_WS(' - ', TRIM(bill_ddocode), bill_ddo_name)";
                    case "EXECUTING_DEPARTMENT" -> "CONCAT_WS(' - ', exec_dept_code, exec_dept_desc)";
                    case "SANCTION_DEPARTMENT" -> "CONCAT_WS(' - ', san_dept_code, san_dept_desc)";
                    case "SCHEME" -> "scheme";
                    case "FUND_TYPE" -> "sub_scheme";
                    case "BILL_TYPE" -> "main_type_desc";
                    case "HEAD_OF_ACCOUNT" -> "bill_head_of_account";
                    default -> throw new AiModelException("Unsupported grouping: " + group);
                });
            }
            String category = dimensions.size() == 1 ? dimensions.get(0)
                    : "CONCAT_WS(' • ', " + String.join(", ", dimensions) + ")";
            String order = plan.groupBy().contains("MONTH") ? "1 ASC" : switch (sortBy) {
                case "GROSS_AMOUNT" -> "\"grossAmount\" " + direction;
                case "NET_AMOUNT" -> "\"netAmount\" " + direction;
                case "DEDUCTION" -> "\"totalDeduction\" " + direction;
                default -> "\"billCount\" " + direction;
            };
            // "1" also breaks ties, so rows do not move between pages.
            sql = "SELECT " + category + " AS \"category\", " + TOTAL_COLUMNS
                    + " FROM " + TABLE + where + " GROUP BY 1 ORDER BY " + order + ", 1";
            countSql = "SELECT COUNT(*) FROM (SELECT " + category + " FROM " + TABLE + where + " GROUP BY 1) grouped";
        } else {
            String orderColumn = switch (sortBy) {
                case "GROSS_AMOUNT" -> "gross_amount";
                case "NET_AMOUNT" -> "net_amount";
                case "DEDUCTION" -> "total_deduction";
                default -> "created_on";
            };
            StringBuilder columns = new StringBuilder(BASE_COLUMNS);
            plan.extraFields().forEach(field -> columns.append(", ").append(EXTRA_COLUMNS.get(field)));
            sql = "SELECT " + columns + " FROM " + TABLE + where
                    + " ORDER BY " + orderColumn + " " + direction + " NULLS LAST, bill_seq_id DESC";
            countSql = "SELECT COUNT(*) FROM " + TABLE + where;
        }

        sql += " LIMIT :limit OFFSET :offset";
        params.addValue("limit", limit);
        params.addValue("offset", offset);
        audit.put("generated_sql", sql);
        audit.put("sql_params", params.getValues());
        List<Map<String, Object>> rows = jdbc.queryForList(sql, params);

        long total;
        if (countSql == null) {
            total = rows.size();
        } else if (rows.size() < limit && (!rows.isEmpty() || offset == 0)) {
            total = offset + rows.size();           // this was the last page
        } else if (plan.topN() != null && rows.size() == limit && offset + limit == plan.topN()) {
            total = plan.topN();                    // all of the top N are now shown
        } else {
            audit.put("count_sql", countSql);
            total = Objects.requireNonNullElse(jdbc.queryForObject(countSql, params, Long.class), 0L);
        }
        return new Result(rows, plan.topN() == null ? total : Math.min(total, plan.topN()));
    }
}
