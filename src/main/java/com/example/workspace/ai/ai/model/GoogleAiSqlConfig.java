package com.example.workspace.ai.ai.model;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.transaction.PlatformTransactionManager;

@Configuration
@ConditionalOnProperty(name = "app.ai.model.enabled", havingValue = "true")
public class GoogleAiSqlConfig {

    @Bean
    AiSqlExecutor aiSqlExecutor(NamedParameterJdbcTemplate jdbc,
                                PlatformTransactionManager transactionManager,
                                AiModelProperties properties) {
        return new AiSqlExecutor(jdbc, transactionManager, properties.statementTimeoutMs());
    }
}
