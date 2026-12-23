package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.DecimalFormat;
import java.text.Normalizer;
import java.text.NumberFormat;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-286 v2.6.1: pure (org.json only) model for the United FA "Pay & Flights"
 * schedule report, a Java port of the web PB-283 united-model.js. Detection,
 * year / archive selection, monthly bars, KPI text, flight filtering and
 * bid-month grouping. Unit tested on the desktop JVM (UnitedTest).
 */
public final class UnitedModel {
    private UnitedModel() {}

    public static final String PAY_TYPE = "schedule";
    static final String[] MONTHS = {"jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"};
    public static final double PEAK_INCOME = 6000;

    /** Flight table columns: key, header, numeric (right aligned), width dp. */
    public static final String[][] FLIGHT_COLS = {
            {"dates", "Dates", "", "112"},
            {"pairing", "Pairing", "", "70"},
            {"position", "Pos", "", "40"},
            {"days", "Days", "n", "42"},
            {"route_or_layover", "Route / Layover", "", "190"},
            {"block", "Block", "n", "56"},
            {"credit", "Credit", "n", "56"},
            {"base_pay", "Base", "n", "86"},
            {"add_or_premium_pay", "Add/Prem", "n", "80"},
            {"total_pay", "Total pay", "n", "92"},
            {"status", "Status", "", "112"},
    };

    // ---- detection / selection --------------------------------------------------

    static boolean isNum(Object v) {
        return v instanceof Number && !Double.isNaN(((Number) v).doubleValue())
                && !Double.isInfinite(((Number) v).doubleValue());
    }

    public static boolean isUnitedPay(String reportType, JSONObject x) {
        if (!PAY_TYPE.equals(reportType) || x == null) return false;
        return (x.opt("monthly_summary") instanceof JSONArray && x.opt("flights") instanceof JSONArray)
                || (isNum(x.opt("money_made_so_far")) && isNum(x.opt("money_stands_to_make")));
    }

    public static boolean isUnitedPay(Models.ReportRow r) {
        return r != null && isUnitedPay(r.reportType, r.data);
    }

    public static String dateOf(Models.ReportRow r) {
        if (r == null) return "";
        if (r.date != null && !r.date.isEmpty()) return r.date;
        if (r.key != null) {
            String[] p = r.key.split("/");
            if (p.length > 1) return p[1];
        }
        return "";
    }

    private static boolean isDay(Models.ReportRow r) {
        return r != null && r.key != null && r.key.startsWith("day/");
    }

    /** data.report_year (sane integer) else the report date year; null when unknown. */
    public static Integer reportYear(Models.ReportRow r) {
        if (r == null) return null;
        if (r.data != null) {
            Object y = r.data.opt("report_year");
            if (isNum(y)) {
                double d = ((Number) y).doubleValue();
                if (d == Math.rint(d) && d >= 2000 && d <= 2200) return (int) d;
            }
        }
        Matcher m = Pattern.compile("^(\\d{4})").matcher(dateOf(r));
        return m.find() ? Integer.valueOf(m.group(1)) : null;
    }

    private static int yr(Models.ReportRow r) {
        Integer y = reportYear(r);
        return y == null ? Integer.MIN_VALUE : y;
    }

    private static boolean newer(Models.ReportRow a, Models.ReportRow b) {
        if (yr(a) != yr(b)) return yr(a) > yr(b);
        int d = dateOf(a).compareTo(dateOf(b));
        if (d != 0) return d > 0;
        return a.revision > b.revision;
    }

    /** Newest Pay & Flights report (optionally of one report year), or null. */
    public static Models.ReportRow unitedForYear(List<Models.ReportRow> rows, Integer year) {
        Models.ReportRow best = null;
        if (rows == null) return null;
        for (Models.ReportRow r : rows) {
            if (!isDay(r) || !isUnitedPay(r)) continue;
            if (year != null && !year.equals(reportYear(r))) continue;
            if (best == null || newer(r, best)) best = r;
        }
        return best;
    }

    /** Lane default: newest Pay & Flights schedule, else the first row. */
    public static Models.ReportRow unitedDefault(List<Models.ReportRow> rows) {
        Models.ReportRow r = unitedForYear(rows, null);
        if (r != null) return r;
        return rows == null || rows.isEmpty() ? null : rows.get(0);
    }

    /** Years present in the lane (desc). */
    public static List<Integer> unitedYears(List<Models.ReportRow> rows) {
        TreeSet<Integer> s = new TreeSet<>(Collections.reverseOrder());
        if (rows != null) for (Models.ReportRow r : rows) {
            if (!isDay(r)) continue;
            Integer y = reportYear(r);
            if (y != null) s.add(y);
        }
        return new ArrayList<>(s);
    }

    public static final class ArchiveEntry {
        public final Models.ReportRow row;
        public final Integer year;
        public final String date;
        public final boolean pay;

        ArchiveEntry(Models.ReportRow row) {
            this.row = row;
            this.year = reportYear(row);
            this.date = dateOf(row);
            this.pay = isUnitedPay(row);
        }

        public String label() {
            StringBuilder sb = new StringBuilder();
            if (year != null) sb.append(year).append("  ");
            sb.append(Models.fmtDay(date)).append(" · ").append(Models.humanLabel(row.reportType));
            if (pay) sb.append(" · Pay & Flights");
            if (row.revision > 0) sb.append(" · rev ").append(row.revision);
            return sb.toString();
        }
    }

    /** Every day/ report newest first (year, date, Pay & Flights first), minus `exclude`. */
    public static List<ArchiveEntry> unitedArchive(List<Models.ReportRow> rows, Models.ReportRow exclude) {
        List<ArchiveEntry> out = new ArrayList<>();
        if (rows != null) for (Models.ReportRow r : rows) {
            if (!isDay(r)) continue;
            if (exclude != null && r.key.equals(exclude.key)) continue;
            out.add(new ArchiveEntry(r));
        }
        Collections.sort(out, new Comparator<ArchiveEntry>() {
            @Override public int compare(ArchiveEntry a, ArchiveEntry b) {
                int ya = a.year == null ? 0 : a.year, yb = b.year == null ? 0 : b.year;
                if (ya != yb) return yb - ya;
                int d = b.date.compareTo(a.date);
                if (d != 0) return d;
                return (b.pay ? 1 : 0) - (a.pay ? 1 : 0);
            }
        });
        return out;
    }

    /** True when the lane has at least one Pay & Flights report (ledger replaces the type pills). */
    public static boolean hasLedger(List<Models.ReportRow> rows) {
        return unitedForYear(rows, null) != null;
    }

    // ---- months -------------------------------------------------------------------

    private static final Pattern MONTH_RE = Pattern.compile("([A-Za-z]{3})[A-Za-z]*\\.?\\s+(\\d{4})");

    /** "Jan 2026" / "Jan 2027 preview" -> year*12 + month, or null. */
    public static Integer monthIndex(Object s) {
        if (s == null || s == JSONObject.NULL) return null;
        Matcher m = MONTH_RE.matcher(String.valueOf(s));
        if (!m.find()) return null;
        int i = indexOfMonth(m.group(1));
        return i < 0 ? null : Integer.parseInt(m.group(2)) * 12 + i;
    }

    static int indexOfMonth(String abbr) {
        String a = abbr.toLowerCase(Locale.US);
        for (int i = 0; i < 12; i++) if (MONTHS[i].equals(a)) return i;
        return -1;
    }

    /** ISO date "2026-12-23" -> month index. */
    public static Integer isoMonthIndex(String iso) {
        if (iso == null || !iso.matches("^\\d{4}-\\d{2}.*")) return null;
        return Integer.parseInt(iso.substring(0, 4)) * 12 + Integer.parseInt(iso.substring(5, 7)) - 1;
    }

    static String cap(String m) {
        return Character.toUpperCase(m.charAt(0)) + m.substring(1);
    }

    /** "Jan 2027" -> "Jan '27". */
    public static String shortMonth(Object s) {
        Integer i = monthIndex(s);
        if (i == null) return s == null ? "" : String.valueOf(s);
        String y = String.valueOf(i / 12);
        return cap(MONTHS[i % 12]) + " '" + y.substring(Math.max(0, y.length() - 2));
    }

    public static boolean isPreviewMonth(JSONObject row, Integer year) {
        String label = str(row.opt("month"));
        if (label.toLowerCase(Locale.US).contains("preview")) return true;
        Object bid = row.has("bid_month") && !row.isNull("bid_month") ? row.opt("bid_month") : label;
        Integer i = monthIndex(bid);
        return i != null && year != null && i / 12 > year;
    }

    public static final class Bar {
        public int i;
        public JSONObject row;
        public String label, shortLabel, yearTag;
        public Double value;
        public boolean preview;
        public Integer trips;

        /** "peak" ($6k+), "preview" (next-year), else "regular". */
        public String tier() {
            if (preview) return "preview";
            return value != null && value >= PEAK_INCOME ? "peak" : "regular";
        }
    }

    public static List<Bar> monthlyBars(JSONArray monthly, Integer year) {
        List<Bar> out = new ArrayList<>();
        if (monthly == null) return out;
        for (int i = 0; i < monthly.length(); i++) {
            JSONObject row = monthly.optJSONObject(i);
            if (row == null) continue;
            Bar b = new Bar();
            b.i = i;
            b.row = row;
            String label = !blank(row.opt("month")) ? str(row.opt("month"))
                    : !blank(row.opt("bid_month")) ? str(row.opt("bid_month")) : "Month " + (i + 1);
            b.label = label;
            Integer mi = monthIndex(row.has("bid_month") && !row.isNull("bid_month") ? row.opt("bid_month") : label);
            if (mi == null) mi = monthIndex(label);
            b.shortLabel = mi != null ? cap(MONTHS[mi % 12]) : label.substring(0, Math.min(3, label.length()));
            b.yearTag = mi != null && year != null && mi / 12 != year
                    ? "’" + String.valueOf(mi / 12).substring(2) : "";
            Object v = row.opt("total_income");
            b.value = isNum(v) ? ((Number) v).doubleValue() : null;
            b.preview = isPreviewMonth(row, year);
            Object t = row.opt("total_trips");
            b.trips = isNum(t) ? (int) Math.round(((Number) t).doubleValue()) : null;
            out.add(b);
        }
        return out;
    }

    /** Y axis 0..top in at most 5 "nice" steps. */
    public static List<Double> axisTicks(double max) {
        double m = max > 0 ? max : 0;
        double[] steps = {100, 200, 250, 500, 1000, 2000, 2500, 5000, 10000, 20000, 25000, 50000, 100000, 250000, 500000, 1e6};
        double step = 0;
        for (double s : steps) if (Math.ceil(m / s) <= 4) { step = s; break; }
        if (step == 0) step = Math.ceil(m / 4);
        int n = (int) Math.max(1, Math.ceil(m / step));
        List<Double> out = new ArrayList<>();
        for (int i = 0; i <= n; i++) out.add(i * step);
        return out;
    }

    /** $2.3k / $950 style labels. */
    public static String compactUsd(Double n) {
        if (n == null) return "";
        double a = Math.abs(n);
        String s = n < 0 ? "-$" : "$";
        if (a >= 1e6) return s + trim1(a / 1e6) + "M";
        if (a >= 1000) return s + trim1(a / 1000) + "k";
        return s + Math.round(a);
    }

    private static String trim1(double v) {
        String t = String.format(Locale.US, "%.1f", v);
        return t.endsWith(".0") ? t.substring(0, t.length() - 2) : t;
    }

    // ---- value formatting -------------------------------------------------------------

    private static final Pattern EMPTY = Pattern.compile("^(not available|not applicable|none|n/a|null|-|—)?$",
            Pattern.CASE_INSENSITIVE);

    public static boolean blank(Object v) {
        if (v == null || v == JSONObject.NULL) return true;
        return v instanceof String && EMPTY.matcher(((String) v).trim()).matches();
    }

    static String str(Object v) {
        return v == null || v == JSONObject.NULL ? "" : String.valueOf(v);
    }

    /** $1,234.56 for numbers; text as-is; "—" when blank. */
    public static String usd(Object v) {
        if (isNum(v)) {
            NumberFormat nf = NumberFormat.getCurrencyInstance(Locale.US);
            nf.setMinimumFractionDigits(2);
            nf.setMaximumFractionDigits(2);
            return nf.format(((Number) v).doubleValue());
        }
        return blank(v) ? "—" : DisplayText.cleanString(String.valueOf(v));
    }

    /** Plain text; "—" when blank. Integral numbers never get decimals. */
    public static String txt(Object v) {
        if (blank(v)) return "—";
        if (isNum(v)) return count(v);
        if (v instanceof JSONObject || v instanceof JSONArray) return DisplayText.of(v);
        return DisplayText.cleanString(String.valueOf(v));
    }

    /** Count / integer text: 94 -> "94" (never $ or .00); 1234 -> "1,234". */
    public static String count(Object v) {
        if (!isNum(v)) return blank(v) ? "—" : String.valueOf(v);
        double d = ((Number) v).doubleValue();
        if (d == Math.rint(d)) return new DecimalFormat("#,##0").format(d);
        return new DecimalFormat("#,##0.##").format(d);
    }

    /** "HH:MM" (or "-HH:MM") -> minutes, else null. */
    public static Integer hhmm(Object v) {
        Matcher m = Pattern.compile("^\\s*(-?)(\\d{1,4}):([0-5]\\d)\\s*$").matcher(str(v));
        if (!m.find()) return null;
        int mins = Integer.parseInt(m.group(2)) * 60 + Integer.parseInt(m.group(3));
        return m.group(1).isEmpty() ? mins : -mins;
    }

    /** First key matching a year-scoped pattern (ytd_2026_income), preferring `prefer`. */
    public static String yearKey(JSONObject data, String regex, String prefer) {
        if (data == null) return null;
        if (prefer != null && data.has(prefer)) return prefer;
        Iterator<String> it = data.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (k.matches(regex)) return k;
        }
        return null;
    }

    /** "January 2027" from "january_2027_trips". */
    public static String yearKeyLabel(String key) {
        if (key == null) return "";
        Matcher m = Pattern.compile("^([a-z]+)_(\\d{4})_").matcher(key);
        return m.find() ? cap(m.group(1)) + " " + m.group(2) : Models.humanLabel(key);
    }

    // ---- KPI cards ------------------------------------------------------------------------

    public static final class Kpi {
        public final String key, label, value, sub, tone;

        Kpi(String key, String label, String value, String sub, String tone) {
            this.key = key;
            this.label = label;
            this.value = value;
            this.sub = sub;
            this.tone = tone;
        }
    }

    private static JSONArray arr(JSONObject x, String k) {
        JSONArray a = x == null ? null : x.optJSONArray(k);
        return a == null ? new JSONArray() : a;
    }

    private static String join(String sep, String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.isEmpty()) continue;
            if (sb.length() > 0) sb.append(sep);
            sb.append(p);
        }
        return sb.toString();
    }

    /** Pay Summary KPI cards (web ulKpis plus base rate / trips / rows tiles). */
    public static List<Kpi> kpis(Models.ReportRow r) {
        JSONObject x = r != null && r.data != null ? r.data : new JSONObject();
        Integer year = reportYear(r);
        JSONArray monthly = arr(x, "monthly_summary");
        String ytdKey = yearKey(x, "^ytd_\\d{4}_income$", year == null ? null : "ytd_" + year + "_income");
        String janKey = yearKey(x, "^january_\\d{4}_trips$", year == null ? null : "january_" + (year + 1) + "_trips");
        Integer repMonth = isoMonthIndex(dateOf(r));
        JSONObject madeRow = null, prevRow = null;
        for (int i = 0; i < monthly.length(); i++) {
            JSONObject m = monthly.optJSONObject(i);
            if (m == null) continue;
            boolean prev = str(m.opt("month")).toLowerCase(Locale.US).contains("preview");
            Integer mi = monthIndex(!blank(m.opt("bid_month")) ? m.opt("bid_month") : m.opt("month"));
            if (madeRow == null && !prev && repMonth != null && repMonth.equals(mi)) madeRow = m;
            if (prevRow == null && prev) prevRow = m;
        }
        String madeName = madeRow != null
                ? shortMonth(!blank(madeRow.opt("bid_month")) ? madeRow.opt("bid_month") : madeRow.opt("month")).split(" ")[0] : "";
        String standName = prevRow != null
                ? shortMonth(!blank(prevRow.opt("bid_month")) ? prevRow.opt("bid_month") : prevRow.opt("month")) : "";
        String pd = madeRow != null && isNum(madeRow.opt("per_diem")) ? "+" + usd(madeRow.opt("per_diem")) + " per diem" : "";
        int sickN = 0;
        JSONArray sick = arr(x, "sick_tracking");
        for (int i = 0; i < sick.length(); i++) if (sick.optJSONObject(i) != null) sickN++;
        int flightsN = 0;
        JSONArray fl = arr(x, "flights");
        for (int i = 0; i < fl.length(); i++) if (fl.optJSONObject(i) != null) flightsN++;

        List<Kpi> out = new ArrayList<>();
        out.add(new Kpi("money_made_so_far", "Money made so far" + (madeName.isEmpty() ? "" : " (" + madeName + ")"),
                usd(x.opt("money_made_so_far")),
                join(" · ", blank(x.opt("money_made_so_far_hours")) ? "" : txt(x.opt("money_made_so_far_hours")) + " cr", pd), "em"));
        String janTrips = janKey != null && isNum(x.opt(janKey)) ? count(x.opt(janKey)) + " trips" : "";
        out.add(new Kpi("money_stands_to_make", "Stands to make" + (standName.isEmpty() ? "" : " (" + standName + ")"),
                usd(x.opt("money_stands_to_make")),
                join(" · ", blank(x.opt("money_stands_to_make_hours")) ? "" : txt(x.opt("money_stands_to_make_hours")) + " cr", janTrips), "sky"));
        out.add(new Kpi("ytd_income", (year == null ? "" : year + " ") + "YTD income",
                ytdKey != null ? usd(x.opt(ytdKey)) : "—", "Excl. per diem · Resets Jan 1", "navy"));
        out.add(new Kpi("base_rate", "Base rate",
                isNum(x.opt("base_rate")) ? usd(x.opt("base_rate")) + "/hr" : txt(x.opt("base_rate")), "Hourly credit rate", "navy"));
        String split = join(" · ", isNum(x.opt("flown_trips")) ? count(x.opt("flown_trips")) + " flown" : "",
                isNum(x.opt("upcoming_trips")) ? count(x.opt("upcoming_trips")) + " left" : "");
        out.add(new Kpi("total_trips", "Total trips", count(x.opt("total_trips")), split, "navy"));
        String fu = isNum(x.opt("flown_trips")) || isNum(x.opt("upcoming_trips"))
                ? count(x.opt("flown_trips")) + " / " + count(x.opt("upcoming_trips")) : "—";
        out.add(new Kpi("flown_upcoming", "Flown / Upcoming", fu,
                janKey != null ? yearKeyLabel(janKey) + ": " + count(x.opt(janKey)) + " trips" : "", "sky"));
        out.add(new Kpi("sick_bank_hours", "CCS sick bank", txt(x.opt("sick_bank_hours")),
                sickN + " sick entr" + (sickN == 1 ? "y" : "ies") + " tracked", "amb"));
        Object rowsV = x.opt("flight_rows");
        out.add(new Kpi("flight_rows", "Flight rows", isNum(rowsV) ? count(rowsV) : count(flightsN),
                flightsN + " rows loaded", "navy"));
        return out;
    }

    // ---- flights table ----------------------------------------------------------------

    public static List<JSONObject> flights(JSONObject x) {
        List<JSONObject> out = new ArrayList<>();
        JSONArray a = arr(x, "flights");
        for (int i = 0; i < a.length(); i++) {
            JSONObject f = a.optJSONObject(i);
            if (f != null) out.add(f);
        }
        return out;
    }

    public static String normText(Object v) {
        String s = Normalizer.normalize(str(v), Normalizer.Form.NFKD).toLowerCase(Locale.US);
        return s.replaceAll("[^a-z0-9$.:]+", " ").trim();
    }

    /** Text searched for one flight row (all columns plus formatted money). */
    static String searchText(JSONObject f) {
        StringBuilder sb = new StringBuilder();
        for (String k : new String[]{"bid_month", "status", "dates", "pairing", "position", "days", "route_or_layover",
                "block", "credit", "base_pay", "add_or_premium_pay", "total_pay", "pay_summary"}) {
            Object v = f.opt(k);
            if (v == null || v == JSONObject.NULL) continue;
            sb.append(' ').append(str(v));
            if (isNum(v) && !"days".equals(k)) sb.append(' ').append(usd(v));
        }
        return normText(sb.toString());
    }

    public static List<JSONObject> filterFlights(List<JSONObject> list, String bid, String status, String q) {
        List<JSONObject> out = new ArrayList<>();
        String[] terms = normText(q).isEmpty() ? new String[0] : normText(q).split(" ");
        for (JSONObject f : list) {
            if (f == null) continue;
            if (bid != null && !bid.isEmpty() && !bid.equals(str(f.opt("bid_month")))) continue;
            if (status != null && !status.isEmpty() && !status.equals(str(f.opt("status")))) continue;
            if (terms.length > 0) {
                String t = searchText(f);
                boolean all = true;
                for (String term : terms) if (!t.contains(term)) { all = false; break; }
                if (!all) continue;
            }
            out.add(f);
        }
        return out;
    }

    /** Bid months chronological. */
    public static List<String> bidMonths(List<JSONObject> list) {
        List<String> out = new ArrayList<>();
        for (JSONObject f : list) {
            Object b = f.opt("bid_month");
            if (b instanceof String && !((String) b).isEmpty() && !out.contains(b)) out.add((String) b);
        }
        Collections.sort(out, new Comparator<String>() {
            @Override public int compare(String a, String b) {
                Integer x = monthIndex(a), y = monthIndex(b);
                int xi = x == null ? Integer.MAX_VALUE : x, yi = y == null ? Integer.MAX_VALUE : y;
                return xi != yi ? Integer.compare(xi, yi) : a.compareToIgnoreCase(b);
            }
        });
        return out;
    }

    /** Status -> count, by frequency desc. */
    public static LinkedHashMap<String, Integer> statusCounts(List<JSONObject> list) {
        final Map<String, Integer> c = new LinkedHashMap<>();
        for (JSONObject f : list) {
            Object s = f.opt("status");
            if (s instanceof String && !((String) s).isEmpty()) {
                Integer n = c.get(s);
                c.put((String) s, n == null ? 1 : n + 1);
            }
        }
        List<String> keys = new ArrayList<>(c.keySet());
        Collections.sort(keys, new Comparator<String>() {
            @Override public int compare(String a, String b) {
                int d = c.get(b) - c.get(a);
                return d != 0 ? d : a.compareToIgnoreCase(b);
            }
        });
        LinkedHashMap<String, Integer> out = new LinkedHashMap<>();
        for (String k : keys) out.put(k, c.get(k));
        return out;
    }

    private static final Pattern DAY_RE = Pattern.compile("([A-Za-z]{3})[A-Za-z]*\\.?\\s+(\\d{1,2})");

    /** Sort key of the dates column (late-previous-month dates handled), or null. */
    public static Integer dateKey(JSONObject row) {
        Integer bid = monthIndex(row.opt("bid_month"));
        Matcher m = DAY_RE.matcher(str(row.opt("dates")));
        if (m.find()) {
            int mi = indexOfMonth(m.group(1));
            if (mi >= 0) {
                int y = bid != null ? bid / 12 : 0;
                if (bid != null && mi - (bid % 12) > 6) y -= 1;
                return (y * 12 + mi) * 40 + Integer.parseInt(m.group(2));
            }
        }
        return bid != null ? bid * 40 : null;
    }

    public static final class Group {
        public final String bid;
        public final List<JSONObject> rows;

        Group(String bid, List<JSONObject> rows) {
            this.bid = bid;
            this.rows = rows;
        }
    }

    /** Groups by bid_month, newest month first; rows newest date first inside each group. */
    public static List<Group> groupFlights(List<JSONObject> list) {
        LinkedHashMap<String, List<JSONObject>> g = new LinkedHashMap<>();
        for (JSONObject f : list) {
            if (f == null) continue;
            String b = str(f.opt("bid_month")).trim();
            String k = b.isEmpty() ? "Other" : str(f.opt("bid_month"));
            List<JSONObject> l = g.get(k);
            if (l == null) { l = new ArrayList<>(); g.put(k, l); }
            l.add(f);
        }
        List<Group> out = new ArrayList<>();
        for (Map.Entry<String, List<JSONObject>> e : g.entrySet()) {
            final List<JSONObject> rows = new ArrayList<>(e.getValue());
            final List<JSONObject> orig = e.getValue();
            Collections.sort(rows, new Comparator<JSONObject>() {
                @Override public int compare(JSONObject a, JSONObject b) {
                    Integer ka = dateKey(a), kb = dateKey(b);
                    if (ka == null || kb == null) {
                        if (ka == kb) return orig.indexOf(a) - orig.indexOf(b);
                        return ka == null ? 1 : -1;
                    }
                    int c = Integer.compare(kb, ka);
                    return c != 0 ? c : orig.indexOf(a) - orig.indexOf(b);
                }
            });
            out.add(new Group(e.getKey(), rows));
        }
        Collections.sort(out, new Comparator<Group>() {
            @Override public int compare(Group a, Group b) {
                Integer x = monthIndex(a.bid), y = monthIndex(b.bid);
                if (x == null || y == null) {
                    if (x == y) return a.bid.compareToIgnoreCase(b.bid);
                    return x == null ? 1 : -1;
                }
                return Integer.compare(y, x);
            }
        });
        return out;
    }

    /** monthly_summary row for a bid month ("Jan 2027" matches "Jan 2027 preview"). */
    public static JSONObject monthRow(JSONArray monthly, String bid) {
        if (monthly == null) return null;
        for (int i = 0; i < monthly.length(); i++) {
            JSONObject m = monthly.optJSONObject(i);
            if (m != null && (bid.equals(str(m.opt("bid_month"))) || bid.equals(str(m.opt("month"))))) return m;
        }
        Integer want = monthIndex(bid);
        if (want == null) return null;
        for (int i = 0; i < monthly.length(); i++) {
            JSONObject m = monthly.optJSONObject(i);
            if (m != null && (want.equals(monthIndex(m.opt("bid_month"))) || want.equals(monthIndex(m.opt("month"))))) return m;
        }
        return null;
    }

    /** Month divider text: "12 trips · 61:20 cr · $4,890.00" (monthly_summary first, row totals fallback). */
    public static String groupSummary(JSONArray monthly, Group g, int totalInMonth) {
        JSONObject m = monthRow(monthly, g.bid);
        int credit = 0;
        double income = 0;
        boolean anyIncome = false;
        for (JSONObject f : g.rows) {
            Integer c = hhmm(f.opt("credit"));
            if (c != null) credit += c;
            if (isNum(f.opt("total_pay"))) { income += ((Number) f.opt("total_pay")).doubleValue(); anyIncome = true; }
        }
        String trips = m != null && isNum(m.opt("total_trips")) ? count(m.opt("total_trips")) : String.valueOf(g.rows.size());
        String cr = m != null && !blank(m.opt("credit_hours")) ? str(m.opt("credit_hours"))
                : (credit / 60) + ":" + (credit % 60 < 10 ? "0" : "") + (credit % 60);
        String inc = m != null && isNum(m.opt("total_income")) ? usd(m.opt("total_income"))
                : anyIncome ? usd(Math.round(income * 100) / 100.0) : "—";
        String s = trips + " trips · " + cr + " cr · " + inc;
        if (g.rows.size() != totalInMonth) s += " · showing " + g.rows.size();
        return s;
    }

    public static boolean isPreviewGroup(JSONArray monthly, String bid) {
        JSONObject m = monthRow(monthly, bid);
        return m != null && str(m.opt("month")).toLowerCase(Locale.US).contains("preview");
    }

    /** Cell text for the flight table. */
    public static String cell(JSONObject f, String col) {
        Object v = f.opt(col);
        switch (col) {
            case "base_pay":
            case "add_or_premium_pay":
            case "total_pay":
                return usd(v);
            case "days":
                return isNum(v) ? count(v) : txt(v);
            default:
                return txt(v);
        }
    }

    /** Status badge tone: good / warn / bad / sky / violet / teal / plain. */
    public static String statusTone(Object s) {
        String t = str(s).toLowerCase(Locale.US);
        if (t.contains("sick unpaid")) return "bad";
        if (t.contains("sick")) return "warn";
        if (t.contains("flown")) return "good";
        if (t.contains("upcoming") || t.contains("on calendar")) return "sky";
        if (t.contains("awarded")) return "sky";
        if (t.contains("vacation")) return "violet";
        if (t.contains("holding") || t.contains("protection")) return "teal";
        return "plain";
    }

    // ---- plan -------------------------------------------------------------------------

    /** "1. Do x 2. Do y" -> [intro, item1, item2...]; a single element when not a list. */
    public static List<String> parsePlan(Object text) {
        String s = str(text).trim();
        List<String> items = new ArrayList<>();
        int at = -1, n = 1;
        String intro = s;
        while (true) {
            Matcher m = Pattern.compile("(^|[\\s(])" + n + "[.)]\\s+").matcher(s);
            if (!m.find(at < 0 ? 0 : at)) break;
            int start = m.start() + m.group(1).length();
            if (at < 0) intro = s.substring(0, start).trim();
            else items.set(items.size() - 1, s.substring(at, start).trim());
            at = m.end();
            items.add(s.substring(at).trim());
            n++;
        }
        List<String> out = new ArrayList<>();
        if (items.size() < 2) {
            out.add(s);
            return out;
        }
        out.add(intro);
        for (String i : items) if (!i.isEmpty()) out.add(i);
        return out;
    }
}
