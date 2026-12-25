package com.example.workspace.ai.ai.model;

import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public class AiSqlValidator {
    private static final String TABLE = "works.nidhi_wms_dashboard_pr_bill";
    private static final Pattern TABLE_REFERENCE = Pattern.compile("(?i)\\b(?:from|join)\\s+([a-z_][a-z0-9_$]*(?:\\.[a-z_][a-z0-9_$]*)?)");
    private static final Pattern COMMA_JOIN = Pattern.compile("(?i)\\bfrom\\s+" + Pattern.quote(TABLE) + "(\\s+(as\\s+)?[a-z_]\\w*)?\\s*,");
    private static final Pattern PARAMETER = Pattern.compile("(?<!:):([a-zA-Z][a-zA-Z0-9_]*)");
    private static final Pattern LIMIT = Pattern.compile("(?i)\\blimit\\s+(:[a-zA-Z][a-zA-Z0-9_]*|\\d+)");
    private static final Pattern STRING_LITERAL = Pattern.compile("'(?:''|[^'])*'");
    private static final Pattern FUNCTION = Pattern.compile("(?i)\\b([a-z_][a-z0-9_]*)\\s*\\(");
    private static final Set<String> ALLOWED_BEFORE_PARENTHESIS = Set.of(
            // Functions
            "count", "sum", "avg", "min", "max", "coalesce", "nullif", "round", "to_char",
            "date_trunc", "date_part", "extract", "concat", "concat_ws", "trim", "lower", "upper", "cast",
            // Keywords that can be followed by "("
            "in", "and", "or", "not", "where", "filter", "case", "when", "then", "else");
    private static final Set<String> STATUS_LITERALS = Set.of(
            "''", "'S01'", "'S02'", "'S03'", "'Paid'", "'Approved Not paid'");
    private static final Set<String> DATE_LITERALS = Set.of(
            "'yyyy-mm'", "'yyyy'", "'month'", "'day'", "'year'");
    private static final Set<String> DISALLOWED = Set.of(
            "insert", "update", "delete", "drop", "alter", "truncate", "create", "grant", "revoke",
            "copy", "call", "do", "merge", "refresh", "vacuum", "analyze", "set", "show", "execute",
            "prepare", "begin", "commit", "rollback", "lock", "listen", "notify", "unlisten");

    private final int maxRows;

    public AiSqlValidator(int maxRows) {
        this.maxRows = Math.max(1, Math.min(maxRows, 100));
    }

    public ValidatedSql validate(AiSqlDraft draft) {
        return validate(draft, Set.of());
    }

    public ValidatedSql validate(AiSqlDraft draft, Set<String> requiredParameters) {
        if (draft == null || draft.sql() == null || draft.sql().isBlank()) {
            throw new AiModelException("The model did not return a SQL query");
        }

        // Models often pretty-print SQL or end it with a semicolon; neither is a reason to reject it.
        String sql = draft.sql().trim().replaceFirst(";$", "").trim();
        String lower = sql.toLowerCase().replaceAll("\\s+", " ");
        if (!lower.startsWith("select ")) {
            throw new AiModelException("Only SELECT queries are allowed");
        }
        if (sql.contains(";") || sql.contains("--") || sql.contains("/*") || sql.contains("*/")
                || sql.contains("$$") || sql.contains("\"")) {
            throw new AiModelException("SQL comments, quoted identifiers and multiple statements are not allowed");
        }
        if (lower.contains(" for update") || lower.contains(" into ")) {
            throw new AiModelException("This query uses a disallowed write-capable SQL construct");
        }
        for (String word : DISALLOWED) {
            if (Pattern.compile("(?i)\\b" + word + "\\b").matcher(sql).find()) {
                throw new AiModelException("SQL keyword is not allowed: " + word);
            }
        }
        if (Pattern.compile("(?i)\\b(pg_|information_schema|dblink|lo_)\\w*").matcher(sql).find()) {
            throw new AiModelException("System tables and database helper functions are not allowed");
        }
        if (Pattern.compile("(?i)\\b(current_user|session_user|current_database|current_schema|current_setting|set_config)\\b")
                .matcher(sql).find()) {
            throw new AiModelException("Session and database introspection functions are not allowed");
        }
        Matcher functionMatcher = FUNCTION.matcher(sql);
        while (functionMatcher.find()) {
            if (!ALLOWED_BEFORE_PARENTHESIS.contains(functionMatcher.group(1).toLowerCase())) {
                throw new AiModelException("SQL function is not allowed: " + functionMatcher.group(1));
            }
        }
        if (Pattern.compile("(?i)select\\s+\\*|,\\s*\\*").matcher(sql).find()) {
            throw new AiModelException("Select the required columns explicitly; SELECT * is not allowed");
        }

        Matcher tableMatcher = TABLE_REFERENCE.matcher(sql);
        int tableCount = 0;
        while (tableMatcher.find()) {
            tableCount++;
            if (!TABLE.equalsIgnoreCase(tableMatcher.group(1))) {
                throw new AiModelException("Only " + TABLE + " may be queried");
            }
        }
        if (tableCount != 1 || COMMA_JOIN.matcher(sql).find()) {
            throw new AiModelException("The query must read exactly the approved bill table");
        }

        Matcher literalMatcher = STRING_LITERAL.matcher(sql);
        while (literalMatcher.find()) {
            String literal = literalMatcher.group();
            if (!STATUS_LITERALS.contains(literal) && !DATE_LITERALS.contains(literal.toLowerCase())) {
                throw new AiModelException("User values must be named parameters, not SQL string literals");
            }
        }

        Map<String, Object> parameters = new LinkedHashMap<>();
        if (draft.parameters() != null) parameters.putAll(draft.parameters());
        for (Object value : parameters.values()) {
            boolean simple = value == null || value instanceof Number || value instanceof Boolean
                    || value instanceof LocalDate || (value instanceof String text && text.length() <= 500);
            if (!simple) {
                throw new AiModelException("SQL parameters must be simple values with a maximum length of 500 characters");
            }
        }

        Matcher parameterMatcher = PARAMETER.matcher(sql);
        Set<String> used = new java.util.LinkedHashSet<>();
        while (parameterMatcher.find()) used.add(parameterMatcher.group(1));
        if (used.contains("aiMaxRows")) parameters.put("aiMaxRows", maxRows);
        if (!parameters.keySet().equals(used)) {
            throw new AiModelException("SQL parameters do not exactly match the supplied values");
        }
        if (!used.containsAll(requiredParameters)) {
            throw new AiModelException("The query must include the current financial-year filter");
        }

        Matcher limitMatcher = LIMIT.matcher(sql);
        if (!limitMatcher.find()) {
            sql += " LIMIT :aiMaxRows";
            parameters.put("aiMaxRows", maxRows);
        } else {
            String limit = limitMatcher.group(1);
            if (limit.startsWith(":")) {
                Object value = parameters.get(limit.substring(1));
                if (value == null) throw new AiModelException("The LIMIT parameter is missing");
                int requested;
                try {
                    requested = Integer.parseInt(String.valueOf(value));
                } catch (NumberFormatException ex) {
                    throw new AiModelException("LIMIT must be an integer");
                }
                if (requested < 1 || requested > maxRows) throw new AiModelException("LIMIT must be between 1 and " + maxRows);
            } else if (Integer.parseInt(limit) > maxRows) {
                throw new AiModelException("LIMIT cannot exceed " + maxRows + " rows");
            }
        }
        return new ValidatedSql(sql, parameters);
    }

    public record ValidatedSql(String sql, Map<String, Object> parameters) { }
}