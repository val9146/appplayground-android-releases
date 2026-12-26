package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * PB-334 / PB-338: pure model for the Rep Bot "Website Analytics" report (lane
 * rep, report_type website_analytics). PB-334 parsing (sections, known keys,
 * top-10 progress, labels) plus the PB-338 Claims & Payouts layout data: the
 * 2x2 total cards (search clicks, impressions, avg position, Cloudflare
 * visits), the "This week" / "Archive" toggle counts, the per-view summary
 * cards and the list rows (queries + top pages) grouped by week. No Android
 * dependencies (unit-tested).
 */
public final class RepModel {
    private RepModel() {}

    public static final String LANE = "rep";
    public static final String TYPE = "website_analytics";
    public static final String NOT_YET = "Not yet available";
    public static final List<String> KNOWN = Arrays.asList(
            "site", "week_start", "week_end", "headline", "search_queries", "top_pages", "cloudflare",
            "new_content", "profiles_added", "top10_progress", "notes");
    public static final Set<String> QUERY_KEYS = new HashSet<>(Arrays.asList("query", "clicks", "impressions", "avg_position", "change_note"));
    public static final Set<String> PAGE_KEYS = new HashSet<>(Arrays.asList("page", "clicks", "impressions", "avg_position"));
    public static final Set<String> CONTENT_KEYS = new HashSet<>(Arrays.asList("title", "page", "published", "kind"));
    public static final Set<String> PROFILE_KEYS = new HashSet<>(Arrays.asList("profile", "site", "added", "note"));
    public static final Set<String> CLOUD_KEYS = new HashSet<>(Arrays.asList("status", "visits", "page_views", "note"));
    public static final Set<String> TOP10_KEYS = new HashSet<>(Arrays.asList(
            "goal", "target_results", "owned_in_top10", "positive_in_top10", "checked", "query", "note"));
    private static final Pattern NAME_Q = Pattern.compile("^\\s*val(entin)?\\s+khazin\\s*$", Pattern.CASE_INSENSITIVE);

    static JSONObject obj(JSONObject x, String k) {
        JSONObject o = x == null ? null : x.optJSONObject(k);
        return o == null ? new JSONObject() : o;
    }

    static List<JSONObject> rows(JSONObject x, String k) {
        return ReportDesign.objs(x == null ? null : x.optJSONArray(k));
    }

    /** The name-query rows ("Val Khazin", "Valentin Khazin"); all queries when none match. */
    public static List<JSONObject> nameQueries(JSONObject x) {
        List<JSONObject> all = rows(x, "search_queries"), named = new ArrayList<>();
        for (JSONObject q : all) if (NAME_Q.matcher(q.optString("query", "")).matches()) named.add(q);
        return named.isEmpty() ? all : named;
    }

    public static double sum(List<JSONObject> list, String key) {
        double t = 0;
        for (JSONObject r : list) {
            Double n = ReportDesign.num(r.opt(key));
            if (n != null) t += n;
        }
        return t;
    }

    public static boolean cloudflareLive(JSONObject x) {
        JSONObject cf = obj(x, "cloudflare");
        return ReportDesign.num(cf.opt("visits")) != null || ReportDesign.num(cf.opt("page_views")) != null;
    }

    /** Goal (default 8). */
    public static double goal(JSONObject x) {
        Double g = ReportDesign.num(obj(x, "top10_progress").opt("goal"));
        return g != null && g > 0 ? g : 8;
    }

    public static double target(JSONObject x) {
        Double t = ReportDesign.num(obj(x, "top10_progress").opt("target_results"));
        return t != null && t > 0 ? t : 10;
    }

    /** Owned results in the top 10, or null when not reported. */
    public static Double owned(JSONObject x) {
        return ReportDesign.num(obj(x, "top10_progress").opt("owned_in_top10"));
    }

    /** "0 of 8" (or a dash when owned_in_top10 is missing). */
    public static String progressText(JSONObject x) {
        Double o = owned(x);
        return o == null ? ReportDesign.DASH : n(o) + " of " + n(goal(x));
    }

    /** Progress bar 0..100 toward the goal. */
    public static double progressPct(JSONObject x) {
        Double o = owned(x);
        return o == null ? 0 : Math.max(0, Math.min(100, o / goal(x) * 100));
    }

    public static String progressTitle(JSONObject x) {
        return "Progress toward " + n(goal(x)) + " of the top " + n(target(x)) + " search results";
    }

    /** "Dec 19 – Dec 25, 2026" (same year) or both full dates. */
    public static String weekRange(JSONObject x) {
        String a = x == null ? "" : x.optString("week_start", ""), b = x == null ? "" : x.optString("week_end", "");
        String da = ReportDesign.date(a), db = ReportDesign.date(b);
        if (a.length() == 10 && b.length() == 10 && a.substring(0, 4).equals(b.substring(0, 4)) && da.endsWith(", " + a.substring(0, 4)))
            da = da.substring(0, da.length() - 6);
        return da + " – " + db;
    }

    public static String count(String one, int n) {
        String many = one.endsWith("y") ? one.substring(0, one.length() - 1) + "ies" : one + "s";
        return Models.fmtNum(n, 0) + " " + (n == 1 ? one : many);
    }

    /** Average position with 1 decimal (3.1, 9). */
    public static String position(Object v) {
        Double d = ReportDesign.num(v);
        return d != null ? Models.fmtNum(d, 1) : ReportDesign.blank(v) ? ReportDesign.DASH : ReportDesign.text(v);
    }

    // ---- PB-338: Claims & Payouts layout data ---------------------------------------

    /** Kind values of the list rows (also the All / Queries / Top pages filter pill labels). */
    public static final String KIND_QUERY = "Queries";
    public static final String KIND_PAGE = "Top pages";
    /** Synthetic keys added to each list row (never shown as fields; skipped in the expanded row). */
    public static final String K_KIND = "_kind";
    public static final String K_LABEL = "_label";
    public static final String K_WEEK_START = "_week_start";
    public static final String K_WEEK_END = "_week_end";
    public static final String K_REPORT = "_report";

    /** True when the row is a Website Analytics report (type, or the rep data shape). */
    public static boolean isRep(Models.ReportRow r) {
        if (r == null) return false;
        if (TYPE.equals(r.reportType)) return true;
        JSONObject x = r.data;
        return x != null && (x.optJSONArray("search_queries") != null || x.optJSONArray("top_pages") != null);
    }

    public static double totalClicks(JSONObject x) { return sum(rows(x, "search_queries"), "clicks"); }

    public static double totalImpressions(JSONObject x) { return sum(rows(x, "search_queries"), "impressions"); }

    /**
     * Average position over search_queries: impressions-weighted over the queries
     * that have a position (and impressions); a plain average when no query has
     * impressions; null when no query has a position.
     */
    public static Double avgPosition(JSONObject x) {
        double wSum = 0, w = 0, pSum = 0;
        int n = 0;
        for (JSONObject q : rows(x, "search_queries")) {
            Double p = ReportDesign.num(q.opt("avg_position"));
            if (p == null) continue;
            pSum += p;
            n++;
            Double im = ReportDesign.num(q.opt("impressions"));
            if (im != null && im > 0) { wSum += p * im; w += im; }
        }
        if (w > 0) return wSum / w;
        return n > 0 ? pSum / n : null;
    }

    /** True when {@link #avgPosition} is impressions-weighted (not the plain-average fallback). */
    public static boolean avgWeighted(JSONObject x) {
        for (JSONObject q : rows(x, "search_queries")) {
            Double im = ReportDesign.num(q.opt("impressions"));
            if (ReportDesign.num(q.opt("avg_position")) != null && im != null && im > 0) return true;
        }
        return false;
    }

    /** Avg position text: one decimal (4.7), or a dash when there is none. */
    public static String avgPositionText(JSONObject x) {
        Double a = avgPosition(x);
        return a == null ? ReportDesign.DASH : Models.fmtNum(Math.round(a * 10) / 10.0, 1);
    }

    /**
     * The 2x2 total cards, same order of tones as the native claims snapshot
     * (navy, green, amber, blue): Search clicks, Impressions, Avg position,
     * Cloudflare visits ("Not yet available" in the plain ink style when missing).
     */
    public static List<ReportDesign.Kpi> totalKpis(JSONObject x) {
        List<ReportDesign.Kpi> out = new ArrayList<>();
        JSONObject cf = obj(x, "cloudflare");
        boolean live = ReportDesign.num(cf.opt("visits")) != null;
        Double avg = avgPosition(x);
        out.add(new ReportDesign.Kpi("Search clicks", n(totalClicks(x)), weekRange(x), "navy", "search_clicks"));
        out.add(new ReportDesign.Kpi("Impressions", n(totalImpressions(x)), "Google Search", "em", "impressions"));
        out.add(new ReportDesign.Kpi("Avg position", avgPositionText(x),
                avg == null ? "Google Search" : avgWeighted(x) ? "Google Search · impressions-weighted" : "Google Search · average",
                "amb", "avg_position"));
        out.add(new ReportDesign.Kpi("Cloudflare visits", live ? ReportDesign.count(cf.opt("visits")) : NOT_YET,
                live && ReportDesign.num(cf.opt("page_views")) != null ? ReportDesign.count(cf.opt("page_views")) + " page views" : "Web Analytics",
                live ? "sky" : "", "cloudflare_visits"));
        return out;
    }

    /** "This week (n)": query + top page rows of the displayed report. */
    public static int weekCount(JSONObject x) {
        return rows(x, "search_queries").size() + rows(x, "top_pages").size();
    }

    /** Summary cards under the toggle (claims view-snapshot style). */
    public static List<ReportDesign.Kpi> viewKpis(JSONObject x, boolean archive, int earlierReports, int archivedRows) {
        List<ReportDesign.Kpi> out = new ArrayList<>();
        if (archive) {
            out.add(new ReportDesign.Kpi("Earlier reports", Models.fmtNum(earlierReports, 0), "Stored Website Analytics reports", "navy", "earlier_reports"));
            out.add(new ReportDesign.Kpi("Archived rows", Models.fmtNum(archivedRows, 0), "Queries + top pages", "sky", "archived_rows"));
            return out;
        }
        String site = x == null ? "" : x.optString("site", "").trim();
        out.add(new ReportDesign.Kpi("Website", site.isEmpty() ? ReportDesign.DASH : site, weekRange(x), "navy", "site"));
        out.add(new ReportDesign.Kpi("Queries", Models.fmtNum(rows(x, "search_queries").size(), 0), "Google Search", "amb", "queries"));
        out.add(new ReportDesign.Kpi("Top pages", Models.fmtNum(rows(x, "top_pages").size(), 0), "Google Search", "sky", "top_pages"));
        if (x != null && x.optJSONObject("top10_progress") != null) {
            ReportDesign.Kpi p = new ReportDesign.Kpi("Top 10 progress", progressText(x), "", "em", "top10");
            p.bar = progressPct(x);
            out.add(p);
        }
        return out;
    }

    /**
     * List rows of one report: every search query then every top page (source
     * order), each a copy of the bot's row plus the synthetic kind / label / week
     * keys (the bot's own fields are never changed).
     */
    public static List<JSONObject> listRows(JSONObject x, String reportKey) {
        List<JSONObject> out = new ArrayList<>();
        String ws = x == null ? "" : x.optString("week_start", "").trim();
        String we = x == null ? "" : x.optString("week_end", "").trim();
        String[][] parts = {{"search_queries", KIND_QUERY, "query"}, {"top_pages", KIND_PAGE, "page"}};
        for (String[] p : parts) {
            for (JSONObject r : rows(x, p[0])) {
                JSONObject c = new JSONObject();
                try {
                    for (java.util.Iterator<String> it = r.keys(); it.hasNext(); ) {
                        String k = it.next();
                        c.put(k, r.opt(k));
                    }
                    c.put(K_KIND, p[1]);
                    String lbl = ReportDesign.blank(r.opt(p[2])) ? "" : String.valueOf(r.opt(p[2])).trim();
                    c.put(K_LABEL, lbl);
                    c.put(K_WEEK_START, ws);
                    c.put(K_WEEK_END, we);
                    if (reportKey != null) c.put(K_REPORT, reportKey);
                } catch (Exception ignored) {}
                out.add(c);
            }
        }
        return out;
    }

    /**
     * The other stored rep reports for the Archive view: every Website Analytics
     * row of the lane except the displayed one, one report per week (the first,
     * i.e. newest, in the lane's order), weeks equal to the displayed week left
     * out (same data), newest week first; reports without a week last.
     */
    public static List<Models.ReportRow> archiveReports(List<Models.ReportRow> laneRows, Models.ReportRow current) {
        List<Models.ReportRow> out = new ArrayList<>();
        if (laneRows == null) return out;
        String curWeek = current != null && current.data != null ? current.data.optString("week_start", "").trim() : "";
        Set<String> seen = new HashSet<>();
        if (!curWeek.isEmpty()) seen.add(curWeek);
        for (Models.ReportRow r : laneRows) {
            if (r == null || !isRep(r)) continue;
            if (current != null && r.key != null && r.key.equals(current.key)) continue;
            String w = r.data != null ? r.data.optString("week_start", "").trim() : "";
            if (!w.isEmpty() && !seen.add(w)) continue;
            out.add(r);
        }
        final java.util.Map<Models.ReportRow, Integer> pos = new java.util.HashMap<>();
        for (int i = 0; i < out.size(); i++) pos.put(out.get(i), i);
        java.util.Collections.sort(out, (a, b) -> {
            String wa = a.data != null ? a.data.optString("week_start", "").trim() : "";
            String wb = b.data != null ? b.data.optString("week_start", "").trim() : "";
            if (wa.isEmpty() != wb.isEmpty()) return wa.isEmpty() ? 1 : -1;
            int c = wb.compareTo(wa);
            return c != 0 ? c : pos.get(a) - pos.get(b);
        });
        return out;
    }

    /** Archive list rows: the rows of {@link #archiveReports}, newest week first. */
    public static List<JSONObject> archiveRows(List<Models.ReportRow> reports) {
        List<JSONObject> out = new ArrayList<>();
        if (reports == null) return out;
        for (Models.ReportRow r : reports) out.addAll(listRows(r.data, r.key));
        return out;
    }

    private static final Pattern ISO_DAY = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    /** Week group of a list row: "DEC 19 – DEC 25, 2026", newest week first; NO WEEK last. */
    public static LedgerModel.GroupKey weekGroup(JSONObject r) {
        String ws = r == null ? "" : r.optString(K_WEEK_START, "").trim();
        String we = r == null ? "" : r.optString(K_WEEK_END, "").trim();
        if (ws.isEmpty() && we.isEmpty()) return new LedgerModel.GroupKey("none", "NO WEEK", "1", true);
        JSONObject w = new JSONObject();
        try {
            w.put("week_start", ws);
            w.put("week_end", we);
        } catch (Exception ignored) {}
        String label = weekRange(w).toUpperCase(Locale.US);
        String sortDay = ISO_DAY.matcher(ws).matches() ? ws : ISO_DAY.matcher(we).matches() ? we : "";
        String order;
        if (sortDay.isEmpty()) order = "0" + "99999999" + ws;
        else {
            long d = Long.parseLong(sortDay.replace("-", ""));
            order = "0" + String.format(Locale.US, "%08d", 99999999L - d);
        }
        return new LedgerModel.GroupKey(ws + "|" + we, label, order, false);
    }

    public static List<LedgerModel.GroupKey> weekGroups(List<JSONObject> rows) {
        List<LedgerModel.GroupKey> out = new ArrayList<>();
        for (JSONObject r : rows) out.add(weekGroup(r));
        return out;
    }

    /** Group header info: "5 rows · 3 clicks". */
    public static String groupInfo(List<JSONObject> rs) {
        return count("row", rs.size()) + LedgerModel.SEP + n(sum(rs, "clicks")) + " click" + (sum(rs, "clicks") == 1 ? "" : "s");
    }

    /** Row indices matching a kind filter ("" = All), the same rule as the ledger's filter pills. */
    public static List<Integer> filter(List<JSONObject> rows, String kind) {
        List<Integer> out = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            if (kind == null || kind.isEmpty() || kind.equals(rows.get(i).optString(K_KIND, ""))) out.add(i);
        }
        return out;
    }

    /** Number cell text: whole numbers with separators, a dash when missing. */
    public static String numText(Object v) {
        Double d = ReportDesign.num(v);
        return d != null ? Models.fmtNum(d, 0) : ReportDesign.blank(v) ? ReportDesign.DASH : ReportDesign.text(v);
    }

    /** Keys of x that the screen does not show in a named section (rendered under "More"). */
    public static JSONObject extra(JSONObject x, java.util.Collection<String> known) {
        JSONObject o = new JSONObject();
        if (x == null) return o;
        for (java.util.Iterator<String> it = x.keys(); it.hasNext(); ) {
            String k = it.next();
            if (known.contains(k) || "images".equals(k)) continue;
            Object v = x.opt(k);
            if (ReportDesign.blank(v)) continue;
            try { o.put(k, v); } catch (Exception ignored) {}
        }
        return o;
    }

    static String n(double v) { return Models.fmtNum(v, 0); }

    /** Human label for a Rep key (column headers, never raw keys). */
    public static String label(String k) {
        switch (k) {
            case "avg_position": return "Avg pos.";
            case "change_note": return "Change";
            case "page_views": return "Page views";
            case "owned_in_top10": return "Owned in top 10";
            case "positive_in_top10": return "Positive in top 10";
            case "target_results": return "Target results";
            case "checked": return "Last checked";
            default: {
                String s = Models.humanLabel(k);
                return s.isEmpty() ? k : s.substring(0, 1).toUpperCase(Locale.US) + s.substring(1);
            }
        }
    }

    static JSONArray arr(JSONObject x, String k) { return x == null ? null : x.optJSONArray(k); }
}
