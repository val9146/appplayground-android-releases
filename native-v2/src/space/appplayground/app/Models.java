package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.text.ParseException;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Date;
import java.util.HashMap;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;

/**
 * Pure Java data models, JSON parsers, chart extractors and formatters for
 * App Playground 2.0.1 REST APIs. No android.* dependencies so this class can
 * be unit-tested directly on the JVM host.
 */
public final class Models {
    public static final String ORIGIN = "https://appplayground.space";
    public static final String COOKIE_NAME = "__Host-apg";
    public static final List<String> LANE_ORDER = Arrays.asList(
            "stock", "returns", "cards", "health", "united", "claims", "privacy", "usage");

    private static final String[] LABEL_KEYS = {
            "date", "day", "night", "label", "x", "week", "time", "month", "period", "timestamp"
    };
    private static final String[] VALUE_KEYS = {
            "value", "y", "weight", "steps", "score", "readiness", "hours", "count", "bpm"
    };
    private static final String[] GOOD_WORDS = {
            "complete", "completed", "done", "ok", "good", "pass", "passed", "normal",
            "active", "paid", "approved", "refunded", "verified", "on track", "healthy",
            "low", "green", "cleared", "removed", "hit", "enrolled", "settled", "opt out"
    };
    private static final String[] WARN_WORDS = {
            "pending", "waiting", "warn", "warning", "amber", "yellow", "in transit",
            "transit", "awaiting", "review", "watch", "partial", "medium", "requested",
            "scheduled", "open", "submitted", "due", "monitor", "borderline", "high-ish"
    };
    private static final String[] BAD_WORDS = {
            "fail", "failed", "error", "critical", "urgent", "overdue", "red", "bad",
            "expired", "rejected", "denied", "missed", "high", "alert", "flag", "locked", "risk"
    };

    private Models() {}

    public static final class AppTile {
        public final String label;
        public final String url;
        public final String ssoSlug; // "rcalc", "options", or null

        public AppTile(String label, String url, String ssoSlug) {
            this.label = label;
            this.url = url;
            this.ssoSlug = ssoSlug;
        }
    }

    public static final class LanesState {
        public final String today;
        public final List<String> lanes;
        public final List<AppTile> apps;
        public final Map<String, Integer> unread;
        public final int unreadTotal;

        public LanesState(String today, List<String> lanes, List<AppTile> apps,
                          Map<String, Integer> unread, int unreadTotal) {
            this.today = today;
            this.lanes = lanes;
            this.apps = apps;
            this.unread = unread;
            this.unreadTotal = unreadTotal;
        }

        public int unreadOf(String lane) {
            Integer v = unread.get(lane);
            return v == null ? 0 : Math.max(0, v);
        }
    }

    public static final class ReportRow {
        public final String key;
        public final String date;
        public final String reportType;
        public final int revision;
        public final String updatedAt;
        public final boolean unread;
        public final String from;
        public final String to;
        public final int count;
        public final JSONObject data;
        public final JSONObject owner;
        public final JSONObject metrics;
        public final JSONObject flags;

        public ReportRow(String key, String date, String reportType, int revision,
                         String updatedAt, boolean unread, String from, String to, int count,
                         JSONObject data, JSONObject owner, JSONObject metrics, JSONObject flags) {
            this.key = key;
            this.date = date;
            this.reportType = reportType;
            this.revision = revision;
            this.updatedAt = updatedAt;
            this.unread = unread;
            this.from = from;
            this.to = to;
            this.count = count;
            this.data = data;
            this.owner = owner;
            this.metrics = metrics;
            this.flags = flags;
        }

        public boolean isDaily() {
            return key != null && key.startsWith("day/");
        }

        public String displayDate() {
            if (isNonEmpty(date)) return fmtDay(date);
            if (isNonEmpty(from) && isNonEmpty(to)) return fmtDay(from) + " – " + fmtDay(to);
            if (key != null && key.contains("/")) {
                String[] p = key.split("/");
                if (p.length >= 2) return p[1];
            }
            return "";
        }
    }

    public static final class AuthStatus {
        public final boolean passwordEnabled;
        public final boolean passkeyEnabled;

        public AuthStatus(boolean passwordEnabled, boolean passkeyEnabled) {
            this.passwordEnabled = passwordEnabled;
            this.passkeyEnabled = passkeyEnabled;
        }
    }

    public static final class LoginResult {
        public final boolean ok;
        public final boolean mustChange;
        public final String cookie;

        public LoginResult(boolean ok, boolean mustChange, String cookie) {
            this.ok = ok;
            this.mustChange = mustChange;
            this.cookie = cookie;
        }
    }

    public static final class SettingsInfo {
        public final boolean passwordEnabled;
        public final boolean mustChange;
        public final String changedAt;
        public final int minLength;
        public final boolean passkeyEnrolled;
        public final String passkeyFingerprint;
        public final String sessionMethod;
        public final boolean sessionRestricted;

        public SettingsInfo(boolean passwordEnabled, boolean mustChange, String changedAt,
                            int minLength, boolean passkeyEnrolled, String passkeyFingerprint,
                            String sessionMethod, boolean sessionRestricted) {
            this.passwordEnabled = passwordEnabled;
            this.mustChange = mustChange;
            this.changedAt = changedAt;
            this.minLength = minLength;
            this.passkeyEnrolled = passkeyEnrolled;
            this.passkeyFingerprint = passkeyFingerprint;
            this.sessionMethod = sessionMethod;
            this.sessionRestricted = sessionRestricted;
        }
    }

    public static final class ChartSeries {
        public final String name;
        public final List<Double> values; // nulls allowed for gaps

        public ChartSeries(String name, List<Double> values) {
            this.name = name;
            this.values = values;
        }
    }

    public static final class ChartModel {
        public final String title;
        public final String kind; // line, bar, stack, multi
        public final List<String> labels;
        public final List<ChartSeries> series;
        public final Double target;
        public final String unit;

        public ChartModel(String title, String kind, List<String> labels,
                          List<ChartSeries> series, Double target, String unit) {
            this.title = title;
            this.kind = kind;
            this.labels = labels;
            this.series = series;
            this.target = target;
            this.unit = unit;
        }
    }

    public static final class UnreadUpdate {
        public final Map<String, Integer> unread;
        public final int unreadTotal;

        public UnreadUpdate(Map<String, Integer> unread, int unreadTotal) {
            this.unread = unread;
            this.unreadTotal = unreadTotal;
        }
    }

    // ---- Parsers -------------------------------------------------------------

    public static AuthStatus parseAuthMethods(String json) {
        try {
            JSONObject o = new JSONObject(json);
            return new AuthStatus(o.optBoolean("password", true), o.optBoolean("passkey", false));
        } catch (JSONException e) {
            return new AuthStatus(true, false);
        }
    }

    public static LanesState parseLanes(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        String today = o.optString("today", "");
        List<String> lanes = new ArrayList<>();
        JSONArray la = o.optJSONArray("lanes");
        if (la != null) {
            for (int i = 0; i < la.length(); i++) {
                String s = la.optString(i, "");
                if (!s.isEmpty() && !lanes.contains(s)) lanes.add(s);
            }
        }
        if (lanes.isEmpty()) lanes.addAll(LANE_ORDER);

        // Built-in sibling apps + any extra apps from server EXTRA_APPS
        List<AppTile> apps = new ArrayList<>();
        apps.add(new AppTile("RegisterCalc", "https://rcalc.appplayground.space", "rcalc"));
        apps.add(new AppTile("Options Tracker", "https://options.appplayground.space", "options"));
        apps.add(new AppTile("Delivery", "https://delivery.appplayground.space", null));
        JSONArray aa = o.optJSONArray("apps");
        if (aa != null) {
            for (int i = 0; i < aa.length(); i++) {
                JSONObject a = aa.optJSONObject(i);
                if (a == null) continue;
                String lbl = optStringOrNull(a, "label");
                if (lbl == null) lbl = "";
                String url = a.optString("url", "").trim();
                if (lbl.isEmpty() || !url.startsWith("https://")) continue;
                if (containsUrl(apps, url)) continue;
                apps.add(new AppTile(lbl, url, inferSsoSlug(url)));
            }
        }

        Map<String, Integer> unread = new LinkedHashMap<>();
        JSONObject uo = o.optJSONObject("unread");
        int sum = 0;
        if (uo != null) {
            Iterator<String> it = uo.keys();
            while (it.hasNext()) {
                String k = it.next();
                int v = Math.max(0, uo.optInt(k, 0));
                unread.put(k, v);
                sum += v;
            }
        }
        int total = o.has("unread_total") ? Math.max(0, o.optInt("unread_total", sum)) : sum;
        return new LanesState(today, lanes, apps, unread, total);
    }

    public static UnreadUpdate parseUnread(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        Map<String, Integer> unread = new LinkedHashMap<>();
        JSONObject uo = o.optJSONObject("unread");
        int sum = 0;
        if (uo != null) {
            Iterator<String> it = uo.keys();
            while (it.hasNext()) {
                String k = it.next();
                int v = Math.max(0, uo.optInt(k, 0));
                unread.put(k, v);
                sum += v;
            }
        }
        int total = o.has("unread_total") ? Math.max(0, o.optInt("unread_total", sum)) : sum;
        return new UnreadUpdate(unread, total);
    }

    public static List<ReportRow> parseLaneReports(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONArray arr = o.optJSONArray("reports");
        List<ReportRow> list = new ArrayList<>();
        if (arr == null) return list;
        for (int i = 0; i < arr.length(); i++) {
            JSONObject r = arr.optJSONObject(i);
            if (r == null) continue;
            JSONObject data = r.optJSONObject("data");
            if (data == null) data = new JSONObject();
            list.add(new ReportRow(
                    r.optString("key", ""),
                    optStringOrNull(r, "date"),
                    r.optString("report_type", ""),
                    r.optInt("revision", 1),
                    optStringOrNull(r, "updated_at"),
                    r.optBoolean("unread", false),
                    optStringOrNull(r, "from"),
                    optStringOrNull(r, "to"),
                    r.optInt("count", 0),
                    data,
                    r.optJSONObject("owner"),
                    r.optJSONObject("metrics"),
                    r.optJSONObject("flags")
            ));
        }
        return list;
    }

    public static String parseLaneToday(String json) {
        try {
            return new JSONObject(json).optString("today", "");
        } catch (JSONException e) {
            return "";
        }
    }

    public static SettingsInfo parseSettings(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONObject pw = o.optJSONObject("password");
        JSONObject pk = o.optJSONObject("passkey");
        JSONObject se = o.optJSONObject("session");
        return new SettingsInfo(
                pw != null && pw.optBoolean("enabled", false),
                pw != null && pw.optBoolean("must_change", false),
                pw != null ? optStringOrNull(pw, "changed_at") : null,
                pw != null ? pw.optInt("min_length", 8) : 8,
                pk != null && pk.optBoolean("enrolled", false),
                pk != null ? optStringOrNull(pk, "fingerprint") : null,
                se != null ? se.optString("method", "password") : "password",
                se != null && se.optBoolean("restricted", false)
        );
    }

    public static String parseErrorMessage(String json, String fallback) {
        if (json == null || json.isEmpty()) return fallback;
        try {
            Object ev = new JSONObject(json).opt("error");
            String err = ev == null || ev == JSONObject.NULL ? ""
                    : (ev instanceof String ? DisplayText.cleanString((String) ev) : DisplayText.of("error", ev));
            return err.isEmpty() ? fallback : err;
        } catch (JSONException e) {
            return fallback;
        }
    }

    // ---- Cookie & SSO helpers -----------------------------------------------

    public static String extractCookieValue(List<String> setCookieHeaders, String cookieName) {
        if (setCookieHeaders == null) return null;
        String prefix = cookieName + "=";
        for (String h : setCookieHeaders) {
            if (h == null) continue;
            String first = h.split(";", 2)[0].trim();
            if (first.startsWith(prefix)) {
                String val = first.substring(prefix.length()).trim();
                if (!val.isEmpty()) return val;
            }
        }
        return null;
    }

    public static boolean isCookieCleared(List<String> setCookieHeaders, String cookieName) {
        if (setCookieHeaders == null) return false;
        String prefix = cookieName + "=";
        for (String h : setCookieHeaders) {
            if (h == null) continue;
            String first = h.split(";", 2)[0].trim();
            if (first.startsWith(prefix) && first.length() == prefix.length()) return true;
            if (first.startsWith(prefix) && h.toLowerCase(Locale.US).contains("max-age=0")) return true;
        }
        return false;
    }

    public static String extractSsoLocation(String locationHeader) {
        if (locationHeader == null) return null;
        String t = locationHeader.trim();
        if (!t.startsWith("https://")) return null;
        if (!t.contains("/sso/")) return null;
        return t;
    }

    public static String inferSsoSlug(String url) {
        if (url == null) return null;
        if (url.startsWith("https://rcalc.appplayground.space")) return "rcalc";
        if (url.startsWith("https://options.appplayground.space")) return "options";
        return null;
    }

    private static boolean containsUrl(List<AppTile> list, String url) {
        String norm = url.replaceAll("/+$", "");
        for (AppTile t : list) {
            if (t.url.replaceAll("/+$", "").equalsIgnoreCase(norm)) return true;
        }
        return false;
    }

    // ---- Chart extractor (mirrors client.js chartData()) --------------------

    public static boolean isChartish(String key, Object val) {
        if (val == null || val == JSONObject.NULL) return false;
        String k = key == null ? "" : key.toLowerCase(Locale.US);
        boolean named = k.matches(".*(chart|trend|history|series|curve|performance|sparkline|intraday|equity|nav|balance|plot|graph|steps|sleep|heart_rate|readiness).*");
        if (!named && !(val instanceof JSONObject)) return false;
        if (val instanceof JSONObject) {
            JSONObject o = (JSONObject) val;
            if (o.has("labels") && (o.has("series") || o.has("values"))) return true;
            if (o.has("points") || (named && o.has("data"))) return true;
            return false;
        }
        if (val instanceof JSONArray && named) {
            JSONArray a = (JSONArray) val;
            return a.length() >= 2 && a.optJSONObject(0) != null;
        }
        return false;
    }

    public static ChartModel parseChart(String title, Object src, String kind) {
        if (src == null || src == JSONObject.NULL) return null;
        List<String> labels = new ArrayList<>();
        List<ChartSeries> series = new ArrayList<>();
        Double target = null;
        String unit = "";

        JSONArray pts = null;
        if (src instanceof JSONArray) {
            pts = (JSONArray) src;
        } else if (src instanceof JSONObject) {
            JSONObject o = (JSONObject) src;
            if (isFiniteDouble(o.opt("target"))) target = o.optDouble("target");
            if (o.opt("unit") instanceof String) unit = o.optString("unit", "");
            if (o.optJSONArray("points") != null) pts = o.optJSONArray("points");
            else if (o.optJSONArray("data") != null) pts = o.optJSONArray("data");
        }

        if (pts != null) {
            List<JSONObject> list = new ArrayList<>();
            int start = Math.max(0, pts.length() - 400);
            for (int i = start; i < pts.length(); i++) {
                JSONObject p = pts.optJSONObject(i);
                if (p != null) list.add(p);
            }
            if (list.isEmpty()) return null;

            List<String> names = new ArrayList<>();
            for (JSONObject p : list) {
                Iterator<String> it = p.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    if (!containsStr(LABEL_KEYS, k) && !"target".equals(k)
                            && isFiniteDouble(p.opt(k)) && !names.contains(k)) {
                        names.add(k);
                    }
                }
                if (target == null && isFiniteDouble(p.opt("target"))) {
                    target = p.optDouble("target");
                }
            }
            if ("line".equals(kind) || "bar".equals(kind)) {
                String pick = null;
                for (String vk : VALUE_KEYS) {
                    if (names.contains(vk)) { pick = vk; break; }
                }
                if (pick == null && !names.isEmpty()) pick = names.get(0);
                names = pick == null ? Collections.<String>emptyList() : Collections.singletonList(pick);
            }
            for (JSONObject p : list) {
                String lab = "";
                for (String lk : LABEL_KEYS) {
                    Object lv = p.opt(lk);
                    if (lv != null && lv != JSONObject.NULL) {
                        lab = DisplayText.of(lk, lv);
                        break;
                    }
                }
                labels.add(lab);
            }
            int cap = Math.min(names.size(), 8);
            for (int si = 0; si < cap; si++) {
                String n = names.get(si);
                List<Double> vals = new ArrayList<>(list.size());
                boolean any = false;
                for (JSONObject p : list) {
                    Object v = p.opt(n);
                    if (isFiniteDouble(v)) {
                        vals.add(((Number) v).doubleValue());
                        any = true;
                    } else {
                        vals.add(null);
                    }
                }
                if (any) series.add(new ChartSeries(n, vals));
            }
        } else if (src instanceof JSONObject) {
            JSONObject o = (JSONObject) src;
            JSONArray rawLabels = o.optJSONArray("labels");
            if (rawLabels == null || rawLabels.length() == 0) return null;
            int off = Math.max(0, rawLabels.length() - 400);
            for (int i = off; i < rawLabels.length(); i++) {
                Object lv = rawLabels.opt(i);
                labels.add(lv == null || lv == JSONObject.NULL ? "" : DisplayText.of(lv));
            }
            JSONArray rawSeries = o.optJSONArray("series");
            if (rawSeries == null && o.optJSONArray("values") != null) {
                rawSeries = new JSONArray();
                JSONObject synth = new JSONObject();
                try {
                    synth.put("name", "value");
                    synth.put("values", o.optJSONArray("values"));
                } catch (JSONException ignored) {}
                rawSeries.put(synth);
            }
            if (rawSeries == null) return null;
            int maxS = ("line".equals(kind) || "bar".equals(kind)) ? 1 : 8;
            for (int i = 0; i < rawSeries.length() && series.size() < maxS; i++) {
                JSONObject rs = rawSeries.optJSONObject(i);
                if (rs == null) continue;
                JSONArray rv = rs.optJSONArray("values");
                if (rv == null) continue;
                String name = optStringOrNull(rs, "name");
                if (name == null) name = optStringOrNull(rs, "label");
                if (name == null) name = "Series " + (i + 1);
                List<Double> vals = new ArrayList<>(labels.size());
                boolean any = false;
                for (int j = 0; j < labels.size(); j++) {
                    Object v = (j + off) < rv.length() ? rv.opt(j + off) : null;
                    if (isFiniteDouble(v)) {
                        vals.add(((Number) v).doubleValue());
                        any = true;
                    } else {
                        vals.add(null);
                    }
                }
                if (any) series.add(new ChartSeries(name, vals));
            }
        }
        if (labels.isEmpty() || series.isEmpty()) return null;
        return new ChartModel(title, kind, labels, series, target, unit);
    }

    // ---- Lane labels & Return Track helpers ---------------------------------

    public static String laneTitle(String id) {
        if (id == null) return "";
        switch (id) {
            case "stock": return "StockBot";
            case "returns": return "Return Track";
            case "cards": return "Credit Card Max";
            case "health": return "Health Summary";
            case "united": return "United";
            case "claims": return "Claims & Payouts";
            case "privacy": return "Privacy";
            case "usage": return "Usage";
            default: return humanLabel(id);
        }
    }

    public static String laneShortTitle(String id) {
        if (id == null) return "";
        switch (id) {
            case "stock": return "Stock";
            case "returns": return "Returns";
            case "cards": return "Cards";
            case "health": return "Health";
            case "united": return "United";
            case "claims": return "Claims";
            case "privacy": return "Privacy";
            case "usage": return "Usage";
            default: return humanLabel(id);
        }
    }

    public static String laneSubtitle(String id) {
        if (id == null) return "Report lane";
        switch (id) {
            case "stock": return "Portfolio & options";
            case "returns": return "Active refund tracker";
            case "cards": return "Card offers & promos";
            case "health": return "Vitals, charts & habits";
            case "united": return "Schedule, pay & boards";
            case "claims": return "UA claims & payouts";
            case "privacy": return "Broker opt-out ledger";
            case "usage": return "Weekly limits & bots";
            default: return "Report lane";
        }
    }

    public static String humanLabel(String key) {
        if (key == null || key.isEmpty()) return "";
        switch (key) {
            case "stock_daily_morning": return "Morning";
            case "stock_daily_afternoon": return "Afternoon";
            case "holding_pay": return "Holding pay";
            case "trade_board": return "Trade board";
            case "united_pay_claims": return "United pay claims";
            case "hit_quicken": return "Hit Quicken";
            case "sent_out": return "Sent out";
            case "cost_basis": return "Cost basis";
            case "daily_change": return "Daily change";
            case "percent_from_strike": return "% from strike";
            case "confirmation_id": return "Confirmation ID";
            case "post_date": return "Post date";
            case "last_check": return "Last check";
            case "next_action": return "Next action";
            case "last_active": return "Last active";
            case "functionality_cost": return "Trade-off";
            default:
                String s = key.replace('_', ' ').trim();
                if (s.isEmpty()) return "";
                return Character.toUpperCase(s.charAt(0)) + s.substring(1);
        }
    }

    public static String returnStatus(JSONObject item) {
        String st = optStringOrNull(item, "status");
        if (isNonEmpty(st)) return st;
        if (isNonEmpty(optStringOrNull(item, "hit_quicken"))) return "Refunded";
        if (isNonEmpty(optStringOrNull(item, "received"))) return "Awaiting refund";
        if (isNonEmpty(optStringOrNull(item, "sent_out")) || isNonEmpty(optStringOrNull(item, "sent"))) return "In transit";
        return "Requested";
    }

    public static String badgeText(int n) {
        if (n <= 0) return "";
        if (n == 1) return "new";
        if (n > 99) return "99+";
        return String.valueOf(n);
    }

    public static int pillTone(String text) {
        // 0 = neutral, 1 = good/green, 2 = warn/amber, 3 = bad/red
        if (text == null) return 0;
        String t = text.toLowerCase(Locale.US).trim();
        for (String w : BAD_WORDS) if (t.contains(w)) return 3;
        for (String w : GOOD_WORDS) if (t.contains(w)) return 1;
        for (String w : WARN_WORDS) if (t.contains(w)) return 2;
        return 0;
    }

    // ---- Search matching ----------------------------------------------------

    public static boolean matchesSearch(String q, Object... targets) {
        if (q == null) return true;
        String needle = q.toLowerCase(Locale.US).trim();
        if (needle.isEmpty()) return true;
        String[] terms = needle.split("\\s+");
        StringBuilder sb = new StringBuilder();
        for (Object t : targets) appendSearchable(sb, t, 0);
        String hay = sb.toString().toLowerCase(Locale.US);
        for (String term : terms) {
            if (!hay.contains(term)) return false;
        }
        return true;
    }

    private static void appendSearchable(StringBuilder sb, Object v, int depth) {
        if (v == null || v == JSONObject.NULL || depth > 5) return;
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                sb.append(' ').append(k);
                appendSearchable(sb, o.opt(k), depth + 1);
            }
        } else if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            int cap = Math.min(a.length(), 400);
            for (int i = 0; i < cap; i++) {
                appendSearchable(sb, a.opt(i), depth + 1);
            }
        } else {
            sb.append(' ').append(v);
        }
    }

    // ---- Formatting ---------------------------------------------------------

    public static String fmtMoney(double v) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(Locale.US);
        nf.setMinimumFractionDigits(0);
        nf.setMaximumFractionDigits(0);
        return nf.format(v);
    }

    public static String fmtUsd(double v) {
        NumberFormat nf = NumberFormat.getCurrencyInstance(Locale.US);
        nf.setMinimumFractionDigits(2);
        nf.setMaximumFractionDigits(2);
        return nf.format(v);
    }

    public static String fmtNum(double v, int maxFrac) {
        DecimalFormat df = new DecimalFormat(maxFrac == 0 ? "#,##0" : (maxFrac == 1 ? "#,##0.#" : "#,##0.##"));
        return df.format(v);
    }

    public static String fmtDay(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        if (!iso.matches("^\\d{4}-\\d{2}-\\d{2}$")) return iso;
        try {
            SimpleDateFormat in = new SimpleDateFormat("yyyy-MM-dd", Locale.US);
            in.setTimeZone(TimeZone.getTimeZone("UTC"));
            Date d = in.parse(iso);
            SimpleDateFormat out = new SimpleDateFormat("MMM d, yyyy", Locale.US);
            out.setTimeZone(TimeZone.getTimeZone("UTC"));
            return out.format(d);
        } catch (ParseException e) {
            return iso;
        }
    }

    public static String fmtShortDay(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        if (iso.matches("^\\d{4}-\\d{2}-\\d{2}.*")) {
            return iso.substring(5, 10);
        }
        return iso.length() > 10 ? iso.substring(0, 10) : iso;
    }

    public static String fmtStamp(String iso) {
        if (iso == null || iso.isEmpty()) return "";
        String[] fmts = {
                "yyyy-MM-dd'T'HH:mm:ss.SSSXXX",
                "yyyy-MM-dd'T'HH:mm:ssXXX",
                "yyyy-MM-dd'T'HH:mm:ss.SSS'Z'",
                "yyyy-MM-dd'T'HH:mm:ss'Z'"
        };
        for (String f : fmts) {
            try {
                SimpleDateFormat in = new SimpleDateFormat(f, Locale.US);
                if (f.endsWith("'Z'")) in.setTimeZone(TimeZone.getTimeZone("UTC"));
                Date d = in.parse(iso);
                SimpleDateFormat out = new SimpleDateFormat("MMM d · h:mm a", Locale.US);
                out.setTimeZone(TimeZone.getTimeZone("America/Chicago"));
                return out.format(d) + " CT";
            } catch (ParseException ignored) {}
        }
        if (iso.matches("^\\d{4}-\\d{2}-\\d{2}$")) return fmtDay(iso);
        return iso;
    }

    public static String updatedLabel(ReportRow r) {
        if (r == null) return "";
        JSONObject h = r.data != null ? r.data.optJSONObject("header") : null;
        if (h != null) {
            String ts = optStringOrNull(h, "timestamp");
            if (isNonEmpty(ts)) return fmtStamp(ts);
            String lu = optStringOrNull(h, "last_updated");
            if (isNonEmpty(lu)) return fmtStamp(lu);
        }
        if (r.data != null) {
            String lu = optStringOrNull(r.data, "last_updated");
            if (isNonEmpty(lu)) return fmtStamp(lu);
        }
        if (isNonEmpty(r.updatedAt)) return fmtStamp(r.updatedAt);
        return r.displayDate();
    }

    public static String optStringOrNull(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        Object v = o.opt(key);
        if (v == null || v == JSONObject.NULL) return null;
        // Objects/arrays (or serialized JSON strings) become readable text, never raw JSON
        String s = (v instanceof JSONObject || v instanceof JSONArray)
                ? DisplayText.of(key, v)
                : DisplayText.cleanString(String.valueOf(v));
        return s.isEmpty() ? null : s;
    }

    public static boolean isNonEmpty(String s) {
        return s != null && !s.trim().isEmpty();
    }

    public static boolean isFiniteDouble(Object v) {
        if (!(v instanceof Number)) return false;
        double d = ((Number) v).doubleValue();
        return !Double.isNaN(d) && !Double.isInfinite(d);
    }

    public static Double optDoubleObj(JSONObject o, String key) {
        if (o == null || !o.has(key) || o.isNull(key)) return null;
        Object v = o.opt(key);
        if (isFiniteDouble(v)) return ((Number) v).doubleValue();
        return null;
    }

    private static boolean containsStr(String[] arr, String s) {
        for (String a : arr) if (a.equals(s)) return true;
        return false;
    }
}
