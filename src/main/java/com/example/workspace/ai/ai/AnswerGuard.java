package com.example.workspace.ai.ai;

import java.time.LocalDate;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Finds words the rules did not understand (so we ask instead of guessing) and builds clickable follow-ups. */
public final class AnswerGuard {
    private AnswerGuard() { }

    private static final Pattern KNOWN = Pattern.compile("^(show|list|fetch|display|get|give|send|me|us|the|a|an|of|for|in|on|to|from|with|and|or|by|is|are|was|were|be|been|all|any|that|this|those|these|them|it|only|now|also|what|which|how|many|much|total|count|number|sum|amounts?|bills?|paid|unpaid|pending|approved|generated|process|inprocess|ddos?|code|id|departments?|dept|execution|executing|exec|sanction|sanctioning|districts?|schemes?|fund|types?|hoa|head|account|vendor|contractor|status|wise|each|per|against|group|grouped|distribution|breakdown|chart|pie|bar|line|trend|monthly|months?|top|highest|lowest|most|least|rank|ranking|bottom|compare|comparison|vs|versus|above|over|below|under|more|less|than|between|at|upto|up|lakhs?|lacs?|crores?|cr|thousand|k|rs|today|yesterday|last|this|week|days?|past|first|second|third|fourth|quarter|q[1-4]|not|yet|waiting|payment|wfc|pend\\w*ng|seq|sequence|sap|page|remove|clear|filter|about|same|net|gross|deductions?|records?|details?|please|can|you|hain|hai|batao|mujhe|sabhi|koncham|cheppandi|ivvandi|could|would|should|kind|kindly|enough|still|really|just|very|actually|thanks|thank|ok|okay|hi|hello|hey|pls|plz|currently|latest|recent|newest|oldest|earliest|size|rows|results|items|since|before|after|until|till|onwards|onward|billno|billnum|billnumber|no|num|cfms|as|into|i|want|see|need|my|our|would|like|tell|find|check|whether|if|but|so|then|kitne|entha|dikhao|chupinchandi|jan\\w*|feb\\w*|mar\\w*|apr\\w*|may|june?|july?|aug\\w*|sep\\w*|oct\\w*|nov\\w*|dec\\w*|date|dates|created|raised|financial|year|fy|summary|ones?|have|has|do|does|there|where|when|made|done|pay|rupees?|inr|s)$");

    /** Words and numbers in the question that no rule used. Anything returned here means "ask, don't guess". */
    public static List<String> leftover(String question, AiQueryPlan plan, Collection<String> names) {
        String t = " " + question.toLowerCase().replaceAll("(?<=\\d),(?=\\d)", "") + " ";
        for (String n : names.stream().filter(n -> n != null && !n.isBlank()).sorted(Comparator.comparingInt(String::length).reversed()).toList())
            t = t.replace(n.trim().toLowerCase(), " ");
        List<String> used = new ArrayList<>();
        AiQueryPlan.Filters f = plan.filters();
        Collections.addAll(used, f.district(), f.ddo(), f.executingDepartment(), f.sanctionDepartment(), f.scheme(), f.fundType(),
                f.billType(), f.hoa(), f.vendorCode(), f.minAmount(), f.maxAmount());
        if (plan.identifiers() != null) Collections.addAll(used, plan.identifiers().billNumber(), plan.identifiers().sapBillNumber(), plan.identifiers().billSeqId());
        for (String v : used.stream().filter(v -> v != null && !v.isBlank()).sorted(Comparator.comparingInt(String::length).reversed()).toList())
            t = t.replace(v.toLowerCase(), " ");
        String month = "(?:jan|feb|mar|apr|may|jun|jul|aug|sep|oct|nov|dec)[a-z]*";
        for (String r : new String[]{
                "\\d{4}-\\d{2}-\\d{2}", "\\d{1,2}[-/]\\d{1,2}[-/]\\d{4}",
                "\\d{1,2}(?:st|nd|rd|th)?\\s+" + month + "(?:\\s+20\\d\\d)?", month + "\\s+\\d{1,2}(?:st|nd|rd|th)?\\b",
                "(?:financial year|fy)\\s*20\\d\\d(?:-\\d\\d)?", "\\b20\\d\\d-\\d\\d\\b",
                "\\d+(?:\\.\\d+)?\\s*(?:lakhs?|lacs?|crores?|cr|thousand|k)\\b",
                "\\b(?:top|lowest|bottom|highest|latest|first|last|past)\\s+\\d+", "\\bpage\\s+\\d+",
                "\\d+\\s*(?:rows?|records?|bills?|results?|items?)?\\s*(?:per|a|each)\\s*page", "\\bpage\\s*size\\s*(?:of|is|=|:)?\\s*\\d+",
                "\\b(?:show|list|fetch|display|get)\\s+(?:me\\s+)?\\d+\\s+(?:bills|rows|records)", "\\bq[1-4]\\b"}) {
            t = t.replaceAll(r, " ");
        }
        Set<String> out = new LinkedHashSet<>();
        Matcher nums = Pattern.compile("\\d+").matcher(t);
        while (nums.find()) out.add(nums.group());
        for (String w : t.replaceAll("[0-9]+", " ").split("[^a-z]+")) if (w.length() > 1 && !KNOWN.matcher(w).matches()) out.add(w);
        return new ArrayList<>(out);
    }

    // ---- turning a plan back into a plain sentence the user can read and edit ----

    private static final Map<String, String> DIM = Map.of("MONTH", "month", "DISTRICT", "district", "DDO", "ddo",
            "EXECUTING_DEPARTMENT", "execution department", "SANCTION_DEPARTMENT", "sanction department",
            "SCHEME", "scheme", "FUND_TYPE", "fund type", "BILL_TYPE", "bill type", "HOA", "hoa", "STATUS", "bill status");
    private static final Map<String, String> STATUS = Map.of("UNPAID", "unpaid ", "PAID", "paid ", "APPROVED", "approved ",
            "INPROCESS", "in process ", "GENERATED", "generated ");
    private static final Map<String, String> METRIC = Map.of("COUNT", "bill count", "GROSS_AMOUNT", "gross amount",
            "NET_AMOUNT", "net amount", "DEDUCTION", "deduction");
    private static final Map<String, String> CHART = Map.of("PIE_CHART", "pie chart", "LINE_CHART", "line chart");

    record Parts(String status, List<String> groups, LinkedHashMap<String, String> values, int page,
                 String metric, Integer top, String chart, String lead) {
        Parts copy() { return new Parts(status, new ArrayList<>(groups), new LinkedHashMap<>(values), page, metric, top, chart, lead); }
        Parts with(String status, int page, String metric, Integer top, String chart, String lead) {
            return new Parts(status, new ArrayList<>(groups), new LinkedHashMap<>(values), page, metric, top, chart, lead);
        }
    }

    static Parts parts(AiQueryPlan p, LocalDate fyStart, LocalDate today, Integer top) {
        AiQueryPlan.Filters f = p.filters();
        LinkedHashMap<String, String> v = new LinkedHashMap<>();
        put(v, "district", f.district()); put(v, "ddo", f.ddo());
        put(v, "execution department", f.executingDepartment()); put(v, "sanction department", f.sanctionDepartment());
        put(v, "scheme", f.scheme()); put(v, "fund type", f.fundType()); put(v, "bill type", f.billType());
        put(v, "hoa", f.hoa()); put(v, "vendor", f.vendorCode());
        put(v, "above", f.minAmount()); put(v, "below", f.maxAmount());
        if ("BILL_DETAILS".equals(p.intent()) && p.pageSize() != null && p.pageSize() != 20) put(v, "per page", String.valueOf(p.pageSize()));
        if (p.identifiers() != null) { put(v, "bill", p.identifiers().billNumber()); put(v, "sap bill", p.identifiers().sapBillNumber()); }
        boolean custom = (f.fromDate() != null && !f.fromDate().equals(fyStart.toString()))
                || (f.toDate() != null && !f.toDate().equals(today.toString()));
        if (custom) put(v, "dates", "from " + f.fromDate() + " to " + f.toDate());
        if (f.paidFromDate() != null) put(v, "paid", "from " + f.paidFromDate() + " to " + f.paidToDate());
        String status = f.status() == null || f.status().isEmpty() ? null : f.status().get(0);
        List<String> g = p.groupBy() == null ? List.of() : p.groupBy().stream().map(x -> DIM.getOrDefault(x, "")).toList();
        String metric = !g.isEmpty() && p.sort() != null && METRIC.containsKey(p.sort().field()) ? p.sort().field() : null;
        String chart = !g.isEmpty() ? CHART.get(p.responseType()) : null;
        return new Parts(status, new ArrayList<>(g), v, 0, metric, g.isEmpty() ? null : top, chart, "show");
    }

    private static void put(Map<String, String> m, String k, String v) { if (v != null && !v.isBlank()) m.put(k, v); }

    static String sentence(Parts p) {
        StringBuilder s = new StringBuilder(p.lead()).append(' ').append(STATUS.getOrDefault(String.valueOf(p.status()), ""));
        boolean ranked = p.top() != null && !p.groups().isEmpty();
        if (ranked) s.append("top ").append(p.top()).append(' ').append(p.groups().get(0));
        else s.append("bills");
        if (!ranked) for (String g : p.groups()) s.append(" by ").append(g);
        if (p.metric() != null && !"COUNT".equals(p.metric())) s.append(" by ").append(METRIC.get(p.metric()));
        p.values().forEach((k, v) -> {
            switch (k) {
                case "above", "below" -> s.append(' ').append(k).append(' ').append(v);
                case "bill", "dates" -> s.append(' ').append(v);
                case "per page" -> s.append(' ').append(v).append(" per page");
                case "sap bill" -> s.append(" sap bill no ").append(v);
                case "paid" -> s.append(" paid ").append(v);
                case "scheme", "fund type" -> s.append(" for ").append(k).append(v.contains(" ") ? " \"" + v + "\"" : " " + v);
                default -> s.append(" for ").append(k).append(' ').append(v);
            }
        });
        if (p.chart() != null) s.append(" as ").append(p.chart());
        if (p.page() > 0) s.append(" page ").append(p.page());
        return s.toString();
    }

    private static Map<String, String> fu(String label, String prompt) { return Map.of("label", label, "prompt", prompt); }

    /** Next steps that depend on what was asked. The UI puts the prompt in the box so the user can edit it first. */
    public static List<Map<String, String>> followUps(AiQueryPlan plan, long total, boolean zeroRows, LocalDate today, Integer top) {
        LocalDate fy = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        Parts b = parts(plan, fy, today, top);
        LinkedHashMap<String, Map<String, String>> out = new LinkedHashMap<>();
        java.util.function.Consumer<Map<String, String>> add = m -> out.putIfAbsent(m.get("prompt"), m);
        if (zeroRows) {
            if (b.status() != null) add.accept(fu("Any status", sentence(b.with(null, 0, b.metric(), b.top(), b.chart(), b.lead()))));
            for (String key : b.values().keySet()) { if (key.equals("per page")) continue; Parts p = b.copy(); p.values().remove(key); add.accept(fu("Without " + key, sentence(p))); }
            return out.values().stream().limit(4).toList();
        }
        List<String> others = new ArrayList<>();
        for (String d : List.of("district", "execution department", "sanction department", "ddo", "scheme", "bill status", "month")) {
            if (!b.groups().contains(d) && !b.values().containsKey(d)) others.add(d);
        }
        if (!b.groups().isEmpty()) {
            String cur = b.metric() == null ? "COUNT" : b.metric();
            for (String m : List.of("GROSS_AMOUNT", "NET_AMOUNT", "COUNT")) {
                if (!m.equals(cur)) add.accept(fu("By " + METRIC.get(m), sentence(b.with(b.status(), 0, m, b.top(), b.chart(), b.lead()))));
            }
            if (b.groups().size() == 1 && !(b.top() != null && b.top() == 5)) {
                add.accept(fu("Top 5", sentence(b.with(b.status(), 0, b.metric(), 5, b.chart(), b.lead()))));
            }
            if (b.groups().size() == 1 && b.top() != null && b.top() != 10) {
                add.accept(fu("Top 10", sentence(b.with(b.status(), 0, b.metric(), 10, b.chart(), b.lead()))));
            }
            add.accept(fu(b.chart() == null || !b.chart().startsWith("pie") ? "As pie chart" : "As bar chart",
                    sentence(b.with(b.status(), 0, b.metric(), b.top(), b.chart() == null || !b.chart().startsWith("pie") ? "pie chart" : "bar chart", b.lead()))));
            if (b.status() == null) add.accept(fu("Only unpaid", sentence(b.with("UNPAID", 0, b.metric(), b.top(), b.chart(), b.lead()))));
            for (String d : others.stream().limit(2).toList()) {
                Parts p = b.copy(); p.groups().clear(); p.groups().add(d);
                add.accept(fu("By " + d, sentence(new Parts(b.status(), p.groups(), p.values(), 0, b.metric(), b.top() == null ? null : b.top(), b.chart(), b.lead()))));
            }
            Parts rows = b.copy(); rows.groups().clear();
            add.accept(fu("Show the bills", sentence(new Parts(b.status(), rows.groups(), rows.values(), 0, null, null, null, "show"))));
        } else {
            if (plan.pageSize() != null && total > (long) (plan.page() + 1) * plan.pageSize()) {
                add.accept(fu("Next page", sentence(new Parts(b.status(), b.groups(), b.values(), plan.page() + 2, null, null, null, "show"))));
            }
            if (b.status() == null) {
                add.accept(fu("Only unpaid", sentence(new Parts("UNPAID", b.groups(), b.values(), 0, null, null, null, "show"))));
                add.accept(fu("Only paid", sentence(new Parts("PAID", b.groups(), b.values(), 0, null, null, null, "show"))));
            }
            add.accept(fu("Highest gross amount first", sentence(b) + " highest gross amount first"));
            add.accept(fu("Total count and amount", sentence(b.with(b.status(), 0, null, null, null, "show total"))));
            for (String d : others.stream().limit(2).toList()) {
                Parts p = b.copy(); p.groups().add(d);
                add.accept(fu("Group by " + d, sentence(new Parts(b.status(), p.groups(), p.values(), 0, null, null, null, "show"))));
            }
        }
        return out.values().stream().limit(5).toList();
    }

    /** A long number nobody could place: offer the kinds of ID it could be, judged by its length. */
    public static List<String> numberChoices(List<String> unknown) {
        List<String> out = new ArrayList<>();
        for (String n : unknown) {
            if (!n.matches("\\d+")) continue;
            if (n.length() >= 8) out.add("show sap bill no " + n);
            if (n.length() == 11) out.add("show bills for ddo " + n);
            if (n.length() == 10) out.add("show bills for vendor " + n);
            if (n.length() >= 11) out.add("show bills for hoa " + n);
        }
        return out;
    }

    /** Suggestions when the user asked for dates outside the current financial year. */
    public static List<Map<String, String>> dateFollowUps(LocalDate today) {
        LocalDate fy = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        return List.of(fu("Current financial year", "show bills from " + fy + " to " + today),
                fu("This month", "show bills this month"), fu("Last month", "show bills last month"),
                fu("Last 30 days", "show bills last 30 days"));
    }

    /** "Did you mean ...?" for a question that was only partly understood. */
    public static List<Map<String, String>> didYouMean(AiQueryPlan plan, LocalDate today) {
        LocalDate fy = LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
        Parts p = parts(plan, fy, today, null);
        boolean any = p.status() != null || !p.values().isEmpty() || !p.groups().isEmpty();
        return any ? List.of(fu("Did you mean: " + sentence(p), sentence(p))) : List.of();
    }
}