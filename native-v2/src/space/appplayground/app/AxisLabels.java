package space.appplayground.app;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-309 v2.6.7: x-axis label formatting + thinning for ChartView (pure JVM, no Android deps).
 *
 * Formatting: chart labels arrive raw ("2026-11-14", "2026-11-14T20:00:00Z") or already
 * formatted by DisplayText ("Nov 14, 2026", "Nov 14 · 8:00 PM CT", "11/14/2026"). Every date
 * form is shortened to "Nov 14"; the year is only shown ("Dec 30 '25") when the chart's dates
 * span more than one year. Timestamps that all fall on one day show their time instead.
 * Non-date labels are never cut mid-word: long ones are shortened at a word boundary with "…".
 *
 * Thinning: picks evenly stepped label indices whose measured widths (plus a gap) fit the
 * actual plot width. Every label is clamped inside [left, right] so the first and last are
 * never cut off at the view edges, and no two drawn labels overlap.
 */
public final class AxisLabels {
    private AxisLabels() {}

    /** Measures the drawn width of a label (Paint.measureText on Android). */
    public interface Measurer {
        float width(String text);
    }

    /** Result of layout: which label indices to draw and the left x of each drawn label. */
    public static final class Layout {
        public final int[] indices;
        public final float[] lefts;
        public final float[] widths;
        public final String[] texts;

        Layout(int[] indices, float[] lefts, float[] widths, String[] texts) {
            this.indices = indices;
            this.lefts = lefts;
            this.widths = widths;
            this.texts = texts;
        }

        public int count() { return indices.length; }
    }

    public static final int MAX_TEXT_CHARS = 12;

    private static final String[] MONTHS = {"Jan", "Feb", "Mar", "Apr", "May", "Jun",
            "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"};

    private static final Pattern ISO = Pattern.compile(
            "^(\\d{4})-(\\d{2})-(\\d{2})(?:[T ](\\d{2}):(\\d{2})(?::\\d{2}(?:\\.\\d+)?)?(?:Z|[+-]\\d{2}:?\\d{2})?)?$");
    private static final Pattern NAMED = Pattern.compile(
            "^([A-Za-z]{3})[A-Za-z]*\\.? (\\d{1,2})(?:st|nd|rd|th)?(?:,? (\\d{4}))?(?: · (\\d{1,2}:\\d{2} ?[AaPp][Mm])(?: [A-Z]{2,4})?)?$");
    private static final Pattern US = Pattern.compile("^(\\d{1,2})/(\\d{1,2})/(\\d{2}|\\d{4})$");

    /** A label recognised as a date (year -1 when unknown). */
    static final class Day {
        final int year, month, day;
        final String time; // null when the label has no time of day

        Day(int year, int month, int day, String time) {
            this.year = year;
            this.month = month;
            this.day = day;
            this.time = time;
        }
    }

    static Day parse(String s) {
        if (s == null) return null;
        String t = s.trim();
        if (t.isEmpty()) return null;
        Matcher m = ISO.matcher(t);
        if (m.matches()) {
            int mo = Integer.parseInt(m.group(2)), d = Integer.parseInt(m.group(3));
            if (!valid(mo, d)) return null;
            String time = m.group(4) == null ? null : m.group(4) + ":" + m.group(5);
            return new Day(Integer.parseInt(m.group(1)), mo, d, time);
        }
        m = NAMED.matcher(t);
        if (m.matches()) {
            int mo = monthIndex(m.group(1));
            int d = Integer.parseInt(m.group(2));
            if (mo < 1 || !valid(mo, d)) return null;
            int y = m.group(3) == null ? -1 : Integer.parseInt(m.group(3));
            String time = m.group(4) == null ? null : m.group(4).toUpperCase(Locale.US).replaceAll("(\\d)([AP]M)", "$1 $2");
            return new Day(y, mo, d, time);
        }
        m = US.matcher(t);
        if (m.matches()) {
            int mo = Integer.parseInt(m.group(1)), d = Integer.parseInt(m.group(2));
            if (!valid(mo, d)) return null;
            int y = Integer.parseInt(m.group(3));
            if (y < 100) y += 2000;
            return new Day(y, mo, d, null);
        }
        return null;
    }

    private static boolean valid(int mo, int d) {
        return mo >= 1 && mo <= 12 && d >= 1 && d <= 31;
    }

    private static int monthIndex(String abbr) {
        String a = abbr.length() >= 3 ? abbr.substring(0, 3) : abbr;
        for (int i = 0; i < MONTHS.length; i++) {
            if (MONTHS[i].equalsIgnoreCase(a)) return i + 1;
        }
        return -1;
    }

    /** Short axis text for every label (same order/size as the input). */
    public static List<String> format(List<String> raw) {
        int n = raw == null ? 0 : raw.size();
        List<String> out = new ArrayList<>(n);
        if (n == 0) return out;
        Day[] days = new Day[n];
        int knownYear = Integer.MIN_VALUE;
        boolean multiYear = false;
        boolean allTimedOneDay = true;
        Day first = null;
        int dated = 0;
        for (int i = 0; i < n; i++) {
            days[i] = parse(raw.get(i));
            Day d = days[i];
            if (d == null) {
                if (raw.get(i) != null && !raw.get(i).trim().isEmpty()) allTimedOneDay = false;
                continue;
            }
            dated++;
            if (d.year >= 0) {
                if (knownYear == Integer.MIN_VALUE) knownYear = d.year;
                else if (knownYear != d.year) multiYear = true;
            }
            if (d.time == null) allTimedOneDay = false;
            if (first == null) first = d;
            else if (first.year != d.year || first.month != d.month || first.day != d.day) allTimedOneDay = false;
        }
        boolean useTime = allTimedOneDay && dated > 1;
        for (int i = 0; i < n; i++) {
            Day d = days[i];
            if (d == null) {
                out.add(shortenText(raw.get(i)));
            } else if (useTime) {
                out.add(d.time);
            } else {
                String s = MONTHS[d.month - 1] + " " + d.day;
                if (multiYear && d.year >= 0) s += " '" + String.format(Locale.US, "%02d", d.year % 100);
                out.add(s);
            }
        }
        return out;
    }

    /** Shortens a non-date label at a word boundary (never mid-word); adds "…" when shortened. */
    public static String shortenText(String s) {
        if (s == null) return "";
        String t = s.trim().replaceAll("\\s+", " ");
        if (t.length() <= MAX_TEXT_CHARS) return t;
        int cut = t.lastIndexOf(' ', MAX_TEXT_CHARS);
        if (cut > 0) {
            String head = t.substring(0, cut).replaceAll("[\\s,;:·\\-–—/]+$", "");
            if (!head.isEmpty()) return head + "…";
        }
        // A single word longer than the limit: keep the first word whole only if it is short
        // enough to read; otherwise show its start with an explicit ellipsis.
        int sp = t.indexOf(' ');
        String word = sp > 0 ? t.substring(0, sp) : t;
        if (word.length() <= MAX_TEXT_CHARS + 4) return word + "…";
        return word.substring(0, MAX_TEXT_CHARS - 1) + "…";
    }

    /**
     * Chooses which labels to draw.
     *
     * @param texts   formatted label texts (see {@link #format})
     * @param centers x centre of each data point/bar (px)
     * @param left    smallest x any label may start at (px)
     * @param right   largest x any label may end at (px)
     * @param gap     minimum empty space between neighbouring labels (px)
     */
    public static Layout layout(List<String> texts, float[] centers, float left, float right,
                                float gap, Measurer m) {
        int n = texts == null ? 0 : Math.min(texts.size(), centers.length);
        if (n == 0 || right <= left) return new Layout(new int[0], new float[0], new float[0], new String[0]);
        float[] w = new float[n];
        float maxW = 0;
        for (int i = 0; i < n; i++) {
            w[i] = Math.min(m.width(texts.get(i)), right - left);
            maxW = Math.max(maxW, w[i]);
        }
        float avail = right - left;
        int maxCount = Math.max(1, (int) Math.floor((avail + gap) / (maxW + gap)));
        int step = maxCount <= 1 ? n : Math.max(1, (int) Math.ceil((n - 1) / (double) (maxCount - 1)));
        for (; step <= n; step++) {
            List<Integer> idx = pick(n, step);
            Layout l = place(idx, texts, centers, w, left, right);
            if (fits(l, gap)) return l;
        }
        // Fallback: the first label only.
        List<Integer> one = new ArrayList<>();
        one.add(0);
        return place(one, texts, centers, w, left, right);
    }

    /** Evenly stepped indices from 0; the last point replaces the final pick when they'd crowd. */
    static List<Integer> pick(int n, int step) {
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < n; i += step) idx.add(i);
        int last = n - 1;
        if (idx.get(idx.size() - 1) != last) {
            if (idx.size() > 1 && last - idx.get(idx.size() - 1) < step / 2.0 + 0.5) idx.set(idx.size() - 1, last);
            else idx.add(last);
        }
        return idx;
    }

    private static Layout place(List<Integer> idx, List<String> texts, float[] centers, float[] w,
                                float left, float right) {
        int k = idx.size();
        int[] ind = new int[k];
        float[] lefts = new float[k];
        float[] ws = new float[k];
        String[] tx = new String[k];
        for (int j = 0; j < k; j++) {
            int i = idx.get(j);
            ind[j] = i;
            ws[j] = w[i];
            tx[j] = texts.get(i);
            float x = centers[i] - w[i] / 2f;
            if (x + w[i] > right) x = right - w[i];
            if (x < left) x = left;
            lefts[j] = x;
        }
        return new Layout(ind, lefts, ws, tx);
    }

    static boolean fits(Layout l, float gap) {
        for (int j = 1; j < l.count(); j++) {
            if (l.lefts[j] < l.lefts[j - 1] + l.widths[j - 1] + gap - 0.01f) return false;
        }
        return true;
    }

    /** Gap between labels: 1.5x the widest label, kept within [minGap, maxGap] (airy axis, ~4-5 labels on the cover screen). */
    public static float gapFor(float maxLabelWidth, float minGap, float maxGap) {
        return Math.max(minGap, Math.min(maxGap, maxLabelWidth * 1.5f));
    }

    /** Widest of the given texts. */
    public static float maxWidth(List<String> texts, Measurer m) {
        float mx = 0;
        for (String t : texts) mx = Math.max(mx, m.width(t));
        return mx;
    }
}
