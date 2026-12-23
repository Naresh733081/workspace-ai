package com.example.workspace.ai.ai;

import com.fasterxml.jackson.databind.JsonNode;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Turns the trace of one question into plain sentences: what the user asked, whether the language model was
 * used and what it said, what the rules took from the words, and what was changed or filled in on the way.
 */
final class Explainer {
    private Explainer() { }

    private static final Map<String, String> LABEL = Map.ofEntries(
            Map.entry("status", "Status"), Map.entry("district", "District"), Map.entry("ddo", "DDO"),
            Map.entry("exec", "Execution department"), Map.entry("sanction", "Sanction department"),
            Map.entry("scheme", "Scheme"), Map.entry("fundType", "Fund type"), Map.entry("hoa", "HOA"),
            Map.entry("billNumber", "Bill number"), Map.entry("sap", "SAP/CFMS bill number"), Map.entry("seq", "Bill sequence id"),
            Map.entry("vendor", "Vendor code"), Map.entry("billType", "Bill type"), Map.entry("minAmount", "Minimum amount"),
            Map.entry("maxAmount", "Maximum amount"), Map.entry("createdFrom", "Created from"), Map.entry("createdTo", "Created to"),
            Map.entry("paidFrom", "Paid from"), Map.entry("paidTo", "Paid to"), Map.entry("groupBy", "Grouping"),
            Map.entry("chart", "Chart"), Map.entry("intent", "Kind of answer"), Map.entry("pageSize", "Rows per page"),
            Map.entry("page", "Page"));

    static List<String> explain(JsonNode tr, String path) {
        List<String> out = new ArrayList<>();
        int n = 1;
        out.add(n++ + ". You asked: \u201c" + tr.path("question").asText() + "\u201d.");

        JsonNode screen = tr.path("screen");
        if (!screen.path("passed").asBoolean(true)) {
            out.add(n++ + ". I checked it before anything else and stopped: " + screen.path("message").asText() + ".");
            if (screen.path("choices").size() > 0) out.add("   I offered these instead: " + join(screen.path("choices")) + ".");
            out.add(n + ". Result: I did not run any query.");
            return out;
        }
        out.add(n++ + ". I checked it first. It is not a write request, the dates are inside this financial year, "
                + "and no value was ambiguous.");

        JsonNode unknown = tr.path("unknownWords");
        JsonNode rw = tr.path("modelRewrite");
        if (unknown.size() == 0) {
            out.add(n++ + ". I did not use the language model, because my rules recognised every word and number.");
        } else {
            out.add(n++ + ". These words or numbers matched no rule: " + join(unknown) + ".");
            if (rw.path("called").asBoolean(false)) {
                String line = "   I asked the language model to rewrite your question using only forms the rules understand.";
                if (rw.has("error")) {
                    out.add(line + " The call failed (" + rw.path("error").asText() + "), so I have no suggestion.");
                } else {
                    out.add(line + " It replied: \u201c" + rw.path("modelText").asText() + "\u201d.");
                    out.add(rw.path("accepted").asBoolean(false)
                            ? "   I re-checked that reply with the same rules and accepted it as a suggestion: \u201c" + rw.path("suggestion").asText() + "\u201d."
                            : "   I rejected that reply: " + rw.path("reason").asText() + ".");
                }
            }
            out.add(n++ + ". I did not guess. I asked you to rephrase instead of answering a different question.");
        }

        List<String> taken = new ArrayList<>(), changed = new ArrayList<>();
        for (JsonNode s : tr.path("ruleSteps")) {
            String field = s.path("field").asText(), value = s.path("value").asText(), why = s.path("because").asText();
            if (field.equals("previousQuestion")) {
                if (value.equals("used")) out.add(n++ + ". This looked like a follow-up, so I started from your earlier filters.");
                else if (value.equals("ignored")) out.add(n++ + ". I treated it as a new question and did not reuse earlier filters.");
                continue;
            }
            String label = LABEL.getOrDefault(field, field);
            if (value.contains("(dropped)") || why.startsWith("capitals restored") || why.startsWith("default") || why.contains("previous question")
                    || why.contains("limited to 100") || why.startsWith("(")) {
                changed.add("   - " + label + ": " + value + ". " + capital(why) + ".");
            } else {
                taken.add("   - " + label + " = " + value + ". " + capital(why) + ".");
            }
        }
        if (!taken.isEmpty()) { out.add(n++ + ". What my rules took from your words:"); out.addAll(taken); }
        if (!changed.isEmpty()) { out.add(n++ + ". What I filled in or changed for you:"); out.addAll(changed); }
        for (JsonNode w : tr.path("warnings")) out.add("   Note: " + w.asText() + ".");

        out.add(n + ". Result: " + ("EXECUTE".equals(path)
                ? "I ran the query for \u201c" + tr.path("understoodAs").asText() + "\u201d."
                : "I asked you to clarify instead of running a query."));
        return out;
    }

    private static String join(JsonNode array) {
        List<String> items = new ArrayList<>();
        array.forEach(x -> items.add(x.asText()));
        return String.join(", ", items);
    }

    private static String capital(String s) { return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1); }
}