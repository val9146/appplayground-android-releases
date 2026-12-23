package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * PB-286 v2.6.1 pure-JVM tests for the native United Day/Light Mode ledger model
 * (UnitedModel, a port of web united-model.js): Pay & Flights detection, default /
 * year / archive selection, monthly bars and preview months, KPI integer formatting
 * (total_trips 94, never $94.00), flight search / filters, bid-month grouping and
 * month subtotals. Synthetic values only. Run by build-v2.ps1 / build-v2.sh.
 */
public class UnitedTest {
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

    private static Models.ReportRow row(String key, String type, String date, int rev, JSONObject data) {
        return new Models.ReportRow(key, date, type, rev, date + "T12:00:00.000Z", false, null, null, 0,
                data, null, null, null);
    }

    private static JSONObject flight(String bid, String status, String dates, String pairing, String route,
                                     String credit, Double base, Double add, Double total) throws Exception {
        JSONObject f = new JSONObject();
        f.put("bid_month", bid);
        f.put("status", status);
        f.put("dates", dates);
        f.put("pairing", pairing);
        f.put("position", "03");
        f.put("days", 3);
        f.put("route_or_layover", route);
        f.put("block", "10:10");
        f.put("credit", credit);
        f.put("base_pay", base == null ? JSONObject.NULL : base);
        f.put("add_or_premium_pay", add == null ? JSONObject.NULL : add);
        f.put("total_pay", total == null ? JSONObject.NULL : total);
        f.put("pay_summary", "Credit " + credit + " at base rate");
        return f;
    }

    private static JSONObject month(String month, String bid, int trips, double income, String credit) throws Exception {
        JSONObject m = new JSONObject();
        m.put("month", month);
        m.put("bid_month", bid);
        m.put("total_trips", trips);
        m.put("total_income", income);
        m.put("credit_hours", credit);
        m.put("per_diem", 180.5);
        m.put("status_notes", "Paid in full");
        return m;
    }

    static JSONObject schedule(int year) throws Exception {
        JSONObject x = new JSONObject();
        x.put("title", "United FA Pay & Flights");
        x.put("as_of", "Dec 23, 2026 9:00 AM CT");
        x.put("report_year", year);
        x.put("money_made_so_far", 7090.57);
        x.put("money_made_so_far_hours", "71:20");
        x.put("money_stands_to_make", 2450.75);
        x.put("money_stands_to_make_hours", "62:30");
        x.put("base_rate", 40.53);
        x.put("ytd_" + year + "_income", 55332.51);
        x.put("total_trips", 94);
        x.put("flown_trips", 60);
        x.put("upcoming_trips", 34);
        x.put("january_" + (year + 1) + "_trips", 12);
        x.put("sick_bank_hours", "45:00");
        x.put("flight_rows", 5);
        JSONArray monthly = new JSONArray();
        monthly.put(month("Nov " + year, "Nov " + year, 2, 5270.0, "20:00"));
        monthly.put(month("Dec " + year, "Dec " + year, 2, 7090.57, "21:20"));
        monthly.put(month("Jan " + (year + 1) + " preview", "Jan " + (year + 1), 1, 2450.75, "62:30"));
        x.put("monthly_summary", monthly);
        JSONArray fl = new JSONArray();
        fl.put(flight("Nov " + year, "Flown", "Nov 3 - Nov 5", "A3101", "ORD-RIC-ORD, RIC layover", "10:00", 405.3, 0.0, 405.3));
        fl.put(flight("Nov " + year, "Sick unpaid", "Nov 20 - Nov 21", "A3102", "ORD-SFO-ORD", "10:00", null, null, null));
        fl.put(flight("Dec " + year, "Upcoming", "Dec 27 - Dec 29", "A3201", "ORD-DEN-LAX-ORD, LAX layover", "11:20", 459.34, 25.0, 484.34));
        fl.put(flight("Dec " + year, "Flown", "Nov 30 - Dec 2", "A3202", "ORD-EWR-ORD", "10:00", 405.3, 0.0, 405.3));
        fl.put(flight("Jan " + (year + 1), "Awarded", "Jan 4 - Jan 6", "A3301", "ORD-BOS-ORD, BOS layover", "12:00", 486.36, 0.0, 486.36));
        x.put("flights", fl);
        JSONArray sick = new JSONArray();
        sick.put(new JSONObject().put("date", "Nov 20").put("code", "SK").put("credit", "10:00").put("amount", JSONObject.NULL).put("notes", "Unpaid"));
        x.put("sick_tracking", sick);
        x.put("maximize_money_plan", "Open time first. 1. Pick up Jan 2 turns. 2. Trade into premium trips. 3. Keep sick bank above 40h.");
        return x;
    }

    public static void main(String[] args) throws Exception {
        JSONObject x26 = schedule(2026);
        Models.ReportRow s26 = row("day/2026-12-23/schedule", "schedule", "2026-12-23", 2, x26);
        Models.ReportRow s26old = row("day/2026-12-01/schedule", "schedule", "2026-12-01", 1, schedule(2026));
        Models.ReportRow s25 = row("day/2025-12-20/schedule", "schedule", "2025-12-20", 1, schedule(2025));
        Models.ReportRow pay = row("day/2026-12-22/pay", "pay", "2026-12-22", 1,
                new JSONObject("{\"total_trips\":94,\"total_pay\":1234.5,\"notes\":\"legacy\"}"));
        Models.ReportRow otherSched = row("day/2026-12-24/schedule", "schedule", "2026-12-24", 1,
                new JSONObject("{\"trips\":[{\"a\":1}]}"));
        Models.ReportRow rollup = row("rolling/2026-12/schedule", "schedule", "", 1, schedule(2026));

        // ---- detection -------------------------------------------------------------
        ok("detect.schedule", UnitedModel.isUnitedPay(s26));
        ok("detect.legacyPay", !UnitedModel.isUnitedPay(pay));
        ok("detect.otherShape", !UnitedModel.isUnitedPay(otherSched));
        ok("detect.kpiOnly", UnitedModel.isUnitedPay("schedule",
                new JSONObject("{\"money_made_so_far\":1,\"money_stands_to_make\":2}")));
        ok("detect.kpiString", !UnitedModel.isUnitedPay("schedule",
                new JSONObject("{\"money_made_so_far\":\"1\",\"money_stands_to_make\":2}")));
        ok("detect.arraysOnly", UnitedModel.isUnitedPay("schedule",
                new JSONObject("{\"monthly_summary\":[],\"flights\":[]}")));
        ok("detect.wrongType", !UnitedModel.isUnitedPay("pay", x26));
        ok("detect.null", !UnitedModel.isUnitedPay((Models.ReportRow) null));

        // ---- default / year / archive ------------------------------------------------
        // Server rows are newest first by key; a newer non-ledger schedule must not win.
        List<Models.ReportRow> rows = Arrays.asList(otherSched, s26, pay, s26old, s25, rollup);
        eq("default.newestPay", s26.key, UnitedModel.unitedDefault(rows).key);
        ok("hasLedger", UnitedModel.hasLedger(rows));
        ok("hasLedger.none", !UnitedModel.hasLedger(Arrays.asList(pay, otherSched)));
        eq("default.fallbackFirst", pay.key, UnitedModel.unitedDefault(Arrays.asList(pay, otherSched)).key);
        eq("default.empty", null, UnitedModel.unitedDefault(new ArrayList<Models.ReportRow>()));
        eq("year.2025", s25.key, UnitedModel.unitedForYear(rows, 2025).key);
        eq("year.none", null, UnitedModel.unitedForYear(rows, 2019));
        eq("years", Arrays.asList(2026, 2025), UnitedModel.unitedYears(rows));
        eq("reportYear.data", Integer.valueOf(2025), UnitedModel.reportYear(s25));
        eq("reportYear.date", Integer.valueOf(2026), UnitedModel.reportYear(pay));
        List<UnitedModel.ArchiveEntry> arch = UnitedModel.unitedArchive(rows, s26);
        eq("archive.size(no rolling, no current)", 4, arch.size());
        eq("archive.first", otherSched.key, arch.get(0).row.key);
        eq("archive.pay", pay.key, arch.get(1).row.key);
        eq("archive.last", s25.key, arch.get(3).row.key);
        ok("archive.label.legacy", arch.get(1).label().contains("Pay") && !arch.get(1).label().contains("Pay & Flights"));
        ok("archive.label.ledger", arch.get(2).label().contains("Pay & Flights") && arch.get(2).label().startsWith("2026"));

        // ---- months / bars ---------------------------------------------------------------
        eq("monthIndex", Integer.valueOf(2026 * 12 + 11), UnitedModel.monthIndex("Dec 2026"));
        eq("monthIndex.preview", Integer.valueOf(2027 * 12), UnitedModel.monthIndex("Jan 2027 preview"));
        eq("monthIndex.long", Integer.valueOf(2026 * 12 + 8), UnitedModel.monthIndex("September 2026"));
        eq("monthIndex.bad", null, UnitedModel.monthIndex("soon"));
        eq("shortMonth", "Jan '27", UnitedModel.shortMonth("Jan 2027"));
        List<UnitedModel.Bar> bars = UnitedModel.monthlyBars(x26.optJSONArray("monthly_summary"), 2026);
        eq("bars.size", 3, bars.size());
        eq("bars.short", "Nov", bars.get(0).shortLabel);
        eq("bars.tier.regular", "regular", bars.get(0).tier());
        eq("bars.tier.peak", "peak", bars.get(1).tier());
        ok("bars.preview", bars.get(2).preview);
        eq("bars.tier.preview", "preview", bars.get(2).tier());
        eq("bars.yearTag", "’27", bars.get(2).yearTag);
        eq("bars.trips", Integer.valueOf(2), bars.get(1).trips);
        eq("ticks", Arrays.asList(0.0, 2000.0, 4000.0, 6000.0, 8000.0), UnitedModel.axisTicks(7090.57));
        eq("compactUsd.k", "$7.1k", UnitedModel.compactUsd(7090.57));
        eq("compactUsd.small", "$950", UnitedModel.compactUsd(950.0));
        eq("compactUsd.round", "$2k", UnitedModel.compactUsd(2000.0));

        // ---- KPI cards: integer counts, money as money -----------------------------------
        List<UnitedModel.Kpi> k = UnitedModel.kpis(s26);
        eq("kpi.count", 8, k.size());
        eq("kpi.made.label", "Money made so far (Dec)", k.get(0).label);
        eq("kpi.made.value", "$7,090.57", k.get(0).value);
        ok("kpi.made.sub", k.get(0).sub.startsWith("71:20 cr") && k.get(0).sub.contains("$180.50 per diem"));
        eq("kpi.stand.label", "Stands to make (Jan '27)", k.get(1).label);
        eq("kpi.stand.sub", "62:30 cr · 12 trips", k.get(1).sub);
        eq("kpi.ytd.label", "2026 YTD income", k.get(2).label);
        eq("kpi.ytd.value", "$55,332.51", k.get(2).value);
        eq("kpi.base", "$40.53/hr", k.get(3).value);
        eq("kpi.totalTrips.key", "total_trips", k.get(4).key);
        eq("kpi.totalTrips.value", "94", k.get(4).value);
        ok("kpi.totalTrips.notMoney", !k.get(4).value.contains("$") && !k.get(4).value.contains("."));
        eq("kpi.totalTrips.sub", "60 flown · 34 left", k.get(4).sub);
        eq("kpi.flownUpcoming", "60 / 34", k.get(5).value);
        eq("kpi.january", "January 2027: 12 trips", k.get(5).sub);
        eq("kpi.sick", "45:00", k.get(6).value);
        eq("kpi.sick.sub", "1 sick entry tracked", k.get(6).sub);
        eq("kpi.rows", "5", k.get(7).value);
        eq("count.double94", "94", UnitedModel.count(94.0));
        eq("count.thousands", "1,180", UnitedModel.count(1180));
        eq("count.blank", "—", UnitedModel.count(JSONObject.NULL));
        eq("txt.int", "94", UnitedModel.txt(94));
        eq("txt.blank", "—", UnitedModel.txt("Not available"));
        eq("usd", "$405.30", UnitedModel.usd(405.3));
        eq("usd.null", "—", UnitedModel.usd(JSONObject.NULL));
        eq("hhmm", Integer.valueOf(680), UnitedModel.hhmm("11:20"));
        eq("hhmm.bad", null, UnitedModel.hhmm("11h"));

        // ---- flights: search / filter / group --------------------------------------------
        List<JSONObject> fl = UnitedModel.flights(x26);
        eq("flights.size", 5, fl.size());
        eq("filter.none", 5, UnitedModel.filterFlights(fl, "", "", "").size());
        eq("filter.q.city", 2, UnitedModel.filterFlights(fl, "", "", "lax").size() + UnitedModel.filterFlights(fl, "", "", "ric").size());
        eq("filter.q.pairing", 1, UnitedModel.filterFlights(fl, "", "", "a3201").size());
        eq("filter.q.multi", 1, UnitedModel.filterFlights(fl, "", "", "ORD  BOS layover").size());
        eq("filter.q.money", 1, UnitedModel.filterFlights(fl, "", "", "$484.34").size());
        eq("filter.q.none", 0, UnitedModel.filterFlights(fl, "", "", "zzz").size());
        eq("filter.bid", 2, UnitedModel.filterFlights(fl, "Dec 2026", "", "").size());
        eq("filter.status", 2, UnitedModel.filterFlights(fl, "", "Flown", "").size());
        eq("filter.bid+status", 1, UnitedModel.filterFlights(fl, "Nov 2026", "Flown", "").size());
        eq("bidMonths", Arrays.asList("Nov 2026", "Dec 2026", "Jan 2027"), UnitedModel.bidMonths(fl));
        eq("statusCounts.first", "Flown", UnitedModel.statusCounts(fl).keySet().iterator().next());
        eq("statusCounts.flown", Integer.valueOf(2), UnitedModel.statusCounts(fl).get("Flown"));

        List<UnitedModel.Group> g = UnitedModel.groupFlights(fl);
        eq("group.count", 3, g.size());
        eq("group.newestFirst", "Jan 2027", g.get(0).bid);
        eq("group.second", "Dec 2026", g.get(1).bid);
        eq("group.last", "Nov 2026", g.get(2).bid);
        // Inside a month: newest date first; "Nov 30" (late previous month) in the Dec bid month sorts after Dec 27.
        eq("group.dec.first", "A3201", g.get(1).rows.get(0).optString("pairing"));
        eq("group.dec.prevMonthDate", "A3202", g.get(1).rows.get(1).optString("pairing"));
        eq("group.nov.first", "A3102", g.get(2).rows.get(0).optString("pairing"));
        JSONArray monthly = x26.optJSONArray("monthly_summary");
        eq("monthRow.preview", "Jan 2027 preview", UnitedModel.monthRow(monthly, "Jan 2027").optString("month"));
        ok("previewGroup", UnitedModel.isPreviewGroup(monthly, "Jan 2027"));
        ok("previewGroup.no", !UnitedModel.isPreviewGroup(monthly, "Dec 2026"));
        eq("groupSummary.monthly", "2 trips · 21:20 cr · $7,090.57", UnitedModel.groupSummary(monthly, g.get(1), 2));
        List<UnitedModel.Group> gf = UnitedModel.groupFlights(UnitedModel.filterFlights(fl, "", "Flown", ""));
        eq("groupSummary.filtered", "2 trips · 20:00 cr · $5,270.00 · showing 1",
                UnitedModel.groupSummary(monthly, gf.get(1), 2));
        eq("groupSummary.fallback", "2 trips · 21:20 cr · $889.64",
                UnitedModel.groupSummary(new JSONArray(), g.get(1), 2));
        List<JSONObject> other = new ArrayList<>(fl);
        other.add(new JSONObject("{\"bid_month\":\"\",\"pairing\":\"X1\"}"));
        List<UnitedModel.Group> go = UnitedModel.groupFlights(other);
        eq("group.other.last", "Other", go.get(go.size() - 1).bid);
        eq("cell.money", "$484.34", UnitedModel.cell(fl.get(2), "total_pay"));
        eq("cell.nullMoney", "—", UnitedModel.cell(fl.get(1), "total_pay"));
        eq("cell.days", "3", UnitedModel.cell(fl.get(0), "days"));
        eq("cell.credit", "10:00", UnitedModel.cell(fl.get(0), "credit"));
        eq("tone.sickUnpaid", "bad", UnitedModel.statusTone("Sick unpaid"));
        eq("tone.sick", "warn", UnitedModel.statusTone("Sick pay"));
        eq("tone.flown", "good", UnitedModel.statusTone("Flown"));
        eq("tone.upcoming", "sky", UnitedModel.statusTone("On calendar"));
        eq("tone.vacation", "violet", UnitedModel.statusTone("Vacation pay"));
        eq("tone.other", "plain", UnitedModel.statusTone("Other pay"));
        eq("dateKey.prevMonth", Integer.valueOf((2026 * 12 + 10) * 40 + 30), UnitedModel.dateKey(fl.get(3)));

        // ---- plan ---------------------------------------------------------------------
        List<String> plan = UnitedModel.parsePlan(x26.opt("maximize_money_plan"));
        eq("plan.size", 4, plan.size());
        eq("plan.intro", "Open time first.", plan.get(0));
        eq("plan.item1", "Pick up Jan 2 turns.", plan.get(1));
        eq("plan.item3", "Keep sick bank above 40h.", plan.get(3));
        eq("plan.plain", 1, UnitedModel.parsePlan("Just fly more.").size());

        // ---- generic renderer path for legacy pay keeps working, counts not money ----------
        eq("legacy.total_trips", "94", DisplayText.formatScalar("total_trips", pay.data.opt("total_trips")));
        ok("legacy.flat.noMoneyTrips", DisplayText.of(pay.data).contains("Total trips: 94"));

        System.out.println("UNITED_TESTS_PASSED count=" + passed);
    }
}
