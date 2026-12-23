package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * PB-281 v2.6.0 pure-JVM tests for Travel Reports: lane registration, trip /
 * brief parsing, archive keying (date + trip_id), CT conversion, month calendar
 * model (spans, flights, hotels, conflicts, VAC blocks, deadlines), risk flag
 * ordering, attachment link filtering and wiring checks. Run by build-v2.ps1.
 */
public class TravelTest {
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

    private static Models.ReportRow row(String key, String type, String date, String updated, String json) throws Exception {
        return new Models.ReportRow(key, date, type, 1, updated, false, null, null, 0,
                new JSONObject(json), null, null, null);
    }

    static final String BRIEF = "{\"trip_id\":\"A3074\",\"pairing_code\":\"A3074\",\"title\":\"A3074 ORD-RIC-ORD\",\"trip_type\":\"crew_pairing\","
            + "\"status\":\"upcoming\",\"start_date\":\"2026-12-28\",\"end_date\":\"2026-12-29\",\"home_tz\":\"America/Chicago\","
            + "\"report_time\":\"2026-12-28T05:45\",\"report_tz\":\"America/Chicago\","
            + "\"risk_flags\":[{\"severity\":\"medium\",\"category\":\"connection\",\"title\":\"Tight connection at ORD\"},"
            + "{\"severity\":\"info\",\"category\":\"weather\",\"title\":\"Cold\"}],"
            + "\"days\":[{\"date\":\"2026-12-28\",\"items\":["
            + "{\"type\":\"flight\",\"flight_number\":\"UA1234\",\"origin\":\"ORD\",\"dest\":\"RIC\",\"dep_local\":\"2026-12-28T06:45\",\"dep_tz\":\"America/Chicago\","
            + "\"arr_local\":\"2026-12-28T09:55\",\"arr_tz\":\"America/New_York\",\"connection_minutes\":38,\"confirmation_code\":\"ABC123\"},"
            + "{\"type\":\"ground_transport\",\"mode\":\"crew_limo\",\"provider_or_code\":\"654 LIMO-RIC\",\"pickup_local\":\"2026-12-28T10:20\",\"pickup_tz\":\"America/New_York\"},"
            + "{\"type\":\"hotel_layover\",\"city\":\"Richmond\",\"hotel_name\":\"Crew Hotel\",\"address\":\"123 Main Street\",\"check_in\":\"2026-12-28T10:45\","
            + "\"check_out\":\"2026-12-29T08:40\",\"tz\":\"America/New_York\",\"rate_type\":\"crew_layover\",\"confirmation_code\":\"84567321\"}]},"
            + "{\"date\":\"2026-12-29\",\"items\":[{\"type\":\"lounge\",\"airport\":\"RIC\",\"lounge_name\":\"Club RIC\",\"status\":\"gap\"},"
            + "{\"type\":\"flight\",\"flight_number\":\"UA2201\",\"origin\":\"RIC\",\"dest\":\"ORD\",\"dep_local\":\"2026-12-29T11:05\",\"dep_tz\":\"America/New_York\","
            + "\"arr_local\":\"2026-12-29T12:40\",\"arr_tz\":\"America/Chicago\",\"is_deadhead\":true}]}],"
            + "\"calendar_conflicts\":[{\"date\":\"2026-12-29\",\"time_ct\":\"15:15\",\"event_title\":\"School pickup\",\"conflict_type\":\"school_pickup\",\"overlaps_trip\":false}],"
            + "\"perks\":[{\"program\":\"Marriott employee rate\",\"status\":\"expiring\",\"expires_on\":\"2026-12-31\"}],"
            + "\"attachments\":[{\"id\":\"att_AAAAAAAAAAAAAAAAAAAAAA\",\"filename\":\"pairing.pdf\",\"label\":\"Pairing\",\"mime_type\":\"application/pdf\",\"size\":2048,"
            + "\"url\":\"/api/reports/travel/attachments/att_AAAAAAAAAAAAAAAAAAAAAA\"},{\"id\":\"x\",\"filename\":\"evil\",\"url\":\"https://elsewhere.example/x\"}]}";

    static final String OVERVIEW = "{\"title\":\"Travel overview\",\"trips\":["
            + "{\"trip_id\":\"A3074\",\"title\":\"Old title\",\"trip_type\":\"crew_pairing\",\"status\":\"upcoming\",\"start_date\":\"2026-12-28\",\"end_date\":\"2026-12-29\"},"
            + "{\"trip_id\":\"FAM-JAN\",\"title\":\"Family pass travel to Denver\",\"trip_type\":\"family_pass_travel\",\"status\":\"upcoming\",\"start_date\":\"2027-01-08\",\"end_date\":\"2027-01-11\"},"
            + "{\"trip_id\":\"DONE1\",\"title\":\"Past\",\"trip_type\":\"personal\",\"status\":\"completed\",\"start_date\":\"2026-12-01\",\"end_date\":\"2026-12-02\"}],"
            + "\"risk_flags\":[{\"severity\":\"high\",\"category\":\"calendar_conflict\",\"title\":\"Hard-off overlaps A3074\",\"trip_id\":\"A3074\"}],"
            + "\"calendar_conflicts\":[{\"date\":\"2026-12-30\",\"end_date\":\"2027-01-02\",\"event_title\":\"VAC block\",\"conflict_type\":\"vac_block\"}],"
            + "\"deadlines\":[{\"date\":\"2027-01-05\",\"title\":\"Free cancel Denver hotel\",\"kind\":\"free_cancel\",\"trip_id\":\"FAM-JAN\"}],"
            + "\"calendar_items\":[{\"date\":\"2026-12-31\",\"kind\":\"other\",\"title\":\"Bid window closes\",\"time_local\":\"12:00\",\"tz\":\"America/Chicago\"}]}";

    public static void main(String[] args) throws Exception {
        // ---- lane registration -------------------------------------------------
        eq("lane.title", "Travel Reports", Models.laneTitle("travel"));
        eq("lane.short", "Travel", Models.laneShortTitle("travel"));
        eq("lane.subtitle", "Travel Bot", Models.laneSubtitle("travel"));
        List<String> server = Arrays.asList("stock", "returns", "cards", "health", "united", "claims", "privacy", "usage", "settlements", "travel");
        List<String> ordered = Models.orderLanes(server);
        eq("lanes.count", 10, ordered.size());
        eq("lanes.travel.last", "travel", ordered.get(ordered.size() - 1));
        ok("lanes.existing.kept", ordered.containsAll(Arrays.asList("stock", "returns", "cards", "health", "united", "claims", "settlements", "privacy", "usage")));
        eq("lanes.noTravelWhenAbsent", false, Models.orderLanes(server.subList(0, 9)).contains("travel"));
        eq("lane.otherTitles", "Class Action Settlements", Models.laneTitle("settlements"));

        // ---- time zones / CT ------------------------------------------------------
        eq("ct.ny", "2026-12-28 08:55", String.join(" ", TravelModel.toCT("2026-12-28T09:55", "America/New_York", "")));
        eq("ct.la.dst", "2026-07-01 11:00", String.join(" ", TravelModel.toCT("2026-07-01T09:00", "America/Los_Angeles", "")));
        eq("ct.offset", "2026-12-29 01:30", String.join(" ", TravelModel.toCT("2026-12-28T23:30-08:00", "ignored", "")));
        eq("ct.hhmm", "2026-12-28 05:45", String.join(" ", TravelModel.toCT("06:45", "America/New_York", "2026-12-28")));
        eq("ct.badzone", null, TravelModel.toCT("2026-12-28T09:55", "Nope/Zone", ""));
        eq("ct.garbage", null, TravelModel.toCT("6:45am", "America/Chicago", "2026-12-28"));
        eq("local.parts", "2026-12-28 06:45", String.join(" ", TravelModel.localParts("2026-12-28T06:45", "")));
        eq("local.hm", "2026-12-28 06:45", String.join(" ", TravelModel.localParts("06:45", "2026-12-28")));
        eq("zone.short.est", "EST", TravelModel.zoneShort("America/New_York", "2026-12-28"));
        eq("month.shift", "2027-01", TravelModel.shiftMonth("2026-12", 1));
        eq("month.shift.back", "2025-12", TravelModel.shiftMonth("2026-01", -1));
        eq("month.days", 31, TravelModel.monthDays("2026-12").size());
        eq("month.firstWeekday", 2, TravelModel.firstWeekday("2026-12")); // Dec 1 2026 is a Tuesday

        // ---- rows / archive ----------------------------------------------------------
        List<Models.ReportRow> rows = new ArrayList<>();
        rows.add(row("day/2026-12-20/travel_overview", "travel_overview", "2026-12-20", "2026-12-20T13:00:00Z", OVERVIEW));
        rows.add(row("day/2026-12-20/trip_brief/A3074", "trip_brief", "2026-12-20", "2026-12-20T13:00:00Z", BRIEF));
        rows.add(row("day/2026-12-19/trip_brief/A3074", "trip_brief", "2026-12-19", "2026-12-19T13:00:00Z",
                BRIEF.replace("A3074 ORD-RIC-ORD", "Older brief")));
        rows.add(row("day/2026-12-20/trip_brief/A3110", "trip_brief", "2026-12-20", "2026-12-20T14:00:00Z",
                "{\"trip_id\":\"A3110\",\"title\":\"A3110\",\"trip_type\":\"crew_pairing\",\"status\":\"changed\",\"start_date\":\"2027-01-02\",\"end_date\":\"2027-01-03\",\"risk_flags\":[],\"days\":[]}"));
        rows.add(row("day/2026-12-15/travel_overview", "travel_overview", "2026-12-15", "2026-12-15T13:00:00Z", "{\"trips\":[],\"risk_flags\":[]}"));
        eq("overview.latest", "day/2026-12-20/travel_overview", TravelModel.latestOverview(rows).key);
        ok("isBrief", TravelModel.isBrief(rows.get(1)) && !TravelModel.isBrief(rows.get(0)));
        eq("keyTrip", "A3074", TravelModel.keyTrip("day/2026-12-20/trip_brief/A3074"));
        eq("keyTrip.none", "", TravelModel.keyTrip("day/2026-12-20/travel_overview"));
        Map<String, Models.ReportRow> latest = TravelModel.latestBriefs(rows);
        eq("briefs.latest.count", 2, latest.size());
        eq("briefs.latest.A3074", "day/2026-12-20/trip_brief/A3074", latest.get("A3074").key);
        List<Models.ReportRow> arch = TravelModel.archive(rows);
        eq("archive.count", 3, arch.size());
        eq("archive.order0", "day/2026-12-20/trip_brief/A3074", arch.get(0).key);
        eq("archive.order1", "day/2026-12-20/trip_brief/A3110", arch.get(1).key);
        eq("archive.order2", "day/2026-12-19/trip_brief/A3074", arch.get(2).key);
        List<TravelModel.Trip> trips = TravelModel.trips(rows);
        eq("trips.count", 4, trips.size());
        TravelModel.Trip a3074 = null;
        for (TravelModel.Trip t : trips) if ("A3074".equals(t.tripId)) a3074 = t;
        ok("trips.brief.wins", a3074 != null && "A3074 ORD-RIC-ORD".equals(a3074.title()) && a3074.brief != null);
        eq("trips.high", 0, TravelModel.highRisks(a3074.data));
        eq("trips.sorted.first", "DONE1", trips.get(0).tripId);

        // ---- calendar ------------------------------------------------------------------
        TravelModel.Calendar dec = TravelModel.buildCalendar(rows, "2026-12");
        eq("cal.days", 31, dec.days.size());
        List<String> spanIds = new ArrayList<>();
        for (TravelModel.Span s : dec.spans) spanIds.add(s.tripId);
        eq("cal.spans", Arrays.asList("DONE1", "A3074"), spanIds);
        eq("cal.span.color.crew", 0xFF257DE0, TravelModel.tripColor("crew_pairing"));
        List<String> k28 = new ArrayList<>();
        for (TravelModel.Event e : dec.on("2026-12-28")) k28.add(e.kind);
        eq("cal.28.kinds", Arrays.asList("report", "flight", "ground", "hotel"), k28);
        TravelModel.Event f = dec.on("2026-12-28").get(1);
        eq("cal.flight.title", "UA1234 ORD→RIC", f.title);
        ok("cal.flight.tight", f.tight && f.risk);
        eq("cal.flight.arrct", "08:55", f.arrCt[1]);
        eq("cal.flight.conf", "ABC123", f.confirmation);
        eq("cal.ground.ct", "09:20", dec.on("2026-12-28").get(2).ct[1]);
        eq("cal.hotel.checkin", "check_in", dec.on("2026-12-28").get(3).role);
        boolean checkout = false, deadhead = false, conflict = false, lounge = false;
        for (TravelModel.Event e : dec.on("2026-12-29")) {
            if ("hotel".equals(e.kind) && "check_out".equals(e.role)) checkout = true;
            if ("flight".equals(e.kind) && e.deadhead) deadhead = true;
            if ("conflict".equals(e.kind) && "school_pickup".equals(e.conflictType)) conflict = true;
            if ("lounge".equals(e.kind) && e.risk) lounge = true;
        }
        ok("cal.29.checkout", checkout);
        ok("cal.29.deadhead", deadhead);
        ok("cal.29.conflict", conflict);
        ok("cal.29.loungeGap", lounge);
        boolean vac30 = false, vac31 = false, perk31 = false, item31 = false;
        for (TravelModel.Event e : dec.on("2026-12-30")) if ("vac".equals(e.kind)) vac30 = true;
        for (TravelModel.Event e : dec.on("2026-12-31")) {
            if ("vac".equals(e.kind)) vac31 = true;
            if ("deadline".equals(e.kind) && "perk_expiry".equals(e.deadlineType)) perk31 = true;
            if ("other".equals(e.kind) && "Bid window closes".equals(e.title)) item31 = true;
        }
        ok("cal.vac.30", vac30);
        ok("cal.vac.31", vac31);
        ok("cal.perk.31", perk31);
        ok("cal.item.31", item31);
        TravelModel.Calendar jan = TravelModel.buildCalendar(rows, "2027-01");
        boolean vac2 = false, cancel5 = false;
        for (TravelModel.Event e : jan.on("2027-01-02")) if ("vac".equals(e.kind)) vac2 = true;
        for (TravelModel.Event e : jan.on("2027-01-05")) if ("deadline".equals(e.kind) && "free_cancel".equals(e.deadlineType)) cancel5 = true;
        ok("cal.jan.vac", vac2);
        ok("cal.jan.cancel", cancel5);
        eq("cal.jan.spans", 2, jan.spans.size());
        eq("cal.spansOn", 1, dec.spansOn("2026-12-28").size());
        eq("cal.empty", 0, dec.on("2026-12-10").size());

        // ---- risk / attachments -------------------------------------------------------
        List<JSONObject> flags = TravelModel.riskFlags(rows);
        eq("risk.first.high", "high", flags.get(0).optString("severity"));
        eq("risk.count", 2, flags.size()); // overview high + brief medium (info dropped)
        eq("risk.trip", "A3074", flags.get(1).optString("trip_id"));
        List<TravelModel.Attachment> att = TravelModel.attachments(new JSONObject(BRIEF));
        eq("att.filtered", 1, att.size());
        eq("att.name", "pairing.pdf", att.get(0).filename);
        eq("att.size", "2 KB", TravelModel.size(att.get(0).size));
        eq("att.size.mb", "4.0 MB", TravelModel.size(4L * 1024 * 1024));

        // ---- wiring / no regressions -------------------------------------------------
        String ma = read("src/space/appplayground/app/MainActivity.java"),
                ts = read("src/space/appplayground/app/TravelScreen.java"),
                api = read("src/space/appplayground/app/ApiClient.java"),
                ui = read("src/space/appplayground/app/UiKit.java");
        ok("wire.render", ma.contains("renderTravel(page, rows, wide)") && ma.contains("TravelScreen.render("));
        ok("wire.download", ma.contains("api.downloadTravelAttachment(") && ma.contains("ActivityNotFoundException"));
        ok("wire.back", ma.contains("TravelModel.isBrief(selectedRow)"));
        ok("wire.icon", ui.contains("R.drawable.ic_w_travel") && new java.io.File("res/drawable/ic_w_travel.xml").exists());
        ok("api.path.guard", api.contains("^/api/reports/travel/attachments/att_[A-Za-z0-9_-]{22}$"));
        ok("api.cookie", api.contains("Models.COOKIE_NAME + \"=\" + cookie"));
        ok("screen.tabs", ts.contains("\"Overview & Calendar\"") && ts.contains("\"Trip Briefs Archive\""));
        ok("screen.noWebView", !ts.contains("android.webkit") && !ma.contains("android.webkit.WebView"));
        ok("settlements.still.wired", ma.contains("ReportRenderers.renderSettlements("));
        ok("biometric.still.wired", ma.contains("PB-279 v2.5.1: biometric prompt"));
        System.out.println("TRAVEL_TESTS_PASSED count=" + passed);
    }

    private static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(new java.io.File(p).toPath()), "UTF-8");
    }
}
