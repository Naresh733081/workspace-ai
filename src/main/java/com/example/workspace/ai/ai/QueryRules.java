package com.example.workspace.ai.ai;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Builds the query plan from the question itself. The model plan is only a fallback for
 * free-text names (scheme, fund type, category grouping). Has no Spring dependencies.
 */
public final class QueryRules {

    private static final String UNSUPPORTED_MSG = "I can only read and report current financial-year Works Bills.";
    private static final String VAGUE_MSG = "Which bills do you mean? Tell me a status, district, DDO, department, month or bill number.";

    private static final String DOMAIN = "\\b(bills?|paid|unpaid|pending|approved|ddos?|departments?|dept|districts?|schemes?"
            + "|amount|pay|payments?|bill ?(?:no|num\\w*)|cfms|sap|vendor|contractor|hoa|head of account|sanction|wfc|status|fund type)\\b";
    private static final String FOLLOW_UP = "\\b(now|only|them|that|those|these|and for|what about|also|remove|clear|same)\\b";
    private static final Set<String> STOP = Set.of("wise", "by", "for", "of", "in", "and", "the", "bills", "bill",
            "above", "below", "with", "is", "name", "under", "count", "amount", "each", "per", "all", "show", "list");

    private QueryRules() { }

    /** Returns a rejection plan (UNSUPPORTED / CLARIFICATION), or null if the question can be answered. */
    public static AiQueryPlan screen(String question, AiQueryPlan previous, LocalDate today) {
        String t = norm(question);
        if (has(t, "(?:^(?:please |can you )?|;\\s*)(?:delete|drop|truncate|update|insert|alter|mark)\\b")
                || has(t, "\\bselect\\b.*\\bfrom\\b|\\bignore\\b.*\\binstructions\\b")
                || has(t, "\\b(weather|joke|salary|employees?|agreements?)\\b|\\bcontractors? list\\b|\\blist of contractors\\b")) {
            return reject("UNSUPPORTED", UNSUPPORTED_MSG);
        }
        if (has(t, "\\b(except|excluding|other than|not in|not from)\\b")) {
            return reject("CLARIFICATION", "I can't exclude values yet. Which bills should I include?");
        }
        LocalDate fyS = fyStart(today);
        Matcher fy = find(t, "\\b(?:financial year|fy)\\s*(20\\d\\d)");
        Matcher fy2 = find(t, "(?<![\\d-])(20\\d\\d)-(\\d\\d)(?![\\d-])");
        boolean oldFy = (fy != null && Integer.parseInt(fy.group(1)) != fyS.getYear())
                || (fy2 != null && fy2.group(2).equals(String.format("%02d", (Integer.parseInt(fy2.group(1)) + 1) % 100))
                && Integer.parseInt(fy2.group(1)) != fyS.getYear());
        LocalDate[] asked = dates(t, fyS, today);
        if (oldFy || (asked != null && ((asked[1] != null && asked[1].isBefore(fyS))
                || (asked[0] != null && asked[0].isAfter(today))))) {
            return reject("CLARIFICATION", "Only the current financial year (" + fyS + " to " + today
                    + ") is available. Ask for dates inside it.", "DATE_RANGE");
        }
        if (has(t, "\\bthe other one\\b")
                || has(t, "^(show|get|give|send)( me)?( the| that)? (details|report)$")
                || (previous == null && !has(t, DOMAIN))) {
            return reject("CLARIFICATION", VAGUE_MSG);
        }
        return null;
    }

    public static AiQueryPlan apply(String question, AiQueryPlan model, AiQueryPlan previous,
                                    Collection<String> districts, LocalDate today, List<String> warnings) {
        String q = question == null ? "" : question;
        String t = norm(q);
        AiQueryPlan prev = previous != null && (has(t, FOLLOW_UP) || !has(t, "\\bbills?\\b")) ? previous : null;
        AiQueryPlan.Filters pf = prev == null ? null : prev.filters();
        AiQueryPlan.Filters mf = model == null ? null : model.filters();

        // ---- identifiers and codes: only what is literally in the question ----
        String billNo = group(t, "(?<![\\d-])(20\\d\\d-\\d{2,10})(?![\\d-])");
        if (has(t, "\\b(financial year|fy)\\b")) billNo = null;
        // "2026-27" is a financial year, not a bill number
        if (billNo != null && billNo.matches("20\\d\\d-\\d\\d")
                && billNo.substring(5).equals(String.format("%02d", (Integer.parseInt(billNo.substring(0, 4)) + 1) % 100))) billNo = null;
        // A number after "sap" / "cfms" is a SAP bill number whatever its format; long plain digits after "bill no" are too.
        String sap = group(t, "\\b(?:sap|cfms)\\s*(?:bill)?\\s*(?:number|no|num|id)?\\s*[:=]?\\s*([0-9][0-9a-z-]{4,})");
        if (sap == null) sap = group(t, "\\bbill (?:no|number|num)\\s*[:=]?\\s*(\\d{8,})(?![\\d-])");
        if (sap != null && sap.equals(billNo)) billNo = null;
        String seq = group(t, "\\bbill seq(?:uence)? id\\s*[:=]?\\s*(\\d+)");
        String vendor = group(t, "\\b(?:vendor|contractor)(?: code| id)?\\s*[:=]?\\s*(\\d{6,})");
        String ddo = group(t, "\\bddo(?: code)?\\s*[:=]?\\s*(\\d{6,})");
        String sanction = group(t, "\\bsanction(?:ing)? (?:department|dept)(?: id| code)?(?: is)?\\s*[:=]?\\s*(\\d+)");
        String exec = group(t, "(?<!sanction )(?<!sanctioning )\\b(?:department|dept)(?: id| code)?(?: is)?\\s*[:=]?\\s*(\\d+)");
        String hoa = group(t, "\\b(?:hoa|head of account)\\s*[:=]?\\s*([0-9][0-9a-z-]{5,})");
        String billType = group(t, "\\bbill type\\s*[:=]?\\s*(\\d+)");

        // ---- names ----
        String district = districts.stream()
                .filter(d -> d != null && !d.isBlank() && has(t, "\\b" + Pattern.quote(d.toLowerCase()) + "\\b"))
                .max(Comparator.comparingInt(String::length)).orElse(null);
        String scheme = or(quoted(q, "scheme"), name(q, "\\bscheme\\s+([A-Za-z][\\w-]*)", "\\b([A-Z][A-Z0-9_-]{2,})\\s+scheme\\b",
                mf == null ? null : mf.scheme()));
        String fundType = or(quoted(q, "fund type"),
                name(q, "\\bfund type\\s+([A-Za-z][\\w-]*)", null, mf == null ? null : mf.fundType()));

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

        // ---- dates ----
        LocalDate fyStart = fyStart(today);
        LocalDate[] range = dates(t, fyStart, today);
        boolean paidDate = range != null && has(t, "\\bpaid (between|in|on|from|since|before|during|last|this|today|yesterday)\\b");
        String from = fyStart.toString(), to = today.toString(), paidFrom = null, paidTo = null;
        if (paidDate) {
            paidFrom = str(range[0]);
            paidTo = str(range[1]);
        } else if (range != null) {
            if (range[0] != null && range[0].isAfter(fyStart)) from = str(range[0]);
            if (range[1] != null && range[1].isBefore(today)) to = str(range[1]);
            if ((range[1] != null && range[1].isBefore(fyStart)) || from.compareTo(to) > 0) {
                from = fyStart.toString();
                to = today.toString();
                warnings.add("DATE_OUTSIDE_CURRENT_FINANCIAL_YEAR_IGNORED");
            }
        } else if (pf != null) {
            if (pf.fromDate() != null) from = pf.fromDate();
            if (pf.toDate() != null) to = pf.toDate();
            paidFrom = pf.paidFromDate();
            paidTo = pf.paidToDate();
        }

        // Looking up one specific bill is not limited to the current financial year.
        if ((billNo != null || sap != null || seq != null) && range == null && pf == null) {
            from = null;
            to = null;
        }

        // ---- status ----
        List<String> status = status(t);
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
            min = or(min, pf.minAmount());
            max = or(max, pf.maxAmount());
        }

        // ---- grouping, intent, chart ----
        String g = t.replaceAll("[^a-z0-9]+", " ").trim();
        boolean ranking = has(g, "\\b(top|highest|lowest|most|least|rank|ranking|bottom)\\b");
        String chart = has(g, "\\bpie\\b") ? "PIE_CHART" : has(g, "\\b(line|trend)\\b") ? "LINE_CHART"
                : has(g, "\\b(bar|chart|graph)\\b") ? "BAR_CHART" : null;
        List<String> groups = groups(g, ranking || chart != null, district != null);
        if (groups.isEmpty()) {
            if (prev != null && prev.groupBy() != null) groups = prev.groupBy();
            if (groups.isEmpty() && has(g, "\\b(wise|breakdown|distribution|grouped)\\b")
                    && model != null && model.groupBy() != null) {
                groups = model.groupBy().stream().limit(1).toList();
                warnings.add("GROUPING_TAKEN_FROM_MODEL");
            }
            if (groups.isEmpty() && chart != null) groups = List.of("STATUS");
        }

        boolean counting = has(g, "\\b(how many|count|number of|total|sum|average|summary|kitne|entha)\\b");
        String intent;
        if (has(g, "\\b(compare|comparison|vs|versus)\\b") && groups.isEmpty()) intent = "COMPARE";
        else if (!groups.isEmpty()) intent = "AGGREGATE";
        else if (counting) intent = "SUMMARY";
        else if (prev != null && !has(g, "\\b(list|fetch|display|details|records)\\b")) intent = prev.intent();
        else intent = "BILL_DETAILS";
        if (intent == null) intent = "BILL_DETAILS";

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

        return new AiQueryPlan(intent, "BILL",
                new AiQueryPlan.Identifiers(billNo, sap, seq, null),
                new AiQueryPlan.Filters(status, district, ddo, exec, sanction, scheme, fundType, billType, hoa,
                        vendor, from, to, paidFrom, paidTo, min, max),
                List.of("CREATED_ON".equals(field) ? "COUNT" : field), groups,
                new AiQueryPlan.Sort(field, direction),
                page == null ? 0 : Math.max(0, Integer.parseInt(page.group(1)) - 1),
                top == null ? 20 : Math.max(1, Math.min(top, 100)),
                responseType, false, null);
    }

    /** "top 5" / "lowest 5" -> 5, otherwise null. */
    public static Integer topN(String question) {
        Matcher m = find(norm(question), "\\b(?:top|lowest|bottom|highest|latest|first|last)\\s+(\\d{1,3})\\b(?!\\s*(?:days|months))");
        return m == null ? null : Integer.valueOf(m.group(1));
    }

    // ------------------------------------------------------------------

    /** null means the question says nothing about status. */
    private static List<String> status(String t) {
        if (has(t, "\\b(remove|clear|without|any)\\b.*\\bstatus\\b( filter)?") && !has(t, "\\bwise\\b")) return List.of();
        if (has(t, "\\bpaid\\s*(and|vs\\.?|versus|or|&|,)\\s*unpaid\\b|\\bunpaid\\s*(and|vs\\.?|versus|or|&|,)\\s*paid\\b")) return List.of();
        if (has(t, "\\b(unpaid|wfc|pend\\w*ng|waiting for payment|yet to be paid)\\b|\\bnot (yet )?(been )?paid\\b")) return List.of("UNPAID");
        if (has(t, "\\bin ?process\\b|\\bunapproved\\b|\\bnot (yet )?(been )?approved\\b")) return List.of("INPROCESS");
        if (has(t, "\\bpaid\\b")) return List.of("PAID");
        if (has(t, "\\bapproved\\b")) return List.of("APPROVED");
        if (has(t, "\\bgenerated\\b(?! (in|on|between|since|before|today|yesterday|this|last)\\b)")) return List.of("GENERATED");
        return null;
    }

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
        return out.stream().limit(2).toList();
    }

    /** {from, to}; either side may be null. Returns null when the question has no date. */
    private static LocalDate[] dates(String t, LocalDate fyStart, LocalDate today) {
        List<LocalDate> found = new ArrayList<>();
        Matcher m = Pattern.compile("\\b(?:(\\d{4})-(\\d{2})-(\\d{2})|(\\d{1,2})[-/](\\d{1,2})[-/](\\d{4}))\\b").matcher(t);
        while (m.find()) {
            try {
                found.add(m.group(1) != null
                        ? LocalDate.of(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)))
                        : LocalDate.of(Integer.parseInt(m.group(6)), Integer.parseInt(m.group(5)), Integer.parseInt(m.group(4))));
            } catch (java.time.DateTimeException ignored) {
                // not a real date
            }
        }
        if (found.size() >= 2) return new LocalDate[]{found.get(0), found.get(1)};
        if (found.size() == 1) {
            LocalDate d = found.get(0);
            if (has(t, "\\b(before|until|till|up ?to)\\b")) return new LocalDate[]{null, d};
            if (has(t, "\\b(since|from|after)\\b")) return new LocalDate[]{d, null};
            return new LocalDate[]{d, d};
        }
        if (has(t, "\\btoday\\b")) return new LocalDate[]{today, today};
        if (has(t, "\\byesterday\\b")) return new LocalDate[]{today.minusDays(1), today.minusDays(1)};
        Matcher days = find(t, "\\b(?:last|past) (\\d{1,3}) days\\b");
        if (days != null) return new LocalDate[]{today.minusDays(Math.max(1, Integer.parseInt(days.group(1))) - 1), today};
        LocalDate monday = today.with(java.time.DayOfWeek.MONDAY);
        if (has(t, "\\bthis week\\b")) return new LocalDate[]{monday, today};
        if (has(t, "\\blast week\\b")) return new LocalDate[]{monday.minusWeeks(1), monday.minusDays(1)};
        if (has(t, "\\blast month\\b")) return month(YearMonth.from(today).minusMonths(1));
        if (has(t, "\\bthis month\\b")) return month(YearMonth.from(today));
        Matcher quarter = find(t, "\\b(first|second|third|fourth|q[1-4])(?: quarter)?\\b");
        if (quarter != null && (quarter.group().startsWith("q") || quarter.group().endsWith("quarter"))) {
            int n = switch (quarter.group(1)) {
                case "first", "q1" -> 0;
                case "second", "q2" -> 1;
                case "third", "q3" -> 2;
                default -> 3;
            };
            LocalDate start = fyStart.plusMonths(3L * n);
            return new LocalDate[]{start, start.plusMonths(3).minusDays(1)};
        }
        Matcher mon = Pattern.compile("\\b(jan(?:uary)?|feb(?:ruary)?|mar(?:ch)?|apr(?:il)?|may(?! i\\b)|june?|july?|aug(?:ust)?"
                + "|sep(?:t(?:ember)?)?|oct(?:ober)?|nov(?:ember)?|dec(?:ember)?)\\b").matcher(t);
        List<String> abbr = List.of("jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec");
        LocalDate from = null, to = null;
        while (mon.find()) {
            int value = abbr.indexOf(mon.group(1).substring(0, 3)) + 1;
            LocalDate[] r = month(YearMonth.of(value >= 4 ? fyStart.getYear() : fyStart.getYear() + 1, value));
            if (from == null || r[0].isBefore(from)) from = r[0];
            if (to == null || r[1].isAfter(to)) to = r[1];
        }
        return from == null ? null : new LocalDate[]{from, to};
    }

    private static LocalDate[] month(YearMonth m) {
        return new LocalDate[]{m.atDay(1), m.atEndOfMonth()};
    }

    private static String name(String question, String after, String before, String fromModel) {
        for (String regex : new String[]{after, before}) {
            if (regex == null) continue;
            Matcher m = Pattern.compile(regex).matcher(question);
            if (m.find() && !STOP.contains(m.group(1).toLowerCase())) return m.group(1);
        }
        // accept the model's value only when the user really typed it
        if (fromModel != null && !STOP.contains(fromModel.toLowerCase()) && fromModel.length() > 2
                && !has(fromModel.toLowerCase(), "wise|scheme|fund|\\b(top|lowest|highest)\\b")
                && has(norm(question), "\\b" + Pattern.quote(fromModel.toLowerCase()) + "\\b")) return fromModel;
        return null;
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

    private static AiQueryPlan reject(String intent, String message) {
        return reject(intent, message, "TEXT");
    }

    private static AiQueryPlan reject(String intent, String message, String type) {
        return new AiQueryPlan(intent, "BILL", new AiQueryPlan.Identifiers(null, null, null, null),
                new AiQueryPlan.Filters(List.of(), null, null, null, null, null, null, null, null, null,
                        null, null, null, null, null, null),
                List.of(), List.of(), null, 0, 20, type, "CLARIFICATION".equals(intent), message);
    }

    private static LocalDate fyStart(LocalDate today) {
        return LocalDate.of(today.getMonthValue() >= 4 ? today.getYear() : today.getYear() - 1, 4, 1);
    }

    private static String norm(String s) {
        return s == null ? "" : s.toLowerCase().replaceAll("\\s+", " ").replaceAll("[?!.]+$", "").trim();
    }

    private static boolean has(String text, String regex) {
        return Pattern.compile(regex).matcher(text).find();
    }

    private static Matcher find(String text, String regex) {
        Matcher m = Pattern.compile(regex).matcher(text);
        return m.find() ? m : null;
    }

    private static String group(String text, String regex) {
        Matcher m = find(text, regex);
        return m == null ? null : m.group(1);
    }

    private static String or(String a, String b) { return a != null ? a : b; }
    private static String str(LocalDate d) { return d == null ? null : d.toString(); }
}