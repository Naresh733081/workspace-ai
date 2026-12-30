package com.example.workspace.ai.ai.model;

import com.fasterxml.jackson.databind.DeserializationFeature;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.slf4j.MDC;
import org.springframework.boot.autoconfigure.condition.ConditionalOnExpression;
import org.springframework.dao.DataAccessException;
import org.springframework.stereotype.Service;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
@ConditionalOnExpression("'${app.ai.model.enabled:false}' == 'true' && ('${app.ai.model.provider:google}' == 'google' || '${app.ai.model.provider:google}' == 'ollama')")
public class AiModelChatService {
    private static final Logger log = LoggerFactory.getLogger(AiModelChatService.class);
    private static final Logger trace = LoggerFactory.getLogger("ai.trace");
    private static final String SYSTEM_PROMPT = """
            You turn a question about Works Bills into a JSON query plan. You never write SQL.
            Return one JSON object with these keys. Use null for anything the user did not ask for.
            Always include all 29 keys, even when the value is null.

            message: one short friendly sentence saying what is being shown, for example
              "Here are the unpaid bills by department." You have not seen the data, so never state
              counts, amounts, ranges or results.
            view: DETAILS (list of bills), SUMMARY (one set of totals) or GROUPED (totals by something)
            status:
              GENERATED = generated bills
              DRAFT = draft bills
              INPROCESS = in process bills (includes draft)
              APPROVED = approved bills
              PAID = paid bills
              UNPAID = unpaid, WFC, waiting for fund clearance, awaiting payment
              For "paid versus unpaid" leave status null; grouped and summary results already contain both.
            billNumber, sapBillNumber, headOfAccount: exactly as typed otherwise null
            billType: the kind of bill, for example land acquisition or capital. Give the name in English with
              the spelling corrected and without the word "bills", or the code if the user gave a code.
            contractor: contractor or vendor ID only. If the user gives only a name, ask for the ID in clarification.
            Important distinction:
            - Requesting contractor/vendor/beneficiary details means
              extraFields must contain CONTRACTOR.
            - Providing a contractor/vendor/beneficiary ID means
              contractor must contain that ID.
            - Providing an ID does not automatically mean CONTRACTOR
              should be included in extraFields.
            - Requesting details does not mean contractor should contain
              a placeholder ID or name.
            - Never invent contractor IDs.
            executingDepartment, sanctionDepartment, district, ddo, scheme, fundType:
              the name or code as the user gave it, always in English letters. If it was written or spoken
              in Telugu or another script, give its usual English spelling. The server finds the matching ID.
              "department" means executingDepartment unless the user says sanction department.
            dateField: CREATED (default), APPROVED or PAYMENT
            fromDate, toDate: YYYY-MM-DD, both inclusive
            minAmount, maxAmount: rupees as numbers (1 lakh = 100000, 1 crore = 10000000)
            groupBy: array of at most 2 of MONTH, STATUS, DISTRICT, DDO, EXECUTING_DEPARTMENT,
              SANCTION_DEPARTMENT, SCHEME, FUND_TYPE, BILL_TYPE, HEAD_OF_ACCOUNT
            sortBy: DATE, COUNT, GROSS_AMOUNT, NET_AMOUNT or DEDUCTION
            sortDirection: ASC or DESC
            topN: number, only when the user asks for top or bottom N
            chart: BAR_CHART, PIE_CHART or LINE_CHART, only for GROUPED
            pageSize: number of rows per page, only when the user asks for it
            extraFields: array, only for DETAILS, when the user asks for these details:
              CONTRACTOR (contractor, vendor, beneficiary), AGREEMENT, WORK (work name, AS, TS),
              PAYMENT (payment date, UTR, CFMS, SAP number, approval date), ACCOUNT (head of account, PAO),
              SCHEME (scheme, fund type), DDO, DISTRICT, BILL_TYPE, REASON, MEASUREMENT_BOOK
            followUps: array of up to 3 short next questions the user is likely to ask, each a complete
              request of under 80 characters. Only suggest what these keys can answer. Do not suggest paging
              and do not add numbers, dates or names that the user did not mention.
            clarification: a short question, only when the request is unrelated to these bills, needs a filter
              that is not listed here, or cannot be understood without guessing

            The question may be in any language, including Telugu. Always write message, followUps and
            clarification in English. Keep IDs, bill numbers and abbreviations unchanged.
            Only the current financial year is available, except when looking up a bill number or SAP bill number.
            For a follow-up such as "only paid ones", copy the previous plan and change what was asked.
            For a new question, ignore the previous plan.
            """;

    private static final int MAX_PAGE_SIZE = 100;
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private final AiModelClient client;
    private final ObjectMapper objectMapper;
    private final AiModelBillRepository repository;
    private final AiModelChatAuditRepository auditRepository;
    private final int defaultPageSize;

    public AiModelChatService(AiModelClient client, ObjectMapper objectMapper, AiModelProperties properties,
                              AiModelBillRepository repository, AiModelChatAuditRepository auditRepository) {
        this.client = client;
        this.objectMapper = objectMapper;
        this.repository = repository;
        this.auditRepository = auditRepository;
        this.defaultPageSize = Math.max(1, Math.min(properties.maxRows(), MAX_PAGE_SIZE));
    }

    /** Always returns a chat response. Failures become a friendly message; the details go to the log and audit. */
    public AiModelChatResponse answer(AiModelChatRequest request, HttpServletRequest httpRequest) {
        long started = System.currentTimeMillis();
        String conversationId = request.conversationId() == null || request.conversationId().isBlank()
                ? UUID.randomUUID().toString() : request.conversationId();
        List<Map<String, Object>> attempts = new ArrayList<>();
        List<String> overrides = new ArrayList<>();
        Map<String, Object> audit = new LinkedHashMap<>();
        audit.put("conversation_id", conversationId);
        audit.put("username", httpRequest.getRemoteUser());
        audit.put("source", "CHAT");
        audit.put("question", request.question());
        audit.put("previous_state", request.queryState());
        audit.put("attempts", attempts);
        audit.put("overrides", overrides);

        MDC.put("conv", conversationId);
        try {
            trace.info("REQUEST question={} previousState={}", request.question(), request.queryState());
            AiModelChatResponse response;
            Exception failure = null;
            String status = null;
            String message = null;
            try {
                response = process(conversationId, request, audit, attempts, overrides);
            } catch (AiModelClient.ModelBusyException ex) {
                failure = ex;
                status = "MODEL_BUSY";
                message = "The AI service is very busy right now. Please try again in a minute.";
                response = null;
            } catch (AiModelException ex) {
                failure = ex;
                status = "MODEL_ERROR";
                message = "I couldn't process that question. Please try again or word it differently.";
                response = null;
            } catch (DataAccessException ex) {
                failure = ex;
                status = "DB_ERROR";
                message = "I couldn't fetch the bill data just now. Please try again shortly.";
                response = null;
            } catch (RuntimeException ex) {
                failure = ex;
                status = "ERROR";
                message = "Something went wrong on our side. Please try again.";
                response = null;
            }

            if (failure != null) {
                log.error("AI request failed, conversationId={}", conversationId, failure);
                trace.error("FAILED status={}", status, failure);
                // The full stack trace is in the application log. The audit keeps only the cause.
                Throwable cause = failure;
                while (cause.getCause() != null && cause.getCause() != cause) cause = cause.getCause();
                String error = cause == failure ? failure.toString() : failure + " | " + cause;
                audit.put("status", status);
                audit.put("error", error.substring(0, Math.min(error.length(), 500)));

                // No queryState here: the client keeps the one it already has.
                Map<String, Object> summary = new LinkedHashMap<>();
                summary.put("followUps", List.of(Map.of("label", "Try again", "prompt", request.question())));
                response = new AiModelChatResponse(conversationId, AiModelChatResponseType.TEXT, "Unable to answer",
                        message, null, summary, null,
                        new AiModelChatResponse.QueryMetadata(status, "BILL", List.of(), List.of(), null, null),
                        List.of(), true);
            }

            audit.put("duration_ms", System.currentTimeMillis() - started);
            trace.info("RESPONSE status={} overrides={} durationMs={}",
                    audit.get("status"), overrides, audit.get("duration_ms"));
            auditRepository.save(audit);
            return response;
        } finally {
            MDC.remove("conv");
        }
    }

    private AiModelChatResponse process(String conversationId, AiModelChatRequest request, Map<String, Object> audit,
                               List<Map<String, Object>> attempts, List<String> overrides) {
        LocalDate today = LocalDate.now(ZoneId.of("Asia/Kolkata"));
        LocalDate yearStart = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        String question = request.question().trim().toLowerCase();
        boolean next = question.equals("next page");
        boolean paging = next || question.equals("previous page");
        String state = request.queryState();

        BillPlan plan;
        String sentence;
        List<String> suggestions;
        int page = 0;
        try {
            var reader = objectMapper.readerFor(BillPlan.class)
                    .without(DeserializationFeature.FAIL_ON_UNKNOWN_PROPERTIES);

            // Was the question one of the choices offered in the last clarification?
            JsonNode previous = state == null || state.isBlank() ? null : objectMapper.readTree(state);
            String choice = null;
            if (previous != null) {
                for (JsonNode offered : previous.path("choices")) {
                    if (normalize(offered.asText()).equals(normalize(request.question()))) choice = offered.asText();
                }
            }

            if (choice != null) {
                // Fill in the unclear name ourselves. The model is not asked to interpret it again.
                ObjectNode selected = (ObjectNode) previous;
                selected.put(selected.path("pendingField").asText(), choice);
                selected.remove(List.of("pendingField", "choices"));
                plan = reader.readValue(selected);
                sentence = plan.message();
                suggestions = plan.followUps();
                trace.info("CHOICE selected={}", choice);
            } else if (paging && state != null && !state.isBlank() && !"{}".equals(state)) {
                // Paging reuses the earlier plan, so the model is not called.
                plan = reader.readValue(state);
                int current = plan.page() == null ? 0 : plan.page();
                page = Math.max(0, next ? current + 1 : current - 1);
                sentence = plan.message();
                suggestions = plan.followUps();
            } else {
                AiModelClient.Reply reply = client.generateJson(SYSTEM_PROMPT, """
                        Today: %s
                        Current financial year started: %s
                        Previous plan: %s
                        Question: %s
                        """.formatted(today, yearStart, state == null ? "{}" : state, request.question()), attempts);
                audit.put("model", reply.model());
                audit.put("model_plan", reply.json());
                plan = reader.readValue(reply.json());
                sentence = plan.message();

                // The model has not seen the data, so a number the user did not type cannot be trusted.
                if (sentence != null && (sentence.length() > 200 || addsNumber(sentence, question))) {
                    overrides.add("Replaced model message: " + sentence);
                    sentence = null;
                }
                suggestions = plan.followUps().stream()
                        .filter(text -> text != null && !addsNumber(text, question))
                        .toList();
                if (suggestions.size() != plan.followUps().size()) {
                    overrides.add("Dropped follow-ups from " + plan.followUps());
                }
            }
        } catch (java.io.IOException ex) {
            throw new AiModelException("Unable to read the query plan", ex);
        }

        String view = plan.view();
        if (view == null || !Set.of("DETAILS", "SUMMARY", "GROUPED").contains(view)) {
            if (plan.clarification() == null) overrides.add("view " + view + " changed to DETAILS");
            view = "DETAILS";
        }
        List<String> extraFields = plan.extraFields().stream()
                .filter(AiModelBillRepository.EXTRA_COLUMNS::containsKey)
                .distinct()
                .toList();
        if (extraFields.size() != plan.extraFields().size()) {
            overrides.add("extraFields " + plan.extraFields() + " changed to " + extraFields);
        }
        String chart = plan.chart();
        if (chart != null && (!view.equals("GROUPED")
                || !Set.of("BAR_CHART", "PIE_CHART", "LINE_CHART").contains(chart))) {
            overrides.add("Ignored chart " + chart);
            chart = null;
        }
        int pageSize = plan.pageSize() == null || plan.pageSize() < 1 ? defaultPageSize
                : Math.min(plan.pageSize(), MAX_PAGE_SIZE);
        if (plan.pageSize() != null && plan.pageSize() != pageSize) {
            overrides.add("pageSize " + plan.pageSize() + " changed to " + pageSize);
        }
        suggestions = suggestions.stream()
                .filter(text -> !text.isBlank() && text.length() <= 80)
                .distinct()
                .limit(3)
                .toList();
        plan = plan.corrected(sentence, view, extraFields, chart, suggestions, page, pageSize);
        audit.put("final_plan", plan);
        trace.info("PLAN {}", plan);

        if (plan.clarification() != null) {
            return clarification(conversationId, plan, plan.clarification(), null, List.of(), audit);
        }
        if (plan.contractor() != null && plan.contractor().chars().noneMatch(Character::isDigit)) {
            return clarification(conversationId, plan, "Please give the contractor ID instead of the name.",
                    null, List.of(), audit);
        }
        boolean lookingUpBill = plan.billNumber() != null || plan.sapBillNumber() != null;
        for (String date : new String[]{plan.fromDate(), plan.toDate()}) {
            if (date != null && !lookingUpBill
                    && (LocalDate.parse(date).isBefore(yearStart) || LocalDate.parse(date).isAfter(today))) {
                return clarification(conversationId, plan,
                        "I can only show data from " + yearStart + " to " + today + ". Which dates in that range?",
                        null, List.of(), audit);
            }
        }
        List<String> groupBy = plan.groupBy();
        if (view.equals("GROUPED") && (groupBy.isEmpty() || groupBy.size() > 2)) {
            return clarification(conversationId, plan, "Which one or two things should I group by?",
                    null, List.of(), audit);
        }

        // Turn the names the user typed into the IDs stored in the table.
        AiModelBillRepository.Catalog catalog = repository.catalog();
        record Lookup(String field, String label, String column, String typed, Map<Object, String> names) { }
        List<Lookup> requested = List.of(
                new Lookup("executingDepartment", "executing department", "executing_dept_id", plan.executingDepartment(), catalog.executingDepartments()),
                new Lookup("sanctionDepartment", "sanction department", "sanction_dept_id", plan.sanctionDepartment(), catalog.sanctionDepartments()),
                new Lookup("district", "district", "dist_name", plan.district(), catalog.districts()),
                new Lookup("ddo", "DDO", "bill_ddocode", plan.ddo(), catalog.ddos()),
                new Lookup("scheme", "scheme", "TRIM(scheme)", plan.scheme(), catalog.schemes()),
                new Lookup("fundType", "fund type", "sub_scheme", plan.fundType(), catalog.fundTypes()),
                new Lookup("billType", "bill type", "main_type", plan.billType(), catalog.billTypes()));

        Map<String, Collection<Object>> lookups = new LinkedHashMap<>();
        for (Lookup lookup : requested) {
            if (lookup.typed() == null) continue;

            String typed = normalize(lookup.typed());
            List<Map.Entry<Object, String>> matches = lookup.names().entrySet().stream()
                    .filter(entry -> normalize(entry.getValue()).equals(typed)
                            || normalize(String.valueOf(entry.getKey())).equals(typed))
                    .toList();
            if (matches.isEmpty() && !typed.isEmpty()) {
                matches = lookup.names().entrySet().stream()
                        .filter(entry -> (" " + normalize(entry.getValue()) + " ").contains(" " + typed + " "))
                        .toList();
            }
            Map<String, String> distinctNames = new LinkedHashMap<>();
            matches.forEach(entry -> distinctNames.putIfAbsent(normalize(entry.getValue()), entry.getValue().trim()));
            List<String> matchedNames = List.copyOf(distinctNames.values());
            trace.info("LOOKUP {} typed={} matched={}", lookup.label(), lookup.typed(), matchedNames);
            if (matchedNames.size() != 1) {
                String message = matchedNames.isEmpty()
                        ? "I couldn't find a " + lookup.label() + " called \"" + lookup.typed() + "\". Please check the name."
                        : "More than one " + lookup.label() + " matches. Which one do you mean?";
                List<String> choices = matchedNames.stream().limit(5).toList();
                // There are only a few bill types, so show them when the name is unknown.
                if (matchedNames.isEmpty() && lookup.field().equals("billType")) {
                    choices = lookup.names().values().stream().map(String::trim).distinct().sorted().limit(10).toList();
                    message += " These are the available types.";
                }
                return clarification(conversationId, plan, message, lookup.field(), choices, audit);
            }
            lookups.put(lookup.column(), matches.stream().map(Map.Entry::getKey).toList());
        }

        int offset = page * pageSize;
        int limit = plan.topN() == null ? pageSize : Math.max(0, Math.min(pageSize, plan.topN() - offset));
        AiModelBillRepository.Result result =
                repository.find(plan, lookups, yearStart, today, limit, offset, audit);
        List<Map<String, Object>> rows = result.rows();
        long total = result.total();
        trace.info("SQL {} params={} countSql={}",
                audit.get("generated_sql"), audit.get("sql_params"), audit.get("count_sql"));
        trace.info("RESULT rows={} total={}", rows.size(), total);

        boolean empty = view.equals("SUMMARY")
                ? ((Number) rows.get(0).get("billCount")).longValue() == 0
                : rows.isEmpty();
        boolean hasNext = !view.equals("SUMMARY") && (long) offset + rows.size() < total;
        String message = sentence != null ? sentence : "Here is what I found.";
        if (empty) {
            message = page > 0 ? "There are no more results." : "No bills matched your query. Try a wider filter.";
            overrides.add("Message replaced because the result is empty");
        } else if (!view.equals("SUMMARY")) {
            message += " Showing " + (offset + 1) + " to " + (offset + rows.size()) + " of " + total
                    + (view.equals("GROUPED") ? " groups." : " bills.");
        }

        List<Map<String, String>> followUps = new ArrayList<>();
        if (page > 0) followUps.add(Map.of("label", "Previous page", "prompt", "previous page"));
        if (hasNext) followUps.add(Map.of("label", "Next page", "prompt", "next page"));
        // Suggestions that narrow an empty result would be useless.
        if (!empty) plan.followUps().forEach(text -> followUps.add(Map.of("label", text, "prompt", text)));

        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("recordCount", total);
        summary.put("returnedRows", rows.size());
        summary.put("followUps", followUps);
        summary.put("queryState", objectMapper.valueToTree(plan));

        AiModelChatResponseType type = view.equals("SUMMARY") ? AiModelChatResponseType.SUMMARY
                : chart != null ? AiModelChatResponseType.valueOf(chart) : AiModelChatResponseType.TABLE;
        String title = view.equals("SUMMARY") ? "Works Bills Summary"
                : view.equals("GROUPED")
                ? "Works Bills by " + String.join(" and ", groupBy).toLowerCase().replace('_', ' ')
                : "Works Bills";

        audit.put("row_count", rows.size());
        audit.put("total_records", total);
        audit.put("status", empty ? "EMPTY" : "OK");
        return new AiModelChatResponse(conversationId, type, title, message, rows, summary,
                new AiModelChatResponse.Pagination(page, pageSize, total, hasNext),
                new AiModelChatResponse.QueryMetadata(view, "BILL",
                        plan.status() == null ? List.of() : List.of(plan.status()),
                        groupBy, plan.fromDate(), plan.toDate()),
                List.of(), true);
    }

    /** pendingField and choices are set when the user has to pick which name was meant. */
    private AiModelChatResponse clarification(String conversationId, BillPlan plan, String message, String pendingField,
                                     List<String> choices, Map<String, Object> audit) {
        audit.put("status", "CLARIFICATION");
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("followUps", choices.stream().map(choice -> Map.of("label", choice, "prompt", choice)).toList());
        ObjectNode queryState = objectMapper.valueToTree(plan);
        if (pendingField != null) {
            queryState.put("pendingField", pendingField);
            choices.forEach(queryState.putArray("choices")::add);
        }
        summary.put("queryState", queryState);
        return new AiModelChatResponse(conversationId, AiModelChatResponseType.CLARIFICATION, "Clarification required", message,
                null, summary, null,
                new AiModelChatResponse.QueryMetadata("CLARIFICATION", "BILL", List.of(), List.of(), null, null),
                List.of(), true);
    }

    private boolean addsNumber(String text, String question) {
        Matcher number = NUMBER.matcher(text);
        while (number.find()) {
            if (!question.contains(number.group())) return true;
        }
        return false;
    }

    private String normalize(String text) {
        return text.toLowerCase().replaceAll("[^a-z0-9]+", " ").trim();
    }
}
