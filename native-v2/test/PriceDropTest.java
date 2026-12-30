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

        System.out.println("PRICE_DROP_TESTS_PASSED count=" + passed);
    }
}
