package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * PB-393 v2.6.15: pure logic for the Price Drop Report (lane pricedrop, report_type
 * price_drop). Change, color, status and totals are computed here from the bot's raw
 * rows (PLAN.md §3: never trusted from the bot). No android.* so it is JVM-testable.
 */
public final class PriceDropModel {
    private PriceDropModel() {}

    public static final String LANE = "pricedrop";
    public static final String TYPE = "price_drop";
    public static final String DECISION_PATH = "/api/pricedrop/decision";
    /** Computed status label stored on each row copy (ledger filter key). */
    public static final String K_STATUS = "_pd_status";
    public static final String K_COLOR = "_pd_color";
    public static final String GREEN = "g", YELLOW = "y", GRAY = "n", RED = "r";

    static Double num(Object v) {
        return Models.isFiniteDouble(v) ? ((Number) v).doubleValue() : null;
    }

    static double round(double v, int places) {
        double f = Math.pow(10, places);
        return Math.round(v * f) / f;
    }

    /** now - paid rounded to cents, or null when the price is unverified. */
    public static Double change(JSONObject r) {
        Double paid = num(r.opt("paid_unit")), now = num(r.opt("now_price"));
        return paid == null || now == null ? null : round(now - paid, 2);
    }

    /** change / paid × 100 rounded to 1 decimal, or null. */
    public static Double pct(JSONObject r) {
        Double c = change(r), paid = num(r.opt("paid_unit"));
        return c == null || paid == null || paid <= 0 ? null : round(c / paid * 100, 1);
    }

    public static boolean recovered(JSONObject r) { return r.optBoolean("difference_recovered", false); }

    public static boolean okToContact(JSONObject r) { return r.optBoolean("ok_to_contact_vendor", false); }

    static LocalDate day(String s) {
        if (s == null || s.length() < 10) return null;
        try { return LocalDate.parse(s.substring(0, 10)); } catch (Exception e) { return null; }
    }

    /** Days from as_of to the deadline (negative = passed), or null when either is missing. */
    public static Long daysLeft(JSONObject r, String asOf) {
        LocalDate d = day(r.optString("deadline", null)), a = day(asOf);
        return d == null || a == null ? null : ChronoUnit.DAYS.between(a, d);
    }

    static boolean openRoute(JSONObject r) {
        String c = r.optString("claim_route", "none");
        return !c.isEmpty() && !"none".equals(c);
    }

    /** red > yellow > green > gray (PLAN.md §3); a recovered row is green. */
    public static String color(JSONObject r, String asOf) {
        if (recovered(r)) return GREEN;
        Double c = change(r);
        Long left = daysLeft(r, asOf);
        if (c == null || (left != null && left < 0)) return RED;
        if (c < 0 && (-c < 3 || (left != null && left <= 5))) return YELLOW;
        if (c < 0 && openRoute(r)) return GREEN;
        return GRAY;
    }

    public static String status(JSONObject r, String asOf) {
        if (recovered(r)) return "Recovered";
        Double c = change(r);
        switch (color(r, asOf)) {
            case RED: return c == null ? "Not verified" : "Expired";
            case YELLOW: return -c < 3 ? "Small drop" : "Due soon";
            case GREEN: return "Claimable";
            default: return c != null && c < 0 ? "No claim route" : "No drop";
        }
    }

    /** Ledger tone of a computed status (good / warn / bad / plain). */
    public static String tone(String status) {
        switch (status == null ? "" : status) {
            case "Claimable": case "Recovered": return "good";
            case "Small drop": case "Due soon": return "warn";
            case "Expired": case "Not verified": return "bad";
            default: return "plain";
        }
    }

    /** Open, verified, unexpired, unrecovered drop with a claim route (counts toward Total claimable). */
    public static boolean claimable(JSONObject r, String asOf) {
        Double c = change(r);
        Long left = daysLeft(r, asOf);
        return !recovered(r) && c != null && c < 0 && openRoute(r) && (left == null || left >= 0);
    }

    public static String asOf(JSONObject x, String reportDate) {
        String a = x == null ? "" : x.optString("as_of", "");
        return a.isEmpty() ? reportDate : a;
    }

    /** Row copies with the computed status / color (the bot's data is never mutated). */
    public static List<JSONObject> rows(JSONObject x, String key, String asOf) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = x == null ? null : x.optJSONArray(key);
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject r = a.optJSONObject(i);
            if (r == null) continue;
            try {
                JSONObject c = new JSONObject(r.toString());
                c.put(K_STATUS, status(c, asOf));
                c.put(K_COLOR, color(c, asOf));
                out.add(c);
            } catch (Exception ignored) {}
        }
        return out;
    }

    /** The five header totals (PLAN.md §3) for one side's rows; recovered counts both sides, deduped by row_id. */
    public static final class Totals {
        public int items, drops, open, credits;
        public double claimable, recovered;
        public JSONObject next;
        public Long nextDays;
    }

    public static Totals totals(List<JSONObject> shown, List<JSONObject> all, String asOf) {
        Totals t = new Totals();
        t.items = shown.size();
        for (JSONObject r : shown) {
            Double c = change(r);
            if (c != null && c < 0) t.drops++;
            if (!claimable(r, asOf)) continue;
            t.open++;
            t.claimable = round(t.claimable - c, 2);
            Long left = daysLeft(r, asOf);
            if (left != null && (t.nextDays == null || left < t.nextDays)) { t.nextDays = left; t.next = r; }
        }
        Set<String> seen = new HashSet<>();
        for (JSONObject r : all) {
            Double amt = num(r.opt("recovered_amount"));
            if (!recovered(r) || amt == null || !seen.add(r.optString("row_id", String.valueOf(seen.size())))) continue;
            t.credits++;
            t.recovered = round(t.recovered + amt, 2);
        }
        return t;
    }

    // ---- formatting --------------------------------------------------------------------

    public static String usd(Double v) { return v == null ? ReportDesign.DASH : Models.fmtUsd(v); }

    /** "−$6.00" / "+$1.50" / "$0.00". */
    public static String signedUsd(Double v) {
        if (v == null) return ReportDesign.DASH;
        if (v == 0) return Models.fmtUsd(0.0);
        return (v < 0 ? "\u2212" : "+") + Models.fmtUsd(Math.abs(v));
    }

    public static String signedPct(Double v) {
        if (v == null) return ReportDesign.DASH;
        return (v < 0 ? "\u2212" : v > 0 ? "+" : "") + String.format(Locale.US, "%.1f%%", Math.abs(v));
    }

    public static String order(JSONObject r) {
        String o = r.optString("order_last4", "");
        return o.isEmpty() ? ReportDesign.DASH : "\u2026" + o;
    }

    public static String route(JSONObject r) {
        switch (r.optString("claim_route", "")) {
            case "price_adjustment": return "Price adjustment";
            case "return_and_rebuy": return "Return and rebuy";
            case "card_protection": return "Card protection";
            case "": case "none": return ReportDesign.DASH;
            default: return Models.humanLabel(r.optString("claim_route"));
        }
    }

    /** Only plain https links open (server already strips query / hash and allowlists hosts). */
    public static String link(JSONObject r) {
        String u = r.optString("product_url", "").trim();
        return u.startsWith("https://") && !u.contains("@") && u.indexOf(' ') < 0 ? u : null;
    }

    /** Row group: the bot's label, else Recovered / Tracked purchases. */
    public static String group(JSONObject r) {
        String g = r.optString("group", "").trim();
        if (!g.isEmpty()) return g;
        return recovered(r) ? "Recovered" : "Tracked purchases";
    }

    /** Group header info: "1 item · $6.00 claimable" (or "· $6.00 recovered"). */
    public static String groupInfo(List<JSONObject> rs, String asOf) {
        double claim = 0, rec = 0;
        for (JSONObject r : rs) {
            if (claimable(r, asOf)) claim -= change(r);
            Double a = num(r.opt("recovered_amount"));
            if (recovered(r) && a != null) rec += a;
        }
        String n = rs.size() + " item" + (rs.size() == 1 ? "" : "s");
        return rec > 0 && claim == 0 ? n + LedgerModel.SEP + Models.fmtUsd(round(rec, 2)) + " recovered"
                : n + LedgerModel.SEP + Models.fmtUsd(round(claim, 2)) + " claimable";
    }

    /** POST body for /api/pricedrop/decision. */
    public static String payload(String date, String rowId, boolean ok) {
        if (date == null || !date.matches("^\\d{4}-\\d{2}-\\d{2}$")) throw new IllegalArgumentException("Refresh the latest report");
        if (rowId == null || !rowId.matches("^[a-z0-9-]{1,48}$")) throw new IllegalArgumentException("Invalid row.");
        try {
            return new JSONObject().put("date", date).put("row_id", rowId).put("ok_to_contact", ok).toString();
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid row.");
        }
    }

    // PB-400: table label generated from the store title (no product lists). Mirrors web
    // pricedrop-model.js pdShortName exactly (shared test cases in PriceDropTest / pb400-shortname).
    private static final java.util.regex.Pattern SN_SPEC = java.util.regex.Pattern.compile(
            "(?i)^(?:[\\d.,/+-]+[a-z\"']{0,5}(?:/[\\d.]+[a-z]{0,3})?|\\d+-[a-z]+|x)$");
    private static final java.util.regex.Pattern SN_UNIT = java.util.regex.Pattern.compile(
            "(?i)^(?:in|inch|inches|ft|feet|foot|cu|mm|cm|oz|fl|lb|lbs|gal|mil|pcs|pc|ct|count|pack|qty|mah|gb|tb)\\.?$");
    private static final java.util.regex.Pattern SN_CUT = java.util.regex.Pattern.compile(
            "(?i)\\s(?:with|for|featuring|includes?|by)\\s|\\b(?:set|pack|box|case|bag) of\\b|\\b(?:king|queen|twin|kids?|men|women|adults?|him|her)\\b");
    private static final java.util.regex.Pattern SN_STOP = java.util.regex.Pattern.compile("(?i)^(?:to|and|or|of|the|&|a|an|in|on)$");
    private static final java.util.regex.Pattern SN_WORD = java.util.regex.Pattern.compile("^[A-Z][a-z'][A-Za-z'+]*$");
    private static final java.util.regex.Pattern SN_PAIR = java.util.regex.Pattern.compile("\\b(?:Over|On|In) Ear\\b|\\bNoise Cancell?ing\\b");

    public static String shortName(String title) {
        String raw = title == null ? "" : title;
        String t = raw.replaceAll("\\([^)]*\\)", " ").replaceAll("(?U)\\s+", " ").trim();
        java.util.regex.Matcher pm = SN_PAIR.matcher(t);
        StringBuffer sb = new StringBuffer();
        while (pm.find()) pm.appendReplacement(sb, java.util.regex.Matcher.quoteReplacement(pm.group().replaceFirst(" ", "\u00a0")));
        pm.appendTail(sb);
        t = sb.toString();
        String[] parts = t.split(" [-\\u2013\\u2014] ", -1);
        List<String> lead = new ArrayList<>();
        for (String w : parts[0].split(" ")) if (!w.isEmpty()) lead.add(w);
        List<String> brand;
        String body;
        if (parts.length > 1 && lead.size() <= 3) {
            brand = new ArrayList<>(lead.subList(0, Math.min(2, lead.size())));
            body = parts[1];
        } else {
            int n = lead.size() > 2 && SN_WORD.matcher(lead.get(0)).matches() && SN_WORD.matcher(lead.get(1)).matches() ? 2 : Math.min(1, lead.size());
            brand = new ArrayList<>(lead.subList(0, n));
            body = String.join(" ", lead.subList(n, lead.size()));
        }
        body = body.split("[,:;|]", -1)[0];
        java.util.regex.Matcher cm = SN_CUT.matcher(body);
        if (cm.find() && cm.start() > 0) body = body.substring(0, cm.start());
        List<String> words = new ArrayList<>();
        String letter = "";
        for (String w : body.split(" ")) {
            if (w.isEmpty()) continue;
            if (SN_SPEC.matcher(w).matches() || SN_UNIT.matcher(w).matches()) {
                if (words.size() >= 2 && w.matches("(?s).*[A-Za-z].*")) break;
                continue;
            }
            if (w.matches("[A-Z]")) {
                if (!words.isEmpty()) words.set(words.size() - 1, words.get(words.size() - 1) + " " + w);
                else letter += w + " ";
            } else {
                words.add(letter + w);
                letter = "";
            }
        }
        while (!words.isEmpty() && SN_STOP.matcher(words.get(words.size() - 1)).matches()) words.remove(words.size() - 1);
        List<String> product = new ArrayList<>(words.subList(Math.max(0, words.size() - 2), words.size()));
        while (!product.isEmpty() && SN_STOP.matcher(product.get(0)).matches()) product.remove(0);
        brand.addAll(product);
        String out = String.join(" ", brand).replace('\u00a0', ' ');
        if (!out.isEmpty()) return out;
        return !t.isEmpty() ? t.replace('\u00a0', ' ') : raw;
    }
}
