package space.appplayground.app;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * PB-334 / PB-338: Rep Bot "Website Analytics" model: lane labels and display order,
 * the 2x2 total cards (clicks, impressions, avg position, Cloudflare visits), the
 * This week / Archive toggle counts, view summary cards, list rows, week grouping,
 * the All / Queries / Top pages filter and the archive (earlier reports) rows.
 */
public class RepModelTest {
    private static int passed = 0;

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(name + " FAILED: expected=" + expected + " actual=" + actual);
        passed++;
    }

    private static void ok(String name, boolean cond) {
        if (!cond) throw new AssertionError(name + " FAILED");
        passed++;
    }

    static final String SAMPLE = "{\"site\":\"valentinkhazin.online\",\"week_start\":\"2026-12-19\",\"week_end\":\"2026-12-25\","
            + "\"headline\":\"Weekly website analytics for valentinkhazin.online\","
            + "\"search_queries\":[{\"query\":\"Val Khazin\",\"clicks\":1,\"impressions\":8,\"avg_position\":3.1},"
            + "{\"query\":\"Valentin Khazin\",\"clicks\":0,\"impressions\":6,\"avg_position\":6.8}],"
            + "\"top_pages\":[{\"page\":\"/\",\"clicks\":2,\"impressions\":22,\"avg_position\":4.1},"
            + "{\"page\":\"/articles/food-bank-volunteer-shift/\",\"clicks\":0,\"impressions\":2,\"avg_position\":9},"
            + "{\"page\":\"/articles/giving-time-versus-giving-money/\",\"clicks\":0,\"impressions\":1,\"avg_position\":8}],"
            + "\"cloudflare\":{\"status\":\"not yet available\",\"note\":\"Beacon added Dec 26\"},"
            + "\"new_content\":[],\"profiles_added\":[],"
            + "\"top10_progress\":{\"goal\":8,\"target_results\":10,\"owned_in_top10\":0,\"checked\":\"2026-12-01\",\"query\":\"Val Khazin\"},"
            + "\"notes\":\"Search Console data is final through Dec 24.\",\"surprise\":\"extra field\"}";

    static Models.ReportRow row(String key, String date, String type, JSONObject data) {
        return new Models.ReportRow(key, date, type, 1, date + "T16:25:00Z", false, null, null, 0, data, null, null, null);
    }

    static JSONObject week(String start, String end, int clicks, String q) throws Exception {
        return new JSONObject("{\"site\":\"valentinkhazin.online\",\"week_start\":\"" + start + "\",\"week_end\":\"" + end + "\","
                + "\"search_queries\":[{\"query\":\"" + q + "\",\"clicks\":" + clicks + ",\"impressions\":10,\"avg_position\":5,"
                + "\"change_note\":\"up 2 positions\"}],"
                + "\"top_pages\":[{\"page\":\"/\",\"clicks\":" + clicks + ",\"impressions\":20,\"avg_position\":4}]}");
    }

    public static void main(String[] args) throws Exception {
        JSONObject x = new JSONObject(SAMPLE);
        // ---- Lane metadata (PB-334 hunks) and the PB-338 header eyebrow.
        eq("lane.title", "Website Analytics", Models.laneTitle("rep"));
        eq("lane.short", "Analytics", Models.laneShortTitle("rep"));
        eq("lane.subtitle", "Rep Bot", Models.laneSubtitle("rep"));
        eq("lane.bot", "Rep Bot", Comments.botName("rep"));
        eq("lane.eyebrow.rep", "WEBSITE ANALYTICS", Models.laneEyebrow("rep").toUpperCase(java.util.Locale.US));
        for (String l : new String[]{"stock", "returns", "cards", "health", "united", "claims", "settlements", "privacy", "usage", "travel", "zeta", null})
            eq("lane.eyebrow.unchanged." + l, Models.laneSubtitle(l), Models.laneEyebrow(l));
        eq("lane.eyebrow.claims", "UA claims & payouts", Models.laneEyebrow("claims"));
        List<String> ord = Models.orderLanes(Arrays.asList("rep", "stock", "travel", "settlements", "zeta"));
        eq("lane.order", Arrays.asList("stock", "settlements", "travel", "rep", "zeta"), ord);
        ok("lane.order.fallbackNoRep", !Models.orderLanes(null).contains("rep"));
        eq("lane.settlements.unchanged", "Robo 2", Models.laneSubtitle("settlements"));
        eq("lane.claims.title.unchanged", "Claims & Payouts", Models.laneTitle("claims"));
        eq("type.label", "Website analytics", Models.typeLabel("rep", RepModel.TYPE));

        // ---- isRep
        ok("isRep.type", RepModel.isRep(row("day/2026-12-26/website_analytics", "2026-12-26", "website_analytics", new JSONObject())));
        ok("isRep.shape", RepModel.isRep(row("k", "2026-12-26", "other", x)));
        ok("isRep.no", !RepModel.isRep(row("k", "2026-12-26", "other", new JSONObject("{\"a\":1}"))));
        ok("isRep.null", !RepModel.isRep(null));

        // ---- 2x2 totals: navy, green, amber, blue (claims tone order)
        List<ReportDesign.Kpi> k = RepModel.totalKpis(x);
        eq("tot.n", 4, k.size());
        eq("tot.labels", "Search clicks|Impressions|Avg position|Cloudflare visits",
                k.get(0).label + "|" + k.get(1).label + "|" + k.get(2).label + "|" + k.get(3).label);
        eq("tot.clicks", "1", k.get(0).value);
        eq("tot.clicks.sub", "Dec 19 – Dec 25, 2026", k.get(0).sub);
        eq("tot.clicks.tone", "navy", k.get(0).tone);
        eq("tot.impr", "14", k.get(1).value);
        eq("tot.impr.sub", "Google Search", k.get(1).sub);
        eq("tot.impr.tone", "em", k.get(1).tone);
        // (3.1*8 + 6.8*6) / 14 = 4.6857 -> 4.7 (web shows 4.7)
        eq("tot.avg", "4.7", k.get(2).value);
        eq("tot.avg.sub", "Google Search · impressions-weighted", k.get(2).sub);
        eq("tot.avg.tone", "amb", k.get(2).tone);
        eq("tot.cf", "Not yet available", k.get(3).value);
        eq("tot.cf.sub", "Web Analytics", k.get(3).sub);
        eq("tot.cf.tone.muted", "", k.get(3).tone);
        ok("tot.subs.present", !k.get(0).sub.isEmpty() && !k.get(1).sub.isEmpty() && !k.get(2).sub.isEmpty() && !k.get(3).sub.isEmpty());
        // Same tone order as the native claims snapshot.
        Models.ClaimsView cv = Models.claimsView(row("c", "2026-12-26", Models.CLAIMS_V2, new JSONObject("{\"active_claims\":[],\"archived_claims\":[]}")), true);
        List<ReportDesign.Kpi> ck = ReportDesign.claimsKpis(cv);
        for (int i = 0; i < 3; i++) eq("tot.tone.claims." + i, ck.get(i).tone, k.get(i).tone);
        eq("tot.tone.claims.3", ck.get(3).tone, RepModel.totalKpis(new JSONObject("{\"cloudflare\":{\"visits\":3}}")).get(3).tone);
        // Cloudflare live.
        JSONObject y = new JSONObject(SAMPLE);
        y.put("cloudflare", new JSONObject("{\"status\":\"available\",\"visits\":1400,\"page_views\":3100}"));
        List<ReportDesign.Kpi> k2 = RepModel.totalKpis(y);
        eq("tot.cf.live", "1,400", k2.get(3).value);
        eq("tot.cf.live.sub", "3,100 page views", k2.get(3).sub);
        eq("tot.cf.live.tone", "sky", k2.get(3).tone);
        y.put("cloudflare", new JSONObject("{\"visits\":\"n/a\"}"));
        eq("tot.cf.text", "Not yet available", RepModel.totalKpis(y).get(3).value);
        // Clicks / impressions sum every query (not only the name queries).
        JSONObject z = new JSONObject(SAMPLE);
        z.getJSONArray("search_queries").put(new JSONObject("{\"query\":\"food bank\",\"clicks\":5,\"impressions\":50}"));
        eq("tot.clicks.all", "6", RepModel.totalKpis(z).get(0).value);
        eq("tot.impr.all", "64", RepModel.totalKpis(z).get(1).value);
        eq("tot.avg.skipNoPos", "4.7", RepModel.avgPositionText(z));

        // ---- Avg position rules
        eq("avg.weighted", 65.6 / 14, RepModel.avgPosition(x));
        JSONObject plain = new JSONObject("{\"search_queries\":[{\"avg_position\":3},{\"avg_position\":6,\"impressions\":0},{\"query\":\"x\"}]}");
        eq("avg.plain", 4.5, RepModel.avgPosition(plain));
        ok("avg.plain.notWeighted", !RepModel.avgWeighted(plain));
        eq("avg.plain.sub", "Google Search · average", RepModel.totalKpis(plain).get(2).sub);
        JSONObject none = new JSONObject("{\"search_queries\":[{\"query\":\"x\",\"clicks\":2}]}");
        eq("avg.none", null, RepModel.avgPosition(none));
        eq("avg.none.text", ReportDesign.DASH, RepModel.avgPositionText(none));
        eq("avg.none.sub", "Google Search", RepModel.totalKpis(none).get(2).sub);
        eq("avg.empty.all", "0|0|" + ReportDesign.DASH + "|Not yet available",
                join(RepModel.totalKpis(new JSONObject())));
        eq("avg.null.report", "0|0|" + ReportDesign.DASH + "|Not yet available", join(RepModel.totalKpis(null)));
        eq("avg.string.pos", 5.0, RepModel.avgPosition(new JSONObject("{\"search_queries\":[{\"avg_position\":\"5\",\"impressions\":\"4\"}]}")));

        // ---- Toggle counts + view summary cards
        eq("count.week", 5, RepModel.weekCount(x));
        eq("count.week.empty", 0, RepModel.weekCount(new JSONObject()));
        List<ReportDesign.Kpi> vw = RepModel.viewKpis(x, false, 0, 0);
        eq("view.week", "Website=valentinkhazin.online (Dec 19 – Dec 25, 2026)|Queries=2 (Google Search)|Top pages=3 (Google Search)|Top 10 progress=0 of 8",
                vw.get(0) + "|" + vw.get(1) + "|" + vw.get(2) + "|" + vw.get(3));
        eq("view.week.tones", "navy amb sky em", vw.get(0).tone + " " + vw.get(1).tone + " " + vw.get(2).tone + " " + vw.get(3).tone);
        eq("view.week.bar", 0.0, vw.get(3).bar);
        eq("view.week.noTop10", 3, RepModel.viewKpis(new JSONObject("{\"site\":\"a\"}"), false, 0, 0).size());
        List<ReportDesign.Kpi> va = RepModel.viewKpis(x, true, 3, 12);
        eq("view.arch", "Earlier reports=3 (Stored Website Analytics reports)|Archived rows=12 (Queries + top pages)", va.get(0) + "|" + va.get(1));
        eq("view.arch.tones", "navy sky", va.get(0).tone + " " + va.get(1).tone);

        // ---- List rows (bot fields untouched, synthetic keys added)
        List<JSONObject> rows = RepModel.listRows(x, "rk");
        eq("rows.n", 5, rows.size());
        eq("rows.0", "Queries|Val Khazin|1|2026-12-19|2026-12-25|rk", rows.get(0).optString(RepModel.K_KIND) + "|" + rows.get(0).optString(RepModel.K_LABEL)
                + "|" + rows.get(0).optInt("clicks") + "|" + rows.get(0).optString(RepModel.K_WEEK_START) + "|" + rows.get(0).optString(RepModel.K_WEEK_END)
                + "|" + rows.get(0).optString(RepModel.K_REPORT));
        eq("rows.2", "Top pages|/", rows.get(2).optString(RepModel.K_KIND) + "|" + rows.get(2).optString(RepModel.K_LABEL));
        eq("rows.query.kept", "Val Khazin", rows.get(0).optString("query"));
        ok("rows.source.unchanged", !x.getJSONArray("search_queries").getJSONObject(0).has(RepModel.K_KIND));
        ok("rows.search", Models.matchesSearch("food bank", rows.get(3)) && !Models.matchesSearch("food bank", rows.get(0)));

        // ---- Filters: All / Queries / Top pages (ledger filter pills on K_KIND)
        eq("filter.all", 5, RepModel.filter(rows, "").size());
        eq("filter.q", Arrays.asList(0, 1), RepModel.filter(rows, RepModel.KIND_QUERY));
        eq("filter.p", Arrays.asList(2, 3, 4), RepModel.filter(rows, RepModel.KIND_PAGE));
        Map<String, Integer> sc = LedgerModel.statusCounts(rows, RepModel.K_KIND);
        eq("pills.counts", "{Queries=2, Top pages=3}", sc.toString());
        Map<String, String> pl = LedgerModel.filterLabels(new ArrayList<>(sc.keySet()));
        eq("pills.labels", "Queries|Top pages", pl.get("Queries") + "|" + pl.get("Top pages"));

        // ---- Week grouping
        LedgerModel.GroupKey g = RepModel.weekGroup(rows.get(0));
        eq("group.label", "DEC 19 – DEC 25, 2026", g.label);
        ok("group.notLast", !g.last);
        eq("group.info", "5 rows · 3 clicks", RepModel.groupInfo(rows));
        eq("group.info.one", "1 row · 1 click", RepModel.groupInfo(rows.subList(0, 1)));
        eq("group.none", "NO WEEK", RepModel.weekGroup(new JSONObject()).label);
        ok("group.none.last", RepModel.weekGroup(new JSONObject()).last);
        eq("group.yearSpan", "DEC 27, 2025 – JAN 2, 2026", RepModel.weekGroup(RepModel.listRows(week("2025-12-27", "2026-01-02", 1, "a"), "k").get(0)).label);

        // ---- Archive: other rep reports, one per week, current week left out, newest week first
        Models.ReportRow cur = row("day/2026-12-26/website_analytics", "2026-12-26", "website_analytics", x);
        Models.ReportRow w1 = row("day/2026-12-19/website_analytics", "2026-12-19", "website_analytics", week("2026-12-12", "2026-12-18", 4, "w1"));
        Models.ReportRow w1old = row("day/2026-12-18/website_analytics", "2026-12-18", "website_analytics", week("2026-12-12", "2026-12-18", 9, "w1-old"));
        Models.ReportRow w0 = row("day/2026-12-12/website_analytics", "2026-12-12", "website_analytics", week("2026-12-05", "2026-12-11", 2, "w0"));
        Models.ReportRow sameWeek = row("day/2026-12-25/website_analytics", "2026-12-25", "website_analytics", week("2026-12-19", "2026-12-25", 7, "same"));
        Models.ReportRow other = row("day/2026-12-20/other", "2026-12-20", "other", new JSONObject("{\"a\":1}"));
        List<Models.ReportRow> lane = Arrays.asList(cur, sameWeek, w0, other, w1, w1old);
        List<Models.ReportRow> arch = RepModel.archiveReports(lane, cur);
        eq("arch.reports", Arrays.asList(w1.key, w0.key), keys(arch));
        List<JSONObject> ar = RepModel.archiveRows(arch);
        eq("arch.rows", 4, ar.size());
        eq("arch.first", "w1", ar.get(0).optString("query"));
        eq("arch.report.key", w1.key, ar.get(0).optString(RepModel.K_REPORT));
        List<LedgerModel.GroupKey> ag = RepModel.weekGroups(ar);
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < ar.size(); i++) order.add(i);
        // Grouping keeps newest week first even when the rows arrive oldest first.
        List<Integer> rev = new ArrayList<>(order);
        java.util.Collections.reverse(rev);
        List<LedgerModel.Group> groups = LedgerModel.group(rev, ag, false);
        eq("arch.groups", "DEC 12 – DEC 18, 2026|DEC 5 – DEC 11, 2026", groups.get(0).g.label + "|" + groups.get(1).g.label);
        eq("arch.group.info", "2 rows · 8 clicks", RepModel.groupInfo(pick(ar, groups.get(0).rows)));
        eq("arch.change", "up 2 positions", ar.get(0).optString("change_note"));
        // Viewing an earlier report: the newer current report is in its archive.
        eq("arch.fromOld", Arrays.asList(cur.key, w0.key), keys(RepModel.archiveReports(lane, w1)));
        eq("arch.empty", 0, RepModel.archiveReports(Arrays.asList(cur), cur).size());
        eq("arch.null", 0, RepModel.archiveReports(null, cur).size());
        eq("arch.toggle.n", 4, RepModel.archiveRows(arch).size());

        // ---- PB-334 texts kept
        eq("week", "Dec 19 – Dec 25, 2026", RepModel.weekRange(x));
        eq("progress.title", "Progress toward 8 of the top 10 search results", RepModel.progressTitle(x));
        eq("progress.text", "0 of 8", RepModel.progressText(x));
        eq("pos", "3.1", RepModel.position(3.1));
        eq("pos.int", "9", RepModel.position(9));
        eq("pos.dash", ReportDesign.DASH, RepModel.position(null));
        eq("num.text", "1,234", RepModel.numText(1234));
        eq("num.dash", ReportDesign.DASH, RepModel.numText(null));
        eq("count.query", "2 queries", RepModel.count("query", 2));
        eq("count.page", "1 page", RepModel.count("page", 1));
        eq("count.earlier", "0 earlier reports", RepModel.count("earlier report", 0));
        eq("label.avg", "Avg pos.", RepModel.label("avg_position"));
        eq("label.change", "Change", RepModel.label("change_note"));
        eq("label.views", "Page views", RepModel.label("page_views"));
        ok("label.clicks", !RepModel.label("clicks").contains("_") && Character.isUpperCase(RepModel.label("clicks").charAt(0)));
        ok("cf.notLive", !RepModel.cloudflareLive(x));
        // Unknown keys go to More details; known keys do not.
        JSONObject more = RepModel.extra(x, RepModel.KNOWN);
        eq("more.keys", 1, more.length());
        eq("more.surprise", "extra field", more.optString("surprise"));
        System.out.println("REP_MODEL_TESTS_PASSED count=" + passed);
    }

    private static String join(List<ReportDesign.Kpi> k) {
        StringBuilder sb = new StringBuilder();
        for (ReportDesign.Kpi x : k) sb.append(sb.length() == 0 ? "" : "|").append(x.value);
        return sb.toString();
    }

    private static List<String> keys(List<Models.ReportRow> rs) {
        List<String> out = new ArrayList<>();
        for (Models.ReportRow r : rs) out.add(r.key);
        return out;
    }

    private static List<JSONObject> pick(List<JSONObject> rs, List<Integer> idx) {
        List<JSONObject> out = new ArrayList<>();
        for (int i : idx) out.add(rs.get(i));
        return out;
    }
}
