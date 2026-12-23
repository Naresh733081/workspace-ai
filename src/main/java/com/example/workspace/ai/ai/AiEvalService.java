package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Profile;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Types;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Runs a batch of questions through the planning pipeline (bill queries are not executed)
 * and stores raw plan, final plan, grouping overrides, SQL and params in ai_eval_result.
 */
@Service
@Profile({"local", "dev", "test"})
public class AiEvalService {
    private static final Logger log = LoggerFactory.getLogger(AiEvalService.class);

    private static final String INSERT = """
            INSERT INTO ai_eval_result
              (run_id, seq, question, previous_state, model, path, raw_plan, final_plan, overrides, warnings,
               sql_text, sql_params, expected_plan, matched, error, llm_ms, total_ms)
            VALUES
              (:run, :seq, :q, :prev, :model, :path, CAST(:raw AS jsonb), CAST(:fin AS jsonb), CAST(:ov AS jsonb),
               CAST(:warn AS jsonb), :sql, CAST(:params AS jsonb), CAST(:exp AS jsonb), :matched, :err, :llm, :total)
            """;

    private final AiAssistantService assistant;
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper om;
    private final String modelName;

    public AiEvalService(AiAssistantService assistant, NamedParameterJdbcTemplate jdbc,
                         ObjectMapper om, LlmClient llm) {
        this.assistant = assistant;
        this.jdbc = jdbc;
        this.om = om;
        this.modelName = llm.model();
    }

    public UUID run(List<EvalCase> cases) {
        UUID runId = UUID.randomUUID();
        int seq = 0;
        log.info("eval run={} started, cases={}, model={}", runId, cases.size(), modelName);

        for (EvalCase c : cases) {
            long t0 = System.nanoTime();
            AiPlanTrace t = assistant.trace(c.question(), c.previousState());
            int totalMs = (int) ((System.nanoTime() - t0) / 1_000_000);

            JsonNode finalJson = t.finalPlan() == null ? null : om.valueToTree(t.finalPlan());
            boolean hasExpected = c.expected() != null && !c.expected().isNull() && !c.expected().isMissingNode();
            Boolean matched = !hasExpected ? null
                    : finalJson != null && subset(c.expected(), finalJson) && noExtras(c.expected(), finalJson);
            AiBillRepository.SqlSpec first = t.sql().isEmpty() ? null : t.sql().get(0);

            MapSqlParameterSource p = new MapSqlParameterSource()
                    .addValue("run", runId)
                    .addValue("seq", ++seq)
                    .addValue("q", c.question())
                    .addValue("prev", c.previousState(), Types.VARCHAR)
                    .addValue("model", modelName, Types.VARCHAR)
                    .addValue("path", t.path())
                    .addValue("raw", json(t.rawPlan()), Types.VARCHAR)
                    .addValue("fin", json(finalJson), Types.VARCHAR)
                    .addValue("ov", json(overrides(t.rawPlan(), finalJson)), Types.VARCHAR)
                    .addValue("warn", json(t.warnings()), Types.VARCHAR)
                    .addValue("sql", first == null ? null : first.sql(), Types.VARCHAR)
                    .addValue("params", first == null ? null : json(first.params()), Types.VARCHAR)
                    .addValue("exp", hasExpected ? json(c.expected()) : null, Types.VARCHAR)
                    .addValue("matched", matched, Types.BOOLEAN)
                    .addValue("err", t.error(), Types.VARCHAR)
                    .addValue("llm", (int) t.llmMs())
                    .addValue("total", totalMs);

            jdbc.update(INSERT, p);
            log.info("eval run={} #{} path={} matched={} llmMs={} q='{}'",
                    runId, seq, t.path(), matched, t.llmMs(), c.question());
        }
        log.info("eval run={} finished", runId);
        return runId;
    }

    public List<Map<String, Object>> summary(UUID runId) {
        return jdbc.queryForList("""
                SELECT path,
                       COUNT(*)                                          AS total,
                       COUNT(*) FILTER (WHERE matched)                   AS matched,
                       COUNT(*) FILTER (WHERE matched = false)           AS mismatched,
                       COUNT(*) FILTER (WHERE overrides <> '{}'::jsonb)  AS overridden,
                       AVG(llm_ms)::int                                  AS avg_llm_ms
                FROM ai_eval_result
                WHERE run_id = :id
                GROUP BY path
                """, Map.of("id", runId));
    }

    public List<Map<String, Object>> mismatches(UUID runId) {
        return jdbc.queryForList("""
                SELECT seq, question, final_plan, expected_plan, overrides
                FROM ai_eval_result
                WHERE run_id = :id AND matched = false
                ORDER BY seq
                """, Map.of("id", runId));
    }

    public List<Map<String, Object>> overridden(UUID runId) {
        return jdbc.queryForList("""
                SELECT seq, question, overrides
                FROM ai_eval_result
                WHERE run_id = :id AND overrides <> '{}'::jsonb
                ORDER BY seq
                """, Map.of("id", runId));
    }

    /** What stopped or changed the question on its way to a plan: a screen rejection, words nobody understood, a model rewrite. */
    private JsonNode overrides(JsonNode trace, JsonNode fin) {
        ObjectNode out = om.createObjectNode();
        if (trace == null) return out;
        JsonNode screen = trace.get("screen");
        if (screen != null && !screen.path("passed").asBoolean(true)) out.set("screen", screen);
        JsonNode unknown = trace.get("unknownWords");
        if (unknown != null && !unknown.isEmpty()) out.set("unknownWords", unknown);
        if (trace.has("modelRewrite")) out.set("modelRewrite", trace.get("modelRewrite"));
        return out;
    }

    /** True when every field in expected exists with an equal value in actual. */
    private boolean subset(JsonNode expected, JsonNode actual) {
        if (expected.isObject()) {
            Iterator<Map.Entry<String, JsonNode>> it = expected.fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                if (!subset(e.getValue(), actual.path(e.getKey()))) return false;
            }
            return true;
        }
        return expected.equals(actual);
    }

    /** Fails a case that filters on something the expectation never mentioned. Default dates are ignored. */
    private boolean noExtras(JsonNode expected, JsonNode actual) {
        for (String section : List.of("filters", "identifiers")) {
            Iterator<Map.Entry<String, JsonNode>> it = actual.path(section).fields();
            while (it.hasNext()) {
                Map.Entry<String, JsonNode> e = it.next();
                String key = e.getKey();
                JsonNode value = e.getValue();
                boolean empty = value.isNull() || (value.isArray() && value.isEmpty());
                if (!empty && !key.equals("fromDate") && !key.equals("toDate") && !expected.path(section).has(key)) {
                    return false;
                }
            }
        }
        return true;
    }

    private String json(Object o) {
        try {
            return o == null ? null : om.writeValueAsString(o);
        } catch (Exception e) {
            log.warn("json serialisation failed", e);
            return null;
        }
    }
}