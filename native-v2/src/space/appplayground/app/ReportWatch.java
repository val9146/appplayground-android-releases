package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

/**
 * PB-279: pure (no Android framework) new-report detection for notifications.
 *
 * Input is GET /api/reports/latest-meta:
 *   { today, generated_at, lanes: { lane: { key, report_type, date, revision, updated_at, title } | null },
 *     unread: {...}, unread_total }
 * State keeps, per lane, the last seen (key, date, revision, updated_at) and the set of
 * lanes with a new report that has not been opened yet (= app-icon badge count).
 * Secret-free: stored in plain app-private SharedPreferences.
 */
public final class ReportWatch {
    private ReportWatch() {}

    public static final class LaneMeta {
        public final String key, reportType, date, updatedAt, title;
        public final int revision;

        public LaneMeta(String key, String reportType, String date, int revision, String updatedAt, String title) {
            this.key = key == null ? "" : key;
            this.reportType = reportType == null ? "" : reportType;
            this.date = date == null ? "" : date;
            this.revision = revision;
            this.updatedAt = updatedAt == null ? "" : updatedAt;
            this.title = title;
        }

        JSONObject toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("key", key);
                o.put("report_type", reportType);
                o.put("date", date);
                o.put("revision", revision);
                o.put("updated_at", updatedAt);
                if (title != null) o.put("title", title);
            } catch (Exception ignored) {}
            return o;
        }

        static LaneMeta fromJson(JSONObject o) {
            if (o == null) return null;
            String t = o.isNull("title") ? null : o.optString("title", null);
            return new LaneMeta(o.optString("key", ""), o.optString("report_type", ""),
                    o.optString("date", ""), o.optInt("revision", 0), o.optString("updated_at", ""), t);
        }
    }

    public static final class State {
        public boolean seeded = false;
        public final Map<String, LaneMeta> seen = new LinkedHashMap<>();
        /** Lanes with a new report not opened yet, in arrival order. */
        public final LinkedHashSet<String> unread = new LinkedHashSet<>();
        /** Latest meta of each unread lane (for notification text). */
        public final Map<String, LaneMeta> unreadMeta = new LinkedHashMap<>();

        public int badgeCount() { return unread.size(); }

        public String toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("v", 1);
                o.put("seeded", seeded);
                JSONObject s = new JSONObject();
                for (Map.Entry<String, LaneMeta> e : seen.entrySet()) s.put(e.getKey(), e.getValue().toJson());
                o.put("seen", s);
                JSONArray u = new JSONArray();
                for (String lane : unread) u.put(lane);
                o.put("unread", u);
                JSONObject um = new JSONObject();
                for (Map.Entry<String, LaneMeta> e : unreadMeta.entrySet()) um.put(e.getKey(), e.getValue().toJson());
                o.put("unread_meta", um);
            } catch (Exception ignored) {}
            return o.toString();
        }

        public static State fromJson(String json) {
            State st = new State();
            if (json == null || json.isEmpty()) return st;
            try {
                JSONObject o = new JSONObject(json);
                st.seeded = o.optBoolean("seeded", false);
                JSONObject s = o.optJSONObject("seen");
                if (s != null) {
                    Iterator<String> it = s.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        LaneMeta m = LaneMeta.fromJson(s.optJSONObject(k));
                        if (m != null) st.seen.put(k, m);
                    }
                }
                JSONArray u = o.optJSONArray("unread");
                if (u != null) for (int i = 0; i < u.length(); i++) {
                    String lane = u.optString(i, "");
                    if (!lane.isEmpty()) st.unread.add(lane);
                }
                JSONObject um = o.optJSONObject("unread_meta");
                if (um != null) {
                    Iterator<String> it = um.keys();
                    while (it.hasNext()) {
                        String k = it.next();
                        LaneMeta m = LaneMeta.fromJson(um.optJSONObject(k));
                        if (m != null && st.unread.contains(k)) st.unreadMeta.put(k, m);
                    }
                }
            } catch (Exception e) {
                return new State();
            }
            return st;
        }
    }

    /** Parses latest-meta into lane -> meta (null value = lane has no report yet). */
    public static Map<String, LaneMeta> parseLatestMeta(String json) throws Exception {
        JSONObject o = new JSONObject(json);
        JSONObject lanes = o.getJSONObject("lanes");
        Map<String, LaneMeta> out = new LinkedHashMap<>();
        Iterator<String> it = lanes.keys();
        while (it.hasNext()) {
            String lane = it.next();
            out.put(lane, lanes.isNull(lane) ? null : LaneMeta.fromJson(lanes.optJSONObject(lane)));
        }
        return out;
    }

    /** True when `now` is a newer report or revision than `seen`. */
    public static boolean isNewer(LaneMeta now, LaneMeta seen) {
        if (now == null) return false;
        if (seen == null) return true;
        int d = now.date.compareTo(seen.date);
        if (d != 0) return d > 0;
        if (now.key.equals(seen.key) && now.revision != seen.revision) return now.revision > seen.revision;
        // Same date: a different report type or a re-submission with a later timestamp.
        return now.updatedAt.compareTo(seen.updatedAt) > 0;
    }

    /**
     * Applies a fresh latest-meta snapshot. First run seeds silently (no flood on
     * install/update). Returns the lanes that just became unread (empty = nothing to notify).
     */
    public static List<String> apply(State st, Map<String, LaneMeta> latest) {
        List<String> fresh = new ArrayList<>();
        if (latest == null) return fresh;
        if (!st.seeded) {
            for (Map.Entry<String, LaneMeta> e : latest.entrySet())
                if (e.getValue() != null) st.seen.put(e.getKey(), e.getValue());
            st.seeded = true;
            return fresh;
        }
        for (Map.Entry<String, LaneMeta> e : latest.entrySet()) {
            String lane = e.getKey();
            LaneMeta now = e.getValue();
            if (now == null) continue;
            if (isNewer(now, st.seen.get(lane))) {
                st.seen.put(lane, now);
                st.unreadMeta.put(lane, now);
                st.unread.add(lane); // a newer revision of an already-unread lane stays one badge
                fresh.add(lane);
            }
        }
        return fresh;
    }

    /** Clears one lane (opened by the owner). Returns true when the badge changed. */
    public static boolean clearLane(State st, String lane) {
        st.unreadMeta.remove(lane);
        return lane != null && st.unread.remove(lane);
    }

    // ---- Notification text (pure, so it is unit tested) ----------------------

    public static String notificationTitle(State st) {
        if (st.unread.size() == 1) return "New report: " + Models.laneTitle(st.unread.iterator().next());
        return st.unread.size() + " new reports";
    }

    public static String notificationText(State st) {
        if (st.unread.size() == 1) {
            String lane = st.unread.iterator().next();
            return describe(st.unreadMeta.get(lane));
        }
        StringBuilder sb = new StringBuilder();
        for (String lane : st.unread) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(Models.laneTitle(lane));
        }
        return sb.toString();
    }

    public static String describe(LaneMeta m) {
        if (m == null) return "Tap to open.";
        String head = m.title != null && !m.title.trim().isEmpty()
                ? m.title.trim()
                : Models.humanLabel(m.reportType);
        String s = head + (m.date.isEmpty() ? "" : " · " + m.date);
        if (m.revision > 1) s += " · revision " + m.revision;
        return s;
    }

    /** Deep link the notification opens: the lane itself, or Reports when several. */
    public static String deepLink(State st) {
        if (st.unread.size() == 1) return "appplayground://open/reports/" + st.unread.iterator().next();
        return "appplayground://open/reports";
    }
}
