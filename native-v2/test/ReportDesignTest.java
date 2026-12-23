package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

/**
 * PB-289 v2.6.2 pure-JVM tests for the native report design system model
 * (ReportDesign, a port of the web rp* helpers): count / money / percent / date
 * formatting, status tones, column inference, search / filter / sort, and the KPI
 * values of every redesigned lane (returns, cards, health, claims, privacy, usage,
 * settlements, travel, generic, archive). Fixtures follow the live payload shapes
 * with synthetic values only. Run by build-v2.ps1 / build-v2.sh.
 */
public class ReportDesignTest {
    private static int passed = 0;
    private static final List<String> failures = new ArrayList<>();

    private static void fail(String msg) {
        failures.add(msg);
        System.out.println(msg);
    }

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            fail(name + " FAILED: expected=" + expected + " actual=" + actual);
            return;
        }
        passed++;
    }

    private static void ok(String name, boolean cond) {
        if (!cond) { fail(name + " FAILED"); return; }
        passed++;
    }

    private static Models.ReportRow row(String key, String type, String date, int rev, JSONObject data) {
        return new Models.ReportRow(key, date, type, rev, date + "T12:00:00.000Z", false, null, null, 0,
                data, null, null, null);
    }

    private static JSONObject o(Object... kv) throws Exception {
        JSONObject j = new JSONObject();
        for (int i = 0; i + 1 < kv.length; i += 2) j.put((String) kv[i], kv[i + 1] == null ? JSONObject.NULL : kv[i + 1]);
        return j;
    }

    private static JSONArray a(Object... v) {
        JSONArray j = new JSONArray();
        for (Object x : v) j.put(x);
        return j;
    }

    private static String val(List<ReportDesign.Kpi> k, String key) {
        ReportDesign.Kpi x = ReportDesign.find(k, key);
        if (x == null) throw new AssertionError("missing KPI " + key + " in " + k);
        return x.value;
    }

    private static String sub(List<ReportDesign.Kpi> k, String key) { return ReportDesign.find(k, key).sub; }

    private static boolean noDollar(List<ReportDesign.Kpi> k, String... keys) {
        for (String key : keys) if (val(k, key).contains("$")) return false;
        return true;
    }

    public static void main(String[] args) throws Exception {
        formatting();
        tones();
        columnsAndTable();
        returns();
        cards();
        health();
        claims();
        privacy();
        usage();
        settlements();
        travel();
        genericAndArchive();
        if (!failures.isEmpty()) {
            throw new AssertionError(failures.size() + " report design check(s) failed; first: " + failures.get(0));
        }
        System.out.println("REPORT_DESIGN_TESTS_PASSED count=" + passed);
    }

    // ---- formatting ---------------------------------------------------------------

    static void formatting() {
        eq("count.int", "94", ReportDesign.count(94));
        eq("count.thousands", "2,821", ReportDesign.count(2821));
        eq("count.double.int", "149", ReportDesign.count(149.0));
        eq("count.frac", "12.35", ReportDesign.count(12.345));
        eq("count.numstr", "1,234", ReportDesign.count("1234"));
        eq("count.blank", "—", ReportDesign.count(null));
        eq("count.emptystr", "—", ReportDesign.count("  "));
        eq("count.text", "n/a", ReportDesign.count("n/a"));
        ok("count.never.dollar", !ReportDesign.count(1500).contains("$"));
        eq("money.num", "$1,234.56", ReportDesign.money(1234.56));
        eq("money.int", "$40.00", ReportDesign.money(40));
        eq("money.str", "$1,234.50", ReportDesign.money("$1,234.5"));
        eq("money.neg", "-$5.00", ReportDesign.money("-$5"));
        eq("money.blank", "—", ReportDesign.money(JSONObject.NULL));
        eq("money.text", "pending", ReportDesign.money("pending"));
        eq("pct.num", "12.3%", ReportDesign.pct(12.34));
        eq("pct.int", "40%", ReportDesign.pct(40));
        eq("pct.str", "7.5%", ReportDesign.pct("7.5"));
        eq("pct.label", "about 5%", ReportDesign.pct("about 5%"));
        eq("pct.blank", "—", ReportDesign.pct(null));
        eq("pct.dec0", "13%", ReportDesign.pct(12.6, 0));
        eq("date.day", "Dec 18, 2026", ReportDesign.date("2026-12-18"));
        eq("date.blank", "—", ReportDesign.date(""));
        eq("date.text", "next week", ReportDesign.date("next week"));
        ok("date.stamp", ReportDesign.date("2026-12-18T15:05:00Z").startsWith("Dec 18"));
        // field-name driven (web rpAuto): counts first, then %, then money
        eq("auto.count.key", "45", ReportDesign.auto(45, "total_sites_tracked"));
        eq("auto.blocked_count", "7", ReportDesign.auto(7, "blocked_count"));
        eq("auto.pct.key", "12.5%", ReportDesign.auto(12.5, "bot_pct"));
        eq("auto.share", "30%", ReportDesign.auto(30, "share"));
        eq("auto.money.key", "$99.00", ReportDesign.auto(99, "amount_paid"));
        eq("auto.paid_total", "$1,500.00", ReportDesign.auto(1500, "paid_total"));
        eq("auto.steps.not.money", "8,432", ReportDesign.auto(8432, "steps"));
        eq("auto.plain.number", "3", ReportDesign.auto(3, "whatever"));
        eq("auto.bool", "Yes", ReportDesign.auto(true, "x"));
        eq("auto.date", "Dec 1, 2026", ReportDesign.auto("2026-12-01", "last_check"));
        eq("auto.blank", "—", ReportDesign.auto(null, "x"));
        eq("unit.weight", "212.4 lb", ReportDesign.unit(212.4, "lb", 1));
        eq("unit.steps", "8,432", ReportDesign.unit(8432, "", 0));
        eq("unit.blank", "—", ReportDesign.unit(null, "h", 1));
    }

    static void tones() {
        eq("tone.paid", "good", ReportDesign.tone("Paid"));
        eq("tone.unpaid", "warn", ReportDesign.tone("Unpaid"));
        eq("tone.verified.gone", "good", ReportDesign.tone("Verified gone"));
        eq("tone.blocked", "bad", ReportDesign.tone("Blocked - needs ID"));
        eq("tone.submitted", "sky", ReportDesign.tone("Submitted"));
        eq("tone.in.transit", "sky", ReportDesign.tone("In transit"));
        eq("tone.awaiting", "warn", ReportDesign.tone("Awaiting refund"));
        eq("tone.refunded", "good", ReportDesign.tone("Refunded"));
        eq("tone.archived", "plain", ReportDesign.tone("Archived"));
        eq("tone.not.found", "good", ReportDesign.tone("Not found"));
        eq("tone.found", "warn", ReportDesign.tone("Found"));
        eq("tone.heavy", "warn", ReportDesign.tone("heavy"));
        eq("tone.light", "sky", ReportDesign.tone("light"));
        eq("tone.unknown", "plain", ReportDesign.tone("Zebra"));
        eq("tone.null", "plain", ReportDesign.tone(null));
    }

    // ---- table model ---------------------------------------------------------------

    static void columnsAndTable() throws Exception {
        List<JSONObject> rows = new ArrayList<>();
        rows.add(o("site", "Spokeo", "status", "Verified gone", "last_check", "2026-12-01", "next_action", "None"));
        rows.add(o("site", "Whitepages", "status", "Submitted", "last_check", "2026-12-10", "next_action", "Recheck in 7 days"));
        rows.add(o("site", "BeenVerified", "status", "Submitted", "last_check", null, "next_action", "Wait for email"));
        rows.add(o("site", "Radaris", "status", "Blocked", "last_check", "2026-11-20", "next_action", "Needs ID upload"));
        rows.add(o("site", "site 10", "status", "Found", "last_check", "2026-12-05", "next_action", "Submit"));
        rows.add(o("site", "site 2", "status", "Found", "last_check", "2026-12-06", "next_action", "Submit"));
        List<ReportDesign.Col> cols = ReportDesign.cols(rows, new String[]{"site", "status"}, null);
        eq("cols.order.0", "site", cols.get(0).key);
        eq("cols.order.1", "status", cols.get(1).key);
        eq("cols.type.status", "status", cols.get(1).type);
        eq("cols.type.date", "date", findCol(cols, "last_check").type);
        eq("cols.title", "Last check", findCol(cols, "last_check").title);
        List<JSONObject> num = new ArrayList<>();
        num.add(o("rank", 1, "bot_pct", 12.5, "amount_paid", 100, "weird", 3, "long_note", repeat("x", 80)));
        List<ReportDesign.Col> nc = ReportDesign.cols(num, null, null);
        eq("cols.count", "count", findCol(nc, "rank").type);
        eq("cols.pct", "pct", findCol(nc, "bot_pct").type);
        eq("cols.money", "money", findCol(nc, "amount_paid").type);
        eq("cols.plain.count", "count", findCol(nc, "weird").type);
        eq("cols.long", "long", findCol(nc, "long_note").type);
        eq("cols.override", "money", findCol(ReportDesign.cols(num, null, ReportDesign.types("rank", "money")), "rank").type);

        ReportDesign.Getter status = r -> r.opt("status");
        LinkedHashMap<String, Integer> fc = ReportDesign.filterCounts(rows, status);
        eq("filter.counts.submitted", Integer.valueOf(2), fc.get("Submitted"));
        eq("filter.counts.found", Integer.valueOf(2), fc.get("Found"));
        eq("filter.counts.size", 4, fc.size());

        ReportDesign.Query q = new ReportDesign.Query();
        eq("apply.all", 6, ReportDesign.apply(rows, cols, q, status, null).size());
        q.filter = "Submitted";
        eq("apply.filter", 2, ReportDesign.apply(rows, cols, q, status, null).size());
        q.q = "email";
        List<JSONObject> r1 = ReportDesign.apply(rows, cols, q, status, null);
        eq("apply.filter+search", 1, r1.size());
        eq("apply.filter+search.site", "BeenVerified", r1.get(0).optString("site"));
        q.filter = "Nope";
        q.q = "";
        eq("apply.stale.filter.reset", 6, ReportDesign.apply(rows, cols, q, status, null).size());
        eq("apply.stale.filter.cleared", "", q.filter);
        q.q = "radaris id";
        eq("apply.multi.term", 1, ReportDesign.apply(rows, cols, q, status, null).size());
        q.q = "Nov";
        eq("apply.search.formatted.date", 1, ReportDesign.apply(rows, cols, q, status, null).size());
        q.q = "";
        // sort: natural text order, blanks last, toggle flips
        ReportDesign.toggleSort(q, cols.get(0));
        eq("sort.text.dir", 1, q.dir);
        List<JSONObject> s1 = ReportDesign.apply(rows, cols, q, status, null);
        eq("sort.text.first", "BeenVerified", s1.get(0).optString("site"));
        eq("sort.natural.2.before.10", true,
                indexOf(s1, "site 2") < indexOf(s1, "site 10"));
        ReportDesign.toggleSort(q, cols.get(0));
        eq("sort.toggle.dir", -1, q.dir);
        eq("sort.desc.first", "Whitepages", ReportDesign.apply(rows, cols, q, status, null).get(0).optString("site"));
        ReportDesign.toggleSort(q, findCol(cols, "last_check"));
        eq("sort.date.starts.desc", -1, q.dir);
        List<JSONObject> s2 = ReportDesign.apply(rows, cols, q, status, null);
        eq("sort.date.newest", "Whitepages", s2.get(0).optString("site"));
        eq("sort.date.blank.last", "BeenVerified", s2.get(s2.size() - 1).optString("site"));
        // money sort uses amounts, numbers sort numerically
        List<JSONObject> m = new ArrayList<>();
        m.add(o("n", "a", "amount", "$1,000"));
        m.add(o("n", "b", "amount", 99.5));
        m.add(o("n", "c", "amount", "$250"));
        List<ReportDesign.Col> mc = Arrays.asList(new ReportDesign.Col("n", "N", "text"), new ReportDesign.Col("amount", "Amount", "money"));
        ReportDesign.Query mq = new ReportDesign.Query();
        ReportDesign.toggleSort(mq, mc.get(1));
        List<JSONObject> ms = ReportDesign.apply(m, mc, mq, null, null);
        eq("sort.money.desc", "a", ms.get(0).optString("n"));
        eq("sort.money.last", "b", ms.get(2).optString("n"));
        eq("count.line", "2 of 6 rows match", ReportDesign.countLine(2, 6, true, "rows"));
        eq("count.line.all", "2,821 of 2,821 offers", ReportDesign.countLine(2821, 2821, false, "offers"));
        eq("fmt.status", "Paid", ReportDesign.fmt("Paid", "status", "status"));
        eq("fmt.money", "$12.00", ReportDesign.fmt(12, "money", "x"));
    }

    private static int indexOf(List<JSONObject> l, String site) {
        for (int i = 0; i < l.size(); i++) if (site.equals(l.get(i).optString("site"))) return i;
        return -1;
    }

    private static String repeat(String s, int n) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < n; i++) sb.append(s);
        return sb.toString();
    }

    // ---- 1. returns -------------------------------------------------------------------

    static void returns() throws Exception {
        List<JSONObject> items = new ArrayList<>();
        items.add(o("id", "r1", "item", "Headphones", "amount", 120.5, "requested", "2026-12-01", "sent", "", "received", "", "hit_quicken", "", "evidence", "Receipt"));
        items.add(o("id", "r2", "item", "Jacket", "vendor", "REI", "amount", 80, "requested", "2026-12-02", "sent_out", "2026-12-04", "received", "", "hit_quicken", ""));
        items.add(o("id", "r3", "product", "Boots", "amount", 150, "requested", "2026-12-01", "sent", "2026-12-02", "received", "2026-12-08", "hit_quicken", ""));
        items.add(o("id", "r4", "item", "Lamp", "amount", 49.5, "requested", "2026-11-20", "sent", "2026-11-21", "received", "2026-11-25", "hit_quicken", "2026-12-01"));
        items.add(o("id", "r5", "item", "Cable", "amount", JSONObject.NULL, "requested", "2026-12-10"));
        List<ReportDesign.Kpi> k = ReportDesign.returnsKpis(items);
        eq("returns.open", "4", val(k, "open"));
        eq("returns.open.sub", "$350.50 outstanding", sub(k, "open"));
        eq("returns.transit", "1", val(k, "transit"));
        eq("returns.awaiting", "1", val(k, "awaiting"));
        eq("returns.done", "1", val(k, "done"));
        eq("returns.total", "$400.00", val(k, "total"));
        eq("returns.total.sub", "5 items", sub(k, "total"));
        ok("returns.counts.not.money", noDollar(k, "open", "transit", "awaiting", "done"));
        eq("returns.tone.open", "amb", ReportDesign.find(k, "open").tone);
        eq("returns.match.all", true, ReportDesign.returnsMatch(items.get(3), ""));
        eq("returns.match.open.no", false, ReportDesign.returnsMatch(items.get(3), "Open"));
        eq("returns.match.open.yes", true, ReportDesign.returnsMatch(items.get(0), "Open"));
        eq("returns.match.status", true, ReportDesign.returnsMatch(items.get(1), "In transit"));
        eq("returns.match.status.ci", true, ReportDesign.returnsMatch(items.get(2), "awaiting refund"));
        List<ReportDesign.Col> cols = ReportDesign.returnsCols();
        eq("returns.cols.product.fallback", "Headphones", cols.get(2).val(items.get(0)));
        eq("returns.cols.product", "Boots", cols.get(2).val(items.get(2)));
        eq("returns.cols.date.fallback", "2026-12-01", cols.get(0).val(items.get(0)));
        eq("returns.cols.sent.out", "2026-12-04", cols.get(4).val(items.get(1)));
        eq("returns.cols.status", "Refunded", cols.get(7).val(items.get(3)));
        ReportDesign.Query q = new ReportDesign.Query();
        ReportDesign.toggleSort(q, cols.get(3));
        List<JSONObject> s = ReportDesign.apply(items, cols, q, Models::returnStatus, null);
        eq("returns.sort.amount.top", "r3", s.get(0).optString("id"));
        eq("returns.sort.amount.null.last", "r5", s.get(4).optString("id"));
        q.sortCol = "";
        q.q = "rei";
        eq("returns.search.vendor", 1, ReportDesign.apply(items, cols, q, Models::returnStatus, null).size());
        q.q = "";
        q.filter = "Refunded";
        eq("returns.filter.refunded", 1, ReportDesign.apply(items, cols, q, Models::returnStatus, null).size());
        eq("returns.empty", "0", val(ReportDesign.returnsKpis(new ArrayList<JSONObject>()), "open"));
    }

    // ---- 2. cards -------------------------------------------------------------------

    static void cards() throws Exception {
        JSONArray all = new JSONArray();
        for (int i = 0; i < 2821; i++) all.put(o("merchant", "M" + i, "amount", "$5", "status", "Active"));
        JSONArray soon = new JSONArray();
        for (int i = 0; i < 770; i++) soon.put(o("merchant", "S" + i));
        JSONObject x = o("title", "Rewards Offers Report", "as_of", "2026-12-18",
                "summary", o("activation_status", "All activated", "card_level_rows", 4210, "groups_retained", 1830),
                "all_offers", all, "expiring_soon", soon);
        List<ReportDesign.Kpi> k = ReportDesign.cardsKpis(x, true, null);
        eq("cards.groups", "1,830", val(k, "groups_retained"));
        eq("cards.rows", "4,210", val(k, "card_level_rows"));
        eq("cards.activation", "All activated", val(k, "activation_status"));
        eq("cards.all", "2,821", val(k, "all_offers"));
        eq("cards.soon", "770", val(k, "expiring_soon"));
        ok("cards.no.dollar", noDollar(k, "groups_retained", "card_level_rows", "all_offers", "expiring_soon"));
        List<ReportDesign.Kpi> l = ReportDesign.cardsKpis(new JSONObject(), false, new int[]{2790, 410, 12, 33});
        eq("cards.legacy.total", "2,790", val(l, "total"));
        eq("cards.legacy.expiring", "33", val(l, "expiring"));
        eq("cards.v2.empty", 0, ReportDesign.cardsKpis(new JSONObject(), true, null).size());
    }

    // ---- 3. health -------------------------------------------------------------------

    static void health() throws Exception {
        JSONObject x = o("header", o("last_updated", "2026-12-18T14:00:00Z", "sources_checked", a("Oura", "Withings")),
                "weight", 212.4, "weight_unit", "lb", "weight_change_7d", -1.2, "weight_change_30d", 3.0, "bmi", 28.1,
                "sleep", o("hours", 7.26, "score", 82), "steps", o("latest", 8432, "avg_7d", 7900.4, "avg_30d", 10250),
                "readiness", o("score", 77), "resting_hr", o("latest", 58, "avg_7d", 60),
                "food_yesterday", o("calories", 2150, "protein_g", 140), "life_expectancy", 79);
        List<ReportDesign.Kpi> k = ReportDesign.healthKpis(x);
        eq("health.weight", "212.4 lb", val(k, "weight"));
        ok("health.weight.sub.7d", sub(k, "weight").contains("7d −1.2 lb"));
        ok("health.weight.sub.30d", sub(k, "weight").contains("30d +3 lb"));
        ok("health.weight.sub.bmi", sub(k, "weight").contains("BMI 28.1"));
        eq("health.sleep", "7.3 h", val(k, "sleep"));
        eq("health.sleep.sub", "Score 82", sub(k, "sleep"));
        eq("health.steps", "8,432", val(k, "steps"));
        eq("health.steps.sub", "7d avg 7,900 · 30d avg 10,250", sub(k, "steps"));
        eq("health.readiness", "77", val(k, "readiness"));
        eq("health.hr", "58 bpm", val(k, "resting_hr"));
        eq("health.food", "2,150 kcal", val(k, "food"));
        eq("health.food.sub", "P 140 g", sub(k, "food"));
        eq("health.life", "79 yrs", val(k, "life_expectancy"));
        ok("health.never.currency", noDollar(k, "weight", "sleep", "steps", "readiness", "resting_hr", "food", "life_expectancy"));
        List<ReportDesign.Kpi> e = ReportDesign.healthKpis(new JSONObject());
        eq("health.empty.weight", "—", val(e, "weight"));
        eq("health.empty.steps", "—", val(e, "steps"));
        eq("health.scalar.steps", "12,000", val(ReportDesign.healthKpis(o("steps", 12000)), "steps"));
    }

    // ---- 4. claims ---------------------------------------------------------------------

    static void claims() throws Exception {
        JSONArray active = new JSONArray(), archived = new JSONArray();
        for (int i = 0; i < 17; i++)
            active.put(o("amount_claimed", 100 + i, "amount_paid", null, "claim_type", "Sick pay", "confirmation", "C" + i,
                    "flight", "UA" + (100 + i), "flight_date", "2026-12-" + (10 + (i % 9)), "notes", "", "paid_date", null,
                    "pairing_or_report", "P" + i, "status", i % 2 == 0 ? "Unpaid" : "Submitted"));
        for (int i = 0; i < 69; i++)
            archived.put(o("amount_claimed", 50, "amount_paid", 50, "claim_type", "Per diem", "confirmation", "A" + i,
                    "flight", "UA" + i, "flight_date", "2026-10-01", "paid_date", "2026-11-01", "status", "Paid"));
        JSONObject x = o("title", "Claims and Payouts (UA)", "as_of", "2026-12-18",
                "summary", o("active_amount", 1836, "active_count", 17, "archived_amount", 3450, "archived_count", 69,
                        "total_claimed", 5286, "total_paid", 3450),
                "active_claims", active, "archived_claims", archived);
        Models.ReportRow r = row("day/2026-12-18/" + Models.CLAIMS_V2, Models.CLAIMS_V2, "2026-12-18", 1, x);
        Models.ClaimsView v = Models.claimsView(r, false);
        List<ReportDesign.Kpi> k = ReportDesign.claimsKpis(v);
        eq("claims.total.claimed", "$5,286.00", val(k, "total_claimed"));
        eq("claims.total.paid", "$3,450.00", val(k, "total_paid"));
        eq("claims.active", "$1,836.00", val(k, "active"));
        eq("claims.active.sub", "17 claims", sub(k, "active"));
        eq("claims.archived.sub", "69 claims", sub(k, "archived"));
        eq("claims.active.rows", 17, v.active.size());
        List<JSONObject> rows = new ArrayList<>();
        for (Models.ClaimRow c : v.active) rows.add(c.row);
        List<ReportDesign.Col> cols = ReportDesign.cols(rows, ReportDesign.CLAIM_PREFER, ReportDesign.claimTypes());
        eq("claims.cols.first", "flight_date", cols.get(0).key);
        eq("claims.cols.money", "money", findCol(cols, "amount_claimed").type);
        eq("claims.cols.status", "status", findCol(cols, "status").type);
        eq("claims.cell.money", "$100.00", ReportDesign.fmt(rows.get(0).opt("amount_claimed"), "money", "amount_claimed"));
        eq("claims.cell.unpaid.dash", "—", ReportDesign.fmt(rows.get(0).opt("amount_paid"), "money", "amount_paid"));
        LinkedHashMap<String, Integer> fc = ReportDesign.filterCounts(rows, rr -> rr.opt("status"));
        eq("claims.filter.unpaid", Integer.valueOf(9), fc.get("Unpaid"));
        eq("claims.filter.submitted", Integer.valueOf(8), fc.get("Submitted"));
        ReportDesign.Query q = new ReportDesign.Query();
        q.q = "UA105";
        eq("claims.search.flight", 1, ReportDesign.apply(rows, cols, q, rr -> rr.opt("status"), null).size());
        q.q = "";
        ReportDesign.toggleSort(q, findCol(cols, "amount_claimed"));
        eq("claims.sort.amount", "C16", ReportDesign.apply(rows, cols, q, null, null).get(0).optString("confirmation"));
        List<JSONObject> cases = new ArrayList<>();
        cases.add(o("case", "A", "status", "Paid", "expected", 100));
        cases.add(o("case", "B", "status", "Unpaid", "expected", "$50"));
        cases.add(o("case", "C", "status", "Waiting"));
        List<ReportDesign.Kpi> ck = ReportDesign.casesKpis(cases);
        eq("cases.count", "3", val(ck, "cases"));
        eq("cases.paid", "1", val(ck, "paid"));
        eq("cases.open", "2", val(ck, "open"));
        eq("cases.expected", "$150.00", val(ck, "expected"));
    }

    private static ReportDesign.Col findCol(List<ReportDesign.Col> cols, String key) {
        for (ReportDesign.Col c : cols) if (c.key.equals(key)) return c;
        throw new AssertionError("missing col " + key);
    }

    // ---- 5. privacy --------------------------------------------------------------------

    static void privacy() throws Exception {
        JSONArray sites = new JSONArray();
        String[] st = {"Verified gone", "Confirmed", "Submitted", "Found", "Blocked", "Not found"};
        for (int i = 0; i < 45; i++)
            sites.put(o("site", "Site " + i, "status", st[i % st.length], "last_check", "2026-12-" + (10 + i % 9), "next_action", "Recheck"));
        JSONArray verified = new JSONArray(), act = new JSONArray(), blocked = new JSONArray();
        for (int i = 0; i < 7; i++) verified.put(o("person", "Val", "site", "V" + i, "status", "Verified gone", "date_updated", "2026-12-0" + (i + 1), "proof_summary", "Search returns no listing"));
        for (int i = 0; i < 8; i++) act.put(o("person", "Val", "site", "S" + i, "status", "Submitted", "date_updated", "2026-12-12", "current_state", "Pending", "next_step", "Wait"));
        for (int i = 0; i < 7; i++) blocked.put(o("person", "Val", "site", "B" + i, "blocker_reason", "Needs ID", "date_updated", "2026-12-11", "next_step", "Upload ID"));
        JSONObject x = o("sites", sites, "report_date", "2026-12-18", "last_rescan_date", "2026-12-15", "household_scope", "Val + family",
                "executive_summary", "Most brokers removed.", "total_sites_tracked", 45, "verified_gone_count", 12, "confirmed_count", 8,
                "submitted_count", 10, "active_found_count", 6, "blocked_count", 7, "not_found_count", 2, "other_count", 0,
                "changes_since_last_report", a("2 new removals"), "removals_verified_and_confirmed", verified,
                "active_and_submitted_removals", act, "blocked_and_manual_items", blocked, "escalated_count", 3, "extra_field", "hello");
        List<ReportDesign.Kpi> k = ReportDesign.privacyKpis(x);
        eq("privacy.sites", "45", val(k, "total_sites_tracked"));
        eq("privacy.gone", "12", val(k, "verified_gone_count"));
        eq("privacy.blocked", "7", val(k, "blocked_count"));
        eq("privacy.other.zero", "0", val(k, "other_count"));
        eq("privacy.extra.count", "3", val(k, "escalated_count"));
        eq("privacy.extra.label", "Escalated", ReportDesign.find(k, "escalated_count").label);
        eq("privacy.kpi.count", 9, k.size());
        ok("privacy.no.dollar", noDollar(k, "total_sites_tracked", "verified_gone_count", "blocked_count", "submitted_count"));
        eq("privacy.tone.blocked", "bad", ReportDesign.find(k, "blocked_count").tone);
        Set<String> known = ReportDesign.privacyKnown(x);
        ok("privacy.known.sites", known.contains("sites"));
        ok("privacy.known.sections", known.contains("blocked_and_manual_items"));
        ok("privacy.known.extra.count", known.contains("escalated_count"));
        ok("privacy.unknown.more", !known.contains("extra_field"));
        // fallback: no counts -> sites tracked from the list
        List<ReportDesign.Kpi> f = ReportDesign.privacyKpis(o("sites", a(o("site", "x"), o("site", "y"))));
        eq("privacy.fallback.sites", "2", val(f, "total_sites_tracked"));
        // site table: search + status filter + sort by site
        List<JSONObject> rows = ReportDesign.objs(sites);
        List<ReportDesign.Col> cols = ReportDesign.cols(rows, new String[]{"site", "status", "last_check", "next_action"}, ReportDesign.privacyTypes());
        eq("privacy.cols.date", "date", findCol(cols, "last_check").type);
        eq("privacy.cols.long", "long", findCol(cols, "next_action").type);
        LinkedHashMap<String, Integer> fc = ReportDesign.filterCounts(rows, r -> r.opt("status"));
        eq("privacy.filter.statuses", 6, fc.size());
        eq("privacy.filter.blocked", Integer.valueOf(7), fc.get("Blocked"));
        ReportDesign.Query q = new ReportDesign.Query("site", 1);
        q.filter = "Blocked";
        List<JSONObject> b = ReportDesign.apply(rows, cols, q, r -> r.opt("status"), null);
        eq("privacy.filter.apply", 7, b.size());
        eq("privacy.sort.site.natural", "Site 4", b.get(0).optString("site"));
        List<JSONObject> sec = ReportDesign.objs(blocked);
        List<ReportDesign.Col> scols = ReportDesign.cols(sec, ReportDesign.PRIVACY_SECTIONS[2][3].split(","), ReportDesign.privacyTypes());
        eq("privacy.section.first", "person", scols.get(0).key);
        eq("privacy.section.blocker", "blocker_reason", scols.get(2).key);
    }

    // ---- 6. usage ------------------------------------------------------------------------

    static void usage() throws Exception {
        JSONArray bots = new JSONArray();
        for (int i = 0; i < 16; i++)
            bots.put(o("bot", "Bot " + i, "bot_pct", 2.5 + i, "chats_pct", 1, "routines_pct", 0.5, "last_active", "2026-12-18",
                    "load_tier", i < 3 ? "heavy" : "light", "share", i == 0 ? 0.25 : (double) i, "share_label", i == 0 ? "25%" : i + "%",
                    "state", i % 4 == 0 ? "idle" : "active", "top_routine", "R" + i));
        JSONObject x = o("used", 63.4, "cap", 100, "reset", "2026-12-21T06:00:00Z", "as_of", "2026-12-18", "status_summary", "On track",
                "bots", bots, "proposals", a(o("proposal", "Merge routines", "savings", 4.5, "approval_needed", true), o("proposal", "Trim"), o("proposal", "Pause")),
                "daily_trend_this_week", a(o("day", "2026-12-15", "bot_pct", 5, "chats_pct", 2, "routines_pct", 1, "total_share_pct", 8),
                        o("day", "2026-12-16", "bot_pct", 4.5, "chats_pct", 1.5, "routines_pct", 1)));
        List<ReportDesign.Kpi> k = ReportDesign.usageKpis(x);
        eq("usage.used.pct", "63.4%", val(k, "used"));
        eq("usage.used.sub", "63.4 of 100 used", sub(k, "used"));
        eq("usage.used.tone", "em", ReportDesign.find(k, "used").tone);
        ok("usage.used.bar", Math.abs(ReportDesign.find(k, "used").bar - 63.4) < 1e-9);
        ok("usage.reset", val(k, "reset").startsWith("Dec 21") || val(k, "reset").startsWith("Dec 20"));
        eq("usage.reset.sub", "As of Dec 18, 2026", sub(k, "reset"));
        eq("usage.bots", "16", val(k, "bots"));
        eq("usage.bots.active", "12 active", sub(k, "bots"));
        eq("usage.proposals", "3", val(k, "proposals"));
        ok("usage.never.dollar", noDollar(k, "used", "bots", "proposals"));
        eq("usage.pct", 63.4, ReportDesign.usagePct(x));
        eq("usage.pct.missing", null, ReportDesign.usagePct(o("used", 5)));
        eq("usage.pct.str", 50.0, ReportDesign.usagePct(o("used", "50", "cap", "100")));
        eq("usage.tone.amb", "amb", ReportDesign.usageTone(75.0));
        eq("usage.tone.bad", "bad", ReportDesign.usageTone(95.0));
        eq("usage.fallback", "12 runs", val(ReportDesign.usageKpis(o("used", "12 runs")), "used"));
        JSONObject b0 = bots.getJSONObject(0), b5 = bots.getJSONObject(5);
        eq("usage.share.fraction", 25.0, ReportDesign.shareNum(b0));
        eq("usage.share.num", 5.0, ReportDesign.shareNum(b5));
        eq("usage.share.label", "25%", ReportDesign.shareText(b0));
        eq("usage.share.nolabel", "7.5%", ReportDesign.shareText(o("share", 7.5)));
        eq("usage.share.labelonly", 12.0, ReportDesign.shareNum(o("share_label", "12%")));
        List<JSONObject> rows = ReportDesign.objs(bots);
        List<ReportDesign.Col> cols = ReportDesign.usageCols(rows, new String[]{"bot", "share", "bot_pct"});
        eq("usage.cols.share", "share", cols.get(1).key);
        eq("usage.cols.share.pct", "pct", cols.get(1).type);
        eq("usage.cols.bot_pct", "pct", cols.get(2).type);
        boolean label = false;
        for (ReportDesign.Col c : cols) if ("share_label".equals(c.key)) label = true;
        ok("usage.cols.no.share_label", !label);
        eq("usage.cols.last_active", "date", findCol(cols, "last_active").type);
        eq("usage.cols.load_tier", "status", findCol(cols, "load_tier").type);
        eq("usage.cell.pct", "3.5%", ReportDesign.fmt(rows.get(1).opt("bot_pct"), "pct", "bot_pct"));
        ReportDesign.Query q = new ReportDesign.Query("share", -1);
        List<JSONObject> s = ReportDesign.apply(rows, cols, q, null, null);
        eq("usage.sort.share.top", "Bot 0", s.get(0).optString("bot"));
        eq("usage.sort.share.2nd", "Bot 15", s.get(1).optString("bot"));
        q.filter = "heavy";
        eq("usage.filter.tier", 3, ReportDesign.apply(rows, cols, q, r -> r.opt("load_tier"), null).size());
        List<ReportDesign.TrendDay> t = ReportDesign.trend(x.optJSONArray("daily_trend_this_week"));
        eq("usage.trend.size", 2, t.size());
        eq("usage.trend.label", "Dec 15", t.get(0).label);
        eq("usage.trend.total", 8.0, t.get(0).total);
        eq("usage.trend.sum", 7.0, t.get(1).total);
        List<Double> ticks = ReportDesign.niceTicks(8);
        eq("usage.ticks.first", 0.0, ticks.get(0));
        ok("usage.ticks.top", ticks.get(ticks.size() - 1) >= 8);
        eq("usage.ticks.step", 2.0, ticks.get(1));
        eq("usage.ticks.zero", 2, ReportDesign.niceTicks(0).size());
    }

    // ---- 7. settlements ---------------------------------------------------------------------

    static void settlements() throws Exception {
        JSONArray cases = new JSONArray();
        for (int i = 0; i < 149; i++)
            cases.put(o("case_name", "Case " + i, "status", i < 44 ? "Filed" : i < 74 ? "Pending" : i < 79 ? "Paid" : "Dropped",
                    "estimated_amount", 10, "paid_amount", i >= 74 && i < 79 ? 25 : JSONObject.NULL));
        JSONObject full = o("summary", o("total_cases", 149, "filed", 44, "paid", 5, "pending", 30, "estimated_total", 1234.5,
                "paid_total", 125, "blocked_needs_id", 4, "not_open_yet", 6, "dropped_or_skipped", 64, "new_candidates_awaiting_val", 3,
                "as_of", "2026-12-18"), "cases", cases);
        List<ReportDesign.Kpi> k = ReportDesign.settlementsKpis(full);
        eq("settle.cases", "149", val(k, "total_cases"));
        eq("settle.cases.sub", "As of Dec 18, 2026", sub(k, "total_cases"));
        eq("settle.filed", "44", val(k, "filed"));
        eq("settle.pending", "30", val(k, "pending"));
        eq("settle.paid", "5", val(k, "paid"));
        eq("settle.est", "$1,234.50", val(k, "estimated_total"));
        eq("settle.paid.total", "$125.00", val(k, "paid_total"));
        eq("settle.blocked", "4", val(k, "blocked_needs_id"));
        eq("settle.dropped", "64", val(k, "dropped_or_skipped"));
        eq("settle.new", "3", val(k, "new_candidates_awaiting_val"));
        eq("settle.kpis", 10, k.size());
        ok("settle.counts.not.money", noDollar(k, "total_cases", "filed", "pending", "paid", "blocked_needs_id"));
        List<ReportDesign.Kpi> f = ReportDesign.settlementsKpis(o("cases", cases));
        eq("settle.fallback.cases", "149", val(f, "total_cases"));
        eq("settle.fallback.filed", "44", val(f, "filed"));
        eq("settle.fallback.paid", "5", val(f, "paid"));
        eq("settle.fallback.est", "$1,490.00", val(f, "estimated_total"));
        eq("settle.fallback.paid.total", "$125.00", val(f, "paid_total"));
        eq("settle.fallback.sub", "Robo 2", sub(f, "total_cases"));
        eq("settle.fallback.kpis", 6, f.size());
    }

    // ---- 8. travel ----------------------------------------------------------------------------

    static void travel() throws Exception {
        JSONObject ov = o("title", "Travel overview", "generated_at", "2026-12-18T12:00:00Z",
                "trips", a(o("trip_id", "T1", "title", "SFO turn", "trip_type", "crew_pairing", "status", "upcoming", "start_date", "2026-12-20", "end_date", "2026-12-22"),
                        o("trip_id", "T2", "title", "Family", "trip_type", "personal", "status", "in_progress", "start_date", "2026-12-17"),
                        o("trip_id", "T3", "title", "Done", "status", "completed", "start_date", "2026-12-01"),
                        o("trip_id", "T4", "title", "Off", "status", "cancelled", "start_date", "2026-12-02"),
                        o("trip_id", "T5", "title", "Ski", "status", "upcoming", "start_date", "2027-01-10")),
                "risk_flags", a(o("title", "Weather", "severity", "high"), o("title", "Tight connect", "severity", "medium"),
                        o("title", "Hotel TBD", "severity", "medium"), o("title", "FYI", "severity", "info")),
                "calendar_conflicts", a(o("date", "2026-12-21"), o("date", "2026-12-22")));
        List<Models.ReportRow> rows = new ArrayList<>();
        rows.add(row("day/2026-12-18/travel_overview", TravelModel.OVERVIEW, "2026-12-18", 1, ov));
        rows.add(row("day/2026-12-17/trip_brief/T1", "trip_brief", "2026-12-17", 1, o("trip_id", "T1", "title", "SFO turn", "status", "upcoming", "start_date", "2026-12-20")));
        rows.add(row("day/2026-12-16/personal_trip/T2", "personal_trip", "2026-12-16", 1, o("trip_id", "T2", "title", "Family", "status", "in_progress", "start_date", "2026-12-17")));
        List<ReportDesign.Kpi> k = ReportDesign.travelKpis(rows);
        eq("travel.trips", "3", val(k, "trips"));
        eq("travel.trips.sub", "5 tracked", sub(k, "trips"));
        eq("travel.risks", "4", val(k, "risk_flags"));
        eq("travel.risks.sub", "1 high", sub(k, "risk_flags"));
        eq("travel.risks.tone", "bad", ReportDesign.find(k, "risk_flags").tone);
        eq("travel.conflicts", "2", val(k, "conflicts"));
        eq("travel.briefs", "2", val(k, "briefs"));
        ok("travel.no.dollar", noDollar(k, "trips", "risk_flags", "conflicts", "briefs"));
        List<ReportDesign.Kpi> e = ReportDesign.travelKpis(new ArrayList<Models.ReportRow>());
        eq("travel.empty.trips", "0", val(e, "trips"));
        eq("travel.empty.risk.tone", "em", ReportDesign.find(e, "risk_flags").tone);
    }

    // ---- generic / archive / header ----------------------------------------------------------

    static void genericAndArchive() throws Exception {
        JSONObject x = o("total_items", 12, "status", "OK", "summary", repeat("long text ", 12), "rows", a(o("a", 1)), "skip_me", 1, "blank", "");
        List<List<String>> parts = ReportDesign.genericSplit(x, new java.util.HashSet<>(Arrays.asList("skip_me")));
        eq("generic.nums", Arrays.asList("total_items"), parts.get(0));
        eq("generic.short", Arrays.asList("status"), parts.get(1));
        eq("generic.long", Arrays.asList("summary"), parts.get(2));
        eq("generic.deep", Arrays.asList("rows"), parts.get(3));
        List<Models.ReportRow> rows = new ArrayList<>();
        Models.ReportRow cur = row("day/2026-12-18/ledger", "ledger", "2026-12-18", 2, new JSONObject());
        rows.add(cur);
        rows.add(row("day/2026-12-11/ledger", "ledger", "2026-12-11", 0, new JSONObject()));
        rows.add(row("day/2026-12-04/ledger", "ledger", "2026-12-04", 3, new JSONObject()));
        List<Models.ReportRow> arch = ReportDesign.archiveRows(rows, cur);
        eq("archive.size", 2, arch.size());
        eq("archive.excludes.current", "day/2026-12-11/ledger", arch.get(0).key);
        eq("archive.label", "Dec 11, 2026 · Ledger", ReportDesign.archiveLabel("privacy", arch.get(0)));
        eq("archive.label.rev", "Dec 4, 2026 · Ledger · rev 3", ReportDesign.archiveLabel("privacy", arch.get(1)));
        eq("archive.label.cards", "Dec 18, 2026 · Rewards Offers Report · rev 1",
                ReportDesign.archiveLabel("cards", row("day/2026-12-18/offers_v2", Offers.V2, "2026-12-18", 1, new JSONObject())));
        eq("archive.null.rows", 0, ReportDesign.archiveRows(null, cur).size());
        eq("sync.line", "Ledger · revision 2", ReportDesign.syncLine("privacy", cur));
        eq("sync.line.null", "", ReportDesign.syncLine("privacy", null));
    }
}
