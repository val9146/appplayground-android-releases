package space.appplayground.app;

import org.json.JSONObject;

import java.util.List;

/** PB-393: Price Drop Report computed fields + totals against the approved mockup data. Synthetic data only. */
public class PriceDropTest {
    private static int passed = 0;

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual))
            throw new AssertionError(name + " FAILED: expected=" + expected + " actual=" + actual);
        passed++;
    }

    public static void main(String[] args) throws Exception {
        JSONObject x = new JSONObject("{\"as_of\":\"2026-12-30\",\"active_rows\":["
                + "{\"row_id\":\"pd-a\",\"item\":\"Caddy\",\"paid_unit\":28.99,\"now_price\":22.99,\"claim_route\":\"return_and_rebuy\",\"deadline\":\"2027-01-31\",\"order_last4\":\"7043\"},"
                + "{\"row_id\":\"pd-b\",\"item\":\"Example drawer organizer\",\"paid_unit\":19.99,\"now_price\":18.49,\"claim_route\":\"price_adjustment\",\"deadline\":\"2027-01-15\",\"ok_to_contact_vendor\":true},"
                + "{\"row_id\":\"pd-c\",\"item\":\"Lamp\",\"paid_unit\":24.00,\"now_price\":25.50,\"claim_route\":\"none\"},"
                + "{\"row_id\":\"pd-d\",\"item\":\"Bottle\",\"paid_unit\":32.00,\"now_price\":27.00,\"claim_route\":\"card_protection\",\"deadline\":\"2026-12-20\"},"
                + "{\"row_id\":\"pd-e\",\"item\":\"Stand\",\"paid_unit\":40.00,\"now_price\":34.00,\"claim_route\":\"price_adjustment\",\"deadline\":\"2027-01-10\",\"difference_recovered\":true,\"recovered_amount\":6.00}"
                + "],\"archived_rows\":[{\"row_id\":\"pd-e\",\"paid_unit\":40,\"now_price\":34,\"difference_recovered\":true,\"recovered_amount\":6}]}");
        String asOf = PriceDropModel.asOf(x, "2026-12-29");
        eq("asOf", "2026-12-30", asOf);
        List<JSONObject> act = PriceDropModel.rows(x, "active_rows", asOf);
        List<JSONObject> all = PriceDropModel.rows(x, "active_rows", asOf);
        all.addAll(PriceDropModel.rows(x, "archived_rows", asOf));

        eq("change", -6.0, PriceDropModel.change(act.get(0)));
        eq("pct", -20.7, PriceDropModel.pct(act.get(0)));
        eq("signedUsd", "\u2212$6.00", PriceDropModel.signedUsd(-6.0));
        eq("signedPct", "+6.3%", PriceDropModel.signedPct(PriceDropModel.pct(act.get(2))));
        eq("order", "\u20267043", PriceDropModel.order(act.get(0)));

        String[] st = {"Claimable", "Small drop", "No drop", "Expired", "Recovered"};
        String[] co = {"g", "y", "n", "r", "g"};
        for (int i = 0; i < st.length; i++) {
            eq("status" + i, st[i], act.get(i).optString(PriceDropModel.K_STATUS));
            eq("color" + i, co[i], act.get(i).optString(PriceDropModel.K_COLOR));
        }

        // Unverified -> red; >= $3 drop due within 5 days -> yellow "Due soon"
        eq("unverified", "Not verified", PriceDropModel.status(new JSONObject("{\"paid_unit\":10}"), asOf));
        eq("dueSoon", "Due soon", PriceDropModel.status(new JSONObject(
                "{\"paid_unit\":10,\"now_price\":5,\"claim_route\":\"price_adjustment\",\"deadline\":\"2027-01-04\"}"), asOf));
        eq("noRoute", "n", PriceDropModel.color(new JSONObject("{\"paid_unit\":10,\"now_price\":5,\"claim_route\":\"none\"}"), asOf));

        PriceDropModel.Totals t = PriceDropModel.totals(act, all, asOf);
        eq("items", 5, t.items);
        eq("drops", 4, t.drops);
        eq("claimable", 7.5, t.claimable);
        eq("open", 2, t.open);
        eq("recovered (deduped)", 6.0, t.recovered);
        eq("credits", 1, t.credits);
        eq("next", "Example drawer organizer", t.next.optString("item"));
        eq("nextDays", 16L, t.nextDays);

        JSONObject pl = new JSONObject(PriceDropModel.payload("2026-12-29", "pd-a", true));
        eq("payload", "2026-12-29|pd-a|true", pl.getString("date") + "|" + pl.getString("row_id") + "|" + pl.getBoolean("ok_to_contact"));
        try { PriceDropModel.payload("2026-12-29", "PD A!", true); throw new AssertionError("bad row_id accepted"); }
        catch (IllegalArgumentException e) { passed++; }
        eq("link https", null, PriceDropModel.link(new JSONObject("{\"product_url\":\"http://amazon.com/x\"}")));
        eq("groupInfo", "1 item \u00B7 $6.00 recovered", PriceDropModel.groupInfo(act.subList(4, 5), asOf));

        // PB-400: generated short names. Same synthetic cases as web test/pb400-shortname.test.js.
        String[][] shortNames = {
                {"Acme Home EasyBox - Bathroom Storage Caddy Organizer, Matte Black (B0TEST0001)", "Acme Home Caddy Organizer"},
                {"ZEPHYR TECHNOLOGIES Remote Extender - 6-Foot External Receiver Cable and Sensor", "ZEPHYR Remote Extender"},
                {"GRIPLY 8 Mil Heavy Duty Disposable Nitrile Gloves, Black, 50 Pcs (B0TEST0002)", "GRIPLY Nitrile Gloves"},
                {"Bolt Works 10ft 1/2 inch Cord Protector Wire Loom Tubing Cable Sleeve - White", "Bolt Works Cable Sleeve"},
                {"SureDose Standard U-100 Insulin Syringe 31G x 5/16 in, 1 mL, Box of 100", "SureDose Standard Insulin Syringe"},
                {"Restwell Hotel Collection Bed Pillows King Size Set of 2, Down Alternative", "Restwell Hotel Bed Pillows"},
                {"VR Glasses HDMI to USB C Adapter 4K 60Hz, XR Converter with Play & Charge", "VR USB C Adapter"},
                {"Kestrel 4.0 cu. ft. Electric Dryer with Smart Dial and Wi-Fi - White (DV00TEST)", "Kestrel Electric Dryer"},
                {"Kestrel 2.5 cu. ft. Compact Front Load Washer with Smart Dial - White", "Kestrel Load Washer"},
                {"Good Pick - Washer Hoses", "Good Pick Washer Hoses"},
                {"Good Pick - Dryer Semi-Rigid Kit", "Good Pick Semi-Rigid Kit"},
                {"Sunny Acres Multivitamin for Him, No Iron, 300 Tablets", "Sunny Acres Multivitamin"},
                {"Kestrel Galaxy Z Fold9 Ultra 512GB (Unlocked) - Violet", "Kestrel Galaxy Z Fold9 Ultra"},
                {"Corex Ethernet Splitter 1 to 3 1000Mbps, Silver Grey (B0TEST0003)", "Corex Ethernet Splitter"},
                {"Tonal Space 3 Pro Over Ear Headphones, Midnight Grey", "Tonal Space Over Ear Headphones"},
                {"Hush WH-2000XM9 Wireless Noise Canceling Headphones, Black", "Hush Noise Canceling Headphones"},
                {"PlayKit X7 Lite for XBOX, Phone Controller (Black)", "PlayKit X7 Lite"},
                {"KBD HDMI Dummy Plug 4K HDR, Headless Display Adapter", "KBD Dummy Plug"},
                {"Ten Moons 13.2gal/50L Recycle Motion Sensor Trash Can: Stainless Steel", "Ten Moons Trash Can"},
                {"TinyTunes Mini Karaoke Machine Kids, 2 Wireless Mics, Purple", "TinyTunes Mini Karaoke Machine"},
                {"Brightway Blue Trash Bags, Blue, 13 Gallon, 60 Count", "Brightway Blue Trash Bags"},
                {"Pulsar Boost Pre-Workout, 350mg Caffeine, Pink Lemonade", "Pulsar Boost Pre-Workout"},
                {"Widget", "Widget"},
                {"Brand ~ Tilde Thing Holder", "Brand Thing Holder"},
                {"", ""},
                {"   ", "   "},
        };
        for (String[] c : shortNames) eq("shortName " + c[0], c[1], PriceDropModel.shortName(c[0]));
        eq("shortName null", "", PriceDropModel.shortName(null));
        eq("shortName new item", "Zorblax Quantum Widget Holder", PriceDropModel.shortName("Zorblax Quantum Widget Holder, Large"));
        System.out.println("PRICE_DROP_TESTS_PASSED count=" + passed);
    }
}
