package space.appplayground.app;

import java.util.List;
import java.util.Map;

/**
 * PB-279 pure-JVM tests: report-change detection (seed, new report, new revision,
 * no change), unread badge counts (increment, clear per lane), notification text /
 * deep links, and persistent session handling (7-day expiry, legacy 8 h removal,
 * only 401 clears). Run by build-v2.ps1 next to ParserTest.
 */
public class NotifySessionTest {
    private static int passed = 0;

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(name + " FAILED: expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static void ok(String name, boolean cond) {
        if (!cond) throw new AssertionError(name + " FAILED");
        passed++;
    }

    private static String lane(String key, String type, String date, int rev, String upd, String title) {
        return "{\"key\":\"" + key + "\",\"report_type\":\"" + type + "\",\"date\":\"" + date + "\",\"revision\":" + rev
                + ",\"updated_at\":\"" + upd + "\"" + (title == null ? ",\"title\":null" : ",\"title\":\"" + title + "\"") + "}";
    }

    private static String meta(String stock, String claims, String united) {
        return "{\"today\":\"2026-12-23\",\"generated_at\":\"2026-12-23T12:00:00.000Z\",\"lanes\":{"
                + "\"stock\":" + stock + ",\"claims\":" + claims + ",\"united\":" + united
                + "},\"unread\":{\"stock\":0,\"claims\":0,\"united\":0},\"unread_total\":0}";
    }

    public static void main(String[] args) throws Exception {
        // ---- Report-change detection ------------------------------------------
        String s1 = lane("day/2026-12-22/stock_daily_afternoon", "stock_daily_afternoon", "2026-12-22", 1, "2026-12-22T22:00:00.000Z", null);
        String c1 = lane("day/2026-12-21/losses", "losses", "2026-12-21", 2, "2026-12-21T10:00:00.000Z", "Claims board");
        Map<String, ReportWatch.LaneMeta> m1 = ReportWatch.parseLatestMeta(meta(s1, c1, "null"));
        eq("parse.size", 3, m1.size());
        eq("parse.null lane", null, m1.get("united"));
        eq("parse.stock.rev", 1, m1.get("stock").revision);
        eq("parse.claims.title", "Claims board", m1.get("claims").title);
        eq("parse.stock.title null", null, m1.get("stock").title);

        ReportWatch.State st = new ReportWatch.State();
        List<String> fresh = ReportWatch.apply(st, m1);
        ok("seed.silent", fresh.isEmpty());
        ok("seed.seeded", st.seeded);
        eq("seed.badge", 0, st.badgeCount());
        eq("seed.seen", 2, st.seen.size());

        // No change -> nothing.
        fresh = ReportWatch.apply(st, ReportWatch.parseLatestMeta(meta(s1, c1, "null")));
        ok("nochange.empty", fresh.isEmpty());
        eq("nochange.badge", 0, st.badgeCount());

        // New report (newer date) in stock.
        String s2 = lane("day/2026-12-23/stock_daily_morning", "stock_daily_morning", "2026-12-23", 1, "2026-12-23T14:00:00.000Z", null);
        fresh = ReportWatch.apply(st, ReportWatch.parseLatestMeta(meta(s2, c1, "null")));
        eq("new.fresh", 1, fresh.size());
        eq("new.lane", "stock", fresh.get(0));
        eq("new.badge", 1, st.badgeCount());
        eq("new.title", "New report: StockBot", ReportWatch.notificationTitle(st));
        eq("new.text", "Morning · 2026-12-23", ReportWatch.notificationText(st));
        eq("new.link", "appplayground://open/reports/stock", ReportWatch.deepLink(st));

        // Same report again: no change, badge stays.
        fresh = ReportWatch.apply(st, ReportWatch.parseLatestMeta(meta(s2, c1, "null")));
        ok("repeat.empty", fresh.isEmpty());
        eq("repeat.badge", 1, st.badgeCount());

        // New revision of the same claims report -> claims unread too.
        String c2 = lane("day/2026-12-21/losses", "losses", "2026-12-21", 3, "2026-12-23T15:00:00.000Z", "Claims board");
        fresh = ReportWatch.apply(st, ReportWatch.parseLatestMeta(meta(s2, c2, "null")));
        eq("rev.fresh", 1, fresh.size());
        eq("rev.lane", "claims", fresh.get(0));
        eq("rev.badge", 2, st.badgeCount());
        eq("rev.title", "2 new reports", ReportWatch.notificationTitle(st));
        eq("rev.text", "StockBot, Claims & Payouts", ReportWatch.notificationText(st));
        eq("rev.link", "appplayground://open/reports", ReportWatch.deepLink(st));
        eq("rev.describe", "Claims board · 2026-12-21 · revision 3", ReportWatch.describe(st.unreadMeta.get("claims")));

        // Another revision of an already-unread lane: still one badge for that lane.
        String c3 = lane("day/2026-12-21/losses", "losses", "2026-12-21", 4, "2026-12-23T16:00:00.000Z", "Claims board");
        fresh = ReportWatch.apply(st, ReportWatch.parseLatestMeta(meta(s2, c3, "null")));
        eq("rev2.fresh", 1, fresh.size());
        eq("rev2.badge", 2, st.badgeCount());

        // Older/same data never triggers (server rollback or reordering).
        fresh = ReportWatch.apply(st, ReportWatch.parseLatestMeta(meta(s1, c1, "null")));
        ok("older.empty", fresh.isEmpty());
        ok("isNewer.null", !ReportWatch.isNewer(null, st.seen.get("stock")));
        ok("isNewer.first", ReportWatch.isNewer(m1.get("stock"), null));
        // Same date, different report type submitted later -> new.
        String s3 = lane("day/2026-12-23/stock_daily_afternoon", "stock_daily_afternoon", "2026-12-23", 1, "2026-12-23T22:00:00.000Z", null);
        ok("isNewer.sameDateOtherType", ReportWatch.isNewer(ReportWatch.parseLatestMeta(meta(s3, c3, "null")).get("stock"), st.seen.get("stock")));

        // First report in a lane that had none -> new.
        String u1 = lane("day/2026-12-23/schedule", "schedule", "2026-12-23", 1, "2026-12-23T17:00:00.000Z", null);
        fresh = ReportWatch.apply(st, ReportWatch.parseLatestMeta(meta(s2, c3, u1)));
        eq("firstInLane.lane", "united", fresh.get(0));
        eq("firstInLane.badge", 3, st.badgeCount());

        // ---- Badge clear per lane + persistence --------------------------------
        ok("clear.claims", ReportWatch.clearLane(st, "claims"));
        eq("clear.badge", 2, st.badgeCount());
        ok("clear.again.nochange", !ReportWatch.clearLane(st, "claims"));
        ok("clear.unknown", !ReportWatch.clearLane(st, "nope"));
        String saved = st.toJson();
        ok("json.noCookie", !saved.toLowerCase().contains("cookie"));
        ReportWatch.State back = ReportWatch.State.fromJson(saved);
        ok("json.seeded", back.seeded);
        eq("json.badge", 2, back.badgeCount());
        eq("json.seen.claims.rev", 4, back.seen.get("claims").revision);
        eq("json.order", "stock", back.unread.iterator().next());
        eq("json.meta", "Morning · 2026-12-23", ReportWatch.describe(back.unreadMeta.get("stock")));
        ok("clear.stock", ReportWatch.clearLane(back, "stock"));
        ok("clear.united", ReportWatch.clearLane(back, "united"));
        eq("clear.all.badge", 0, back.badgeCount());
        // Restored state does not re-notify for what it has already seen.
        ok("restored.nochange", ReportWatch.apply(back, ReportWatch.parseLatestMeta(meta(s2, c3, u1))).isEmpty());
        // Corrupt / missing state -> fresh unseeded state (seeds silently again).
        ok("corrupt.unseeded", !ReportWatch.State.fromJson("{not json").seeded);
        ok("missing.unseeded", !ReportWatch.State.fromJson(null).seeded);
        boolean threw = false;
        try { ReportWatch.parseLatestMeta("{\"error\":\"Unauthorized\"}"); } catch (Exception e) { threw = true; }
        ok("parse.error.throws", threw);

        // ---- PB-286: server unread_total drives the icon badge ----------------
        String withUnread = "{\"today\":\"2026-12-23\",\"lanes\":{\"stock\":" + s2 + ",\"claims\":" + c3 + ",\"united\":" + u1
                + "},\"unread\":{\"stock\":2,\"claims\":0,\"united\":3},\"unread_total\":5}";
        ReportWatch.Unread un = ReportWatch.parseUnread(withUnread);
        ok("unread.present", un.present);
        eq("unread.total", 5, un.total);
        eq("unread.lane.united", 3, un.lanes.get("united"));
        ok("unread.absent", !ReportWatch.parseUnread(meta(s1, c1, "null").replace(",\"unread\":{\"stock\":0,\"claims\":0,\"united\":0},\"unread_total\":0", "")).present);
        ok("unread.bad", !ReportWatch.parseUnread("not json").present);
        eq("unread.totalOnly", 4, ReportWatch.parseUnread("{\"lanes\":{},\"unread_total\":4}").total);
        eq("unread.mapOnly.sum", 3, ReportWatch.parseUnread("{\"lanes\":{},\"unread\":{\"a\":1,\"b\":2}}").total);

        // First run / fresh install: reports ALREADY unread on the server show on the badge at once.
        ReportWatch.State fr = new ReportWatch.State();
        ok("first.noAlert", ReportWatch.apply(fr, ReportWatch.parseLatestMeta(withUnread)).isEmpty());
        eq("first.beforeServer.badge", 0, fr.badgeCount());
        ReportWatch.applyUnread(fr, un);
        eq("first.badge.serverTotal", 5, fr.badgeCount());
        eq("first.lanes", 2, fr.badgeLanes().size());
        eq("first.title", "5 unread reports", ReportWatch.notificationTitle(fr));
        ok("first.text", ReportWatch.notificationText(fr).contains("StockBot (2)"));
        eq("first.link", "appplayground://open/reports", ReportWatch.deepLink(fr));

        // Opening a lane acknowledges its unread reports (existing clear-on-open behaviour).
        ok("ack.clear.united", ReportWatch.clearLane(fr, "united"));
        eq("ack.badge", 2, fr.badgeCount());
        eq("ack.title", "2 unread reports: StockBot", ReportWatch.notificationTitle(fr));
        eq("ack.link", "appplayground://open/reports/stock", ReportWatch.deepLink(fr));
        // Same server snapshot again: the ack holds.
        ReportWatch.applyUnread(fr, un);
        eq("ack.hold", 2, fr.badgeCount());
        // A new united report arrives (server 3 -> 4): only the new one counts.
        ReportWatch.applyUnread(fr, ReportWatch.parseUnread("{\"lanes\":{},\"unread\":{\"stock\":2,\"claims\":0,\"united\":4},\"unread_total\":6}"));
        eq("ack.newReport", 3, fr.badgeCount());
        eq("ack.newReport.lane", 1, fr.laneBadge("united"));
        // Owner reads on the server (united 4 -> 1): ack shrinks to 1, nothing extra counted.
        ReportWatch.applyUnread(fr, ReportWatch.parseUnread("{\"lanes\":{},\"unread\":{\"stock\":1,\"claims\":0,\"united\":1},\"unread_total\":2}"));
        eq("reconcile.read", 1, fr.badgeCount());
        eq("reconcile.title", "New report: StockBot", ReportWatch.notificationTitle(fr));
        // Persistence keeps server counts and acks.
        ReportWatch.State fr2 = ReportWatch.State.fromJson(fr.toJson());
        ok("json.serverKnown", fr2.serverKnown);
        eq("json.server.badge", 1, fr2.badgeCount());
        eq("json.ack.united", 1, fr2.ack.get("united"));
        // Everything read: badge clears to 0 (the notification is cancelled at 0).
        ReportWatch.applyUnread(fr2, ReportWatch.parseUnread("{\"lanes\":{},\"unread\":{\"stock\":0,\"claims\":0,\"united\":0},\"unread_total\":0}"));
        eq("clear.zero.badge", 0, fr2.badgeCount());
        ok("clear.zero.lanes", fr2.badgeLanes().isEmpty());
        ok("clear.zero.ackDropped", fr2.ack.isEmpty());
        // After everything was read, a new united report counts again (ack was dropped at 0).
        ReportWatch.applyUnread(fr2, ReportWatch.parseUnread("{\"lanes\":{},\"unread\":{\"united\":1},\"unread_total\":1}"));
        eq("afterZero.new", 1, fr2.badgeCount());
        eq("afterZero.title", "New report: United", ReportWatch.notificationTitle(fr2));
        // A fresh lane the server already counts as read does not stay on the badge.
        ReportWatch.State rd = new ReportWatch.State();
        ReportWatch.apply(rd, m1);
        ok("readElsewhere.fresh", !ReportWatch.apply(rd, ReportWatch.parseLatestMeta(meta(s2, c1, "null"))).isEmpty());
        ReportWatch.applyUnread(rd, ReportWatch.parseUnread("{\"lanes\":{},\"unread\":{\"stock\":0,\"claims\":0},\"unread_total\":0}"));
        eq("readElsewhere.badge", 0, rd.badgeCount());
        ok("readElsewhere.localCleared", rd.unread.isEmpty());
        // unread_total without a per-lane map is used as-is.
        ReportWatch.State tot = new ReportWatch.State();
        ReportWatch.applyUnread(tot, ReportWatch.parseUnread("{\"lanes\":{},\"unread_total\":7}"));
        eq("totalOnly.badge", 7, tot.badgeCount());
        // Old server (no unread data): PB-279 lane-count fallback stays.
        ReportWatch.State legacyS = new ReportWatch.State();
        ReportWatch.applyUnread(legacyS, ReportWatch.parseUnread("{\"lanes\":{}}"));
        ok("legacy.notServer", !legacyS.serverKnown);

        long now = 1_800_000_000_000L;
        long day = 24L * 3600L * 1000L;
        eq("policy.7d", 7L * day, SessionPolicy.TRUSTED_MS);
        // Legacy v2.4.0 behaviour: discarded after 8 h. Now kept.
        ok("legacy8h.removed", !SessionPolicy.isExpired(now + SessionPolicy.LEGACY_LOCAL_MS + 60000L, now, 0L));
        ok("legacy.1day.kept", !SessionPolicy.isExpired(now + day, now, 0L));
        // Fallback: 7 days from save when the server reported no expiry.
        eq("fallback.expiry", now + 7L * day, SessionPolicy.effectiveExpiry(now, 0L));
        ok("fallback.6d23h", !SessionPolicy.isExpired(now + 7L * day - 1L, now, 0L));
        ok("fallback.7d", SessionPolicy.isExpired(now + 7L * day, now, 0L));
        // Server expiry wins.
        long serverExp = SessionPolicy.parseIso("2027-01-15T10:30:00.000Z");
        eq("iso.parse", 1800009000000L, serverExp);
        eq("iso.bad", 0L, SessionPolicy.parseIso("not a date"));
        eq("iso.null", 0L, SessionPolicy.parseIso(null));
        ok("server.before", !SessionPolicy.isExpired(serverExp - 1L, now, serverExp));
        ok("server.after", SessionPolicy.isExpired(serverExp, now, serverExp));
        eq("unknown.expiry", 0L, SessionPolicy.effectiveExpiry(0L, 0L));
        ok("unknown.notExpired", !SessionPolicy.isExpired(now, 0L, 0L));
        // Only a real 401 clears the stored cookie.
        ok("clear.401", SessionPolicy.shouldClearOn(401));
        ok("keep.500", !SessionPolicy.shouldClearOn(500));
        ok("keep.502", !SessionPolicy.shouldClearOn(502));
        ok("keep.503", !SessionPolicy.shouldClearOn(503));
        ok("keep.403", !SessionPolicy.shouldClearOn(403));
        ok("keep.network", !SessionPolicy.shouldClearOn(0));
        // Device id + label.
        String id = SessionPolicy.newDeviceId();
        ok("device.valid", SessionPolicy.isValidDeviceId(id));
        ok("device.random", !id.equals(SessionPolicy.newDeviceId()));
        ok("device.short", !SessionPolicy.isValidDeviceId("abc"));
        ok("device.chars", !SessionPolicy.isValidDeviceId("abcdefghijklmnop!"));
        ok("device.null", !SessionPolicy.isValidDeviceId(null));
        eq("label.samsung", "samsung SM-F9660", SessionPolicy.deviceLabel("samsung", "SM-F9660"));
        eq("label.dup", "Google Pixel 9", SessionPolicy.deviceLabel("Google", "Google Pixel 9"));
        eq("label.empty", "Android phone", SessionPolicy.deviceLabel(null, null));
        eq("label.ctrl", "acme X1", SessionPolicy.deviceLabel("acme\n", "X1<"));
        ok("label.max80", SessionPolicy.deviceLabel("m", new String(new char[200]).replace('\0', 'x')).length() == 80);

        // ---- /api/settings trusted fields ---------------------------------------
        Models.SettingsInfo si = Models.parseSettings("{\"password\":{\"enabled\":true},\"passkey\":{\"enrolled\":false},"
                + "\"session\":{\"method\":\"password\",\"restricted\":false,\"trusted\":true,\"expires_at\":\"2027-01-15T10:30:00.000Z\"},"
                + "\"trusted_devices\":[{\"device_id\":\"abcd1234…\",\"label\":\"samsung SM-F9660\",\"last_seen\":\"2026-12-23T12:00:00.000Z\","
                + "\"expires_at\":\"2026-12-30T12:00:00.000Z\",\"current\":true}]}");
        ok("settings.trusted", si.sessionTrusted);
        eq("settings.expires", 1800009000000L, si.sessionExpiresAt);
        eq("settings.devices", 1, si.trustedDevices.size());
        eq("settings.device.label", "samsung SM-F9660", si.trustedDevices.get(0).label);
        ok("settings.device.current", si.trustedDevices.get(0).current);
        Models.SettingsInfo legacy = Models.parseSettings("{\"password\":{\"enabled\":true},\"session\":{\"method\":\"password\"}}");
        ok("settings.legacy.untrusted", !legacy.sessionTrusted);
        eq("settings.legacy.devices", 0, legacy.trustedDevices.size());

        System.out.println("NOTIFY_SESSION_TESTS_PASSED count=" + passed);
    }
}
