package space.appplayground.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.DashPathEffect;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * Native high-DPI Android Canvas chart renderer supporting line, bar, stacked bar,
 * and multi-series line charts. Scales to exact container width with zero overflow.
 */
public final class ChartView extends View {
    private static final int[] SERIES_COLORS = {
            0xFF257DE0, 0xFFF47230, 0xFF00B894, 0xFFF2A600,
            0xFFEE7FAC, 0xFF008A17, 0xFF6A4CE2, 0xFF102831
    };

    private final Models.ChartModel model;
    private final Paint gridPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint axisTextPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint linePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint fillPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint barPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint targetPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Paint dotPaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final float density;

    public ChartView(Context ctx, Models.ChartModel model) {
        super(ctx);
        this.model = model;
        this.density = ctx.getResources().getDisplayMetrics().density;

        gridPaint.setColor(0xFFE5ECEE);
        gridPaint.setStrokeWidth(1f * density);

        axisTextPaint.setColor(0xFF5A6F76);
        axisTextPaint.setTextSize(10f * density);
        axisTextPaint.setTypeface(Typeface.DEFAULT);

        linePaint.setStyle(Paint.Style.STROKE);
        linePaint.setStrokeWidth(2.4f * density);
        linePaint.setStrokeCap(Paint.Cap.ROUND);
        linePaint.setStrokeJoin(Paint.Join.ROUND);

        fillPaint.setStyle(Paint.Style.FILL);
        barPaint.setStyle(Paint.Style.FILL);

        targetPaint.setColor(0xFF007961);
        targetPaint.setStyle(Paint.Style.STROKE);
        targetPaint.setStrokeWidth(1.4f * density);
        targetPaint.setPathEffect(new DashPathEffect(new float[]{5 * density, 4 * density}, 0));

        dotPaint.setStyle(Paint.Style.FILL);
    }

    @Override
    protected void onMeasure(int wSpec, int hSpec) {
        int w = MeasureSpec.getSize(wSpec);
        int desiredH = Math.round(188f * density);
        setMeasuredDimension(w, resolveSize(desiredH, hSpec));
    }

    @Override
    protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (model == null || model.labels.isEmpty() || model.series.isEmpty()) return;

        float w = getWidth();
        float h = getHeight();
        float padL = 44f * density;
        float padR = 12f * density;
        float padT = 12f * density;
        float padB = 26f * density;
        float pw = Math.max(10f, w - padL - padR);
        float ph = Math.max(10f, h - padT - padB);

        boolean stacked = "stack".equals(model.kind);
        boolean isBar = "bar".equals(model.kind) || stacked;
        int n = model.labels.size();

        double min = Double.POSITIVE_INFINITY;
        double max = Double.NEGATIVE_INFINITY;
        if (stacked) {
            min = 0;
            for (int i = 0; i < n; i++) {
                double sum = 0;
                for (Models.ChartSeries s : model.series) {
                    Double v = i < s.values.size() ? s.values.get(i) : null;
                    if (v != null && v > 0) sum += v;
                }
                if (sum > max) max = sum;
            }
        } else {
            if ("bar".equals(model.kind)) min = 0;
            for (Models.ChartSeries s : model.series) {
                for (Double v : s.values) {
                    if (v == null) continue;
                    if (v < min) min = v;
                    if (v > max) max = v;
                }
            }
        }
        if (model.target != null) {
            if (model.target < min) min = model.target;
            if (model.target > max) max = model.target;
        }
        if (!Double.isFinite(min) || !Double.isFinite(max)) return;
        if (Math.abs(max - min) < 1e-6) {
            max += 1;
            if (!isBar) min -= 1;
        }
        double padRange = (max - min) * (isBar ? 0.10 : 0.12);
        if (!isBar) min -= padRange;
        max += padRange;
        double span = Math.max(1e-6, max - min);

        // Horizontal gridlines & Y labels (4 ticks)
        axisTextPaint.setTextAlign(Paint.Align.RIGHT);
        for (int t = 0; t <= 3; t++) {
            double val = min + span * (t / 3.0);
            float y = padT + ph - (float) ((val - min) / span) * ph;
            c.drawLine(padL, y, padL + pw, y, gridPaint);
            String lbl = fmtTick(val);
            c.drawText(lbl, padL - 6f * density, y + 3.5f * density, axisTextPaint);
        }

        // Dashed target line
        if (model.target != null) {
            float ty = padT + ph - (float) ((model.target - min) / span) * ph;
            Path tp = new Path();
            tp.moveTo(padL, ty);
            tp.lineTo(padL + pw, ty);
            c.drawPath(tp, targetPaint);
        }

        if (isBar) {
            float slot = pw / Math.max(1, n);
            float bw = Math.max(2f * density, Math.min(28f * density, slot * 0.66f));
            float r = Math.min(3.5f * density, bw / 2f);
            for (int i = 0; i < n; i++) {
                float cx = padL + slot * i + slot / 2f;
                if (stacked) {
                    double acc = 0;
                    for (int si = 0; si < model.series.size(); si++) {
                        Models.ChartSeries s = model.series.get(si);
                        Double v = i < s.values.size() ? s.values.get(i) : null;
                        if (v == null || v <= 0) continue;
                        float yBottom = padT + ph - (float) ((acc - min) / span) * ph;
                        acc += v;
                        float yTop = padT + ph - (float) ((acc - min) / span) * ph;
                        barPaint.setColor(SERIES_COLORS[si % SERIES_COLORS.length]);
                        c.drawRoundRect(new RectF(cx - bw / 2f, yTop, cx + bw / 2f, yBottom), r, r, barPaint);
                    }
                } else {
                    Double v = i < model.series.get(0).values.size() ? model.series.get(0).values.get(i) : null;
                    if (v == null) continue;
                    float yTop = padT + ph - (float) ((v - min) / span) * ph;
                    float yBase = padT + ph - (float) ((0 - min) / span) * ph;
                    yBase = Math.max(padT, Math.min(padT + ph, yBase));
                    barPaint.setColor(SERIES_COLORS[0]);
                    c.drawRoundRect(new RectF(cx - bw / 2f, Math.min(yTop, yBase), cx + bw / 2f, Math.max(yTop, yBase)), r, r, barPaint);
                }
            }
        } else {
            for (int si = 0; si < model.series.size(); si++) {
                Models.ChartSeries s = model.series.get(si);
                int col = SERIES_COLORS[si % SERIES_COLORS.length];
                linePaint.setColor(col);
                dotPaint.setColor(col);

                Path line = new Path();
                Path area = new Path();
                boolean started = false;
                float firstX = 0, lastX = 0, lastY = 0;
                int countPts = 0;

                for (int i = 0; i < n; i++) {
                    Double v = i < s.values.size() ? s.values.get(i) : null;
                    if (v == null) continue;
                    float x = n == 1 ? padL + pw / 2f : padL + pw * (i / (float) (n - 1));
                    float y = padT + ph - (float) ((v - min) / span) * ph;
                    if (!started) {
                        line.moveTo(x, y);
                        area.moveTo(x, padT + ph);
                        area.lineTo(x, y);
                        firstX = x;
                        started = true;
                    } else {
                        line.lineTo(x, y);
                        area.lineTo(x, y);
                    }
                    lastX = x;
                    lastY = y;
                    countPts++;
                }
                if (!started) continue;
                if (model.series.size() == 1 && countPts >= 2) {
                    area.lineTo(lastX, padT + ph);
                    area.lineTo(firstX, padT + ph);
                    area.close();
                    fillPaint.setShader(new LinearGradient(
                            0, padT, 0, padT + ph,
                            (col & 0x00FFFFFF) | 0x33000000,
                            (col & 0x00FFFFFF) | 0x03000000,
                            Shader.TileMode.CLAMP));
                    c.drawPath(area, fillPaint);
                }
                c.drawPath(line, linePaint);
                if (n <= 40) {
                    for (int i = 0; i < n; i++) {
                        Double v = i < s.values.size() ? s.values.get(i) : null;
                        if (v == null) continue;
                        float x = n == 1 ? padL + pw / 2f : padL + pw * (i / (float) (n - 1));
                        float y = padT + ph - (float) ((v - min) / span) * ph;
                        c.drawCircle(x, y, 2.7f * density, dotPaint);
                    }
                } else {
                    c.drawCircle(lastX, lastY, 3.6f * density, dotPaint);
                }
            }
        }

        // PB-309: X-axis labels — short dates ("Nov 14"), thinned to what fits the measured
        // plot width, clamped inside the view, never overlapping (logic in AxisLabels, unit-tested).
        axisTextPaint.setTextAlign(Paint.Align.LEFT);
        float[] centers = new float[n];
        for (int i = 0; i < n; i++) {
            centers[i] = isBar
                    ? padL + (pw / Math.max(1, n)) * i + (pw / Math.max(1, n)) / 2f
                    : (n == 1 ? padL + pw / 2f : padL + pw * (i / (float) (n - 1)));
        }
        List<String> texts = AxisLabels.format(model.labels);
        AxisLabels.Measurer meas = new AxisLabels.Measurer() {
            @Override public float width(String s) { return axisTextPaint.measureText(s == null ? "" : s); }
        };
        float gap = AxisLabels.gapFor(AxisLabels.maxWidth(texts, meas), 12f * density, 48f * density);
        AxisLabels.Layout xl = AxisLabels.layout(texts, centers, 2f * density, w - 2f * density, gap, meas);
        for (int j = 0; j < xl.count(); j++) {
            c.drawText(xl.texts[j], xl.lefts[j], h - 6f * density, axisTextPaint);
        }
    }

    private static String fmtTick(double v) {
        double av = Math.abs(v);
        if (av >= 1000000) return String.format(java.util.Locale.US, "%.1fM", v / 1000000.0);
        if (av >= 10000) return String.format(java.util.Locale.US, "%.0fk", v / 1000.0);
        if (av >= 1000) return String.format(java.util.Locale.US, "%.1fk", v / 1000.0);
        if (av >= 10) return String.format(java.util.Locale.US, "%.0f", v);
        return String.format(java.util.Locale.US, "%.1f", v);
    }

    /**
     * Wraps a ChartView in a sleek native App Playground card with title,
     * latest value readout, optional unit/target badge, and series legend.
     */
    public static LinearLayout buildCard(Context ctx, Models.ChartModel model) {
        LinearLayout card = UiKit.card(ctx, 14);
        LinearLayout hdr = new LinearLayout(ctx);
        hdr.setOrientation(LinearLayout.HORIZONTAL);
        hdr.setGravity(Gravity.CENTER_VERTICAL);

        TextView title = UiKit.h2(ctx, model.title);
        hdr.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        // Latest value pill for single-series charts
        if (model.series.size() == 1) {
            List<Double> vals = model.series.get(0).values;
            for (int i = vals.size() - 1; i >= 0; i--) {
                if (vals.get(i) != null) {
                    String txt = Models.fmtNum(vals.get(i), Math.abs(vals.get(i)) >= 100 ? 0 : 1)
                            + (model.unit.isEmpty() ? "" : " " + model.unit);
                    hdr.addView(UiKit.chip(ctx, txt));
                    break;
                }
            }
        }
        card.addView(hdr);

        ChartView cv = new ChartView(ctx, model);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 188));
        clp.topMargin = UiKit.dp(ctx, 6);
        card.addView(cv, clp);

        if (model.series.size() > 1 || model.target != null) {
            ViewGroup legend = UiKit.flowRow(ctx, 10, 4);
            for (int si = 0; si < model.series.size(); si++) {
                LinearLayout item = new LinearLayout(ctx);
                item.setOrientation(LinearLayout.HORIZONTAL);
                item.setGravity(Gravity.CENTER_VERTICAL);
                View dot = new View(ctx);
                dot.setBackground(UiKit.roundRect(SERIES_COLORS[si % SERIES_COLORS.length], 0, 0, UiKit.dp(ctx, 5)));
                item.addView(dot, new LinearLayout.LayoutParams(UiKit.dp(ctx, 9), UiKit.dp(ctx, 9)));
                TextView lbl = UiKit.muted(ctx, Models.humanLabel(model.series.get(si).name));
                lbl.setPadding(UiKit.dp(ctx, 5), 0, 0, 0);
                item.addView(lbl);
                legend.addView(item);
            }
            if (model.target != null) {
                TextView tl = UiKit.muted(ctx, "Target: " + Models.fmtNum(model.target, 1)
                        + (model.unit.isEmpty() ? "" : " " + model.unit));
                tl.setTextColor(UiKit.GREEN);
                legend.addView(tl);
            }
            LinearLayout.LayoutParams llp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            llp.topMargin = UiKit.dp(ctx, 6);
            card.addView(legend, llp);
        }
        return card;
    }
}
