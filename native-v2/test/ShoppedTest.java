package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;

/**
 * PB-292 v2.6.4: Credit Card Max "Shopped before" vendor filter. Ports the
 * matcher/filter cases of the web test\pb292-shopped.test.js, adds Java/Unicode
 * parity cases, and runs the live Dec 22 offers_v2 report
 * (C:\Users\admin\appplayground\pb292\live_after_offers.json, override with
 * -Dpb292.live=PATH) through the Java matcher: 269 shopped rows, 142 distinct
 * merchants, all 59 where_you_shop merchants (same as the web matcher).
 */
public class ShoppedTest {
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

    public static void main(String[] args) throws Exception {
        normalization();
        variants();
        exactCompactPrefix();
        shortAndStop();
        aliases();
        unicodeParity();
        rowsAndFacets();
        filters();
        live();
        wiring();
        System.out.println("ShoppedTest: " + passed + " checks passed");
    }

    // ---- fixtures (same as the web test) ---------------------------------------------
    static JSONObject base() throws Exception {
        return new JSONObject("{\"title\":\"Rewards Offers Report\",\"as_of\":\"2026-12-22\","
                + "\"where_you_shop\":["
                + "{\"merchant\":\"Shake Shack\",\"cashback_offer\":\"Earn 10% back\",\"cards\":\"Amex -- Gold ••3009\",\"expires\":\"Dec 30, 2026\",\"prior_shopping\":\"5× / $112\"},"
                + "{\"merchant\":\"CVS\",\"cashback_offer\":\"Spend $20, earn $5 back\",\"cards\":\"Amex -- Gold ••3009\",\"expires\":\"Dec 31, 2026\",\"prior_shopping\":\"9×\"}],"
                + "\"all_offers\":["
                + "{\"merchant\":\"Bose.com - Special Amex Offer\",\"cashback_offer\":\"Earn $50 back\",\"cards\":\"Amex -- Gold ••3009\",\"expires\":\"Jan 30, 2027\"},"
                + "{\"merchant\":\"Broadway Beer and Smoke\",\"cashback_offer\":\"Earn 5% back\",\"cards\":\"Citi -- Citi Strata ••5345\",\"expires\":\"Jan 30, 2027\"},"
                + "{\"merchant\":\"Singapore Airlines\",\"cashback_offer\":\"Earn $40 back\",\"cards\":\"Amex -- Platinum ••1001\",\"expires\":\"Feb 28, 2027\"},"
                + "{\"merchant\":\"Naturepedic\",\"cashback_offer\":\"Shop and Earn Today\",\"cards\":\"BofA -- Business Customized Cash ••5531\",\"expires\":\"No expiry listed\"}]}");
    }

    static JSONObject withHistory() throws Exception {
        JSONObject x = base();
        x.put("shopped_merchants", new JSONArray(Arrays.asList("Shake Shack", "CVS", "Bose", "Broadway.com", "Gap")));
        x.getJSONArray("all_offers").getJSONObject(3).put("shopped_before", true);
        return x;
    }

    static Offers.ShoppedMatcher m(String... hist) { return new Offers.ShoppedMatcher(Arrays.asList((Object[]) hist)); }

    static List<String> merchants(List<Offers.Item> l) {
        List<String> out = new ArrayList<>();
        for (Offers.Item i : l) out.add(i.merchant);
        return out;
    }

    static Offers.Filter on() {
        Offers.Filter f = new Offers.Filter();
        f.shopped = true;
        return f;
    }

    // ---- tests -----------------------------------------------------------------------
    static void normalization() {
        eq("norm.amp", "barnes and noble", Offers.normalizeMerchant("Barnes & Noble"));
        eq("norm.apos", "lowes", Offers.normalizeMerchant("Lowe's"));
        eq("norm.apos.curly", "lowes", Offers.normalizeMerchant("Lowe\u2019s"));
        eq("norm.apos.modifier", "lowes", Offers.normalizeMerchant("Lowe\u02BCs"));
        eq("norm.apos.backtick", "lowes", Offers.normalizeMerchant("Lowe`s"));
        eq("norm.tst.inc", "joes pizza", Offers.normalizeMerchant("TST* Joe's Pizza, Inc."));
        eq("norm.sq", "blue bottle", Offers.normalizeMerchant("SQ *Blue Bottle"));
        eq("norm.paypal", "etsy", Offers.normalizeMerchant("PAYPAL *Etsy"));
        eq("norm.aplpay.www.com", "amazon", Offers.normalizeMerchant("APLPAY WWW.AMAZON.COM"));
        eq("norm.www.dollartree", "dollartree", Offers.normalizeMerchant("www.dollartree.com"));
        eq("norm.llc", "acme widgets", Offers.normalizeMerchant("Acme Widgets LLC"));
        eq("norm.fullwidth.nfkc", "chewy", Offers.normalizeMerchant("Ｃｈｅｗｙ"));
        eq("norm.sp", "brooklinen", Offers.normalizeMerchant("SP BROOKLINEN"));
        eq("norm.py", "venmo shop", Offers.normalizeMerchant("PY *Venmo Shop"));
        eq("norm.gglpay", "uber eats", Offers.normalizeMerchant("GGLPAY UBER EATS"));
        eq("norm.ctlp", "laundry", Offers.normalizeMerchant("CTLP*Laundry"));
        eq("norm.twoPrefixes", "coffee hut", Offers.normalizeMerchant("APLPAY SQ *Coffee Hut"));
        eq("norm.net.org.co", "foo bar baz", Offers.normalizeMerchant("foo.net bar.org baz.co"));
        eq("norm.tld.notInWord", "company", Offers.normalizeMerchant("company"));
        eq("norm.www.notInWord", "awww cute", Offers.normalizeMerchant("awww.cute"));
        eq("norm.suffix.chain", "acme", Offers.normalizeMerchant("Acme Co. Ltd"));
        eq("norm.suffix.only", "inc", Offers.normalizeMerchant("Inc"));
        eq("norm.suffix.middle.kept", "co op market", Offers.normalizeMerchant("Co-op Market"));
        eq("norm.corporation", "microsoft", Offers.normalizeMerchant("Microsoft Corporation"));
        eq("norm.sixtplus", "sixt", Offers.normalizeMerchant("Sixt+"));
        eq("norm.punct.collapse", "a b c", Offers.normalizeMerchant("  A -- B__C!! "));
        eq("norm.empty", "", Offers.normalizeMerchant(""));
        eq("norm.null", "", Offers.normalizeMerchant(null));
        eq("norm.number", "7 eleven", Offers.normalizeMerchant("7-Eleven"));
    }

    static void variants() {
        eq("var.bose", Arrays.asList("bose special amex offer", "bose"), Offers.merchantVariants("Bose.com - Special Amex Offer"));
        eq("var.rayban", Arrays.asList("ray ban ai glasses sunglasses and prescription", "ray ban"),
                Offers.merchantVariants("Ray-Ban - AI Glasses, Sunglasses, and Prescription"));
        eq("var.pipe", Arrays.asList("shop online", "shop"), Offers.merchantVariants("Shop | Online"));
        eq("var.endash", Arrays.asList("bluebottlecoffee online coffee and accessories", "bluebottlecoffee"),
                Offers.merchantVariants("Bluebottlecoffee.com – Online Coffee & Accessories"));
        eq("var.emdash", Arrays.asList("acme deals", "acme"), Offers.merchantVariants("Acme — Deals"));
        eq("var.firstSeparatorOnly", Arrays.asList("a store b c", "a store"), Offers.merchantVariants("A Store - B - C"));
        eq("var.hyphenNoSpaces", Collections.singletonList("ray ban"), Offers.merchantVariants("Ray-Ban"));
        eq("var.plain", Collections.singletonList("shake shack"), Offers.merchantVariants("Shake Shack"));
        eq("var.empty", Collections.<String>emptyList(), Offers.merchantVariants(""));
    }

    static void exactCompactPrefix() {
        Offers.ShoppedMatcher mm = m("Shake Shack", "CVS", "LOWES #1234", "Best Buy", "Dollar Tree", "Barnes & Noble",
                "Blue Bottle Coffee", "Bose", "Ray-Ban", "Amazon");
        for (String yes : new String[]{"Shake Shack", "CVS", "Lowe's", "BestBuy", "dollartree.com", "barnesandnoble.com",
                "Bluebottlecoffee.com – Online Coffee & Accessories", "Bose.com - Special Amex Offer",
                "Ray-Ban - AI Glasses, Sunglasses, and Prescription", "Amazon Fresh", "Shake Shack Austin"})
            ok("match.yes." + yes, mm.matches(yes));
        for (String no : new String[]{"CVS Pharmacy", "Lowe", "Bestbuys", "Dollar General", "Blue Apron"})
            ok("match.no." + no, !mm.matches(no));
        ok("pair.fedex", Offers.merchantsMatch("fedex office", "fedex"));
        ok("pair.pandora", Offers.merchantsMatch("pandora", "pandora jewelry"));
        ok("pair.insideWord", !Offers.merchantsMatch("shakeshacks", "shake"));
        ok("pair.amazonian", !Offers.merchantsMatch("amazonian goods", "amazon"));
        ok("pair.compact", Offers.merchantsMatch("bestbuy", "best buy"));
        ok("pair.exact", Offers.merchantsMatch("cvs", "cvs"));
        ok("pair.empty", !Offers.merchantsMatch("", "cvs") && !Offers.merchantsMatch("cvs", null));
        ok("memo.stable", mm.matches("Amazon Fresh") && mm.matches("  Amazon Fresh  "));
    }

    static void shortAndStop() {
        Offers.ShoppedMatcher mm = m("Gap", "Broadway.com", "Target", "Delta");
        ok("short.gap", mm.matches("Gap"));
        ok("short.gapFactory", !mm.matches("GAP Factory"));
        ok("short.singapore", !mm.matches("Singapore Airlines"));
        ok("short.pair.singapore", !Offers.merchantsMatch("singapore", "gap"));
        ok("stop.broadwayBeer", !mm.matches("Broadway Beer and Smoke"));
        ok("stop.broadway.com", mm.matches("Broadway.com"));
        ok("stop.target", mm.matches("Target"));
        ok("stop.targetOptical", !mm.matches("Target Optical"));
        ok("stop.delta", !mm.matches("Delta Air Lines"));
        ok("short.cvs", m("CVS").matches("CVS"));
        ok("short.cvsPharmacy", !m("cvs pharmacy").matches("CVS"));
        eq("stop.size", 97, Offers.SHOPPED_STOP.size());
        ok("stop.contains", Offers.SHOPPED_STOP.contains("broadway") && Offers.SHOPPED_STOP.contains("madison")
                && Offers.SHOPPED_STOP.contains("american") && !Offers.SHOPPED_STOP.contains("amazon"));
        // multi-word stop words still prefix-match ("blue bottle" is two words)
        ok("stop.multiword", m("Blue Bottle").matches("Blue Bottle Coffee"));
    }

    static void aliases() {
        String[][] pairs = {{"Pandora Jewelry", "Pandora"}, {"FedEx Office", "FedEx"}, {"Marshall", "Marshalls"},
                {"Sixt Rent A Car", "Sixt"}, {"Sixt+ Car Subscription", "Sixt"}, {"Sixt Car Subscription", "Sixt"},
                {"TurboTax", "Intuit"}, {"TurboTax", "Intuit TurboTax"}, {"Sixt+", "Sixt Rent A Car"}};
        for (String[] p : pairs) {
            ok("alias." + p[0] + "<-" + p[1], m(p[1]).matches(p[0]));
            ok("alias." + p[1] + "<-" + p[0], m(p[0]).matches(p[1]));
        }
        ok("alias.empty", !m().matches("Anything"));
        ok("alias.nullList", !new Offers.ShoppedMatcher((List<?>) null).matches("Anything"));
        ok("alias.nullJson", !new Offers.ShoppedMatcher((JSONArray) null).matches("Anything"));
    }

    /** Java regex / Unicode behaves like the JS u-flag version. */
    static void unicodeParity() {
        eq("uni.nbsp", "shake shack", Offers.normalizeMerchant("\u00A0Shake\u00A0Shack\u00A0"));
        eq("uni.bom.trim", "shake shack", Offers.normalizeMerchant("\uFEFFShake Shack\uFEFF"));
        eq("uni.combining.nfkc", "café", Offers.normalizeMerchant("Cafe\u0301"));
        eq("uni.accent.kept", "crème brûlée", Offers.normalizeMerchant("Crème Brûlée"));
        eq("uni.greek", "ελλάδα", Offers.normalizeMerchant("ΕΛΛΆΔΑ"));
        eq("uni.cjk", "東京 store", Offers.normalizeMerchant("東京・Store"));
        eq("uni.mathBold.supplementary", "abc", Offers.normalizeMerchant("\uD835\uDC00\uD835\uDC01\uD835\uDC02"));
        eq("uni.emoji.isPunct", "pizza place", Offers.normalizeMerchant("Pizza \uD83C\uDF55 Place"));
        eq("uni.superscript.nfkc", "a2", Offers.normalizeMerchant("A²"));
        eq("uni.romanNumeral.nfkc", "chapter iv", Offers.normalizeMerchant("Chapter Ⅳ"));
        eq("uni.fullwidthAmp", "h and m", Offers.normalizeMerchant("H＆M"));
        eq("uni.nfkcLigature", "office", Offers.normalizeMerchant("Oﬃce"));
        eq("uni.nbspPrefix", "etsy", Offers.normalizeMerchant("PAYPAL\u00A0*Etsy"));
        eq("uni.ideoSpaceDescriptor", Arrays.asList("acme deals", "acme"), Offers.merchantVariants("Acme\u3000-\u3000Deals"));
        eq("uni.jsTrim", "x", Offers.jsTrim("\u2028\u3000x\u202F"));
        eq("uni.dottedI.combiningIsNotLetter", "i stanbul", Offers.normalizeMerchant("İstanbul"));
    }

    static void rowsAndFacets() throws Exception {
        Offers.ShoppedMatcher kroger = m("Kroger");
        ok("row.override", Offers.isShoppedBefore(new JSONObject("{\"merchant\":\"Naturepedic\",\"shopped_before\":true}"), kroger));
        ok("row.false", !Offers.isShoppedBefore(new JSONObject("{\"merchant\":\"Naturepedic\",\"shopped_before\":false}"), kroger));
        ok("row.falseButMatch", Offers.isShoppedBefore(new JSONObject("{\"merchant\":\"Kroger\",\"shopped_before\":false}"), kroger));
        ok("row.overrideNoMatcher", Offers.isShoppedBefore(new JSONObject("{\"merchant\":\"Naturepedic\",\"shopped_before\":true}"), null));
        ok("row.stringTrueIgnored", !Offers.isShoppedBefore(new JSONObject("{\"merchant\":\"Naturepedic\",\"shopped_before\":\"true\"}"), kroger));

        JSONObject wh = withHistory();
        List<Offers.Item> items = Offers.items(wh, Offers.V2);
        List<String> shopped = new ArrayList<>();
        for (Offers.Item i : items) if (i.shopped) shopped.add(i.merchant);
        eq("rows.shopped", Arrays.asList("Shake Shack", "CVS", "Bose.com - Special Amex Offer", "Naturepedic"), shopped);
        Offers.Facets f = Offers.facets(items, wh);
        eq("facets.count", 4, f.shopped);
        ok("facets.has", f.hasShopped);
        ok("known.row", Offers.ROW_KNOWN.contains("shopped_before"));
        ok("known.top", Offers.V2_TOP.contains("shopped_merchants"));
        for (Offers.Item i : items) if (i.merchant.equals("Naturepedic")) ok("more.noRawShoppedBefore", i.more.isEmpty());

        JSONObject b = base();
        List<Offers.Item> plain = Offers.items(b, Offers.V2);
        boolean any = false;
        for (Offers.Item i : plain) any |= i.shopped;
        ok("plain.noneShopped", !any);
        ok("plain.chipHidden", !Offers.facets(plain, b).hasShopped);
        eq("plain.count0", 0, Offers.facets(plain, b).shopped);
        ok("plain.oldFacetsApi", !Offers.facets(plain).hasShopped);
        ok("hist.base", !Offers.hasShoppedHistory(b));
        ok("hist.null", !Offers.hasShoppedHistory(null));
        ok("hist.emptyList", !Offers.hasShoppedHistory(new JSONObject("{\"shopped_merchants\":[]}")));
        ok("hist.blankList", !Offers.hasShoppedHistory(new JSONObject("{\"shopped_merchants\":[\"  \",\"\"]}")));
        ok("hist.boolFalseRow", Offers.hasShoppedHistory(new JSONObject("{\"all_offers\":[{\"merchant\":\"A\",\"shopped_before\":false}]}")));
        ok("hist.legacyRow", Offers.hasShoppedHistory(new JSONObject("{\"offers\":[{\"merchant\":\"A\",\"shopped_before\":true}]}")));
        ok("hist.stringNotBool", !Offers.hasShoppedHistory(new JSONObject("{\"all_offers\":[{\"merchant\":\"A\",\"shopped_before\":\"yes\"}]}")));
        ok("hist.list", Offers.hasShoppedHistory(wh));
        // Rows without shopped fields: no "shopped before" search text, no pill.
        for (int i = 0; i < plain.size(); i++) ok("plain.noShoppedText." + i, !plain.get(i).hay.contains("shopped before"));

        // Legacy offers rows too.
        JSONObject leg = new JSONObject("{\"shopped_merchants\":[\"BestBuy\"],\"offers\":["
                + "{\"card\":\"Amex Gold\",\"merchant\":\"Best Buy\",\"description\":\"Earn $25 back\",\"status\":\"Active\",\"expiry\":\"Dec 31, 2026\",\"amount\":\"$25\",\"category\":\"Electronics\"},"
                + "{\"card\":\"Amex Gold\",\"merchant\":\"Gap\",\"description\":\"Earn $25 back\",\"status\":\"Active\",\"expiry\":\"Dec 31, 2026\",\"amount\":\"$25\",\"category\":\"Electronics\"},"
                + "{\"card\":\"Amex Gold\",\"merchant\":\"Zappos\",\"description\":\"x\",\"shopped_before\":true}]}");
        List<Offers.Item> li = Offers.items(leg, Offers.LEGACY);
        eq("legacy.flags", Arrays.asList(true, false, true), Arrays.asList(li.get(0).shopped, li.get(1).shopped, li.get(2).shopped));
        ok("legacy.noRawMore", li.get(2).more.isEmpty());
        eq("legacy.facets", 2, Offers.facets(li, leg).shopped);
    }

    static void filters() throws Exception {
        JSONObject wh = withHistory();
        List<Offers.Item> items = Offers.items(wh, Offers.V2);
        long ref = Offers.refDay(wh, null);
        Offers.Filter d = new Offers.Filter();
        ok("filter.defaultOff", !d.shopped && !d.active());
        ok("filter.activeWhenOn", on().active());
        eq("filter.on", 4, Offers.filter(items, on(), ref).size());
        Offers.Filter f = on();
        f.q = "earn";
        eq("filter.q.earn", Arrays.asList("Shake Shack", "CVS", "Bose.com - Special Amex Offer", "Naturepedic"), merchants(Offers.filter(items, f, ref)));
        f.q = "bose";
        eq("filter.q.bose", Collections.singletonList("Bose.com - Special Amex Offer"), merchants(Offers.filter(items, f, ref)));
        f.q = "broadway";
        eq("filter.q.broadway.on", 0, Offers.filter(items, f, ref).size());
        Offers.Filter g = new Offers.Filter();
        g.q = "broadway";
        eq("filter.q.broadway.off", 1, Offers.filter(items, g, ref).size());
        f = on(); f.sec = "shop";
        eq("filter.sec", Arrays.asList("Shake Shack", "CVS"), merchants(Offers.filter(items, f, ref)));
        f = on(); f.issuer = "BofA";
        eq("filter.issuer", Collections.singletonList("Naturepedic"), merchants(Offers.filter(items, f, ref)));
        f = on(); f.exp = "none";
        eq("filter.exp", Collections.singletonList("Naturepedic"), merchants(Offers.filter(items, f, ref)));
        f = on(); f.card = "Citi Strata ••5345";
        eq("filter.card", 0, Offers.filter(items, f, ref).size());
        f = on(); f.quicken = true;
        eq("filter.quicken", Arrays.asList("Shake Shack", "CVS"), merchants(Offers.filter(items, f, ref)));
        f = on(); f.sort = "az";
        eq("filter.sort", Arrays.asList("Bose.com - Special Amex Offer", "CVS", "Naturepedic", "Shake Shack"), merchants(Offers.filter(items, f, ref)));
        g = new Offers.Filter(); g.q = "shopped before";
        eq("filter.searchText", 4, Offers.filter(items, g, ref).size());
        eq("filter.off.all", items.size(), Offers.filter(items, new Offers.Filter(), ref).size());
        f = on(); f.q = "bose"; f.issuer = "Amex";
        f.reset();
        ok("filter.reset", !f.shopped && !f.active() && f.q.isEmpty());
        eq("filter.reset.all", items.size(), Offers.filter(items, f, ref).size());
        // Count shown on the chip is all sections before other filters; unchanged by search.
        eq("chip.count", 4, Offers.facets(items, wh).shopped);
        eq("chip.text", "Shopped before (4)", "Shopped before (" + String.format(java.util.Locale.US, "%,d", Offers.facets(items, wh).shopped) + ")");
    }

    static void live() throws Exception {
        String path = System.getProperty("pb292.live", "C:/Users/admin/appplayground/pb292/live_after_offers.json");
        java.io.File file = new java.io.File(path);
        if (!file.isFile()) {
            System.out.println("ShoppedTest: LIVE PARITY SKIPPED (not found: " + path + ")");
            return;
        }
        JSONObject d = new JSONObject(read(path));
        eq("live.seed", 1977, d.getJSONArray("shopped_merchants").length());
        List<Offers.Item> items = Offers.items(d, Offers.V2);
        eq("live.rows", 3681, items.size());
        Set<String> names = new TreeSet<>();
        int rows = 0;
        for (Offers.Item i : items) if (i.shopped) { rows++; names.add(i.merchant); }
        eq("live.shoppedRows", 269, rows);
        eq("live.distinctMerchants", 142, names.size());
        Set<String> wys = new LinkedHashSet<>();
        JSONArray a = d.getJSONArray("where_you_shop");
        for (int i = 0; i < a.length(); i++) wys.add(Offers.str(a.getJSONObject(i).opt("merchant")));
        eq("live.wysDistinct", 59, wys.size());
        int hit = 0;
        for (String w : wys) if (names.contains(w)) hit++;
        eq("live.wysMatched", 59, hit);
        Offers.Facets f = Offers.facets(items, d);
        eq("live.chipCount", 269, f.shopped);
        ok("live.chipShown", f.hasShopped);
        eq("live.filtered", 269, Offers.filter(items, on(), Offers.refDay(d, "2026-12-22")).size());
        System.out.println("ShoppedTest: live parity rows=" + rows + " distinct=" + names.size() + " wys=" + hit + "/" + wys.size());
    }

    /** Source-level checks: the chip is wired in the fixed bar, hidden without history, cleared by Reset. */
    static void wiring() throws Exception {
        String s = read("src/space/appplayground/app/OffersScreen.java");
        ok("ui.facetsWithData", s.contains("Offers.facets(items, x)"));
        ok("ui.chipHiddenWithoutHistory", s.contains("facets.hasShopped ? chipButton(ctx, shopChipText(facets.shopped), false) : null"));
        ok("ui.chipText", s.contains("SHOPPED_LABEL + \" (\" + fmt(n) + \")\"") && s.contains("\"Shopped before\""));
        ok("ui.toggle", s.contains("f.shopped = !f.shopped; refresh[0].run();"));
        ok("ui.foldedRow", s.contains("if (shopBtn != null && !wide)"));
        ok("ui.unfoldedRow", s.contains("if (shopBtn != null && wide)"));
        ok("ui.pill", s.contains("new PillSpan(ctx)") && s.contains("merchantText(ctx, it, null)"));
        ok("ui.pillColors", s.contains("SHOP_FG = 0xFF047857, SHOP_BG = 0xFFECFDF5, SHOP_LINE = 0xFFA7F3D0, SHOP_ON = 0xFF059669"));
        ok("ui.legacyMoreHidesList", s.contains("\"shopped_merchants\".equals(k)"));
        ok("ui.searchOutsideList", s.contains("search.addTextChangedListener") && !s.contains("search.setText(f.q);\n        refresh"));
        ok("ui.resetClears", s.contains("f.reset();\n            search.setText(\"\");"));
        ok("ui.noWebView", !s.contains("android.webkit"));
    }
}
