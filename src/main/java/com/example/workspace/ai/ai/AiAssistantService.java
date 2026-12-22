package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AiAssistantService {
    private static final Logger log = LoggerFactory.getLogger(AiAssistantService.class);
    /** Dedicated logger routed to its own file (see logback-spring.xml). */
    private static final Logger trace = LoggerFactory.getLogger("ai.trace");

    // The rules handle status, IDs, dates and amounts, so the model only supplies names and grouping.
    private static final String SYSTEM_PROMPT = """
            You read a question about government works bills. Return JSON only.
            Copy values exactly as the user typed them. Use null or [] when the question does not say.
            scheme: a scheme name. fundType: a fund type name.
            groupBy: any of MONTH, DISTRICT, DDO, EXECUTING_DEPARTMENT, SANCTION_DEPARTMENT, SCHEME,
            FUND_TYPE, BILL_TYPE, HOA, STATUS. Only when the user asks for a breakdown.
            Example question: district wise bills of scheme RIDF
            Example answer: {"filters":{"scheme":"RIDF","fundType":null},"groupBy":["DISTRICT"]}
            Shape: {"filters":{"scheme":null,"fundType":null},"groupBy":[]}
            """;

    private final LlmClient ollamaClient;
    private final AiBillRepository billRepository;
    private final ObjectMapper objectMapper;
    private final NamedParameterJdbcTemplate jdbc;
    private volatile List<String> districts;

    public AiAssistantService(LlmClient ollamaClient, AiBillRepository billRepository,
                              ObjectMapper objectMapper, NamedParameterJdbcTemplate jdbc) {
        this.ollamaClient = ollamaClient;
        this.billRepository = billRepository;
        this.objectMapper = objectMapper;
        this.jdbc = jdbc;
    }

    private record Planned(String path, JsonNode raw, AiQueryPlan plan, List<String> warnings, long llmMs) { }

    // Real chat flow. No @Transactional: it would hold a DB connection while the model runs.
    public AiResponse answer(AiChatRequest request, HttpServletRequest httpRequest) {
        String conversationId = request.conversationId() == null || request.conversationId().isBlank()
                ? UUID.randomUUID().toString() : request.conversationId();
        MDC.put("conv", conversationId);
        try {
            Planned p = plan(request.question(), request.queryState());
            trace.debug("question='{}' rawPlan={} finalPlan={} warnings={}",
                    request.question(), p.raw(), p.plan(), p.warnings());
            if (!"EXECUTE".equals(p.path())) {
                return clarification(conversationId, p.plan(), p.warnings());
            }
            try {
                return execute(conversationId, request.question(), p.plan(), p.warnings());
            } catch (DataAccessException ex) {
                throw new AiIntegrationException("Unable to retrieve Works Bills data", ex);
            }
        } finally {
            MDC.remove("conv");
        }
    }

    /** Same pipeline as {@link #answer}, but never runs the bill queries. Used by the evaluation harness. */
    public AiPlanTrace trace(String question, String previousState) {
        try {
            Planned p = plan(question, previousState);
            List<AiBillRepository.SqlSpec> sql = "EXECUTE".equals(p.path()) ? buildSql(p.plan()) : List.of();
            return new AiPlanTrace(p.path(), p.raw(), p.plan(), p.plan(), p.warnings(), sql, p.llmMs(), null);
        } catch (Exception ex) {
            log.warn("trace failed question='{}'", question, ex);
            return new AiPlanTrace("ERROR", null, null, null, new ArrayList<>(), List.of(), 0, ex.getMessage());
        }
    }

    private Planned plan(String question, String previousState) {
        List<String> warnings = new ArrayList<>();
        LocalDate today = LocalDate.now();
        AiQueryPlan previous = previousPlan(previousState);

        // Off-topic, write requests and vague questions never reach the model.
        AiQueryPlan rejected = QueryRules.screen(question, previous, today);
        if (rejected != null) {
            return new Planned(rejected.intent(), null, rejected, warnings, 0);
        }
        long t0 = System.nanoTime();
        JsonNode raw;
        try {
            raw = ollamaClient.interpret(SYSTEM_PROMPT, "latestQuestion=" + question, "{}");
        } catch (AiIntegrationException ex) {
            // Model down or unreadable: the rules can still answer, so say so instead of failing.
            log.warn("model unavailable, using rules only: {}", ex.getMessage());
            warnings.add("MODEL_UNAVAILABLE_RULES_ONLY");
            raw = objectMapper.createObjectNode();
        }
        long llmMs = (System.nanoTime() - t0) / 1_000_000;

        AiQueryPlan safe = QueryRules.apply(question, modelPlan(raw), previous, districts(), today, warnings);
        // Never guess: if part of the question matched nothing, ask instead of answering a different question.
        List<String> unknown = AnswerGuard.leftover(question, safe, districts());
        if (!unknown.isEmpty()) {
            AiQueryPlan ask = new AiQueryPlan(safe.intent(), "BILL", safe.identifiers(), safe.filters(), safe.metrics(),
                    safe.groupBy(), safe.sort(), safe.page(), safe.pageSize(), "TEXT", true,
                    "I could not match: " + String.join(", ", unknown) + ". Pick a suggestion below, or rephrase it.");
            return new Planned("CLARIFICATION", raw, ask, warnings, llmMs);
        }
        return new Planned("EXECUTE", raw, safe, warnings, llmMs);
    }

    /** Reads only the three values the rules may use, so a badly shaped answer cannot break the request. */
    private AiQueryPlan modelPlan(JsonNode raw) {
        if (raw == null) return null;
        List<String> groups = new ArrayList<>();
        raw.path("groupBy").forEach(g -> groups.add(g.asText().toUpperCase()));
        groups.retainAll(List.of("MONTH", "DISTRICT", "DDO", "EXECUTING_DEPARTMENT", "SANCTION_DEPARTMENT",
                "SCHEME", "FUND_TYPE", "BILL_TYPE", "HOA", "STATUS"));
        AiQueryPlan.Filters filters = new AiQueryPlan.Filters(List.of(), null, null, null, null,
                text(raw.path("filters").path("scheme")), text(raw.path("filters").path("fundType")),
                null, null, null, null, null, null, null, null, null);
        return new AiQueryPlan(null, "BILL", null, filters, List.of(), groups, null, 0, 20, null, false, null);
    }

    private String text(JsonNode node) {
        JsonNode value = node.isArray() ? node.path(0) : node;
        return value.isTextual() && !value.asText().isBlank() ? value.asText() : null;
    }

    private AiQueryPlan previousPlan(String state) {
        if (state == null || state.isBlank() || "{}".equals(state.trim())) return null;
        try {
            return objectMapper.readerFor(AiQueryPlan.class)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES)
                    .readValue(state);
        } catch (Exception ex) {
            log.warn("ignoring unreadable previous query state", ex);
            return null;
        }
    }

    /** District names as stored in the database, loaded once. */
    private List<String> districts() {
        if (districts == null) {
            districts = jdbc.getJdbcTemplate().queryForList(
                    "SELECT DISTINCT dist_name FROM works.nidhi_wms_dashboard_pr_bill WHERE dist_name IS NOT NULL",
                    String.class);
        }
        return districts;
    }

    private boolean wantsRows(AiQueryPlan plan) {
        return "BILL_DETAILS".equalsIgnoreCase(plan.intent());
    }

    private List<AiBillRepository.SqlSpec> buildSql(AiQueryPlan plan) {
        if (wantsRows(plan)) {
            return List.of(billRepository.detailsSpec(plan, plan.page(), plan.pageSize()),
                    billRepository.countSpec(plan));
        }
        return List.of("COMPARE".equalsIgnoreCase(plan.intent())
                ? billRepository.compareSpec(plan)
                : billRepository.aggregateSpec(plan));
    }

    private AiResponse execute(String conversationId, String question, AiQueryPlan plan, List<String> warnings) {
        AiResponseType type = responseType(plan);
        AiResponse.QueryMetadata metadata = new AiResponse.QueryMetadata(plan.intent(), plan.entity(),
                plan.filters().status(), plan.groupBy(), plan.filters().fromDate(), plan.filters().toDate());

        if (wantsRows(plan)) {
            int page = plan.page();
            int pageSize = plan.pageSize();
            List<Map<String, Object>> rows = billRepository.findDetails(plan, page, pageSize);
            long total = billRepository.count(plan);
            return new AiResponse(conversationId, type, "Works Bills",
                    rows.isEmpty() ? "No bills matched your query." : "Bill records retrieved from PostgreSQL.",
                    rows, extras(question, plan, Map.of("recordCount", total), total, rows.isEmpty()),
                    new AiResponse.Pagination(page, pageSize, total, (long) (page + 1) * pageSize < total),
                    metadata, warnings, true);
        }

        List<Map<String, Object>> rows = "COMPARE".equalsIgnoreCase(plan.intent())
                ? billRepository.compareStatuses(plan) : billRepository.aggregate(plan);
        Integer top = QueryRules.topN(question);
        if (top != null && !plan.groupBy().isEmpty() && rows.size() > top) {
            rows = rows.subList(0, top);
        }
        String title = plan.groupBy().isEmpty() ? "Works Bills Summary" : "Works Bills by " + plan.groupBy().get(0);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("groups", rows.size());
        summary.put("rows", rows);
        summary = extras(question, plan, summary, rows.size(), rows.isEmpty());
        return new AiResponse(conversationId, type, title,
                rows.isEmpty() ? "No bills matched your query." : "Values are calculated from PostgreSQL Works Bills data.",
                rows, summary, null, metadata, warnings, true);
    }

    /** Adds the next-step suggestions and the full plan (the client sends it back as queryState). */
    private Map<String, Object> extras(String question, AiQueryPlan plan, Map<String, Object> base, long total, boolean zero) {
        Map<String, Object> out = new LinkedHashMap<>(base);
        out.put("followUps", AnswerGuard.followUps(plan, total, zero, LocalDate.now(), QueryRules.topN(question)));
        out.put("queryState", objectMapper.valueToTree(plan));
        return out;
    }

    private AiResponseType responseType(AiQueryPlan plan) {
        try {
            return AiResponseType.valueOf(plan.responseType());
        } catch (Exception ex) {
            return AiResponseType.SUMMARY;
        }
    }

    private AiResponse clarification(String id, AiQueryPlan plan, List<String> warnings) {
        Map<String, Object> hint = new LinkedHashMap<>();
        if ("DATE_RANGE".equals(plan.responseType())) {
            hint.put("followUps", AnswerGuard.dateFollowUps(LocalDate.now()));
        } else if (!List.of("CLARIFICATION", "UNSUPPORTED").contains(plan.intent())) {
            hint.put("followUps", AnswerGuard.didYouMean(plan, LocalDate.now()));
        }
        return new AiResponse(id, AiResponseType.CLARIFICATION, "Clarification required", plan.clarificationQuestion(),
                null, hint, null,
                new AiResponse.QueryMetadata(plan.intent(), plan.entity(), List.of(), List.of(), null, null),
                warnings, true);
    }
}