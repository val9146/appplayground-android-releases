package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

public class ParserTest {
    private static int passed = 0;

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(name + " FAILED: expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static int countOf(String hay, String needle) {
        int n = 0, i = 0;
        while ((i = hay.indexOf(needle, i)) >= 0) { n++; i += needle.length(); }
        return n;
    }

    private static String repeat(char c, int n) {
        StringBuilder sb = new StringBuilder(n);
        for (int i = 0; i < n; i++) sb.append(c);
        return sb.toString();
    }

    private static void ok(String name, boolean cond) {
        if (!cond) throw new AssertionError(name + " FAILED");
        passed++;
    }

    public static void main(String[] args) throws Exception {
        // 1. /auth/methods
        Models.AuthStatus auth = Models.parseAuthMethods("{\"password\":true,\"passkey\":true}");
        ok("auth.password", auth.passwordEnabled);
        ok("auth.passkey", auth.passkeyEnabled);

        // 2. /api/lanes (with extra app + unread counts)
        String lanesJson = "{\"today\":\"2026-12-22\",\"lanes\":[\"stock\",\"returns\",\"cards\",\"health\",\"united\",\"claims\",\"privacy\",\"usage\"],"
                + "\"apps\":[{\"label\":\"Custom App\",\"url\":\"https://custom.appplayground.space\"}],"
                + "\"unread\":{\"stock\":1,\"returns\":2,\"health\":0},\"unread_total\":3}";
        Models.LanesState ls = Models.parseLanes(lanesJson);
        eq("lanes.today", "2026-12-22", ls.today);
        eq("lanes.count", 8, ls.lanes.size());
        eq("lanes.unreadTotal", 3, ls.unreadTotal);
        eq("lanes.unread.stock", 1, ls.unreadOf("stock"));
        eq("lanes.unread.returns", 2, ls.unreadOf("returns"));
        eq("lanes.apps.size", 4, ls.apps.size());
        eq("lanes.apps[0].ssoSlug", "rcalc", ls.apps.get(0).ssoSlug);
        eq("lanes.apps[1].ssoSlug", "options", ls.apps.get(1).ssoSlug);
        eq("lanes.apps[2].ssoSlug", "delivery", ls.apps.get(2).ssoSlug);
        String deliveryUrl = "https://appplayground.space/api/sso/launch/delivery";
        eq("delivery.label", "Parcel Director", ls.apps.get(2).label);
        eq("delivery.url", deliveryUrl, ls.apps.get(2).url);
        eq("delivery.slug", "delivery", Models.inferSsoSlug(deliveryUrl));
        Models.LanesState duplicate = Models.parseLanes("{\"lanes\":[],\"apps\":[{\"label\":\"Parcel Director\",\"url\":\"" + deliveryUrl + "\"}]}");
        eq("delivery.dedup", 3, duplicate.apps.size());
        eq("badge(0)", "", Models.badgeText(0));
        eq("badge(1)", "new", Models.badgeText(1));
        eq("badge(4)", "4", Models.badgeText(4));
        eq("badge(150)", "99+", Models.badgeText(150));

        // 3. Cookie extraction & SSO 302 Location extraction
        String ck = Models.extractCookieValue(
                Arrays.asList("__Host-apg=abc123XYZ; Path=/; HttpOnly; Secure; SameSite=Strict"),
                Models.COOKIE_NAME);
        eq("cookie.extract", "abc123XYZ", ck);
        ok("cookie.cleared", Models.isCookieCleared(
                Collections.singletonList("__Host-apg=; Path=/; Max-Age=0"), Models.COOKIE_NAME));
        eq("sso.valid", "https://rcalc.appplayground.space/sso/body.sig",
                Models.extractSsoLocation("https://rcalc.appplayground.space/sso/body.sig"));
        eq("sso.invalid.http", null,
                Models.extractSsoLocation("http://rcalc.appplayground.space/sso/body.sig"));
        eq("sso.invalid.nopath", null,
                Models.extractSsoLocation("https://rcalc.appplayground.space/login"));

        // 4. StockBot expanded packet + chart extraction
        String stockJson = "{\"today\":\"2026-12-22\",\"reports\":[{\"key\":\"day/2026-12-21/stock_daily_afternoon\",\"date\":\"2026-12-21\","
                + "\"report_type\":\"stock_daily_afternoon\",\"revision\":2,\"updated_at\":\"2026-12-21T22:00:00Z\",\"unread\":true,"
                + "\"data\":{\"header\":{\"run\":\"afternoon\",\"timestamp\":\"2026-12-21T16:00:00-06:00\"},"
                + "\"total\":180615.85,\"daily_change\":-412.5,"
                + "\"accounts\":{\"individual\":120000,\"roth\":40615.85,\"rollover\":20000},"
                + "\"summary\":\"Holding steady\",\"holdings\":[{\"stock\":\"SPY\",\"account\":\"individual\",\"shares\":100,\"cost_basis\":690,\"price\":726.15}],"
                + "\"concerns\":[{\"severity\":\"amber\",\"option\":\"SPY 712P\",\"expiry\":\"2026-12-24\",\"strike\":712,\"percent_from_strike\":1.94}],"
                + "\"tips\":[\"Watch early close\"],"
                + "\"portfolio_history_chart\":[{\"date\":\"2026-12-20\",\"value\":181028},{\"date\":\"2026-12-21\",\"value\":180615}]}}]}";
        List<Models.ReportRow> stockRows = Models.parseLaneReports(stockJson);
        eq("stock.rows", 1, stockRows.size());
        ok("stock.unread", stockRows.get(0).unread);
        ok("stock.isDaily", stockRows.get(0).isDaily());
        ok("stock.isChartish", Models.isChartish("portfolio_history_chart", stockRows.get(0).data.get("portfolio_history_chart")));
        Models.ChartModel sc = Models.parseChart("Portfolio history", stockRows.get(0).data.get("portfolio_history_chart"), "line");
        ok("stock.chart.nonNull", sc != null);
        eq("stock.chart.labels", 2, sc.labels.size());
        eq("stock.chart.series", 1, sc.series.size());
        eq("stock.chart.lastVal", 180615.0, sc.series.get(0).values.get(1));

        // 5. Return Track status derivation
        JSONObject r1 = new JSONObject("{\"id\":\"a1\",\"item\":\"Shoes\",\"amount\":89.99,\"requested\":\"2026-12-10\"}");
        eq("ret.requested", "Requested", Models.returnStatus(r1));
        r1.put("sent", "2026-12-12");
        eq("ret.transit", "In transit", Models.returnStatus(r1));
        r1.put("received", "2026-12-16");
        eq("ret.awaiting", "Awaiting refund", Models.returnStatus(r1));
        r1.put("hit_quicken", "2026-12-20");
        eq("ret.refunded", "Refunded", Models.returnStatus(r1));

        // 6. Health charts (labels+series format AND points format)
        JSONObject stackChart = new JSONObject("{\"labels\":[\"2026-12-20\",\"2026-12-21\"],"
                + "\"series\":[{\"name\":\"deep\",\"values\":[1.5,1.8]},{\"name\":\"rem\",\"values\":[1.2,1.6]}]}");
        Models.ChartModel hc = Models.parseChart("Nightly sleep", stackChart, "stack");
        ok("health.stack.nonNull", hc != null);
        eq("health.stack.seriesCount", 2, hc.series.size());
        eq("health.stack.rem1", 1.6, hc.series.get(1).values.get(1));

        // 7. Credit Card Max: 2,800 offers parse & search speed check
        JSONArray offers = new JSONArray();
        for (int i = 0; i < 2800; i++) {
            JSONObject o = new JSONObject();
            o.put("card", i % 2 == 0 ? "Amex Platinum" : "Chase Sapphire");
            o.put("merchant", i == 2554 ? "Nordstrom Special" : "Merchant " + i);
            o.put("description", "Save $20 on $100");
            o.put("status", i % 3 == 0 ? "Active" : "Available");
            o.put("expiry", "2027-01-31");
            o.put("amount", "$20");
            o.put("category", "Retail");
            offers.put(o);
        }
        String cardsJson = new JSONObject().put("today", "2026-12-22").put("reports",
                new JSONArray().put(new JSONObject().put("key", "day/2026-12-22/offers")
                        .put("date", "2026-12-22").put("report_type", "offers").put("revision", 1)
                        .put("data", new JSONObject().put("offers", offers)))).toString();
        long t0 = System.currentTimeMillis();
        List<Models.ReportRow> cardRows = Models.parseLaneReports(cardsJson);
        JSONArray parsedOffers = cardRows.get(0).data.getJSONArray("offers");
        int hits = 0;
        for (int i = 0; i < parsedOffers.length(); i++) {
            if (Models.matchesSearch("nordstrom amex", parsedOffers.getJSONObject(i))) hits++;
        }
        long dt = System.currentTimeMillis() - t0;
        eq("cards.count", 2800, parsedOffers.length());
        eq("cards.searchHits", 1, hits);
        ok("cards.fast(" + dt + "ms)", dt < 5000);

        // 8. Date / stamp / settings formatting
        eq("fmtDay", "Dec 22, 2026", Models.fmtDay("2026-12-22"));
        eq("fmtShortDay", "12-22", Models.fmtShortDay("2026-12-22"));
        ok("fmtStamp.CT", Models.fmtStamp("2026-12-21T22:00:00Z").endsWith("CT"));
        Models.SettingsInfo si = Models.parseSettings("{\"password\":{\"enabled\":true,\"must_change\":false,\"min_length\":8},\"passkey\":{\"enrolled\":true,\"fingerprint\":\"abc123\"},\"session\":{\"method\":\"password\",\"restricted\":false}}");
        ok("settings.pw", si.passwordEnabled && si.minLength == 8);
        ok("settings.pk", si.passkeyEnrolled && "abc123".equals(si.passkeyFingerprint));

        // 9. Pill tones & unread update
        eq("pill.good", 1, Models.pillTone("Refunded"));
        eq("pill.warn", 2, Models.pillTone("amber"));
        eq("pill.bad", 3, Models.pillTone("Critical error"));
        Models.UnreadUpdate uu = Models.parseUnread("{\"unread\":{\"stock\":0,\"returns\":1},\"unread_total\":1}");
        eq("unreadUpdate.total", 1, uu.unreadTotal);

        // 10. Regex escape sanity check for GenericRenderer/ReportRenderers/Models
        ok("regex.isoDay", "2026-12-22".matches("^\\d{4}-\\d{2}-\\d{2}$"));

        // 11. Health sources_checked objects -> clean, brace-free display (PB-266 Fix 1)
        String srcJson = "{\"header\":{\"sources_checked\":["
                + "{\"last_checked\":\"Dec 14, 2026\",\"notes\":\"Weekly weight averages Sep 26 through Dec 11\",\"source\":\"Google Health weekly email\",\"status\":\"Available\"},"
                + "{\"last_checked\":\"Dec 14, 2026\",\"notes\":\"Daily steps and HR\",\"source\":\"Health Connect\",\"status\":\"Stale\"},"
                + "{\"last_checked\":\"2026-12-14\",\"notes\":\"Full export requested\",\"source\":\"Oura\",\"status\":\"Export pending\"},"
                + "{\"last_checked\":\"2026-12-21T14:05:00Z\",\"notes\":\"Pro subscription required\",\"source\":\"Memory.fit\",\"status\":\"Inactive\"},"
                + "{\"last_checked\":\"Dec 14, 2026\",\"notes\":\"Needs Google sign-in confirmation\",\"source\":\"VeSync \\/ Dexnor scale\",\"status\":\"Not connected\"},"
                + "{\"source\":\"Labs\",\"status\":\"Empty\",\"notes\":{\"pending\":[\"A1C\",\"Lipids\"]}},"
                + "{\"source\":\"Prescriptions\"},"
                + "{\"notes\":\"orphan\"}"
                + "]}}";
        JSONObject hx = new JSONObject(srcJson);
        List<HealthSources.Source> srcs = HealthSources.parse(hx.getJSONObject("header").opt("sources_checked"));
        eq("health.sources.count", 8, srcs.size());
        ok("health.sources.notPlain", !HealthSources.allPlain(srcs));
        for (HealthSources.Source hs : srcs) {
            String line = hs.summary();
            ok("health.sources.braceFree[" + hs.name + "]", DisplayText.isBraceFree(line)
                    && DisplayText.isBraceFree(hs.name)
                    && (hs.notes == null || DisplayText.isBraceFree(hs.notes))
                    && (hs.status == null || DisplayText.isBraceFree(hs.status)));
        }
        eq("health.sources[0].name", "Google Health weekly email", srcs.get(0).name);
        eq("health.sources[0].status", "Available", srcs.get(0).status);
        ok("health.sources[0].summary.hasName+Status", srcs.get(0).summary().contains("Google Health weekly email")
                && srcs.get(0).summary().contains("Available"));
        eq("health.sources[4].name.unescaped", "VeSync / Dexnor scale", srcs.get(4).name);
        eq("health.sources[2].checked.iso", "Dec 14, 2026", srcs.get(2).lastChecked);
        ok("health.sources[3].checked.stamp", srcs.get(3).lastChecked != null && srcs.get(3).lastChecked.endsWith("CT"));
        ok("health.sources[5].nestedNotes", srcs.get(5).notes.contains("A1C") && srcs.get(5).notes.contains("Lipids"));
        eq("health.sources[6].noStatus", null, srcs.get(6).status);
        eq("health.sources[7].unnamed", "Unnamed source", srcs.get(7).name);
        eq("health.tone.available", HealthSources.TONE_OK, HealthSources.statusTone("Available"));
        eq("health.tone.checked", HealthSources.TONE_OK, HealthSources.statusTone("checked"));
        eq("health.tone.stale", HealthSources.TONE_WARN, HealthSources.statusTone("Stale"));
        eq("health.tone.partial", HealthSources.TONE_WARN, HealthSources.statusTone("Partial"));
        eq("health.tone.unverified", HealthSources.TONE_WARN, HealthSources.statusTone("Unverified"));
        eq("health.tone.inactive", HealthSources.TONE_WARN, HealthSources.statusTone("Inactive"));
        eq("health.tone.notConnected", HealthSources.TONE_BAD, HealthSources.statusTone("Not connected"));
        eq("health.tone.failed", HealthSources.TONE_BAD, HealthSources.statusTone("failed"));
        eq("health.tone.missing", HealthSources.TONE_BAD, HealthSources.statusTone("Missing"));
        eq("health.tone.unknown", HealthSources.TONE_UNKNOWN, HealthSources.statusTone("Something odd"));
        eq("health.tone.null", HealthSources.TONE_UNKNOWN, HealthSources.statusTone(null));
        // plain strings still render as chips
        List<HealthSources.Source> plain = HealthSources.parse(new JSONArray("[\"Oura\",\"Health Connect\"]"));
        ok("health.sources.plain", HealthSources.allPlain(plain) && plain.size() == 2 && "Oura".equals(plain.get(0).name));
        // map form + serialized-JSON string form
        List<HealthSources.Source> mapForm = HealthSources.parse(new JSONObject("{\"Oura\":\"Stale\",\"Labs\":{\"status\":\"Empty\"}}"));
        ok("health.sources.mapForm", mapForm.size() == 2 && "Stale".equals(mapForm.get(0).status) && "Empty".equals(mapForm.get(1).status));
        List<HealthSources.Source> strForm = HealthSources.parse("[{\"source\":\"Oura\",\"status\":\"ok\"}]");
        ok("health.sources.stringJson", strForm.size() == 1 && "Oura".equals(strForm.get(0).name));

        // 12. Generic renderer / shared helper: nested objects & arrays never produce braces/brackets
        JSONObject nested = new JSONObject("{\"a\":{\"b\":{\"c\":[1,2,{\"d\":\"x\",\"e\":[\"y\",\"z\"]}]}},"
                + "\"list\":[[\"p\",\"q\"],{\"r\":true}],\"raw\":\"{\\\"k\\\":\\\"v\\\"}\",\"amount\":1234.5,\"when\":\"2026-12-22\"}");
        String flat = DisplayText.of(nested);
        ok("generic.nested.braceFree(" + flat + ")", DisplayText.isBraceFree(flat));
        ok("generic.nested.hasValues", flat.contains("x") && flat.contains("y") && flat.contains("z") && flat.contains("Yes"));
        ok("generic.nested.labels", flat.contains("A:") && flat.contains("D: x"));
        ok("generic.money", flat.contains("$1,235") || flat.contains("$1,234"));
        ok("generic.date", flat.contains("Dec 22, 2026"));
        eq("generic.formatScalar.obj", "Source: Oura; Status: ok", DisplayText.formatScalar("x", new JSONObject("{\"source\":\"Oura\",\"status\":\"ok\"}")));
        ok("generic.formatScalar.arr", DisplayText.isBraceFree(DisplayText.formatScalar("x", new JSONArray("[[1,2],[3,{\"a\":[4]}]]"))));
        eq("generic.cleanString.json", "K: v", DisplayText.cleanString("{\"k\":\"v\"}"));
        eq("generic.cleanString.plain", "Hello world", DisplayText.cleanString("  Hello world "));
        ok("generic.cleanString.bogus", DisplayText.isBraceFree(DisplayText.cleanString("[not json")));
        eq("generic.emptyObj", "", DisplayText.of(new JSONObject()));
        eq("generic.null", "—", DisplayText.formatScalar("x", JSONObject.NULL));
        // PB-286: count fields are never currency ("total" in total_trips used to match the money regex).
        eq("count.total_trips", "94", DisplayText.formatScalar("total_trips", 94));
        eq("count.total_trips.double", "94", DisplayText.formatScalar("total_trips", 94.0));
        eq("count.flown_trips", "60", DisplayText.formatScalar("flown_trips", 60));
        eq("count.upcoming_trips", "34", DisplayText.formatScalar("upcoming_trips", 34));
        eq("count.january_trips", "12", DisplayText.formatScalar("january_2027_trips", 12));
        eq("count.flight_rows", "117", DisplayText.formatScalar("flight_rows", 117));
        eq("count.total_count", "1,234", DisplayText.formatScalar("total_count", 1234));
        eq("count.claims_count", "7", DisplayText.formatScalar("claims_count", 7));
        eq("count.total_rows", "250", DisplayText.formatScalar("total_rows", 250));
        ok("count.noDollar", !DisplayText.formatScalar("total_trips", 94).contains("$")
                && !DisplayText.formatScalar("total_trips", 94).contains(".00"));
        ok("count.isCountKey", DisplayText.isCountKey("total_trips") && DisplayText.isCountKey("flight_rows")
                && DisplayText.isCountKey("open_count") && !DisplayText.isCountKey("total_pay")
                && !DisplayText.isCountKey("total_income") && !DisplayText.isCountKey("money_made_so_far"));
        eq("money.total_pay", "$1,235", DisplayText.formatScalar("total_pay", 1234.6));
        eq("money.total_pay.small", "$94.00", DisplayText.formatScalar("total_pay", 94));
        eq("money.total_income", "$6,480", DisplayText.formatScalar("total_income", 6480.0));
        eq("money.money_made", "$712.40", DisplayText.formatScalar("money_made_so_far", 712.4));
        eq("money.money_stands", "$3,053", DisplayText.formatScalar("money_stands_to_make", 3053.04));
        eq("money.base_pay", "$40.53", DisplayText.formatScalar("base_pay", 40.53));
        eq("money.total_value", "$94.00", DisplayText.formatScalar("total_value", 94));
        eq("hours.notMoney", "61", DisplayText.formatScalar("money_made_so_far_hours", 61));
        ok("claims.notMoney.total_trips", !Models.isMoneyKey("total_trips"));
        ok("claims.money.total_pay", Models.isMoneyKey("total_pay"));
        JSONObject deep = new JSONObject();
        JSONObject cur = deep;
        for (int i = 0; i < 12; i++) { JSONObject n = new JSONObject(); cur.put("lvl" + i, n); cur = n; }
        cur.put("leaf", "bottom");
        ok("generic.deep.braceFree", DisplayText.isBraceFree(DisplayText.of(deep)));
        JSONObject wrapper = new JSONObject().put("child", new JSONObject().put("k", "v"));
        eq("models.optStringOrNull.obj", "K: v", Models.optStringOrNull(wrapper, "child"));
        eq("models.parseError.obj", "Code: 42; Detail: bad", Models.parseErrorMessage("{\"error\":{\"code\":42,\"detail\":\"bad\"}}", "fb"));
        Models.ChartModel objLabels = Models.parseChart("t", new JSONArray("[{\"date\":{\"d\":\"x\"},\"value\":1},{\"date\":\"2026-12-21\",\"value\":2}]"), "line");
        ok("chart.labels.braceFree", objLabels != null && DisplayText.isBraceFree(objLabels.labels.get(0)));

        // 13. Update checker: semantic version compare
        ok("ver.newer", UpdateChecker.compareVersions("v2.1.0", "2.0.0") > 0);
        ok("ver.equal", UpdateChecker.compareVersions("v2.1.0", "2.1.0") == 0);
        ok("ver.equalShort", UpdateChecker.compareVersions("2.1", "2.1.0") == 0);
        ok("ver.older", UpdateChecker.compareVersions("2.0.9", "2.1.0") < 0);
        ok("ver.numericNotLexical", UpdateChecker.compareVersions("2.10.0", "2.9.9") > 0);
        ok("ver.preRelease", UpdateChecker.compareVersions("2.2.0-beta.1", "2.2.0") < 0);
        ok("ver.preOrder", UpdateChecker.compareVersions("2.2.0-beta.2", "2.2.0-beta.10") < 0);
        ok("ver.build", UpdateChecker.compareVersions("2.1.0+7", "2.1.0") == 0);
        ok("ver.upperV", UpdateChecker.compareVersions("V3.0.0", "2.99.99") > 0);
        eq("ver.normalize", "2.1.0", UpdateChecker.normalizeVersion(" v2.1.0 "));

        // 14. Update checker: release JSON parsing + response classification
        String relJson = "{\"tag_name\":\"v2.2.0\",\"name\":\"App Playground 2.2.0\",\"body\":\"- Faster charts\\n- Fixes\","
                + "\"html_url\":\"https://github.com/" + UpdateChecker.RELEASES_REPO + "/releases/tag/v2.2.0\","
                + "\"assets\":[{\"name\":\"notes.txt\",\"content_type\":\"text/plain\",\"browser_download_url\":\"https://github.com/x/notes.txt\"},"
                + "{\"name\":\"AppPlayground-v2.2.0.apk\",\"size\":3145728,\"content_type\":\"application/vnd.android.package-archive\","
                + "\"browser_download_url\":\"https://github.com/" + UpdateChecker.RELEASES_REPO + "/releases/download/v2.2.0/AppPlayground-v2.2.0.apk\"}]}";
        UpdateChecker.Release rel = UpdateChecker.parseRelease(relJson);
        eq("rel.tag", "v2.2.0", rel.tag);
        eq("rel.version", "2.2.0", rel.version);
        eq("rel.notes", "- Faster charts\n- Fixes", rel.notes);
        eq("rel.apkName", "AppPlayground-v2.2.0.apk", rel.apkName);
        ok("rel.apkUrl", rel.apkUrl.endsWith("/releases/download/v2.2.0/AppPlayground-v2.2.0.apk"));
        eq("rel.apkSize", 3145728L, rel.apkSize);
        UpdateChecker.Release noApk = UpdateChecker.parseRelease("{\"tag_name\":\"v9.0.0\",\"body\":null,\"assets\":[]}");
        ok("rel.noApk", noApk.apkUrl == null && "".equals(noApk.notes));
        eq("rel.noTag", null, UpdateChecker.parseRelease("{\"name\":\"x\"}"));
        eq("eval.update", UpdateChecker.Status.UPDATE_AVAILABLE, UpdateChecker.evaluate(200, relJson, "59", "2.1.0").status);
        eq("eval.upToDate", UpdateChecker.Status.UP_TO_DATE, UpdateChecker.evaluate(200, relJson, "59", "2.2.0").status);
        eq("eval.newerInstalled", UpdateChecker.Status.UP_TO_DATE, UpdateChecker.evaluate(200, relJson, "59", "2.3.0").status);
        UpdateChecker.Result nf = UpdateChecker.evaluate(404, "{\"message\":\"Not Found\"}", "59", "2.1.0");
        eq("eval.404", UpdateChecker.Status.NO_RELEASES, nf.status);
        ok("eval.404.friendly", nf.message.startsWith("No releases published yet"));
        eq("eval.rate403", UpdateChecker.Status.RATE_LIMITED, UpdateChecker.evaluate(403, "{\"message\":\"API rate limit exceeded\"}", "0", "2.1.0").status);
        eq("eval.rate429", UpdateChecker.Status.RATE_LIMITED, UpdateChecker.evaluate(429, "", null, "2.1.0").status);
        eq("eval.500", UpdateChecker.Status.ERROR, UpdateChecker.evaluate(500, "", null, "2.1.0").status);
        eq("eval.badJson", UpdateChecker.Status.ERROR, UpdateChecker.evaluate(200, "<html>", null, "2.1.0").status);
        eq("repo.const", "val9146/appplayground-android-releases", UpdateChecker.RELEASES_REPO);

        // v2.1.1 (PB-266) layout regression guard: Settings/tab screens must never stack.
        java.io.File maFile = new java.io.File("src/space/appplayground/app/MainActivity.java");
        ok("layout.source.found", maFile.isFile());
        {
            String ma = new String(java.nio.file.Files.readAllBytes(maFile.toPath()), "UTF-8");
            int mountIdx = ma.indexOf("private void mountScreen(View screen)");
            ok("layout.mountScreen.exists", mountIdx > 0);
            String mountBody = ma.substring(mountIdx, ma.indexOf("\n    }\n", mountIdx));
            ok("layout.mountScreen.clearsFirst",
                    mountBody.indexOf("contentHost.removeAllViews()") >= 0
                            && mountBody.indexOf("contentHost.removeAllViews()") < mountBody.indexOf("contentHost.addView("));
            ok("layout.mountScreen.opaqueBg", mountBody.contains("setBackgroundColor(UiKit.BG)"));
            eq("layout.contentHost.addView.onlyInMount", 1, countOf(ma, "contentHost.addView("));
            ok("layout.settings.noAsyncRestack", !ma.contains("if (currentTab == Tab.SETTINGS) renderSettingsScreen();"));
            ok("layout.settings.usesOpaqueScroll", ma.contains("ScrollView sv = newScreenScroll();"));
            int scrollIdx = ma.indexOf("private ScrollView newScreenScroll()");
            String scrollBody = ma.substring(scrollIdx, ma.indexOf("\n    }\n", scrollIdx));
            ok("layout.scroll.opaque", scrollBody.contains("setBackgroundColor(UiKit.BG)"));
            ok("layout.scroll.clipToPaddingFalse", scrollBody.contains("setClipToPadding(false)"));
            ok("layout.scroll.noFadingEdge", scrollBody.contains("setVerticalFadingEdgeEnabled(false)"));
            ok("layout.noWebView", !ma.contains("android.webkit"));
        }

        // ---- v2.2.0 (PB-273): Claims and Payouts (UA) v2 Active / Archived --------
        String fpA0 = repeat('a', 64), fpA2 = repeat('b', 64), fpR0 = repeat('c', 64);
        String claimsJson = "{\"today\":\"2026-12-22\",\"reports\":["
                + "{\"key\":\"day/2026-12-22/united_pay_claims_v2\",\"date\":\"2026-12-22\",\"report_type\":\"united_pay_claims_v2\","
                + "\"revision\":7,\"updated_at\":\"2026-12-22T15:00:00.000Z\",\"unread\":false,"
                + "\"fingerprints\":{\"active_claims\":[\"" + fpA0 + "\",\"" + repeat('d', 64) + "\",\"" + fpA2 + "\"],"
                + "\"archived_claims\":[\"" + fpR0 + "\"]},"
                + "\"data\":{\"summary\":{\"Total Claimed\":\"$1,500.00\",\"open_count\":\"2\",\"note_text\":\"hello\",\"pending_total\":\"$9.50\"},"
                + "\"active_claims\":[{\"claim\":\"Hotel\",\"amount_claimed\":\"$1,234.56\",\"status\":\"Submitted\"},"
                + "\"not-an-object\","
                + "{\"claim\":\"Meals\",\"amount_requested\":100,\"notes\":\"" + repeat('n', 60) + "\"}],"
                + "\"archived_claims\":[{\"claim\":\"Taxi\",\"amount_claimed\":\"($20.00)\",\"amount_paid\":\"45 USD\"}],"
                + "\"highlights\":[\"one\",\"two\"],\"notes\":\"Owner note\",\"extra_section\":{\"a\":1}}},"
                + "{\"key\":\"day/2026-12-20/united_pay_claims\",\"date\":\"2026-12-20\",\"report_type\":\"united_pay_claims\",\"revision\":1,"
                + "\"data\":{\"cases\":[{\"status\":\"paid\",\"expected\":10}]}}]}";
        List<Models.ReportRow> claimRowsList = Models.parseLaneReports(claimsJson);
        Models.ReportRow v2 = claimRowsList.get(0);
        // detection
        ok("claims.v2.detect", Models.isClaimsV2(v2));
        ok("claims.v2.legacyNotV2", !Models.isClaimsV2(claimRowsList.get(1)));
        ok("claims.v2.nullNotV2", !Models.isClaimsV2(null));
        ok("claims.legacy.hasCases", claimRowsList.get(1).data.optJSONArray("cases") != null);
        ok("claims.fingerprints.parsed", v2.fingerprints != null && v2.fingerprints.optJSONArray("active_claims").length() == 3);
        ok("claims.fingerprints.absentOnLegacy", claimRowsList.get(1).fingerprints == null);
        eq("claims.newestV2", v2.key, Models.newestOfType(claimRowsList, Models.CLAIMS_V2).key);
        eq("claims.default.v2", v2.key, Models.claimsDefault(claimRowsList).key);
        eq("claims.v2.label", "Active / Archived claims", Models.humanLabel("united_pay_claims_v2"));
        // claimsDefault: a NEWER legacy day report wins (client.js claimsDefault)
        List<Models.ReportRow> newerLegacy = Models.parseLaneReports("{\"reports\":["
                + "{\"key\":\"day/2026-12-23/board\",\"date\":\"2026-12-23\",\"report_type\":\"board\",\"updated_at\":\"2026-12-23T10:00:00Z\",\"data\":{}},"
                + "{\"key\":\"day/2026-12-22/united_pay_claims_v2\",\"date\":\"2026-12-22\",\"report_type\":\"united_pay_claims_v2\",\"updated_at\":\"2026-12-22T10:00:00Z\",\"data\":{}}]}");
        eq("claims.default.newerLegacy", "day/2026-12-23/board", Models.claimsDefault(newerLegacy).key);
        List<Models.ReportRow> olderLegacy = Models.parseLaneReports("{\"reports\":["
                + "{\"key\":\"day/2026-12-22/board\",\"date\":\"2026-12-22\",\"report_type\":\"board\",\"data\":{}},"
                + "{\"key\":\"day/2026-12-22/united_pay_claims_v2\",\"date\":\"2026-12-22\",\"report_type\":\"united_pay_claims_v2\",\"data\":{}}]}");
        eq("claims.default.sameDayPrefersV2", "day/2026-12-22/united_pay_claims_v2", Models.claimsDefault(olderLegacy).key);
        eq("claims.default.noV2", "day/2026-12-23/board", Models.claimsDefault(newerLegacy.subList(0, 1)).key);

        // amount parsing (database.js claimAmount)
        eq("amt.dollarComma", 1234.56, Models.claimAmount("$1,234.56"));
        eq("amt.plain", 1234.0, Models.claimAmount("1234"));
        eq("amt.negDollar", -5.0, Models.claimAmount("-$5"));
        eq("amt.paren", -5.0, Models.claimAmount("($5.00)"));
        eq("amt.usdSuffix", 12.5, Models.claimAmount("12.50 USD"));
        eq("amt.usdPrefix", 7.0, Models.claimAmount("USD 7"));
        eq("amt.number", 42.0, Models.claimAmount(42));
        eq("amt.text", null, Models.claimAmount("pending"));
        eq("amt.empty", null, Models.claimAmount(""));
        eq("amt.null", null, Models.claimAmount(null));
        eq("amt.nan", null, Models.claimAmount(Double.NaN));
        eq("amt.bool", null, Models.claimAmount(Boolean.TRUE));
        eq("amt.twoDots", null, Models.claimAmount("1.2.3"));

        // money column detection (client.js MONEY_COL)
        ok("money.amount_claimed", Models.isMoneyKey("amount_claimed"));
        ok("money.total_paid", Models.isMoneyKey("total_paid"));
        ok("money.not.claims_count", !Models.isMoneyKey("active_count"));
        ok("money.not.pay_rate", !Models.isMoneyKey("pay_rate"));
        ok("money.not.claim_id", !Models.isMoneyKey("claim_id"));
        eq("cell.money", "$1,234.56", Models.claimCellText("amount_claimed", "$1,234.56"));
        eq("cell.moneyNum", "$100.00", Models.claimCellText("amount_paid", 100));
        eq("cell.null", "—", Models.claimCellText("amount_paid", JSONObject.NULL));

        // summary alias resolution + fallback from rows
        Models.ClaimsView cv = Models.claimsView(v2, true);
        eq("claims.total_claimed.fromSummaryAlias", 1500.0, cv.totalClaimed);          // "Total Claimed" -> total_claimed
        eq("claims.active_count.fromSummaryAlias", 2.0, cv.activeCount);               // open_count "2"
        eq("claims.total_paid.fromRows", 45.0, cv.totalPaid);                          // no summary -> rows
        eq("claims.archived_count.fromRows", 1.0, cv.archivedCount);
        eq("claims.active_amount.fromRows", 1334.56, cv.activeAmount);                 // 1234.56 + 100
        eq("claims.archived_amount.paidFirst", 45.0, cv.archivedAmount);
        eq("claims.extra.count", 2, cv.summary.extra.size());                          // note_text, pending_total
        {
            java.util.Set<String> ek = new java.util.HashSet<>();
            for (Models.ClaimsSummaryExtra e : cv.summary.extra) ek.add(e.key);
            ok("claims.extra.keys", ek.contains("note_text") && ek.contains("pending_total") && !ek.contains("total_claimed"));
        }
        eq("claims.view.activeRequested", 1334.56, cv.activeRequested);
        eq("claims.view.archivedRequested", -20.0, cv.archivedRequested);
        eq("claims.view.archivedPaid", 45.0, cv.archivedPaid);
        // archived amount falls back to claimed when no archived row has a paid amount
        Models.ReportRow noPaid = Models.parseLaneReports("{\"reports\":[{\"key\":\"day/2026-12-22/united_pay_claims_v2\",\"report_type\":\"united_pay_claims_v2\","
                + "\"data\":{\"active_claims\":[],\"archived_claims\":[{\"amount\":\"$30\"}]}}]}").get(0);
        Models.ClaimsView np = Models.claimsView(noPaid, true);
        eq("claims.archived_amount.claimedFallback", 30.0, np.archivedAmount);
        eq("claims.totalPaid.nullWhenNone", null, np.totalPaid);
        eq("claims.usdOrDash.null", "—", Models.usdOrDash(np.totalPaid));
        ok("claims.noFingerprints.notMovable", !np.movable);
        eq("claims.dateOf.fromKey", "2026-12-22", Models.dateOf(noPaid));
        // KPI array summary shape
        Models.ClaimsSummary arrS = Models.claimsSummary(new JSONArray(
                "[{\"label\":\"Total paid\",\"value\":\"$2,000\"},{\"name\":\"Archived\",\"count\":4},{\"label\":\"Oldest\",\"value\":\"2026-01-01\"},{\"label\":\"x\"}]"));
        eq("summary.array.total_paid", 2000.0, arrS.out.get("total_paid"));
        eq("summary.array.archived_count", 4.0, arrS.out.get("archived_count"));
        eq("summary.array.extra", 1, arrS.extra.size());
        eq("summary.key.norm", "total_claimed", Models.summaryKey(" Total  Claimed! "));
        eq("summary.null", 0, Models.claimsSummary(null).out.size());

        // source index + fingerprint mapping (web idxOf + fingerprints[side][index])
        eq("claims.active.rows", 2, cv.active.size());                                 // non-object skipped
        eq("claims.active.0.idx", 0, cv.active.get(0).sourceIndex);
        eq("claims.active.1.idx", 2, cv.active.get(1).sourceIndex);                    // index in RAW array
        eq("claims.active.0.fp", fpA0, cv.active.get(0).fingerprint);
        eq("claims.active.1.fp", fpA2, cv.active.get(1).fingerprint);                  // fps[2], not fps[1]
        eq("claims.archived.0.fp", fpR0, cv.archived.get(0).fingerprint);
        eq("claims.side.archived", cv.archived, cv.side("archived"));
        eq("claims.side.default", cv.active, cv.side("bogus"));
        ok("claims.newest.movable", cv.movable);
        Models.ClaimsView notNewest = Models.claimsView(v2, false);
        ok("claims.notNewest.noButtons", !notNewest.movable && notNewest.active.get(0).fingerprint == null);
        List<Models.ClaimRow> badFp = Models.claimRows(new JSONArray("[{\"a\":1},{\"a\":2}]"), new JSONArray("[\"XYZ\"]"));
        ok("claims.fp.invalidOrMissing", badFp.get(0).fingerprint == null && badFp.get(1).fingerprint == null);
        ok("claims.fp.valid", Models.isFingerprint(fpA0) && !Models.isFingerprint("ABC") && !Models.isFingerprint(null));

        // move payload JSON (database.js claimMove strict schema)
        JSONObject mp = new JSONObject(Models.claimMovePayload("2026-12-22", 7, "archive", 2, fpA2));
        eq("move.keys", 5, mp.length());
        eq("move.date", "2026-12-22", mp.getString("date"));
        eq("move.revision", 7, mp.get("revision"));
        eq("move.direction", "archive", mp.getString("direction"));
        eq("move.index", 2, mp.get("index"));
        eq("move.fingerprint", fpA2, mp.getString("fingerprint"));
        // move response -> updated report replaces the row in place
        String moveResp = "{\"report\":{\"key\":\"day/2026-12-22/united_pay_claims_v2\",\"date\":\"2026-12-22\",\"report_type\":\"united_pay_claims_v2\","
                + "\"revision\":8,\"unread\":false,\"fingerprints\":{\"active_claims\":[\"" + fpA0 + "\"],\"archived_claims\":[\"" + fpR0 + "\",\"" + fpA2 + "\"]},"
                + "\"data\":{\"active_claims\":[{\"claim\":\"Hotel\",\"amount_claimed\":\"$1,234.56\"}],"
                + "\"archived_claims\":[{\"claim\":\"Taxi\",\"amount_paid\":\"45 USD\"},{\"claim\":\"Meals\",\"amount_requested\":100}]}}}";
        Models.ReportRow moved = Models.parseClaimMoveResponse(moveResp);
        ok("move.resp.parsed", moved != null && moved.revision == 8 && moved.fingerprints != null);
        List<Models.ReportRow> replaced = Models.replaceRow(claimRowsList, moved);
        eq("move.replace.sameSize", 2, replaced.size());
        eq("move.replace.rev", 8, replaced.get(0).revision);
        eq("move.replace.legacyKept", claimRowsList.get(1).key, replaced.get(1).key);
        Models.ClaimsView after = Models.claimsView(moved, true);
        eq("move.after.activeN", 1, after.active.size());
        eq("move.after.archivedN", 2, after.archived.size());
        eq("move.after.archived.1.fp", fpA2, after.archived.get(1).fingerprint);
        eq("move.resp.bad", null, Models.parseClaimMoveResponse("{\"error\":\"x\"}"));
        eq("move.resp.notJson", null, Models.parseClaimMoveResponse("<html>"));

        // ---- settlements lane metadata + all lanes (no 8 cap) ----------------
        eq("lane.settlements.title", "Class Action Settlements", Models.laneTitle("settlements"));
        eq("lane.settlements.subtitle", "Robo 2", Models.laneSubtitle("settlements"));
        eq("lane.settlements.short", "Settlements", Models.laneShortTitle("settlements"));
        ok("lane.order.fallbackNoSettlements", !Models.orderLanes(null).contains("settlements"));
        eq("lane.order.fallback8", 8, Models.orderLanes(null).size());
        List<String> srv10 = Arrays.asList("usage", "stock", "returns", "cards", "health", "united", "claims", "privacy", "settlements", "zeta");
        List<String> ord = Models.orderLanes(srv10);
        eq("lane.order.all10", 10, ord.size());
        eq("lane.order.settlementsAfterClaims", ord.indexOf("claims") + 1, ord.indexOf("settlements"));
        eq("lane.order.unknownLast", "zeta", ord.get(9));
        Models.LanesState ls9 = Models.parseLanes("{\"lanes\":[\"stock\",\"returns\",\"cards\",\"health\",\"united\",\"claims\",\"privacy\",\"usage\",\"settlements\"]}");
        eq("lanes.parse.9", 9, ls9.lanes.size());
        eq("lanes.ordered.9", 9, Models.orderLanes(ls9.lanes).size());
        eq("lanes.apps.keptBuiltins", 3, ls9.apps.size());

        // ---- source guards ----------------------------------------------------
        {
            String ma = new String(java.nio.file.Files.readAllBytes(maFile.toPath()), "UTF-8");
            String rr = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/ReportRenderers.java").toPath()), "UTF-8");
            String ac = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/ApiClient.java").toPath()), "UTF-8");
            String uk = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/UiKit.java").toPath()), "UTF-8");
            ok("hub.noLaneCap", !ma.contains("lanes.subList(0, 8)") && !ma.contains("lanes.size() > 8"));
            ok("search.noHardcoded8", !ma.contains("Loading all 8 lanes"));
            ok("claims.v2.wired", ma.contains("ReportRenderers.renderClaimsV2(") && ma.contains("ReportRenderers.renderClaims(this, body"));
            ok("claims.move.endpoint", ac.contains("\"/api/claims/move\"") && ac.contains("request(\"POST\", \"/api/claims/move\""));
            ok("claims.move.originHeader", ac.contains("conn.setRequestProperty(\"Origin\", Models.ORIGIN)"));
            ok("claims.move.toasts", ma.contains("\"Moved to Archived\"") && ma.contains("\"Moved to Active\""));
            ok("claims.move.staleMsg", ma.contains("This list changed since it loaded. It has been refreshed; please try again."));
            ok("claims.move.401signin", ma.contains("if (e.status == 401) {\n                        // Session expired: the normal sign-in screen.\n                        forceSignOutLocal();"));
            ok("settlements.icon", uk.contains("case \"settlements\": return R.drawable.ic_w_settlements;"));
            ok("settlements.drawable", new java.io.File("res/drawable/ic_w_settlements.xml").isFile());
            ok("noWebView.renderers", !rr.contains("android.webkit") && !ac.contains("android.webkit"));
        }

        // ---- v2.3.0 (PB-274): Class Action Settlements Active / Archives / Delete ----
        // Same id rule and expectations as the server test (settlements-state.test.js).
        eq("settle.norm.basic", "amazon return policy 2024", Models.settleNorm("  Amazon  Return-Policy (2024)! "));
        eq("settle.norm.accents", "cafe unicode", Models.settleNorm("Caf\u00e9 \u00dcn\u00efcode"));
        eq("settle.norm.null", "", Models.settleNorm(null));
        eq("settle.norm.jsonNull", "", Models.settleNorm(JSONObject.NULL));
        eq("settle.id.val", "chantix|val khazin", Models.settleId(new JSONObject("{\"case_name\":\"Chantix\",\"claimant\":\"Val Khazin\"}")));
        eq("settle.id.ana", "chantix|ana correa", Models.settleId(new JSONObject("{\"case_name\":\"Chantix\",\"claimant\":\"Ana Correa\"}")));
        eq("settle.id.noClaimant", "chantix|", Models.settleId(new JSONObject("{\"case_name\":\"Chantix\"}")));
        eq("settle.id.nullClaimant", "chantix|", Models.settleId(new JSONObject("{\"case_name\":\"Chantix\",\"claimant\":null}")));
        eq("settle.id.candidate", "new one|x", Models.settleId(new JSONObject("{\"candidate\":\"New One\",\"claimant\":\"X\"}")));
        eq("settle.id.item", "watch item|", Models.settleId(new JSONObject("{\"item\":\"Watch Item\"}")));
        eq("settle.id.title", "t|", Models.settleId(new JSONObject("{\"title\":\"T\"}")));
        eq("settle.id.explicitIdIgnored", "chantix|", Models.settleId(new JSONObject("{\"id\":\"abc\",\"case_name\":\"Chantix\"}")));
        eq("settle.id.noName", null, Models.settleId(new JSONObject("{\"status\":\"Paid\"}")));
        eq("settle.id.punctOnly", null, Models.settleId(new JSONObject("{\"case_name\":\"!!!\"}")));
        eq("settle.id.nonStringName", null, Models.settleId(new JSONObject("{\"case_name\":5}")));
        JSONObject longRow = new JSONObject();
        longRow.put("case_name", repeat('x', 900));
        longRow.put("claimant", repeat('y', 900));
        ok("settle.id.capped", Models.settleId(longRow).length() <= Models.SETTLE_ID_MAX && Models.isSettleId(Models.settleId(longRow)));
        for (String good : new String[]{"a|", "a b|c d", "chantix|val khazin"}) ok("settle.isId." + good, Models.isSettleId(good));
        for (String bad : new String[]{"", "|x", "A|b", "a|b|c", "a  b|", " a|", "a|b ", "a-b|", repeat('x', 400) + "|", null})
            ok("settle.isId.bad." + bad, !Models.isSettleId(bad));

        JSONObject sdata = new JSONObject("{\"summary\":{\"total_cases\":4},"
                + "\"cases\":[{\"case_name\":\"Synthetic Widget Settlement\",\"claimant\":\"Owner One\",\"status\":\"Paid\",\"paid_amount\":12.5},"
                + "{\"case_name\":\"Synthetic Widget Settlement\",\"claimant\":\"Second Person\",\"status\":\"Filed\"},"
                + "{\"case_name\":\"Synthetic Caf\u00e9 Breach\",\"claimant\":\"Owner One\",\"status\":\"Filed\",\"deadline\":\"2027-02-01\"},"
                + "{\"case_name\":\"Synthetic Pending Case\",\"status\":\"Pending\"}, 7, null],"
                + "\"filed_active_claims\":[{\"case_name\":\"Synthetic Widget Settlement\",\"claimant\":\"Second Person\",\"status\":\"Filed\"}],"
                + "\"new_candidates\":[{\"candidate\":\"Synthetic New Candidate\",\"claimant\":\"Owner One\",\"status\":\"Not filed\"}],"
                + "\"deadline_watch\":[{\"item\":\"Synthetic Caf\u00e9 Breach\",\"notes\":\"no claimant\"}],"
                + "\"notes\":\"Synthetic\"}");
        List<Models.SettleItem> sitems = Models.settleItems(sdata);
        String W1 = "synthetic widget settlement|owner one", W2 = "synthetic widget settlement|second person",
                CAFE = "synthetic cafe breach|owner one", PEND = "synthetic pending case|";
        eq("settle.items.count", 6, sitems.size());
        eq("settle.items.0", W1, sitems.get(0).id);
        eq("settle.items.1", W2, sitems.get(1).id);
        eq("settle.items.2", CAFE, sitems.get(2).id);
        eq("settle.items.3", PEND, sitems.get(3).id);
        eq("settle.items.4", "synthetic new candidate|owner one", sitems.get(4).id);
        eq("settle.items.4.section", "New candidate", sitems.get(4).section);
        eq("settle.items.5", "synthetic cafe breach|", sitems.get(5).id);
        eq("settle.items.5.section", "Deadline watch", sitems.get(5).section);
        eq("settle.items.caseSection", null, sitems.get(0).section);
        JSONObject noCases = new JSONObject(sdata.toString());
        noCases.put("cases", new JSONArray());
        List<Models.SettleItem> union = Models.settleItems(noCases);
        eq("settle.union.count", 3, union.size());
        eq("settle.union.0", W2, union.get(0).id);
        eq("settle.items.null", 0, Models.settleItems(null).size());
        eq("settle.items.junk", 0, Models.settleItems(new JSONObject("{\"cases\":\"nope\",\"new_candidates\":[null,3,{\"status\":\"x\"}]}")).size());
        eq("settle.items.missingCases", 1, Models.settleItems(new JSONObject("{\"not_open_yet\":[{\"case_name\":\"Later\"}]}")).size());

        String getBody = "{\"today\":\"2026-12-22\",\"reports\":[],\"settlements_state\":{\"states\":{\""
                + W1 + "\":\"archived\",\"" + W2 + "\":\"deleted\",\"BAD|x\":\"archived\",\"ok|\":\"weird\"},"
                + "\"counts\":{\"active\":4,\"archived\":1,\"deleted\":1},\"updated_at\":null}}";
        java.util.Map<String, String> sstates = Models.parseSettlementsState(getBody);
        eq("settle.state.parsedSize", 2, sstates.size());
        eq("settle.state.archived", "archived", Models.settleStateOf(sstates, W1));
        eq("settle.state.deleted", "deleted", Models.settleStateOf(sstates, W2));
        eq("settle.state.default", "active", Models.settleStateOf(sstates, CAFE));
        eq("settle.state.nullId", "active", Models.settleStateOf(sstates, null));
        eq("settle.state.absent", 0, Models.parseSettlementsState("{\"today\":\"x\",\"reports\":[]}").size());
        eq("settle.state.garbage", 0, Models.parseSettlementsState("not json").size());
        int[] scount = Models.settleCounts(sitems, sstates);
        eq("settle.counts", "4/1/1", scount[0] + "/" + scount[1] + "/" + scount[2]);
        eq("settle.side.active", 4, Models.settleSide(sitems, sstates, "active").size());
        eq("settle.side.archived", W1, Models.settleSide(sitems, sstates, "archived").get(0).id);
        // Colliding rows share state; counts per card.
        List<Models.SettleItem> dup = Models.settleItems(new JSONObject("{\"cases\":[{\"case_name\":\"Same\"},{\"case_name\":\"same!\"}]}"));
        java.util.Map<String, String> dupState = new java.util.HashMap<>();
        dupState.put("same|", "archived");
        eq("settle.collide.counts", 2, Models.settleCounts(dup, dupState)[1]);

        java.util.Map<String, String> resp = Models.parseSettleStateResponse("{\"ok\":true,\"itemId\":\"" + W1
                + "\",\"state\":\"archived\",\"previous\":\"active\",\"counts\":{\"active\":5,\"archived\":1,\"deleted\":0},\"states\":{\"" + W1 + "\":\"archived\"}}");
        ok("settle.resp.ok", resp != null && resp.size() == 1 && "archived".equals(resp.get(W1)));
        ok("settle.resp.notOk", Models.parseSettleStateResponse("{\"ok\":false,\"states\":{}}") == null);
        ok("settle.resp.noStates", Models.parseSettleStateResponse("{\"ok\":true}") == null);
        ok("settle.resp.garbage", Models.parseSettleStateResponse("<html>") == null);
        JSONObject pay = new JSONObject(Models.settleStatePayload(W1, "archive"));
        eq("settle.payload.keys", 2, pay.length());
        eq("settle.payload.itemId", W1, pay.getString("itemId"));
        eq("settle.payload.action", "archive", pay.getString("action"));
        eq("settle.target.archive", "archived", Models.settleTarget("archive"));
        eq("settle.target.restore", "active", Models.settleTarget("restore"));
        eq("settle.target.delete", "deleted", Models.settleTarget("delete"));
        eq("settle.target.bad", null, Models.settleTarget("purge"));
        eq("settle.undo.fromActive", "restore", Models.settleUndoAction("active"));
        eq("settle.undo.fromArchived", "archive", Models.settleUndoAction("archived"));
        eq("settle.undo.fromDeleted", "delete", Models.settleUndoAction("deleted"));
        java.util.Map<String, String> w = Models.withSettleState(sstates, CAFE, "deleted");
        ok("settle.with.add", "deleted".equals(w.get(CAFE)) && !sstates.containsKey(CAFE));
        ok("settle.with.remove", !Models.withSettleState(w, CAFE, "active").containsKey(CAFE));
        ok("settle.with.null", Models.withSettleState(null, "a|", "archived").size() == 1);
        eq("settle.tone.paid", 1, Models.settlePillTone("Paid"));
        eq("settle.tone.filed", 2, Models.settlePillTone(" filed "));
        eq("settle.tone.pending", 2, Models.settlePillTone("Pending"));
        eq("settle.tone.blocked", 3, Models.settlePillTone("Blocked"));
        eq("settle.tone.missed", 3, Models.settlePillTone("Missed"));
        eq("settle.tone.other", 0, Models.settlePillTone("Not open yet"));
        eq("settle.tone.null", 0, Models.settlePillTone(null));
        String primary = Models.settlePrimaryClaimant(sitems);
        eq("settle.primary", "owner one", primary);
        ok("settle.showClaimant.dupName", Models.settleShowClaimant(sitems, sitems.get(0), primary));
        ok("settle.showClaimant.other", Models.settleShowClaimant(sitems, sitems.get(1), primary));
        ok("settle.showClaimant.owner", !Models.settleShowClaimant(sitems, sitems.get(4), primary));
        ok("settle.showClaimant.nameAlsoInSection", Models.settleShowClaimant(sitems, sitems.get(2), primary));
        ok("settle.showClaimant.none", !Models.settleShowClaimant(sitems, sitems.get(3), primary));
        JSONObject det = Models.settleDetails(sdata, sstates);
        ok("settle.details.noCasesSummaryNotes", !det.has("cases") && !det.has("summary") && !det.has("notes"));
        eq("settle.details.filteredDeleted", 0, det.getJSONArray("filed_active_claims").length());
        eq("settle.details.keepActive", 1, det.getJSONArray("new_candidates").length());
        eq("settle.details.empty", 0, Models.settleDetails(null, sstates).length());

        {
            String ma = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/MainActivity.java").toPath()), "UTF-8");
            String rr = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/ReportRenderers.java").toPath()), "UTF-8");
            String ac = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/ApiClient.java").toPath()), "UTF-8");
            String sw = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/SettleSwipeRow.java").toPath()), "UTF-8");
            String mf = new String(java.nio.file.Files.readAllBytes(new java.io.File("AndroidManifest.xml").toPath()), "UTF-8");
            ok("settle.endpoint", ac.contains("request(\"POST\", \"/api/settlements/state\""));
            ok("settle.lanePayloadStates", ac.contains("Models.parseSettlementsState(r.body)"));
            ok("settle.wired", ma.contains("case \"settlements\":") && ma.contains("ReportRenderers.renderSettlements("));
            ok("settle.optimisticRollback", ma.contains("settleFailed(id, prev,") && ma.contains("withSettleState(settleStates, id, prev)"));
            ok("settle.undo6s", ma.contains("ui.postDelayed(undoHide, 6000)"));
            ok("settle.401signin", ma.contains("if (e.status == 401) {\n                        forceSignOutLocal();"));
            ok("settle.claimsStillWired", ma.contains("ReportRenderers.renderClaimsV2(") && rr.contains("\"Active\", activeN, \"Archived\", archivedN, \"claim\""));
            ok("settle.toggleLabels", rr.contains("\"Active\", counts[0], \"Archives\", counts[1]"));
            ok("settle.swipe.directionLock", sw.contains("Math.abs(dx) > Math.abs(dy) * 1.2f") && sw.contains("requestDisallowInterceptTouchEvent(true)"));
            ok("settle.swipe.snapBack", sw.contains("translationX(0)"));
            ok("settle.swipe.colors", sw.contains("ARCHIVE_COLOR") && sw.contains("RESTORE_COLOR") && sw.contains("DELETE_COLOR"));
            ok("settle.version", mf.contains("android:versionCode=\"25\"") && mf.contains("android:versionName=\"2.6.15\""));
            ok("settle.noWebView", !sw.contains("android.webkit") && !rr.contains("android.webkit"));
        }


        // ---- PB-277: Clothing Register SSO slug ------------------------------
        eq("sso.clothing.launchPath", "clothing", Models.inferSsoSlug("https://appplayground.space/api/sso/launch/clothing"));
        eq("sso.clothing.launchPathSlash", "clothing", Models.inferSsoSlug("https://appplayground.space/api/sso/launch/clothing/"));
        eq("sso.clothing.subdomain", "clothing", Models.inferSsoSlug("https://clothing.appplayground.space"));
        eq("sso.clothing.subdomainPath", "clothing", Models.inferSsoSlug("https://clothing.appplayground.space/items?x=1"));
        eq("sso.rcalc", "rcalc", Models.inferSsoSlug("https://rcalc.appplayground.space"));
        eq("sso.options", "options", Models.inferSsoSlug("https://options.appplayground.space/"));
        eq("sso.rcalc.launchPath", "rcalc", Models.inferSsoSlug("https://appplayground.space/api/sso/launch/rcalc"));
        eq("sso.unrelated", null, Models.inferSsoSlug("https://custom.appplayground.space"));
        eq("sso.unrelatedOther", null, Models.inferSsoSlug("https://example.com/clothing"));
        eq("sso.lookalikeHost", null, Models.inferSsoSlug("https://clothing.appplayground.space.evil.example"));
        eq("sso.httpNoSlug", null, Models.inferSsoSlug("http://appplayground.space/api/sso/launch/clothing"));
        eq("sso.null", null, Models.inferSsoSlug(null));
        Models.LanesState lsClothing = Models.parseLanes("{\"today\":\"2026-12-22\",\"lanes\":[\"health\"],"
                + "\"apps\":[{\"label\":\"Clothing Register\",\"url\":\"https://appplayground.space/api/sso/launch/clothing\"}]}");
        Models.AppTile clothingTile = null;
        for (Models.AppTile t : lsClothing.apps) if ("Clothing Register".equals(t.label)) clothingTile = t;
        ok("sso.clothing.tile", clothingTile != null && "clothing".equals(clothingTile.ssoSlug));

        // ---- PB-278: Health life expectancy / empty states -------------------
        String leNote = "Rough estimate, not medical advice. Baseline for a 45-year-old man with BMI 33 and resting HR near 79 is about 76 years (likely 73-79 yr range).\n"
                + "- Lose about 30 lb toward BMI under 30: adds about 1 to 3 years (BMI meta-analysis)\n"
                + "- Walk 8,000+ steps most days: adds about 1 to 2 years (steps cohort)\n"
                + "- Sleep 7-8 h consistently: adds about 0.5 to 1 years\n"
                + "- Lower resting HR below 70 with cardio: adds about 1 to 2 years (fitness studies)\n"
                + "Combined, these could plausibly add about 4-7 years.";
        HealthModel.LifeExpectancy le = HealthModel.parseLifeExpectancy(new JSONObject().put("years", 76).put("note", leNote));
        eq("le.value", "76 yrs", le.tileValue());
        eq("le.range", "73–79", le.range);
        eq("le.tileSub", "73–79 yr range", le.tileSub());
        ok("le.tileSub.short", le.tileSub().length() < 30 && !le.tileSub().contains("Baseline"));
        ok("le.baseline", le.baseline.startsWith("Baseline for a 45-year-old") && !le.baseline.toLowerCase().contains("medical advice"));
        eq("le.rows", 4, le.rows.size());
        eq("le.row0.change", "Lose about 30 lb toward BMI under 30", le.rows.get(0).change);
        eq("le.row0.adds", "1 to 3 years", le.rows.get(0).adds);
        eq("le.row0.detail", "BMI meta-analysis", le.rows.get(0).detail);
        eq("le.row2.detail", "", le.rows.get(2).detail);
        ok("le.combined", le.combined.startsWith("Combined,") && le.combined.contains("4-7 years"));
        ok("le.hasCard", le.hasCard);
        ok("le.oneDisclaimer", !le.baseline.contains("medical advice") && !le.combined.contains("medical advice") && !le.tileSub().contains("medical advice"));
        HealthModel.LifeExpectancy leInline = HealthModel.parseLifeExpectancy(new JSONObject().put("years", 76).put("note", leNote.replace("\n", " ")));
        eq("le.inline.rows", 4, leInline.rows.size());
        ok("le.inline.combined", leInline.combined.startsWith("Combined"));
        HealthModel.LifeExpectancy lePlain = HealthModel.parseLifeExpectancy(new JSONObject().put("years", 80).put("note", "Good trend overall.\nKeep walking."));
        eq("le.plain", "Good trend overall.\nKeep walking.", lePlain.plain);
        eq("le.plain.rows", 0, lePlain.rows.size());
        ok("le.plain.card", lePlain.hasCard);
        HealthModel.LifeExpectancy leNum = HealthModel.parseLifeExpectancy(77);
        ok("le.num", !leNum.hasCard && "77 yrs".equals(leNum.tileValue()) && HealthModel.LE_DISCLAIMER.equals(leNum.tileSub()));
        eq("le.lowHigh", "73–79", HealthModel.parseLifeExpectancy(new JSONObject().put("years", 76).put("low", 73).put("high", 79)).range);
        eq("le.rangeBmiIgnored", "", HealthModel.leRange("BMI 33-40"));
        eq("le.null", "—", HealthModel.parseLifeExpectancy(null).tileValue());
        ok("empty.null", HealthModel.isEmptyData(null) && HealthModel.isEmptyData(JSONObject.NULL));
        ok("empty.arr", HealthModel.isEmptyData(new JSONArray()) && HealthModel.isEmptyTable(new JSONArray("[]")));
        ok("empty.points", HealthModel.isEmptyData(new JSONObject("{\"points\":[]}")));
        ok("empty.notEmpty", !HealthModel.isEmptyData(new JSONArray("[{\"a\":1}]")) && !HealthModel.isEmptyTable(new JSONArray("[{\"a\":1}]")));
        ok("empty.stringsTable", HealthModel.isEmptyTable(new JSONArray("[\"x\"]")));

        // ---- PB-275: Credit Card Max offers_v2 model --------------------------
        JSONObject ov2 = new JSONObject("{\"as_of\":\"2026-12-17\",\"summary\":{\"groups_retained\":2841},"
                + "\"utilities_offers\":[{\"merchant\":\"Total Wireless\",\"cashback_offer\":\"Spend $15 or more, earn $15 back\",\"cards\":\"Amex -- Blue Cash Everyday ••6008\",\"expires\":\"Dec 31, 2026\",\"already_pays\":\"Yes (prior mark)\"},"
                + "{\"merchant\":\"totalwireless.com\",\"cashback_offer\":\"Earn 9% Back.\",\"cards\":\"Citi -- Citi Custom Cash ••5416; Citi Strata ••5345\",\"expires\":\"Dec 18, 2026\",\"already_pays\":\"Not marked\"}],"
                + "\"where_you_shop\":[{\"merchant\":\"Kroger\",\"cashback_offer\":\"Earn 10% back ($10 back)\",\"cards\":\"Amex -- Hilton ••6002\",\"expires\":\"No expiry listed\",\"prior_shopping\":\"12× / $2,501\"}],"
                + "\"expiring_soon\":[{\"merchant\":\"Piada\",\"cashback_offer\":\"Earn 15% ($8 back)\",\"cards\":\"BofA -- Business Customized Cash ••5531\",\"expires\":\"Dec 22, 2026\",\"activation\":\"Unconfirmed\",\"extra_col\":\"x\"}]}");
        List<Offers.Item> oit = Offers.items(ov2, Offers.V2);
        eq("offers.v2.items", 4, oit.size());
        eq("offers.v2.secOrder", "utilities", oit.get(0).sec);
        eq("offers.v2.splitCards", 2, oit.get(1).cardList.size());
        ok("offers.v2.issuer", oit.get(1).issuers.contains("Citi") && oit.get(3).issuers.contains("BofA"));
        ok("offers.v2.more", oit.get(3).more.containsKey("extra_col"));
        long oref = Offers.refDay(ov2, "2026-12-22");
        Offers.Filter of = new Offers.Filter();
        eq("offers.filter.all", 4, Offers.filter(oit, of, oref).size());
        of.q = "citi strata";
        eq("offers.filter.search", 1, Offers.filter(oit, of, oref).size());
        of.reset();
        of.exp = "7";
        eq("offers.filter.exp7asOf", 2, Offers.filter(oit, of, oref).size());
        of.reset();
        of.exp = "none";
        eq("offers.filter.noExpiry", "Kroger", Offers.filter(oit, of, oref).get(0).merchant);
        of.reset();
        of.quicken = true;
        eq("offers.filter.quicken", 2, Offers.filter(oit, of, oref).size());
        of.reset();
        of.issuer = "Amex";
        of.sec = "shop";
        eq("offers.filter.and", 1, Offers.filter(oit, of, oref).size());
        of.reset();
        of.sort = "value";
        eq("offers.sort.value", "Total Wireless", Offers.filter(oit, of, oref).get(0).merchant);
        of.sort = "az";
        eq("offers.sort.az", "Kroger", Offers.filter(oit, of, oref).get(0).merchant);
        eq("offers.showing", "Showing 1 of 2,800", Offers.showing(1, 2800));
        List<Models.ReportRow> cardsRows = Models.parseLaneReports("{\"reports\":["
                + "{\"key\":\"day/2026-12-22/offers_v2\",\"date\":\"2026-12-22\",\"report_type\":\"offers_v2\",\"data\":{}},"
                + "{\"key\":\"day/2026-12-21/offers\",\"date\":\"2026-12-21\",\"report_type\":\"offers\",\"data\":{\"offers\":[]}}]}");
        eq("offers.cardsDefault", "day/2026-12-22/offers_v2", Offers.cardsDefault(cardsRows).key);
        eq("offers.typesV2First", Arrays.asList("offers_v2", "offers"), Models.visibleReportTypes("cards", cardsRows));
        eq("offers.label", "Rewards Offers Report", Models.typeLabel("cards", "offers_v2"));

        // ---- PB-276: legacy United pay claims hidden once v2 exists ----------
        List<Models.ReportRow> withV2 = Models.parseLaneReports("{\"reports\":["
                + "{\"key\":\"day/2026-12-23/united_pay_claims\",\"date\":\"2026-12-23\",\"report_type\":\"united_pay_claims\",\"updated_at\":\"2026-12-23T10:00:00Z\",\"data\":{}},"
                + "{\"key\":\"day/2026-12-22/united_pay_claims_v2\",\"date\":\"2026-12-22\",\"report_type\":\"united_pay_claims_v2\",\"updated_at\":\"2026-12-22T10:00:00Z\",\"data\":{}},"
                + "{\"key\":\"day/2026-12-21/losses\",\"date\":\"2026-12-21\",\"report_type\":\"losses\",\"data\":{}}]}");
        eq("claims.hide.types", Arrays.asList("united_pay_claims_v2", "losses"), Models.visibleReportTypes("claims", withV2));
        ok("claims.hide.isHidden", Models.isHiddenType("claims", withV2, "united_pay_claims"));
        eq("claims.hide.defaultV2EvenIfLegacyNewer", "day/2026-12-22/united_pay_claims_v2", Models.claimsDefault(withV2).key);
        List<Models.ReportRow> legacyOnly = withV2.subList(0, 1);
        eq("claims.hide.legacyOnlyReachable", Arrays.asList("united_pay_claims"), Models.visibleReportTypes("claims", legacyOnly));
        ok("claims.hide.legacyOnlyNotHidden", !Models.isHiddenType("claims", legacyOnly, "united_pay_claims"));
        eq("claims.hide.legacyOnlyDefault", "day/2026-12-23/united_pay_claims", Models.claimsDefault(legacyOnly).key);
        ok("claims.hide.otherLaneUntouched", !Models.isHiddenType("cards", withV2, "united_pay_claims"));
        {
            String ma2 = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/MainActivity.java").toPath()), "UTF-8");
            String rr2 = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/ReportRenderers.java").toPath()), "UTF-8");
            ok("wired.offersScreen", ma2.contains("OffersScreen.build(this, selectedRow, cardsToday, wide, offersState, cardsHeader, cardsFooter)"));
            ok("wired.visibleTypes", ma2.contains("Models.visibleReportTypes(laneId, rows)") && ma2.contains("← Active / Archived claims"));
            ok("wired.lifeCard", rr2.contains("buildLifeCard(ctx, le)") && rr2.contains("\"Life expectancy & how to extend it\""));
            ok("wired.noData", rr2.contains("\"No data yet: \""));
        }

        // ---- PB-373: What's New (whats_new) + Clear New ---------------------------
        {
            String lane = "{\"today\":\"2026-12-28\",\"reports\":["
                    + "{\"key\":\"day/2026-12-28/travel_overview\",\"date\":\"2026-12-28\",\"report_type\":\"travel_overview\",\"revision\":1,\"unread\":true,\"data\":{}},"
                    + "{\"key\":\"day/2026-12-28/trip_brief/A3053\",\"date\":\"2026-12-28\",\"report_type\":\"trip_brief\",\"revision\":1,\"unread\":true,\"data\":{}},"
                    + "{\"key\":\"day/2026-12-27/trip_brief/A3053\",\"date\":\"2026-12-27\",\"report_type\":\"trip_brief\",\"revision\":1,\"unread\":false,\"data\":{}},"
                    + "{\"key\":\"rolling/2026-11-01/travel_overview\",\"report_type\":\"travel_overview\",\"revision\":1,\"unread\":true,\"data\":{}}],"
                    + "\"whats_new\":[{\"key\":\"day/2026-12-28/trip_brief/A3053\",\"revision\":1,\"name\":\"Trip brief A3053 · Dec 28\","
                    + "\"title\":\"A3053 Punta Cana packing brief\",\"heading\":\"New for Dec 28 · compared with Dec 27\",\"summary\":\"2 changes: Weather, Packing / docs\","
                    + "\"updated_at\":\"2026-12-28T12:20:00Z\",\"updated_ct\":\"Dec 28, 6:20 AM CT\",\"kind\":\"new_day\",\"sections\":["
                    + "{\"section\":\"Weather\",\"items\":[{\"change\":\"changed\",\"text\":\"Punta Cana · Dec 28 · high °F: changed from 84 to 86\"}],\"more\":0},"
                    + "{\"section\":\"Packing / docs\",\"items\":[{\"change\":\"added\",\"text\":\"Added Swimsuits\"}],\"more\":3}]},"
                    + "{\"key\":\"day/2026-12-28/travel_overview\",\"revision\":1,\"name\":\"Travel overview · Dec 28\",\"heading\":\"New report\",\"summary\":\"New report: Travel overview\","
                    + "\"updated_at\":\"2026-12-28T12:19:00Z\",\"updated_ct\":\"Dec 28, 6:19 AM CT\",\"kind\":\"new\",\"sections\":[]},{\"bad\":1}]}";
            List<Models.WhatsNew> wn = Models.parseWhatsNew(lane);
            eq("wn.count", 2, wn.size());
            Models.WhatsNew b = wn.get(0);
            eq("wn.name", "Trip brief A3053 · Dec 28", b.name);
            eq("wn.title", "A3053 Punta Cana packing brief", b.title);
            eq("wn.ct", "Dec 28, 6:20 AM CT", b.updatedCt);
            eq("wn.sections", 2, b.sections.size());
            eq("wn.section", "Packing / docs", b.sections.get(1).section);
            eq("wn.more", 3, b.sections.get(1).more);
            eq("wn.line.change", "added", b.sections.get(1).items.get(0).change);
            eq("wn.line.strip", "Swimsuits", Models.wnLineText(b.sections.get(1).items.get(0)));
            eq("wn.line.keep", "Punta Cana · Dec 28 · high °F: changed from 84 to 86", Models.wnLineText(b.sections.get(0).items.get(0)));
            ok("wn.title.null", wn.get(1).title == null);
            // Older server / malformed payloads never break the lane.
            eq("wn.absent", 0, Models.parseWhatsNew("{\"reports\":[]}").size());
            eq("wn.malformed", 0, Models.parseWhatsNew("not json").size());
            eq("wn.notArray", 0, Models.parseWhatsNew("{\"whats_new\":{}}").size());

            // Unread count for "N new" ignores the report on screen and non-day keys.
            List<Models.ReportRow> rows = Models.parseLaneReports(lane);
            Models.ReportRow ov = Models.rowForKey(rows, "day/2026-12-28/travel_overview");
            eq("wn.unreadOthers.overviewOnScreen", 1, Models.unreadOthers(rows, ov));
            eq("wn.unreadOthers.none", 2, Models.unreadOthers(rows, null));
            ok("wn.rowForKey.missing", Models.rowForKey(rows, "day/x") == null);

            // Merge keeps shown entries until cleared; newer revision replaces; newest first.
            List<Models.WhatsNew> kept = Models.mergeWhatsNew(wn, new java.util.ArrayList<Models.WhatsNew>());
            eq("wn.merge.kept", 2, kept.size());
            String upd = "{\"whats_new\":[{\"key\":\"day/2026-12-28/travel_overview\",\"revision\":2,\"name\":\"Travel overview · Dec 28\","
                    + "\"heading\":\"Updated · revision 2 (was 1)\",\"summary\":\"1 change: Notes\",\"updated_at\":\"2026-12-28T13:00:00Z\",\"sections\":[]}]}";
            List<Models.WhatsNew> merged = Models.mergeWhatsNew(kept, Models.parseWhatsNew(upd));
            eq("wn.merge.size", 2, merged.size());
            eq("wn.merge.newestFirst", "day/2026-12-28/travel_overview", merged.get(0).key);
            eq("wn.merge.replaced", 2, merged.get(0).revision);
            eq("wn.merge.nullSafe", 1, Models.mergeWhatsNew(null, Models.parseWhatsNew(upd)).size());

            String ma = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/MainActivity.java").toPath()), "UTF-8");
            String api = new String(java.nio.file.Files.readAllBytes(new java.io.File("src/space/appplayground/app/ApiClient.java").toPath()), "UTF-8");
            ok("wn.api.readAll", api.contains("\"/api/\" + lane + \"/read-all\", \"{}\", true"));
            ok("wn.api.parse", api.contains("Models.parseWhatsNew(r.body)"));
            ok("wn.wired.clear", ma.contains("api.markAllRead(laneId)") && ma.contains("ReportNotifier.clearLane(getApplicationContext(), laneId)"));
            ok("wn.wired.card", countOf(ma, "whatsNewCard(") >= 4 && ma.contains("WhatsNewCard.headerStrip("));
            ok("wn.wired.merge", ma.contains("Models.mergeWhatsNew(laneWhatsNew.get(laneId), payload.whatsNew)"));
        }

        System.out.println("ALL_TESTS_PASSED count=" + passed + " cards_2800_parse_and_filter_ms=" + dt);
    }
}
