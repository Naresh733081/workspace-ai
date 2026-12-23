package com.example.workspace.ai.ai;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Repository
public class AiBillRepository {
    private static final Logger log = LoggerFactory.getLogger(AiBillRepository.class);
    private static final int MAX_PAGE_SIZE = 100;

    private final NamedParameterJdbcTemplate jdbc;

    /** A built (but not necessarily executed) SQL statement with its bind parameters. */
    public record SqlSpec(String label, String sql, Map<String, Object> params) { }

    public AiBillRepository(NamedParameterJdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    // ------------------------------------------------------------------
    // Execution (used by the real chat flow)
    // ------------------------------------------------------------------

    public List<Map<String, Object>> findDetails(AiQueryPlan plan, int page, int pageSize) {
        return run(detailsSpec(plan, page, pageSize));
    }

    public long count(AiQueryPlan plan) {
        SqlSpec spec = countSpec(plan);
        log.debug("sql label={} sql={} params={}", spec.label(), spec.sql(), spec.params());
        Long count = jdbc.queryForObject(spec.sql(), new MapSqlParameterSource(spec.params()), Long.class);
        return count == null ? 0 : count;
    }

    public List<Map<String, Object>> aggregate(AiQueryPlan plan) {
        return run(aggregateSpec(plan));
    }

    public List<Map<String, Object>> compareStatuses(AiQueryPlan plan) {
        return run(compareSpec(plan));
    }

    private List<Map<String, Object>> run(SqlSpec spec) {
        log.debug("sql label={} sql={} params={}", spec.label(), spec.sql(), spec.params());
        return jdbc.queryForList(spec.sql(), new MapSqlParameterSource(spec.params()));
    }

    // ------------------------------------------------------------------
    // SQL builders (no execution - safe for the eval harness)
    // ------------------------------------------------------------------

    public SqlSpec detailsSpec(AiQueryPlan plan, int page, int pageSize) {
        StringBuilder sql = new StringBuilder("""
                SELECT bill_seq_id AS \"billSeqId\", bill_no AS \"billNumber\", sap_bill_num AS \"sapBillNumber\",
                       concat(bill_ddocode,'-',bill_ddo_name) AS \"ddoName\", dist_name AS \"district\",
                       concat(exec_dept_code,'-',exec_dept_desc) AS \"executingDepartment\",
                       sanction_dept_id AS \"sanctionDepartmentId\", concat(san_dept_code,'-',san_dept_desc) AS \"sanctionDepartment\",
                       main_type AS \"billType\", main_type_desc AS \"billTypeDescription\",
                       bill_status AS \"billStatus\", bill_status_desc AS \"billStatusDescription\", paid_status AS \"paidStatus\",
                       gross_amount AS \"grossAmount\", total_deduction AS \"totalDeduction\", net_amount AS \"netAmount\",
                       scheme, sub_scheme AS \"fundType\", bill_approved_on AS \"approvedOn\", created_on AS \"createdOn\"
                FROM works.nidhi_wms_dashboard_pr_bill
                WHERE 1=1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, plan);
        sql.append(" ORDER BY ").append(detailOrder(plan.sort())).append(" ")
                .append(direction(plan.sort())).append(" NULLS LAST, bill_no DESC LIMIT :limit OFFSET :offset");
        params.addValue("limit", Math.min(pageSize, MAX_PAGE_SIZE));
        params.addValue("offset", page * Math.min(pageSize, MAX_PAGE_SIZE));
        return new SqlSpec("details", sql.toString(), params.getValues());
    }

    public SqlSpec countSpec(AiQueryPlan plan) {
        StringBuilder sql = new StringBuilder("SELECT COUNT(*) FROM works.nidhi_wms_dashboard_pr_bill WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, plan);
        return new SqlSpec("count", sql.toString(), params.getValues());
    }

    public SqlSpec aggregateSpec(AiQueryPlan plan) {
        GroupSql group = groupSql(plan.groupBy());
        StringBuilder sql = new StringBuilder("SELECT ");
        if (group != null) {
            sql.append(group.selectExpression()).append(" AS category, ");
        }
        sql.append("COUNT(*) AS \"billCount\", COALESCE(SUM(gross_amount), 0) AS \"grossAmount\", ")
                .append("COALESCE(SUM(total_deduction), 0) AS \"totalDeduction\", ")
                .append("COALESCE(SUM(net_amount), 0) AS \"netAmount\" ")
                .append("FROM works.nidhi_wms_dashboard_pr_bill WHERE 1=1");
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendFilters(sql, params, plan);
        if (group != null) {
            sql.append(" GROUP BY ").append(group.groupExpression())
                    .append(" ORDER BY ").append(group.monthly() ? group.groupExpression() : aggregateOrder(plan.sort()))
                    .append(" ").append(group.monthly() ? "ASC" : direction(plan.sort())).append(" NULLS LAST");
        }
        return new SqlSpec("aggregate", sql.toString(), params.getValues());
    }

    public SqlSpec compareSpec(AiQueryPlan plan) {
        StringBuilder sql = new StringBuilder("""
                SELECT CASE
                         WHEN bill_status IN ('S01','S02') THEN 'INPROCESS'
                         WHEN bill_status = 'S03' AND paid_status = 'Paid' THEN 'PAID'
                         WHEN bill_status = 'S03' AND paid_status = 'Approved Not paid' THEN 'UNPAID'
                         WHEN bill_status = 'S03' THEN 'APPROVED'
                         ELSE 'GENERATED'
                       END AS status,
                       COUNT(*) AS \"billCount\", COALESCE(SUM(gross_amount), 0) AS \"grossAmount\"
                FROM works.nidhi_wms_dashboard_pr_bill WHERE 1=1
                """);
        MapSqlParameterSource params = new MapSqlParameterSource();
        appendNonStatusFilters(sql, params, plan);
        sql.append(" GROUP BY 1 ORDER BY 1");
        return new SqlSpec("compare", sql.toString(), params.getValues());
    }

    // ------------------------------------------------------------------
    // Filters
    // ------------------------------------------------------------------

    private void appendFilters(StringBuilder sql, MapSqlParameterSource params, AiQueryPlan plan) {
        appendNonStatusFilters(sql, params, plan);
        List<String> statuses = plan.filters() == null ? List.of() : safe(plan.filters().status());
        List<String> billStatuses = new ArrayList<>();
        List<String> paidStatuses = new ArrayList<>();
        for (String status : statuses) {
            switch (status.toUpperCase()) {
                case "GENERATED" -> billStatuses.addAll(List.of("S01", "S02", "S03"));
                case "INPROCESS" -> billStatuses.addAll(List.of("S01", "S02"));
                case "APPROVED" -> billStatuses.add("S03");
                case "PAID" -> paidStatuses.add("Paid");
                case "UNPAID", "WFC", "PENDING" -> paidStatuses.add("Approved Not paid");
                default -> { }
            }
        }
        if (!billStatuses.isEmpty()) {
            sql.append(" AND bill_status IN (:billStatuses)");
            params.addValue("billStatuses", billStatuses.stream().distinct().toList());
        }
        if (!paidStatuses.isEmpty()) {
            sql.append(" AND paid_status IN (:paidStatuses)");
            params.addValue("paidStatuses", paidStatuses.stream().distinct().toList());
        }
    }

    private void appendNonStatusFilters(StringBuilder sql, MapSqlParameterSource params, AiQueryPlan plan) {
        AiQueryPlan.Filters f = plan.filters();
        if (f == null) return;
        addEquals(sql, params, "bill_no", "billNumber", value(plan.identifiers() == null ? null : plan.identifiers().billNumber()));
        addEquals(sql, params, "sap_bill_num", "sapBillNumber", value(plan.identifiers() == null ? null : plan.identifiers().sapBillNumber()));
        addLongEquals(sql, params, "bill_seq_id", "billSeqId", value(plan.identifiers() == null ? null : plan.identifiers().billSeqId()));
        addEquals(sql, params, "dist_name", "district", f.district());
        addEquals(sql, params, "bill_ddocode", "ddo", f.ddo());
        addIntegerEquals(sql, params, "executing_dept_id", "executingDepartment", f.executingDepartment());
        addIntegerEquals(sql, params, "sanction_dept_id", "sanctionDepartment", f.sanctionDepartment());
        addEquals(sql, params, "TRIM(scheme)", "scheme", f.scheme());
        addEquals(sql, params, "sub_scheme", "fundType", f.fundType());
        addEquals(sql, params, "main_type", "billType", f.billType());
        addEquals(sql, params, "TRIM(bill_head_of_account)", "hoa", f.hoa());
        addLike(sql, params, "contractor_id", "vendorCode", first(f.vendorCode(), plan.identifiers() == null ? null : plan.identifiers().vendorCode()));
        addDateRange(sql, params, "created_on", "fromDate", "toDate", f.fromDate(), f.toDate());
        addDateRange(sql, params, "payment_date", "paidFromDate", "paidToDate", f.paidFromDate(), f.paidToDate());
        addAmount(sql, params, "gross_amount", f.minAmount(), f.maxAmount());
    }

    private void addEquals(StringBuilder sql, MapSqlParameterSource params, String column, String parameter, String value) {
        if (value != null && !value.isBlank() && !"0".equals(value) && !"ALL".equalsIgnoreCase(value)) {
            sql.append(" AND ").append(column).append(" = :").append(parameter);
            params.addValue(parameter, value);
        }
    }

    private void addLike(StringBuilder sql, MapSqlParameterSource params, String column, String parameter, String value) {
        if (value != null && !value.isBlank() && !"0".equals(value) && !"ALL".equalsIgnoreCase(value)) {
            sql.append(" AND CAST(")
                    .append(column)
                    .append(" AS varchar) LIKE '%' || :")
                    .append(parameter)
                    .append(" || '%'");

            params.addValue(parameter, value);
        }
    }

    private void addIntegerEquals(StringBuilder sql, MapSqlParameterSource params, String column, String parameter, String value) {
        if (value != null && !value.isBlank() && !"0".equals(value) && !"ALL".equalsIgnoreCase(value)) {
            try {
                Integer numericValue = Integer.valueOf(value);
                sql.append(" AND ").append(column).append(" = :").append(parameter);
                params.addValue(parameter, numericValue);
            } catch (NumberFormatException ignored) {
                // Invalid identifiers are ignored by the controlled plan validator.
            }
        }
    }

    private void addLongEquals(StringBuilder sql, MapSqlParameterSource params, String column, String parameter, String value) {
        if (value != null && !value.isBlank()) {
            try {
                Long numericValue = Long.valueOf(value);
                sql.append(" AND ").append(column).append(" = :").append(parameter);
                params.addValue(parameter, numericValue);
            } catch (NumberFormatException ignored) {
                // Invalid identifiers are ignored by the controlled plan validator.
            }
        }
    }

    private void addDateRange(StringBuilder sql, MapSqlParameterSource params, String column, String fromParameter, String toParameter, String from, String to) {
        if (from != null && !from.isBlank()) {
            sql.append(" AND CAST(").append(column).append(" AS date) >= CAST(:").append(fromParameter).append(" AS date)");
            params.addValue(fromParameter, from);
        }
        if (to != null && !to.isBlank()) {
            sql.append(" AND CAST(").append(column).append(" AS date) <= CAST(:").append(toParameter).append(" AS date)");
            params.addValue(toParameter, to);
        }
    }

    private void addAmount(StringBuilder sql, MapSqlParameterSource params, String column, String min, String max) {
        if (min != null && !min.isBlank()) {
            sql.append(" AND ").append(column).append(" >= CAST(:minAmount AS numeric)");
            params.addValue("minAmount", min);
        }
        if (max != null && !max.isBlank()) {
            sql.append(" AND ").append(column).append(" <= CAST(:maxAmount AS numeric)");
            params.addValue("maxAmount", max);
        }
    }

    // ------------------------------------------------------------------
    // Grouping / ordering
    // ------------------------------------------------------------------

    private GroupSql groupSql(List<String> groups) {
        if (groups == null || groups.isEmpty()) return null;
        List<String> expressions = groups.stream().map(this::groupDimension).filter(java.util.Objects::nonNull).toList();
        if (expressions.isEmpty()) return null;
        String grouped = String.join(", ", expressions);
        String selected = expressions.size() == 1 ? expressions.get(0) : "CONCAT_WS(' • ', " + String.join(", ", expressions) + ")";
        return new GroupSql(selected, grouped, groups.stream().anyMatch("MONTH"::equalsIgnoreCase));
    }

    private String groupDimension(String group) {
        return switch (group.toUpperCase()) {
            case "MONTH" -> "TO_CHAR(created_on, 'YYYY-MM')";
            case "DISTRICT" -> "dist_name";
            case "DDO" -> "bill_ddocode";
            case "EXECUTING_DEPARTMENT" -> "exec_dept_desc";
            case "SANCTION_DEPARTMENT" -> "san_dept_desc";
            case "SCHEME" -> "scheme";
            case "FUND_TYPE" -> "sub_scheme";
            case "BILL_TYPE" -> "main_type_desc";
            case "HOA" -> "bill_head_of_account";
            case "STATUS" -> "bill_status_desc";
            default -> null;
        };
    }

    private record GroupSql(String selectExpression, String groupExpression, boolean monthly) { }

    private String detailOrder(AiQueryPlan.Sort sort) {
        return switch (sort == null || sort.field() == null ? "CREATED_ON" : sort.field().toUpperCase()) {
            case "GROSS_AMOUNT" -> "gross_amount";
            case "NET_AMOUNT" -> "net_amount";
            case "APPROVED_ON" -> "bill_approved_on";
            case "BILL_NUMBER" -> "bill_no";
            default -> "created_on";
        };
    }

    private String aggregateOrder(AiQueryPlan.Sort sort) {
        return switch (sort == null || sort.field() == null ? "COUNT" : sort.field().toUpperCase()) {
            case "GROSS_AMOUNT" -> "\"grossAmount\"";
            case "DEDUCTION" -> "\"totalDeduction\"";
            case "NET_AMOUNT" -> "\"netAmount\"";
            default -> "\"billCount\"";
        };
    }

    private String direction(AiQueryPlan.Sort sort) {
        return sort != null && "ASC".equalsIgnoreCase(sort.direction()) ? "ASC" : "DESC";
    }

    private String value(String value) { return value; }
    private String first(String first, String second) { return first != null && !first.isBlank() ? first : second; }
    private List<String> safe(List<String> values) { return values == null ? List.of() : values; }
}