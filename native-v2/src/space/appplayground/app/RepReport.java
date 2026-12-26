package space.appplayground.app;

import android.content.Context;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * PB-338 v2.6.11: native Rep Bot "Website Analytics" screen (lane rep) in the
 * native Claims &amp; Payouts layout, built only from the components that
 * ReportRenderers.renderClaimsV2 uses (no new colours, fonts, sizes or radii):
 * <ol>
 *   <li>Living-page header: ReportKit.header, drawn by MainActivity (eyebrow
 *       "LIVING PAGE · WEBSITE ANALYTICS" via Models.laneEyebrow).</li>
 *   <li>2x2 total cards: ReportKit.kpiGrid, tones navy / green / amber / blue
 *       (Search clicks, Impressions, Avg position, Cloudflare visits).</li>
 *   <li>"This week (n)" / "Archive (n)": the claims segmented slider
 *       (ReportRenderers.repSegment -> segmentToggle) with its own rep side.</li>
 *   <li>View summary cards: ReportKit.kpiGrid (claims view snapshot).</li>
 *   <li>List section card: ReportKit.section + LedgerList (search box, filter
 *       pills All / Queries / Top pages, week group headers, right-aligned
 *       numbers, change_note status chip, tap-to-expand rows) or the claims
 *       empty box.</li>
 *   <li>Cloudflare, New content, Profiles added, Top 10 progress, Headline /
 *       Notes and More details as ReportKit.section cards (PB-334 sections).</li>
 * </ol>
 * The universal comment card is added by MainActivity after this.
 */
public final class RepReport {
    private RepReport() {}

    public static void render(Context ctx, LinearLayout root, List<Models.ReportRow> laneRows, Models.ReportRow row,
                              boolean wide, String side, ReportRenderers.SideListener onSide) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        ReportKit.LaneState ls = ReportKit.state(RepModel.LANE, row);
        boolean archive = Models.SIDE_ARCHIVED.equals(side);
        String sideKey = archive ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;

        List<JSONObject> weekRows = RepModel.listRows(x, row.key);
        List<Models.ReportRow> earlier = RepModel.archiveReports(laneRows, row);
        List<JSONObject> archRows = RepModel.archiveRows(earlier);

        // 1. Always-visible totals (claims SNAPSHOT)
        View snap = ReportKit.kpiGrid(ctx, RepModel.totalKpis(x), wide);
        snap.setContentDescription("Website Analytics snapshot");
        ReportKit.add(ctx, root, snap);

        // 2. Segmented slider toggle: This week (N) | Archive (M)
        ReportKit.add(ctx, root, ReportRenderers.repSegment(ctx, sideKey, weekRows.size(), archRows.size(), onSide));

        // 3. Per-view summary cards
        View vs = ReportKit.kpiGrid(ctx, RepModel.viewKpis(x, archive, earlier.size(), archRows.size()), wide);
        vs.setContentDescription(archive ? "Archive view snapshot" : "This week view snapshot");
        vs.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ReportKit.add(ctx, root, vs);

        // 4. List section card for the selected side
        List<JSONObject> list = archive ? archRows : weekRows;
        LinearLayout panel = archive
                ? ReportKit.section(ctx, "ARCHIVE", "Earlier weeks",
                        RepModel.count("earlier report", earlier.size()) + " · " + RepModel.count("row", list.size()))
                : ReportKit.section(ctx, "THIS WEEK", "Queries & pages",
                        "Google Search · " + RepModel.weekRange(x) + " · " + RepModel.count("row", list.size()));
        if (list.isEmpty()) {
            TextView empty = ReportKit.muted(ctx, archive
                    ? "No earlier reports yet. Past weeks will appear here."
                    : "No search query or top page data this week.");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 18), UiKit.dp(ctx, 8), UiKit.dp(ctx, 12));
            panel.addView(empty, UiKit.matchWrap(0));
        } else {
            panel.addView(LedgerList.build(ctx, list, repLedger(ctx, list, sideKey, ls, wide), wide), ReportKit.top(ctx, 10));
        }
        ReportKit.add(ctx, root, panel);

        // 5. The remaining data sections (claims section-card style)
        renderSections(ctx, root, x, ls, wide);
    }

    // ---- list (claims ledger) -------------------------------------------------------------

    private static final String[] DETAIL_PREF = {"query", "page", "clicks", "impressions", "avg_position", "change_note"};

    static LedgerList.Cfg repLedger(final Context ctx, final List<JSONObject> list, final String side,
                                    ReportKit.LaneState ls, final boolean wide) {
        final boolean archive = Models.SIDE_ARCHIVED.equals(side);
        LedgerList.Cfg cfg = new LedgerList.Cfg();
        cfg.id = "rep-" + side;
        cfg.name = archive ? "Earlier weeks" : "Search queries and top pages";
        cfg.placeholder = "Search query, page…";
        cfg.q = ls.table("lg-rep-" + side, "", 1);
        cfg.open = ls.open;
        cfg.openPrefix = "lg:rep-" + side + ":";
        cfg.key = (i, r) -> r.optString(RepModel.K_REPORT, "") + ":" + r.optString(RepModel.K_KIND, "") + ":" + i;
        cfg.groups = RepModel.weekGroups(list);
        cfg.groupInfo = RepModel::groupInfo;
        cfg.filterKey = RepModel.K_KIND;
        cfg.tooltip = (i, r) -> ReportDesign.blank(r.opt("change_note")) ? null : String.valueOf(r.opt("change_note")).trim();
        boolean anyChange = false;
        for (JSONObject r : list) if (!ReportDesign.blank(r.opt("change_note"))) { anyChange = true; break; }

        if (wide) {
            cfg.cols.add(new LedgerList.Col(RepModel.K_LABEL, "Query / page").flex(1.6f).min(140)
                    .cell((i, r) -> labelCell(ctx, r))
                    .sort(r -> LedgerModel.sortValue(r.opt(RepModel.K_LABEL), false)));
            if (anyChange) cfg.cols.add(new LedgerList.Col("change_note", "Change").flex(1.1f).min(120).drop(2)
                    .cell((i, r) -> LedgerList.pillCell(ctx, str(r.opt("change_note")), str(r.opt("change_note")), wide, true))
                    .sort(r -> LedgerModel.sortValue(r.opt("change_note"), false)));
        } else {
            // Cover: query / page (kind label) over the change chip in one stacked cell (claims type + status).
            cfg.cols.add(new LedgerList.Col(RepModel.K_LABEL, "Query / page").flex(1f)
                    .cell((i, r) -> labelChangeCell(ctx, r, wide))
                    .sort(r -> LedgerModel.sortValue(r.opt(RepModel.K_LABEL), false)));
        }
        cfg.cols.add(new LedgerList.Col("clicks", "Clicks").num()
                .fixed((i, r) -> RepModel.numText(r.opt("clicks")), true, 90)
                .cell((i, r) -> LedgerList.moneyCell(ctx, RepModel.numText(r.opt("clicks"))))
                .sort(r -> LedgerModel.sortValue(r.opt("clicks"), true)));
        cfg.cols.add(new LedgerList.Col("impressions", "Impr.").num()
                .fixed((i, r) -> RepModel.numText(r.opt("impressions")), false, 90)
                .cell((i, r) -> LedgerList.cellText(ctx, RepModel.numText(r.opt("impressions")), LedgerList.CELL_FG, false, true))
                .sort(r -> LedgerModel.sortValue(r.opt("impressions"), true)));
        cfg.cols.add(new LedgerList.Col("avg_position", "Pos.").num()
                .fixed((i, r) -> RepModel.position(r.opt("avg_position")), false, 80)
                .cell((i, r) -> LedgerList.cellText(ctx, RepModel.position(r.opt("avg_position")), LedgerList.CELL_FG, false, true))
                .sort(r -> LedgerModel.sortValue(r.opt("avg_position"), true)));
        cfg.detail = (i, r) -> repDetail(ctx, r, wide);
        return cfg;
    }

    private static String str(Object v) {
        return ReportDesign.blank(v) ? "" : String.valueOf(v).trim();
    }

    private static String kindOne(JSONObject r) {
        return RepModel.KIND_PAGE.equals(r.optString(RepModel.K_KIND, "")) ? "Top page" : "Query";
    }

    /** Bold navy query / page with the small muted kind label (LedgerList.caseCell). */
    private static TextView labelCell(Context ctx, JSONObject r) {
        String label = str(r.opt(RepModel.K_LABEL));
        return LedgerList.caseCell(ctx, label.isEmpty() ? ReportDesign.DASH : label, kindOne(r), null);
    }

    /** Cover cell: query / page over the full change_note chip (claims claimTypeStatus). */
    private static View labelChangeCell(Context ctx, JSONObject r, boolean wide) {
        LinearLayout b = ReportKit.vbox(ctx);
        b.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = labelCell(ctx, r);
        b.addView(t, UiKit.matchWrap(0));
        String change = str(r.opt("change_note"));
        if (!change.isEmpty()) b.addView(LedgerList.pillCell(ctx, change, change, wide, true), UiKit.matchWrap(UiKit.dp(ctx, 3)));
        b.setContentDescription(t.getText() + (change.isEmpty() ? "" : ". Change: " + change));
        return b;
    }

    /** Expanded row: every field the bot sent (full change chip), then kind and week. */
    private static View repDetail(Context ctx, JSONObject r, boolean wide) {
        List<String> keys = new ArrayList<>();
        List<String> pref = Arrays.asList(DETAIL_PREF);
        for (String k : DETAIL_PREF) if (r.has(k)) keys.add(k);
        Iterator<String> it = r.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (!pref.contains(k) && !k.startsWith("_")) keys.add(k);
        }
        List<LedgerList.Item> items = new ArrayList<>();
        for (String k : keys) {
            Object v = r.opt(k);
            View val;
            if ("change_note".equals(k)) {
                val = LedgerList.fullBadge(ctx, str(v));
            } else if (ReportDesign.blank(v)) {
                val = LedgerList.dd(ctx, ReportDesign.DASH);
            } else if (v instanceof JSONObject || v instanceof JSONArray) {
                LinearLayout b = ReportKit.vbox(ctx);
                GenericRenderer.renderInto(ctx, b, k, v, 2);
                val = b;
            } else if ("avg_position".equals(k)) {
                val = LedgerList.dd(ctx, RepModel.position(v));
            } else if ("clicks".equals(k) || "impressions".equals(k)) {
                TextView t = LedgerList.dd(ctx, RepModel.numText(v));
                if ("clicks".equals(k)) {
                    t.setTextColor(ReportKit.NAVY);
                    t.setTypeface(Typeface.DEFAULT_BOLD);
                }
                val = t;
            } else {
                val = LedgerList.dd(ctx, ReportDesign.auto(v, k));
            }
            items.add(new LedgerList.Item(RepModel.label(k), val, "change_note".equals(k)));
        }
        items.add(new LedgerList.Item("Kind", LedgerList.dd(ctx, kindOne(r)), false));
        JSONObject w = new JSONObject();
        try {
            w.put("week_start", r.optString(RepModel.K_WEEK_START, ""));
            w.put("week_end", r.optString(RepModel.K_WEEK_END, ""));
        } catch (Exception ignored) {}
        items.add(new LedgerList.Item("Week", LedgerList.dd(ctx, RepModel.weekRange(w)), false));
        LinearLayout box = ReportKit.vbox(ctx);
        box.addView(LedgerList.dl(ctx, items, wide), UiKit.matchWrap(0));
        return box;
    }

    // ---- remaining sections (PB-334 data sections, ReportKit.section cards) ----------------

    static void renderSections(Context ctx, LinearLayout root, JSONObject x, ReportKit.LaneState ls, boolean wide) {
        // Cloudflare Web Analytics.
        JSONObject cf = RepModel.obj(x, "cloudflare");
        boolean live = RepModel.cloudflareLive(x);
        LinearLayout cloud = ReportKit.section(ctx, "CLOUDFLARE", "Cloudflare Web Analytics", null);
        LinearLayout status = ReportKit.vbox(ctx);
        status.addView(ReportKit.text(ctx, "STATUS", 10, ReportKit.MUT, true));
        LinearLayout badgeRow = ReportKit.hbox(ctx);
        badgeRow.addView(ReportKit.badge(ctx, ReportDesign.blank(cf.opt("status")) ? "Not reported" : cf.optString("status"), live ? "good" : "warn"));
        status.addView(badgeRow, ReportKit.top(ctx, 3));
        List<View> facts = new ArrayList<>();
        facts.add(status);
        facts.add(metaItem(ctx, "Visits", ReportDesign.num(cf.opt("visits")) != null ? ReportDesign.count(cf.opt("visits")) : RepModel.NOT_YET));
        facts.add(metaItem(ctx, "Page views", ReportDesign.num(cf.opt("page_views")) != null ? ReportDesign.count(cf.opt("page_views")) : RepModel.NOT_YET));
        cloud.addView(UiKit.equalGrid(ctx, facts, 3, 8), ReportKit.top(ctx, 8));
        if (!ReportDesign.blank(cf.opt("note"))) cloud.addView(ReportKit.prose(ctx, cf.optString("note")), ReportKit.top(ctx, 8));
        anyExtra(ctx, cloud, "cloudflare", RepModel.extra(cf, RepModel.CLOUD_KEYS), ls, wide);
        ReportKit.add(ctx, root, cloud);

        // New content published this week.
        List<JSONObject> content = RepModel.rows(x, "new_content");
        List<ReportDesign.Col> cc = new ArrayList<>();
        cc.add(col("title", "text"));
        cc.add(col("page", "text"));
        cc.add(col("published", "date"));
        cc.add(col("kind", "text"));
        addExtraCols(cc, content, RepModel.CONTENT_KEYS);
        tableCard(ctx, root, "CONTENT", "New content published this week", RepModel.count("item", content.size()),
                "rep-content", content, cc, "new content", "title", "No new content this week.", ls, wide);

        // Profiles added.
        List<JSONObject> profiles = RepModel.rows(x, "profiles_added");
        List<ReportDesign.Col> prc = new ArrayList<>();
        prc.add(col("profile", "text"));
        prc.add(col("site", "text"));
        prc.add(col("added", "date"));
        prc.add(col("note", "text"));
        addExtraCols(prc, profiles, RepModel.PROFILE_KEYS);
        tableCard(ctx, root, "PROFILES", "Profiles added", RepModel.count("profile", profiles.size()),
                "rep-profiles", profiles, prc, "profiles", "profile", "No profiles added this week.", ls, wide);

        // Progress toward 8 of the top 10 search results.
        JSONObject tp = RepModel.obj(x, "top10_progress");
        LinearLayout prog = ReportKit.section(ctx, "TOP 10 GOAL", RepModel.progressTitle(x), null);
        LinearLayout big = ReportKit.hbox(ctx);
        big.setGravity(Gravity.BOTTOM);
        Double owned = RepModel.owned(x);
        big.addView(ReportKit.text(ctx, owned == null ? ReportDesign.DASH : RepModel.n(owned), 20, ReportKit.NAVY, true));
        TextView of = ReportKit.text(ctx, "of " + RepModel.n(RepModel.goal(x)) + " owned results in the top " + RepModel.n(RepModel.target(x)), 13, ReportKit.MUT, false);
        of.setPadding(ReportKit.dp(ctx, 8), 0, 0, ReportKit.dp(ctx, 4));
        big.addView(of, ReportKit.weight(1f));
        prog.addView(big, ReportKit.top(ctx, 8));
        prog.addView(ReportKit.bar(ctx, RepModel.progressPct(x), owned != null && owned >= RepModel.goal(x) ? "em" : "sky"),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        List<View> pf = new ArrayList<>();
        if (!ReportDesign.blank(tp.opt("query"))) pf.add(metaItem(ctx, "Query", tp.optString("query")));
        if (owned != null) pf.add(metaItem(ctx, "Owned in top 10", RepModel.n(owned)));
        if (ReportDesign.num(tp.opt("positive_in_top10")) != null) pf.add(metaItem(ctx, "Positive in top 10", ReportDesign.count(tp.opt("positive_in_top10"))));
        if (!ReportDesign.blank(tp.opt("checked"))) pf.add(metaItem(ctx, "Last checked", ReportDesign.date(tp.opt("checked"))));
        if (!pf.isEmpty()) prog.addView(UiKit.equalGrid(ctx, pf, Math.min(pf.size(), wide ? 4 : 3), 8), ReportKit.top(ctx, 10));
        if (!ReportDesign.blank(tp.opt("note"))) prog.addView(ReportKit.prose(ctx, tp.optString("note")), ReportKit.top(ctx, 8));
        anyExtra(ctx, prog, "top10_progress", RepModel.extra(tp, RepModel.TOP10_KEYS), ls, wide);
        ReportKit.add(ctx, root, prog);

        // Headline / Notes (claims Highlights / Notes cards).
        String[][] notes = {{"headline", "Headline"}, {"notes", "Notes"}};
        for (String[] n : notes) {
            Object nv = x.opt(n[0]);
            if (ReportDesign.blank(nv)) continue;
            if (nv instanceof JSONArray && ((JSONArray) nv).length() == 0) continue;
            LinearLayout nc = ReportKit.section(ctx, "NOTES", n[1], null);
            LinearLayout b = ReportKit.vbox(ctx);
            ReportKit.any(ctx, b, n[0], nv, 0, ls, wide);
            nc.addView(b, ReportKit.top(ctx, 8));
            ReportKit.add(ctx, root, nc);
        }

        // Anything else the bot sent.
        ReportKit.add(ctx, root, ReportKit.more(ctx, "More details", RepModel.extra(x, RepModel.KNOWN), ls, wide));
    }

    private static ReportDesign.Col col(String k, String type) {
        return new ReportDesign.Col(k, RepModel.label(k), type);
    }

    private static void addExtraCols(List<ReportDesign.Col> cols, List<JSONObject> list, Set<String> known) {
        for (ReportDesign.Col c : ReportDesign.cols(list, null, null))
            if (!known.contains(c.key)) cols.add(new ReportDesign.Col(c.key, RepModel.label(c.key), c.type));
    }

    private static void tableCard(Context ctx, LinearLayout root, String eyebrow, String title, String sub, String id,
                                  List<JSONObject> list, List<ReportDesign.Col> cols, String name, String titleKey,
                                  String empty, ReportKit.LaneState ls, boolean wide) {
        LinearLayout c = ReportKit.section(ctx, eyebrow, title, sub);
        ReportKit.TableOpts o = new ReportKit.TableOpts();
        o.name = name;
        o.unit = "rows";
        o.empty = empty;
        o.titleKey = titleKey;
        o.search = list.size() > 6;
        c.addView(ReportKit.table(ctx, id, list, cols, o, ls, wide), ReportKit.top(ctx, 10));
        ReportKit.add(ctx, root, c);
    }

    private static void anyExtra(Context ctx, LinearLayout card, String key, JSONObject extra, ReportKit.LaneState ls, boolean wide) {
        if (extra.length() == 0) return;
        LinearLayout b = ReportKit.vbox(ctx);
        ReportKit.any(ctx, b, key, extra, 1, ls, wide);
        card.addView(b, ReportKit.top(ctx, 8));
    }

    /** Small label / value fact box (PB-334 Cloudflare / Top 10 facts). */
    private static View metaItem(Context ctx, String label, String value) {
        LinearLayout l = ReportKit.vbox(ctx);
        l.setBackground(UiKit.roundRect(ReportKit.BG2, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        l.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 6), UiKit.dp(ctx, 10), UiKit.dp(ctx, 6));
        l.addView(ReportKit.text(ctx, label.toUpperCase(Locale.US), 10, ReportKit.MUT, true));
        l.addView(ReportKit.text(ctx, value, 13.5f, ReportKit.NAVY, true));
        return l;
    }
}
