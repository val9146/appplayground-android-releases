package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * PB-304 v2.6.6: Return Track Paid / Archive decision contract (paths, payloads, paid_date
 * required, parsing) + discrepancy / OnePay flags, split, KPIs and card suggestions. Mirrors
 * the server/web module returns-model.js and test/pb304-returns-decisions.test.js.
 * Synthetic data only.
 */
public class ReturnDecisionsTest {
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

    private static void throwsMsg(String name, Runnable r, String contains) {
        try {
            r.run();
        } catch (IllegalArgumentException e) {
            ok(name, e.getMessage() != null && e.getMessage().contains(contains));
            return;
        }
        throw new AssertionError(name + " FAILED: no exception");
    }

    static JSONObject item(String id, double amount, String hitQuicken, String evidence) throws Exception {
        JSONObject o = new JSONObject().put("id", id).put("item", "Item " + id).put("amount", amount)
                .put("requested", "2026-12-10").put("sent", "2026-12-11").put("received", JSONObject.NULL)
                .put("hit_quicken", hitQuicken == null ? JSONObject.NULL : hitQuicken)
                .put("evidence", evidence == null ? JSONObject.NULL : evidence);
        return o;
    }

    public static void main(String[] args) throws Exception {
        contract();
        payloads();
        parsing();
        flags();
        splitAndKpis();
        cards();
        messages();
        System.out.println("RETURN_DECISIONS_TESTS_PASSED count=" + passed);
    }

    static void contract() {
        eq("path", "/api/returns/decision", ReturnDecisions.PATH);
        eq("listPath", "/api/returns/decisions", ReturnDecisions.LIST_PATH);
        ok("valid.paid", ReturnDecisions.validDecision("paid"));
        ok("valid.archive", ReturnDecisions.validDecision("archive"));
        ok("invalid.approve", !ReturnDecisions.validDecision("approve"));
        ok("invalid.null", !ReturnDecisions.validDecision(null));
        eq("label.orig", "Refunded to original payment method (Return Bot will look it up)", ReturnDecisions.ORIGINAL_METHOD_LABEL);
        eq("label.archive", "What happened?", ReturnDecisions.ARCHIVE_PROMPT);
        eq("label.onepay", "Unverified (OnePay)", ReturnDecisions.ONEPAY_LABEL);
        ok("date.ok", ReturnDecisions.validPaidDate("2026-12-22", "2026-12-24"));
        ok("date.today", ReturnDecisions.validPaidDate("2026-12-24", "2026-12-24"));
        ok("date.future", !ReturnDecisions.validPaidDate("2026-12-25", "2026-12-24"));
        ok("date.feb30", !ReturnDecisions.validPaidDate("2026-02-30", null));
        ok("date.month13", !ReturnDecisions.validPaidDate("2026-13-01", null));
        ok("date.us", !ReturnDecisions.validPaidDate("12/22/2026", null));
        ok("date.empty", !ReturnDecisions.validPaidDate("", null));
        ok("date.null", !ReturnDecisions.validPaidDate(null, null));
        ok("date.leap", ReturnDecisions.validPaidDate("2028-02-29", null));
    }

    static void payloads() throws Exception {
        // Paid needs a date: never sent without one.
        throwsMsg("paid.noDate", () -> ReturnDecisions.payload("2026-12-21", "R1", "paid", null, null, false, null, "2026-12-24"), "Date paid is required");
        throwsMsg("paid.emptyDate", () -> ReturnDecisions.payload("2026-12-21", "R1", "paid", "", "Amex", true, null, "2026-12-24"), "Date paid is required");
        throwsMsg("paid.badDate", () -> ReturnDecisions.payload("2026-12-21", "R1", "paid", "2026-02-30", null, false, null, null), "Date paid is required");
        throwsMsg("paid.future", () -> ReturnDecisions.payload("2026-12-21", "R1", "paid", "2026-12-25", null, false, null, "2026-12-24"), "future");
        throwsMsg("paid.fullCard", () -> ReturnDecisions.payload("2026-12-21", "R1", "paid", "2026-12-22", "4111 1111 1111 1111", false, null, null), "last 4");
        throwsMsg("bad.id", () -> ReturnDecisions.payload("2026-12-21", "bad id", "archive", null, null, false, null, null), "Return not found");
        throwsMsg("bad.date", () -> ReturnDecisions.payload("21/12/2026", "R1", "archive", null, null, false, null, null), "Refresh");
        throwsMsg("bad.decision", () -> ReturnDecisions.payload("2026-12-21", "R1", "approve", null, null, false, null, null), "Invalid decision");
        JSONObject p = new JSONObject(ReturnDecisions.payload("2026-12-21", "R146", "paid", "2026-12-22", " Amex Blue Cash Everyday 1111 ", false, "", "2026-12-24"));
        eq("paid.keys", 6, p.length());
        eq("paid.date", "2026-12-21", p.getString("date"));
        eq("paid.id", "R146", p.getString("id"));
        eq("paid.decision", "paid", p.getString("decision"));
        eq("paid.paid_date", "2026-12-22", p.getString("paid_date"));
        eq("paid.card", "Amex Blue Cash Everyday 1111", p.getString("card"));
        eq("paid.orig", false, p.getBoolean("original_payment_method"));
        ok("paid.noNotes", !p.has("notes"));
        JSONObject o = new JSONObject(ReturnDecisions.payload("2026-12-21", "R147", "paid", "2026-12-18", "", true, null, null));
        ok("orig.cardNull", o.isNull("card"));
        eq("orig.flag", true, o.getBoolean("original_payment_method"));
        JSONObject a = new JSONObject(ReturnDecisions.payload("2026-12-21", "R139", "archive", null, null, false, " Vendor kept it ", null));
        eq("archive.keys", 4, a.length());
        eq("archive.notes", "Vendor kept it", a.getString("notes"));
        ok("archive.noPaidDate", !a.has("paid_date") && !a.has("card") && !a.has("original_payment_method"));
        JSONObject a2 = new JSONObject(ReturnDecisions.payload("2026-12-21", "R139", "archive", null, null, false, "  ", null));
        ok("archive.emptyNotesNull", a2.isNull("notes"));
        StringBuilder big = new StringBuilder();
        for (int i = 0; i < 1501; i++) big.append('x');
        throwsMsg("archive.tooLong", () -> ReturnDecisions.payload("2026-12-21", "R139", "archive", null, null, false, big.toString(), null), "too long");
    }

    static void parsing() throws Exception {
        String created = "{\"created\":true,\"item_id\":\"R146\",\"decision\":{\"decision_id\":\"0my25b8jue6fa2d7a87\",\"lane\":\"returns\",\"item_id\":\"R146\",\"vendor\":\"Amazon\",\"amount\":40.0,\"decision\":\"paid\",\"notes\":null,\"paid_date\":\"2026-12-22\",\"card\":\"Amex 1111\",\"original_payment_method\":false,\"decided_at\":\"2026-12-24T22:41:00.000Z\",\"decided_by\":\"owner\",\"status\":\"open\",\"acknowledged_at\":null,\"acknowledgement_note\":null}}";
        ReturnDecisions.Result r = ReturnDecisions.parseResult(created, "R146", "paid");
        ok("res.created", r.created);
        eq("res.item", "R146", r.itemId);
        ok("res.paid", r.decision.isPaid());
        eq("res.paidDate", "2026-12-22", r.decision.paidDate);
        eq("res.card", "Amex 1111", r.decision.card);
        ok("res.open", !r.decision.acknowledged());
        eq("res.notesNull", null, r.decision.notes);
        String again = "{\"created\":false,\"item_id\":\"R139\",\"decision\":{\"item_id\":\"R139\",\"decision\":\"archive\",\"notes\":\"Kept it\",\"paid_date\":null,\"card\":null,\"original_payment_method\":false,\"status\":\"acknowledged\"}}";
        ReturnDecisions.Result r2 = ReturnDecisions.parseResult(again, "R139", "paid");
        ok("res2.notCreated", !r2.created);
        ok("res2.archive", !r2.decision.isPaid());
        eq("res2.notes", "Kept it", r2.decision.notes);
        ok("res2.ack", r2.decision.acknowledged());
        boolean threw = false;
        try { ReturnDecisions.parseResult("{\"created\":true}", "R1", "paid"); } catch (Exception e) { threw = true; }
        ok("res.missingDecisionThrows", threw);
        List<ReturnDecisions.Decision> list = ReturnDecisions.parseList("{\"decisions\":[{\"item_id\":\"R4\",\"decision\":\"archive\"},{\"item_id\":\"R2\",\"decision\":\"paid\",\"paid_date\":\"2026-12-20\"},{\"item_id\":\"R9\",\"decision\":\"maybe\"}]}");
        eq("list.size", 2, list.size());
        eq("list.first", "R4", list.get(0).itemId);
        // Owner copy on the report row (GET /api/returns) wins over local.
        JSONObject owner = new JSONObject().put("R2", new JSONObject().put("notes", "").put("dates", new JSONObject())
                .put("decision", new JSONObject().put("decision", "paid").put("paid_date", "2026-12-20").put("status", "open")))
                .put("R5", new JSONObject().put("notes", "only notes"));
        Map<String, ReturnDecisions.Decision> local = new HashMap<>();
        local.put("R3", ReturnDecisions.parseDecision(new JSONObject().put("decision", "archive"), "R3"));
        eq("of.owner", "2026-12-20", ReturnDecisions.decisionOf(owner, "R2", local).paidDate);
        eq("of.ownerItemId", "R2", ReturnDecisions.decisionOf(owner, "R2", local).itemId);
        ok("of.local", !ReturnDecisions.decisionOf(owner, "R3", local).isPaid());
        eq("of.notesOnly", null, ReturnDecisions.decisionOf(owner, "R5", local));
        eq("of.none", null, ReturnDecisions.decisionOf(owner, "R9", null));
        eq("of.nullOwner", null, ReturnDecisions.decisionOf(null, "R2", null));
    }

    static void flags() throws Exception {
        ReturnDecisions.Flags op = ReturnDecisions.flags(new JSONObject().put("verification", "unverified_onepay"));
        ok("onepay.flag", op.onepay);
        ok("onepay.notDiscrepancy", !op.discrepancy);
        eq("onepay.label", "Unverified (OnePay)", op.verificationLabel);
        ReturnDecisions.Flags op2 = ReturnDecisions.flags(new JSONObject().put("discrepancy",
                new JSONObject().put("note", "OnePay card not linked").put("status", "unverified_onepay")));
        ok("onepay.inDiscrepancyObj", op2.onepay && !op2.discrepancy);
        eq("onepay.note", "OnePay card not linked", op2.note);
        ReturnDecisions.Flags t = ReturnDecisions.flags(new JSONObject().put("discrepancy", "Amex shows $98.10"));
        ok("text.discrepancy", t.discrepancy && !t.onepay);
        eq("text.note", "Amex shows $98.10", t.note);
        ReturnDecisions.Flags n = ReturnDecisions.flags(new JSONObject().put("discrepancy", new JSONObject().put("bot_amount", 5).put("owner_amount", 7)));
        ok("nums.discrepancy", n.discrepancy);
        eq("nums.note", "Return Bot: $5.00 · You: $7.00", n.note);
        ok("resolved.notDiscrepancy", !ReturnDecisions.flags(new JSONObject().put("discrepancy", new JSONObject().put("note", "fixed").put("status", "resolved"))).discrepancy);
        ok("null.none", !ReturnDecisions.flags(new JSONObject().put("discrepancy", JSONObject.NULL)).discrepancy);
        ok("blank.none", !ReturnDecisions.flags(new JSONObject().put("discrepancy", "  ")).discrepancy);
        ok("empty.none", !ReturnDecisions.flags(new JSONObject()).discrepancy && !ReturnDecisions.flags(new JSONObject()).onepay);
        eq("verified.label", "Verified", ReturnDecisions.flags(new JSONObject().put("verification", "verified")).verificationLabel);
        // Both at once: a real discrepancy still flags; OnePay still shown as unverified.
        ReturnDecisions.Flags both = ReturnDecisions.flags(new JSONObject().put("verification", "unverified_onepay").put("discrepancy", "Date differs"));
        ok("both", both.onepay && both.discrepancy);
    }

    static void splitAndKpis() throws Exception {
        JSONArray a = new JSONArray()
                .put(item("R1", 12.50, null, "Refund issued to OnePay CashRewards 2222"))
                .put(item("R2", 40.00, null, "Posted on Amex Blue Cash Everyday 1111"))
                .put(item("R3", 300.00, "2026-12-14", "Posted on Best Buy Visa 3333"))
                .put(item("R4", 10, null, null).put("discrepancy", "Amount differs"))
                .put(item("R5", 1, null, null).put("verification", "unverified_onepay"));
        List<JSONObject> items = ReportDesign.objs(a);
        JSONObject owner = new JSONObject().put("R2", new JSONObject().put("decision", new JSONObject().put("decision", "paid")));
        Map<String, ReturnDecisions.Decision> local = new HashMap<>();
        local.put("R3", ReturnDecisions.parseDecision(new JSONObject().put("decision", "archive"), "R3"));
        ReturnDecisions.Split s = ReturnDecisions.split(items, owner, local);
        eq("split.active", 3, s.active.size());
        eq("split.paid", "R2", s.paid.get(0).optString("id"));
        eq("split.archived", "R3", s.archived.get(0).optString("id"));
        ReturnDecisions.Totals t = ReturnDecisions.totals(items, owner, local);
        eq("t.open", 3, t.openCount);
        eq("t.openAmount", 23.50, t.openAmount);
        eq("t.paid", 1, t.paidCount);
        eq("t.paidAmount", 40.00, t.paidAmount);
        eq("t.archived", 1, t.archivedCount);
        eq("t.disc", 1, t.discrepancyCount);
        List<ReportDesign.Kpi> k = ReturnDecisions.kpis(t);
        eq("kpi.n", 4, k.size());
        eq("kpi.keys", "open,open_amount,paid,archived", k.get(0).key + "," + k.get(1).key + "," + k.get(2).key + "," + k.get(3).key);
        eq("kpi.open", "3", k.get(0).value);
        eq("kpi.openSub", "3 awaiting your decision · 1 discrepancy", k.get(0).sub);
        eq("kpi.amount", "$23.50", k.get(1).value);
        eq("kpi.paidSub", "$40.00 marked paid", k.get(2).sub);
        eq("kpi.archived", "1", k.get(3).value);
        // Order: open first, newest first.
        JSONObject older = item("A", 1, null, null).put("requested", "2026-12-01");
        JSONObject newer = item("B", 1, null, null).put("requested", "2026-12-20");
        JSONObject done = item("C", 1, "2026-12-21", null).put("requested", "2026-12-23");
        List<JSONObject> ord = ReturnDecisions.ordered(java.util.Arrays.asList(older, done, newer));
        eq("order", "B,A,C", ord.get(0).optString("id") + "," + ord.get(1).optString("id") + "," + ord.get(2).optString("id"));
        // Empty report.
        ReturnDecisions.Totals z = ReturnDecisions.totals(ReportDesign.objs(new JSONArray()), null, null);
        eq("empty.open", 0, z.openCount);
        eq("empty.kpi", "$0.00", ReturnDecisions.kpis(z).get(1).value);
    }

    static void cards() throws Exception {
        JSONArray a = new JSONArray()
                .put(item("R1", 1, null, "Refund issued Dec 17, 2026 to OnePay CashRewards 2222 (unlinked)"))
                .put(item("R2", 1, null, "Posted on Amex Blue Cash Everyday 1111 (Dec 19, 2026); Finance verified"))
                .put(item("R3", 1, null, "Posted on Best Buy Visa 3333 (Dec 14, 2026)"))
                .put(item("R4", 1, null, "Refund issued Dec 12, 2026 to closed Amex Blue 44444; expected on Amex Classic Green 5555"))
                .put(item("R5", 1, null, "Posted on Amex Blue Cash Everyday 1111 again"));
        JSONObject owner = new JSONObject().put("R9", new JSONObject().put("decision", new JSONObject().put("decision", "paid").put("card", "Chase Freedom 6666")));
        List<String> c = ReturnDecisions.cardOptions(ReportDesign.objs(a), owner);
        eq("cards", "[Amex Blue 44444, Amex Blue Cash Everyday 1111, Amex Classic Green 5555, Best Buy Visa 3333, Chase Freedom 6666, OnePay CashRewards 2222]", c.toString());
        eq("cards.none", 0, ReturnDecisions.cardOptions(ReportDesign.objs(new JSONArray()), null).size());
    }

    static void messages() throws Exception {
        ReturnDecisions.Result paid = ReturnDecisions.parseResult("{\"created\":true,\"item_id\":\"R1\",\"decision\":{\"decision\":\"paid\",\"paid_date\":\"2026-12-22\",\"original_payment_method\":true}}", "R1", "paid");
        eq("msg.paidOrig", "Marked \"Milk\" paid on Dec 22, 2026. Sent to Return Bot to look up the original payment method.", ReturnDecisions.successMessage("Milk", "paid", paid, "Return Bot"));
        ReturnDecisions.Result paid2 = ReturnDecisions.parseResult("{\"created\":true,\"item_id\":\"R1\",\"decision\":{\"decision\":\"paid\",\"paid_date\":\"2026-12-22\"}}", "R1", "paid");
        eq("msg.paid", "Marked \"Milk\" paid on Dec 22, 2026. Sent to Return Bot to verify.", ReturnDecisions.successMessage("Milk", "paid", paid2, "Return Bot"));
        eq("msg.archive", "Archived \"Milk\". Sent to Return Bot.", ReturnDecisions.successMessage("Milk", "archive", null, "Return Bot"));
        ReturnDecisions.Result dup = ReturnDecisions.parseResult("{\"created\":false,\"item_id\":\"R1\",\"decision\":{\"decision\":\"archive\"}}", "R1", "paid");
        eq("msg.already", "\"Milk\" was already archived.", ReturnDecisions.successMessage("Milk", "paid", dup, "Return Bot"));
        eq("err.400", "Could not mark \"Milk\" paid. Date paid is required", ReturnDecisions.errorMessage("Milk", "paid", 400, "Date paid is required"));
        eq("err.409", "Could not archive \"Milk\". The report changed; refresh and try again.", ReturnDecisions.errorMessage("Milk", "archive", 409, "Refresh the latest report"));
        eq("err.net", "Could not archive \"Milk\". Network error; try again.", ReturnDecisions.errorMessage("Milk", "archive", 0, null));
    }
}
