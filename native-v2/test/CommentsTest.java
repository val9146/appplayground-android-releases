package space.appplayground.app;

import org.json.JSONObject;

import java.util.List;

/** PB-291 v2.6.3: comment card model, API paths, bot names, CT time and Z Fold column rules. */
public class CommentsTest {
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

    private static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(new java.io.File(p).toPath()), "UTF-8");
    }

    public static void main(String[] args) throws Exception {
        foldColumns();
        paths();
        healthPdf();
        parsing();
        botNames();
        times();
        validation();
        labels();
        sources();
        System.out.println("COMMENTS_TESTS_PASSED count=" + passed);
    }

    // ---- column rules per fold state ------------------------------------------------------

    static void foldColumns() {
        // Cover screen (folded) vs inner display (unfolded)
        ok("fold.cover.360", !FoldGrid.isWide(360));
        ok("fold.cover.410", !FoldGrid.isWide(410));
        ok("fold.inner.600", FoldGrid.isWide(600));
        ok("fold.inner.680", FoldGrid.isWide(680));
        ok("fold.inner.860", FoldGrid.isWide(860));
        // KPI grids: 2 folded
        for (int n = 2; n <= 12; n++) eq("kpi.folded." + n, 2, FoldGrid.kpiCols(n, false));
        // KPI grids: 4 unfolded, balanced 2 / 3 exceptions
        eq("kpi.wide.2", 2, FoldGrid.kpiCols(2, true));
        eq("kpi.wide.3", 3, FoldGrid.kpiCols(3, true));
        eq("kpi.wide.4", 4, FoldGrid.kpiCols(4, true));
        eq("kpi.wide.5.returns", 4, FoldGrid.kpiCols(5, true));
        eq("kpi.wide.6", 3, FoldGrid.kpiCols(6, true));
        eq("kpi.wide.7.health", 4, FoldGrid.kpiCols(7, true));
        eq("kpi.wide.8.privacy", 4, FoldGrid.kpiCols(8, true));
        eq("kpi.wide.10.settlements", 4, FoldGrid.kpiCols(10, true));
        eq("kpi.one.wide", 1, FoldGrid.kpiCols(1, true));
        eq("kpi.one.folded", 1, FoldGrid.kpiCols(1, false));
        eq("kpi.zero", 1, FoldGrid.kpiCols(0, true));
        ok("kpi.never.5", FoldGrid.kpiCols(5, true) != 5 && FoldGrid.kpiCols(5, false) != 5);
        // Section card rows: 2 unfolded, 1 folded, single card full width
        eq("section.wide.2", 2, FoldGrid.sectionCols(2, true));
        eq("section.wide.5", 2, FoldGrid.sectionCols(5, true));
        eq("section.folded.2", 1, FoldGrid.sectionCols(2, false));
        eq("section.wide.1", 1, FoldGrid.sectionCols(1, true));
        eq("tile.wide.5", 4, FoldGrid.tileCols(5, true));
        eq("tile.folded.5", 2, FoldGrid.tileCols(5, false));
        // Partial last rows keep invisible spacers
        eq("spacers.5of4", 3, FoldGrid.spacers(5, 4));
        eq("spacers.8of4", 0, FoldGrid.spacers(8, 4));
        eq("spacers.7of2", 1, FoldGrid.spacers(7, 2));
        eq("spacers.0", 0, FoldGrid.spacers(0, 4));
        eq("spacers.badcols", 0, FoldGrid.spacers(3, 0));
        eq("rows.5of4", 2, FoldGrid.rows(5, 4));
        eq("rows.8of4", 2, FoldGrid.rows(8, 4));
        eq("rows.0", 0, FoldGrid.rows(0, 4));
        eq("kpi.min", 92, FoldGrid.KPI_MIN_DP);
        eq("label.lines", 2, FoldGrid.LABEL_LINES);
    }

    // ---- API path building ---------------------------------------------------------------------

    // PB-336 v2.6.10: Health "Export PDF" path, filename and wiring.
    static void healthPdf() throws Exception {
        eq("hpdf.path", "/api/reports/health/2026-12-25/dashboard/export/pdf", Comments.healthPdfPath("day/2026-12-25/dashboard"));
        eq("hpdf.rolling", null, Comments.healthPdfPath("rolling/2026-11-01/dashboard"));
        eq("hpdf.month", null, Comments.healthPdfPath("month/2026-11/dashboard"));
        eq("hpdf.trip", null, Comments.healthPdfPath("day/2026-12-25/dashboard/T1"));
        eq("hpdf.baddate", null, Comments.healthPdfPath("day/12-25-2026/dashboard"));
        eq("hpdf.badtype", null, Comments.healthPdfPath("day/2026-12-25/a?b"));
        eq("hpdf.traversal", null, Comments.healthPdfPath("day/2026-12-25/.."));
        eq("hpdf.null", null, Comments.healthPdfPath(null));
        eq("hpdf.name.server", "Health-Report-2026-12-25.pdf", Comments.healthPdfName("attachment; filename=\"Health-Report-2026-12-25.pdf\"", "day/2026-12-25/dashboard"));
        eq("hpdf.name.evil", "Health-Report-2026-12-25.pdf", Comments.healthPdfName("attachment; filename=\"../../x.pdf\"", "day/2026-12-25/dashboard"));
        eq("hpdf.name.notpdf", "Health-Report-2026-12-25.pdf", Comments.healthPdfName("attachment; filename=\"a.exe\"", "day/2026-12-25/dashboard"));
        eq("hpdf.name.none", "Health-Report-2026-12-25.pdf", Comments.healthPdfName(null, "day/2026-12-25/dashboard"));
        eq("hpdf.name.nokey", "Health-Report.pdf", Comments.healthPdfName(null, "bogus"));
        // Wiring: Health screen button -> exportHealthPdf -> MediaStore save -> ACTION_SEND share sheet.
        String main = read("src/space/appplayground/app/MainActivity.java");
        String rr = read("src/space/appplayground/app/ReportRenderers.java");
        String api = read("src/space/appplayground/app/ApiClient.java");
        ok("hpdf.wire.render", main.contains("renderHealth(this, body, selectedRow, wide, () -> exportHealthPdf(healthRow))"));
        ok("hpdf.wire.label", rr.contains("\"Export PDF\"") && rr.contains("buildHealthExportCard(ctx, row, wide, onExportPdf)"));
        ok("hpdf.wire.daily.only", rr.contains("row.metrics == null && Comments.healthPdfPath(row.key) != null"));
        ok("hpdf.wire.send", main.contains("new Intent(Intent.ACTION_SEND)") && main.contains("send.setType(\"application/pdf\")")
                && main.contains("Intent.EXTRA_STREAM, shareUri") && main.contains("FLAG_GRANT_READ_URI_PERMISSION"));
        ok("hpdf.wire.fallback", main.contains("Intent view = new Intent(Intent.ACTION_VIEW);") && main.contains("\"Health PDF saved to \" + where"));
        ok("hpdf.wire.mediastore", api.contains("public PdfResult downloadHealthPdf(Context ctx, String key)")
                && api.contains("Comments.healthPdfPath(key)") && api.contains("MediaStore.Downloads.EXTERNAL_CONTENT_URI"));
        String prov = read("src/space/appplayground/app/ShareFileProvider.java");
        String mf = read("AndroidManifest.xml");
        ok("hpdf.provider.manifest", mf.contains("android:name=\"space.appplayground.app.ShareFileProvider\"")
                && mf.contains("android:authorities=\"space.appplayground.app.shareprovider\""));
        String provBlock = mf.substring(mf.indexOf("ShareFileProvider"), mf.indexOf("/>", mf.indexOf("ShareFileProvider")));
        ok("hpdf.provider.private", provBlock.contains("android:exported=\"false\"") && provBlock.contains("android:grantUriPermissions=\"true\""));
        ok("hpdf.provider.readonly", prov.contains("Read-only provider") && prov.contains("OpenableColumns.DISPLAY_NAME") && prov.contains("validName(seg.get(1))"));
        ok("hpdf.share.provider", main.contains("ShareFileProvider.contentUri(res.shareName)"));
        ok("hpdf.wire.cookie", api.substring(api.indexOf("downloadHealthPdf")).contains("Models.COOKIE_NAME + \"=\" + cookie"));
    }

    static void paths() {
        eq("path.day", "/api/reports/united/2026-12-23/holding_pay/comments",
                Comments.path("united", "day/2026-12-23/holding_pay"));
        eq("path.rolling", "/api/reports/stock/2026-12-01/stock_daily_morning/comments",
                Comments.path("stock", "rolling/2026-12-01/stock_daily_morning"));
        eq("path.month", "/api/reports/stock/2026-11/stock_daily_morning/comments",
                Comments.path("stock", "month/2026-11/stock_daily_morning"));
        eq("path.year", "/api/reports/returns/2025/ledger/comments", Comments.path("returns", "year/2025/ledger"));
        eq("path.travel.brief", "/api/reports/travel/2026-12-23/trip_brief/ABC-12_x/comments",
                Comments.path("travel", "day/2026-12-23/trip_brief/ABC-12_x"));
        eq("path.travel.overview", "/api/reports/travel/2026-12-23/overview/comments",
                Comments.path("travel", "day/2026-12-23/overview"));
        // Encoding of lane / date / type / trip / id
        String odd = Comments.path("my lane", "day/2026 12/a?b#c/t&r");
        eq("path.encoded", "/api/reports/my%20lane/2026%2012/a%3Fb%23c/t%26r/comments", odd);
        ok("path.no.query", !odd.contains("?") && !odd.contains("#") && !odd.contains(" "));
        eq("enc.slash", "a%2Fb", Comments.enc("a/b"));
        eq("enc.utf8", "%C3%A9", Comments.enc("é"));
        eq("enc.unreserved", "AZaz09-._~", Comments.enc("AZaz09-._~"));
        eq("enc.plus", "a%2Bb", Comments.enc("a+b"));
        eq("enc.star", "%2A", Comments.enc("*"));
        eq("enc.null", "", Comments.enc(null));
        // Unsupported keys
        eq("path.null.key", null, Comments.path("stock", null));
        eq("path.null.lane", null, Comments.path(null, "day/2026-12-23/x"));
        eq("path.empty.lane", null, Comments.path("", "day/2026-12-23/x"));
        eq("path.template", null, Comments.path("stock", "template/2026-12-23/x"));
        eq("path.short", null, Comments.path("stock", "day/2026-12-23"));
        eq("path.empty.date", null, Comments.path("stock", "day//x"));
        eq("path.empty.trip", null, Comments.path("travel", "day/2026-12-23/trip_brief/"));
        eq("path.too.long", null, Comments.path("travel", "day/2026-12-23/a/b/c"));
        // Resolve
        eq("resolve.path", "/api/reports/claims/2026-12-23/claims_v2/comments/0mjabc1234def567890/resolve",
                Comments.resolvePath("claims", "day/2026-12-23/claims_v2", "0mjabc1234def567890"));
        eq("resolve.travel", "/api/reports/travel/2026-12-23/trip_brief/T1/comments/0mjabc1234def5/resolve",
                Comments.resolvePath("travel", "day/2026-12-23/trip_brief/T1", "0mjabc1234def5"));
        eq("resolve.bad.id", null, Comments.resolvePath("claims", "day/2026-12-23/claims_v2", "../x"));
        eq("resolve.upper.id", null, Comments.resolvePath("claims", "day/2026-12-23/claims_v2", "ABCDEF123456789"));
        eq("resolve.short.id", null, Comments.resolvePath("claims", "day/2026-12-23/claims_v2", "abc"));
        eq("resolve.bad.key", null, Comments.resolvePath("claims", "nope", "0mjabc1234def567890"));
        ok("id.valid", Comments.isId("0mjabc1234def567890"));
        ok("id.null", !Comments.isId(null));
    }

    // ---- JSON parsing -----------------------------------------------------------------------------

    static void parsing() throws Exception {
        String body = "{\"comments\":["
                + "{\"id\":\"0mj00000aaaa1111\",\"lane\":\"united\",\"date\":\"2026-12-23\",\"report_type\":\"holding_pay\","
                + "\"text\":\"Older one\",\"created_at\":\"2026-12-23T10:00:00.000Z\",\"status\":\"resolved\","
                + "\"resolved_at\":\"2026-12-23T11:00:00.000Z\",\"resolution_note\":\"Fixed the dates\",\"resolved_by\":\"united\"},"
                + "{\"id\":\"0mj00000bbbb2222\",\"lane\":\"united\",\"date\":\"2026-12-23\",\"report_type\":\"holding_pay\","
                + "\"text\":\"Please add Dec 31 trip <b>now</b>\",\"created_at\":\"2026-12-23T12:00:00.000Z\",\"status\":\"open\","
                + "\"resolved_at\":null,\"resolution_note\":null},"
                + "\"junk\", {}, null]}";
        List<Comments.Comment> l = Comments.parseList(body);
        eq("parse.size", 2, l.size());
        eq("parse.newest.first", "0mj00000bbbb2222", l.get(0).id);
        eq("parse.text.raw", "Please add Dec 31 trip <b>now</b>", l.get(0).text);
        ok("parse.open", l.get(0).isOpen());
        eq("parse.open.resolvedAt", "", l.get(0).resolvedAt);
        eq("parse.open.note", "", l.get(0).resolutionNote);
        ok("parse.resolved", !l.get(1).isOpen());
        eq("parse.resolved.note", "Fixed the dates", l.get(1).resolutionNote);
        eq("parse.resolved.by", "united", l.get(1).resolvedBy);
        eq("parse.resolved.at", "2026-12-23T11:00:00.000Z", l.get(1).resolvedAt);
        eq("count.open", 1, Comments.openCount(l));
        eq("count.line", "1 open · 1 resolved", Comments.countLine(l));
        eq("count.line.null", "", Comments.countLine(null));
        eq("parse.empty.obj", 0, Comments.parseList("{}").size());
        eq("parse.empty.list", 0, Comments.parseList("{\"comments\":[]}").size());
        eq("parse.blank", 0, Comments.parseList("  ").size());
        eq("parse.null", 0, Comments.parseList(null).size());
        eq("parse.bare.array", 1, Comments.parseList("[{\"id\":\"0mj00000cccc3333\",\"text\":\"x\"}]").size());
        eq("parse.default.status", "open", Comments.parseList("[{\"id\":\"0mj00000cccc3333\",\"text\":\"x\"}]").get(0).status);
        boolean threw = false;
        try { Comments.parseList("<html>oops"); } catch (IllegalArgumentException e) { threw = true; }
        ok("parse.invalid.throws", threw);
        Comments.Comment one = Comments.parseOne("{\"id\":\"0mj00000dddd4444\",\"text\":\"Saved\",\"created_at\":\"2026-12-23T12:00:00Z\",\"status\":\"open\"}");
        ok("parse.one", one != null && "Saved".equals(one.text) && one.isOpen());
        eq("parse.one.bad", null, Comments.parseOne("nope"));
        eq("resolver.owner", "you", Comments.resolverName("united",
                new Comments.Comment("x", "t", "", "resolved", "", "", "owner")));
        eq("resolver.bot", "UNITED FA BOT", Comments.resolverName("claims", l.get(1)));
        eq("resolver.missing", "Robo 2", Comments.resolverName("settlements",
                new Comments.Comment("x", "t", "", "resolved", "", "", "")));
        // Payloads round-trip through org.json (quotes, newlines, unicode)
        JSONObject p = new JSONObject(Comments.payload("\r\n  Fix \"pay\" line\r\nthanks — Val  \n"));
        eq("payload.text", "Fix \"pay\" line\nthanks — Val", p.getString("text"));
        eq("payload.keys", 1, p.length());
        eq("resolve.payload.empty", "{}", Comments.resolvePayload(null));
        eq("resolve.payload.note", "done", new JSONObject(Comments.resolvePayload(" done ")).getString("resolution_note"));
    }

    // ---- bot names -------------------------------------------------------------------------------

    static void botNames() {
        eq("bot.stock", "Stock Bot", Comments.botName("stock"));
        eq("bot.returns", "Return Bot", Comments.botName("returns"));
        eq("bot.cards", "Credit Card Max", Comments.botName("cards"));
        eq("bot.health", "Health Bot", Comments.botName("health"));
        eq("bot.united", "UNITED FA BOT", Comments.botName("united"));
        eq("bot.claims", "UNITED FA BOT", Comments.botName("claims"));
        eq("bot.privacy", "Privacy Scrubber", Comments.botName("privacy"));
        eq("bot.usage", "Usage Ops", Comments.botName("usage"));
        eq("bot.settlements", "Robo 2", Comments.botName("settlements"));
        eq("bot.travel", "Travel Bot", Comments.botName("travel"));
        eq("bot.null", "the bot", Comments.botName(null));
        ok("bot.unknown", Comments.botName("new_lane").endsWith(" bot"));
        eq("sent.line", "Sent to Travel Bot via MCP", Comments.sentLine("travel"));
        eq("sent.line.united", "Sent to UNITED FA BOT via MCP", Comments.sentLine("united"));
    }

    // ---- Central-time timestamps ----------------------------------------------------------------

    static void times() {
        eq("when.cst", "Dec 23, 2026, 6:45 PM CST", Comments.fmtWhen("2026-12-24T00:45:00.000Z"));
        eq("when.cdt", "Jul 4, 2026, 12:05 PM CDT", Comments.fmtWhen("2026-07-04T17:05:00Z"));
        eq("when.offset", "Dec 23, 2026, 6:45 PM CST", Comments.fmtWhen("2026-12-23T18:45:00-06:00"));
        eq("when.midnight", "Jan 1, 2027, 12:00 AM CST", Comments.fmtWhen("2027-01-01T06:00:00Z"));
        eq("when.bad", "", Comments.fmtWhen("yesterday"));
        eq("when.null", "", Comments.fmtWhen(null));
        eq("when.blank", "", Comments.fmtWhen(" "));
    }

    // ---- draft validation ---------------------------------------------------------------------------

    static void validation() {
        ok("validate.empty", Comments.validate("") != null);
        ok("validate.null", Comments.validate(null) != null);
        ok("validate.spaces", Comments.validate(" \r\n\t ") != null);
        eq("validate.ok", null, Comments.validate("Please refresh pay"));
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < Comments.MAX; i++) sb.append('a');
        eq("validate.max", null, Comments.validate("  " + sb + "  "));
        ok("validate.too.long", Comments.validate(sb + "b") != null);
        eq("clean.crlf", "a\nb", Comments.clean("\r\na\r\nb\r"));
        eq("max", 2000, Comments.MAX);
        eq("refresh", 15000L, Comments.REFRESH_MS);
    }

    static void labels() {
        eq("label.day", "Holding pay · Dec 23, 2026", Comments.reportLabel("united", "day/2026-12-23/holding_pay"));
        eq("label.month", "Stock daily morning · 2026-11".replace("Stock daily morning", Models.humanLabel("stock_daily_morning")),
                Comments.reportLabel("stock", "month/2026-11/stock_daily_morning"));
        ok("label.trip", Comments.reportLabel("travel", "day/2026-12-23/trip_brief/ABC1").contains(" · ABC1 · Dec 23, 2026"));
        eq("label.cards", "Rewards Offers Report · Dec 18, 2026", Comments.reportLabel("cards", "day/2026-12-18/" + Offers.V2));
        eq("label.bad", "", Comments.reportLabel("cards", "bad"));
    }

    // ---- source guards: card on every screen, stock + United ledger untouched ---------------------------

    static void sources() throws Exception {
        String ma = read("src/space/appplayground/app/MainActivity.java");
        String rr = read("src/space/appplayground/app/ReportRenderers.java");
        String uk = read("src/space/appplayground/app/UiKit.java");
        String rk = read("src/space/appplayground/app/ReportKit.java");
        String us = read("src/space/appplayground/app/UnitedScreen.java");
        String ac = read("src/space/appplayground/app/ApiClient.java");
        String os = read("src/space/appplayground/app/OffersScreen.java");
        String cc = read("src/space/appplayground/app/CommentCard.java");
        // Card mounted on the scroll path (all lanes incl. stock + United), travel and the cards list footer.
        ok("src.card.generic", ma.contains("addCommentCard(body, laneId, selectedRow);"));
        ok("src.card.travel", ma.contains("addCommentCard(body, \"travel\""));
        ok("src.card.cards", ma.contains("OffersScreen.build(this, selectedRow, cardsToday, wide, offersState, cardsHeader, cardsFooter)"));
        ok("src.offers.footer", os.contains("lv.addFooterView(footer, null, false);"));
        // Network off the UI thread; drafts kept.
        ok("src.card.bg", cc.contains("host.bg().execute(") && cc.contains("host.ui().post("));
        ok("src.card.drafts", cc.contains("DRAFTS.put(") && cc.contains("Never lose typed text"));
        ok("src.api", ac.contains("listComments(") && ac.contains("addComment(") && ac.contains("resolveComment("));
        // Stock: v2.6.2 grid path unchanged.
        ok("src.stock.grid", rr.contains("addKpiGrid(ctx, root, accViews, wide ? 3 : 2, 8);"));
        ok("src.uikit.cell.unchanged", uk.contains("0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);\n        if (!first) lp.leftMargin = dp(ctx, gapDp);")
                || uk.contains("0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);\r\n        if (!first) lp.leftMargin = dp(ctx, gapDp);"));
        // United ledger keeps its own grid.
        ok("src.united.grid", us.contains("UiKit.addGridCell(ctx, row, kpi(ctx, kpis.get(i + j)), 10, j == 0);"));
        // Non-stock: equal-size grids and no unbalanced 5-column / N-column rows.
        ok("src.equal.cell", uk.contains("0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);"));
        ok("src.kit.foldcols", rk.contains("FoldGrid.kpiCols(kpis.size(), wide)") && rk.contains("UiKit.equalGrid("));
        ok("src.no.5col", !rr.contains("wide ? 5 : 2"));
        ok("src.no.vkcols", !rr.contains("wide ? vk.size() : 2"));
    }
}
