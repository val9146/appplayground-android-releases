package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-278: pure Java Health Summary helpers (no Android imports, unit-tested).
 * Mirrors the web health-model.js: a compact Life Expectancy tile ("76 yrs" +
 * "73–79 yr range") plus a "Life expectancy & how to extend it" card built
 * from the long note, and detection of empty tables / charts.
 */
public final class HealthModel {
    private HealthModel() {}

    public static final String LE_DISCLAIMER = "Rough estimate, not medical advice";

    private static final Pattern DISCLAIMER = Pattern.compile(
            "\\b(?:this is (?:a |only a )?)?(?:rough|ballpark) estimate[^.;\\n]*?not medical advice[.;:]?|\\bnot (?:a )?medical advice[.;:]?",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern BULLET = Pattern.compile("^\\s*(?:[-–—•*·]|\\d+[.)])\\s+");
    private static final Pattern ADDS = Pattern.compile(
            "^(.+?)\\s*[:—–-]\\s+(?:could |may |might |would |likely )?(?:adds?|gains?|extends?(?: life)? by|worth)\\s+(?:about|roughly|around|approximately|approx\\.?|up to|~)?\\s*(.+?\\b(?:years?|yrs?)\\b)\\.?\\s*(?:\\((.+)\\))?\\.?\\s*$",
            Pattern.CASE_INSENSITIVE);
    private static final Pattern TAIL = Pattern.compile("^(.*?\\b(?:years?|yrs?)\\b(?:\\s*\\([^)]*\\))?\\.?)\\s+([A-Z].*)$");
    private static final Pattern COMBINED = Pattern.compile(
            "\\b(combined|together|all (?:of )?(?:these|the above)|in total|altogether|stacked)\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern YEARS_WORD = Pattern.compile("\\byears?|yrs?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern RANGE = Pattern.compile(
            "\\b(\\d{2,3})\\s*(?:-|–|—|to)\\s*(\\d{2,3})\\s*(?:yr|yrs|year|years)?\\b", Pattern.CASE_INSENSITIVE);
    private static final Pattern INLINE_SPLIT = Pattern.compile("\\s+(?=(?:[-–—•*·])\\s+[A-Za-z])");

    public static final class Row {
        public final String change, adds, detail;
        Row(String change, String adds, String detail) { this.change = change; this.adds = adds; this.detail = detail; }
    }

    public static final class LifeExpectancy {
        public Object value;          // Number or String, may be null
        public String range = "";     // "73–79" or ""
        public String baseline = "";
        public final List<Row> rows = new ArrayList<>();
        public String combined = "";
        public final List<String> other = new ArrayList<>();
        public String plain = "";     // unparseable note, line breaks kept
        public boolean hasCard;

        /** Tile value text, e.g. "76 yrs". */
        public String tileValue() {
            if (value instanceof Number) {
                double d = ((Number) value).doubleValue();
                return (d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(Math.round(d * 10) / 10.0)) + " yrs";
            }
            return value == null ? "—" : value.toString();
        }

        /** Tile subtitle, e.g. "73–79 yr range" (never the long note). */
        public String tileSub() {
            String r = range.isEmpty() ? "" : range + " yr range";
            if (hasCard) return r;
            return r.isEmpty() ? LE_DISCLAIMER : r + " · " + LE_DISCLAIMER;
        }
    }

    private static String txt(Object v) {
        if (v instanceof String) return ((String) v).trim();
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) return "";
            return d == Math.rint(d) ? String.valueOf((long) d) : String.valueOf(d);
        }
        return "";
    }

    static String tidy(String s) {
        String t = DISCLAIMER.matcher(s).replaceAll("");
        t = t.replaceAll("\\s{2,}", " ");
        t = t.replaceAll("^[\\s,;:.–—-]+|[\\s,;:–—-]+$", "");
        return t.trim();
    }

    /** First plausible lifespan range (40..120, low < high), e.g. "73–79"; "" when none. */
    public static String leRange(String text) {
        if (text == null) return "";
        Matcher m = RANGE.matcher(text);
        while (m.find()) {
            int a = Integer.parseInt(m.group(1)), b = Integer.parseInt(m.group(2));
            if (a >= 40 && b <= 120 && a < b) return a + "–" + b;
        }
        return "";
    }

    static List<String> noteLines(String note) {
        List<String> lines = new ArrayList<>();
        for (String l : note.split("\\r?\\n")) if (!l.trim().isEmpty()) lines.add(l.trim());
        int bullets = 0;
        for (String l : lines) if (BULLET.matcher(l).find()) bullets++;
        if (bullets < 2) {
            String[] parts = INLINE_SPLIT.split(note);
            if (parts.length > 2) {
                lines.clear();
                for (String p : parts) if (!p.trim().isEmpty()) lines.add(p.trim());
            }
        }
        List<String> out = new ArrayList<>();
        for (String l : lines) {
            Matcher m = BULLET.matcher(l).find() ? TAIL.matcher(l) : null;
            if (m != null && m.matches()) {
                out.add(m.group(1).trim());
                out.add(m.group(2).trim());
            } else out.add(l);
        }
        return out;
    }

    /** life_expectancy may be a number, text, or {years|value|estimate, note|basis, range?, low?, high?}. */
    public static LifeExpectancy parseLifeExpectancy(Object raw) {
        LifeExpectancy out = new LifeExpectancy();
        JSONObject le;
        if (raw instanceof JSONObject) le = (JSONObject) raw;
        else {
            le = new JSONObject();
            try {
                if (raw instanceof Number) le.put("years", raw);
                else if (raw != null && raw != JSONObject.NULL) le.put("summary", raw);
            } catch (Exception ignored) {}
        }
        for (String k : new String[]{"years", "value", "estimate", "summary"}) {
            Object v = le.opt(k);
            if (!txt(v).isEmpty()) { out.value = v; break; }
        }
        String note = "";
        for (String k : new String[]{"note", "basis"}) {
            String v = txt(le.opt(k));
            if (!v.isEmpty()) { note = v; break; }
        }
        Object lo = le.opt("low"), hi = le.opt("high");
        if (lo instanceof Number && hi instanceof Number) out.range = txt(lo) + "–" + txt(hi);
        else {
            String r = txt(le.opt("range"));
            out.range = leRange(r);
            if (out.range.isEmpty()) out.range = r.length() > 24 ? r.substring(0, 24) : r;
        }
        if (note.isEmpty()) return out;

        List<String> lines = noteLines(note);
        for (String line : lines) {
            boolean bullet = BULLET.matcher(line).find();
            String body = BULLET.matcher(line).replaceFirst("").trim();
            Matcher m = ADDS.matcher(body);
            if (m.matches() && !COMBINED.matcher(m.group(1)).find()) {
                out.rows.add(new Row(tidy(m.group(1)), m.group(2).trim(), m.group(3) == null ? "" : m.group(3).trim()));
                continue;
            }
            String clean = tidy(body);
            if (clean.isEmpty()) continue;
            if (COMBINED.matcher(body).find() && YEARS_WORD.matcher(body).find() && out.combined.isEmpty()) out.combined = clean;
            else if (!bullet && out.baseline.isEmpty()) out.baseline = clean;
            else out.other.add(clean);
        }
        if (out.range.isEmpty()) out.range = leRange(out.baseline);
        if (out.range.isEmpty()) out.range = leRange(note.split("\\r?\\n")[0]);
        if (out.range.isEmpty()) {
            StringBuilder rest = new StringBuilder();
            for (String l : lines) if (!ADDS.matcher(BULLET.matcher(l).replaceFirst("")).matches()) rest.append(l).append(' ');
            out.range = leRange(rest.toString());
        }
        if (out.rows.isEmpty()) {
            StringBuilder sb = new StringBuilder();
            for (String l : note.split("\\r?\\n")) {
                String t = tidy(l);
                if (t.isEmpty()) continue;
                if (sb.length() > 0) sb.append('\n');
                sb.append(t);
            }
            out.plain = sb.toString();
            out.baseline = "";
            out.combined = "";
            out.other.clear();
        }
        out.hasCard = !out.rows.isEmpty() || !out.plain.isEmpty();
        return out;
    }

    /** A table / chart source with nothing to show. */
    public static boolean isEmptyData(Object v) {
        if (v == null || v == JSONObject.NULL) return true;
        if (v instanceof String) return ((String) v).trim().isEmpty();
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) {
                Object e = a.opt(i);
                if (e != null && e != JSONObject.NULL && !"".equals(e)) return false;
            }
            return true;
        }
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            for (String k : Arrays.asList("points", "data", "values", "rows", "items"))
                if (o.optJSONArray(k) != null) return isEmptyData(o.optJSONArray(k));
            if (o.optJSONArray("labels") != null) return o.optJSONArray("labels").length() == 0;
            Iterator<String> it = o.keys();
            return !it.hasNext();
        }
        return false;
    }

    /** True for a table array without any object rows (web: no utable rows). */
    public static boolean isEmptyTable(Object v) {
        if (isEmptyData(v)) return true;
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            for (int i = 0; i < a.length(); i++) if (a.opt(i) instanceof JSONObject) return false;
            return true;
        }
        return false;
    }
}
