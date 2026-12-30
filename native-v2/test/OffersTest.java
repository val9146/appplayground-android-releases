package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;

/**
 * PB-375 v2.6.14: Credit Card Max "Newest Added" + "Top % Off". Same sanitized
 * real fixture (Dec 28 / Dec 25 / Dec 22 offers_v2, test/pb375-real-cards-fixture.json)
 * and the same expected numbers as the web test\pb375-quick-filters.test.js:
 * 15 rows / 7 newest, 2,780 rows / 1,610 % offers, Fi 50%, hotel text -> 5,
 * Jersey Mike's / Curry Pizza not new, no previous -> Newest disabled.
 */
public class OffersTest {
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

    private static String read(String p) throws Exception {
        return new String(java.nio.file.Files.readAllBytes(new java.io.File(p).toPath()), "UTF-8");
    }

    static JSONObject fx;
    static JSONObject latest, previous, older;
    static Set<String> pk;
    static List<Offers.Item> items;
    static Offers.Facets facets;
    static long ref;

    public static void main(String[] args) throws Exception {
        fx = new JSONObject(read(System.getProperty("pb375.fixture", "test/pb375-real-cards-fixture.json")));
        latest = fx.getJSONObject("latest").getJSONObject("data");
        previous = fx.getJSONObject("previous").getJSONObject("data");
        older = fx.getJSONObject("older").getJSONObject("data");
        pk = Offers.previousKeys(previous);
        items = Offers.items(latest, Offers.V2, pk);
        facets = Offers.facets(items, latest, pk);
        ref = Offers.refDay(latest, "2026-12-28");
        shape();
        newest();
        notNew();
        topPct();
        both();
        pct();
        diffKey();
        previousV2();
        archived();
        noPrevious();
        legacy();
        and();
        tieBreaks();
        sortUnderTopPct();
        filterState();
        wiring();
        System.out.println("OffersTest: " + passed + " checks passed");
    }

    static Offers.Filter f() { return new Offers.Filter(); }

    static String merchSet(List<Offers.Item> l) {
        TreeSet<String> s = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        for (Offers.Item i : l) s.add(i.merchant);
        return String.join(",", s);
    }

    static void shape() {
        eq("shape.rows", 3476, items.size());
        int all = 0;
        for (Offers.Item i : items) if ("alloffers".equals(i.sec)) all++;
        eq("shape.allOffers", 2083, all);
        eq("shape.distinct", 2083, Offers.distinctCount(items));
    }

    static void newest() {
        ok("newest.canNewest", facets.canNewest);
        eq("newest.rows", 15, facets.newestRows);
        eq("newest.offers", 7, facets.newestOffers);
        Offers.Filter f = f();
        f.newest = true;
        List<Offers.Item> l = Offers.filter(items, f, ref);
        eq("newest.filtered", 15, l.size());
        eq("newest.distinct", 7, Offers.distinctCount(l));
        eq("newest.merchants", "Clinique,Frames Direct,Groupon,lululemon,Petco,Tory Burch,Ulta Beauty", merchSet(l));
        Map<String, Integer> by = new LinkedHashMap<>();
        for (Offers.Item i : l) by.put(i.sec, by.containsKey(i.sec) ? by.get(i.sec) + 1 : 1);
        eq("newest.bySection", "{shop=2, expiring=6, alloffers=7}", by.toString());
    }

    static void notNew() {
        for (String name : new String[]{"Jersey Mike's Subs", "Curry Pizza House"}) {
            int n = 0;
            for (Offers.Item i : items)
                if (i.merchant.startsWith(name) && i.cards.contains("Citi Custom Cash")) {
                    n++;
                    ok("notNew." + name, !i.newest);
                }
            ok("notNew.present." + name, n > 0);
        }
    }

    static void topPct() {
        eq("pct.rows", 2780, facets.pctRows);
        eq("pct.offers", 1610, facets.pctOffers);
        int all = 0;
        for (Offers.Item i : items) if ("alloffers".equals(i.sec) && i.pct != null) all++;
        eq("pct.allOffers", 1610, all);
        Offers.Filter f = f();
        f.toppct = true;
        List<Offers.Item> l = Offers.filter(items, f, ref);
        eq("pct.filtered", 2780, l.size());
        eq("pct.distinct", 1610, Offers.distinctCount(l));
        eq("pct.top", 50.0, l.get(0).pct);
        ok("pct.topFi", l.get(0).merchant.startsWith("Fi "));
        List<String> firsts = new ArrayList<>();
        for (Offers.Item i : l) { if (!firsts.contains(i.merchant)) firsts.add(i.merchant); if (firsts.size() == 3) break; }
        eq("pct.next", Arrays.asList(l.get(0).merchant, "TaxAct", "Sam's Club"), firsts);
        for (int k = 1; k < l.size(); k++) if (l.get(k - 1).pct < l.get(k).pct) throw new AssertionError("pct.order at " + k);
        passed++;
        for (Offers.Item i : l) if (i.pct == null || i.pct <= 0) throw new AssertionError("pct.noDollarOnly");
        passed++;
        eq("pct.badge", "50%", Offers.pctText(l.get(0).pct));
    }

    static void both() {
        Offers.Filter f = f();
        f.newest = true;
        f.toppct = true;
        List<Offers.Item> l = Offers.filter(items, f, ref);
        eq("both.rows", 15, l.size());
        List<Double> r = new ArrayList<>();
        for (Offers.Item i : l) if ("alloffers".equals(i.sec)) r.add(i.pct);
        eq("both.ranked", Arrays.asList(9.0, 4.0, 4.0, 4.0, 4.0, 2.5, 1.5), r);
    }

    static void pct() {
        eq("pct.hotel", 5.0, Offers.offerPct("Earn 5% back · Get up to 20% off on ALL hotels when you Pay Now"));
        eq("pct.petco", 2.5, Offers.offerPct("Earn 2.5% Back."));
        eq("pct.decimal", 8.75, Offers.offerPct("Earn 8.75 % back"));
        eq("pct.nbsp", 3.0, Offers.offerPct("Earn 3\u00a0% back"));
        eq("pct.dollar", null, Offers.offerPct("Spend $50, earn $10 back"));
        eq("pct.text", null, Offers.offerPct("Shop and Earn Today"));
        eq("pct.zero", null, Offers.offerPct("0% back"));
        eq("pct.null", null, Offers.offerPct(null));
        Double petco = null;
        for (Offers.Item i : items) if ("Petco".equals(i.merchant) && i.newest) petco = i.pct;
        eq("pct.petcoRow", 2.5, petco);
        eq("pct.text1.5", "1.5%", Offers.pctText(1.5));
    }

    static void diffKey() {
        eq("key.norm", Offers.diffKey("petco", "earn 2.5% back."), Offers.diffKey("  Petco ", "Earn  2.5%\u00a0Back."));
        ok("key.differs", !Offers.diffKey("Petco", "Earn 2.5% Back.").equals(Offers.diffKey("Petco", "Earn 3% Back.")));
        eq("key.sep", "a\u0001b", Offers.diffKey("A", "B"));
    }

    static Models.ReportRow row(String date, int rev, String type, String key) {
        return new Models.ReportRow(key != null ? key : "day/" + date + "/" + type, date, type, rev, "", false, null, null, 0,
                new JSONObject(), null, null, null);
    }

    static void previousV2() {
        Models.ReportRow d28 = row("2026-12-28", 1, Offers.V2, null), d25 = row("2026-12-25", 1, Offers.V2, null),
                d22 = row("2026-12-22", 2, Offers.V2, null), leg27 = row("2026-12-27", 1, Offers.LEGACY, null),
                yr = row("2026-12-26", 9, Offers.V2, "year/2026/offers_v2");
        List<Models.ReportRow> rows = Arrays.asList(d28, leg27, yr, d25, d22);
        ok("prev.latest", Offers.previousV2(rows, d28) == d25);
        ok("prev.archived", Offers.previousV2(rows, d25) == d22);
        ok("prev.oldest", Offers.previousV2(rows, d22) == null);
        ok("prev.legacyNever", Offers.previousV2(Arrays.asList(d28, leg27), d28) == null);
        ok("prev.null", Offers.previousV2(null, d28) == null);
    }

    static void archived() {
        Set<String> k22 = Offers.previousKeys(older);
        ok("arch.keys", !k22.isEmpty());
        List<Offers.Item> it25 = Offers.items(previous, Offers.V2, k22);
        Offers.Facets f25 = Offers.facets(it25, previous, k22);
        ok("arch.canNewest", f25.canNewest);
        int n = 0;
        for (Offers.Item i : it25) if (!k22.contains(Offers.diffKey(i.merchant, i.offer))) n++;
        eq("arch.rows", n, f25.newestRows);
    }

    static void noPrevious() {
        for (Set<String> p : Arrays.<Set<String>>asList(null, new java.util.HashSet<String>(), Offers.previousKeys(new JSONObject()), Offers.previousKeys(null))) {
            List<Offers.Item> l = Offers.items(latest, Offers.V2, p);
            for (Offers.Item i : l) if (i.newest) throw new AssertionError("noprev.newest");
            passed++;
            Offers.Facets f = Offers.facets(l, latest, p);
            ok("noprev.canNewest", !f.canNewest);
            eq("noprev.rows", 0, f.newestRows);
        }
        for (Offers.Item i : Offers.items(latest, Offers.V2)) if (i.newest) throw new AssertionError("noprev.default");
        passed++;
        ok("noprev.facets2", !Offers.facets(items, latest).canNewest);
    }

    static void legacy() throws Exception {
        JSONObject legacy = new JSONObject().put("offers", new JSONArray()
                .put(new JSONObject().put("merchant", "A").put("description", "Earn $5 back").put("card", "Amex Gold").put("expiry", "Jan 05, 2027"))
                .put(new JSONObject().put("merchant", "B").put("description", "Earn 3% back").put("card", "Citi Strata").put("expiry", "Jan 02, 2027"))
                .put(new JSONObject().put("merchant", "C").put("description", "Earn 10% back").put("card", "BofA Cash").put("expiry", "No expiry")));
        List<Offers.Item> l = Offers.items(legacy, Offers.LEGACY, pk);
        for (Offers.Item i : l) ok("legacy.notNew", !i.newest);
        Offers.Facets f = Offers.facets(l, legacy, pk);
        ok("legacy.canNewest", !f.canNewest);
        eq("legacy.pctRows", 2, f.pctRows);
        Offers.Filter fl = f();
        fl.toppct = true;
        List<String> m = new ArrayList<>();
        for (Offers.Item i : Offers.filter(l, fl, Offers.refDay(null, "2026-12-28"))) m.add(i.merchant);
        eq("legacy.order", Arrays.asList("C", "B"), m);
    }

    static void and() {
        Offers.Filter f = f();
        f.newest = true;
        f.issuer = "Citi";
        f.q = "petco";
        List<Offers.Item> l = Offers.filter(items, f, ref);
        ok("and.petco", !l.isEmpty());
        for (Offers.Item i : l) ok("and.petcoRow", "Petco".equals(i.merchant) && i.newest && i.issuers.contains("Citi"));
        f = f();
        f.newest = true;
        f.issuer = "Amex";
        eq("and.amex", 0, Offers.filter(items, f, ref).size());
        f = f();
        f.toppct = true;
        f.shopped = true;
        l = Offers.filter(items, f, ref);
        ok("and.shopped", !l.isEmpty());
        for (Offers.Item i : l) if (!i.shopped || i.pct == null) throw new AssertionError("and.shoppedRow");
        passed++;
        f = f();
        f.newest = true;
        f.sec = "alloffers";
        eq("and.section", 7, Offers.filter(items, f, ref).size());
        f.q = "petco";
        eq("and.sectionSearch", 1, Offers.filter(items, f, ref).size());
    }

    static Offers.Item mk(int order, Double pct, Long exp) {
        Offers.Item i = new Offers.Item();
        i.order = order;
        i.pct = pct;
        i.exp = exp;
        return i;
    }

    static void tieBreaks() {
        List<Offers.Item> l = new ArrayList<>(Arrays.asList(mk(0, 4.0, null), mk(1, 4.0, 200L), mk(2, 9.0, 500L),
                mk(3, 4.0, 100L), mk(4, 4.0, 100L), mk(5, 4.0, null)));
        java.util.Collections.sort(l, Offers.TOP_PCT);
        List<Integer> o = new ArrayList<>();
        for (Offers.Item i : l) o.add(i.order);
        eq("tie.order", Arrays.asList(2, 3, 4, 1, 0, 5), o);
    }

    static void sortUnderTopPct() {
        Offers.Filter f = f();
        f.sort = "az";
        f.toppct = true;
        eq("sort.ignored", 50.0, Offers.filter(items, f, ref).get(0).pct);
        f.toppct = false;
        f.newest = true;
        List<String> m = new ArrayList<>();
        for (Offers.Item i : Offers.filter(items, f, ref)) if ("alloffers".equals(i.sec)) m.add(i.merchant);
        eq("sort.azNewest", Arrays.asList("Clinique", "Frames Direct", "Groupon", "lululemon", "Petco", "Tory Burch", "Ulta Beauty"), m);
        eq("sort.kept", "az", f.sort);
    }

    static void filterState() {
        Offers.Filter f = f();
        ok("state.default", !f.active() && !f.newest && !f.toppct);
        f.newest = true;
        ok("state.newestActive", f.active());
        f.newest = false;
        f.toppct = true;
        ok("state.pctActive", f.active());
        f.newest = true;
        f.q = "x";
        f.reset();
        ok("state.resetClearsBoth", !f.newest && !f.toppct && !f.active());
        OffersSourceState st = new OffersSourceState();
        ok("state.follow", st.ok);
    }

    /** OffersScreen.State.follow() resets the filter (incl. the quick flags) when the report changes (source check: android.* classes do not load on the JVM). */
    static final class OffersSourceState {
        final boolean ok;
        OffersSourceState() {
            String s;
            try { s = read("src/space/appplayground/app/OffersScreen.java"); } catch (Exception e) { s = ""; }
            ok = s.contains("public void follow(String key)") && s.contains("f.reset();");
        }
    }

    /** Source-level checks: fixed-bar row, two boxes, call site, version. */
    static void wiring() throws Exception {
        String s = read("src/space/appplayground/app/OffersScreen.java");
        ok("ui.prevOverload", s.contains("View laneHeader, View footer, Models.ReportRow prev)"));
        ok("ui.prevKeys", s.contains("Offers.previousKeys(prev.data)") && s.contains("Offers.items(x, v2 ? Offers.V2 : Offers.LEGACY, prevKeys)"));
        ok("ui.allChip", s.contains("chipButton(ctx, \"All\", false)") && s.contains("f.newest = false; f.toppct = false;"));
        ok("ui.twoBoxes", s.contains("quickBox(ctx, NEW_LINE, NEW_BG), pctBox = quickBox(ctx, PCT_LINE, PCT_BG)"));
        ok("ui.colors", s.contains("NEW_FG = 0xFF6D28D9") && s.contains("NEW_LINE = 0xFFC4B5FD") && s.contains("NEW_BG = 0xFFFAF5FF")
                && s.contains("PCT_FG = 0xFFB45309") && s.contains("PCT_LINE = 0xFFFCD34D") && s.contains("PCT_BG = 0xFFFFFBEB"));
        ok("ui.styles", s.contains("static void styleNewChip(") && s.contains("static void stylePctChip("));
        ok("ui.contentDesc", s.contains("(newOn ? \"on\" : \"off\")") && s.contains("(f.toppct ? \"on\" : \"off\")") && s.contains("NEEDS_EARLIER"));
        ok("ui.coverEqual", s.contains("new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)"));
        ok("ui.disabled", s.contains("newBtn.setEnabled(facets.canNewest)") && s.contains("\"Needs an earlier report to compare\""));
        ok("ui.sortDisabled", s.contains("if (f.toppct) {\n                setTreeEnabled(sortView, false);"));
        ok("ui.statusLine", s.contains("T_STATUS = 8") && s.contains("getViewTypeCount() { return 9; }"));
        ok("ui.newPill", s.contains("sb.append(\"NEW\")") && s.contains("\"Added \""));
        ok("ui.pctBadge", s.contains("offerText(ctx, it, showPct)"));
        ok("ui.noWebView", !s.contains("android.webkit"));
        String m = read("src/space/appplayground/app/MainActivity.java");
        ok("ui.callSite", m.contains("offersState.prev = Offers.previousV2(rows, selectedRow);\n            View cardsView = OffersScreen.build(")
                && s.contains("return build(ctx, row, today, wide, st, laneHeader, footer, st.prev);"));
        String man = read("AndroidManifest.xml");
        ok("version.code", man.contains("android:versionCode=\"26\""));
        ok("version.name", man.contains("android:versionName=\"2.6.16\""));
    }
}
