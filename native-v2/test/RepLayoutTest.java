package space.appplayground.app;

import java.io.File;
import java.nio.file.Files;
import java.security.MessageDigest;

/**
 * PB-338 source guards (run from native-v2):
 * - MainActivity routes lane "rep" to RepReport (own repSide state, rows passed for the archive).
 * - Every other lane's case and every shared component is byte-identical to live 2.6.10
 *   once the rep-only hunks are taken out (SHA-256 of the 2.6.10 sources, CRLF normalised).
 * - RepReport is built from the claims components only (no colour literals of its own).
 * - Health PDF export (PB-336, ShareFileProvider) is intact; version is 2.6.11 / 21.
 */
public class RepLayoutTest {
    private static int passed = 0;

    private static void ok(String name, boolean cond) {
        if (!cond) throw new AssertionError(name + " FAILED");
        passed++;
    }

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(name + " FAILED: expected=" + expected + " actual=" + actual);
        passed++;
    }

    static String read(String p) throws Exception {
        return new String(Files.readAllBytes(new File(p).toPath()), "UTF-8").replace("\r\n", "\n");
    }

    static String src(String name) throws Exception { return read("src/space/appplayground/app/" + name + ".java"); }

    static String sha(String s) throws Exception {
        byte[] d = MessageDigest.getInstance("SHA-256").digest(s.getBytes("UTF-8"));
        StringBuilder sb = new StringBuilder();
        for (byte b : d) sb.append(String.format("%02x", b));
        return sb.toString();
    }

    /** Removes s[from .. to) where from = indexOf(start), to = indexOf(end, from). */
    static String cut(String s, String start, String end) {
        int a = s.indexOf(start);
        if (a < 0) throw new AssertionError("cut start not found: " + start);
        int b = s.indexOf(end, a);
        if (b < 0) throw new AssertionError("cut end not found: " + end);
        return s.substring(0, a) + s.substring(b);
    }

    // SHA-256 of the live 2.6.10 (versionCode 20) sources this staging copy started from.
    static final String H_MAIN = "f613bea4a6136f694e59564816b745e7c9bda51d204ea94685cc783df369514f";
    static final String H_SWITCH = "0e373c82f1759efd5be88b3a5a9c0c71705c618e4744e35aaa6da5a4128318c8";
    static final String H_RENDERERS = "ddf7b67a2e8db4a2744cae7472e434c9a9bcd6bc6990c372eaffb0cd6d773bb1";
    static final String H_KIT = "fe58ae14158f12dcd12140f55738e290c770ab681829af21cfa2a360563c7197";
    static final String H_MODELS = "ec2355bdfbc531458dd19f48e8f739c2c236faac67a4cbf028e1138b7b34f3be";
    static final String H_COMMENTS = "4bb9b1f56e9d45987ab2ad8ec8fc174ae0a35c3f42408a374bcda770943db4ab";
    static final String[][] UNCHANGED = {
            {"LedgerList", "59eda39f727e975992747f77ef01ccb2b53c58ef547f326a7b6a21f7155a9abe"},
            {"UiKit", "96fe05808b53de2be47892a2a043b61fdb672fbb9d912023a71217d4b63ca549"},
            {"ReportDesign", "b5e003b09a3a0e2af8aabb19a7bcda04eff0d58f944a3eec2483eb4503d7b0ad"},
            {"LedgerModel", "414e5058bd8da1a6e99b976b85531110e95489d2f3543c8b5c2a5321a76f4b9a"},
            {"FoldGrid", "d75b4024410a7ff91111df969c630e3f95d1cea2d89f62cab8bb741599e6c986"},
            {"GenericRenderer", "b9117ccc801caba437c7e8853263c859c026ede7387719a23f3e316ae05d63ae"},
            {"ApiClient", "fac3635dcd55b23481f3390bc6ec693204851c4e8a08bb7f60fdf1c6b51ee21f"},
            {"ShareFileProvider", "8814cd1d3102518198848c9d3e4230958fd9612180ce65f6d5217cb327c46ed5"},
            {"CommentCard", "fe918dc46e7985d90e50c9cd20f0fe05912399484a725a84bb31458f606c895c"},
    };

    static final String REP_CASE_START = "            case \"rep\":\n";
    static final String DEFAULT_CASE = "            default:\n                ReportRenderers.renderGeneric(this, body, laneId, selectedRow, wide);";
    static final String REP_FIELD = "    /** PB-338: Website Analytics \"This week\" (active) / \"Archive\" (archived) toggle; own state, not claimsSide / settleSide. */\n"
            + "    private String repSide = Models.SIDE_ACTIVE;\n";

    public static void main(String[] args) throws Exception {
        String main = src("MainActivity");

        // ---- MainActivity routes "rep" to the new renderer.
        int sw = main.indexOf("        switch (laneId) {\n            case \"stock\":");
        int end = main.indexOf("        // PB-291: universal comment card at the bottom", sw);
        ok("main.switch.found", sw > 0 && end > sw);
        String block = main.substring(sw, end);
        int rc = block.indexOf(REP_CASE_START);
        ok("main.case.rep", rc > 0);
        String repCase = block.substring(rc, block.indexOf("            default:", rc));
        ok("main.rep.render", repCase.contains("RepReport.render(this, body, rows, selectedRow, wide, repSide,"));
        ok("main.rep.isRep", repCase.contains("RepModel.isRep(selectedRow)"));
        ok("main.rep.ownState", repCase.contains("repSide = Models.SIDE_ARCHIVED.equals(side)") && !repCase.contains("claimsSide")
                && !repCase.contains("settleSide") && repCase.contains("rerenderDetailKeepScroll()"));
        ok("main.rep.beforeDefault", block.indexOf(REP_CASE_START) < block.indexOf(DEFAULT_CASE));
        ok("main.repSide.field", main.contains(REP_FIELD));
        // Other lanes' cases unchanged: the switch minus the rep case is the 2.6.10 switch.
        eq("main.switch.otherCasesUnchanged", H_SWITCH, sha(cut(block, REP_CASE_START, "            default:")));
        // The whole MainActivity minus the two rep hunks is the 2.6.10 file (comment card, header, PDF export...).
        String mainBase = cut(main, REP_CASE_START, "            default:\n                ReportRenderers.renderGeneric(this, body, laneId, selectedRow, wide);").replace(REP_FIELD, "");
        eq("main.onlyRepHunks", H_MAIN, sha(mainBase));
        ok("main.header.allDesignLanes", main.contains("boolean designLane = !\"stock\".equals(laneId) && !\"united\".equals(laneId);"));
        ok("main.commentCard", main.contains("addCommentCard(body, laneId, selectedRow);"));

        // ---- Shared components render exactly as before for every other lane.
        String rr = src("ReportRenderers");
        String rrBase = cut(rr, "    /**\n     * PB-338: Website Analytics \"This week (n)\"", "    /** Picks a side (\"active\" / \"archived\"). */");
        eq("renderers.onlyRepSegment", H_RENDERERS, sha(rrBase));
        ok("renderers.claimsSegment.unchanged", rr.contains("segmentToggle(ctx, side, \"Active\", activeN, \"Archived\", archivedN, \"claim\", actions::onClaimsSide)"));
        ok("renderers.repSegment", rr.contains("segmentToggle(ctx, side, \"This week\", weekN, \"Archive\", archiveN, \"row\", listener)"));
        String kit = src("ReportKit");
        ok("kit.eyebrow.rep", kit.contains("\"LIVING PAGE · \" + Models.laneEyebrow(lane)"));
        eq("kit.onlyEyebrow", H_KIT, sha(kit.replace("Models.laneEyebrow(lane)", "Models.laneSubtitle(lane)")));
        String models = src("Models");
        String modelsBase = models
                .replace("Robo 2; \"travel\" = PB-281 Travel Reports, Travel Bot; \"rep\" = PB-334\n     * Website Analytics, Rep Bot). Any other unknown",
                        "Robo 2; \"travel\" = PB-281 Travel Reports, Travel Bot). Any other unknown")
                .replace("\"usage\", \"travel\", \"rep\");", "\"usage\", \"travel\");")
                .replace("            case \"rep\": return \"Website Analytics\";\n", "")
                .replace("            case \"rep\": return \"Analytics\";\n", "")
                .replace("            case \"rep\": return \"Rep Bot\";\n", "");
        modelsBase = cut(modelsBase, "\n    /**\n     * PB-338: eyebrow after", "\n    public static String humanLabel(String key) {");
        eq("models.onlyRepHunks", H_MODELS, sha(modelsBase));
        eq("comments.onlyRepHunk", H_COMMENTS, sha(src("Comments").replace("            case \"rep\": return \"Rep Bot\";\n", "")));
        for (String[] u : UNCHANGED) eq("unchanged." + u[0], u[1], sha(src(u[0])));

        // ---- RepReport reuses the claims components; nothing of its own.
        String rep = src("RepReport");
        for (String c : new String[]{"ReportKit.kpiGrid(ctx, RepModel.totalKpis(x), wide)", "ReportRenderers.repSegment(",
                "RepModel.viewKpis(", "ReportKit.section(ctx, \"THIS WEEK\"", "ReportKit.section(ctx, \"ARCHIVE\"",
                "LedgerList.build(ctx, list, repLedger(", "LedgerList.pillCell(", "LedgerList.moneyCell(", "LedgerList.caseCell(",
                "cfg.filterKey = RepModel.K_KIND", "cfg.groups = RepModel.weekGroups(list)", "cfg.groupInfo = RepModel::groupInfo",
                "ReportKit.more(ctx, \"More details\"", "empty.setGravity(Gravity.CENTER)"})
            ok("rep.uses." + c, rep.contains(c));
        ok("rep.noColorLiterals", !rep.contains("0xFF") && !rep.contains("Color.") && !rep.contains("setTextSize"));
        ok("rep.noClaimsState", !rep.contains("claimsSide") && !rep.contains("settleSide") && !rep.contains("ClaimsUiState"));
        for (String s : new String[]{"\"CLOUDFLARE\"", "\"New content published this week\"", "\"Profiles added\"", "\"TOP 10 GOAL\"",
                "{\"headline\", \"Headline\"}", "{\"notes\", \"Notes\"}"})
            ok("rep.section." + s, rep.contains(s));

        // ---- Health PDF export (PB-336) intact; version 2.6.11 / 21.
        ok("pdf.share", main.contains("ShareFileProvider.contentUri(res.shareName)") && main.contains("exportHealthPdf(healthRow)"));
        String mf = read("AndroidManifest.xml");
        ok("pdf.provider", mf.contains("android:name=\"space.appplayground.app.ShareFileProvider\""));
        ok("version.code", mf.contains("android:versionCode=\"21\"") && !mf.contains("android:versionCode=\"20\""));
        ok("version.name", mf.contains("android:versionName=\"2.6.11\""));
        String cc = read("../android-build/compile-check.ps1");
        ok("version.compileCheck", cc.contains("$VersionCode = 21") && cc.contains("$VersionName = '2.6.11'"));
        System.out.println("REP_LAYOUT_TESTS_PASSED count=" + passed);
    }
}
