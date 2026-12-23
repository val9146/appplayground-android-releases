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
 * lanes with a new report that has not been opened yet.
 *
 * PB-286 v2.6.1: the app-icon badge follows the SERVER unread state
 * (unread_total + per-lane unread map), so reports that were already unread before
 * install / first run show on the icon right away. Opening a lane still clears it
 * locally: the lane's server count at that moment is acknowledged ("ack") and only
 * reports beyond it count again, until the server count drops (read) and reconciles.
 * When the server sends no unread data (older server), the PB-279 lane set is used.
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
        /** PB-286: server unread data known (latest-meta carried unread_total). */
        public boolean serverKnown = false;
        /** PB-286: server unread_total and per-lane unread counts (last snapshot). */
        public int serverTotal = 0;
        public final Map<String, Integer> serverUnread = new LinkedHashMap<>();
        /** PB-286: per lane, the server unread count acknowledged by opening the lane. */
        public final Map<String, Integer> ack = new LinkedHashMap<>();

        /** Unread count of one lane after local "opened" acknowledgements. */
        public int laneBadge(String lane) {
            if (!serverKnown) return unread.contains(lane) ? 1 : 0;
            Integer n = serverUnread.get(lane);
            if (n == null || n <= 0) return 0;
            Integer a = ack.get(lane);
            return Math.max(0, n - (a == null ? 0 : a));
        }

        /** Launcher badge number: server unread reports not yet acknowledged (PB-279 lane count fallback). */
        public int badgeCount() {
            if (!serverKnown) return unread.size();
            if (serverUnread.isEmpty()) return Math.max(0, serverTotal);
            int n = 0;
            for (String lane : serverUnread.keySet()) n += laneBadge(lane);
            return n;
        }

        /** Lanes contributing to the badge: arrival order first, then server order. */
        public List<String> badgeLanes() {
            List<String> out = new ArrayList<>();
            if (!serverKnown) { out.addAll(unread); return out; }
            for (String lane : unread) if (laneBadge(lane) > 0) out.add(lane);
            for (String lane : serverUnread.keySet()) if (!out.contains(lane) && laneBadge(lane) > 0) out.add(lane);
            return out;
        }

        /** Meta for a lane's notification line: the unread meta, else the last seen meta. */
        public LaneMeta metaOf(String lane) {
            LaneMeta m = unreadMeta.get(lane);
            return m != null ? m : seen.get(lane);
        }

        public String toJson() {
            JSONObject o = new JSONObject();
            try {
                o.put("v", 2);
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
                o.put("server_known", serverKnown);
                o.put("server_total", serverTotal);
                JSONObject su = new JSONObject();
                for (Map.Entry<String, Integer> e : serverUnread.entrySet()) su.put(e.getKey(), e.getValue());
                o.put("server_unread", su);
                JSONObject ak = new JSONObject();
                for (Map.Entry<String, Integer> e : ack.entrySet()) ak.put(e.getKey(), e.getValue());
                o.put("ack", ak);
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
                st.serverKnown = o.optBoolean("server_known", false);
                st.serverTotal = Math.max(0, o.optInt("server_total", 0));
                readCounts(o.optJSONObject("server_unread"), st.serverUnread);
                readCounts(o.optJSONObject("ack"), st.ack);
            } catch (Exception e) {
                return new State();
            }
            return st;
        }

        private static void readCounts(JSONObject src, Map<String, Integer> into) {
            if (src == null) return;
            Iterator<String> it = src.keys();
            while (it.hasNext()) {
                String k = it.next();
                into.put(k, Math.max(0, src.optInt(k, 0)));
            }
        }
    }

    /** PB-286: server unread snapshot from latest-meta (or /api/lanes). */
    public static final class Unread {
        public final boolean present;
        public final int total;
        public final Map<String, Integer> lanes;

        public Unread(boolean present, int total, Map<String, Integer> lanes) {
            this.present = present;
            this.total = Math.max(0, total);
            this.lanes = lanes == null ? new LinkedHashMap<String, Integer>() : lanes;
        }
    }

    /** Parses unread_total + unread {lane: count}; present=false when the server sent neither. */
    public static Unread parseUnread(String json) {
        try {
            JSONObject o = new JSONObject(json);
            Map<String, Integer> lanes = new LinkedHashMap<>();
            JSONObject u = o.optJSONObject("unread");
            if (u != null) {
                Iterator<String> it = u.keys();
                while (it.hasNext()) {
                    String k = it.next();
                    lanes.put(k, Math.max(0, u.optInt(k, 0)));
                }
            }
            boolean hasTotal = o.has("unread_total") && !o.isNull("unread_total");
            if (!hasTotal && u == null) return new Unread(false, 0, null);
            int total = 0;
            if (hasTotal) total = o.optInt("unread_total", 0);
            else for (int n : lanes.values()) total += n;
            return new Unread(true, total, lanes);
        } catch (Exception e) {
            return new Unread(false, 0, null);
        }
    }

    /**
     * PB-286: applies the server unread snapshot. Acks shrink when the server count drops
     * (reports read) and are dropped at 0, so a later new report counts again.
     */
    public static void applyUnread(State st, Unread u) {
        if (u == null || !u.present) return;
        st.serverKnown = true;
        st.serverTotal = u.total;
        st.serverUnread.clear();
        st.serverUnread.putAll(u.lanes);
        Iterator<Map.Entry<String, Integer>> it = st.ack.entrySet().iterator();
        while (it.hasNext()) {
            Map.Entry<String, Integer> e = it.next();
            Integer n = st.serverUnread.get(e.getKey());
            if (n == null || n <= 0) it.remove();
            else if (n < e.getValue()) e.setValue(n);
        }
        // Lanes the server reports fully read are no longer "new" locally either.
        Iterator<String> lt = st.unread.iterator();
        while (lt.hasNext()) {
            String lane = lt.next();
            Integer n = st.serverUnread.get(lane);
            if (!st.serverUnread.isEmpty() && (n == null || n <= 0)) {
                lt.remove();
                st.unreadMeta.remove(lane);
            }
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
        if (lane == null) return false;
        int before = st.badgeCount();
        st.unreadMeta.remove(lane);
        boolean removed = st.unread.remove(lane);
        if (st.serverKnown) {
            Integer n = st.serverUnread.get(lane);
            if (n != null && n > 0) st.ack.put(lane, n);
            return removed || st.badgeCount() != before;
        }
        return removed;
    }

    // ---- Notification text (pure, so it is unit tested) ----------------------

    public static String notificationTitle(State st) {
        List<String> lanes = st.badgeLanes();
        int n = st.badgeCount();
        if (!st.serverKnown) {
            if (lanes.size() == 1) return "New report: " + Models.laneTitle(lanes.get(0));
            return lanes.size() + " new reports";
        }
        if (n == 1 && lanes.size() == 1) return "New report: " + Models.laneTitle(lanes.get(0));
        if (lanes.size() == 1) return n + " unread reports: " + Models.laneTitle(lanes.get(0));
        return n + " unread reports";
    }

    public static String notificationText(State st) {
        List<String> lanes = st.badgeLanes();
        if (lanes.size() == 1) return describe(st.metaOf(lanes.get(0)));
        StringBuilder sb = new StringBuilder();
        for (String lane : lanes) {
            if (sb.length() > 0) sb.append(", ");
            sb.append(Models.laneTitle(lane));
            int c = st.laneBadge(lane);
            if (st.serverKnown && c > 1) sb.append(" (").append(c).append(')');
        }
        return sb.toString();
    }

    /** One InboxStyle line per badge lane. */
    public static String laneLine(State st, String lane) {
        int c = st.laneBadge(lane);
        return Models.laneTitle(lane) + (st.serverKnown && c > 1 ? " (" + c + ")" : "") + " — " + describe(st.metaOf(lane));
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
        List<String> lanes = st.badgeLanes();
        if (lanes.size() == 1) return "appplayground://open/reports/" + lanes.get(0);
        return "appplayground://open/reports";
    }
}
