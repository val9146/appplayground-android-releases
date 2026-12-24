package space.appplayground.app;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-297 fix2 v2.6.5: source-level layout guards for the native Usage Ops proposal card
 * (no Android runtime in the unit tests). Reads the real sources from src/ (the build runs
 * the tests from native-v2/) and checks:
 *  - the header row holds only the rank circle + title (no approval_needed badge in it),
 *  - the title gets weight 1 (full remaining width), the badge is its own multi-line row,
 *  - the "Estimated credit savings" row is unconditional,
 *  - Approve / Deny are side by side, equal width, >= 44dp, United colours,
 *  - day/rolling usage reports get the actions (renderUsage passes the host).
 */
public class ProposalLayoutTest {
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

    /** Body of the method that starts at {@code sig} (brace matched). */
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
        String card = body(rr, "private static View proposalCard(");

        // Header row = rank + title only.
        ok("head.twoChildren", count(card, "head.addView(") == 2);
        ok("head.rank", card.contains("head.addView(n,"));
        ok("head.title", card.contains("head.addView(t, tlp)"));
        ok("head.noBadge", !Pattern.compile("head\\.addView\\([^;]*badge", Pattern.CASE_INSENSITIVE).matcher(card).find());
        ok("title.weight1", card.contains("tlp = ReportKit.weight(1f)"));
        ok("head.addedFullWidth", card.contains("c.addView(head, UiKit.matchWrap(0))"));

        // Badge: own line under the title, multi-line, never ellipsized.
        ok("badge.ownRow", card.contains("c.addView(badge, blp)"));
        ok("badge.multiLine", card.contains("badge.setSingleLine(false)"));
        ok("badge.maxLines", card.contains("badge.setMaxLines(Integer.MAX_VALUE)"));
        ok("badge.noEllipsize", card.contains("badge.setEllipsize(null)"));
        ok("badge.wrapWidth", card.contains("new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)"));
        ok("badge.afterHead", card.indexOf("c.addView(head") < card.indexOf("c.addView(badge"));

        // Estimated credit savings: always shown.
        int est = card.indexOf("\"Estimated credit savings\"");
        ok("est.present", est > 0);
        ok("est.savingsLine", card.contains("ProposalId.savingsLine(p.opt(\"est_credit_savings\"))"));
        String before = card.substring(card.lastIndexOf('\n', card.lastIndexOf('\n', est) - 1), est);
        ok("est.unconditional", !before.contains("if ("));
        ok("est.notInRest", card.contains("\"id\", \"est_credit_savings\""));

        // Actions at the bottom of the card.
        ok("actions.bottom", card.lastIndexOf("c.addView(actions") > card.indexOf("ReportKit.kvList"));

        // renderUsage wires Approve / Deny through ProposalPanel.
        String usage = body(rr, "public static void renderUsage(final Context ctx, LinearLayout root, Models.ReportRow row, final boolean wide,");
        ok("usage.fill", usage.contains("ProposalPanel.fill("));
        ok("usage.mount", usage.contains("ProposalPanel.mount(ph, row)"));
        ok("usage.awaitingKpi", usage.contains("ReportDesign.usageKpis(x, awaiting)"));
        String main = src("MainActivity.java");
        ok("main.passesHost", main.contains("ReportRenderers.renderUsage(this, body, selectedRow, wide, proposalHost)"));

        // Buttons.
        String pp = src("ProposalPanel.java");
        String btn = body(pp, "private static TextView button(");
        Matcher mh = Pattern.compile("setMinHeight\\(UiKit\\.dp\\(ctx, (\\d+)\\)\\)").matcher(btn);
        ok("btn.minHeight", mh.find() && Integer.parseInt(mh.group(1)) >= 44);
        Matcher mm = Pattern.compile("setMinimumHeight\\(UiKit\\.dp\\(ctx, (\\d+)\\)\\)").matcher(btn);
        ok("btn.minimumHeight", mm.find() && Integer.parseInt(mm.group(1)) >= 44);
        ok("btn.approveFill", btn.contains("primary ? ReportKit.BLUE : Color.WHITE") && src("ReportKit.java").contains("BLUE = 0xFF005DAA"));
        ok("btn.denyOutline", btn.contains("primary ? ReportKit.BLUE : 0xFFCBD5E1"));
        ok("btn.textColors", btn.contains("primary ? Color.WHITE : 0xFF334155"));
        ok("btn.bold", btn.contains(", true);") );
        ok("btn.radius12", btn.contains("0xFFCBD5E1, 12)"));
        String acts = body(pp, "static View actions(");
        ok("acts.equalWidth", count(acts, "new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)") == 2);
        ok("acts.sideBySide", acts.contains("ReportKit.hbox(ctx)") && acts.contains("row.addView(ok, a)") && acts.contains("row.addView(no, b)"));
        ok("acts.labels", acts.contains("\"Approve\"") && acts.contains("\"Deny\""));

        // Success removes the card, failure keeps it.
        String decide = body(pp, "private static void decide(");
        ok("decide.successHides", decide.contains("s.decided.add(id)"));
        ok("decide.failKeeps", decide.contains("ProposalId.errorMessage(") && decide.contains("s.pending.remove(id)"));

        System.out.println("PROPOSAL_LAYOUT_TESTS_PASSED count=" + passed);
    }
}
