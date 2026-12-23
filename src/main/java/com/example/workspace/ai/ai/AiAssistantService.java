package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AiAssistantService {
    private static final Logger log = LoggerFactory.getLogger(AiAssistantService.class);
    /** Dedicated logger routed to its own file (see logback-spring.xml). */
    private static final Logger trace = LoggerFactory.getLogger("ai.trace");

    // The model never answers a question. It only suggests a rewrite, and the rules and guard check that rewrite
    // again before the user is offered it.
    private static final String REWRITE_PROMPT = """
            Rewrite the user's question as ONE plain English sentence for a bills search tool. Return JSON only:
            {"rewrite":"..."} or {"rewrite":null} if you cannot.
            Keep every number, code, name and date exactly as the user wrote it. Never add a value the user did not write.
            Use only these forms:
            [paid|unpaid|approved|in process|generated] bills
            for district NAME | for ddo CODE | for execution department ID | for sanction department ID
            for scheme NAME | for fund type NAME | for hoa CODE | for vendor CODE | above N lakh | below N lakh
            from YYYY-MM-DD to YYYY-MM-DD | in <month name> | last month | today | last 30 days
            by district | by month | by ddo | by execution department | by sanction department | by scheme | by bill status
            top N <dimension> by gross amount | bill 2026-1234567 | sap bill no 1900012345
            If the question asks for anything else, return {"rewrite":null}.
            Today is\s""";

    private final LlmClient ollamaClient;
    private final AiBillRepository billRepository;
    private final ObjectMapper objectMapper;
    private final NamedParameterJdbcTemplate jdbc;
    private final boolean explainEnabled;

    public AiAssistantService(LlmClient ollamaClient, AiBillRepository billRepository,
                              ObjectMapper objectMapper, NamedParameterJdbcTemplate jdbc,
                              @Value("${app.ai.explain:false}") boolean explainEnabled) {
        this.ollamaClient = ollamaClient;
        this.billRepository = billRepository;
        this.objectMapper = objectMapper;
        this.jdbc = jdbc;
        this.explainEnabled = explainEnabled;
    }

    private record Planned(String path, JsonNode raw, AiQueryPlan plan, List<String> warnings, long llmMs) { }

    // Real chat flow. No @Transactional: it would hold a DB connection while the model runs.
    public AiResponse answer(AiChatRequest request, HttpServletRequest httpRequest) {
        String conversationId = request.conversationId() == null || request.conversationId().isBlank()
                ? UUID.randomUUID().toString() : request.conversationId();
        MDC.put("conv", conversationId);
        try {
            Planned p = plan(request.question(), request.queryState(), explainEnabled);
            List<String> explanation = explanationOf(p);
            if (!explanation.isEmpty()) trace.info("explanation:\n{}", String.join("\n", explanation));
            trace.debug("path={} trace={} finalPlan={}", p.path(), p.raw(), p.plan());
            if ("EXECUTE".equals(p.path())) trace.debug("sql={}", buildSql(p.plan()));
            if (!"EXECUTE".equals(p.path())) {
                return clarification(conversationId, p.plan(), p.warnings(), explanation);
            }
            try {
                return execute(conversationId, request.question(), p.plan(), p.warnings(), explanation);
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
            Planned p = plan(question, previousState, true);   // the eval always keeps the explanation
            List<AiBillRepository.SqlSpec> sql = "EXECUTE".equals(p.path()) ? buildSql(p.plan()) : List.of();
            return new AiPlanTrace(p.path(), p.raw(), p.plan(), p.plan(), p.warnings(), sql, p.llmMs(), null);
        } catch (Exception ex) {
            log.warn("trace failed question='{}'", question, ex);
            return new AiPlanTrace("ERROR", null, null, null, new ArrayList<>(), List.of(), 0, ex.getMessage());
        }
    }

    /** Switch with app.ai.explain=true|false. When off, the explanation is not even built. */
    private Planned plan(String question, String previousState, boolean explain) {
        Planned p = planInner(question, previousState);
        if (explain && p.raw() instanceof ObjectNode tr) {
            com.fasterxml.jackson.databind.node.ArrayNode lines = tr.putArray("explanation");
            Explainer.explain(tr, p.path()).forEach(lines::add);
        }
        return p;
    }

    private static List<String> explanationOf(Planned p) {
        List<String> out = new ArrayList<>();
        if (p.raw() != null) p.raw().path("explanation").forEach(x -> out.add(x.asText()));
        return out;
    }

    private Planned planInner(String question, String previousState) {
        List<String> warnings = new ArrayList<>();
        LocalDate today = today();
        // Everything below is recorded in `tr`: what came in, what each step decided, and what the model said.
        ObjectNode tr = objectMapper.createObjectNode();
        tr.put("question", question);
        tr.put("today", today.toString());
        AiQueryPlan previous = previousPlan(previousState);
        tr.set("previousState", previous == null ? objectMapper.nullNode() : objectMapper.valueToTree(previous));
        QueryRules.Catalog cat = catalog();
        tr.putObject("catalog").put("districts", cat.districts().size()).put("schemes", cat.schemes().size())
                .put("fundTypes", cat.fundTypes().size()).put("executionDepartments", cat.execDepts().size())
                .put("sanctionDepartments", cat.sanctionDepts().size());

        // Step 1: off-topic, write requests, old dates, ambiguous values and vague questions stop here.
        AiQueryPlan rejected = QueryRules.screen(question, previous, today, cat);
        if (rejected != null) {
            tr.putObject("screen").put("passed", false).put("intent", rejected.intent()).put("type", rejected.responseType())
                    .put("message", rejected.clarificationQuestion()).set("choices", objectMapper.valueToTree(rejected.metrics()));
            return new Planned(rejected.intent(), tr, rejected, warnings, 0);
        }
        tr.putObject("screen").put("passed", true);

        // Step 2: the rules turn the question into a plan.
        List<Map<String, String>> ruleSteps = new ArrayList<>();
        AiQueryPlan safe = QueryRules.apply(question, null, previous, cat, today, warnings, ruleSteps);
        tr.set("ruleSteps", objectMapper.valueToTree(ruleSteps));   // each value, the words it came from, and why
        LocalDate fy = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        AnswerGuard.Parts understood = AnswerGuard.parts(safe, fy, today, QueryRules.topN(question));
        tr.set("rules", objectMapper.valueToTree(safe));
        tr.put("understoodAs", AnswerGuard.sentence(understood));
        tr.set("warnings", objectMapper.valueToTree(warnings));

        // Step 3: never guess. A word or number that no rule used means we ask instead of answering something else.
        List<String> unknown = AnswerGuard.leftover(question, safe, cat.names());
        tr.set("unknownWords", objectMapper.valueToTree(unknown));
        if (!unknown.isEmpty()) {
            long t0 = System.nanoTime();
            List<String> suggestion = rewrite(question, previous, cat, today, tr.putObject("modelRewrite"));
            long ms = (System.nanoTime() - t0) / 1_000_000;
            boolean any = understood.status() != null || !understood.values().isEmpty() || !understood.groups().isEmpty();
            String msg = (any ? "I understood \u201c" + AnswerGuard.sentence(understood) + "\u201d but " : "I ")
                    + "could not match: " + String.join(", ", unknown) + ". Rephrase it"
                    + (suggestion.isEmpty() ? "." : ", or pick the suggestion below.");
            AiQueryPlan ask = new AiQueryPlan(safe.intent(), "BILL", safe.identifiers(), safe.filters(), suggestion,
                    safe.groupBy(), safe.sort(), safe.page(), safe.pageSize(), "CHOICES", true, msg);
            return new Planned("CLARIFICATION", tr, ask, warnings, ms);
        }
        return new Planned("EXECUTE", tr, safe, warnings, 0);
    }

    /** Asks the model to rewrite an unclear question. The result is only offered after the rules accept it. */
    private List<String> rewrite(String question, AiQueryPlan previous, QueryRules.Catalog cat, LocalDate today, ObjectNode rw) {
        rw.put("called", true);
        rw.put("systemPrompt", REWRITE_PROMPT + today).put("userMessage", question);   // exactly what the model was sent
        try {
            JsonNode out = ollamaClient.interpret(REWRITE_PROMPT + today, question, "none");
            rw.set("rawOutput", out);                       // exactly what the model returned
            String text = out.path("rewrite").asText("");
            rw.put("modelText", text);
            if (text.isBlank() || text.length() > 200) {
                rw.put("accepted", false).put("reason", "empty or too long");
                return List.of();
            }
            java.util.Set<String> invented = new java.util.HashSet<>(numbers(text));
            invented.removeAll(numbers(question));         // the model may not invent values
            if (!invented.isEmpty()) {
                rw.put("accepted", false).put("reason", "model added numbers: " + invented);
                return List.of();
            }
            AiQueryPlan rejected = QueryRules.screen(text, previous, today, cat);
            if (rejected != null) {
                rw.put("accepted", false).put("reason", "rules rejected the rewrite: " + rejected.clarificationQuestion());
                return List.of();
            }
            AiQueryPlan p = QueryRules.apply(text, null, previous, cat, today, new ArrayList<>());
            List<String> left = AnswerGuard.leftover(text, p, cat.names());
            if (!left.isEmpty()) {
                rw.put("accepted", false).put("reason", "still not understood: " + left);
                return List.of();
            }
            LocalDate fy = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
            String sentence = AnswerGuard.sentence(AnswerGuard.parts(p, fy, today, QueryRules.topN(text)));
            rw.put("accepted", true).put("suggestion", sentence);
            return List.of(sentence);
        } catch (Exception ex) {
            rw.put("accepted", false).put("error", ex.toString());
            return List.of();
        }
    }

    private static java.util.Set<String> numbers(String text) {
        java.util.Set<String> out = new java.util.HashSet<>();
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("\\d+").matcher(text);
        while (m.find()) out.add(m.group());
        return out;
    }

    private LocalDate today() {
        return LocalDate.now(java.time.ZoneId.of("Asia/Kolkata"));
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

    private record Cached(QueryRules.Catalog value, java.time.Instant at) { }
    private volatile Cached catalogCache;

    /** Names that exist in the database, refreshed every 6 hours. A failed refresh keeps the last good copy. */
    private QueryRules.Catalog catalog() {
        Cached c = catalogCache;
        if (c != null && c.at().isAfter(java.time.Instant.now().minus(java.time.Duration.ofHours(6)))) return c.value();
        try {
            org.springframework.jdbc.core.JdbcTemplate t = jdbc.getJdbcTemplate();
            String from = " FROM works.nidhi_wms_dashboard_pr_bill WHERE ";
            QueryRules.Catalog cat = new QueryRules.Catalog(
                    t.queryForList("SELECT DISTINCT dist_name" + from + "dist_name IS NOT NULL", String.class),
                    t.queryForList("SELECT DISTINCT scheme" + from + "scheme IS NOT NULL", String.class),
                    t.queryForList("SELECT DISTINCT sub_scheme" + from + "sub_scheme IS NOT NULL", String.class),
                    pairs(t, "exec_dept_desc", "executing_dept_id", from), pairs(t, "san_dept_desc", "sanction_dept_id", from));
            catalogCache = new Cached(cat, java.time.Instant.now());
            return cat;
        } catch (DataAccessException ex) {
            log.warn("could not load name lists; using the last good copy or none", ex);
            return c != null ? c.value() : QueryRules.Catalog.empty();
        }
    }

    private Map<String, String> pairs(org.springframework.jdbc.core.JdbcTemplate t, String name, String id, String from) {
        Map<String, String> out = new LinkedHashMap<>();
        t.query("SELECT DISTINCT " + name + ", " + id + from + name + " IS NOT NULL AND " + id + " IS NOT NULL",
                (org.springframework.jdbc.core.RowCallbackHandler) rs -> out.putIfAbsent(rs.getString(1), rs.getString(2)));
        return out;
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

    private AiResponse execute(String conversationId, String question, AiQueryPlan plan, List<String> warnings, List<String> explanation) {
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
                    rows, extras(question, plan, Map.of("recordCount", total), total, rows.isEmpty(), explanation),
                    new AiResponse.Pagination(page, pageSize, total, (long) (page + 1) * pageSize < total),
                    metadata, warnings, true);
        }

        List<Map<String, Object>> rows = "COMPARE".equalsIgnoreCase(plan.intent())
                ? billRepository.compareStatuses(plan) : billRepository.aggregate(plan);
        Integer top = QueryRules.topN(question);
        if (top != null && !plan.groupBy().isEmpty()) {   // the highest N by the chosen metric, not the first N rows
            String key = switch (plan.sort().field()) {
                case "GROSS_AMOUNT" -> "grossAmount";
                case "NET_AMOUNT" -> "netAmount";
                case "DEDUCTION" -> "totalDeduction";
                default -> "billCount";
            };
            Comparator<Map<String, Object>> byMetric = Comparator.comparingDouble(r -> r.get(key) instanceof Number n ? n.doubleValue() : 0);
            rows = rows.stream().sorted("ASC".equals(plan.sort().direction()) ? byMetric : byMetric.reversed()).limit(top).toList();
        }
        String title = plan.groupBy().isEmpty() ? "Works Bills Summary" : "Works Bills by " + plan.groupBy().get(0);
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("groups", rows.size());
        summary.put("rows", rows);
        summary = extras(question, plan, summary, rows.size(), rows.isEmpty(), explanation);
        return new AiResponse(conversationId, type, title,
                rows.isEmpty() ? "No bills matched your query." : "Values are calculated from PostgreSQL Works Bills data.",
                rows, summary, null, metadata, warnings, true);
    }

    /** Adds the next-step suggestions and the full plan (the client sends it back as queryState). */
    private Map<String, Object> extras(String question, AiQueryPlan plan, Map<String, Object> base, long total, boolean zero, List<String> explanation) {
        Map<String, Object> out = new LinkedHashMap<>(base);
        out.put("followUps", AnswerGuard.followUps(plan, total, zero, today(), QueryRules.topN(question)));
        out.put("queryState", objectMapper.valueToTree(plan));
        if (!explanation.isEmpty()) out.put("explanation", explanation);
        return out;
    }

    private AiResponseType responseType(AiQueryPlan plan) {
        try {
            return AiResponseType.valueOf(plan.responseType());
        } catch (Exception ex) {
            return AiResponseType.SUMMARY;
        }
    }

    private AiResponse clarification(String id, AiQueryPlan plan, List<String> warnings, List<String> explanation) {
        Map<String, Object> hint = new LinkedHashMap<>();
        if (!explanation.isEmpty()) hint.put("explanation", explanation);
        if ("DATE_RANGE".equals(plan.responseType())) {
            hint.put("followUps", AnswerGuard.dateFollowUps(today()));
        } else if ("CHOICES".equals(plan.responseType()) && plan.metrics() != null) {
            hint.put("followUps", plan.metrics().stream().map(p -> Map.of("label", p, "prompt", p)).toList());
        }
        return new AiResponse(id, AiResponseType.CLARIFICATION, "Clarification required", plan.clarificationQuestion(),
                null, hint, null,
                new AiResponse.QueryMetadata(plan.intent(), plan.entity(), List.of(), List.of(), null, null),
                warnings, true);
    }
}