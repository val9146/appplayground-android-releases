package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;

/**
 * Pure Java parser for the Health Summary "sources_checked" field. Items may be
 * plain strings ("Oura") or objects
 * {"source": "...", "status": "...", "notes": "...", "last_checked": "..."}.
 * Produces display-ready, brace-free fields for the native Data Sources drawer.
 */
public final class HealthSources {
    public static final int TONE_UNKNOWN = 0;
    public static final int TONE_OK = 1;
    public static final int TONE_WARN = 2;
    public static final int TONE_BAD = 3;

    private static final String[] BAD = {
            "not connected", "disconnected", "failed", "failure", "error", "missing", "expired",
            "revoked", "unavailable", "denied", "broken", "offline", "down"
    };
    private static final String[] WARN = {
            "partial", "stale", "pending", "unverified", "inactive", "empty", "delayed", "outdated",
            "needs", "waiting", "limited", "warning", "degraded", "paused", "requested", "syncing"
    };
    private static final String[] OK = {
            "ok", "checked", "available", "connected", "active", "synced", "complete", "completed",
            "verified", "up to date", "current", "fresh", "healthy", "live", "success", "good", "done"
    };

    public static final class Source {
        public final String name;
        public final String status;      // may be null
        public final String notes;       // may be null
        public final String lastChecked; // human formatted, may be null
        public final boolean plain;      // true if originally a plain string item

        Source(String name, String status, String notes, String lastChecked, boolean plain) {
            this.name = name;
            this.status = status;
            this.notes = notes;
            this.lastChecked = lastChecked;
            this.plain = plain;
        }

        public int tone() {
            return statusTone(status);
        }

        /** One-line readable summary, e.g. "Oura — Export pending · Full export… · Checked Dec 14, 2026". */
        public String summary() {
            StringBuilder sb = new StringBuilder(name);
            if (status != null) sb.append(" — ").append(status);
            if (notes != null) sb.append(" · ").append(notes);
            if (lastChecked != null) sb.append(" · Checked ").append(lastChecked);
            return sb.toString();
        }
    }

    private HealthSources() {}

    public static List<Source> parse(Object raw) {
        List<Source> out = new ArrayList<>();
        if (raw == null || raw == JSONObject.NULL) return out;
        if (raw instanceof String) {
            String s = ((String) raw).trim();
            if (s.isEmpty()) return out;
            String cleaned = DisplayText.cleanString(s);
            if (s.startsWith("[") || s.startsWith("{")) {
                try {
                    return parse(new org.json.JSONTokener(s).nextValue());
                } catch (Exception ignored) {}
            }
            out.add(new Source(cleaned, null, null, null, true));
            return out;
        }
        if (raw instanceof JSONArray) {
            JSONArray a = (JSONArray) raw;
            for (int i = 0; i < a.length(); i++) {
                Object el = a.opt(i);
                if (el instanceof JSONObject) {
                    Source s = fromObject(null, (JSONObject) el);
                    if (s != null) out.add(s);
                } else if (el instanceof JSONArray) {
                    out.addAll(parse(el));
                } else if (el != null && el != JSONObject.NULL) {
                    String s = DisplayText.formatScalar("source", el);
                    if (!s.isEmpty() && !"—".equals(s)) out.add(new Source(s, null, null, null, true));
                }
            }
            return out;
        }
        if (raw instanceof JSONObject) {
            JSONObject o = (JSONObject) raw;
            if (findName(o) != null) {
                Source s = fromObject(null, o);
                if (s != null) out.add(s);
                return out;
            }
            // Map form: {"Oura": "Stale"} or {"Oura": {"status": "...", ...}}
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = o.opt(k);
                if (v instanceof JSONObject) {
                    Source s = fromObject(k, (JSONObject) v);
                    if (s != null) out.add(s);
                } else if (v != null && v != JSONObject.NULL) {
                    String st = DisplayText.formatScalar("status", v);
                    out.add(new Source(k, "—".equals(st) ? null : st, null, null, false));
                }
            }
            return out;
        }
        String s = DisplayText.formatScalar("source", raw);
        if (!"—".equals(s)) out.add(new Source(s, null, null, null, true));
        return out;
    }

    /** True if every source is a plain string (render as chips, as before). */
    public static boolean allPlain(List<Source> list) {
        for (Source s : list) if (!s.plain) return false;
        return true;
    }

    public static int statusTone(String status) {
        if (status == null) return TONE_UNKNOWN;
        // Whole-word matching on a normalized, space-padded string so that
        // "Not connected" is red (not green) and "Unverified" is amber (not green).
        String t = " " + status.toLowerCase(Locale.US).replaceAll("[^a-z0-9]+", " ").trim() + " ";
        for (String w : BAD) if (t.contains(" " + w + " ")) return TONE_BAD;
        for (String w : WARN) if (t.contains(" " + w + " ")) return TONE_WARN;
        for (String w : OK) if (t.contains(" " + w + " ")) return TONE_OK;
        return TONE_UNKNOWN;
    }

    /** Human formatting for last_checked values (ISO date, ISO timestamp, or already-human text). */
    public static String fmtChecked(Object v) {
        if (v == null || v == JSONObject.NULL) return null;
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            // epoch seconds or millis
            long ms = d > 1e12 ? (long) d : (long) (d * 1000);
            java.text.SimpleDateFormat out = new java.text.SimpleDateFormat("MMM d, yyyy · h:mm a", Locale.US);
            out.setTimeZone(java.util.TimeZone.getTimeZone("America/Chicago"));
            return out.format(new java.util.Date(ms)) + " CT";
        }
        String s = DisplayText.formatScalar("last_checked", v);
        return s == null || s.isEmpty() || "—".equals(s) ? null : s;
    }

    private static String findName(JSONObject o) {
        for (String k : new String[]{"source", "name", "label", "title", "provider", "app"}) {
            Object v = o.opt(k);
            if (v != null && v != JSONObject.NULL && !(v instanceof JSONObject) && !(v instanceof JSONArray)) {
                String s = String.valueOf(v).trim();
                if (!s.isEmpty()) return k;
            }
        }
        return null;
    }

    private static Source fromObject(String fallbackName, JSONObject o) {
        String nameKey = findName(o);
        String name = nameKey != null ? DisplayText.formatScalar(nameKey, o.opt(nameKey)) : fallbackName;
        String status = textOrNull("status", firstOf(o, "status", "state", "result"));
        String notes = textOrNull("notes", firstOf(o, "notes", "note", "detail", "details", "message"));
        String checked = fmtChecked(firstOf(o, "last_checked", "checked_at", "last_check", "updated_at", "last_updated", "as_of"));
        if (name == null || name.isEmpty() || "—".equals(name)) {
            if (status == null && notes == null && checked == null) {
                String any = DisplayText.of(o);
                if (any.isEmpty()) return null;
                return new Source(any, null, null, null, false);
            }
            name = "Unnamed source";
        }
        return new Source(name, status, notes, checked, false);
    }

    private static Object firstOf(JSONObject o, String... keys) {
        for (String k : keys) {
            Object v = o.opt(k);
            if (v != null && v != JSONObject.NULL) {
                if (v instanceof String && ((String) v).trim().isEmpty()) continue;
                return v;
            }
        }
        return null;
    }

    private static String textOrNull(String key, Object v) {
        if (v == null) return null;
        String s = DisplayText.formatScalar(key, v);
        return s.isEmpty() || "—".equals(s) ? null : s;
    }
}
