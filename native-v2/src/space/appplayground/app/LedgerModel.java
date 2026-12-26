package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Date;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-314 v2.6.8: pure (no Android) logic of the compact ledger lists used by
 * Claims and Payouts (UA) and Class Action Settlements. A port of the web
 * "PB-314: compact ledger lists" module (client.js shortStatus / pillLabel /
 * lgMonth / lgView / claimsV2 group / settleTable group) so web and app show the
 * same labels, groups and totals. Views live in LedgerList. Unit tested by
 * LedgerModelTest. Format only: values are never changed.
 */
public final class LedgerModel {
    private LedgerModel() {}

    /** Row pill cap on the inner screen (web LG_CAP). */
    public static final int CAP = 26;
    /** Tighter row pill caps on the cover screen (web claims 21, settlements 20). */
    public static final int CLAIMS_COVER_CAP = 21;
    public static final int SETTLE_COVER_CAP = 20;
    public static final String SEP = " \u00B7 ";
    private static final String ELL = "\u2026";
    private static final String MON = "(?:Jan|Feb|Mar|Apr|May|Jun|Jul|Aug|Sep|Sept|Oct|Nov|Dec)[a-z]*\\.?";

    // ---- status labels ----------------------------------------------------------------

    private static final Pattern SPLIT = Pattern.compile(" \u00B7 | - | \u2013 | \u2014 | \\(|,|;");
    private static final Pattern WS = Pattern.compile("\\s+");

    private static String str(Object s) {
        return s == null || s == JSONObject.NULL ? "" : String.valueOf(s).trim();
    }

    /**
     * Filter pill label (web shortStatus): the part before the first separator,
     * at most four words / ~24 characters.
     */
    public static String shortStatus(Object s) {
        String t = str(s);
        if (t.isEmpty()) return "";
        String[] parts = SPLIT.split(t, -1);
        String out = parts.length > 0 ? parts[0].trim() : "";
        if (out.isEmpty()) out = t;
        String[] w = WS.split(out);
        if (w.length > 4) out = String.join(" ", java.util.Arrays.copyOfRange(w, 0, 4)) + ELL;
        if (out.length() > 24) out = rtrim(out.substring(0, 23)) + ELL;
        return out;
    }

    private static final Pattern P_TIME = Pattern.compile("(?i)\\s+at\\s+\\d{1,2}:\\d{2}(?:\\s*[ap]\\.?m\\.?)?");
    private static final Pattern P_LINES = Pattern.compile("(?i)\\s*\\(\\d+\\s+lines?\\)");
    private static final Pattern P_MDY = Pattern.compile("\\s*\\b(" + MON + "\\s+\\d{1,2}),?\\s+\\d{4}\\b");
    private static final Pattern P_MY = Pattern.compile("\\b(" + MON + ")\\s+\\d{4}\\b");
    private static final Pattern P_PMON = Pattern.compile("\\s*\\((" + MON + ")\\)");
    private static final Pattern P_MD = Pattern.compile("\\b" + MON + "\\s+\\d{1,2}\\b");
    private static final Pattern[][] REST_RE = {
            {Pattern.compile("(?i)\\binferred from\\b")},
            {Pattern.compile("(?i)\\bpaycheck not verified\\b")},
            {Pattern.compile("(?i)\\bnot verified\\b")},
            {Pattern.compile("(?i)\\bnot matched\\b")},
            {Pattern.compile("(?i)\\bnot (?:yet )?flown\\b")},
            {Pattern.compile("(?i)\\bnot yet\\b")},
            {Pattern.compile("(?i)^posted\\s+(?:on\\s+)?(?=\\S)")},
            {Pattern.compile("(?i)\\b(?:a|an|the|on|trip)\\s+")},
            {Pattern.compile("(?i)\\bpayment\\s+(?=\\S)")},
            {Pattern.compile("\\bpay register (" + MON + ")\\b")},
            {Pattern.compile("\\b(" + MON + ") pay register\\b")},
    };
    private static final String[] REST_TO = {
            "via", "pay unverified", "unverified", "unmatched", "unflown", "not", "", "", "", "$1 register", "$1 register"};

    /** Row status pill label at the inner-screen cap. */
    public static String pillLabel(Object s) { return pillLabel(s, CAP, true); }

    public static String pillLabel(Object s, int cap) { return pillLabel(s, cap, true); }

    /**
     * Row status pill (web pillLabel, "Posted · Dec register" style): the leading
     * part plus a short second part (the last clause), joined with " · ". Times,
     * "(N lines)" and the year after a month are dropped; exact dates become
     * "Mon D" (or are dropped when that does not fit); a few filler words are
     * shortened. Over the cap the leading part falls back to its first word, then
     * the second part is cut after a whole word with "…" (or left out). Display
     * only: the full status stays in the expanded row and filters use the full value.
     */
    public static String pillLabel(Object s, int cap, boolean keepDay) {
        String t = str(s);
        if (t.isEmpty()) return "";
        String full = t;
        t = P_TIME.matcher(t).replaceAll("");
        t = P_LINES.matcher(t).replaceAll("");
        t = P_MDY.matcher(t).replaceAll(keepDay ? " $1" : "");
        t = P_MY.matcher(t).replaceAll("$1");
        t = P_PMON.matcher(t).replaceAll(" $1");
        t = t.replaceAll("\\(\\s+", "(")
                .replaceAll("\\s+([,;)])", "$1")
                .replace("()", "")
                .replaceAll("\\s{2,}", " ")
                .trim();
        List<String> segs = new ArrayList<>();
        for (String x : SPLIT.split(t, -1)) {
            String y = x.replaceAll("[()]", "").trim();
            if (!y.isEmpty()) segs.add(y);
        }
        String head = segs.isEmpty() ? t : segs.get(0);
        String rest = segs.size() > 1 ? segs.get(segs.size() - 1) : "";
        for (int i = 0; i < REST_RE.length; i++) rest = REST_RE[i][0].matcher(rest).replaceAll(REST_TO[i]);
        rest = rest.replaceAll("\\s{2,}", " ").trim();
        // A date kept in the leading part only makes the label longer: drop it.
        if (keepDay && P_MD.matcher(head).find()) return pillLabel(full, cap, false);
        if (rest.isEmpty()) return cut(head, cap);
        if ((head + SEP + rest).length() > cap) {
            String first = WS.split(head)[0];
            if (first.length() >= 4 && !first.equals(head)) head = first;
            else if (head.matches("(?is)^on\\s.*")) head = head.replaceFirst("(?i)^on\\s+", "");
        }
        if ((head + SEP + rest).length() <= cap) return head + SEP + rest;
        if (keepDay && P_MD.matcher(rest).find()) return pillLabel(full, cap, false);
        int room = cap - head.length() - SEP.length();
        String[] words = rest.split(" ", -1);
        String part = "";
        for (int k = words.length - 1; k > 0 && part.isEmpty(); k--) {
            String j = String.join(" ", java.util.Arrays.copyOfRange(words, 0, k));
            if (j.length() + 1 <= room) part = j + ELL;
        }
        return !part.isEmpty() ? head + SEP + part : cut(head, cap);
    }

    private static String cut(String x, int n) {
        if (x.length() <= n) return x;
        return rtrim(x.substring(0, n - 1).replaceAll("\\s+\\S*$", "")) + ELL;
    }

    private static String rtrim(String s) {
        int e = s.length();
        while (e > 0 && Character.isWhitespace(s.charAt(e - 1))) e--;
        return s.substring(0, e);
    }

    /**
     * Filter pill labels (web lgView pillText): the short status, or more of the
     * text (≤ 30 characters) when two different statuses would share one label.
     * Keys are the full (trimmed) status values in first-seen order.
     */
    public static Map<String, String> filterLabels(List<String> statuses) {
        Map<String, Integer> shorts = new LinkedHashMap<>();
        for (String f : statuses) {
            String s = shortStatus(f);
            shorts.put(s, shorts.containsKey(s) ? shorts.get(s) + 1 : 1);
        }
        Map<String, String> out = new LinkedHashMap<>();
        for (String f : statuses) {
            String s = shortStatus(f);
            if (shorts.get(s) < 2) out.put(f, s);
            else out.put(f, f.length() > 30 ? rtrim(f.substring(0, 29).replaceAll("\\s+\\S*$", "")) + ELL : f);
        }
        return out;
    }

    /** Distinct non-blank (trimmed) statuses with their counts, in first-seen order. */
    public static Map<String, Integer> statusCounts(List<JSONObject> rows, String key) {
        Map<String, Integer> m = new LinkedHashMap<>();
        for (JSONObject r : rows) {
            String f = str(r.opt(key));
            if (f.isEmpty()) continue;
            m.put(f, m.containsKey(f) ? m.get(f) + 1 : 1);
        }
        return m;
    }

    // ---- dates ------------------------------------------------------------------------

    private static final Pattern ISO_MONTH = Pattern.compile("^(\\d{4}-\\d{2})(-\\d{2})?(T.*)?$");
    private static final Pattern ISO_DAY = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern HAS_YEAR = Pattern.compile("\\d{4}");
    private static final String[] DATE_FORMATS = {
            "MMM d, yyyy", "MMMM d, yyyy", "MMM d yyyy", "MMMM d yyyy", "MMM. d, yyyy",
            "M/d/yyyy", "yyyy/M/d", "d MMM yyyy", "d MMMM yyyy", "MMM yyyy", "MMMM yyyy"};
    private static final String[] MONTHS = {"JAN", "FEB", "MAR", "APR", "MAY", "JUN", "JUL", "AUG", "SEP", "OCT", "NOV", "DEC"};

    /** Month group of a date value: "YYYY-MM", or null (web lgMonth). */
    public static String month(Object v) {
        if (!(v instanceof String)) return null;
        String s = ((String) v).trim();
        if (s.isEmpty()) return null;
        Matcher m = ISO_MONTH.matcher(s);
        if (m.matches()) return m.group(1);
        if (!HAS_YEAR.matcher(s).find()) return null;
        for (String f : DATE_FORMATS) {
            try {
                SimpleDateFormat in = new SimpleDateFormat(f, Locale.US);
                in.setLenient(false);
                in.setTimeZone(TimeZone.getTimeZone("UTC"));
                java.text.ParsePosition pp = new java.text.ParsePosition(0);
                Date d = in.parse(s, pp);
                if (d == null || pp.getIndex() != s.length()) continue;
                SimpleDateFormat out = new SimpleDateFormat("yyyy-MM", Locale.US);
                out.setTimeZone(TimeZone.getTimeZone("UTC"));
                return out.format(d);
            } catch (Exception ignored) {
            }
        }
        return null;
    }

    /** "2026-12" -> "DEC 2026". */
    public static String monthLabel(String ym) {
        if (ym == null || !ym.matches("^\\d{4}-\\d{2}$")) return ym == null ? "" : ym;
        int mo = Integer.parseInt(ym.substring(5, 7));
        if (mo < 1 || mo > 12) return ym;
        return MONTHS[mo - 1] + " " + ym.substring(0, 4);
    }

    /** Claims group month: flight date, falling back to the paid date (web claimMonth). */
    public static String claimMonth(JSONObject r) {
        String m = month(r.opt("flight_date"));
        return m != null ? m : month(r.opt("paid_date"));
    }

    /** The claims Date column value: flight date, else paid date (web ccols[0]). */
    public static Object claimDateValue(JSONObject r) {
        Object f = r.opt("flight_date");
        return ReportDesign.blank(f) ? r.opt("paid_date") : f;
    }

    private static final String[] MON_SHORT = {"Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    /** "2026-12-24" -> "Dec 24" (web fmtDay(v, false)); other text as is; blank "—". */
    public static String shortDay(Object v) {
        if (ReportDesign.blank(v)) return ReportDesign.DASH;
        String s = String.valueOf(v).trim();
        if (!ISO_DAY.matcher(s).matches()) return DisplayText.cleanString(s);
        int mo = Integer.parseInt(s.substring(5, 7)), d = Integer.parseInt(s.substring(8, 10));
        if (mo < 1 || mo > 12) return s;
        return MON_SHORT[mo - 1] + " " + d;
    }

    /**
     * Short day for a list cell where the year matters (settlement deadline / filed):
     * "Dec 24" in the current year (from {@code today}, YYYY-MM-DD), else "Dec 24, 2027".
     */
    public static String listDay(Object v, String today) {
        if (ReportDesign.blank(v)) return ReportDesign.DASH;
        String s = String.valueOf(v).trim();
        if (!ISO_DAY.matcher(s).matches()) return DisplayText.cleanString(s);
        String sd = shortDay(s);
        boolean same = today != null && today.length() >= 4 && s.startsWith(today.substring(0, 4));
        return same ? sd : sd + ", " + s.substring(0, 4);
    }

    /** Settlement deadline within 14 days of today (web settleSoon). */
    public static boolean settleSoon(Object deadline, String today) {
        if (!(deadline instanceof String) || today == null || !ISO_DAY.matcher(today).matches()) return false;
        String d = (String) deadline;
        if (!ISO_DAY.matcher(d).matches()) return false;
        try {
            String limit = java.time.LocalDate.parse(today).plusDays(14).toString();
            return d.compareTo(today) >= 0 && d.compareTo(limit) <= 0;
        } catch (Exception e) {
            return false;
        }
    }

    // ---- groups -----------------------------------------------------------------------

    /** Group of one row: key, label, order (string compare) and "always last". */
    public static final class GroupKey {
        public final String key, label, order;
        public final boolean last;
        public GroupKey(String key, String label, String order, boolean last) {
            this.key = key;
            this.label = label;
            this.order = order;
            this.last = last;
        }
    }

    /** A group of row indices (into the list given to {@link #group}). */
    public static final class Group {
        public final GroupKey g;
        public final List<Integer> rows = new ArrayList<>();
        Group(GroupKey g) { this.g = g; }
    }

    /** Claims: month of flight date (else paid date), newest first; NO DATE last. */
    public static GroupKey claimGroup(JSONObject r) {
        String m = claimMonth(r);
        if (m == null) return new GroupKey("none", "NO DATE", "1", true);
        int y = Integer.parseInt(m.substring(0, 4)), mo = Integer.parseInt(m.substring(5, 7));
        return new GroupKey(m, monthLabel(m), "0" + (9999 - y) + String.format(Locale.US, "%02d", 99 - mo), false);
    }

    /** Settlement status group order by tone (web SETTLE_GROUP_ORDER): blocked/missed first. */
    public static int settleToneOrder(String status) {
        switch (ReportDesign.tone(status)) {
            case "bad": return 0;
            case "warn": return 1;
            case "sky": return 2;
            case "good": return 3;
            case "plain": return 4;
            default: return 5;
        }
    }

    /**
     * Settlements: by status, most urgent tone first (Blocked / Missed, Pending /
     * Not open yet, Filed, Paid, Skipped / Ineligible / other), then by first
     * appearance in the list; rows without a status last under NO STATUS.
     */
    public static List<GroupKey> settleGroups(List<JSONObject> rows) {
        Map<String, Integer> first = new LinkedHashMap<>();
        for (int i = 0; i < rows.size(); i++) {
            String k = str(rows.get(i).opt("status"));
            if (!first.containsKey(k)) first.put(k, i);
        }
        List<GroupKey> out = new ArrayList<>();
        for (JSONObject r : rows) {
            String s = str(r.opt("status"));
            if (s.isEmpty()) out.add(new GroupKey("", "NO STATUS", "9", true));
            else out.add(new GroupKey(s, s.toUpperCase(Locale.US),
                    settleToneOrder(s) + String.format(Locale.US, "%05d", first.get(s)), false));
        }
        return out;
    }

    /**
     * Groups the given row order (indices) by key, keeping row order inside each
     * group; groups sorted by their order string. With {@code reverse} (the group
     * column sorted ascending) the non-last groups are reversed (web lgView).
     */
    public static List<Group> group(List<Integer> order, List<GroupKey> keyOf, boolean reverse) {
        Map<String, Group> m = new LinkedHashMap<>();
        for (int i : order) {
            GroupKey g = keyOf.get(i);
            Group gr = m.get(g.key);
            if (gr == null) { gr = new Group(g); m.put(g.key, gr); }
            gr.rows.add(i);
        }
        List<Group> gl = new ArrayList<>(m.values());
        Collections.sort(gl, (a, b) -> a.g.order.compareTo(b.g.order));
        if (reverse) {
            List<Group> head = new ArrayList<>(), tail = new ArrayList<>();
            for (Group g : gl) (g.g.last ? tail : head).add(g);
            Collections.reverse(head);
            head.addAll(tail);
            gl = head;
        }
        return gl;
    }

    public static String claimsN(int n) {
        return Models.fmtNum(n, 0) + " claim" + (n == 1 ? "" : "s");
    }

    /** "6 claims · $289.45": claimed sum (Active) or paid sum, else claimed (Archived). */
    public static String claimsGroupInfo(List<JSONObject> rs, boolean archived) {
        Double v;
        if (!archived) v = Models.claimColSum(rs, Models.CLAIMED_KEYS);
        else {
            v = Models.claimColSum(rs, Models.PAID_KEYS);
            if (v == null) v = Models.claimColSum(rs, Models.CLAIMED_KEYS);
        }
        return claimsN(rs.size()) + SEP + Models.fmtUsd(v == null ? 0 : v);
    }

    private static Double numSum(List<JSONObject> rs, String k) {
        double t = 0;
        boolean any = false;
        for (JSONObject r : rs) {
            Object v = r.opt(k);
            if (Models.isFiniteDouble(v)) { t += ((Number) v).doubleValue(); any = true; }
        }
        return any ? t : null;
    }

    /** "43 cases · est $7,450.50 · paid $173.37" (only the totals that exist). */
    public static String settleGroupInfo(List<JSONObject> rs) {
        Double est = numSum(rs, "estimated_amount"), paid = numSum(rs, "paid_amount");
        return Models.fmtNum(rs.size(), 0) + " case" + (rs.size() == 1 ? "" : "s")
                + (est != null ? SEP + "est " + Models.fmtUsd(est) : "")
                + (paid != null ? SEP + "paid " + Models.fmtUsd(paid) : "");
    }

    /** "17 of 17 · 2 groups" / "3 of 17 match · 1 group". */
    public static String countLine(int shown, int total, boolean filtered, int groups) {
        return Models.fmtNum(shown, 0) + " of " + Models.fmtNum(total, 0) + (filtered ? " match" : "")
                + SEP + groups + " group" + (groups == 1 ? "" : "s");
    }

    // ---- PB-314b v2.6.9: readable columns ---------------------------------------------

    private static final Pattern PLACEHOLDER = Pattern.compile(
            "(?i)^(?:not stated|n/?a|none|unknown|tbd|[-\u2013\u2014\u2026]+)$");

    /** Blank, or text that carries no value in a list cell ("Not stated", "n/a", "none", "—"). */
    public static boolean isPlaceholder(Object v) {
        if (ReportDesign.blank(v)) return true;
        if (v instanceof JSONObject) return ((JSONObject) v).length() == 0;
        if (v instanceof JSONArray) return ((JSONArray) v).length() == 0;
        if (v instanceof Number || v instanceof Boolean) return false;
        return PLACEHOLDER.matcher(String.valueOf(v).trim()).matches();
    }

    /** Rows whose {@code key} holds a real value (see {@link #isPlaceholder}). */
    public static int filledCount(List<JSONObject> rows, String key) {
        int n = 0;
        for (JSONObject r : rows) if (r != null && !isPlaceholder(r.opt(key))) n++;
        return n;
    }

    /**
     * A column is "mostly empty" when fewer than half of the rows have a real value
     * (an empty list counts as mostly empty). Such columns are left out of the row and
     * shown only in the tap-to-expand row, giving their width to the text columns.
     */
    public static boolean mostlyEmpty(List<JSONObject> rows, String key) {
        if (rows == null || rows.isEmpty()) return true;
        return filledCount(rows, key) * 2 < rows.size();
    }

    /** True when at least one row has a finite number (an amount) in any of {@code keys}. */
    public static boolean anyAmount(List<JSONObject> rows, String... keys) {
        for (JSONObject r : rows) {
            if (r == null) continue;
            for (String k : keys) {
                Object v = r.opt(k);
                if (ReportDesign.blank(v)) continue;
                if (Models.isFiniteDouble(v) || Models.claimAmount(v) != null) return true;
            }
        }
        return false;
    }

    /** One settlement amount cell: the paid amount when known, else the estimate. */
    public static final class Amount {
        /** Shown value, or null when the row has neither amount. */
        public final Double value;
        /** "paid", "est" or "" (no amount). */
        public final String kind;
        /** The estimate when a paid amount is shown too, else null. */
        public final Double alsoEst;
        Amount(Double value, String kind, Double alsoEst) { this.value = value; this.kind = kind; this.alsoEst = alsoEst; }

        /** Small label under the amount: "paid", "est", "paid · est $28.00" or "". */
        public String label() {
            if (value == null) return "";
            return alsoEst != null ? kind + SEP + "est " + Models.fmtUsd(alsoEst) : kind;
        }
    }

    private static Double finite(Object v) {
        return Models.isFiniteDouble(v) ? ((Number) v).doubleValue() : null;
    }

    /** Merged Amount column of a settlement row (paid_amount wins over estimated_amount). */
    public static Amount settleAmount(JSONObject r) {
        Double paid = r == null ? null : finite(r.opt("paid_amount"));
        Double est = r == null ? null : finite(r.opt("estimated_amount"));
        if (paid != null) return new Amount(paid, "paid", est);
        if (est != null) return new Amount(est, "est", null);
        return new Amount(null, "", null);
    }

    /**
     * Which columns fit a row of {@code avail} px (pure version of the list layout).
     * Fixed columns have {@code fixedPx[i] > 0}; flexible ones share the rest by
     * {@code weight[i]} and need at least {@code minPx[i]}. While something does not
     * fit, the column with the highest {@code drop} (> 0) is moved out (to the expanded
     * row); drop 0 columns always stay. Returns the kept flags.
     */
    public static boolean[] fit(int avail, int[] fixedPx, float[] weight, int[] minPx, int[] drop) {
        int n = fixedPx.length;
        boolean[] keep = new boolean[n];
        java.util.Arrays.fill(keep, true);
        while (true) {
            int fixed = 0;
            float wsum = 0;
            for (int i = 0; i < n; i++) {
                if (!keep[i]) continue;
                if (weight[i] > 0) wsum += weight[i];
                else fixed += fixedPx[i];
            }
            int space = avail - fixed;
            boolean ok = space >= 0;
            for (int i = 0; ok && i < n; i++) {
                if (keep[i] && weight[i] > 0 && space * weight[i] / wsum < minPx[i]) ok = false;
            }
            if (ok) return keep;
            int worst = -1;
            for (int i = 0; i < n; i++) {
                if (keep[i] && drop[i] > 0 && (worst < 0 || drop[i] > drop[worst])) worst = i;
            }
            if (worst < 0) return keep;
            keep[worst] = false;
        }
    }

    // ---- sorting ----------------------------------------------------------------------

    /** Sort value of a row for a column: Double, String, or null (blank). */
    public interface SortKey { Object of(JSONObject r); }

    /** Money / number columns: the amount; dates and text: the trimmed text. */
    public static Object sortValue(Object v, boolean numeric) {
        if (ReportDesign.blank(v)) return null;
        if (numeric) {
            Double n = Models.claimAmount(v);
            if (n == null) n = ReportDesign.num(v);
            return n;
        }
        if (Models.isFiniteDouble(v)) return ((Number) v).doubleValue();
        if (v instanceof JSONObject || v instanceof JSONArray) return DisplayText.of(v);
        return String.valueOf(v).trim();
    }

    /**
     * Stable sort of row indices (web lgView): blanks last, numbers numerically,
     * text naturally and case-insensitively; ties keep the source order.
     */
    public static List<Integer> sort(List<JSONObject> rows, List<Integer> idx, SortKey key, int dir) {
        List<Integer> out = new ArrayList<>(idx);
        if (key == null) return out;
        final int d = dir >= 0 ? 1 : -1;
        final Map<Integer, Object> keys = new java.util.HashMap<>();
        for (int i : out) keys.put(i, key.of(rows.get(i)));
        Collections.sort(out, (a, b) -> {
            Object x = keys.get(a), y = keys.get(b);
            if (x == null || y == null) return x == y ? a - b : x == null ? 1 : -1;
            int c;
            if (x instanceof Double && y instanceof Double) c = Double.compare((Double) x, (Double) y);
            else c = ReportDesign.naturalCompare(String.valueOf(x).toLowerCase(Locale.US), String.valueOf(y).toLowerCase(Locale.US));
            return c != 0 ? c * d : a - b;
        });
        return out;
    }
}
