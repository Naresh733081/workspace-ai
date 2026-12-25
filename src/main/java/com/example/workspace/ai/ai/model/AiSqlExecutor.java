package com.example.workspace.ai.ai.model;

import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.Map;

public class AiSqlExecutor {
    private final NamedParameterJdbcTemplate jdbc;
    private final TransactionTemplate transaction;
    private final int statementTimeoutMs;

    public AiSqlExecutor(NamedParameterJdbcTemplate jdbc, PlatformTransactionManager transactionManager, int statementTimeoutMs) {
        this.jdbc = jdbc;
        this.transaction = new TransactionTemplate(transactionManager);
        this.transaction.setReadOnly(true);
        this.transaction.setTimeout(Math.max(1, Math.min(statementTimeoutMs / 1000, 120)));
        this.statementTimeoutMs = Math.max(1000, Math.min(statementTimeoutMs, 120000));
    }

    public List<Map<String, Object>> query(AiSqlValidator.ValidatedSql validated) {
        try {
            return transaction.execute(status -> {
                jdbc.getJdbcTemplate().execute("SET LOCAL statement_timeout = " + statementTimeoutMs);
                MapSqlParameterSource params = new MapSqlParameterSource(validated.parameters());
                jdbc.queryForList("EXPLAIN (FORMAT JSON) " + validated.sql(), params);
                return jdbc.queryForList(validated.sql(), params);
            });
        } catch (DataAccessException ex) {
            throw new AiModelException("The validated read-only query could not be executed", ex);
        }
    }
}
