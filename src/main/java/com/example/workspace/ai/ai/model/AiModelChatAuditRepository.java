package com.example.workspace.ai.ai.model;

import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;
import java.util.stream.Collectors;

@Repository
@ConditionalOnProperty(name = "app.ai.model.enabled", havingValue = "true")
public class AiModelChatAuditRepository {
    private static final Logger log = LoggerFactory.getLogger(AiModelChatAuditRepository.class);
    private static final List<String> TEXT_COLUMNS = List.of(
            "conversation_id", "username", "source", "question", "previous_state", "model", "generated_sql",
            "count_sql", "row_count", "total_records", "status", "error", "duration_ms");
    private static final List<String> JSON_COLUMNS = List.of(
            "attempts", "model_plan", "final_plan", "overrides", "sql_params");
    private static final String INSERT = "INSERT INTO works.ai_chat_audit ("
            + String.join(", ", TEXT_COLUMNS) + ", " + String.join(", ", JSON_COLUMNS) + ") VALUES ("
            + TEXT_COLUMNS.stream().map(column -> ":" + column).collect(Collectors.joining(", ")) + ", "
            + JSON_COLUMNS.stream().map(column -> "CAST(:" + column + " AS jsonb)").collect(Collectors.joining(", "))
            + ")";

    // One background writer. If the database stalls and 500 entries are waiting, new ones are dropped.
    private final ExecutorService writer = new ThreadPoolExecutor(
            1, 1, 0, TimeUnit.SECONDS, new ArrayBlockingQueue<>(500));
    private final NamedParameterJdbcTemplate jdbc;
    private final ObjectMapper objectMapper;

    public AiModelChatAuditRepository(NamedParameterJdbcTemplate jdbc, ObjectMapper objectMapper) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
    }

    /** Returns immediately and never throws. The caller must not change the entry afterwards. */
    public void save(Map<String, Object> entry) {
        try {
            writer.execute(() -> insert(entry));
        } catch (RejectedExecutionException ex) {
            log.error("AI audit queue is full, dropped conversationId={}", entry.get("conversation_id"));
        }
    }

    @PreDestroy
    void shutdown() throws InterruptedException {
        writer.shutdown();
        if (!writer.awaitTermination(10, TimeUnit.SECONDS)) log.warn("Some AI audit entries were not saved");
    }

    private void insert(Map<String, Object> entry) {
        try {
            MapSqlParameterSource params = new MapSqlParameterSource();
            for (String column : TEXT_COLUMNS) params.addValue(column, entry.get(column));
            for (String column : JSON_COLUMNS) {
                Object value = entry.get(column);
                params.addValue(column, value == null ? null : objectMapper.writeValueAsString(value));
            }
            jdbc.update(INSERT, params);
        } catch (Exception ex) {
            log.error("Could not save AI audit, conversationId={}", entry.get("conversation_id"), ex);
        }
    }
}
