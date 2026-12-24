package space.appplayground.app;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-304 v2.6.6: source-level layout guards for the native modern Return Track (no Android
 * runtime in the unit tests). Reads the real sources from src/ and checks:
 *  - renderReturns: 4 KPI tiles from ReturnDecisions, Open / Paid / Archived sections, cards in
 *    UiKit.equalGrid (equal width + equal height per row; 2 columns unfolded, 1 folded);
 *  - each open card gets Paid + Archive (only on the latest report) and Edit timeline;
 *  - Paid + Archive: side by side, equal width, >= 44dp, United colours, labels;
 *  - Paid dialog: Date paid REQUIRED (Save disabled until set, never sent without it),
 *    optional Card with suggestions, optional original-payment-method checkbox;
 *  - Archive dialog: "What happened?" notes;
 *  - success moves the card (local decision + refresh), failure keeps it with an error;
 *  - discrepancy flag vs "Unverified (OnePay)" chip; MainActivity passes the host.
 */
public class ReturnLayoutTest {
    private static int passed = 0;

    private static void ok(String name, boolean cond) {
        if (!cond) throw new AssertionError(name + " FAILED");
        passed++;
    }

    private static String src(String name) throws Exception {
        File f = new File("src/space/appplayground/app/" + name);
        if (!f.exists()) f = new File("native-v2/src/space/appplayground/app/" + name);
        if (!f.exists()) throw new AssertionError("source not found: " + name);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }

    private static String body(String s, String sig) {
        int i = s.indexOf(sig);
        if (i < 0) throw new AssertionError("method not found: " + sig);
        int b = s.indexOf('{', i), depth = 0;
        for (int j = b; j < s.length(); j++) {
            char c = s.charAt(j);
            if (c == '{') depth++;
            else if (c == '}' && --depth == 0) return s.substring(b, j + 1);
        }
        throw new AssertionError("unbalanced: " + sig);
    }

    private static int count(String s, String needle) {
        int n = 0;
        for (int i = s.indexOf(needle); i >= 0; i = s.indexOf(needle, i + 1)) n++;
        return n;
    }

    public static void main(String[] args) throws Exception {
        String rr = src("ReportRenderers.java");
        String render = body(rr, "public static void renderReturns(");
        ok("render.kpis", render.contains("ReportKit.kpiGrid(ctx, ReturnDecisions.kpis(t), wide)"));
        ok("render.split", render.contains("ReturnDecisions.split(all, owner, local)"));
        ok("render.sections", render.contains("\"Open returns\"") && render.contains("\"Paid\"") && render.contains("\"Archived\""));
        ok("render.onlyLatestDecides", render.contains("final boolean canDecide = isLatest && host != null"));
        ok("render.paidArchivedReadOnly", count(render, "returnGrid(ctx, split.paid, all, owner, local, row, false") == 1
                && count(render, "returnGrid(ctx, split.archived, all, owner, local, row, false") == 1);
        ok("render.status", render.contains("ReturnPanel.statusLine(ctx)"));
        ok("render.noTable", !render.contains("ReportKit.table("));
        ok("render.discrepancyNotice", render.contains("t.discrepancyCount > 0"));

        String grid = body(rr, "private static View returnGrid(");
        ok("grid.equal", grid.contains("UiKit.equalGrid(ctx, cards, FoldGrid.sectionCols(2, wide), 12)"));
        ok("grid.actionsOpenOnly", grid.contains("canDecide && d == null") && grid.contains("ReturnPanel.actions(ctx, host, row, item, today)"));
        ok("grid.editTimeline", grid.contains("showReturnEditDialog(ctx, row, item"));
        ok("grid.ordered", grid.contains("ReturnDecisions.ordered(list)"));

        String card = body(rr, "static LinearLayout buildReturnCard(");
        ok("card.flags", card.contains("ReturnDecisions.flags(item)"));
        ok("card.onepayChip", card.contains("ReturnDecisions.ONEPAY_LABEL, \"warn\""));
        ok("card.discChip", card.contains("\"\\u26A0 Discrepancy\", \"bad\""));
        // OnePay never renders the discrepancy box: the onepay branch is the else of discrepancy.
        int di = card.indexOf("if (f.discrepancy) {"), oi = card.indexOf("} else if (f.onepay && !f.note.isEmpty())");
        ok("card.onepayNotDiscrepancy", di > 0 && oi > di);
        ok("card.stages2x2", card.contains("UiKit.equalGrid(ctx, st, 2, 6)"));
        ok("card.actionsBottom", card.indexOf("c.addView(spacer") < card.indexOf("c.addView(decisionActions"));
        ok("card.decisionDetails", card.contains("\"Date paid\"") && card.contains("\"Card\"") && card.contains("ReturnDecisions.ARCHIVE_PROMPT"));
        ok("card.editMin44", card.contains("edit.setMinHeight(UiKit.dp(ctx, 44))"));

        String pp = src("ReturnPanel.java");
        String btn = body(pp, "static TextView button(");
        Matcher mh = Pattern.compile("setMinHeight\\(UiKit\\.dp\\(ctx, (\\d+)\\)\\)").matcher(btn);
        ok("btn.minHeight", mh.find() && Integer.parseInt(mh.group(1)) >= 44);
        Matcher mm = Pattern.compile("setMinimumHeight\\(UiKit\\.dp\\(ctx, (\\d+)\\)\\)").matcher(btn);
        ok("btn.minimumHeight", mm.find() && Integer.parseInt(mm.group(1)) >= 44);
        ok("btn.paidFill", btn.contains("primary ? ReportKit.BLUE : Color.WHITE"));
        ok("btn.archiveOutline", btn.contains("primary ? ReportKit.BLUE : 0xFFCBD5E1"));
        String acts = body(pp, "static View actions(");
        ok("acts.equalWidth", count(acts, "new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)") == 2);
        ok("acts.sideBySide", acts.contains("ReportKit.hbox(ctx)") && acts.contains("bar.addView(paid, a)") && acts.contains("bar.addView(arch, b)"));
        ok("acts.labels", acts.contains("\"Paid\"") && acts.contains("\"Archive\"") && !acts.contains("\"Approve\"") && !acts.contains("\"Deny\""));
        ok("acts.open", acts.contains("showPaidDialog(ctx, host, row, item, today)") && acts.contains("showArchiveDialog(ctx, host, row, item, today)"));

        String paid = body(pp, "static void showPaidDialog(");
        ok("paid.dateRequiredLabel", paid.contains("label(ctx, \"Date paid\", \"required\", true)"));
        ok("paid.saveDisabledInitially", paid.contains("setSaveEnabled(save, false); // Date paid is required."));
        ok("paid.enabledAfterDate", paid.contains("setSaveEnabled(save, S.pending == null)"));
        ok("paid.neverWithoutDate", paid.contains("if (date[0] == null)") && paid.indexOf("if (date[0] == null)") < paid.indexOf("decide(ctx, host, row, item, ReturnDecisions.PAID"));
        ok("paid.datePicker", paid.contains("new DatePickerDialog(") && paid.contains("setMaxDate("));
        ok("paid.cardOptional", paid.contains("label(ctx, \"Card\", \"optional\", false)"));
        ok("paid.cardSuggestions", paid.contains("ReturnDecisions.cardOptions("));
        ok("paid.origCheckbox", paid.contains("orig.setText(ReturnDecisions.ORIGINAL_METHOD_LABEL)"));
        String arch = body(pp, "static void showArchiveDialog(");
        ok("archive.prompt", arch.contains("ReturnDecisions.ARCHIVE_PROMPT"));
        ok("archive.decide", arch.contains("ReturnDecisions.ARCHIVE"));

        String decide = body(pp, "private static void decide(");
        ok("decide.localValidation", decide.indexOf("ReturnDecisions.payload(") < decide.indexOf("host.bg().execute("));
        ok("decide.api", decide.contains("host.api().decideReturn("));
        ok("decide.successMoves", decide.contains("S.local.put(id, d)") && decide.contains("host.refresh()"));
        ok("decide.failKeeps", decide.contains("ReturnDecisions.errorMessage(") && decide.contains("setSaveEnabled(save, true)"));
        ok("decide.expired", decide.contains("host.onSessionExpired()"));

        String api = src("ApiClient.java");
        String dr = body(api, "public ReturnDecisions.Result decideReturn(");
        ok("api.path", dr.contains("request(\"POST\", ReturnDecisions.PATH, body, true)"));
        ok("api.payload", dr.contains("ReturnDecisions.payload("));
        ok("api.auth", dr.contains("checkAuth(r)"));

        String main = src("MainActivity.java");
        ok("main.host", main.contains("private final ReturnPanel.Host returnHost"));
        ok("main.passesHost", main.contains("}, returnHost);"));
        ok("main.refresh", body(main, "@Override public void refresh()").contains("fetchLane(\"returns\", false)"));
        ok("noWebView", !pp.contains("android.webkit") && !rr.contains("android.webkit"));

        System.out.println("RETURN_LAYOUT_TESTS_PASSED count=" + passed);
    }
}
