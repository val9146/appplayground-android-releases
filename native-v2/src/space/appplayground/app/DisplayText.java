package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;
import org.json.JSONTokener;

import java.util.Iterator;
import java.util.Locale;

/**
 * Single shared helper that turns ANY JSON value into human-readable display
 * text. Objects become "Label: value; Label: value" summaries, arrays become
 * comma/pipe separated lists, and strings that are themselves serialized JSON
 * are parsed and summarized. Raw "{...}" / "[...]" text never reaches the UI.
 *
 * Pure Java (org.json only) so it is unit-testable on the JVM host.
 */
public final class DisplayText {
    private static final int MAX_DEPTH = 6;
    private static final int MAX_ITEMS = 40;

    private DisplayText() {}

    /** Readable text for any JSON value (no key context). */
    public static String of(Object v) {
        return of(null, v);
    }

    /** Readable text for any JSON value; key is used for number/date formatting hints. */
    public static String of(String key, Object v) {
        return sanitize(render(key, v, 0));
    }

    /** Formats a scalar (number/boolean/string/date) for display; objects/arrays are summarized. */
    public static String formatScalar(String key, Object v) {
        if (v == null || v == JSONObject.NULL) return "—";
        if (v instanceof JSONObject || v instanceof JSONArray) {
            String s = of(key, v);
            return s.isEmpty() ? "—" : s;
        }
        String lk = key == null ? "" : key.toLowerCase(Locale.US);
        if (v instanceof Boolean) return ((Boolean) v) ? "Yes" : "No";
        if (Models.isFiniteDouble(v)) {
            double d = ((Number) v).doubleValue();
            if (lk.matches(".*(percent|pct|yield|allocation|weight_pct|return_rate|win_rate|share|from_strike).*")) {
                return Models.fmtNum(d, 2) + "%";
            }
            // PB-286: counts (total_trips, flown_trips, flight_rows, *_count...) are never money,
            // even though "total" matches the money pattern below. 94 -> "94".
            if (isCountKey(lk)) {
                return Models.fmtNum(d, d == Math.rint(d) ? 0 : 2);
            }
            if (lk.matches(".*(amount|price|cost|basis|value|expected|total|collateral|credit|debit|premium|pnl|profit|loss|balance|cash|nav|equity|strike|change|delta|savings|money|income|per_diem|_pay$|^pay_|_pay_).*")
                    && !lk.contains("shares") && !lk.contains("count") && !lk.contains("qty")
                    && !lk.contains("weight") && !lk.contains("steps") && !lk.contains("score")
                    && !lk.contains("bpm") && !lk.contains("hours") && !lk.contains("calor")
                    && !lk.contains("days") && !lk.contains("dte")) {
                return Math.abs(d) >= 1000 ? Models.fmtMoney(d) : Models.fmtUsd(d);
            }
            if (lk.matches(".*(_id|^id|year|zip|code|number|confirmation).*")) {
                // identifiers: never add thousands separators
                if (d == Math.rint(d) && Math.abs(d) < 1e15) return String.valueOf((long) d);
            }
            return Models.fmtNum(d, Math.abs(d) >= 100 ? 0 : 2);
        }
        String s = cleanString(String.valueOf(v));
        if (s.matches("^\\d{4}-\\d{2}-\\d{2}$")) return Models.fmtDay(s);
        if (s.matches("^\\d{4}-\\d{2}-\\d{2}T.*")) return Models.fmtStamp(s);
        return s.isEmpty() ? "—" : s;
    }

    /**
     * PB-286: count-like keys (trips / count / rows / flights / num_*), formatted as plain
     * numbers, never as currency. Money keys (total_pay, total_income, money_*) are not counts.
     */
    public static boolean isCountKey(String key) {
        if (key == null) return false;
        String lk = key.toLowerCase(Locale.US);
        return lk.matches("^(trips|count|rows|flights|legs|segments|num_.*|.*_(trips|count|counts|rows|flights|legs|segments))$")
                || lk.matches(".*_trips_.*|.*_count_.*|^count_.*|^trips_.*");
    }

    /**
     * If a string is serialized JSON (object/array), summarize it; otherwise
     * return it trimmed and unchanged.
     */
    public static String cleanString(String s) {
        if (s == null) return "";
        String t = s.trim();
        if (t.length() >= 2 && ((t.startsWith("{") && t.endsWith("}")) || (t.startsWith("[") && t.endsWith("]")))) {
            try {
                Object parsed = new JSONTokener(t).nextValue();
                if (parsed instanceof JSONObject || parsed instanceof JSONArray) {
                    return of(parsed);
                }
            } catch (JSONException ignored) {
                // not JSON — fall through
            }
        }
        return sanitize(t);
    }

    /** True if the text contains no JSON structural brackets. */
    public static boolean isBraceFree(String s) {
        if (s == null) return true;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '}' || c == '[' || c == ']') return false;
        }
        return true;
    }

    private static String render(String key, Object v, int depth) {
        if (v == null || v == JSONObject.NULL) return "";
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            if (depth >= MAX_DEPTH) return o.length() + " fields";
            StringBuilder sb = new StringBuilder();
            Iterator<String> it = o.keys();
            int n = 0;
            while (it.hasNext()) {
                String k = it.next();
                Object cv = o.opt(k);
                if (cv == null || cv == JSONObject.NULL) continue;
                String part = render(k, cv, depth + 1);
                if (part.isEmpty()) continue;
                if (n >= MAX_ITEMS) { sb.append("; …"); break; }
                if (sb.length() > 0) sb.append(depth == 0 ? "; " : ", ");
                boolean nested = cv instanceof JSONObject || (cv instanceof JSONArray && containsObject((JSONArray) cv));
                sb.append(Models.humanLabel(k)).append(": ");
                if (nested && depth > 0) sb.append('(').append(part).append(')');
                else sb.append(part);
                n++;
            }
            return sb.toString();
        }
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            if (depth >= MAX_DEPTH) return a.length() + " items";
            boolean objs = containsObject(a);
            StringBuilder sb = new StringBuilder();
            int cap = Math.min(a.length(), MAX_ITEMS);
            int n = 0;
            for (int i = 0; i < cap; i++) {
                String part = render(key, a.opt(i), depth + 1);
                if (part.isEmpty()) continue;
                if (n > 0) sb.append(objs ? " | " : ", ");
                sb.append(part);
                n++;
            }
            if (a.length() > cap) sb.append(objs ? " | " : ", ").append("+").append(a.length() - cap).append(" more");
            return sb.toString();
        }
        String s = formatScalar(key, v);
        return "—".equals(s) ? "" : s;
    }

    private static boolean containsObject(JSONArray a) {
        for (int i = 0; i < a.length(); i++) {
            Object el = a.opt(i);
            if (el instanceof JSONObject || el instanceof JSONArray) return true;
        }
        return false;
    }

    /** Last line of defense: replace any structural bracket characters. */
    private static String sanitize(String s) {
        if (s == null) return "";
        if (isBraceFree(s)) return s.trim();
        StringBuilder sb = new StringBuilder(s.length());
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '[') sb.append('(');
            else if (c == '}' || c == ']') sb.append(')');
            else sb.append(c);
        }
        return sb.toString().trim();
    }
}
