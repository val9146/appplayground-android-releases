package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;

/**
 * PB-314 v2.6.8: compact ledger lists for Claims and Payouts (UA) and Class Action
 * Settlements. Short status pill labels (every distinct status of the Dec 2026 snapshot,
 * same expected labels as the web pb314 fix-1 table, inner cap 26 / cover caps 21 and 20),
 * filter pill labels, month grouping (flight date, else paid date, newest first, NO DATE
 * last), status grouping (urgency order, NO STATUS last), group totals, short dates,
 * deadline-soon, sorting, plus source guards for the native wiring.
 * PB-314b v2.6.9: placeholder values, the mostly-empty column rule, the merged settlement
 * Amount column and the pure column-fit algorithm.
 */
public class LedgerModelTest {
    private static int passed = 0;

    private static void ok(String name, boolean cond) {
        if (!cond) throw new AssertionError(name + " FAILED");
        passed++;
    }

    private static void eq(String name, Object exp, Object got) {
        if (exp == null ? got != null : !exp.equals(got))
            throw new AssertionError(name + " FAILED: expected <" + exp + "> got <" + got + ">");
        passed++;
    }

    /** {full status, inner (26), cover (21 claims / 20 settlements) or null = same as inner}. */
    private static final String[][] CLAIMS = {
            {"Posted, Dec 2026 pay register (2 lines)", "Posted · Dec register", null},
            {"Posted, Dec 2026 Other Rates", "Posted · Dec Other Rates", "Posted · Dec Other…"},
            {"Approved and accepted; On pay register (Dec 2026)", "Approved · Dec register", "Approved · Dec…"},
            {"Approved and accepted Dec 1, 2026; paid not verified", "Approved · paid unverified", "Approved · paid…"},
            {"Closed Complete at 0:26; On pay register", "Closed · pay register", null},
            {"Approved, Closed Complete Dec 1, 2026; paycheck not verified", "Approved · pay unverified", "Approved · pay…"},
            {"Approved in Concur; payment not matched", "Approved · unmatched", null},
            {"On Dec 2026 Other Rates, trip not yet flown", "Dec Other Rates · unflown", "Dec Other Rates"},
            {"Closed Complete, resolution accepted Dec 23, 2026; posted on Dec 2026 pay register", "Closed · Dec register", null},
            {"Paid, bank credit Dec 16, 2026", "Paid · bank credit Dec 16", "Paid · bank credit"},
            {"Paid, bank credit Dec 2, 2026", "Paid · bank credit Dec 2", "Paid · bank credit"},
            {"On pay register (Nov 2026)", "On pay register Nov", null},
            {"Posted, Nov 2026 Other Rates", "Posted · Nov Other Rates", "Posted · Nov Other…"},
            {"Paid, bank deposit Nov 20, 2026", "Paid · bank deposit Nov 20", "Paid · bank deposit"},
            {"Paid, bank deposit Nov 19, 2026", "Paid · bank deposit Nov 19", "Paid · bank deposit"},
            {"Paid, bank credit Nov 12, 2026", "Paid · bank credit Nov 12", "Paid · bank credit"},
            {"Paid, bank credit Nov 10, 2026", "Paid · bank credit Nov 10", "Paid · bank credit"},
            {"On pay register (Oct 2026)", "On pay register Oct", null},
            {"Paid, bank credit Oct 19, 2026", "Paid · bank credit Oct 19", "Paid · bank credit"},
            {"Paid, bank credit Oct 22, 2026", "Paid · bank credit Oct 22", "Paid · bank credit"},
            {"Paid, bank credit Oct 16, 2026", "Paid · bank credit Oct 16", "Paid · bank credit"},
            {"Resolved; On pay register", "Resolved · pay register", "Resolved · pay…"},
            {"Paid, bank credit Oct 13, 2026", "Paid · bank credit Oct 13", "Paid · bank credit"},
            {"Paid, bank credit Sep 28, 2026", "Paid · bank credit Sep 28", "Paid · bank credit"},
            {"Paid, inferred from off-cycle check", "Paid · via off-cycle check", "Paid · via off-cycle…"},
            {"Paid, bank credit Sep 25, 2026", "Paid · bank credit Sep 25", "Paid · bank credit"},
            {"Paid, bank credit Sep 16, 2026", "Paid · bank credit Sep 16", "Paid · bank credit"},
            {"Paid on paycheck (Nov 16, 2026 settlement)", "Paid · Nov 16 settlement", "Paid · settlement"},
            {"Cancelled Dec 8, 2026 per Val", "Cancelled per Val", null},
            {"Closed Complete; On pay register (Jun 2026)", "Closed · Jun register", null},
            {"On pay register (May 2026)", "On pay register May", null},
            {"Closed Complete; On pay register (Apr 2026)", "Closed · Apr register", null},
            {"On pay register (Feb 2026)", "On pay register Feb", null},
            {"Payment notice issued", "Payment notice issued", null},
            {"Posted, Jan 2026 register", "Posted · Jan register", null},
            {"Posted, Apr 2026 register", "Posted · Apr register", null},
            {"Posted, May 2026 register", "Posted · May register", null},
            {"Posted, Jul 2026 register", "Posted · Jul register", null},
            {"Posted, Aug 2026 register", "Posted · Aug register", null},
            {"Posted, Nov 2026 register", "Posted · Nov register", null},
            {"Paid, bank credit Sep 3, 2026", "Paid · bank credit Sep 3", "Paid · bank credit"},
            {"Paid, bank credit Sep 9, 2026", "Paid · bank credit Sep 9", "Paid · bank credit"},
    };
    private static final String[][] SETTLE = {
            {"Paid", "Paid", null},
            {"Filed (payment unconfirmed)", "Filed · unconfirmed", null},
            {"Filed", "Filed", null},
            {"Skipped/declined", "Skipped/declined", null},
            {"Pending", "Pending", null},
            {"Blocked (needs an ID)", "Blocked · needs ID", null},
            {"Not open yet", "Not open yet", null},
            {"Missed", "Missed", null},
            {"Ineligible", "Ineligible", null},
            {"Not filed (automatic)", "Not filed · automatic", "Not filed"},
    };

    private static JSONObject o(Object... kv) throws Exception {
        JSONObject j = new JSONObject();
        for (int i = 0; i + 1 < kv.length; i += 2) j.put((String) kv[i], kv[i + 1]);
        return j;
    }

    public static void main(String[] args) throws Exception {
        // ---- row pill labels: every distinct status of the snapshot ----------------------
        List<String> innerLabels = new ArrayList<>();
        for (String[] c : CLAIMS) {
            String in = LedgerModel.pillLabel(c[0]);
            eq("claims.pill." + c[0], c[1], in);
            eq("claims.cover." + c[0], c[2] == null ? c[1] : c[2], LedgerModel.pillLabel(c[0], LedgerModel.CLAIMS_COVER_CAP));
            ok("claims.cap." + c[0], in.length() <= LedgerModel.CAP);
            ok("claims.coverCap." + c[0], LedgerModel.pillLabel(c[0], LedgerModel.CLAIMS_COVER_CAP).length() <= LedgerModel.CLAIMS_COVER_CAP);
            innerLabels.add(in);
        }
        for (String[] c : SETTLE) {
            eq("settle.pill." + c[0], c[1], LedgerModel.pillLabel(c[0]));
            eq("settle.cover." + c[0], c[2] == null ? c[1] : c[2], LedgerModel.pillLabel(c[0], LedgerModel.SETTLE_COVER_CAP));
            innerLabels.add(LedgerModel.pillLabel(c[0]));
        }
        eq("pill.distinct", CLAIMS.length + SETTLE.length, new java.util.HashSet<>(innerLabels).size());
        eq("pill.blank", "", LedgerModel.pillLabel(null));
        eq("pill.blank2", "", LedgerModel.pillLabel("   "));
        eq("pill.trim", "Filed", LedgerModel.pillLabel("  Filed  "));
        eq("pill.longOne", "Supercalifragilisticexpia…", LedgerModel.pillLabel("Supercalifragilisticexpialidocious"));
        ok("pill.longWords", LedgerModel.pillLabel("Waiting for the administrator to review the documents").length() <= 26);
        eq("pill.sep", " · ", LedgerModel.SEP);

        // ---- filter pill labels (web shortStatus + de-dup) -------------------------------
        eq("short.posted", "Posted", LedgerModel.shortStatus("Posted, Dec 2026 pay register (2 lines)"));
        eq("short.approved", "Approved and accepted", LedgerModel.shortStatus("Approved and accepted; On pay register (Dec 2026)"));
        eq("short.4words", "On Dec 2026 Other…", LedgerModel.shortStatus("On Dec 2026 Other Rates, trip not yet flown"));
        eq("short.blocked", "Blocked", LedgerModel.shortStatus("Blocked (needs an ID)"));
        eq("short.filed", "Filed", LedgerModel.shortStatus("Filed (payment unconfirmed)"));
        Map<String, String> fl = LedgerModel.filterLabels(Arrays.asList(
                "Posted, Dec 2026 Other Rates", "Posted, Dec 2026 pay register (2 lines)", "Blocked (needs an ID)",
                "Approved in Concur; payment not matched"));
        eq("filter.dupe1", "Posted, Dec 2026 Other Rates", fl.get("Posted, Dec 2026 Other Rates"));
        eq("filter.dupe2", "Posted, Dec 2026 pay…", fl.get("Posted, Dec 2026 pay register (2 lines)"));
        eq("filter.unique", "Blocked", fl.get("Blocked (needs an ID)"));
        eq("filter.order", Arrays.asList("Posted, Dec 2026 Other Rates", "Posted, Dec 2026 pay register (2 lines)",
                "Blocked (needs an ID)", "Approved in Concur; payment not matched"), new ArrayList<>(fl.keySet()));
        List<JSONObject> sr = Arrays.asList(o("status", "Filed"), o("status", " Filed "), o("status", ""), o("x", 1), o("status", "Paid"));
        Map<String, Integer> sc = LedgerModel.statusCounts(sr, "status");
        eq("counts.keys", Arrays.asList("Filed", "Paid"), new ArrayList<>(sc.keySet()));
        eq("counts.filed", 2, sc.get("Filed"));

        // ---- months / dates ----------------------------------------------------------
        eq("month.iso", "2026-12", LedgerModel.month("2026-12-24"));
        eq("month.isoMonth", "2026-11", LedgerModel.month("2026-11"));
        eq("month.ts", "2026-12", LedgerModel.month("2026-12-24T10:00:00Z"));
        eq("month.text", "2026-12", LedgerModel.month("Dec 24, 2026"));
        eq("month.textLong", "2026-09", LedgerModel.month("September 3, 2026"));
        eq("month.slash", "2026-07", LedgerModel.month("7/4/2026"));
        eq("month.noYear", null, LedgerModel.month("Dec 24"));
        eq("month.blank", null, LedgerModel.month(""));
        eq("month.num", null, LedgerModel.month(20261224));
        eq("month.junk", null, LedgerModel.month("pending 2026 review"));
        eq("monthLabel", "DEC 2026", LedgerModel.monthLabel("2026-12"));
        eq("monthLabel.jan", "JAN 2027", LedgerModel.monthLabel("2027-01"));
        eq("shortDay", "Dec 24", LedgerModel.shortDay("2026-12-24"));
        eq("shortDay.1", "Sep 3", LedgerModel.shortDay("2026-09-03"));
        eq("shortDay.text", "Dec 24, 2026", LedgerModel.shortDay("Dec 24, 2026"));
        eq("shortDay.blank", "—", LedgerModel.shortDay(null));
        ok("shortDay.notClipped", LedgerModel.shortDay("2026-12-24").length() <= 6);
        eq("listDay.same", "Jan 15", LedgerModel.listDay("2026-01-15", "2026-12-25"));
        eq("listDay.other", "Jan 15, 2027", LedgerModel.listDay("2027-01-15", "2026-12-25"));
        eq("listDay.blank", "—", LedgerModel.listDay("", "2026-12-25"));
        ok("soon.in", LedgerModel.settleSoon("2027-01-05", "2026-12-25"));
        ok("soon.today", LedgerModel.settleSoon("2026-12-25", "2026-12-25"));
        ok("soon.edge", LedgerModel.settleSoon("2027-01-08", "2026-12-25"));
        ok("soon.out", !LedgerModel.settleSoon("2027-01-09", "2026-12-25"));
        ok("soon.past", !LedgerModel.settleSoon("2026-12-24", "2026-12-25"));
        ok("soon.text", !LedgerModel.settleSoon("Jan 5, 2027", "2026-12-25"));
        ok("soon.noToday", !LedgerModel.settleSoon("2027-01-05", ""));

        // ---- claims month grouping -----------------------------------------------------
        List<JSONObject> claims = Arrays.asList(
                o("flight_date", "2026-11-03", "amount_claimed", 100, "status", "Posted, Nov 2026 Other Rates"),   // 0
                o("flight_date", "2026-12-21", "amount_claimed", "$50.25", "status", "Paid"),                       // 1
                o("paid_date", "2026-12-02", "amount_claimed", 10, "amount_paid", 9),                               // 2 (paid date fallback)
                o("status", "Posted, Dec 2026 Other Rates", "amount_claimed", 5),                                   // 3 no date
                o("flight_date", "", "paid_date", "", "amount_claimed", 7),                                         // 4 no date
                o("flight_date", "2025-12-30", "amount_claimed", 1));                                               // 5
        List<LedgerModel.GroupKey> ck = new ArrayList<>();
        for (JSONObject r : claims) ck.add(LedgerModel.claimGroup(r));
        eq("cg.fallback", "2026-12", ck.get(2).key);
        eq("cg.none", "none", ck.get(3).key);
        eq("cg.noneLabel", "NO DATE", ck.get(4).label);
        ok("cg.noneLast", ck.get(4).last);
        eq("cg.label", "DEC 2026", ck.get(1).label);
        List<Integer> all = Arrays.asList(0, 1, 2, 3, 4, 5);
        List<LedgerModel.Group> g = LedgerModel.group(all, ck, false);
        List<String> labels = new ArrayList<>();
        for (LedgerModel.Group x : g) labels.add(x.g.label);
        eq("cg.order", Arrays.asList("DEC 2026", "NOV 2026", "DEC 2025", "NO DATE"), labels);
        eq("cg.rowsInGroup", Arrays.asList(1, 2), g.get(0).rows);
        eq("cg.noDateRows", Arrays.asList(3, 4), g.get(3).rows);
        List<LedgerModel.Group> gr = LedgerModel.group(all, ck, true);
        labels.clear();
        for (LedgerModel.Group x : gr) labels.add(x.g.label);
        eq("cg.reverseKeepsNoDateLast", Arrays.asList("DEC 2025", "NOV 2026", "DEC 2026", "NO DATE"), labels);
        eq("cg.info.active", "2 claims · $60.25", LedgerModel.claimsGroupInfo(Arrays.asList(claims.get(1), claims.get(2)), false));
        eq("cg.info.archivedPaid", "2 claims · $9.00", LedgerModel.claimsGroupInfo(Arrays.asList(claims.get(1), claims.get(2)), true));
        eq("cg.info.archivedFallback", "1 claim · $100.00", LedgerModel.claimsGroupInfo(Arrays.asList(claims.get(0)), true));
        eq("cg.info.none", "1 claim · $0.00", LedgerModel.claimsGroupInfo(Arrays.asList(o("x", 1)), false));
        eq("cg.dateValue", "2026-12-02", LedgerModel.claimDateValue(claims.get(2)));

        // ---- settlements status grouping -------------------------------------------------
        List<JSONObject> st = Arrays.asList(
                o("status", "Filed", "estimated_amount", 100.5),      // 0
                o("status", "Paid", "paid_amount", 20),               // 1
                o("status", "Skipped/declined"),                      // 2
                o("case_name", "Section only"),                       // 3 NO STATUS
                o("status", "Missed"),                                // 4
                o("status", "Pending"),                               // 5
                o("status", "Not open yet"),                          // 6
                o("status", "Blocked (needs an ID)"),                 // 7
                o("status", "Filed", "estimated_amount", "$9"),       // 8 (string est not summed)
                o("status", "Ineligible"),                            // 9
                o("status", "Filed (payment unconfirmed)"));          // 10
        List<LedgerModel.GroupKey> sk = LedgerModel.settleGroups(st);
        List<Integer> sAll = new ArrayList<>();
        for (int i = 0; i < st.size(); i++) sAll.add(i);
        List<LedgerModel.Group> sg = LedgerModel.group(sAll, sk, false);
        List<String> sl = new ArrayList<>();
        for (LedgerModel.Group x : sg) sl.add(x.g.label);
        eq("sg.order", Arrays.asList("MISSED", "BLOCKED (NEEDS AN ID)", "PENDING", "NOT OPEN YET", "FILED (PAYMENT UNCONFIRMED)",
                "FILED", "PAID", "SKIPPED/DECLINED", "INELIGIBLE", "NO STATUS"), sl);
        eq("sg.filedRows", Arrays.asList(0, 8), sg.get(5).rows);
        ok("sg.noStatusLast", sg.get(sg.size() - 1).g.last);
        eq("sg.tone.bad", 0, LedgerModel.settleToneOrder("Blocked (needs an ID)"));
        eq("sg.tone.warn", 1, LedgerModel.settleToneOrder("Not open yet"));
        eq("sg.tone.sky", 2, LedgerModel.settleToneOrder("Filed"));
        eq("sg.tone.good", 3, LedgerModel.settleToneOrder("Paid"));
        eq("sg.tone.plain", 4, LedgerModel.settleToneOrder("Ineligible"));
        eq("sg.info.est", "2 cases · est $100.50", LedgerModel.settleGroupInfo(Arrays.asList(st.get(0), st.get(8))));
        eq("sg.info.paid", "1 case · paid $20.00", LedgerModel.settleGroupInfo(Arrays.asList(st.get(1))));
        eq("sg.info.none", "1 case", LedgerModel.settleGroupInfo(Arrays.asList(st.get(2))));
        eq("sg.info.both", "2 cases · est $100.50 · paid $20.00", LedgerModel.settleGroupInfo(Arrays.asList(st.get(0), st.get(1))));
        eq("count.line", "3 of 17 match · 1 group", LedgerModel.countLine(3, 17, true, 1));
        eq("count.line2", "17 of 17 · 2 groups", LedgerModel.countLine(17, 17, false, 2));

        // ---- sorting -------------------------------------------------------------------
        List<Integer> byAmt = LedgerModel.sort(claims, all, r -> LedgerModel.sortValue(r.opt("amount_claimed"), true), -1);
        eq("sort.moneyDesc", Arrays.asList(0, 1, 2, 4, 3, 5), byAmt);
        List<Integer> byDate = LedgerModel.sort(claims, all, r -> LedgerModel.sortValue(LedgerModel.claimDateValue(r), false), -1);
        eq("sort.dateDescBlanksLast", Arrays.asList(1, 2, 0, 5, 3, 4), byDate);
        List<Integer> byDateAsc = LedgerModel.sort(claims, all, r -> LedgerModel.sortValue(LedgerModel.claimDateValue(r), false), 1);
        eq("sort.dateAscBlanksLast", Arrays.asList(5, 0, 2, 1, 3, 4), byDateAsc);
        List<JSONObject> names = Arrays.asList(o("n", "item 10"), o("n", "Item 2"), o("n", "apple"));
        eq("sort.natural", Arrays.asList(2, 1, 0), LedgerModel.sort(names, Arrays.asList(0, 1, 2), r -> LedgerModel.sortValue(r.opt("n"), false), 1));
        eq("sort.none", Arrays.asList(0, 1, 2), LedgerModel.sort(names, Arrays.asList(0, 1, 2), null, 1));
        // Groups keep their own order; rows sorted within each group.
        List<LedgerModel.Group> sortedGroups = LedgerModel.group(byAmt, ck, false);
        eq("sort.withinGroup", Arrays.asList(1, 2), sortedGroups.get(0).rows);
        eq("sort.withinNoDate", Arrays.asList(4, 3), sortedGroups.get(3).rows);

        // ---- source guards (views need Android) -----------------------------------------
        String lm = src("LedgerModel.java");
        ok("pureJvm", !lm.contains("import android."));
        String ll = src("LedgerList.java");
        ok("ll.noHScroll", !ll.contains("HorizontalScrollView(ctx);\n        hs.addView(table") && ll.contains("measureText("));
        ok("ll.singleLine", ll.contains("setSingleLine(true)") && ll.contains("TextUtils.TruncateAt.END"));
        ok("ll.groupRow", ll.contains("0xFFE0ECF8"));
        String rr = src("ReportRenderers.java");
        ok("rr.claimsLedger", rr.contains("LedgerList.build(ctx, rows, cfg"));
        ok("rr.claimsMove", rr.contains("actions.onClaimMove(dir, idx, fp)") && rr.contains("\"Restore · Move to Active\""));
        ok("rr.claimsBusy", rr.contains("\"Archiving…\"") && rr.contains("\"Restoring…\""));
        ok("rr.claimsGroup", rr.contains("LedgerModel.claimGroup(") && rr.contains("LedgerModel.claimsGroupInfo("));
        ok("rr.settleGroup", rr.contains("LedgerModel.settleGroups(") && rr.contains("LedgerModel.settleGroupInfo("));
        ok("rr.settleSwipe", rr.contains("new SettleSwipeRow(ctx,") && rr.contains("\"delete\", name)"));
        ok("rr.settleButtons", rr.contains("\"Restore \" + name + \" to Active\"") && rr.contains("\"Delete \" + name"));
        ok("rr.settleSoon", rr.contains("LedgerModel.settleSoon("));
        ok("rr.settleClaimant", rr.contains("Models.settleShowClaimant(items, it, primary)"));
        ok("rr.reportDetails", rr.contains("\"Report details\""));
        ok("rr.coverCaps", rr.contains("LedgerModel.SETTLE_COVER_CAP"));

        // ---- PB-314b v2.6.9: readable columns ----
        ok("ph.blank", LedgerModel.isPlaceholder(null) && LedgerModel.isPlaceholder(JSONObject.NULL) && LedgerModel.isPlaceholder("  "));
        ok("ph.words", LedgerModel.isPlaceholder("Not stated") && LedgerModel.isPlaceholder("n/a") && LedgerModel.isPlaceholder("N/A")
                && LedgerModel.isPlaceholder("none") && LedgerModel.isPlaceholder("Unknown") && LedgerModel.isPlaceholder("\u2014"));
        ok("ph.values", !LedgerModel.isPlaceholder("Taxi") && !LedgerModel.isPlaceholder("UA743 (SFO to CVG)")
                && !LedgerModel.isPlaceholder(0) && !LedgerModel.isPlaceholder(12.5) && !LedgerModel.isPlaceholder("Not stated yet"));
        List<JSONObject> fr = new ArrayList<>();
        for (String f : new String[]{"Taxi", "Not stated", "Not stated", null, "UA1 (A to B)"}) {
            JSONObject o = new JSONObject();
            o.put("flight", f == null ? JSONObject.NULL : f);
            fr.add(o);
        }
        eq("me.filled", 2, LedgerModel.filledCount(fr, "flight"));
        ok("me.mostly", LedgerModel.mostlyEmpty(fr, "flight"));
        ok("me.missingKey", LedgerModel.mostlyEmpty(fr, "paid_date"));
        ok("me.emptyList", LedgerModel.mostlyEmpty(new ArrayList<JSONObject>(), "flight"));
        fr.get(1).put("flight", "Uber");
        ok("me.half", !LedgerModel.mostlyEmpty(fr, "flight"));   // 3 of 5 filled
        JSONObject a1 = new JSONObject().put("amount_paid", JSONObject.NULL), a2 = new JSONObject().put("amount_paid", 0);
        ok("amt.none", !LedgerModel.anyAmount(Arrays.asList(a1, new JSONObject()), "amount_paid"));
        ok("amt.zero", LedgerModel.anyAmount(Arrays.asList(a1, a2), "amount_paid"));
        ok("amt.multi", LedgerModel.anyAmount(Arrays.asList(new JSONObject().put("estimated_amount", 12)), "paid_amount", "estimated_amount"));
        LedgerModel.Amount m1 = LedgerModel.settleAmount(new JSONObject().put("estimated_amount", 12).put("paid_amount", JSONObject.NULL));
        eq("sa.est", 12.0, m1.value);
        eq("sa.estLabel", "est", m1.label());
        LedgerModel.Amount m2 = LedgerModel.settleAmount(new JSONObject().put("paid_amount", 49.39));
        eq("sa.paid", 49.39, m2.value);
        eq("sa.paidLabel", "paid", m2.label());
        LedgerModel.Amount m3 = LedgerModel.settleAmount(new JSONObject().put("paid_amount", 30).put("estimated_amount", 28));
        eq("sa.both", 30.0, m3.value);
        eq("sa.bothLabel", "paid \u00B7 est $28.00", m3.label());
        LedgerModel.Amount m4 = LedgerModel.settleAmount(new JSONObject().put("paid_amount", "?"));
        ok("sa.none", m4.value == null && m4.label().isEmpty());
        // fit: Date(60 fixed) Type(flex 1.1, min 96) Status(flex 1.7, min 140) Claimed(80) Notes(flex 1.4, min 170, drop 4)
        int[] fx = {60, 0, 0, 80, 0}, mn = {0, 96, 140, 0, 170}, dr = {0, 0, 0, 0, 4};
        float[] wt = {0, 1.1f, 1.7f, 0, 1.4f};
        ok("fit.inner", Arrays.equals(new boolean[]{true, true, true, true, true}, LedgerModel.fit(710, fx, wt, mn, dr)));
        ok("fit.dropNotes", Arrays.equals(new boolean[]{true, true, true, true, false}, LedgerModel.fit(500, fx, wt, mn, dr)));
        ok("fit.keepRequired", Arrays.equals(new boolean[]{true, true, true, true, false}, LedgerModel.fit(100, fx, wt, mn, dr)));
        ok("fit.order", Arrays.equals(new boolean[]{true, false, true},
                LedgerModel.fit(100, new int[]{50, 60, 40}, new float[]{0, 0, 0}, new int[]{0, 0, 0}, new int[]{0, 5, 3})));
        // renderer wiring
        ok("rr.mostlyEmpty", rr.contains("LedgerModel.mostlyEmpty(rowsAll, \"flight\")") && rr.contains("LedgerModel.mostlyEmpty(rowsAll, \"paid_date\")")
                && rr.contains("LedgerModel.mostlyEmpty(rows, \"date_filed\")"));
        ok("rr.fullStatus", rr.contains("LedgerList.pillCell(ctx, lgStr(r.opt(\"status\")), lgStr(r.opt(\"status\")), wide, true)"));
        ok("rr.mergedAmount", rr.contains("LedgerModel.settleAmount(r)") && rr.contains("new LedgerList.Col(\"amount\", \"Amount\")"));
        ok("rr.stacked", rr.contains(".sub(\"status\", \"Status\""));
        String ll2 = src("LedgerList.java");
        ok("ll.fit", ll2.contains("LedgerModel.fit("));
        ok("ll.caseWraps", ll2.contains("wrapText(ctx, \"\", TYPE_SP, CELL_FG, false, 0)"));
        ok("res.icons", new File(resDir(), "ic_lg_archive.xml").exists() && new File(resDir(), "ic_lg_restore.xml").exists()
                && new File(resDir(), "ic_lg_delete.xml").exists());

        System.out.println("LEDGER_MODEL_TESTS_PASSED count=" + passed);
    }

    private static File resDir() {
        File f = new File("res/drawable");
        return f.exists() ? f : new File("native-v2/res/drawable");
    }

    private static String src(String name) throws Exception {
        File f = new File("src/space/appplayground/app/" + name);
        if (!f.exists()) f = new File("native-v2/src/space/appplayground/app/" + name);
        if (!f.exists()) throw new AssertionError("source not found: " + name);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
