package space.appplayground.app;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * PB-309 v2.6.7: x-axis date labels on Health Summary charts (steps, nightly sleep, heart rate,
 * weight, readiness — all drawn by ChartView). Covers formatting (ISO / timestamp / already
 * formatted "Nov 14, 2026"), same-year vs cross-year, label count vs width on the ~400dp cover
 * and ~900dp inner screens, no overlap, edge clamping, few points and non-date labels.
 */
public class AxisLabelsTest {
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

    /** ~10sp Roboto at density 1: about 5.6dp per character. */
    private static final AxisLabels.Measurer M = new AxisLabels.Measurer() {
        @Override public float width(String s) { return 5.6f * (s == null ? 0 : s.length()); }
    };

    /** Mirrors ChartView's geometry (density 1, px == dp). */
    private static AxisLabels.Layout chart(List<String> raw, float viewW, boolean bar) {
        float padL = 44, padR = 12, pw = viewW - padL - padR;
        int n = raw.size();
        float[] c = new float[n];
        for (int i = 0; i < n; i++)
            c[i] = bar ? padL + (pw / n) * i + (pw / n) / 2f : (n == 1 ? padL + pw / 2f : padL + pw * (i / (float) (n - 1)));
        List<String> t = AxisLabels.format(raw);
        float gap = AxisLabels.gapFor(AxisLabels.maxWidth(t, M), 12f, 48f);
        AxisLabels.Layout l = AxisLabels.layout(t, c, 2f, viewW - 2f, gap, M);
        // invariants for every layout: inside the view, no overlap, real gap between labels
        for (int j = 0; j < l.count(); j++) {
            ok("inside.left", l.lefts[j] >= 2f - 0.01f);
            ok("inside.right", l.lefts[j] + l.widths[j] <= viewW - 2f + 0.01f);
            if (j > 0) {
                ok("noOverlap", l.lefts[j] >= l.lefts[j - 1] + l.widths[j - 1] + gap - 0.02f);
                ok("ascending", l.indices[j] > l.indices[j - 1]);
            }
        }
        return l;
    }

    private static List<String> isoDays(int y, int m, int d, int count) {
        List<String> out = new ArrayList<>();
        java.util.Calendar cal = java.util.Calendar.getInstance(java.util.TimeZone.getTimeZone("UTC"));
        cal.clear();
        cal.set(y, m - 1, d);
        for (int i = 0; i < count; i++) {
            out.add(String.format("%04d-%02d-%02d", cal.get(java.util.Calendar.YEAR),
                    cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH)));
            cal.add(java.util.Calendar.DAY_OF_MONTH, 1);
        }
        return out;
    }

    private static List<String> asFormatted(List<String> iso) {
        List<String> out = new ArrayList<>();
        for (String s : iso) out.add(Models.fmtDay(s)); // what DisplayText produces: "Nov 14, 2026"
        return out;
    }

    public static void main(String[] args) throws Exception {
        // ---- formatting -------------------------------------------------------
        eq("fmt.iso", Arrays.asList("Nov 14", "Nov 17"), AxisLabels.format(Arrays.asList("2026-11-14", "2026-11-17")));
        eq("fmt.formatted", Arrays.asList("Nov 14", "Nov 17", "Dec 22"),
                AxisLabels.format(Arrays.asList("Nov 14, 2026", "Nov 17, 2026", "Dec 22, 2026")));
        eq("fmt.stamp", Arrays.asList("Nov 14", "Nov 15"),
                AxisLabels.format(Arrays.asList("2026-11-14T20:00:00Z", "2026-11-15T08:30:00.000-05:00")));
        eq("fmt.stamp.formatted", Arrays.asList("Nov 14", "Nov 15"),
                AxisLabels.format(Arrays.asList("Nov 14 · 8:00 PM CT", "Nov 15 · 9:15 AM CT")));
        eq("fmt.stamp.oneDay.time", Arrays.asList("08:00", "12:30", "20:00"),
                AxisLabels.format(Arrays.asList("2026-11-14T08:00:00Z", "2026-11-14T12:30:00Z", "2026-11-14T20:00:00Z")));
        eq("fmt.us", Arrays.asList("Nov 14", "Nov 15"), AxisLabels.format(Arrays.asList("11/14/2026", "11/15/2026")));
        eq("fmt.fullMonth", Arrays.asList("Sep 3"), AxisLabels.format(Arrays.asList("September 3, 2026")));
        eq("fmt.noYear", Arrays.asList("Nov 14"), AxisLabels.format(Arrays.asList("Nov 14")));
        // same year: never a year, never the old "Nov 14, 20" truncation
        for (String s : AxisLabels.format(asFormatted(isoDays(2026, 11, 14, 31)))) {
            ok("sameYear.noYear", !s.contains("20") || s.matches("^[A-Z][a-z]{2} 20$"));
            ok("sameYear.noComma", !s.contains(","));
            ok("sameYear.short", s.length() <= 6);
        }
        // cross-year: compact 2-digit year on every date
        eq("crossYear", Arrays.asList("Dec 30 '25", "Dec 31 '25", "Jan 1 '26", "Jan 2 '26"),
                AxisLabels.format(isoDays(2025, 12, 30, 4)));
        eq("crossYear.formatted", Arrays.asList("Dec 31 '25", "Jan 1 '26"),
                AxisLabels.format(Arrays.asList("Dec 31, 2025", "Jan 1, 2026")));
        // empty / null / blanks are safe
        eq("fmt.empty", 0, AxisLabels.format(new ArrayList<String>()).size());
        eq("fmt.blank", Arrays.asList("", "Nov 14"), AxisLabels.format(Arrays.asList("", "2026-11-14")));
        eq("fmt.null", 0, AxisLabels.format(null).size());

        // ---- non-date labels: never cut mid-word ----------------------------------
        eq("text.short", "Week 47", AxisLabels.shortenText("Week 47"));
        eq("text.wordCut", "Morning run…", AxisLabels.shortenText("Morning run with intervals"));
        eq("text.longWord", "Supercalifr…", AxisLabels.shortenText("Supercalifragilistic"));
        eq("text.mediumWord", "Breakfast-lunch…", AxisLabels.shortenText("Breakfast-lunch combo"));
        for (String s : AxisLabels.format(Arrays.asList("Morning run with intervals", "Evening walk downtown", "Q4"))) {
            ok("text.noMidWord", s.equals("Q4") || s.endsWith("…"));
        }
        List<String> mixed = AxisLabels.format(Arrays.asList("2026-11-14", "Baseline", "Nov 16, 2026"));
        eq("mixed", Arrays.asList("Nov 14", "Baseline", "Nov 16"), mixed);
        // the old bug: "Nov 14, 2026" -> "Nov 14, 20"
        ok("oldBug.gone", !AxisLabels.format(Arrays.asList("Nov 14, 2026")).get(0).equals("Nov 14, 20"));

        // ---- label count vs measured width ---------------------------------------
        List<String> month = isoDays(2026, 11, 14, 31);
        AxisLabels.Layout cover = chart(month, 400, false);
        ok("cover.count.4to5", cover.count() >= 4 && cover.count() <= 5);
        AxisLabels.Layout coverBar = chart(month, 400, true);
        ok("cover.bar.count.4to5", coverBar.count() >= 4 && coverBar.count() <= 5);
        AxisLabels.Layout coverFmt = chart(asFormatted(month), 400, true);   // the screenshot's input
        ok("cover.formatted.count", coverFmt.count() >= 4 && coverFmt.count() <= 5);
        AxisLabels.Layout inner = chart(month, 900, false);
        ok("inner.more", inner.count() > cover.count());
        ok("inner.count.8to12", inner.count() >= 8 && inner.count() <= 12);
        AxisLabels.Layout narrow = chart(month, 260, false);
        ok("narrow.fewer", narrow.count() <= cover.count() && narrow.count() >= 2);
        // first and last point are labelled on the default month chart
        eq("cover.first", 0, cover.indices[0]);
        eq("cover.last", 30, cover.indices[cover.count() - 1]);
        eq("inner.last", 30, inner.indices[inner.count() - 1]);
        // irregular data (Nov 14 .. Nov 24 then Dec 22) like Val's nightly sleep
        List<String> sleep = asFormatted(Arrays.asList("2026-11-14", "2026-11-15", "2026-11-16", "2026-11-17",
                "2026-11-18", "2026-11-19", "2026-11-20", "2026-11-21", "2026-11-22", "2026-11-23", "2026-11-24", "2026-12-22"));
        AxisLabels.Layout sl = chart(sleep, 400, true);
        ok("sleep.count", sl.count() >= 3 && sl.count() <= 5);
        for (String t : sl.texts) ok("sleep.short", t.matches("^(Nov|Dec) \\d{1,2}$"));
        // cross-year labels are wider -> fewer of them, still no overlap
        AxisLabels.Layout cy = chart(isoDays(2025, 12, 1, 60), 400, false);
        ok("crossYear.fewer", cy.count() >= 2 && cy.count() <= cover.count());
        // long series (400 points cap)
        AxisLabels.Layout big = chart(isoDays(2025, 1, 1, 400), 900, false);
        ok("big.ok", big.count() >= 6 && big.count() <= 12);

        // ---- edge clamping --------------------------------------------------------
        // a bar chart with 2 points: centres near the edges would push labels out without clamping
        List<String> wide = Arrays.asList("Breakfast smoothie", "Afternoon recovery walk");
        AxisLabels.Layout wl = chart(wide, 120, false);
        ok("clamp.drawn", wl.count() >= 1);
        // line chart: last point sits at padL+pw (12dp from the right edge) -> label right-clamped
        AxisLabels.Layout c2 = chart(Arrays.asList("2026-11-14", "2026-12-22"), 400, false);
        eq("clamp.two", 2, c2.count());
        ok("clamp.rightEdge", Math.abs(c2.lefts[1] + c2.widths[1] - 398f) < 0.01f);
        ok("clamp.leftCentered", Math.abs(c2.lefts[0] - (44f - c2.widths[0] / 2f)) < 0.01f);

        // ---- few points -----------------------------------------------------------
        AxisLabels.Layout one = chart(Arrays.asList("2026-11-14"), 400, true);
        eq("one.count", 1, one.count());
        eq("one.text", "Nov 14", one.texts[0]);
        AxisLabels.Layout three = chart(isoDays(2026, 11, 14, 3), 400, true);
        eq("three.all", 3, three.count());
        AxisLabels.Layout five = chart(isoDays(2026, 11, 14, 5), 900, false);
        eq("five.all", 5, five.count());
        AxisLabels.Layout none = AxisLabels.layout(new ArrayList<String>(), new float[0], 0, 100, 10, M);
        eq("none", 0, none.count());

        // ---- pick(): evenly stepped, last point kept --------------------------------
        eq("pick.exact", Arrays.asList(0, 10, 20, 30), AxisLabels.pick(31, 10));
        eq("pick.replaceCrowdedLast", Arrays.asList(0, 9, 18, 30), AxisLabels.pick(31, 9));
        eq("pick.step1", Arrays.asList(0, 1, 2), AxisLabels.pick(3, 1));

        // ---- ChartView wiring (source guards; ChartView needs Android) -------------
        String cv = src("ChartView.java");
        ok("cv.usesFormat", cv.contains("AxisLabels.format(model.labels)"));
        ok("cv.usesLayout", cv.contains("AxisLabels.layout(texts, centers,"));
        ok("cv.measures", cv.contains("axisTextPaint.measureText("));
        ok("cv.noFixedFive", !cv.contains("Math.min(n, 5)"));
        ok("cv.noTruncation", !cv.contains("Models.fmtShortDay("));
        ok("cv.legendKept", cv.contains("UiKit.flowRow(ctx, 10, 4)") && cv.contains("\"Target: \""));
        ok("cv.colorsKept", cv.contains("0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600"));
        ok("cv.yTicksKept", cv.contains("for (int t = 0; t <= 3; t++)"));
        String al = src("AxisLabels.java");
        ok("pureJvm", !al.contains("import android."));

        System.out.println("AXIS_LABELS_TESTS_PASSED count=" + passed);
    }

    private static String src(String name) throws Exception {
        File f = new File("src/space/appplayground/app/" + name);
        if (!f.exists()) f = new File("native-v2/src/space/appplayground/app/" + name);
        if (!f.exists()) throw new AssertionError("source not found: " + name);
        return new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
    }
}
