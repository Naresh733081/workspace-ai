package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.NullNode;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AiAssistantService {
    private static final Logger log = LoggerFactory.getLogger(AiAssistantService.class);
    /**
     * Dedicated logger routed to its own file (see logback-spring.xml).
     */
    private static final Logger trace = LoggerFactory.getLogger("ai.trace");

    private static final int DEFAULT_PAGE_SIZE = 20;
    private static final int MAX_PAGE_SIZE = 100;
    private static final String SYSTEM_PROMPT = """
            You are a WMS Works Bills data analyst. Return JSON only; never SQL and never invented data.
            Interpret the latest question into a safe PostgreSQL query plan. Entity is always BILL.
            Intents: BILL_DETAILS, SUMMARY, AGGREGATE, COMPARE, CLARIFICATION, UNSUPPORTED.
            Filters: status (GENERATED, INPROCESS, APPROVED, PAID, UNPAID, WFC), district, ddo,
            executingDepartment, sanctionDepartment, scheme, fundType, billType, hoa, vendorCode,
            fromDate, toDate, paidFromDate, paidToDate, minAmount, maxAmount.
            GroupBy: MONTH, DISTRICT, DDO, EXECUTING_DEPARTMENT, SANCTION_DEPARTMENT, SCHEME, FUND_TYPE,
            BILL_TYPE, HOA, STATUS. Up to two groupBy dimensions are supported for combinations such as MONTH + STATUS.
            Metrics: COUNT, GROSS_AMOUNT, DEDUCTION, NET_AMOUNT.
            Response types: TEXT, SUMMARY, DETAIL, TABLE, BAR_CHART, PIE_CHART, LINE_CHART, COMPARISON, KPI.
            Use billNumber for a bill such as 2026-123. Use BILL_DETAILS for one bill or records.
            "fetch/show/list bills for a filter" means BILL_DETAILS with responseType TABLE; only use groupBy when the user explicitly says grouped, distribution, breakdown, monthly, month-wise, or by each.
            Dimension examples: "against each DDO", "DDO-wise", or "DDO code-wise" => groupBy=["DDO"];
            "department-wise" or "against each department" => groupBy=["EXECUTING_DEPARTMENT"];
            "district-wise" or "against each district" => groupBy=["DISTRICT"];
            "by bill status", "group by bill status", "distribution by status", or "status-wise" => groupBy=["STATUS"];
            "by month", "monthly", or "month-wise" => groupBy=["MONTH"];
            "monthly bills by status" => groupBy=["MONTH","STATUS"] and preserve any supplied filters;
            When a filter and grouping dimension appear together, keep the filter and group by the dimension after "by";
            for example "bills against execution department 183 by bill status" means executingDepartment="183" and groupBy=["STATUS"].
            Never use DISTRICT as a default. Match groupBy to the dimension explicitly requested.
            For a group-by question, return exactly one groupBy value and leave the corresponding filter null unless an ID/name was supplied.
            Use AGGREGATE for count/amount/group/rank/chart questions. Use COMPARE for comparisons.
            Pending, waiting for payment, approved but not paid, and WFC mean UNPAID.
            Use current financial year by default. The backend enforces dates and authorization.
            Preserve filters from previousQueryState for follow-up questions unless changed by the user.
            Ask for clarification when an identifier or requested dimension is ambiguous.
            Return this exact shape:
            {"intent":"SUMMARY","entity":"BILL","identifiers":{"billNumber":null,"sapBillNumber":null,"billSeqId":null,"vendorCode":null},"filters":{"status":[],"district":null,"ddo":null,"executingDepartment":null,"sanctionDepartment":null,"scheme":null,"fundType":null,"billType":null,"hoa":null,"vendorCode":null,"fromDate":null,"toDate":null,"paidFromDate":null,"paidToDate":null,"minAmount":null,"maxAmount":null},"metrics":["COUNT"],"groupBy":[],"sort":{"field":"COUNT","direction":"DESC"},"page":0,"pageSize":20,"responseType":"SUMMARY","needsClarification":false,"clarificationQuestion":null}
            """;

    private final OllamaClient ollamaClient;
    private final AiBillRepository billRepository;
    private final ObjectMapper objectMapper;

    public AiAssistantService(OllamaClient ollamaClient, AiBillRepository billRepository, ObjectMapper objectMapper) {
        this.ollamaClient = ollamaClient;
        this.billRepository = billRepository;
        this.objectMapper = objectMapper;
    }

    // Real chat flow
    @Transactional(readOnly = true)
    public AiResponse answer(AiChatRequest request, HttpServletRequest httpRequest) {
        String conversationId = request.conversationId() == null || request.conversationId().isBlank()
                ? UUID.randomUUID().toString() : request.conversationId();
        MDC.put("conv", conversationId);
        try {
            String previousState = request.queryState() == null ? "{}" : request.queryState();
            JsonNode rawPlan = ollamaClient.interpret(SYSTEM_PROMPT,
                    "previousQueryState=" + previousState + "\nlatestQuestion=" + request.question(), "{}");
            trace.debug("question='{}' rawPlan={}", request.question(), rawPlan);
            AiQueryPlan plan = parsePlan(rawPlan);
            trace.debug("parsedPlan={}", plan);
            List<String> warnings = new ArrayList<>();

            if (plan.needsClarification() || "CLARIFICATION".equalsIgnoreCase(plan.intent())) {
                return clarification(conversationId, plan.clarificationQuestion(), plan, warnings);
            }
            if ("UNSUPPORTED".equalsIgnoreCase(plan.intent()) || !"BILL".equalsIgnoreCase(plan.entity())) {
                return clarification(conversationId, "I can currently answer questions about current financial-year Works Bills only.", plan, warnings);
            }

            AiQueryPlan safePlan = validateAndComplete(plan, request.question(), warnings);
            trace.debug("finalPlan={} warnings={}", safePlan, warnings);
            try {
                return execute(conversationId, safePlan, warnings);
            } catch (DataAccessException ex) {
                throw new AiIntegrationException("Unable to retrieve Works Bills data", ex);
            }
        } finally {
            MDC.remove("conv");
        }
    }

    //Test flow: plan + SQL, no execution

    /**
     * Runs the same pipeline as {@link #answer} (LLM -> parse -> validate -> build SQL)
     * but never executes any SQL. Used by the evaluation harness.
     */
    public AiPlanTrace trace(String question, String previousState) {
        List<String> warnings = new ArrayList<>();
        JsonNode raw = null;
        AiQueryPlan parsed = null;
        long llmMs = 0;
        try {
            String state = previousState == null || previousState.isBlank() ? "{}" : previousState;
            long t0 = System.nanoTime();
            raw = ollamaClient.interpret(SYSTEM_PROMPT,
                    "previousQueryState=" + state + "\nlatestQuestion=" + question, "{}");
            llmMs = (System.nanoTime() - t0) / 1_000_000;
            parsed = parsePlan(raw);

            if (parsed.needsClarification() || "CLARIFICATION".equalsIgnoreCase(parsed.intent())) {
                return new AiPlanTrace("CLARIFICATION", raw, parsed, parsed, warnings, List.of(), llmMs, null);
            }
            if ("UNSUPPORTED".equalsIgnoreCase(parsed.intent()) || !"BILL".equalsIgnoreCase(parsed.entity())) {
                return new AiPlanTrace("UNSUPPORTED", raw, parsed, parsed, warnings, List.of(), llmMs, null);
            }

            AiQueryPlan safe = validateAndComplete(parsed, question, warnings);
            return new AiPlanTrace("EXECUTE", raw, parsed, safe, warnings, buildSql(safe), llmMs, null);
        } catch (Exception ex) {
            log.warn("trace failed question='{}'", question, ex);
            return new AiPlanTrace("ERROR", raw, parsed, null, warnings, List.of(), llmMs, ex.getMessage());
        }
    }

    private List<AiBillRepository.SqlSpec> buildSql(AiQueryPlan plan) {
        AiResponseType type = responseType(plan);
        if ("BILL_DETAILS".equalsIgnoreCase(plan.intent()) || type == AiResponseType.DETAIL || type == AiResponseType.TABLE) {
            return List.of(
                    billRepository.detailsSpec(plan, normalizedPage(plan.page()), normalizedPageSize(plan.pageSize())),
                    billRepository.countSpec(plan));
        }
        return List.of("COMPARE".equalsIgnoreCase(plan.intent())
                ? billRepository.compareSpec(plan)
                : billRepository.aggregateSpec(plan));
    }

    // ------------------------------------------------------------------
    // Execution
    // ------------------------------------------------------------------

    private AiResponse execute(String conversationId, AiQueryPlan plan, List<String> warnings) {
        AiResponseType type = responseType(plan);
        AiResponse.QueryMetadata metadata = new AiResponse.QueryMetadata(plan.intent(), plan.entity(), plan.filters().status(), plan.groupBy(), plan.filters().fromDate(), plan.filters().toDate());

        if ("BILL_DETAILS".equalsIgnoreCase(plan.intent()) || type == AiResponseType.DETAIL || type == AiResponseType.TABLE) {
            int page = normalizedPage(plan.page());
            int pageSize = normalizedPageSize(plan.pageSize());
            List<Map<String, Object>> rows = billRepository.findDetails(plan, page, pageSize);
            long total = billRepository.count(plan);
            return new AiResponse(conversationId, type, "Works Bills", rows.isEmpty() ? "No bills matched your query." : "Bill records retrieved from PostgreSQL.", rows, Map.of("recordCount", total), new AiResponse.Pagination(page, pageSize, total, (long) (page + 1) * pageSize < total), metadata, warnings, true);
        }

        List<Map<String, Object>> rows = "COMPARE".equalsIgnoreCase(plan.intent()) ? billRepository.compareStatuses(plan) : billRepository.aggregate(plan);
        return new AiResponse(conversationId, type, title(plan, type), rows.isEmpty() ? "No bills matched your query." : "Values are calculated from PostgreSQL Works Bills data.", rows, summarize(rows), null, metadata, warnings, true);
    }

    // ------------------------------------------------------------------
    // Plan parsing / normalising
    // ------------------------------------------------------------------

    private AiQueryPlan parsePlan(JsonNode rawPlan) {
        try {
            // Small local models sometimes emit a one-value filter as ["183"]
            // even though the contract says it is a scalar. Normalize that
            // harmless shape variation before strict DTO conversion.
            JsonNode normalized = normalizePlan(rawPlan);
            return objectMapper.treeToValue(normalized, AiQueryPlan.class);
        } catch (Exception ex) {
            throw new AiIntegrationException("Ollama returned an invalid query plan", ex);
        }
    }

    private JsonNode normalizePlan(JsonNode rawPlan) {
        if (rawPlan == null || !rawPlan.isObject()) {
            throw new AiIntegrationException("Ollama returned a non-object query plan");
        }
        ObjectNode root = (ObjectNode) rawPlan.deepCopy();
        normalizeScalarFields(root, "identifiers", List.of("billNumber", "sapBillNumber", "billSeqId", "vendorCode"));
        normalizeScalarFields(root, "filters", List.of(
                "district", "ddo", "executingDepartment", "sanctionDepartment", "scheme",
                "fundType", "billType", "hoa", "vendorCode", "fromDate", "toDate",
                "paidFromDate", "paidToDate", "minAmount", "maxAmount"));
        return root;
    }

    private void normalizeScalarFields(ObjectNode root, String objectField, List<String> fields) {
        JsonNode object = root.get(objectField);
        if (!(object instanceof ObjectNode values)) return;
        for (String field : fields) {
            JsonNode value = values.get(field);
            if (value != null && value.isArray()) {
                values.set(field, value.size() == 0 ? NullNode.getInstance() : value.get(0));
            }
        }
    }

    // ------------------------------------------------------------------
    // Rule layer (unchanged behaviour)
    // ------------------------------------------------------------------

    private AiQueryPlan validateAndComplete(AiQueryPlan input, String question, List<String> warnings) {
        LocalDate today = LocalDate.now();
        int fyStartYear = today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1;
        LocalDate fyStart = LocalDate.of(fyStartYear, 4, 1);
        AiQueryPlan.Filters f = input.filters() == null ? emptyFilters() : input.filters();
        DateRange questionMonth = resolveQuestionMonth(question, fyStartYear, today);
        String from = validDateOrNull(f.fromDate());
        String to = validDateOrNull(f.toDate());
        if (questionMonth != null) {
            from = questionMonth.from();
            to = questionMonth.to();
            warnings.add("DATE_RANGE_RESOLVED_FROM_QUESTION");
        } else {
            if (from == null || from.compareTo(fyStart.toString()) < 0 || from.compareTo(today.toString()) > 0) {
                from = fyStart.toString();
                warnings.add("FROM_DATE_RESTRICTED_TO_CURRENT_FINANCIAL_YEAR");
            }
            if (to == null || to.compareTo(fyStart.toString()) < 0 || to.compareTo(today.toString()) > 0) {
                to = today.toString();
                warnings.add("TO_DATE_RESTRICTED_TO_CURRENT_FINANCIAL_YEAR");
            }
            if (from.compareTo(to) > 0) {
                from = fyStart.toString();
                to = today.toString();
                warnings.add("INVALID_MODEL_DATE_RANGE_REPLACED_WITH_CURRENT_FINANCIAL_YEAR");
            }
        }
        List<String> effectiveStatuses = resolveStatuses(question, safeStatuses(f.status()));
        String effectiveFrom = from;
        String effectiveTo = to;
        String effectiveIntent = resolveIntent(input.intent(), question);
        AiQueryPlan.Filters safeFilters = new AiQueryPlan.Filters(effectiveStatuses,
                dimensionValue(f.district(), "DISTRICT"),
                dimensionValue(f.ddo(), "DDO"),
                dimensionValue(f.executingDepartment(), "EXECUTING_DEPARTMENT"),
                dimensionValue(f.sanctionDepartment(), "SANCTION_DEPARTMENT"),
                dimensionValue(f.scheme(), "SCHEME"),
                dimensionValue(f.fundType(), "FUND_TYPE"),
                dimensionValue(f.billType(), "BILL_TYPE"),
                dimensionValue(f.hoa(), "HOA"),
                dimensionValue(f.vendorCode(), "VENDOR_CODE"),
                effectiveFrom, effectiveTo, validDateOrNull(f.paidFromDate()), validDateOrNull(f.paidToDate()), validAmountOrNull(f.minAmount()), validAmountOrNull(f.maxAmount()));
        int pageSize = normalizedPageSize(input.pageSize());
        if (input.pageSize() != null && input.pageSize() > MAX_PAGE_SIZE) warnings.add("PAGE_SIZE_REDUCED_TO_100");
        List<String> effectiveGroupBy = resolveGroupBy(question, safeGroups(input.groupBy()));
        String responseType = resolveResponseType(input.responseType(), question, effectiveGroupBy);
        if ("BILL_DETAILS".equals(effectiveIntent)) responseType = "TABLE";
        return new AiQueryPlan(effectiveIntent, "BILL", input.identifiers(), safeFilters, safeList(input.metrics()), effectiveGroupBy, safeSort(input.sort()), normalizedPage(input.page()), pageSize, responseType, input.needsClarification(), input.clarificationQuestion());
    }

    private AiQueryPlan.Filters emptyFilters() {
        return new AiQueryPlan.Filters(List.of(), null, null, null, null, null, null, null, null, null, null, null, null, null, null, null);
    }

    private List<String> safeStatuses(List<String> values) {
        return safeList(values).stream().map(String::toUpperCase).filter(v -> List.of("GENERATED", "INPROCESS", "APPROVED", "PAID", "UNPAID", "WFC", "PENDING").contains(v)).toList();
    }

    private List<String> resolveStatuses(String question, List<String> modelStatuses) {
        String text = question == null ? "" : question.toLowerCase();
        if (text.matches(".*\\b(pending|unpaid|not paid|waiting for payment|wfc)\\b.*")) return List.of("UNPAID");
        if (text.matches(".*\\bpaid\\b.*") && !text.matches(".*\\bunpaid\\b.*|.*\\bnot paid\\b.*"))
            return List.of("PAID");
        if (text.matches(".*\\b(in process|inprocess)\\b.*")) return List.of("INPROCESS");
        if (text.matches(".*\\bapproved\\b.*")) return List.of("APPROVED");
        if (text.matches(".*\\bgenerated\\b.*")) return List.of("GENERATED");
        // Neutral questions such as "all bills" and "total bills" must not
        // inherit a hallucinated status from a small local model.
        return List.of();
    }

    private String resolveIntent(String modelIntent, String question) {
        String text = question == null ? "" : question.toLowerCase();
        boolean asksForRows = text.matches(".*\\b(fetch|show|list|display)\\b.*\\bbills?\\b.*");
        boolean asksForAnalysis = text.matches(".*\\b(count|how many|total|sum|amount|average|group|distribution|breakdown|compare|highest|lowest|top|rank|by each|wise|month|monthly|chart|pie|bar|line|trend|status|department)\\b.*");
        if (asksForRows && !asksForAnalysis) return "BILL_DETAILS";
        return modelIntent == null ? "SUMMARY" : modelIntent.toUpperCase();
    }

    private DateRange resolveQuestionMonth(String question, int fyStartYear, LocalDate today) {
        if (question == null) return null;
        String text = question.toLowerCase();
        String[] names = {"january", "february", "march", "april", "may", "june", "july", "august", "september", "october", "november", "december"};
        for (int i = 0; i < names.length; i++) {
            if (text.matches(".*\\b" + names[i] + "\\b.*") || text.matches(".*\\b" + names[i].substring(0, 3) + "\\b.*")) {
                int year = i + 1 >= 4 ? fyStartYear : fyStartYear + 1;
                YearMonth month = YearMonth.of(year, i + 1);
                LocalDate from = month.atDay(1);
                LocalDate to = month.atEndOfMonth();
                if (from.isAfter(today)) return null;
                if (to.isAfter(today)) to = today;
                return new DateRange(from.toString(), to.toString());
            }
        }
        return null;
    }

    private record DateRange(String from, String to) {
    }

    private List<String> safeGroups(List<String> values) {
        return safeList(values).stream().map(String::toUpperCase).filter(v -> List.of("MONTH", "DISTRICT", "DDO", "EXECUTING_DEPARTMENT", "SANCTION_DEPARTMENT", "SCHEME", "FUND_TYPE", "BILL_TYPE", "HOA", "STATUS").contains(v)).distinct().limit(2).toList();
    }

    private List<String> resolveGroupBy(String question, List<String> modelGroupBy) {
        String text = question == null ? "" : question.toLowerCase().replaceAll("[^a-z0-9]+", " ").trim();
        // The small local model occasionally defaults to DISTRICT. These are
        // explicit WMS dimension terms, so they safely correct only grouping.
        boolean asksMonth = text.matches(".*\\b(month|monthly|month wise|by month|per month)\\b.*");
        boolean asksStatus = text.matches(".*\\b(status|bill status|payment status)\\b.*") && text.matches(".*\\b(by|group|grouped|wise|distribution|breakdown|chart|pie|bar|line)\\b.*");
        if (asksMonth && asksStatus) return List.of("MONTH", "STATUS");
        if (asksMonth) return List.of("MONTH");
        if (asksStatus) return List.of("STATUS");
        if (text.matches(".*\\bddo\\b.*")) return List.of("DDO");
        if (text.matches(".*\\bsanction\\s+department\\b.*|.*\\bsanction\\s+dept\\b.*"))
            return List.of("SANCTION_DEPARTMENT");
        if (text.matches(".*\\b(execution|executing)\\s+department\\b.*|.*\\b(exec|execution)\\s+dept\\b.*"))
            return List.of("EXECUTING_DEPARTMENT");
        if (text.matches(".*\\b(top|highest|rank|execution department|executing department|exec dept)\\b.*"))
            return List.of("EXECUTING_DEPARTMENT");
        if (text.matches(".*\\bdistrict\\b.*")) return List.of("DISTRICT");
        return modelGroupBy.stream().limit(2).toList();
    }

    private String resolveResponseType(String modelResponseType, String question, List<String> groupBy) {
        String text = question == null ? "" : question.toLowerCase();
        if (text.matches(".*\\bpie\\s*chart?\\b.*")) return "PIE_CHART";
        if (text.matches(".*\\bbar\\s*chart?\\b.*")) return "BAR_CHART";
        if (text.matches(".*\\b(line\\s*chart|trend)\\b.*")) return "LINE_CHART";
        if (text.matches(".*\\b(top|highest|rank|ranking)\\b.*") && !groupBy.isEmpty()) return "BAR_CHART";
        if (modelResponseType != null && !modelResponseType.isBlank()) return modelResponseType;
        return groupBy.isEmpty() ? "SUMMARY" : "BAR_CHART";
    }

    private List<String> safeList(List<String> values) {
        return values == null ? List.of() : values;
    }

    private AiQueryPlan.Sort safeSort(AiQueryPlan.Sort sort) {
        return sort == null ? new AiQueryPlan.Sort("COUNT", "DESC") : new AiQueryPlan.Sort(sort.field() == null ? "COUNT" : sort.field().toUpperCase(), "ASC".equalsIgnoreCase(sort.direction()) ? "ASC" : "DESC");
    }

    private String validDateOrNull(String value) {
        try {
            return value == null || value.isBlank() ? null : LocalDate.parse(value).toString();
        } catch (Exception ex) {
            return null;
        }
    }

    private String validAmountOrNull(String value) {
        try {
            return value == null || value.isBlank() ? null : new BigDecimal(value).toPlainString();
        } catch (Exception ex) {
            return null;
        }
    }

    private String dimensionValue(String value, String dimension) {
        if (value == null || value.isBlank() || dimension.equalsIgnoreCase(value.trim()) || isModelPlaceholder(value)
                || value.matches("(?i)^(top|highest|lowest|all|each|every|wise|by|group|groups|department)$"))
            return null;
        return value;
    }

    private boolean isModelPlaceholder(String value) {
        return value.matches("(?i)^(DISTRICT|DDO|EXEC_DEPT|EXECUTING_DEPARTMENT|SAN_DEPT|SANCTION_DEPARTMENT|SCHEME|FUND_TYPE|BILL_TYPE|HOA|VENDOR_CODE)_\\d+$");
    }

    private int normalizedPage(Integer page) {
        return page == null ? 0 : Math.max(0, Math.min(page, 10000));
    }

    private int normalizedPageSize(Integer size) {
        return size == null ? DEFAULT_PAGE_SIZE : Math.max(1, Math.min(size, MAX_PAGE_SIZE));
    }

    private AiResponseType responseType(AiQueryPlan plan) {
        try {
            return AiResponseType.valueOf(plan.responseType() == null ? (plan.groupBy() == null || plan.groupBy().isEmpty() ? "SUMMARY" : "BAR_CHART") : plan.responseType().toUpperCase());
        } catch (Exception ex) {
            return AiResponseType.SUMMARY;
        }
    }

    private String title(AiQueryPlan plan, AiResponseType type) {
        return type == AiResponseType.BAR_CHART && plan.groupBy() != null && !plan.groupBy().isEmpty() ? "Works Bills by " + plan.groupBy().get(0) : "Works Bills Summary";
    }

    private Map<String, Object> summarize(List<Map<String, Object>> rows) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("groups", rows.size());
        result.put("rows", rows);
        return result;
    }

    private AiResponse clarification(String id, String message, AiQueryPlan plan, List<String> warnings) {
        return new AiResponse(id, AiResponseType.CLARIFICATION, "Clarification required", message == null || message.isBlank() ? "Please clarify your bill question." : message, null, Map.of(), null, new AiResponse.QueryMetadata(plan.intent(), plan.entity(), List.of(), List.of(), null, null), warnings, true);
    }
}