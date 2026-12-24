package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * PB-289 v2.6.2: pure (no Android) model of the native report design system, a port
 * of the web "PB-289 report design system" (client.js rp* functions). Formatting
 * (counts are counts, money is $1,234.56, percents are 12.3%, dates "Dec 18, 2026",
 * empty is "—"), status tones, table column inference, search / filter / sort and
 * the KPI values of every redesigned lane. Views live in ReportKit. Unit tested by
 * ReportDesignTest. Stock and the United ledger do not use this class.
 */
public final class ReportDesign {
    private ReportDesign() {}

    public static final String DASH = "—";

    // ---- formatting -------------------------------------------------------------

    public static boolean blank(Object v) {
        return v == null || v == JSONObject.NULL || (v instanceof String && ((String) v).trim().isEmpty());
    }

    private static final Pattern NUM_STR = Pattern.compile("^-?\\d+(\\.\\d+)?$");
    private static final Pattern ISO_DAY = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern ISO_TS = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}T.*");

    static boolean numStr(Object v) {
        return v instanceof String && NUM_STR.matcher(((String) v).trim()).matches();
    }

    /** A plain number from a number or a numeric string, else null. */
    public static Double num(Object v) {
        if (Models.isFiniteDouble(v)) return ((Number) v).doubleValue();
        if (numStr(v)) return Double.parseDouble(((String) v).trim());
        return null;
    }

    static String text(Object v) {
        if (blank(v)) return "";
        if (v instanceof JSONObject || v instanceof JSONArray) return DisplayText.of(v);
        return DisplayText.cleanString(String.valueOf(v));
    }

    /** Money: $1,234.56. Blank is "—"; non-numeric text is shown as is. */
    public static String money(Object v) {
        Double n = Models.claimAmount(v);
        if (n != null) return Models.fmtUsd(n);
        return blank(v) ? DASH : text(v);
    }

    /** Count: 1,234 (never $). Fractions keep up to 2 decimals. */
    public static String count(Object v) {
        Double n = num(v);
        if (n != null) return Models.fmtNum(n, n == Math.rint(n) ? 0 : 2);
        return blank(v) ? DASH : text(v);
    }

    /** Percent: 12.3% (default 1 decimal). */
    public static String pct(Object v) { return pct(v, 1); }

    public static String pct(Object v, int dec) {
        Double n = num(v);
        if (n != null) return Models.fmtNum(n, dec) + "%";
        return blank(v) ? DASH : text(v);
    }

    /** Dates: "Dec 18, 2026"; timestamps "Dec 18 · 9:05 AM CT"; anything else as text. */
    public static String date(Object v) {
        if (blank(v)) return DASH;
        if (v instanceof String) {
            String s = ((String) v).trim();
            if (ISO_DAY.matcher(s).matches()) return Models.fmtDay(s);
            if (ISO_TS.matcher(s).matches()) return Models.fmtStamp(s);
            return text(s);
        }
        return text(v);
    }

    // ---- status tones (web RP_TONES) ------------------------------------------------

    private static final String[][] TONES = {
            {"\\b(un ?paid|not paid|not verified|unverified|not confirmed|unconfirmed|not open)\\b", "warn"},
            {"\\b(dropped|skipped|cancell?ed|archived|n a|none)\\b", "plain"},
            {"\\b(not found|verified gone|gone|removed|refunded|hit quicken|paid|approved|complete|completed|done|resolved|verified|confirmed|met|on track|ok|good|green|received|success|healthy|normal|routine|nothing to report|closed|flown)\\b", "good"},
            {"\\b(blocked|failed|fail|overdue|missed|denied|rejected|critical|high|late|expired|error|off track|red|action needed|over)\\b", "bad"},
            {"\\b(pending|awaiting|waiting|due|partial|manual|watch|amber|medium|review|needs?|open|stale|idle|expiring|requested|warning|heavy|found|gap)\\b", "warn"},
            {"\\b(submitted|filed|in transit|sent|scheduled|upcoming|in progress|active|new|candidate|low|info|light|queued|live)\\b", "sky"},
    };
    private static final Pattern[] TONE_RE = new Pattern[TONES.length];
    static {
        for (int i = 0; i < TONES.length; i++) TONE_RE[i] = Pattern.compile(TONES[i][0]);
    }

    /** good | sky | warn | bad | plain for a status text. */
    public static String tone(String s) {
        if (s == null) return "plain";
        String t = " " + s.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim() + " ";
        for (int i = 0; i < TONES.length; i++) if (TONE_RE[i].matcher(t).find()) return TONES[i][1];
        return "plain";
    }

    // ---- field-name driven formatting (web rpAuto) -------------------------------------

    static final Pattern COUNT_KEY = Pattern.compile("(^|_)(count|counts|n|num|number|qty|quantity|sites|cases|items|trips|steps|bots|reports|rows|days?|hours?|minutes?|mins|claims|tracked|filed|pending|blocked|found|submitted|confirmed|gone|other|rank|id|year|score|bpm|level|age|years|calories|kcal|lb|kg|sleep|readiness)(_|$)");
    static final Pattern PCT_KEY = Pattern.compile("(^|_)(pct|percent|percentage|share|ratio|utilization|util)(_|$)");
    static final Pattern MONEY_KEY = Pattern.compile("(^|_)(amount|amt|usd|dollars?|price|cost|costs|fee|fees|payout|paid|refund|refunded|balance|savings|income|pay|claimed|owed|outstanding|total_paid|paid_total|estimated_total|value_usd|cashback)(_|$)");
    static final Pattern STATUS_KEY = Pattern.compile("(^|_)(status|state|severity|verdict|flag|stage|result|tier|priority|risk|load_tier)(_|$)");

    public static boolean isCountKey(String k) { return k != null && COUNT_KEY.matcher(k.toLowerCase(Locale.US)).find(); }
    public static boolean isPctKey(String k) { return k != null && PCT_KEY.matcher(k.toLowerCase(Locale.US)).find(); }
    public static boolean isMoneyKey(String k) { return k != null && MONEY_KEY.matcher(k.toLowerCase(Locale.US)).find(); }
    public static boolean isStatusKey(String k) { return k != null && STATUS_KEY.matcher(k.toLowerCase(Locale.US)).find(); }

    /** Any scalar by its field name: counts first, then %, then money. */
    public static String auto(Object v, String key) {
        if (blank(v)) return DASH;
        if (v instanceof Boolean) return ((Boolean) v) ? "Yes" : "No";
        if (Models.isFiniteDouble(v)) {
            if (isCountKey(key)) return count(v);
            if (isPctKey(key)) return pct(v);
            if (isMoneyKey(key)) return money(v);
            return count(v);
        }
        if (v instanceof String) {
            String s = ((String) v).trim();
            if (ISO_DAY.matcher(s).matches() || ISO_TS.matcher(s).matches()) return date(s);
            return text(s);
        }
        return text(v);
    }

    // ---- columns ----------------------------------------------------------------------

    public interface Getter { Object get(JSONObject r); }

    public static final class Col {
        public final String key, title, type;
        public final Getter get;
        public Col(String key, String title, String type, Getter get) {
            this.key = key;
            this.title = title;
            this.type = type;
            this.get = get;
        }
        public Col(String key, String title, String type) { this(key, title, type, null); }
        public Object val(JSONObject r) { return get != null ? get.get(r) : r.opt(key); }
        public boolean numeric() { return "money".equals(type) || "count".equals(type) || "pct".equals(type); }
    }

    public static List<JSONObject> objs(JSONArray a) {
        List<JSONObject> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o);
        }
        return out;
    }

    /** web rpCols: preferred keys first, then every other key, with an inferred type. */
    public static List<Col> cols(List<JSONObject> list, String[] prefer, Map<String, String> types) {
        List<String> keys = new ArrayList<>();
        for (JSONObject r : list) {
            Iterator<String> it = r.keys();
            while (it.hasNext()) { String k = it.next(); if (!keys.contains(k)) keys.add(k); }
        }
        List<String> order = new ArrayList<>();
        if (prefer != null) for (String p : prefer) if (keys.contains(p)) order.add(p);
        for (String k : keys) if (!order.contains(k)) order.add(k);
        List<Col> out = new ArrayList<>();
        for (String k : order) {
            if (types != null && types.containsKey(k)) { out.add(new Col(k, Models.humanLabel(k), types.get(k))); continue; }
            out.add(new Col(k, Models.humanLabel(k), inferType(k, list)));
        }
        return out;
    }

    static String inferType(String k, List<JSONObject> list) {
        List<Object> vals = new ArrayList<>();
        for (JSONObject r : list) { Object v = r.opt(k); if (!blank(v)) vals.add(v); }
        if (vals.isEmpty()) return "auto";
        boolean allNum = true, allDate = true, allShortStr = true, anyLong = false;
        for (Object v : vals) {
            if (!Models.isFiniteDouble(v)) allNum = false;
            boolean isStr = v instanceof String;
            String s = isStr ? ((String) v).trim() : "";
            if (!isStr || !(ISO_DAY.matcher(s).matches() || ISO_TS.matcher(s).matches())) allDate = false;
            if (!isStr || s.length() > 48) allShortStr = false;
            if (isStr && s.length() > 70) anyLong = true;
        }
        if (allNum) return isCountKey(k) ? "count" : isPctKey(k) ? "pct" : isMoneyKey(k) ? "money" : "count";
        if (allDate) return "date";
        if (isStatusKey(k) && allShortStr) return "status";
        if (anyLong) return "long";
        return "auto";
    }

    public static Map<String, String> types(String... kv) {
        Map<String, String> m = new LinkedHashMap<>();
        for (int i = 0; i + 1 < kv.length; i += 2) m.put(kv[i], kv[i + 1]);
        return m;
    }

    /** Cell text for a value of a column type ("status" is the badge text). */
    public static String fmt(Object v, String type, String key) {
        switch (type == null ? "auto" : type) {
            case "money": return money(v);
            case "count": return count(v);
            case "pct": return pct(v);
            case "date": return date(v);
            case "status": return blank(v) ? DASH : text(v);
            case "text":
            case "long": return blank(v) ? DASH : text(v);
            default: return auto(v, key);
        }
    }

    // ---- search / filter / sort (web rpView) -------------------------------------------

    public interface TextOf { Object[] of(JSONObject r); }

    /** Table UI state (one per table). Survives re-renders while the same report is shown. */
    public static final class Query {
        public String q = "", filter = "", sortCol = "";
        public int dir = 1, limit = 100;
        public Query() {}
        public Query(String sortCol, int dir) { this.sortCol = sortCol; this.dir = dir; }
    }

    static Comparable<?> sortKey(Col c, JSONObject r) {
        Object v = c.val(r);
        if (blank(v)) return null;
        if ("money".equals(c.type)) return Models.claimAmount(v);
        if (c.numeric()) {
            Double n = num(v);
            if (n != null) return n;
            try { return Double.parseDouble(String.valueOf(v).replaceAll("[^0-9.\\-]", "")); } catch (Exception e) { return null; }
        }
        if (Models.isFiniteDouble(v)) return ((Number) v).doubleValue();
        return text(v).toLowerCase(Locale.US);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    static int cmp(Comparable a, Comparable b) {
        if (a instanceof Double && b instanceof Double) return Double.compare((Double) a, (Double) b);
        if (a instanceof Double || b instanceof Double) return String.valueOf(a).compareTo(String.valueOf(b));
        return naturalCompare((String) a, (String) b);
    }

    /** "item 2" before "item 10" (localeCompare numeric). */
    static int naturalCompare(String a, String b) {
        int i = 0, j = 0;
        while (i < a.length() && j < b.length()) {
            char ca = a.charAt(i), cb = b.charAt(j);
            if (Character.isDigit(ca) && Character.isDigit(cb)) {
                int si = i, sj = j;
                while (i < a.length() && Character.isDigit(a.charAt(i))) i++;
                while (j < b.length() && Character.isDigit(b.charAt(j))) j++;
                String na = a.substring(si, i).replaceFirst("^0+(?=.)", ""), nb = b.substring(sj, j).replaceFirst("^0+(?=.)", "");
                if (na.length() != nb.length()) return na.length() - nb.length();
                int c = na.compareTo(nb);
                if (c != 0) return c;
            } else {
                if (ca != cb) return ca - cb;
                i++;
                j++;
            }
        }
        return (a.length() - i) - (b.length() - j);
    }

    public static String filterValue(JSONObject r, Getter filter) {
        if (filter == null) return "";
        Object v = filter.get(r);
        return blank(v) ? "" : text(v).trim();
    }

    /** Filter values with counts, in first-seen order. */
    public static LinkedHashMap<String, Integer> filterCounts(List<JSONObject> rows, Getter filter) {
        LinkedHashMap<String, Integer> m = new LinkedHashMap<>();
        if (filter == null) return m;
        for (JSONObject r : rows) {
            String f = filterValue(r, filter);
            if (f.isEmpty()) continue;
            Integer n = m.get(f);
            m.put(f, n == null ? 1 : n + 1);
        }
        return m;
    }

    /** Filtered + searched + sorted rows (not limited). Stable: ties keep source order. */
    public static List<JSONObject> apply(List<JSONObject> rows, List<Col> cols, Query st, Getter filter, TextOf textOf) {
        if (!st.filter.isEmpty()) {
            boolean seen = false;
            for (JSONObject r : rows) if (filterValue(r, filter).equals(st.filter)) { seen = true; break; }
            if (!seen) st.filter = "";
        }
        final List<JSONObject> out = new ArrayList<>();
        String q = st.q == null ? "" : st.q.trim();
        for (JSONObject r : rows) {
            if (filter != null && !st.filter.isEmpty() && !filterValue(r, filter).equals(st.filter)) continue;
            if (!q.isEmpty()) {
                Object[] targets = textOf != null ? textOf.of(r) : new Object[]{r};
                List<Object> all = new ArrayList<>(Arrays.asList(targets));
                for (Col c : cols) all.add(fmt(c.val(r), c.type, c.key));
                if (!Models.matchesSearch(q, all.toArray())) continue;
            }
            out.add(r);
        }
        Col sc = null;
        for (Col c : cols) if (c.key.equals(st.sortCol)) sc = c;
        if (sc != null) {
            final Col col = sc;
            final int dir = st.dir >= 0 ? 1 : -1;
            // Collections.sort is stable: ties keep the source order. Blanks always sort last.
            Collections.sort(out, (a, b) -> {
                Comparable<?> x = sortKey(col, a), y = sortKey(col, b);
                if (x == null || y == null) return x == y ? 0 : x == null ? 1 : -1;
                return cmp(x, y) * dir;
            });
        }
        return out;
    }

    /** Tap on a sort header: same column flips, a new column starts desc for numbers / dates. */
    public static void toggleSort(Query st, Col c) {
        if (c.key.equals(st.sortCol)) st.dir = -st.dir;
        else {
            st.sortCol = c.key;
            st.dir = c.numeric() || "date".equals(c.type) ? -1 : 1;
        }
    }

    public static String countLine(int shown, int total, boolean filtered, String unit) {
        return Models.fmtNum(shown, 0) + " of " + Models.fmtNum(total, 0) + " " + unit + (filtered ? " match" : "");
    }

    // ---- KPI ----------------------------------------------------------------------------

    public static final class Kpi {
        public final String label, value, sub, tone, key;
        public Double bar; // optional progress (0..100)
        public Kpi(String label, String value, String sub, String tone, String key) {
            this.label = label;
            this.value = value == null || value.isEmpty() ? DASH : value;
            this.sub = sub == null ? "" : sub;
            this.tone = tone == null ? "" : tone;
            this.key = key == null ? "" : key;
        }
        @Override public String toString() { return label + "=" + value + (sub.isEmpty() ? "" : " (" + sub + ")"); }
    }

    public static Kpi find(List<Kpi> list, String key) {
        for (Kpi k : list) if (k.key.equals(key)) return k;
        return null;
    }

    private static String plural(double n, String one) {
        return Models.fmtNum(n, 0) + " " + one + (n == 1 ? "" : "s");
    }

    // ---- 1. returns ---------------------------------------------------------------------

    static boolean has(JSONObject o, String k) { return !blank(o.opt(k)); }

    public static double amount(JSONObject o) {
        Double d = Models.claimAmount(o.opt("amount"));
        return d == null ? 0 : d;
    }

    public static List<Kpi> returnsKpis(List<JSONObject> items) {
        int open = 0, transit = 0, awaiting = 0, done = 0;
        double total = 0, outstanding = 0;
        for (JSONObject v : items) {
            double a = amount(v);
            total += a;
            boolean q = has(v, "hit_quicken");
            if (q) { done++; continue; }
            open++;
            outstanding += a;
            if (has(v, "received")) awaiting++;
            else if (has(v, "sent_out") || has(v, "sent")) transit++;
        }
        List<Kpi> k = new ArrayList<>();
        k.add(new Kpi("Open returns", count(open), Models.fmtUsd(outstanding) + " outstanding", "amb", "open"));
        k.add(new Kpi("In transit", count(transit), "sent, not yet received", "sky", "transit"));
        k.add(new Kpi("Awaiting refund", count(awaiting), "received by vendor", "amb", "awaiting"));
        k.add(new Kpi("Refunded · hit Quicken", count(done), "credit confirmed", "em", "done"));
        k.add(new Kpi("Total amount", Models.fmtUsd(total), plural(items.size(), "item"), "navy", "total"));
        return k;
    }

    /** Status pill filter for returns: "" (all), "Open" (not yet in Quicken) or a status text. */
    public static boolean returnsMatch(JSONObject item, String f) {
        if (f == null || f.isEmpty() || "All".equals(f)) return true;
        if ("Open".equals(f)) return !has(item, "hit_quicken");
        return Models.returnStatus(item).equalsIgnoreCase(f);
    }

    public static Object returnsSent(JSONObject v) {
        Object so = v.opt("sent_out");
        return !blank(so) ? so : v.opt("sent");
    }

    public static List<Col> returnsCols() {
        List<Col> c = new ArrayList<>();
        c.add(new Col("date", "Date", "date", r -> !blank(r.opt("date")) ? r.opt("date") : r.opt("requested")));
        c.add(new Col("vendor", "Vendor", "text"));
        c.add(new Col("product", "Product", "text", r -> !blank(r.opt("product")) ? r.opt("product") : r.opt("item")));
        c.add(new Col("amount", "Amount", "money"));
        c.add(new Col("sent_out", "Sent out", "date", ReportDesign::returnsSent));
        c.add(new Col("received", "Received", "date"));
        c.add(new Col("hit_quicken", "Hit Quicken", "date"));
        c.add(new Col("status", "Status", "status", Models::returnStatus));
        return c;
    }

    // ---- 2. cards ---------------------------------------------------------------------

    public static List<Kpi> cardsKpis(JSONObject x, boolean v2, int[] legacy) {
        List<Kpi> k = new ArrayList<>();
        if (v2) {
            JSONObject s = x == null ? null : x.optJSONObject("summary");
            if (s != null) {
                if (!blank(s.opt("groups_retained")))
                    k.add(new Kpi("Offer groups retained", count(s.opt("groups_retained")), "cashback offer / issuer groups", "amb", "groups_retained"));
                if (!blank(s.opt("card_level_rows")))
                    k.add(new Kpi("Card-level rows", count(s.opt("card_level_rows")), "eligible rows", "em", "card_level_rows"));
                if (!blank(s.opt("activation_status")))
                    k.add(new Kpi("Activation / sync", count(s.opt("activation_status")), "status", "sky", "activation_status"));
                Iterator<String> it = s.keys();
                int extra = 0;
                while (it.hasNext() && extra < 6) {
                    String key = it.next();
                    if (key.equals("groups_retained") || key.equals("card_level_rows") || key.equals("activation_status")) continue;
                    Object v = s.opt(key);
                    if (blank(v) || v instanceof JSONObject || v instanceof JSONArray) continue;
                    k.add(new Kpi(Models.humanLabel(key), auto(v, key), "", "", key));
                    extra++;
                }
            }
            JSONArray all = x == null ? null : x.optJSONArray("all_offers");
            JSONArray soon = x == null ? null : x.optJSONArray("expiring_soon");
            if (all != null) k.add(new Kpi("All offers", count(all.length()), "active cashback offers", "navy", "all_offers"));
            if (soon != null) k.add(new Kpi("Expiring soon", count(soon.length()), "act before they lapse", "bad", "expiring_soon"));
        } else if (legacy != null && legacy.length >= 4) {
            k.add(new Kpi("Total offers", count(legacy[0]), "", "navy", "total"));
            k.add(new Kpi("Distinct merchants", count(legacy[1]), "", "em", "merchants"));
            k.add(new Kpi("Distinct cards", count(legacy[2]), "", "sky", "cards"));
            k.add(new Kpi("Expiring ≤7 days", count(legacy[3]), "", "bad", "expiring"));
        }
        return k;
    }

    // ---- 3. health ----------------------------------------------------------------------

    static Object pick(Object... vals) {
        for (Object v : vals) if (!blank(v)) return v;
        return null;
    }

    static JSONObject objOr(Object v, String key) {
        if (v instanceof JSONObject) return (JSONObject) v;
        JSONObject o = new JSONObject();
        try { if (!blank(v)) o.put(key, v); } catch (Exception ignored) {}
        return o;
    }

    /** Number with a unit ("212.4 lb", "7.5 h", "8,432"), never money. */
    public static String unit(Object v, String unit, int dec) {
        if (blank(v)) return DASH;
        Double n = num(v);
        if (n != null) return Models.fmtNum(n, dec) + (unit == null || unit.isEmpty() ? "" : " " + unit);
        return text(v);
    }

    static void delta(List<String> out, String label, Object v, String unit) {
        if (blank(v)) return;
        Double d = num(v);
        if (d != null) {
            String sign = d > 0 ? "+" : (d < 0 ? "−" : "±");
            out.add(label + " " + sign + Models.fmtNum(Math.abs(d), 1) + " " + unit);
        } else out.add(label + " " + text(v));
    }

    static String join(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(p.trim());
        }
        return sb.toString();
    }

    public static List<Kpi> healthKpis(JSONObject x) {
        JSONObject w = objOr(x.opt("weight"), "value");
        Object wu = pick(w.opt("unit"), x.opt("weight_unit"));
        String wUnit = wu == null ? "lb" : text(wu);
        List<String> ws = new ArrayList<>();
        delta(ws, "7d", pick(w.opt("change_7d"), w.opt("delta_7d"), x.opt("weight_change_7d"), x.opt("weight_delta_7d")), wUnit);
        delta(ws, "30d", pick(w.opt("change_30d"), w.opt("delta_30d"), x.opt("weight_change_30d"), x.opt("weight_delta_30d")), wUnit);
        if (ws.isEmpty()) delta(ws, "Change", pick(w.opt("change"), x.opt("weight_change"), x.opt("weight_delta")), wUnit);
        Object bmi = pick(w.opt("bmi"), x.opt("bmi"));
        if (bmi != null) ws.add("BMI " + unit(bmi, "", 1));

        JSONObject sl = objOr(x.opt("sleep"), "hours");
        Object slRaw = pick(sl.opt("hours"), sl.opt("value"), sl.opt("duration"));
        String slVal = num(slRaw) != null ? unit(slRaw, "h", 1) : unit(slRaw, "", 1);
        String slSub = join(!blank(sl.opt("score")) ? "Score " + unit(sl.opt("score"), "", 0) : null,
                blank(sl.opt("note")) ? null : text(sl.opt("note")));

        JSONObject rd = objOr(x.opt("readiness"), "score");
        String rdVal = unit(pick(rd.opt("score"), rd.opt("value")), "", 0);
        String rdSub = blank(rd.opt("note")) ? "" : text(rd.opt("note"));

        JSONObject st = objOr(x.opt("steps"), "latest");
        String stVal = unit(pick(st.opt("latest"), st.opt("value"), st.opt("yesterday"), st.opt("today")), "", 0);
        Object st7 = pick(st.opt("avg_7d"), st.opt("average_7d"), st.opt("seven_day_avg"));
        Object st30 = pick(st.opt("avg_30d"), st.opt("average_30d"), st.opt("thirty_day_avg"));
        String stSub = join(st7 != null ? "7d avg " + unit(st7, "", 0) : null, st30 != null ? "30d avg " + unit(st30, "", 0) : null);

        Object hrRaw = x.has("resting_hr") ? x.opt("resting_hr") : x.opt("resting_heart_rate");
        JSONObject hr = objOr(hrRaw, "latest");
        String hrVal = unit(pick(hr.opt("latest"), hr.opt("value"), hr.opt("bpm")), "bpm", 0);
        Object hr7 = pick(hr.opt("avg_7d"), hr.opt("average_7d"));
        String hrSub = hr7 != null ? "7d avg " + unit(hr7, "bpm", 0) : "";

        Object fdRaw = pick(x.opt("food_yesterday"), x.opt("yesterday_food"), x.opt("food_estimate"));
        JSONObject fd = fdRaw instanceof JSONObject ? (JSONObject) fdRaw : objOr(fdRaw, num(fdRaw) != null ? "calories" : "summary");
        Object cal = pick(fd.opt("calories"), fd.opt("kcal"), fd.opt("estimate"));
        String fdVal = cal != null ? unit(cal, "kcal", 0) : unit(pick(fd.opt("summary"), fd.opt("note")), "", 0);
        List<String> macros = new ArrayList<>();
        if (!blank(fd.opt("protein_g"))) macros.add("P " + unit(fd.opt("protein_g"), "g", 0));
        if (!blank(fd.opt("carbs_g"))) macros.add("C " + unit(fd.opt("carbs_g"), "g", 0));
        if (!blank(fd.opt("fat_g"))) macros.add("F " + unit(fd.opt("fat_g"), "g", 0));
        String fdSub = join(joinList(macros), cal != null && !blank(fd.opt("summary")) ? text(fd.opt("summary")) : null);

        HealthModel.LifeExpectancy le = HealthModel.parseLifeExpectancy(x.opt("life_expectancy"));
        String leVal = le.value instanceof Number ? unit(le.value, "yrs", 0) : unit(le.value, "", 0);

        List<Kpi> k = new ArrayList<>();
        k.add(new Kpi("Weight", unit(pick(w.opt("value"), w.opt("latest"), w.opt("current")), wUnit, 1), joinList(ws), "navy", "weight"));
        k.add(new Kpi("Sleep", slVal, slSub, "sky", "sleep"));
        k.add(new Kpi("Readiness", rdVal, rdSub, "em", "readiness"));
        k.add(new Kpi("Steps", stVal, stSub, "sky", "steps"));
        k.add(new Kpi("Resting HR", hrVal, hrSub, "", "resting_hr"));
        k.add(new Kpi("Yesterday's food", fdVal, fdSub, "amb", "food"));
        k.add(new Kpi("Life expectancy", leVal, le.tileSub(), "em", "life_expectancy"));
        return k;
    }

    private static String joinList(List<String> l) {
        StringBuilder sb = new StringBuilder();
        for (String s : l) { if (sb.length() > 0) sb.append(" · "); sb.append(s); }
        return sb.toString();
    }

    // ---- 4. claims ---------------------------------------------------------------------

    public static List<Kpi> claimsKpis(Models.ClaimsView v) {
        List<Kpi> k = new ArrayList<>();
        k.add(new Kpi("Total claimed", Models.usdOrDash(v.totalClaimed), "Active + Archived", "navy", "total_claimed"));
        k.add(new Kpi("Total paid", Models.usdOrDash(v.totalPaid), "Active + Archived", "em", "total_paid"));
        k.add(new Kpi("Active · open / unpaid", Models.usdOrDash(v.activeAmount), plural(v.activeCount, "claim"), "amb", "active"));
        k.add(new Kpi("Archived · paid", Models.usdOrDash(v.archivedAmount), plural(v.archivedCount, "claim"), "sky", "archived"));
        int extras = 0;
        for (Models.ClaimsSummaryExtra e : v.summary.extra) {
            if (extras++ >= 8) break;
            Double amt = Models.claimAmount(e.value);
            String val = Models.isMoneyKey(e.key) && amt != null ? Models.fmtUsd(amt)
                    : Models.isFiniteDouble(e.value) ? count(e.value) : text(e.value);
            k.add(new Kpi(e.label, val, "", "", e.key));
        }
        return k;
    }

    /** Legacy claims board (cases). */
    public static List<Kpi> casesKpis(List<JSONObject> cases) {
        int paid = 0;
        double expected = 0;
        boolean hasExp = false;
        for (JSONObject c : cases) {
            String s = text(c.opt("status")).toLowerCase(Locale.US);
            if (s.contains("paid") && !s.contains("unpaid")) paid++;
            Double e = Models.claimAmount(c.opt("expected"));
            if (e != null) { expected += e; hasExp = true; }
        }
        List<Kpi> k = new ArrayList<>();
        k.add(new Kpi("Cases", count(cases.size()), "", "navy", "cases"));
        k.add(new Kpi("Paid", count(paid), "", "em", "paid"));
        k.add(new Kpi("Open", count(cases.size() - paid), "", "amb", "open"));
        if (hasExp) k.add(new Kpi("Expected", Models.fmtUsd(expected), "", "", "expected"));
        return k;
    }

    public static final String[] CLAIM_PREFER = {"flight_date", "flight", "claim_type", "pairing_or_report",
            "amount_claimed", "amount_paid", "status", "paid_date", "confirmation", "notes"};

    public static Map<String, String> claimTypes() {
        return types("amount_claimed", "money", "amount_paid", "money", "flight_date", "date", "paid_date", "date",
                "status", "status", "notes", "long", "confirmation", "text", "flight", "text", "pairing_or_report", "text");
    }

    // ---- 5. privacy ----------------------------------------------------------------------

    public static final String[][] PRIVACY_KPIS = {
            {"total_sites_tracked", "Sites tracked", "navy"},
            {"verified_gone_count", "Verified gone", "em"},
            {"confirmed_count", "Confirmed", "em"},
            {"submitted_count", "Submitted", "sky"},
            {"active_found_count", "Active / found", "amb"},
            {"blocked_count", "Blocked", "bad"},
            {"not_found_count", "Not found", ""},
            {"other_count", "Other", ""},
    };

    /** {key, title, eyebrow, preferred columns...} */
    public static final String[][] PRIVACY_SECTIONS = {
            {"removals_verified_and_confirmed", "Removals verified & confirmed", "VERIFIED", "person,site,status,date_updated,proof_summary"},
            {"active_and_submitted_removals", "Active & submitted removals", "IN PROGRESS", "person,site,status,date_updated,current_state,next_step"},
            {"blocked_and_manual_items", "Blocked & manual items", "NEEDS ATTENTION", "person,site,status,blocker_reason,date_updated,next_step"},
    };

    public static Map<String, String> privacyTypes() {
        return types("date_updated", "date", "last_check", "date", "proof_summary", "long", "next_step", "long",
                "current_state", "long", "blocker_reason", "long", "next_action", "long", "status", "status");
    }

    public static List<Kpi> privacyKpis(JSONObject x) {
        List<Kpi> k = new ArrayList<>();
        Set<String> used = new HashSet<>();
        for (String[] d : PRIVACY_KPIS) {
            used.add(d[0]);
            if (blank(x.opt(d[0]))) continue;
            k.add(new Kpi(d[1], count(x.opt(d[0])), "", d[2], d[0]));
        }
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String key = it.next();
            if (used.contains(key) || !key.endsWith("_count") || !Models.isFiniteDouble(x.opt(key))) continue;
            k.add(new Kpi(Models.humanLabel(key.substring(0, key.length() - 6)), count(x.opt(key)), "", "", key));
        }
        JSONArray sites = x.optJSONArray("sites");
        if (k.isEmpty() && sites != null && sites.length() > 0)
            k.add(new Kpi("Sites tracked", count(sites.length()), "", "navy", "total_sites_tracked"));
        return k;
    }

    /** Keys the privacy screen shows itself; everything else goes to "More details". */
    public static Set<String> privacyKnown(JSONObject x) {
        Set<String> s = new HashSet<>(Arrays.asList("sites", "report_date", "last_rescan_date", "household_scope",
                "executive_summary", "changes_since_last_report"));
        for (String[] d : PRIVACY_KPIS) s.add(d[0]);
        for (String[] d : PRIVACY_SECTIONS) s.add(d[0]);
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (k.endsWith("_count") && Models.isFiniteDouble(x.opt(k))) s.add(k);
        }
        return s;
    }

    // ---- 6. usage --------------------------------------------------------------------------

    /** used / cap as a percent (0..), null when either is missing. */
    public static Double usagePct(JSONObject x) {
        Double used = num(x.opt("used")), cap = num(x.opt("cap"));
        if (used == null || cap == null || cap == 0) return null;
        return used / cap * 100.0;
    }

    public static String usageTone(Double pct) {
        if (pct == null) return "navy";
        return pct >= 90 ? "bad" : pct >= 70 ? "amb" : "em";
    }

    /** Bot share as a percent: fractions (0..1) become percents; else parse share_label. */
    public static Double shareNum(JSONObject r) {
        Object s = r.opt("share");
        if (Models.isFiniteDouble(s)) {
            double d = ((Number) s).doubleValue();
            return d >= 0 && d <= 1 && d != Math.rint(d) ? d * 100 : d;
        }
        if (numStr(s)) return Double.parseDouble(((String) s).trim());
        String l = text(r.opt("share_label")).replaceAll("[^0-9.\\-]", "");
        try { return l.isEmpty() ? null : Double.parseDouble(l); } catch (Exception e) { return null; }
    }

    public static String shareText(JSONObject r) {
        if (!blank(r.opt("share_label"))) return text(r.opt("share_label"));
        Double n = shareNum(r);
        return n != null ? pct(n) : auto(r.opt("share"), "share");
    }

    static boolean activeState(Object s) {
        String t = text(s).toLowerCase(Locale.US);
        return t.matches(".*\\b(active|on|running|live)\\b.*");
    }

    public static List<Kpi> usageKpis(JSONObject x) { return usageKpis(x, null); }

    /** PB-297 fix1: {@code awaiting} (when not null) = proposals not yet approved / denied. */
    public static List<Kpi> usageKpis(JSONObject x, Integer awaiting) {
        Double pct = usagePct(x);
        List<JSONObject> bots = objs(x.optJSONArray("bots"));
        List<Kpi> k = new ArrayList<>();
        Kpi used = new Kpi("Weekly usage", pct == null ? auto(x.opt("used"), "used") : pct(pct),
                pct == null ? "" : Models.fmtNum(num(x.opt("used")), 2) + " of " + Models.fmtNum(num(x.opt("cap")), 2) + " used",
                usageTone(pct), "used");
        if (pct != null) used.bar = Math.max(0, Math.min(100, pct));
        k.add(used);
        String reset = blank(x.opt("reset")) ? DASH : date(x.opt("reset"));
        k.add(new Kpi("Resets", reset, blank(x.opt("as_of")) ? "" : "As of " + date(x.opt("as_of")), "navy", "reset"));
        int active = 0;
        for (JSONObject b : bots) if (activeState(b.opt("state"))) active++;
        k.add(new Kpi("Bots tracked", count(bots.size()), count(active) + " active", "sky", "bots"));
        if (x.optJSONArray("proposals") != null)
            k.add(new Kpi("Proposals", count(awaiting != null ? awaiting : x.optJSONArray("proposals").length()), "awaiting review", "amb", "proposals"));
        return k;
    }

    public static Map<String, String> usageTypes() {
        return types("bot_pct", "pct", "chats_pct", "pct", "routines_pct", "pct", "total_share_pct", "pct",
                "share_pct", "pct", "pct", "pct", "usage_pct", "pct", "percent", "pct",
                "last_active", "date", "load_tier", "status", "state", "status", "day", "text");
    }

    /** Usage table columns: "share" is a percent (label or number), "share_label" folded into it. */
    public static List<Col> usageCols(List<JSONObject> rows, String[] prefer) {
        boolean hasShare = false;
        for (JSONObject r : rows) if (r.has("share")) { hasShare = true; break; }
        List<Col> out = new ArrayList<>();
        for (Col c : cols(rows, prefer, usageTypes())) {
            if ("share".equals(c.key)) out.add(new Col("share", "Share", "pct", ReportDesign::shareNum));
            else if ("share_label".equals(c.key) && hasShare) continue;
            else out.add(c);
        }
        return out;
    }

    public static final class TrendDay {
        public final String label;
        public final double bot, routines, chats, total;
        TrendDay(String label, double bot, double routines, double chats, double total) {
            this.label = label;
            this.bot = bot;
            this.routines = routines;
            this.chats = chats;
            this.total = total;
        }
    }

    private static double nz(Object v) {
        Double d = num(v);
        return d == null ? 0 : d;
    }

    public static List<TrendDay> trend(JSONArray list) {
        List<TrendDay> out = new ArrayList<>();
        for (JSONObject d : objs(list)) {
            double b = nz(d.opt("bot_pct")), r = nz(d.opt("routines_pct")), c = nz(d.opt("chats_pct"));
            Double t = num(d.opt("total_share_pct"));
            String day = text(d.opt("day"));
            String label = ISO_DAY.matcher(day).matches() ? shortDay(day) : (day.length() > 10 ? day.substring(0, 10) : day);
            out.add(new TrendDay(label, b, r, c, t != null ? t : b + r + c));
        }
        return out;
    }

    static String shortDay(String iso) {
        String f = Models.fmtDay(iso);
        int comma = f.indexOf(',');
        return comma > 0 ? f.substring(0, comma) : f;
    }

    /** Rounded axis ticks 0..top (4 steps, 1/2/2.5/5 x 10^n). */
    public static List<Double> niceTicks(double max) {
        List<Double> t = new ArrayList<>();
        if (!(max > 0)) { t.add(0.0); t.add(1.0); return t; }
        double raw = max / 4, mag = Math.pow(10, Math.floor(Math.log10(raw))), step = mag;
        for (double m : new double[]{1, 2, 2.5, 5, 10}) { step = m * mag; if (step >= raw) break; }
        for (double v = 0; v < max + step * 0.999; v += step) t.add(Math.round(v * 1000) / 1000.0);
        return t;
    }

    // ---- 7. settlements -------------------------------------------------------------------

    public static List<Kpi> settlementsKpis(JSONObject x) {
        List<JSONObject> cases = objs(x.optJSONArray("cases"));
        JSONObject s = x.optJSONObject("summary");
        if (s == null) s = new JSONObject();
        int filed = 0, pending = 0, paid = 0;
        double est = 0, paidSum = 0;
        for (JSONObject c : cases) {
            String st = Models.settleNorm(c.optString("status", ""));
            if (st.equals("filed")) filed++;
            else if (st.equals("pending")) pending++;
            else if (st.equals("paid")) paid++;
            Double e = Models.claimAmount(c.opt("estimated_amount")), p = Models.claimAmount(c.opt("paid_amount"));
            if (e != null) est += e;
            if (p != null) paidSum += p;
        }
        List<Kpi> k = new ArrayList<>();
        k.add(new Kpi("Cases", count(pickNum(s, "total_cases", cases.size())), blank(s.opt("as_of")) ? "Robo 2" : "As of " + date(s.opt("as_of")), "navy", "total_cases"));
        k.add(new Kpi("Filed", count(pickNum(s, "filed", filed)), "claims submitted", "sky", "filed"));
        k.add(new Kpi("Pending", count(pickNum(s, "pending", pending)), "action or answer due", "amb", "pending"));
        k.add(new Kpi("Paid", count(pickNum(s, "paid", paid)), "closed with payout", "em", "paid"));
        k.add(new Kpi("Estimated total", Models.fmtUsd(pickNum(s, "estimated_total", est)), "", "", "estimated_total"));
        k.add(new Kpi("Paid total", Models.fmtUsd(pickNum(s, "paid_total", paidSum)), "", "em", "paid_total"));
        String[][] extra = {
                {"blocked_needs_id", "Blocked · needs ID", "bad"},
                {"not_open_yet", "Not open yet", ""},
                {"dropped_or_skipped", "Dropped / skipped", ""},
                {"new_candidates_awaiting_val", "New candidates", "sky"},
        };
        for (String[] e : extra) if (Models.isFiniteDouble(s.opt(e[0]))) k.add(new Kpi(e[1], count(s.opt(e[0])), "", e[2], e[0]));
        return k;
    }

    static double pickNum(JSONObject s, String k, double fb) {
        Double d = Models.isFiniteDouble(s.opt(k)) ? s.optDouble(k) : null;
        return d != null ? d : fb;
    }

    // ---- 8. travel ---------------------------------------------------------------------------

    public static List<Kpi> travelKpis(List<Models.ReportRow> rows) {
        int active = 0, total = 0;
        for (TravelModel.Trip t : TravelModel.trips(rows)) {
            total++;
            String s = t.status();
            if (!"completed".equals(s) && !"cancelled".equals(s)) active++;
        }
        List<JSONObject> flags = TravelModel.riskFlags(rows);
        int high = 0;
        for (JSONObject f : flags) if ("high".equals(TravelModel.opt(f, "severity"))) high++;
        Models.ReportRow ov = TravelModel.latestOverview(rows);
        JSONArray conf = ov != null && ov.data != null ? ov.data.optJSONArray("calendar_conflicts") : null;
        int briefs = TravelModel.archive(rows).size();
        List<Kpi> k = new ArrayList<>();
        k.add(new Kpi("Active & upcoming trips", count(active), count(total) + " tracked", "navy", "trips"));
        k.add(new Kpi("Risk flags", count(flags.size()), high > 0 ? count(high) + " high" : "none high", flags.isEmpty() ? "em" : high > 0 ? "bad" : "amb", "risk_flags"));
        k.add(new Kpi("Calendar conflicts", count(conf == null ? 0 : conf.length()), "", conf != null && conf.length() > 0 ? "amb" : "em", "conflicts"));
        k.add(new Kpi("Trip briefs", count(briefs), "in the archive", "sky", "briefs"));
        return k;
    }

    // ---- generic + archive ---------------------------------------------------------------------

    /** Generic report split: [numbers, short scalars, long text, objects/arrays] key lists. */
    public static List<List<String>> genericSplit(JSONObject x, Set<String> skip) {
        List<String> nums = new ArrayList<>(), shorts = new ArrayList<>(), longs = new ArrayList<>(), deep = new ArrayList<>();
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (skip != null && skip.contains(k)) continue;
            Object v = x.opt(k);
            if (blank(v)) continue;
            if (Models.isFiniteDouble(v)) nums.add(k);
            else if (v instanceof Boolean || (v instanceof String && ((String) v).length() <= 90)) shorts.add(k);
            else if (v instanceof String) longs.add(k);
            else if (v instanceof JSONObject || v instanceof JSONArray) deep.add(k);
        }
        List<List<String>> out = new ArrayList<>();
        out.add(nums);
        out.add(shorts);
        out.add(longs);
        out.add(deep);
        return out;
    }

    /** "Dec 18, 2026 · Type · rev 2" (web rpLiving archive). */
    public static String archiveLabel(String lane, Models.ReportRow r) {
        String d = Models.dateOf(r);
        String day = d == null || d.isEmpty() ? r.displayDate() : Models.fmtDay(d);
        return day + " · " + Models.typeLabel(lane, r.reportType) + (r.revision > 0 ? " · rev " + r.revision : "");
    }

    public static List<Models.ReportRow> archiveRows(List<Models.ReportRow> rows, Models.ReportRow current) {
        List<Models.ReportRow> out = new ArrayList<>();
        if (rows == null) return out;
        for (Models.ReportRow r : rows) if (current == null || !r.key.equals(current.key)) out.add(r);
        return out;
    }

    /** Header sync line: "Type · revision N". */
    public static String syncLine(String lane, Models.ReportRow r) {
        if (r == null) return "";
        return Models.typeLabel(lane, r.reportType) + (r.revision > 0 ? " · revision " + r.revision : "");
    }
}
