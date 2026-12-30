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
    /**
     * Display order only. Lanes listed here are shown ONLY when the server's
     * /api/lanes returns them ("settlements" = PB-272 Class Action Settlements,
     * Robo 2; "travel" = PB-281 Travel Reports, Travel Bot; "rep" = PB-334
     * Website Analytics, Rep Bot). Any other unknown
     * server lane is appended after these.
     */
    public static final List<String> LANE_DISPLAY_ORDER = Arrays.asList(
            "stock", "returns", "cards", "health", "united", "claims", "settlements", "privacy", "usage", "travel", "rep", "pricedrop");

    /** All server lanes (no cap), in display order, unknown lanes appended in server order. */
    public static List<String> orderLanes(List<String> server) {
        List<String> out = new ArrayList<>();
        List<String> srv = server != null ? server : LANE_ORDER;
        for (String l : LANE_DISPLAY_ORDER) if (srv.contains(l)) out.add(l);
        for (String l : srv) if (l != null && !l.isEmpty() && !out.contains(l)) out.add(l);
        return out;
    }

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

    public static final AppTile PARCEL_DIRECTOR = new AppTile("Parcel Director", ORIGIN + "/api/sso/launch/delivery", "delivery");

    public static final class AppTile {
        public final String label;
        public final String url;
        public final String ssoSlug; // SSO slug or null for direct links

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
        /** Claims v2 only: { active_claims: [sha256...], archived_claims: [sha256...] } from GET /api/claims. */
        public final JSONObject fingerprints;

        public ReportRow(String key, String date, String reportType, int revision,
                         String updatedAt, boolean unread, String from, String to, int count,
                         JSONObject data, JSONObject owner, JSONObject metrics, JSONObject flags) {
            this(key, date, reportType, revision, updatedAt, unread, from, to, count,
                    data, owner, metrics, flags, null);
        }

        public ReportRow(String key, String date, String reportType, int revision,
                         String updatedAt, boolean unread, String from, String to, int count,
                         JSONObject data, JSONObject owner, JSONObject metrics, JSONObject flags,
                         JSONObject fingerprints) {
            this.fingerprints = fingerprints;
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
        /** PB-279: trusted-device session info and the trusted device list. */
        public boolean sessionTrusted = false;
        public long sessionExpiresAt = 0L;
        /** PB-279 v2.5.1: server biometric status of this device; null = not reported. */
        public Boolean biometricEnrolled = null;
        public final List<TrustedDevice> trustedDevices = new ArrayList<>();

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
        apps.add(PARCEL_DIRECTOR);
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
            list.add(parseReportRow(r));
        }
        return list;
    }

    public static ReportRow parseReportRow(JSONObject r) {
        JSONObject data = r.optJSONObject("data");
        if (data == null) data = new JSONObject();
        return new ReportRow(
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
                r.optJSONObject("flags"),
                r.optJSONObject("fingerprints")
        );
    }

    public static String parseLaneToday(String json) {
        try {
            return new JSONObject(json).optString("today", "");
        } catch (JSONException e) {
            return "";
        }
    }

    public static final class TrustedDevice {
        public final String deviceId, label, lastSeen, expiresAt;
        public final boolean current;
        public TrustedDevice(String deviceId, String label, String lastSeen, String expiresAt, boolean current) {
            this.deviceId = deviceId;
            this.label = label;
            this.lastSeen = lastSeen;
            this.expiresAt = expiresAt;
            this.current = current;
        }
    }

    public static SettingsInfo parseSettings(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        JSONObject se = o.optJSONObject("session");
        SettingsInfo info = parseSettingsBase(o);
        if (se != null) {
            info.sessionTrusted = se.optBoolean("trusted", false);
            info.sessionExpiresAt = SessionPolicy.parseIso(se.optString("expires_at", ""));
            JSONObject bio = se.optJSONObject("biometric");
            if (bio != null && bio.has("enrolled")) info.biometricEnrolled = bio.optBoolean("enrolled", false);
        }
        JSONArray devs = o.optJSONArray("trusted_devices");
        if (devs != null) {
            for (int i = 0; i < devs.length(); i++) {
                JSONObject d = devs.optJSONObject(i);
                if (d == null) continue;
                info.trustedDevices.add(new TrustedDevice(
                        DisplayText.cleanString(d.optString("device_id", "")),
                        DisplayText.cleanString(d.optString("label", "Trusted device")),
                        d.optString("last_seen", ""),
                        d.optString("expires_at", ""),
                        d.optBoolean("current", false)));
            }
        }
        return info;
    }

    private static SettingsInfo parseSettingsBase(JSONObject o) {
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

    /** SSO launch slugs the app knows (server EXTRA_APPS tiles get their slug from the URL). */
    public static final List<String> SSO_SLUGS = Arrays.asList("rcalc", "options", "clothing", "delivery");

    /**
     * PB-277: tile URL -> SSO slug. Matches the app's own subdomain
     * (https://clothing.appplayground.space...) or an App Playground SSO launch
     * path ending in /api/sso/launch/{slug} (e.g. https://appplayground.space/api/sso/launch/clothing).
     * Unknown URLs return null and open directly in the browser.
     */
    public static String inferSsoSlug(String url) {
        if (url == null) return null;
        String u = url.trim();
        for (String slug : SSO_SLUGS) {
            String host = "https://" + slug + ".appplayground.space";
            if (u.startsWith(host) && (u.length() == host.length() || "/?#:".indexOf(u.charAt(host.length())) >= 0)) return slug;
        }
        if (!u.startsWith("https://")) return null;
        String path = u;
        int cut = path.length();
        for (char c : new char[]{'?', '#'}) { int i = path.indexOf(c); if (i >= 0 && i < cut) cut = i; }
        path = path.substring(0, cut).replaceAll("/+$", "");
        for (String slug : SSO_SLUGS) {
            if (path.endsWith("/api/sso/launch/" + slug)) return slug;
        }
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

    // ---- Claims and Payouts (UA) v2: united_pay_claims_v2 -------------------
    // Mirrors client.js claimsV2() / database.js claimAmount + CLAIMED_KEYS /
    // PAID_KEYS / SUMMARY_ALIASES exactly (PB-268 / PB-273).

    public static final String CLAIMS_V2 = "united_pay_claims_v2";
    public static final String SIDE_ACTIVE = "active";
    public static final String SIDE_ARCHIVED = "archived";

    public static final String[] CLAIMED_KEYS = {
            "amount_claimed", "claimed_amount", "claimed", "claim_amount", "amount_requested", "requested_amount", "amount"};
    public static final String[] PAID_KEYS = {
            "amount_paid", "paid_amount", "payout", "payout_amount", "paid"};
    /** Ordered: total_claimed, total_paid, active_count, active_amount, archived_count, archived_amount. */
    public static final String[][] SUMMARY_ALIASES = {
            {"total_claimed", "total_claimed", "claimed_total", "total_claim", "claimed", "total_put_in", "total_requested"},
            {"total_paid", "total_paid", "paid_total", "paid", "total_payout", "total_received"},
            {"active_count", "active_count", "open_count", "active_claims", "active", "open"},
            {"active_amount", "active_amount", "open_amount", "active_total", "outstanding", "unpaid_amount"},
            {"archived_count", "archived_count", "paid_count", "archived_claims", "archived"},
            {"archived_amount", "archived_amount", "archived_total", "paid_claims_amount"}
    };
    /** Keys the web claims page renders itself; everything else goes in a "More" card. */
    public static final List<String> CLAIMS_KNOWN = Arrays.asList(
            "summary", "active_claims", "archived_claims", "notes", "highlights",
            "last_updated", "updated_at", "generated_at", "timestamp", "images");

    private static final java.util.regex.Pattern MONEY_RE =
            java.util.regex.Pattern.compile("(^|_)(amount|claimed|paid|payout|total|owed|balance|pay)(_|$)");
    private static final java.util.regex.Pattern NOT_MONEY =
            java.util.regex.Pattern.compile("(^|_)(count|claims|items|rows|trips?|flights?|legs?|segments?|days?|hours?|rate|pct|percent|number|num|no|id)(_|$)");
    private static final java.util.regex.Pattern HEX64 = java.util.regex.Pattern.compile("^[a-f0-9]{64}$");

    public static boolean isClaimsV2(ReportRow r) {
        return r != null && CLAIMS_V2.equals(r.reportType);
    }

    /** client.js amt() / database.js claimAmount(): numbers, or "$1,234.56", "1234", "-$5", "($5.00)", "12 USD". */
    public static Double claimAmount(Object v) {
        if (isFiniteDouble(v)) return ((Number) v).doubleValue();
        if (!(v instanceof String)) return null;
        String s = ((String) v).trim().replaceAll("(?i)usd$", "").trim();
        boolean neg = s.matches("^\\(.*\\)$") || s.startsWith("-");
        s = s.replaceAll("[()$,\\s-]", "").replaceAll("(?i)^usd", "");
        if (!s.matches("^\\d+(\\.\\d+)?$")) return null;
        double d = Double.parseDouble(s);
        return neg ? -d : d;
    }

    /** client.js MONEY_COL: a column whose name says it holds money. */
    public static boolean isMoneyKey(String k) {
        if (k == null) return false;
        return MONEY_RE.matcher(k).find() && !NOT_MONEY.matcher(k).find();
    }

    /** First usable amount on a row under any of the keys (client.js firstAmt). */
    public static Double firstAmount(JSONObject row, String[] keys) {
        if (row == null) return null;
        for (String k : keys) {
            Double n = claimAmount(row.opt(k));
            if (n != null) return n;
        }
        return null;
    }

    /** Column sum, or null when no row carries a usable amount (client.js colSum). */
    public static Double claimColSum(List<JSONObject> rows, String[] keys) {
        double total = 0;
        boolean any = false;
        for (JSONObject r : rows) {
            Double n = firstAmount(r, keys);
            if (n != null) { total += n; any = true; }
        }
        return any ? Math.round(total * 100.0) / 100.0 : null;
    }

    /** client.js norm()+replaceAll(" ", "_"): summary key normaliser. */
    public static String summaryKey(Object s) {
        String t = java.text.Normalizer.normalize(String.valueOf(s == null ? "" : s), java.text.Normalizer.Form.NFKD)
                .toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim();
        return t.replace(' ', '_');
    }

    public static final class ClaimsSummaryExtra {
        public final String label;
        public final Object value;
        public final String key;
        public ClaimsSummaryExtra(String label, Object value, String key) {
            this.label = label;
            this.value = value;
            this.key = key;
        }
    }

    public static final class ClaimsSummary {
        /** field (total_claimed, ...) -> value, only for fields the summary actually gave. */
        public final Map<String, Double> out;
        public final List<ClaimsSummaryExtra> extra;
        public ClaimsSummary(Map<String, Double> out, List<ClaimsSummaryExtra> extra) {
            this.out = out;
            this.extra = extra;
        }
    }

    private static Object firstDefined(JSONObject o, String... keys) {
        for (String k : keys) {
            if (o.has(k) && !o.isNull(k)) return o.opt(k);
        }
        return null;
    }

    /** client.js claimsSummary(): summary as an object or a KPI array ([{label|name|key, value}]). */
    public static ClaimsSummary claimsSummary(Object raw) {
        Map<String, Object> flat = new LinkedHashMap<>();
        List<ClaimsSummaryExtra> extra = new ArrayList<>();
        if (raw instanceof JSONArray) {
            JSONArray a = (JSONArray) raw;
            for (int i = 0; i < a.length(); i++) {
                JSONObject k = a.optJSONObject(i);
                if (k == null) continue;
                Object name = firstDefined(k, "key", "id", "label", "name", "metric", "title");
                Object value = firstDefined(k, "value", "amount", "count", "total");
                if (name == null || value == null) continue;
                String nk = summaryKey(name);
                flat.put(nk, value);
                extra.add(new ClaimsSummaryExtra(String.valueOf(name), value, nk));
            }
        } else if (raw instanceof JSONObject) {
            JSONObject o = (JSONObject) raw;
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = o.opt(k);
                String nk = summaryKey(k);
                flat.put(nk, v);
                extra.add(new ClaimsSummaryExtra(humanLabel(k), v, nk));
            }
        }
        Map<String, Double> out = new LinkedHashMap<>();
        java.util.Set<String> used = new java.util.HashSet<>();
        for (String[] aliases : SUMMARY_ALIASES) {
            for (int i = 1; i < aliases.length; i++) {
                String a = aliases[i];
                if (!flat.containsKey(a)) continue;
                Double n = claimAmount(flat.get(a));
                if (n != null) {
                    out.put(aliases[0], n);
                    used.add(a);
                    break;
                }
            }
        }
        List<ClaimsSummaryExtra> keep = new ArrayList<>();
        for (ClaimsSummaryExtra e : extra) {
            if (used.contains(e.key)) continue;
            if (e.value == null || e.value == JSONObject.NULL) continue;
            if (e.value instanceof JSONObject || e.value instanceof JSONArray) continue;
            keep.add(e);
        }
        return new ClaimsSummary(out, keep);
    }

    /** One displayed claim row, mapped back to its index in the raw source array. */
    public static final class ClaimRow {
        public final JSONObject row;
        /** Index in data.active_claims / data.archived_claims (client.js idxOf). */
        public final int sourceIndex;
        /** 64-hex fingerprint for the move call, or null when no button should be shown. */
        public final String fingerprint;
        public ClaimRow(JSONObject row, int sourceIndex, String fingerprint) {
            this.row = row;
            this.sourceIndex = sourceIndex;
            this.fingerprint = fingerprint;
        }
    }

    /**
     * Object rows of one folder with their source index. Non-object entries are
     * skipped (the web filters isObj) but still count toward the source index.
     * fps is the matching fingerprints array, or null when buttons are off.
     */
    public static List<ClaimRow> claimRows(JSONArray src, JSONArray fps) {
        List<ClaimRow> out = new ArrayList<>();
        if (src == null) return out;
        for (int i = 0; i < src.length(); i++) {
            JSONObject o = src.optJSONObject(i);
            if (o == null) continue;
            String fp = null;
            if (fps != null && i < fps.length()) {
                Object f = fps.opt(i);
                if (f instanceof String && HEX64.matcher((String) f).matches()) fp = (String) f;
            }
            out.add(new ClaimRow(o, i, fp));
        }
        return out;
    }

    public static final class ClaimsView {
        public final List<ClaimRow> active;
        public final List<ClaimRow> archived;
        public final ClaimsSummary summary;
        public final Double totalClaimed;
        public final Double totalPaid;
        public final double activeCount;
        public final double archivedCount;
        public final Double activeAmount;
        public final Double archivedAmount;
        /** Per-view snapshot (always live from the rows). */
        public final double activeRequested;
        public final double archivedRequested;
        public final double archivedPaid;
        /** True when Archive / Restore buttons may be shown (newest v2 report with fingerprints). */
        public final boolean movable;

        ClaimsView(List<ClaimRow> active, List<ClaimRow> archived, ClaimsSummary summary,
                   Double totalClaimed, Double totalPaid, double activeCount, double archivedCount,
                   Double activeAmount, Double archivedAmount, double activeRequested,
                   double archivedRequested, double archivedPaid, boolean movable) {
            this.active = active;
            this.archived = archived;
            this.summary = summary;
            this.totalClaimed = totalClaimed;
            this.totalPaid = totalPaid;
            this.activeCount = activeCount;
            this.archivedCount = archivedCount;
            this.activeAmount = activeAmount;
            this.archivedAmount = archivedAmount;
            this.activeRequested = activeRequested;
            this.archivedRequested = archivedRequested;
            this.archivedPaid = archivedPaid;
            this.movable = movable;
        }

        public List<ClaimRow> side(String side) {
            return SIDE_ARCHIVED.equals(side) ? archived : active;
        }
    }

    private static List<JSONObject> rowsOf(List<ClaimRow> l) {
        List<JSONObject> out = new ArrayList<>(l.size());
        for (ClaimRow c : l) out.add(c.row);
        return out;
    }

    /**
     * Builds the claims v2 view model. isNewestV2 = the report is the newest
     * united_pay_claims_v2 day report (the one the server moves on).
     */
    public static ClaimsView claimsView(ReportRow r, boolean isNewestV2) {
        JSONObject x = r != null && r.data != null ? r.data : new JSONObject();
        JSONObject fpObj = isNewestV2 && r != null ? r.fingerprints : null;
        boolean movable = fpObj != null;
        List<ClaimRow> active = claimRows(x.optJSONArray("active_claims"),
                movable ? fpObj.optJSONArray("active_claims") : null);
        List<ClaimRow> archived = claimRows(x.optJSONArray("archived_claims"),
                movable ? fpObj.optJSONArray("archived_claims") : null);
        ClaimsSummary s = claimsSummary(x.opt("summary"));
        List<JSONObject> act = rowsOf(active), arc = rowsOf(archived);
        List<JSONObject> all = new ArrayList<>(act);
        all.addAll(arc);
        Double totalClaimed = s.out.containsKey("total_claimed") ? s.out.get("total_claimed") : claimColSum(all, CLAIMED_KEYS);
        Double totalPaid = s.out.containsKey("total_paid") ? s.out.get("total_paid") : claimColSum(all, PAID_KEYS);
        double activeCount = s.out.containsKey("active_count") ? s.out.get("active_count") : active.size();
        double archivedCount = s.out.containsKey("archived_count") ? s.out.get("archived_count") : archived.size();
        Double activeAmount = s.out.containsKey("active_amount") ? s.out.get("active_amount") : claimColSum(act, CLAIMED_KEYS);
        Double archivedAmount = s.out.get("archived_amount");
        if (archivedAmount == null) archivedAmount = claimColSum(arc, PAID_KEYS);
        if (archivedAmount == null) archivedAmount = claimColSum(arc, CLAIMED_KEYS);
        Double aReq = claimColSum(act, CLAIMED_KEYS), rReq = claimColSum(arc, CLAIMED_KEYS), rPaid = claimColSum(arc, PAID_KEYS);
        return new ClaimsView(active, archived, s, totalClaimed, totalPaid, activeCount, archivedCount,
                activeAmount, archivedAmount, aReq == null ? 0 : aReq, rReq == null ? 0 : rReq,
                rPaid == null ? 0 : rPaid, movable);
    }

    /** client.js newest(type): newest day/ report of a type, else any row of that type. */
    public static ReportRow newestOfType(List<ReportRow> rows, String type) {
        if (rows == null || type == null) return null;
        for (ReportRow r : rows) if (type.equals(r.reportType) && r.isDaily()) return r;
        for (ReportRow r : rows) if (type.equals(r.reportType)) return r;
        return null;
    }

    /** client.js claimsDefault(): prefer the v2 report unless a newer non-v2 day report exists.
     *  PB-276: the hidden legacy united_pay_claims never wins once v2 exists. */
    public static ReportRow claimsDefault(List<ReportRow> rows) {
        boolean hasV2 = newestOfType(rows, CLAIMS_V2) != null;
        return preferV2(rows, CLAIMS_V2, hasV2 ? CLAIMS_HIDDEN : java.util.Collections.<String>emptyList());
    }

    /** client.js preferV2(): newest `type` report unless a newer (later date) non-hidden day report exists. */
    public static ReportRow preferV2(List<ReportRow> rows, String type, List<String> hidden) {
        if (rows == null || rows.isEmpty()) return null;
        ReportRow v2 = newestOfType(rows, type);
        if (v2 == null) {
            for (ReportRow r : rows) if (!hidden.contains(r.reportType)) return r;
            return rows.get(0);
        }
        String v2Stamp = claimStamp(v2), v2Date = dateOf(v2);
        for (ReportRow r : rows) {
            if (!r.isDaily() || type.equals(r.reportType) || hidden.contains(r.reportType)) continue;
            if (claimStamp(r).compareTo(v2Stamp) > 0 && dateOf(r).compareTo(v2Date) > 0) return r;
        }
        return v2;
    }

    // ---- PB-276: hide the redundant legacy "United pay claims" button --------
    public static final List<String> CLAIMS_HIDDEN = Arrays.asList("united_pay_claims");

    /** True when this report type's tab/chip is hidden on the lane (legacy united_pay_claims once v2 exists). */
    public static boolean isHiddenType(String laneId, List<ReportRow> rows, String type) {
        return "claims".equals(laneId) && CLAIMS_HIDDEN.contains(type) && newestOfType(rows, CLAIMS_V2) != null;
    }

    /** Report-type chips for a lane: distinct types in row order, hidden types removed, cards offers_v2 first. */
    public static List<String> visibleReportTypes(String laneId, List<ReportRow> rows) {
        List<String> out = new ArrayList<>();
        if (rows == null) return out;
        for (ReportRow r : rows)
            if (isNonEmpty(r.reportType) && !out.contains(r.reportType) && !isHiddenType(laneId, rows, r.reportType))
                out.add(r.reportType);
        if ("cards".equals(laneId) && out.remove(Offers.V2)) out.add(0, Offers.V2);
        return out;
    }

    /** Chip / tab label for a report type (web CLAIMS_LABELS / CARDS_LABELS). */
    public static String typeLabel(String laneId, String type) {
        if ("cards".equals(laneId)) {
            if (Offers.V2.equals(type)) return "Rewards Offers Report";
            if (Offers.LEGACY.equals(type)) return "Offers (legacy)";
        }
        if ("claims".equals(laneId) && "united_pay_claims".equals(type)) return "United pay claims (legacy)";
        if ("pricedrop".equals(laneId) && "price_drop".equals(type)) return "Weekly report \u00B7 filed Tuesdays \u00B7 PurchaseBot";
        return humanLabel(type);
    }

    private static String claimStamp(ReportRow r) {
        if (isNonEmpty(r.updatedAt)) return r.updatedAt;
        return dateOf(r) + "T00:00:00Z";
    }

    /** report.date, or the date segment of a "day/YYYY-MM-DD/type" key. */
    public static String dateOf(ReportRow r) {
        if (r == null) return "";
        if (isNonEmpty(r.date)) return r.date;
        if (r.key != null) {
            String[] p = r.key.split("/");
            if (p.length >= 2) return p[1];
        }
        return "";
    }

    public static boolean isFingerprint(String fp) {
        return fp != null && HEX64.matcher(fp).matches();
    }

    /** POST /api/claims/move body (database.js claimMove strict schema). */
    public static String claimMovePayload(String date, int revision, String direction, int index, String fingerprint) {
        JSONObject b = new JSONObject();
        try {
            b.put("date", date);
            b.put("revision", revision);
            b.put("direction", direction);
            b.put("index", index);
            b.put("fingerprint", fingerprint);
        } catch (JSONException ignored) {}
        return b.toString();
    }

    /** POST /api/claims/move response: { report: { key, ..., fingerprints } }. Null when malformed. */
    public static ReportRow parseClaimMoveResponse(String json) {
        try {
            JSONObject rep = new JSONObject(json).optJSONObject("report");
            if (rep == null || rep.optString("key", "").isEmpty()) return null;
            return parseReportRow(rep);
        } catch (JSONException e) {
            return null;
        }
    }

    /** Replaces the row with the same key; returns a new list (or the input if not found). */
    public static List<ReportRow> replaceRow(List<ReportRow> rows, ReportRow updated) {
        if (rows == null || updated == null) return rows;
        List<ReportRow> out = new ArrayList<>(rows);
        for (int i = 0; i < out.size(); i++) {
            if (updated.key.equals(out.get(i).key)) {
                out.set(i, updated);
                return out;
            }
        }
        return rows;
    }

    /** client.js claimCell() text: money columns as $1,234.56, ISO timestamps as CT stamps. */
    public static String claimCellText(String k, Object v) {
        if (v == null || v == JSONObject.NULL || "".equals(v)) return "—";
        if (isMoneyKey(k)) {
            if (isFiniteDouble(v)) return fmtUsd(((Number) v).doubleValue());
            if (v instanceof String && claimAmount(v) != null && ((String) v).matches("(?s).*[$,.].*"))
                return fmtUsd(claimAmount(v));
        }
        if (v instanceof String && ((String) v).matches("^\\d{4}-\\d{2}-\\d{2}T.*")) return fmtStamp((String) v);
        return DisplayText.formatScalar(k, v);
    }

    /** "$1,234.56" or "—" for a missing amount (client.js usd(null)). */
    public static String usdOrDash(Double v) {
        return v == null ? "—" : fmtUsd(v);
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
            case "settlements": return "Class Action Settlements";
            case "travel": return "Travel Reports";
            case "rep": return "Website Analytics";
            case "pricedrop": return "Price Drop Report";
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
            case "settlements": return "Settlements";
            case "travel": return "Travel";
            case "rep": return "Analytics";
            case "pricedrop": return "Price Drop";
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
            case "settlements": return "Robo 2";
            case "travel": return "Travel Bot";
            case "rep": return "Rep Bot";
            case "pricedrop": return "Weekly price drops \u00B7 PurchaseBot";
            default: return "Report lane";
        }
    }

    /**
     * PB-338: eyebrow after "LIVING PAGE · " in the report header. Lane "rep" reads
     * "Website analytics" (shown uppercase, like the web); every other lane keeps
     * its lane subtitle exactly as before.
     */
    public static String laneEyebrow(String id) {
        if ("rep".equals(id)) return "Website analytics";
        if ("pricedrop".equals(id)) return "Weekly price drops";
        return laneSubtitle(id);
    }

    public static String humanLabel(String key) {
        if (key == null || key.isEmpty()) return "";
        switch (key) {
            case "stock_daily_morning": return "Morning";
            case "stock_daily_afternoon": return "Afternoon";
            case "holding_pay": return "Holding pay";
            case "trade_board": return "Trade board";
            case "united_pay_claims": return "United pay claims";
            case "united_pay_claims_v2": return "Active / Archived claims";
            case "offers_v2": return "Rewards Offers Report";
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

    // ---- PB-274: Class Action Settlements (Active / Archives / Delete) -------
    // Pure Java port of the server/web settlements-model.js so ids match the
    // web exactly. Item id = normalized name + "|" + normalized claimant;
    // name = case_name | candidate | item | title; normalize = NFKD, lowercase,
    // drop combining marks, non [a-z0-9] runs -> one space, trim.

    public static final String SETTLE_ACTIVE = "active";
    public static final String SETTLE_ARCHIVED = "archived";
    public static final String SETTLE_DELETED = "deleted";
    public static final String[][] SETTLE_SECTIONS = {
            {"filed_active_claims", "Filed / active"},
            {"pending_action_claims", "Pending action"},
            {"paid_closed_claims", "Paid / closed"},
            {"new_candidates", "New candidate"},
            {"deadline_watch", "Deadline watch"},
            {"not_open_yet", "Not open yet"},
            {"dropped_skipped", "Dropped / skipped"},
    };
    public static final String[] SETTLE_NAME_KEYS = {"case_name", "candidate", "item", "title"};
    private static final int SETTLE_NAME_MAX = 200, SETTLE_CLAIMANT_MAX = 120;
    public static final int SETTLE_ID_MAX = SETTLE_NAME_MAX + 1 + SETTLE_CLAIMANT_MAX;
    private static final java.util.regex.Pattern SETTLE_ID_RE =
            java.util.regex.Pattern.compile("^[a-z0-9]+(?: [a-z0-9]+)*\\|(?:[a-z0-9]+(?: [a-z0-9]+)*)?$");

    public static final class SettleItem {
        public final String id;        // null when the row has no usable name
        public final JSONObject row;
        public final String section;   // null for data.cases rows
        public SettleItem(String id, JSONObject row, String section) {
            this.id = id;
            this.row = row;
            this.section = section;
        }
    }

    public static String settleNorm(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        String s = java.text.Normalizer.normalize(String.valueOf(v), java.text.Normalizer.Form.NFKD)
                .toLowerCase(Locale.ROOT)
                .replaceAll("\\p{M}+", "")
                .replaceAll("[^a-z0-9]+", " ");
        return s.trim();
    }

    private static String settleCut(String s, int n) {
        return s.length() > n ? s.substring(0, n).trim() : s;
    }

    public static String settleName(JSONObject row) {
        if (row == null) return "";
        for (String k : SETTLE_NAME_KEYS) {
            Object v = row.opt(k);
            if (v instanceof String && !((String) v).trim().isEmpty()) return ((String) v).trim();
        }
        return "";
    }

    public static String settleClaimant(JSONObject row) {
        Object v = row == null ? null : row.opt("claimant");
        return v instanceof String ? ((String) v).trim() : "";
    }

    public static String settleId(JSONObject row) {
        String name = settleCut(settleNorm(settleName(row)), SETTLE_NAME_MAX);
        if (name.isEmpty()) return null;
        return name + "|" + settleCut(settleNorm(settleClaimant(row)), SETTLE_CLAIMANT_MAX);
    }

    public static boolean isSettleId(String v) {
        return v != null && v.length() <= SETTLE_ID_MAX && SETTLE_ID_RE.matcher(v).matches();
    }

    /** Cards: every data.cases row, then section rows whose id is not in cases (each id once). */
    public static List<SettleItem> settleItems(JSONObject data) {
        List<SettleItem> out = new ArrayList<>();
        if (data == null) return out;
        java.util.Set<String> seen = new java.util.HashSet<>();
        JSONArray cases = data.optJSONArray("cases");
        if (cases != null) {
            for (int i = 0; i < cases.length(); i++) {
                JSONObject r = cases.optJSONObject(i);
                if (r == null) continue;
                String id = settleId(r);
                out.add(new SettleItem(id, r, null));
                if (id != null) seen.add(id);
            }
        }
        for (String[] sec : SETTLE_SECTIONS) {
            JSONArray a = data.optJSONArray(sec[0]);
            if (a == null) continue;
            for (int i = 0; i < a.length(); i++) {
                JSONObject r = a.optJSONObject(i);
                if (r == null) continue;
                String id = settleId(r);
                if (id == null || seen.contains(id)) continue;
                seen.add(id);
                out.add(new SettleItem(id, r, sec[1]));
            }
        }
        return out;
    }

    public static String settleStateOf(Map<String, String> states, String id) {
        if (id == null || states == null) return SETTLE_ACTIVE;
        String s = states.get(id);
        return SETTLE_ARCHIVED.equals(s) || SETTLE_DELETED.equals(s) ? s : SETTLE_ACTIVE;
    }

    /** {active, archived, deleted} card counts. */
    public static int[] settleCounts(List<SettleItem> items, Map<String, String> states) {
        int[] c = new int[3];
        for (SettleItem it : items) {
            String s = settleStateOf(states, it.id);
            c[SETTLE_ARCHIVED.equals(s) ? 1 : SETTLE_DELETED.equals(s) ? 2 : 0]++;
        }
        return c;
    }

    public static List<SettleItem> settleSide(List<SettleItem> items, Map<String, String> states, String side) {
        List<SettleItem> out = new ArrayList<>();
        String want = SETTLE_ARCHIVED.equals(side) ? SETTLE_ARCHIVED : SETTLE_ACTIVE;
        for (SettleItem it : items) if (want.equals(settleStateOf(states, it.id))) out.add(it);
        return out;
    }

    /** States map ({id: "archived"|"deleted"}) from a JSON object; junk entries skipped. */
    public static Map<String, String> parseSettleStates(JSONObject states) {
        Map<String, String> m = new HashMap<>();
        if (states == null) return m;
        Iterator<String> it = states.keys();
        while (it.hasNext()) {
            String k = it.next();
            String v = states.optString(k, "");
            if (isSettleId(k) && (SETTLE_ARCHIVED.equals(v) || SETTLE_DELETED.equals(v))) m.put(k, v);
        }
        return m;
    }

    /** GET /api/settlements -> settlements_state.states (empty map when absent). */
    public static Map<String, String> parseSettlementsState(String json) {
        try {
            JSONObject st = new JSONObject(json).optJSONObject("settlements_state");
            return parseSettleStates(st == null ? null : st.optJSONObject("states"));
        } catch (Exception e) {
            return new HashMap<>();
        }
    }

    /** POST /api/settlements/state response -> states map, or null when malformed. */
    public static Map<String, String> parseSettleStateResponse(String json) {
        try {
            JSONObject o = new JSONObject(json);
            if (!o.optBoolean("ok", false) || o.optJSONObject("states") == null) return null;
            return parseSettleStates(o.getJSONObject("states"));
        } catch (Exception e) {
            return null;
        }
    }

    public static String settleTarget(String action) {
        if ("archive".equals(action)) return SETTLE_ARCHIVED;
        if ("restore".equals(action)) return SETTLE_ACTIVE;
        if ("delete".equals(action)) return SETTLE_DELETED;
        return null;
    }

    /** Undo = the action that returns an item to its previous state. */
    public static String settleUndoAction(String previous) {
        if (SETTLE_ARCHIVED.equals(previous)) return "archive";
        if (SETTLE_DELETED.equals(previous)) return "delete";
        return "restore";
    }

    public static String settleStatePayload(String itemId, String action) {
        JSONObject o = new JSONObject();
        try {
            o.put("itemId", itemId);
            o.put("action", action);
        } catch (JSONException ignored) {}
        return o.toString();
    }

    /** Returns a copy of states with id set to state ("active" removes it). */
    public static Map<String, String> withSettleState(Map<String, String> states, String id, String state) {
        Map<String, String> m = new HashMap<>(states == null ? new HashMap<String, String>() : states);
        if (SETTLE_ACTIVE.equals(state)) m.remove(id);
        else m.put(id, state);
        return m;
    }

    /** Web SETTLE_TONE: paid good; filed / pending warn; blocked / missed bad. */
    public static int settlePillTone(String status) {
        String t = status == null ? "" : status.trim().toLowerCase(Locale.US);
        if (t.equals("paid")) return 1;
        if (t.equals("filed") || t.equals("pending")) return 2;
        if (t.equals("blocked") || t.equals("missed")) return 3;
        return 0;
    }

    /** Most common normalized claimant (the owner); "" when none. */
    public static String settlePrimaryClaimant(List<SettleItem> items) {
        Map<String, Integer> freq = new LinkedHashMap<>();
        for (SettleItem it : items) {
            String w = settleNorm(settleClaimant(it.row));
            if (!w.isEmpty()) freq.put(w, (freq.containsKey(w) ? freq.get(w) : 0) + 1);
        }
        String best = "";
        int n = 0;
        for (Map.Entry<String, Integer> e : freq.entrySet()) if (e.getValue() > n) { best = e.getKey(); n = e.getValue(); }
        return best;
    }

    /** Claimant shown when it is not the owner, or when the name appears twice. */
    public static boolean settleShowClaimant(List<SettleItem> items, SettleItem it, String primary) {
        String who = settleNorm(settleClaimant(it.row));
        if (who.isEmpty()) return false;
        if (!who.equals(primary)) return true;
        String n = settleNorm(settleName(it.row));
        int c = 0;
        for (SettleItem o : items) if (settleNorm(settleName(o.row)).equals(n)) c++;
        return c > 1;
    }

    /** Section arrays (and any other extra keys) with archived / deleted rows removed. */
    public static JSONObject settleDetails(JSONObject data, Map<String, String> states) {
        JSONObject out = new JSONObject();
        if (data == null) return out;
        Iterator<String> it = data.keys();
        while (it.hasNext()) {
            String k = it.next();
            if ("summary".equals(k) || "cases".equals(k) || "notes".equals(k)) continue;
            Object v = data.opt(k);
            if (v == null || v == JSONObject.NULL) continue;
            boolean section = false;
            for (String[] s : SETTLE_SECTIONS) if (s[0].equals(k)) section = true;
            if (section && v instanceof JSONArray) {
                JSONArray a = (JSONArray) v, kept = new JSONArray();
                for (int i = 0; i < a.length(); i++) {
                    JSONObject r = a.optJSONObject(i);
                    if (r == null || SETTLE_ACTIVE.equals(settleStateOf(states, settleId(r)))) kept.put(a.opt(i));
                }
                v = kept;
            }
            try { out.put(k, v); } catch (JSONException ignored) {}
        }
        return out;
    }

    // ---- PB-373: What's New (GET /api/:lane whats_new) + Clear New ----------------

    /** One changed line of a What's New section: change is added | removed | changed. */
    public static final class WnLine {
        public final String change, text;
        public WnLine(String change, String text) { this.change = change; this.text = text; }
    }

    public static final class WnSection {
        public final String section;
        public final List<WnLine> items;
        public final int more;
        public WnSection(String section, List<WnLine> items, int more) {
            this.section = section; this.items = items; this.more = more;
        }
    }

    /** One unread report with its plain-words change summary (server whats-new.js). */
    public static final class WhatsNew {
        public final String key, name, title, heading, summary, updatedCt, updatedAt, kind;
        public final int revision;
        public final List<WnSection> sections;
        public WhatsNew(String key, int revision, String name, String title, String heading, String summary,
                        String updatedCt, String updatedAt, String kind, List<WnSection> sections) {
            this.key = key; this.revision = revision; this.name = name; this.title = title;
            this.heading = heading; this.summary = summary; this.updatedCt = updatedCt;
            this.updatedAt = updatedAt; this.kind = kind; this.sections = sections;
        }
    }

    /** Parses whats_new from a lane payload; missing / malformed input gives an empty list. */
    public static List<WhatsNew> parseWhatsNew(String json) {
        List<WhatsNew> out = new ArrayList<>();
        try {
            JSONArray arr = new JSONObject(json).optJSONArray("whats_new");
            if (arr == null) return out;
            for (int i = 0; i < arr.length() && out.size() < 50; i++) {
                JSONObject e = arr.optJSONObject(i);
                if (e == null) continue;
                String key = e.optString("key", "");
                if (key.isEmpty()) continue;
                List<WnSection> secs = new ArrayList<>();
                JSONArray sa = e.optJSONArray("sections");
                for (int j = 0; sa != null && j < sa.length(); j++) {
                    JSONObject so = sa.optJSONObject(j);
                    if (so == null) continue;
                    List<WnLine> lines = new ArrayList<>();
                    JSONArray ia = so.optJSONArray("items");
                    for (int k = 0; ia != null && k < ia.length(); k++) {
                        JSONObject io = ia.optJSONObject(k);
                        if (io == null) continue;
                        lines.add(new WnLine(io.optString("change", "changed"), io.optString("text", "")));
                    }
                    secs.add(new WnSection(so.optString("section", ""), lines, Math.max(0, so.optInt("more", 0))));
                }
                out.add(new WhatsNew(key, e.optInt("revision", 1), e.optString("name", key),
                        optStringOrNull(e, "title"), e.optString("heading", ""), e.optString("summary", ""),
                        e.optString("updated_ct", ""), optStringOrNull(e, "updated_at"), e.optString("kind", "new"), secs));
            }
        } catch (Exception ignored) {
            // An older server (no whats_new) or a bad payload never breaks the lane screen.
        }
        return out;
    }

    /**
     * Keeps entries already shown (even once their report was opened and marked read) until
     * the owner clears them; a newer revision of the same key replaces the older entry.
     * Newest first (updated_at, then key).
     */
    public static List<WhatsNew> mergeWhatsNew(List<WhatsNew> shown, List<WhatsNew> fresh) {
        List<WhatsNew> out = new ArrayList<>(shown == null ? new ArrayList<WhatsNew>() : shown);
        if (fresh != null) {
            for (WhatsNew e : fresh) {
                boolean same = false;
                for (WhatsNew x : out) if (x.key.equals(e.key) && x.revision == e.revision) { same = true; break; }
                if (same) continue;
                for (java.util.Iterator<WhatsNew> it = out.iterator(); it.hasNext(); ) if (it.next().key.equals(e.key)) it.remove();
                out.add(e);
            }
        }
        java.util.Collections.sort(out, (a, b) -> {
            String ua = a.updatedAt == null ? "" : a.updatedAt, ub = b.updatedAt == null ? "" : b.updatedAt;
            int c = ub.compareTo(ua);
            return c != 0 ? c : b.key.compareTo(a.key);
        });
        return out;
    }

    /** Unread day/ reports of a lane, not counting the one on screen (it is marked read on open). */
    public static int unreadOthers(List<ReportRow> rows, ReportRow current) {
        int n = 0;
        if (rows == null) return 0;
        for (ReportRow r : rows) {
            if (r == null || !r.unread || !r.key.startsWith("day/")) continue;
            if (current != null && r.key.equals(current.key)) continue;
            n++;
        }
        return n;
    }

    /** Display text of a line: the row tag already says Added / Removed, so a repeated leading verb is dropped. */
    public static String wnLineText(WnLine l) {
        String t = l == null || l.text == null ? "" : l.text;
        String low = t.toLowerCase(java.util.Locale.US);
        if (l != null && (("added".equals(l.change) && low.startsWith("added ")) || ("removed".equals(l.change) && low.startsWith("removed ")))) {
            t = t.substring(t.indexOf(' ') + 1);
            if (!t.isEmpty()) t = Character.toUpperCase(t.charAt(0)) + t.substring(1);
        }
        return t;
    }

    /** Row for a What's New entry key, or null. */
    public static ReportRow rowForKey(List<ReportRow> rows, String key) {
        if (rows == null || key == null) return null;
        for (ReportRow r : rows) if (r != null && key.equals(r.key)) return r;
        return null;
    }
}
