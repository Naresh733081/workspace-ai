package com.example.workspace.ai.ai;

import java.math.BigDecimal;
import java.time.DateTimeException;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the query plan from the question itself, with no model involved. Anything it cannot place is left for
 * {@link AnswerGuard#leftover} to catch, so the assistant asks instead of guessing. No Spring dependencies.
 */
public final class QueryRules {

    /** Names that exist in the database, so people can type them instead of IDs. */
    public record Catalog(List<String> districts, List<String> schemes, List<String> fundTypes,
                          Map<String, String> execDepts, Map<String, String> sanctionDepts) {
        public static Catalog empty() { return new Catalog(List.of(), List.of(), List.of(), Map.of(), Map.of()); }

        public List<String> names() {
            List<String> all = new ArrayList<>(districts);
            all.addAll(schemes); all.addAll(fundTypes); all.addAll(execDepts.keySet()); all.addAll(sanctionDepts.keySet());
            return all;
        }
    }

    private static final String VAGUE_MSG = "Which bills do you mean? Tell me a status, district, DDO, department, month or bill number.";
    private static final String MONTHS = "jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may(?! i\\b)|june?|july?|aug(?:ust)?"
            + "|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?";
    private static final List<String> ABBR = List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");
    private static final String DOMAIN = "\\b(bills?|paid|unpaid|pending|approved|ddos?|departments?|dept|districts?|schemes?"
            + "|amount|pay|payments?|bill ?(?:no|num\\w*)|cfms|sap|vendor|contractor|hoa|head of account|sanction|wfc|status|fund type)\\b";
    private static final String FOLLOW_UP = "\\b(now|only|them|that|those|these|and for|what about|also|remove|clear|same)\\b";
    private static final Set<String> STOP = Set.of("wise", "by", "for", "of", "in", "and", "the", "bills", "bill",
            "above", "below", "with", "is", "name", "under", "count", "amount", "each", "per", "all", "show", "list");

    private QueryRules() { }

    // ------------------------------------------------------------------
    // Step 1: refuse or ask before doing anything
    // ------------------------------------------------------------------

    /** Returns a rejection plan (UNSUPPORTED / CLARIFICATION / choices), or null if the question can be answered. */
    public static AiQueryPlan screen(String question, AiQueryPlan previous, LocalDate today, Catalog cat) {
        String t = norm(question);
        LocalDate fyS = fyStart(today);
        if (has(t, "(?:^(?:please |can you )?|;\\s*)(?:delete|drop|truncate|update|insert|alter|mark)\\b")
                || has(t, "\\bselect\\b.*\\bfrom\\b|\\bignore\\b.*\\binstructions\\b")
                || has(t, "\\b(weather|joke|salary|employees?|agreements?)\\b|\\bcontractors? list\\b|\\blist of contractors\\b")) {
            return reject("UNSUPPORTED", "I can only read and report current financial-year Works Bills.", "TEXT", List.of());
        }
        Matcher fy = find(t, "\\b(?:financial year|fy)\\s*(20\\d\\d)");
        Matcher fy2 = find(t, "(?<![\\d-])(20\\d\\d)-(\\d\\d)(?![\\d-])");
        boolean oldFy = (fy != null && Integer.parseInt(fy.group(1)) != fyS.getYear())
                || (fy2 != null && fy2.group(2).equals(String.format("%02d", (Integer.parseInt(fy2.group(1)) + 1) % 100))
                && Integer.parseInt(fy2.group(1)) != fyS.getYear());
        LocalDate[] asked = dates(t, fyS, today);
        if (oldFy || (asked != null && ((asked[1] != null && asked[1].isBefore(fyS))
                || (asked[0] != null && (asked[0].isAfter(today) || asked[0].isBefore(fyS)))))) {
            return reject("CLARIFICATION", "Only the current financial year (" + fyS + " to " + today
                    + ") is available. Ask for dates inside it.", "DATE_RANGE", List.of());
        }
        if (has(t, "\\b(except|excluding|other than|not in|not from)\\b")) {
            return reject("CLARIFICATION", "I can't exclude values yet. Which bills should I include?", "TEXT", List.of());
        }
        String g = t.replaceAll("[^a-z0-9]+", " ").trim();
        boolean ranking = has(g, "\\b(top|highest|lowest|most|least|rank|ranking|bottom)\\b");
        boolean chart = has(g, "\\b(pie|line|trend|bar|chart|graph)\\b");
        if (groups(g, ranking || chart, false).size() > 2) {
            return reject("CLARIFICATION", "I can group by at most two things at once, for example month and status. Which two?", "TEXT", List.of());
        }
        List<String> ds = districtsIn(t, cat);
        if (ds.size() > 1) {
            List<String> choices = new ArrayList<>();
            ds.forEach(d -> choices.add("show bills for district " + d));
            choices.add("show bills by district");
            return reject("CLARIFICATION", "I can filter one district at a time. Which one?", "CHOICES", choices);
        }
        for (String[] kind : new String[][]{{"ddo", "\\bddo(?: code)?\\s*[:=]?\\s*(\\d{11,})"},
                {"execution department", "(?<!sanction )(?<!sanctioning )\\b(?:department|dept)(?: id| code)?(?: is)?\\s*[:=]?\\s*(\\d+)"},
                {"sanction department", "\\bsanction(?:ing)? (?:department|dept)(?: id| code)?(?: is)?\\s*[:=]?\\s*(\\d+)"}}) {
            Set<String> values = all(t, kind[1]);
            if (values.size() > 1) {
                List<String> choices = new ArrayList<>();
                values.forEach(v -> choices.add("show bills for " + kind[0] + " " + v));
                return reject("CLARIFICATION", "I can filter one " + kind[0] + " at a time. Which one?", "CHOICES", choices);
            }
        }
        if (has(t, "\\bthe other one\\b") || has(t, "^(show|get|give|send)( me)?( the| that)? (details|report)$")
                || (previous == null && !has(t, DOMAIN) && ds.isEmpty())) {
            return reject("CLARIFICATION", VAGUE_MSG, "TEXT", List.of());
        }
        return null;
    }

    // ------------------------------------------------------------------
    // Step 2: build the plan
    // ------------------------------------------------------------------

    public static AiQueryPlan apply(String question, AiQueryPlan model, AiQueryPlan previous, Catalog cat,
                                    LocalDate today, List<String> warnings) {
        return apply(question, model, previous, cat, today, warnings, null);
    }

    /** Same, and when {@code steps} is given, every value is recorded with the words it came from and the rule that took it. */
    public static AiQueryPlan apply(String question, AiQueryPlan model, AiQueryPlan previous, Catalog cat,
                                    LocalDate today, List<String> warnings, List<Map<String, String>> steps) {
        String q = question == null ? "" : question;
        String t = norm(q);
        AiQueryPlan prev = previous != null && (has(t, FOLLOW_UP) || !has(t, "\\bbills?\\b")) ? previous : null;
        note(steps, "previousQuestion", previous == null ? "none" : prev != null ? "used" : "ignored",
                previous == null ? "no earlier question" : prev != null ? "the question has a follow-up word or does not mention bills, so earlier filters carry over"
                        : "the question mentions bills and has no follow-up word, so it is treated as new");
        AiQueryPlan.Filters pf = prev == null ? null : prev.filters();
        LocalDate fyS = fyStart(today);

        // ---- identifiers and codes: only what is literally in the question ----
        String billNo = grab(steps, "billNo", t, "(?<![\\d-])(20\\d\\d-\\d{6,})(?![\\d-])", "bill number with a hyphen: year, hyphen, 6 or more digits");
        if (has(t, "\\b(financial year|fy)\\b") && billNo != null) { note(steps, "billNumber", "(dropped)", "the question says financial year, so this is a year, not a bill"); billNo = null; }
        if (billNo != null && billNo.matches("20\\d\\d-\\d\\d")
                && billNo.substring(5).equals(String.format("%02d", (Integer.parseInt(billNo.substring(0, 4)) + 1) % 100))) billNo = null;
        // A number after "sap" / "cfms" is a SAP bill number whatever its format; long plain digits after "bill no" are too.
        String sap = grab(steps, "sap", t, "\\b(?:sap|cfms)\\s*(?:bill)?\\s*(?:number|no|num|id)?\\s*[:=]?\\s*([0-9][0-9a-z-]{7,})", "number after the word sap or cfms (at least 8 characters)");
        if (sap != null && sap.equals(billNo)) { note(steps, "billNumber", "(dropped)", "same number was already taken as the SAP bill number"); billNo = null; }
        String seq = grab(steps, "seq", t, "\\bbill seq(?:uence)? id\\s*[:=]?\\s*(\\d+)", "number after 'bill seq id'");
        String vendor = grab(steps, "vendor", t, "\\b(?:vendor|contractor)(?: code| id)?\\s*[:=]?\\s*(\\d{10})(?!\\d)", "exactly 10 digits after vendor or contractor");
        String ddo = grab(steps, "ddo", t, "\\bddo(?: code)?\\s*[:=]?\\s*(\\d{11,})", "at least 11 digits after ddo");
        String sanction = grab(steps, "sanction", t, "\\bsanction(?:ing)? (?:department|dept)(?: id| code)?(?: is)?\\s*[:=]?\\s*(\\d+)", "number after 'sanction department'");
        String exec = grab(steps, "exec", t, "(?<!sanction )(?<!sanctioning )\\b(?:department|dept)(?: id| code)?(?: is)?\\s*[:=]?\\s*(\\d+)", "number after 'department' (execution)");
        String hoa = grab(steps, "hoa", t, "\\b(?:hoa|head of account)\\s*[:=]?\\s*([0-9][0-9a-z-]{10,})", "at least 11 characters after hoa or head of account");
        String billType = grab(steps, "billType", t, "\\bbill type\\s*[:=]?\\s*(\\d+)", "number after 'bill type'");
        // bill_no can also be plain digits (11 or more): "show bill 202672239673", "bill no 202672239673".
        // Only right after the word "bill", and never a number another rule already used.
        if (billNo == null) {
            String plain = grab(steps, "billNumber", t, "\\bbills?(?:\\s+(?:no|number|num))?\\s*[:=#]?\\s*(\\d{11,})(?![\\d-])", "11 or more plain digits right after the word bill");
            if (plain != null && !plain.equals(sap) && !plain.equals(ddo) && !plain.equals(vendor)
                    && !plain.equals(hoa) && !plain.equals(seq)) billNo = plain;
        }
        // keep the letters exactly as typed: the database compares HOA and bill numbers with their capitals
        billNo = restore(steps, "billNumber", q, billNo); sap = restore(steps, "sap", q, sap); seq = restore(steps, "seq", q, seq);
        vendor = restore(steps, "vendor", q, vendor); ddo = restore(steps, "ddo", q, ddo); hoa = restore(steps, "hoa", q, hoa);

        // ---- names from the database ----
        List<String> ds = districtsIn(t, cat);
        String district = ds.isEmpty() ? null : ds.get(0);
        String scheme = or(quoted(q, "scheme"), or(known(t, cat.schemes()),
                canon(name(q, "\\bscheme\\s+([A-Za-z][\\w-]*)", "\\b([A-Z][A-Z0-9_-]{2,})\\s+scheme\\b"), cat.schemes())));
        String fundType = or(quoted(q, "fund type"), or(known(t, cat.fundTypes()),
                canon(name(q, "\\bfund type\\s+([A-Za-z][\\w-]*)", null), cat.fundTypes())));
        String execName = byName(t, cat.execDepts()), sanName = byName(t, cat.sanctionDepts());
        boolean sanWord = has(t, "\\bsanction");
        if (sanction == null && sanName != null && (sanWord || execName == null)) { sanction = sanName; note(steps, "sanction", sanName, "a sanction department name from the database list was found in the question"); }
        if (exec == null && execName != null && !(sanWord && sanName != null)) { exec = execName; note(steps, "exec", execName, "an execution department name from the database list was found in the question"); }
        note(steps, "district", district, "district name from the database list found in the question");
        note(steps, "scheme", scheme, "scheme: quoted, found in the database list, or typed after the word scheme");
        note(steps, "fundType", fundType, "fund type: quoted, found in the database list, or typed after the words fund type");

        // ---- amounts ----
        String min = null, max = null;
        String num = "(\\d[\\d,]*(?:\\.\\d+)?)(?![\\d-])\\s*(lakhs?|lacs?|crores?|cr|thousand|k)?\\b";
        Matcher between = find(t, "\\bbetween\\s+" + num + "\\s+and\\s+" + num);
        if (between != null) {
            min = amount(between.group(1), between.group(2) == null ? between.group(4) : between.group(2));
            max = amount(between.group(3), between.group(4));
        } else {
            Matcher m = find(t, "(?:\\b(?:above|over|more than|greater than|at least)|>)\\s*(?:rs\\.?\\s*)?" + num);
            if (m != null) min = amount(m.group(1), m.group(2));
            m = find(t, "(?:\\b(?:below|less than|under|up ?to|at most)|<)\\s*(?:rs\\.?\\s*)?" + num);
            if (m != null) max = amount(m.group(1), m.group(2));
        }

        note(steps, "minAmount", min, "amount words (above, over, more than, between) with lakh / crore / thousand converted to rupees");
        note(steps, "maxAmount", max, "amount words (below, under, up to, between) with lakh / crore / thousand converted to rupees");

        // ---- dates ----
        LocalDate[] range = dates(t, fyS, today);
        boolean paidDate = range != null && has(t, "\\bpaid (between|in|on|from|since|before|during|last|this|today|yesterday)\\b");
        String from = fyS.toString(), to = today.toString(), paidFrom = null, paidTo = null;
        if (paidDate) {
            paidFrom = str(range[0]);
            paidTo = str(range[1]);
        } else if (range != null) {
            if (range[0] != null) from = str(range[0].isBefore(fyS) ? fyS : range[0]);
            if (range[1] != null) to = str(range[1].isAfter(today) ? today : range[1]);
        } else if (pf != null) {
            // the client sends this back, so it is checked like any other input
            from = or(validDate(pf.fromDate(), fyS, today), from);
            to = or(validDate(pf.toDate(), fyS, today), to);
            paidFrom = validDate(pf.paidFromDate(), fyS, today);
            paidTo = validDate(pf.paidToDate(), fyS, today);
        }
        if ((billNo != null || sap != null || seq != null) && range == null && pf == null) {
            from = null;   // looking up one specific bill is not limited to the current financial year
            to = null;
        }

        note(steps, "createdFrom", from, paidDate ? "(paid dates were asked, so the created date keeps its default)" : range != null ? "date words in the question" : pf != null ? "taken from the previous question after checking it is inside this financial year" : "default: start of the current financial year");
        note(steps, "createdTo", to, range != null && !paidDate ? "date words in the question" : pf != null ? "taken from the previous question after checking it" : "default: today");
        note(steps, "paidFrom", paidFrom, "dates after the words paid in / paid from");
        note(steps, "paidTo", paidTo, "dates after the words paid in / paid from");

        // ---- status ----
        List<String> why = new ArrayList<>();
        List<String> status = status(t, why);
        note(steps, "status", status == null ? null : String.join(",", status), why.isEmpty() ? "" : why.get(0));
        if (status == null) note(steps, "status", pf != null && pf.status() != null && !pf.status().isEmpty() ? String.join(",", pf.status()) + " (inherited)" : null, "no status word, so the earlier status carries over");
        status = status(t);
        if (status == null) status = pf == null || pf.status() == null ? List.of() : pf.status();

        // ---- follow-up inheritance ----
        if (pf != null) {
            district = or(district, pf.district());
            ddo = or(ddo, pf.ddo());
            exec = or(exec, pf.executingDepartment());
            sanction = or(sanction, pf.sanctionDepartment());
            scheme = or(scheme, pf.scheme());
            fundType = or(fundType, pf.fundType());
            billType = or(billType, pf.billType());
            hoa = or(hoa, pf.hoa());
            vendor = or(vendor, pf.vendorCode());
            min = or(min, validAmount(pf.minAmount()));
            max = or(max, validAmount(pf.maxAmount()));
        }

        // ---- grouping, intent, chart ----
        String g = t.replaceAll("[^a-z0-9]+", " ").trim();
        boolean ranking = has(g, "\\b(top|highest|lowest|most|least|rank|ranking|bottom)\\b");
        String chart = has(g, "\\bpie\\b") ? "PIE_CHART" : has(g, "\\b(line|trend)\\b") ? "LINE_CHART"
                : has(g, "\\b(bar|chart|graph)\\b") ? "BAR_CHART" : null;
        List<String> groups = groups(g, ranking || chart != null, district != null);
        // "list them" after a grouped answer asks for the bills themselves, so grouping is not carried over
        boolean wantsRows = has(g, "\\b(list|fetch|display|details|records|rows)\\b") && chart == null && !ranking
                && !has(g, "\\b(gross|net|amount|deduction|count)\\b");
        if (groups.isEmpty() && prev != null && prev.groupBy() != null && !wantsRows) groups = prev.groupBy();
        if (groups.isEmpty() && chart != null) groups = List.of("STATUS");
        groups = groups.stream().limit(2).toList();

        boolean counting = has(g, "\\b(how many|count|number of|total|sum|average|summary|kitne|entha)\\b");
        String intent, intentWhy;
        if (has(g, "\\b(compare|comparison|vs|versus)\\b") && groups.isEmpty()) { intent = "COMPARE"; intentWhy = "compare / versus without a grouping"; }
        else if (!groups.isEmpty()) { intent = "AGGREGATE"; intentWhy = "the question groups by " + groups; }
        else if (counting) { intent = "SUMMARY"; intentWhy = "a counting word (how many, count, total, sum, summary)"; }
        else if (prev != null && !wantsRows) { intent = prev.intent(); intentWhy = "same as the previous question"; }
        else { intent = "BILL_DETAILS"; intentWhy = "no grouping or counting words, so a list of bills"; }
        note(steps, "groupBy", groups.isEmpty() ? null : String.join(",", groups), "dimension words (by, each, per, wise, top) found in: " + g);
        note(steps, "chart", chart, "chart words in the question");
        note(steps, "intent", intent, intentWhy);
        if (intent == null || ("AGGREGATE".equals(intent) && groups.isEmpty())) intent = "BILL_DETAILS";

        String responseType = switch (intent) {
            case "BILL_DETAILS" -> billNo != null || sap != null || seq != null ? "DETAIL" : "TABLE";
            case "COMPARE" -> "COMPARISON";
            case "AGGREGATE" -> chart != null ? chart : "BAR_CHART";
            default -> "SUMMARY";
        };

        String field = has(g, "\\bdeductions?\\b") ? "DEDUCTION" : has(g, "\\bnet\\b") ? "NET_AMOUNT"
                : has(g, "\\b(gross|amount|value)\\b") ? "GROSS_AMOUNT"
                : "BILL_DETAILS".equals(intent) ? "CREATED_ON" : "COUNT";
        String direction = has(g, "\\b(lowest|least|bottom|oldest|ascending)\\b") ? "ASC" : "DESC";
        Integer top = topN(q);
        Matcher page = find(g, "\\bpage (\\d{1,4})\\b");
        Integer wanted = pageSizeOf(t);
        if (wanted == null) wanted = top;
        int pageSize = wanted == null ? 20 : Math.max(1, Math.min(wanted, 100));
        note(steps, "pageSize", String.valueOf(pageSize), wanted == null ? "default" : "asked for " + wanted + (wanted > 100 ? " (limited to 100)" : ""));
        note(steps, "page", page == null ? null : page.group(1), "number after the word page");
        if (wanted != null && wanted > 100) warnings.add("PAGE_SIZE_LIMITED_TO_100");

        return new AiQueryPlan(intent, "BILL",
                new AiQueryPlan.Identifiers(billNo, sap, seq, null),
                new AiQueryPlan.Filters(status, district, ddo, exec, sanction, scheme, fundType, billType, hoa,
                        vendor, from, to, paidFrom, paidTo, min, max),
                List.of("CREATED_ON".equals(field) ? "COUNT" : field), groups,
                new AiQueryPlan.Sort(field, direction),
                page == null ? 0 : Math.max(0, Integer.parseInt(page.group(1)) - 1),
                pageSize,
                responseType, false, null);
    }

    /** "50 per page", "page size 50", "show 50 bills" -> 50, otherwise null. */
    static Integer pageSizeOf(String t) {
        Matcher m = find(t, "\\b(\\d{1,4})\\s*(?:rows?|records?|bills?|results?|items?)?\\s*(?:per|a|each)\\s*page\\b");
        if (m == null) m = find(t, "\\bpage\\s*size\\s*(?:of|is|=|:)?\\s*(\\d{1,4})\\b");
        if (m == null) m = find(t, "\\b(?:show|list|fetch|display|get)\\s+(?:me\\s+)?(\\d{1,4})\\s+(?:bills|rows|records)\\b");
        return m == null ? null : Integer.valueOf(m.group(1));
    }

    /** "top 5" / "lowest 5" -> 5, otherwise null. */
    public static Integer topN(String question) {
        Matcher m = find(norm(question), "\\b(?:top|lowest|bottom|highest|latest|first|last)\\s+(\\d{1,3})\\b(?!\\s*(?:days|months|weeks))");
        return m == null ? null : Integer.valueOf(m.group(1));
    }

    // ------------------------------------------------------------------
    // Pieces
    // ------------------------------------------------------------------

    /** null means the question says nothing about status. */
    private static List<String> status(String t) { return status(t, new ArrayList<>()); }

    private static List<String> status(String t, List<String> why) {
        String[][] rules = {
                {"\\b(remove|clear|without|any)\\b.*\\bstatus\\b( filter)?", "NONE", "asks to remove the status filter"},
                {"\\bpaid\\s*(and|vs\\.?|versus|or|&|,)\\s*unpaid\\b|\\bunpaid\\s*(and|vs\\.?|versus|or|&|,)\\s*paid\\b", "NONE", "mentions both paid and unpaid, so no status filter"},
                {"\\b(unpaid|wfc|pend\\w*ng|waiting for payment|yet to be paid)\\b|\\bnot (yet )?(been )?paid\\b", "UNPAID", "means approved but not paid"},
                {"\\bin ?process\\b|\\bunapproved\\b|\\bnot (yet )?(been )?approved\\b", "INPROCESS", "means still in process"},
                {"\\bpaid\\b", "PAID", "means paid"},
                {"\\bapproved\\b", "APPROVED", "means approved"},
                {"\\bgenerated\\b(?! (in|on|between|since|before|today|yesterday|this|last)\\b)", "GENERATED", "means generated"}};
        for (String[] r : rules) {
            if (r[0].startsWith("\\b(remove") && has(t, "\\bwise\\b")) continue;
            Matcher m = find(t, r[0]);
            if (m != null) {
                why.add("matched \"" + m.group().trim() + "\" which " + r[2]);
                return r[1].equals("NONE") ? List.of() : List.of(r[1]);
            }
        }
        return null;
    }

    /** All grouping dimensions the question asks for (the caller decides how many to allow). */
    private static List<String> groups(String g, boolean mentionIsEnough, boolean districtFiltered) {
        Map<String, String> dims = new LinkedHashMap<>();
        dims.put("MONTH", "months?");
        dims.put("DISTRICT", "districts?");
        dims.put("DDO", "ddos?");
        dims.put("SANCTION_DEPARTMENT", "sanction(?:ing)? (?:departments?|dept)");
        dims.put("EXECUTING_DEPARTMENT", "(?:(?:execution|executing|exec) )?(?<!sanction )(?<!sanctioning )(?:departments?|dept)");
        dims.put("SCHEME", "schemes?");
        dims.put("FUND_TYPE", "fund types?");
        dims.put("BILL_TYPE", "bill types?");
        dims.put("HOA", "(?:hoa|head of account)");
        dims.put("STATUS", "(?:(?:bill|payment) )?status");
        String notValue = "(?! (?:code |id )?(?:is )?\\d)";
        List<String> out = new ArrayList<>();
        dims.forEach((key, w) -> {
            boolean asked = has(g, "\\b(?:by|each|per|over) (?:" + w + ")\\b" + notValue)
                    || has(g, "\\b(?:" + w + ") (?:code )?wise\\b")
                    || (mentionIsEnough && !(key.equals("DISTRICT") && districtFiltered)
                    && has(g, "\\b(?:" + w + ")\\b" + notValue))
                    || (key.equals("MONTH") && has(g, "\\bmonthly\\b"));
            if (asked) out.add(key);
        });
        return out;
    }

    /** {from, to}; either side may be null (open range). Returns null when the question has no date. */
    static LocalDate[] dates(String t, LocalDate fyStart, LocalDate today) {
        List<LocalDate> found = new ArrayList<>();
        Matcher m = Pattern.compile("\\b(?:(\\d{4})-(\\d{2})-(\\d{2})|(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4}))\\b").matcher(t);
        while (m.find()) {
            try {
                found.add(m.group(1) != null
                        ? LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)))
                        : LocalDate.of(Integer.parseInt(m.group(6)), Integer.parseInt(m.group(5)), Integer.parseInt(m.group(4))));
            } catch (DateTimeException ignored) {
                // not a real date
            }
        }
        // "15 august", "15th aug 2026", "august 15"
        Matcher dm = Pattern.compile("\\b(\\d{1,2})(?:st|nd|rd|th)?\\s+(" + MONTHS + ")\\b(?:\\s+(20\\d\\d))?|\\b(" + MONTHS
                + ")\\s+(\\d{1,2})(?:st|nd|rd|th)?\\b(?!\\d)").matcher(t);
        while (dm.find()) {
            int day = Integer.parseInt(dm.group(1) != null ? dm.group(1) : dm.group(5));
            int month = ABBR.indexOf((dm.group(2) != null ? dm.group(2) : dm.group(4)).substring(0, 3)) + 1;
            int year = dm.group(3) != null ? Integer.parseInt(dm.group(3)) : month >= 4 ? fyStart.getYear() : fyStart.getYear() + 1;
            try { found.add(LocalDate.of(year, month, day)); } catch (DateTimeException ignored) { /* e.g. 31 june */ }
        }
        if (found.size() >= 2) {
            Collections.sort(found);
            return new LocalDate[]{found.get(0), found.get(found.size() - 1)};
        }
        if (found.size() == 1) {
            LocalDate d = found.get(0);
            if (has(t, "\\b(before|until|till|up ?to)\\b")) return new LocalDate[]{null, d};
            if (has(t, "\\b(since|from|after|onwards?)\\b")) return new LocalDate[]{d, null};
            return new LocalDate[]{d, d};
        }
        if (has(t, "\\btoday\\b")) return new LocalDate[]{today, today};
        if (has(t, "\\byesterday\\b")) return new LocalDate[]{today.minusDays(1), today.minusDays(1)};
        Matcher rel = find(t, "\\b(?:last|past) (\\d{1,3}) (days?|weeks?|months?)\\b");
        if (rel != null) {
            int n = Math.max(1, Integer.parseInt(rel.group(1)));
            String unit = rel.group(2);
            LocalDate start = unit.startsWith("day") ? today.minusDays(n - 1L) : unit.startsWith("week") ? today.minusWeeks(n) : today.minusMonths(n);
            return new LocalDate[]{start, today};
        }
        LocalDate monday = today.with(java.time.DayOfWeek.MONDAY);
        if (has(t, "\\bthis week\\b")) return new LocalDate[]{monday, today};
        if (has(t, "\\blast week\\b")) return new LocalDate[]{monday.minusWeeks(1), monday.minusDays(1)};
        if (has(t, "\\blast month\\b")) return month(YearMonth.from(today).minusMonths(1));
        if (has(t, "\\bthis month\\b")) return month(YearMonth.from(today));
        Matcher quarter = find(t, "\\b(first|second|third|fourth|q[1-4])(?: quarter)?\\b");
        if (quarter != null && (quarter.group().startsWith("q") || quarter.group().endsWith("quarter"))) {
            int n = switch (quarter.group(1)) { case "first", "q1" -> 0; case "second", "q2" -> 1; case "third", "q3" -> 2; default -> 3; };
            LocalDate start = fyStart.plusMonths(3L * n);
            return new LocalDate[]{start, start.plusMonths(3).minusDays(1)};
        }
        Matcher mon = Pattern.compile("\\b(" + MONTHS + ")\\b").matcher(t);
        LocalDate from = null, to = null;
        int count = 0, firstStart = 0, lastEnd = 0;
        while (mon.find()) {
            int value = ABBR.indexOf(mon.group(1).substring(0, 3)) + 1;
            LocalDate[] r = month(YearMonth.of(value >= 4 ? fyStart.getYear() : fyStart.getYear() + 1, value));
            if (from == null || r[0].isBefore(from)) from = r[0];
            if (to == null || r[1].isAfter(to)) to = r[1];
            if (count++ == 0) { firstStart = mon.start(); lastEnd = mon.end(); }
        }
        if (from == null) return null;
        if (count == 1) {   // "from june", "since june", "before june", "until june", "june onwards"
            Matcher kw = find(t.substring(Math.max(0, firstStart - 14), firstStart), "\\b(from|since|after|before|until|till|up ?to)\\s+(?:the\\s+)?$");
            boolean onwards = has(t.substring(lastEnd), "^\\s*onwards?\\b");
            if (kw != null) {
                String k = kw.group(1);
                if (k.equals("before")) return new LocalDate[]{null, from.minusDays(1)};
                if (k.equals("after")) return new LocalDate[]{to.plusDays(1), null};
                if (k.equals("from") || k.equals("since")) return new LocalDate[]{from, null};
                return new LocalDate[]{null, to};
            }
            if (onwards) return new LocalDate[]{from, null};
        }
        return new LocalDate[]{from, to};
    }

    private static LocalDate[] month(YearMonth m) { return new LocalDate[]{m.atDay(1), m.atEndOfMonth()}; }

    /** Districts named in the question; a name inside a longer matching name counts once. */
    private static List<String> districtsIn(String t, Catalog cat) {
        List<String> hit = cat.districts().stream()
                .filter(d -> d != null && !d.isBlank() && has(t, "(?<![a-z0-9])" + Pattern.quote(d.trim().toLowerCase()) + "(?![a-z0-9])"))
                .map(String::trim).distinct().toList();
        return hit.stream().filter(d -> hit.stream().noneMatch(o -> !o.equals(d) && o.toLowerCase().contains(d.toLowerCase()))).toList();
    }

    /** Id of the department whose full name appears in the question. */
    private static String byName(String t, Map<String, String> names) {
        return names.entrySet().stream()
                .filter(e -> e.getKey() != null && e.getKey().trim().length() >= 4
                        && has(t, "(?<![a-z0-9])" + Pattern.quote(e.getKey().trim().toLowerCase()) + "(?![a-z0-9])"))
                .max(Comparator.comparingInt(e -> e.getKey().length())).map(Map.Entry::getValue).orElse(null);
    }

    private static String name(String question, String after, String before) {
        for (String regex : new String[]{after, before}) {
            if (regex == null) continue;
            Matcher m = Pattern.compile(regex).matcher(question);
            if (m.find() && !STOP.contains(m.group(1).toLowerCase())) return m.group(1);
        }
        return null;
    }

    /** Use the database spelling when the typed value matches ignoring case. */
    private static String canon(String value, Collection<String> list) {
        if (value == null) return null;
        return list.stream().filter(v -> v != null && v.trim().equalsIgnoreCase(value)).map(String::trim).findFirst().orElse(value);
    }

    /** A value from the database list that appears as whole words in the question. */
    private static String known(String t, Collection<String> values) {
        return values.stream()
                .filter(v -> v != null && v.trim().length() >= 3 && !v.trim().matches("[\\d .-]+") && !v.equalsIgnoreCase("all"))
                .filter(v -> has(t, "(?<![a-z0-9])" + Pattern.quote(v.trim().toLowerCase()) + "(?![a-z0-9])"))
                .max(Comparator.comparingInt(String::length)).map(String::trim).orElse(null);
    }

    private static String quoted(String question, String label) {
        Matcher m = Pattern.compile("\\b" + label + "\\s+[\"\u201c]([^\"\u201d]+)[\"\u201d]", Pattern.CASE_INSENSITIVE).matcher(question);
        return m.find() ? m.group(1).trim() : null;
    }

    private static String amount(String number, String unit) {
        BigDecimal n = new BigDecimal(number.replace(",", ""));
        long factor = unit == null ? 1 : unit.startsWith("la") ? 100_000L : unit.startsWith("cr") ? 10_000_000L : 1_000L;
        return n.multiply(BigDecimal.valueOf(factor)).stripTrailingZeros().toPlainString();
    }

    private static String validDate(String v, LocalDate lo, LocalDate hi) {
        try {
            LocalDate d = v == null || v.isBlank() ? null : LocalDate.parse(v);
            return d != null && !d.isBefore(lo) && !d.isAfter(hi) ? d.toString() : null;
        } catch (Exception ex) {
            return null;
        }
    }

    private static String validAmount(String v) {
        try { return v == null || v.isBlank() ? null : new BigDecimal(v).toPlainString(); } catch (Exception ex) { return null; }
    }

    private static AiQueryPlan reject(String intent, String message, String type, List<String> choices) {
        return new AiQueryPlan(intent, "BILL", new AiQueryPlan.Identifiers(null, null, null, null),
                new AiQueryPlan.Filters(List.of(), null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null),
                choices, List.of(), null, 0, 20, type, "CLARIFICATION".equals(intent), message);
    }

    private static LocalDate fyStart(LocalDate today) {
        return LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
    }

    private static String norm(String s) { return s == null ? "" : s.toLowerCase().replaceAll("\\s+", " ").replaceAll("[?!.]+$", "").trim(); }
    private static boolean has(String text, String regex) { return Pattern.compile(regex).matcher(text).find(); }
    private static Matcher find(String text, String regex) { Matcher m = Pattern.compile(regex).matcher(text); return m.find() ? m : null; }
    private static String group(String text, String regex) { Matcher m = find(text, regex); return m == null ? null : m.group(1); }
    private static Set<String> all(String text, String regex) {
        Set<String> out = new LinkedHashSet<>();
        Matcher m = Pattern.compile(regex).matcher(text);
        while (m.find()) out.add(m.group(1));
        return out;
    }
    private static void note(List<Map<String, String>> steps, String field, String value, String because) {
        if (steps != null && value != null) steps.add(Map.of("field", field, "value", value, "because", because));
    }

    /** Like group(), and records the words that matched and why that rule took them. */
    private static String grab(List<Map<String, String>> steps, String field, String text, String regex, String rule) {
        Matcher m = find(text, regex);
        if (m == null) return null;
        note(steps, field, m.group(1), "matched \"" + m.group().trim() + "\": " + rule);
        return m.group(1);
    }

    private static String restore(List<Map<String, String>> steps, String field, String question, String value) {
        String typed = original(question, value);
        if (typed != null && !typed.equals(value)) note(steps, field, typed, "capitals restored exactly as typed (this is the value sent to the database)");
        return typed;
    }

    /** The same text as typed (capitals included), found case-insensitively in the original question. */
    private static String original(String question, String value) {
        if (value == null) return null;
        Matcher m = Pattern.compile(Pattern.quote(value), Pattern.CASE_INSENSITIVE).matcher(question);
        return m.find() ? m.group() : value;
    }

    private static String or(String a, String b) { return a != null ? a : b; }
    private static String str(LocalDate d) { return d == null ? null : d.toString(); }
}