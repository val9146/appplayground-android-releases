package space.appplayground.app;

import org.json.JSONObject;

import java.util.Set;

/**
 * PB-297 fix1 v2.6.5: proposal ids must equal the server's proposal-id.js exactly.
 * Expected values were produced by running proposal-id.js (Node) on the same inputs.
 */
public class ProposalIdTest {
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

    private static JSONObject p(String id, String title) throws Exception {
        JSONObject o = new JSONObject();
        if (id != null) o.put("id", id);
        if (title != null) o.put("proposal", title);
        return o;
    }

    public static void main(String[] args) throws Exception {
        dec22();
        explicit();
        normalization();
        unicode();
        paths();
        parsing();
        messages();
        savings();
        System.out.println("PROPOSAL_ID_TESTS_PASSED count=" + passed);
    }

    // The three real Dec 22 proposals (no id field) and their server-derived ids.
    static void dec22() throws Exception {
        eq("dec22.1", "p-1f3ufdnvaxi", ProposalId.of(p(null,
                "Keep Program Bot chats batched and route heavy work directly to Polina's Mac mini or BOT-PC")));
        eq("dec22.2", "p-0xqkzrkdgan", ProposalId.of(p(null,
                "Batch Email Bot's event-triggered Gmail inbox sweep into scheduled runs")));
        eq("dec22.3", "p-20amu70aq7w", ProposalId.of(p(null,
                "Audit and trim recurring bot-to-bot wakes and daily scheduled checks under the Todoist cadence")));
        // Full report object with the long string approval_needed etc. still resolves the same.
        JSONObject full = new JSONObject()
                .put("approval_needed", "No routine edit needed; Val and fleet bots apply directly")
                .put("proposal", "Keep Program Bot chats batched and route heavy work directly to Polina's Mac mini or BOT-PC")
                .put("savings", 0);
        eq("dec22.full", "p-1f3ufdnvaxi", ProposalId.of(full));
    }

    static void explicit() throws Exception {
        eq("explicit.plain", "batch-nightly", ProposalId.of(p("batch-nightly", "Anything")));
        eq("explicit.trim", "batch_2", ProposalId.of(p("  batch_2  ", "x")));
        eq("explicit.trimmed2", "my-id_1", ProposalId.of(p(" my-id_1 ", "x")));
        eq("explicit.64", repeat('a', 64), ProposalId.of(p(repeat('a', 64), "x")));
        String dx = ProposalId.derived("x");
        eq("derived.x", "p-049fp6jq86t", dx);
        eq("explicit.leadingDash", dx, ProposalId.of(p("-bad", "x")));
        eq("explicit.space", ProposalId.derived("Batch nightly jobs"), ProposalId.of(p("bad id!", "Batch nightly jobs")));
        eq("explicit.empty", ProposalId.derived("Batch nightly jobs"), ProposalId.of(p("", "Batch nightly jobs")));
        eq("explicit.65", dx, ProposalId.of(p(repeat('a', 65), "x")));
        eq("explicit.number", dx, ProposalId.of(new JSONObject().put("id", 5).put("proposal", "x")));
        eq("explicit.none", "p-0wvjl67o803", ProposalId.of(new JSONObject()));
        eq("explicit.nullObj", "p-0wvjl67o803", ProposalId.of(null));
        eq("explicit.nullTitle", "p-0wvjl67o803", ProposalId.of(new JSONObject().put("proposal", JSONObject.NULL)));
    }

    static void normalization() throws Exception {
        String d = ProposalId.derived("Batch nightly jobs");
        ok("norm.shape", d.matches("^p-[0-9a-z]{11}$"));
        for (String v : new String[]{"batch nightly jobs", "  Batch   Nightly, jobs! ", "BATCH\u2014NIGHTLY\u2014JOBS", "\uFF22\uFF41\uFF54\uFF43\uFF48 nightly jobs"})
            eq("norm.same." + v, d, ProposalId.derived(v));
        ok("norm.diff", !d.equals(ProposalId.derived("Batch weekly jobs")));
        eq("norm.text", "a b c", ProposalId.normalizeTitle("  A.B -- c  "));
        eq("norm.blank", "p-0wvjl67o803", ProposalId.derived("  "));
        eq("norm.empty", "p-0wvjl67o803", ProposalId.derived(""));
    }

    static void unicode() {
        eq("uni.mixed", "p-03gedf6xu5m", ProposalId.derived("\u00DCn\u00EFcode \u2014 Stra\u00DFe \u00BD \uFB01x!!"));
        eq("uni.turkish.greek", "p-27p54ywe3bf", ProposalId.derived("\u0130stanbul \u03A3\u0391\u03A3"));
        eq("uni.emoji", "p-1p13ryijini", ProposalId.derived("emoji \uD83D\uDE00 test 42"));
    }

    static void paths() {
        eq("path.decisions", "/api/reports/usage/2026-12-22/weekly/proposals/decisions",
                ProposalId.decisionsPath("usage", "day/2026-12-22/weekly"));
        eq("path.decision", "/api/reports/usage/2026-12-22/weekly/proposals/decision",
                ProposalId.decisionPath("usage", "day/2026-12-22/weekly"));
        eq("path.rolling", "/api/reports/usage/2026-12-22/weekly/proposals/decisions",
                ProposalId.decisionsPath("usage", "rolling/2026-12-22/weekly"));
        eq("path.month", null, ProposalId.decisionsPath("usage", "month/2026-12/weekly"));
        eq("path.otherLane", null, ProposalId.decisionsPath("stock", "day/2026-12-22/weekly"));
        eq("path.badDate", null, ProposalId.decisionsPath("usage", "day/2026-1-22/weekly"));
        eq("path.trip", null, ProposalId.decisionsPath("usage", "day/2026-12-22/weekly/x"));
        eq("path.null", null, ProposalId.decisionsPath("usage", null));
        eq("path.enc", "/api/reports/usage/2026-12-22/a%20b/proposals", ProposalId.basePath("usage", "day/2026-12-22/a b"));
    }

    static void parsing() throws Exception {
        JSONObject pl = new JSONObject(ProposalId.payload("p-1f3ufdnvaxi", "approve"));
        eq("payload.id", "p-1f3ufdnvaxi", pl.getString("proposal_id"));
        eq("payload.dec", "approve", pl.getString("decision"));
        eq("payload.keys", 2, pl.length());
        ok("valid.approve", ProposalId.validDecision("approve"));
        ok("valid.deny", ProposalId.validDecision("deny"));
        ok("valid.other", !ProposalId.validDecision("Approve"));
        Set<String> s = ProposalId.parseDecided("{\"report_key\":\"day/2026-12-22/weekly\",\"decided_ids\":[\"a\",\"p-0xqkzrkdgan\",5],\"decisions\":[]}");
        eq("decided.size", 2, s.size());
        ok("decided.has", s.contains("p-0xqkzrkdgan"));
        eq("decided.missing", 0, ProposalId.parseDecided("{}").size());
        ProposalId.Result r = ProposalId.parseResult("{\"created\":true,\"proposal_id\":\"p-1\",\"decision\":{\"decision\":\"deny\"}}", "x", "approve");
        ok("result.created", r.created);
        eq("result.id", "p-1", r.proposalId);
        eq("result.dec", "deny", r.decision);
        r = ProposalId.parseResult("{\"created\":false}", "fallback", "approve");
        ok("result.notCreated", !r.created);
        eq("result.fallbackId", "fallback", r.proposalId);
        eq("result.fallbackDec", "approve", r.decision);
    }

    static void messages() {
        eq("msg.approve", "Approved \u201CT\u201D. Sent to Usage Ops to implement.",
                ProposalId.successMessage("T", "approve", new ProposalId.Result(true, "a", "approve")));
        eq("msg.deny", "Denied \u201CT\u201D. Usage Ops has been notified.",
                ProposalId.successMessage("T", "deny", new ProposalId.Result(true, "a", "deny")));
        eq("msg.already", "\u201CT\u201D was already approved.",
                ProposalId.successMessage("T", "deny", new ProposalId.Result(false, "a", "approve")));
        eq("msg.err404", "Could not approve \u201CT\u201D. This proposal is no longer in the report; refresh.",
                ProposalId.errorMessage("T", "approve", 404, "Proposal not found"));
        eq("msg.errNet", "Could not deny \u201CT\u201D. Check your connection and try again.",
                ProposalId.errorMessage("T", "deny", 0, null));
        eq("awaiting.1", "1 proposal awaiting review", ProposalId.awaiting(1));
        eq("awaiting.3", "3 proposals awaiting review", ProposalId.awaiting(3));
        eq("awaiting.0", "0 proposals awaiting review", ProposalId.awaiting(0));
    }

    static void savings() throws Exception {
        eq("est.obj", "12 credits/week", ProposalId.savingsText(new JSONObject().put("value", 12).put("unit", "credits/week")));
        eq("est.pct", "8% of weekly limit", ProposalId.savingsText(new JSONObject().put("value", 8).put("unit", "% of weekly limit")));
        eq("est.dec", "4.5 credits", ProposalId.savingsText(new JSONObject().put("value", 4.5).put("unit", "credits")));
        eq("est.text", "about 10 credits", ProposalId.savingsText("  about 10 credits "));
        eq("est.num", "12", ProposalId.savingsText(12));
        eq("est.blank", null, ProposalId.savingsText("   "));
        eq("est.null", null, ProposalId.savingsText(JSONObject.NULL));
        eq("est.missing", null, ProposalId.savingsText(null));
        eq("est.unitOnly", "credits", ProposalId.savingsText(new JSONObject().put("unit", "credits")));
        eq("est.valueOnly", "7", ProposalId.savingsText(new JSONObject().put("value", "7")));
        eq("est.empty", null, ProposalId.savingsText(new JSONObject()));
        eq("est.nan", null, ProposalId.savingsText(Double.NaN));
        // PB-297 fix2: the row is always shown; missing / blank reads "Not estimated" (web text).
        eq("line.missing", "Not estimated", ProposalId.savingsLine(null));
        eq("line.null", "Not estimated", ProposalId.savingsLine(JSONObject.NULL));
        eq("line.blank", "Not estimated", ProposalId.savingsLine("  "));
        eq("line.emptyObj", "Not estimated", ProposalId.savingsLine(new JSONObject()));
        eq("line.value", "12 credits/week", ProposalId.savingsLine(new JSONObject().put("value", 12).put("unit", "credits/week")));
        eq("line.text", "about 10 credits", ProposalId.savingsLine("about 10 credits"));
        // Real Dec 22 proposals carry no est_credit_savings.
        JSONObject dec22 = new JSONObject().put("proposal", "Batch Email Bot's event-triggered Gmail inbox sweep into scheduled runs")
                .put("approval_needed", "Val's exact yes, then Email Bot updates its Gmail sweep trigger").put("savings", 0);
        eq("line.dec22", "Not estimated", ProposalId.savingsLine(dec22.opt("est_credit_savings")));
    }

    private static String repeat(char c, int n) {
        StringBuilder b = new StringBuilder();
        for (int i = 0; i < n; i++) b.append(c);
        return b.toString();
    }
}
