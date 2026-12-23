package space.appplayground.app;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.List;
import java.util.Map;

/**
 * PB-286 v2.6.1: native United Day/Light Mode "Pay & Flights" ledger (web PB-283
 * unitedLedger): header with year selector and "Earlier reports & archive",
 * Pay Summary KPI cards (2 columns folded / 4 unfolded), Monthly Payments bars,
 * Maximize Money plan, Sick Bank, and a month-separated, searchable and
 * filterable Excel-style flight table that scrolls horizontally.
 * Pure model logic lives in UnitedModel (unit tested).
 */
public final class UnitedScreen {
    private UnitedScreen() {}

    // Light palette (web style.css .uled --ul-*)
    static final int LINE = 0xFFE2E8F0;
    static final int INK = 0xFF0F172A;
    static final int NAVY = 0xFF002244;
    static final int MUT = 0xFF475569;
    static final int MUT2 = 0xFF64748B;
    static final int BLUE = 0xFF005DAA;
    static final int SKY = 0xFF0284C7;
    static final int EM = 0xFF059669;
    static final int AMB = 0xFFD97706;
    static final int TEAL = 0xFF0F766E;
    static final int BG2 = 0xFFF1F5F9;
    static final int ROW_ALT = 0xFFF8FAFC;

    public static final class State {
        String key;
        public String q = "", bid = "", status = "";
        public boolean archiveOpen = false, moreOpen = false;
        public int bar = -1;

        void resetFor(String k) {
            if (k != null && k.equals(key)) return;
            key = k;
            q = "";
            bid = "";
            status = "";
            bar = -1;
            archiveOpen = false;
            moreOpen = false;
        }
    }

    public interface Actions {
        /** Open another report of the lane (archive / year selector). */
        void onOpen(Models.ReportRow row);
        /** Re-render keeping scroll (archive / details toggles). */
        void onRerender();
    }

    // ---- entry point ----------------------------------------------------------------

    public static void render(Context ctx, LinearLayout body, List<Models.ReportRow> rows, Models.ReportRow r,
                              State st, boolean wide, Actions a) {
        st.resetFor(r.key);
        JSONObject x = r.data;
        Integer year = UnitedModel.reportYear(r);
        body.addView(header(ctx, rows, r, x, year, st, a), UiKit.matchWrap(0));
        gap(ctx, body, 12);
        body.addView(kpiGrid(ctx, UnitedModel.kpis(r), wide), UiKit.matchWrap(0));
        gap(ctx, body, 12);

        View chart = chartCard(ctx, x, year, st);
        View plan = planCard(ctx, x);
        View sick = sickCard(ctx, x);
        if (wide) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            row.addView(chart, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.6f));
            LinearLayout side = vbox(ctx);
            if (plan != null) side.addView(plan, UiKit.matchWrap(0));
            if (plan != null) gap(ctx, side, 12);
            side.addView(sick, UiKit.matchWrap(0));
            LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            sp.leftMargin = UiKit.dp(ctx, 12);
            row.addView(side, sp);
            body.addView(row, UiKit.matchWrap(0));
        } else {
            body.addView(chart, UiKit.matchWrap(0));
            if (plan != null) { gap(ctx, body, 12); body.addView(plan, UiKit.matchWrap(0)); }
            gap(ctx, body, 12);
            body.addView(sick, UiKit.matchWrap(0));
        }
        gap(ctx, body, 12);
        body.addView(flightsCard(ctx, x, st, wide), UiKit.matchWrap(0));
        View more = moreCard(ctx, x, st, a);
        if (more != null) { gap(ctx, body, 12); body.addView(more, UiKit.matchWrap(0)); }
    }

    // ---- helpers ----------------------------------------------------------------------

    private static LinearLayout vbox(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static void gap(Context ctx, LinearLayout p, int dp) { UiKit.addGap(ctx, p, dp); }

    static LinearLayout card(Context ctx, int padDp) {
        LinearLayout ll = vbox(ctx);
        ll.setBackground(UiKit.roundRect(Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 14)));
        int p = UiKit.dp(ctx, padDp);
        ll.setPadding(p, p, p, p);
        return ll;
    }

    static TextView text(Context ctx, String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return tv;
    }

    private static TextView h3(Context ctx, String s) { return text(ctx, s, 15.5f, NAVY, true); }

    private static LinearLayout cardHead(Context ctx, String title, String sub) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);
        TextView t = h3(ctx, title);
        row.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(ctx, sub, 12, MUT, false);
            s.setGravity(Gravity.END);
            row.addView(s);
        }
        return row;
    }

    static int toneColor(String tone) {
        switch (tone) {
            case "em": return EM;
            case "sky": return SKY;
            case "amb": return AMB;
            default: return NAVY;
        }
    }

    /** Status badge colours (web .b-*): {bg, fg, border}. */
    static int[] badgeColors(String tone) {
        switch (tone) {
            case "good": return new int[]{0xFFECFDF5, 0xFF047857, 0xFFA7F3D0};
            case "sky": return new int[]{0xFFF0F9FF, 0xFF0369A1, 0xFFBAE6FD};
            case "warn": return new int[]{0xFFFFFBEB, 0xFFB45309, 0xFFFDE68A};
            case "bad": return new int[]{0xFFFEF2F2, 0xFFB91C1C, 0xFFFECACA};
            case "violet": return new int[]{0xFFF5F3FF, 0xFF6D28D9, 0xFFDDD6FE};
            case "teal": return new int[]{0xFFF0FDFA, 0xFF0F766E, 0xFF99F6E4};
            default: return new int[]{0xFFF1F5F9, 0xFF334155, 0xFFE2E8F0};
        }
    }

    static TextView badge(Context ctx, String s, String tone) {
        int[] c = badgeColors(tone);
        TextView tv = text(ctx, s, 11, c[1], true);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setBackground(UiKit.roundRect(c[0], c[2], UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        tv.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 2), UiKit.dp(ctx, 8), UiKit.dp(ctx, 2));
        return tv;
    }

    static TextView pill(Context ctx, String s, boolean on) {
        TextView tv = text(ctx, s, 12.5f, on ? Color.WHITE : NAVY, true);
        tv.setSingleLine(true);
        tv.setBackground(UiKit.rippleCard(ctx, on ? NAVY : Color.WHITE, on ? NAVY : 0xFFCBD5E1, 14));
        tv.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 6), UiKit.dp(ctx, 11), UiKit.dp(ctx, 6));
        tv.setClickable(true);
        return tv;
    }

    // ---- header / year / archive ----------------------------------------------------

    private static View header(Context ctx, List<Models.ReportRow> rows, Models.ReportRow r, JSONObject x,
                               Integer year, State st, Actions a) {
        LinearLayout c = card(ctx, 14);
        TextView brand = text(ctx, "UNITED PAY & FLIGHTS LEDGER", 18, NAVY, true);
        brand.setLetterSpacing(0.01f);
        c.addView(brand);
        String rate = UnitedModel.isNum(x.opt("base_rate")) ? "Base rate " + UnitedModel.usd(x.opt("base_rate")) + "/hr · " : "";
        String sync = (UnitedModel.blank(x.opt("as_of")) ? "" : "Synced " + UnitedModel.txt(x.opt("as_of")) + " · ")
                + rate + "Resets every Jan 1";
        TextView s = text(ctx, sync, 12.5f, MUT, false);
        s.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
        c.addView(s);
        Models.ReportRow def = UnitedModel.unitedForYear(rows, null);
        if (def != null && !def.key.equals(r.key)) {
            TextView n = note(ctx, "Showing an earlier report from " + Models.fmtDay(UnitedModel.dateOf(r))
                    + ". Tap “Current” to return to the newest Pay & Flights.");
            c.addView(n, UiKit.matchWrap(UiKit.dp(ctx, 8)));
        }

        List<Integer> years = UnitedModel.unitedYears(rows);
        ViewGroup yr = UiKit.flowRow(ctx, 6, 6);
        TextView live = badge(ctx, "● CCS Live", "good");
        yr.addView(live);
        if (def != null && !def.key.equals(r.key)) {
            TextView cur = pill(ctx, "Current", false);
            cur.setOnClickListener(v -> a.onOpen(def));
            yr.addView(cur);
        }
        if (years.size() > 1) {
            for (final Integer y : years) {
                TextView p = pill(ctx, y + " Ledger", y.equals(year));
                p.setOnClickListener(v -> {
                    Models.ReportRow t = UnitedModel.unitedForYear(rows, y);
                    if (t == null) for (Models.ReportRow rr : rows)
                        if (rr.key.startsWith("day/") && y.equals(UnitedModel.reportYear(rr))) { t = rr; break; }
                    if (t != null) a.onOpen(t);
                });
                yr.addView(p);
            }
        } else if (year != null) {
            yr.addView(badge(ctx, year + " Ledger", "plain"));
        }
        c.addView(yr, UiKit.matchWrap(UiKit.dp(ctx, 10)));

        if (!UnitedModel.blank(x.opt("year_reset_note"))) {
            c.addView(note(ctx, UnitedModel.txt(x.opt("year_reset_note"))), UiKit.matchWrap(UiKit.dp(ctx, 8)));
        }

        final List<UnitedModel.ArchiveEntry> arch = UnitedModel.unitedArchive(rows, r);
        if (!arch.isEmpty()) {
            TextView sum = text(ctx, (st.archiveOpen ? "▾ " : "▸ ") + "Earlier reports & archive (" + arch.size() + ")",
                    13.5f, BLUE, true);
            sum.setPadding(0, UiKit.dp(ctx, 10), 0, UiKit.dp(ctx, 4));
            sum.setClickable(true);
            sum.setOnClickListener(v -> { st.archiveOpen = !st.archiveOpen; a.onRerender(); });
            c.addView(sum);
            if (st.archiveOpen) {
                for (final UnitedModel.ArchiveEntry e : arch) {
                    TextView b = text(ctx, e.label() + (e.row.unread ? "  ●" : ""), 13, INK, false);
                    b.setBackground(UiKit.rippleCard(ctx, BG2, LINE, 10));
                    b.setPadding(UiKit.dp(ctx, 12), UiKit.dp(ctx, 9), UiKit.dp(ctx, 12), UiKit.dp(ctx, 9));
                    b.setOnClickListener(v -> a.onOpen(e.row));
                    c.addView(b, UiKit.matchWrap(UiKit.dp(ctx, 6)));
                }
            }
        }
        return c;
    }

    private static TextView note(Context ctx, String s) {
        TextView n = text(ctx, s, 12.5f, MUT, false);
        n.setBackground(UiKit.roundRect(BG2, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        n.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 7), UiKit.dp(ctx, 11), UiKit.dp(ctx, 7));
        return n;
    }

    // ---- KPI cards ----------------------------------------------------------------------

    private static View kpiGrid(Context ctx, List<UnitedModel.Kpi> kpis, boolean wide) {
        int cols = wide ? 4 : 2;
        LinearLayout grid = vbox(ctx);
        for (int i = 0; i < kpis.size(); i += cols) {
            LinearLayout row = UiKit.gridRow(ctx, 10);
            for (int j = 0; j < cols; j++) {
                if (i + j < kpis.size()) UiKit.addGridCell(ctx, row, kpi(ctx, kpis.get(i + j)), 10, j == 0);
                else UiKit.addGridSpacer(ctx, row, 10);
            }
            grid.addView(row, UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 10)));
        }
        return grid;
    }

    private static View kpi(Context ctx, UnitedModel.Kpi k) {
        LinearLayout c = card(ctx, 12);
        c.setMinimumHeight(UiKit.dp(ctx, 96));
        TextView l = text(ctx, k.label.toUpperCase(), 10.5f, MUT, true);
        l.setLetterSpacing(0.05f);
        l.setMaxLines(2);
        l.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(l);
        TextView v = text(ctx, k.value, 20, toneColor(k.tone), true);
        v.setSingleLine(true);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(0, UiKit.dp(ctx, 4), 0, 0);
        c.addView(v);
        if (k.sub != null && !k.sub.isEmpty()) {
            TextView s = text(ctx, k.sub, 11.5f, MUT2, false);
            s.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
            c.addView(s);
        }
        return c;
    }

    // ---- monthly payments chart ---------------------------------------------------------

    private static View chartCard(Context ctx, JSONObject x, Integer year, State st) {
        LinearLayout c = card(ctx, 14);
        JSONArray monthly = x.optJSONArray("monthly_summary");
        final List<UnitedModel.Bar> bars = UnitedModel.monthlyBars(monthly, year);
        UnitedModel.Bar prev = null, peak = null;
        for (UnitedModel.Bar b : bars) {
            if (b.preview && prev == null) prev = b;
            if (!b.preview && b.value != null && (peak == null || b.value > peak.value)) peak = b;
        }
        String title = "Monthly Payments" + (year == null ? "" : " · " + year)
                + (prev != null ? " + " + UnitedModel.shortMonth(prev.row.has("bid_month") ? prev.row.opt("bid_month") : prev.label) + " preview" : "");
        c.addView(cardHead(ctx, title, peak != null ? "Peak: " + peak.shortLabel + " " + UnitedModel.compactUsd(peak.value) : ""));
        if (bars.isEmpty()) {
            c.addView(text(ctx, "No monthly summary in this report.", 13, MUT, false), UiKit.matchWrap(UiKit.dp(ctx, 8)));
            return c;
        }
        ViewGroup legend = UiKit.flowRow(ctx, 12, 4);
        legend.addView(legendItem(ctx, EM, "$6k+ months"));
        legend.addView(legendItem(ctx, SKY, "regular months"));
        if (prev != null) legend.addView(legendItem(ctx, AMB, UnitedModel.txt(prev.row.opt("bid_month")) + " preview"));
        c.addView(legend, UiKit.matchWrap(UiKit.dp(ctx, 8)));

        final TextView detail = text(ctx, "", 12.5f, INK, false);
        detail.setBackground(UiKit.roundRect(BG2, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        detail.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 8), UiKit.dp(ctx, 11), UiKit.dp(ctx, 8));
        BarsView bv = new BarsView(ctx, bars, st.bar);
        bv.listener = i -> {
            st.bar = i;
            showBar(detail, bars, i);
        };
        c.addView(bv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 220)));
        showBar(detail, bars, st.bar);
        c.addView(detail, UiKit.matchWrap(UiKit.dp(ctx, 8)));
        return c;
    }

    private static void showBar(TextView detail, List<UnitedModel.Bar> bars, int i) {
        UnitedModel.Bar b = null;
        for (UnitedModel.Bar x : bars) if (x.i == i) b = x;
        if (b == null) {
            detail.setText("Tap a month for total income, trips, credit hours and per diem.");
            detail.setTextColor(MUT);
            return;
        }
        JSONObject row = b.row;
        StringBuilder sb = new StringBuilder();
        sb.append(b.label).append(b.preview ? " (preview)" : "").append('\n');
        sb.append("Total income ").append(UnitedModel.usd(row.opt("total_income")));
        sb.append(" · Trips ").append(UnitedModel.count(row.opt("total_trips")));
        sb.append(" · Credit ").append(UnitedModel.txt(row.opt("credit_hours")));
        sb.append(" · Per diem ").append(UnitedModel.usd(row.opt("per_diem")));
        if (!UnitedModel.blank(row.opt("status_notes"))) sb.append('\n').append(UnitedModel.txt(row.opt("status_notes")));
        detail.setText(sb.toString());
        detail.setTextColor(INK);
    }

    private static View legendItem(Context ctx, int color, String label) {
        LinearLayout l = new LinearLayout(ctx);
        l.setGravity(Gravity.CENTER_VERTICAL);
        View sw = new View(ctx);
        sw.setBackground(UiKit.roundRect(color, Color.TRANSPARENT, 0, UiKit.dp(ctx, 3)));
        l.addView(sw, new LinearLayout.LayoutParams(UiKit.dp(ctx, 10), UiKit.dp(ctx, 10)));
        TextView t = text(ctx, label, 11.5f, MUT, false);
        t.setPadding(UiKit.dp(ctx, 5), 0, 0, 0);
        l.addView(t);
        return l;
    }

    interface BarListener { void onBar(int i); }

    /** Monthly bars with a nice Y axis, value labels, month + trip labels; tap selects. */
    static final class BarsView extends View {
        final List<UnitedModel.Bar> bars;
        final List<Double> ticks;
        final double top;
        int sel;
        BarListener listener;
        final Paint p = new Paint(Paint.ANTI_ALIAS_FLAG);
        final RectF rf = new RectF();
        final float d;

        BarsView(Context ctx, List<UnitedModel.Bar> bars, int sel) {
            super(ctx);
            this.bars = bars;
            this.sel = sel;
            double max = 0;
            for (UnitedModel.Bar b : bars) if (b.value != null) max = Math.max(max, b.value);
            ticks = UnitedModel.axisTicks(max);
            double t = ticks.get(ticks.size() - 1);
            top = t > 0 ? t : 1;
            d = getResources().getDisplayMetrics().density;
            setContentDescription("Monthly payments chart. Tap a month for details.");
        }

        private float sp(float v) {
            return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
        }

        private float axisW() { return 36 * d; }

        @Override
        protected void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight();
            float left = axisW(), right = w - 4 * d;
            float topY = 16 * d, bottom = h - 34 * d;
            p.setTextSize(sp(9.5f));
            for (Double t : ticks) {
                float y = (float) (bottom - (t / top) * (bottom - topY));
                p.setColor(LINE);
                p.setStrokeWidth(d);
                c.drawLine(left, y, right, y, p);
                p.setColor(MUT2);
                p.setTextAlign(Paint.Align.RIGHT);
                c.drawText(UnitedModel.compactUsd(t), left - 4 * d, y + 3 * d, p);
            }
            int n = bars.size();
            if (n == 0) return;
            float slot = (right - left) / n;
            float bw = Math.max(4 * d, Math.min(28 * d, slot * 0.62f));
            for (int k = 0; k < n; k++) {
                UnitedModel.Bar b = bars.get(k);
                float cx = left + slot * k + slot / 2f;
                String tier = b.tier();
                int col = "peak".equals(tier) ? EM : "preview".equals(tier) ? AMB : SKY;
                boolean on = b.i == sel;
                if (on) {
                    p.setColor(0x140284C7);
                    rf.set(cx - slot / 2f + d, topY - 12 * d, cx + slot / 2f - d, h - 2 * d);
                    c.drawRoundRect(rf, 6 * d, 6 * d, p);
                }
                if (b.value != null) {
                    float bh = (float) Math.max(0.006, Math.max(0, b.value) / top) * (bottom - topY);
                    p.setColor(col);
                    rf.set(cx - bw / 2f, bottom - bh, cx + bw / 2f, bottom);
                    c.drawRoundRect(rf, 3 * d, 3 * d, p);
                    if (slot >= 22 * d || on || !"regular".equals(tier)) {
                        p.setTextAlign(Paint.Align.CENTER);
                        p.setTextSize(sp(slot >= 30 * d ? 9.5f : 8f));
                        p.setColor("peak".equals(tier) ? 0xFF047857 : "preview".equals(tier) ? 0xFFB45309 : MUT);
                        c.drawText(UnitedModel.compactUsd(b.value), cx, bottom - bh - 3 * d, p);
                    }
                }
                p.setTextAlign(Paint.Align.CENTER);
                p.setTextSize(sp(10));
                p.setTypeface(on || "preview".equals(tier) ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                p.setColor("preview".equals(tier) ? 0xFFB45309 : INK);
                c.drawText(b.shortLabel + b.yearTag, cx, bottom + 14 * d, p);
                p.setTypeface(Typeface.DEFAULT);
                if (b.trips != null) {
                    p.setTextSize(sp(9));
                    p.setColor(MUT2);
                    c.drawText(b.trips + "t", cx, bottom + 27 * d, p);
                }
            }
        }

        @SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(MotionEvent e) {
            if (e.getAction() == MotionEvent.ACTION_DOWN) {
                getParent().requestDisallowInterceptTouchEvent(false);
                return true;
            }
            if (e.getAction() == MotionEvent.ACTION_UP) {
                int n = bars.size();
                float left = axisW(), right = getWidth() - 4 * d;
                if (n == 0 || e.getX() < left) return true;
                int k = (int) Math.min(n - 1, Math.max(0, (e.getX() - left) / ((right - left) / n)));
                int i = bars.get(k).i;
                sel = sel == i ? -1 : i;
                invalidate();
                if (listener != null) listener.onBar(sel);
                performClick();
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override
        public boolean performClick() { return super.performClick(); }
    }

    // ---- plan / sick ----------------------------------------------------------------------

    private static View planCard(Context ctx, JSONObject x) {
        if (UnitedModel.blank(x.opt("maximize_money_plan"))) return null;
        LinearLayout c = card(ctx, 14);
        c.addView(cardHead(ctx, "Maximize Money Plan", "Open time · next actions"));
        List<String> p = UnitedModel.parsePlan(x.opt("maximize_money_plan"));
        if (p.size() == 1) {
            c.addView(text(ctx, p.get(0), 13.5f, INK, false), UiKit.matchWrap(UiKit.dp(ctx, 8)));
            return c;
        }
        if (!p.get(0).isEmpty()) c.addView(text(ctx, p.get(0), 13.5f, INK, false), UiKit.matchWrap(UiKit.dp(ctx, 8)));
        for (int i = 1; i < p.size(); i++) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            TextView n = text(ctx, String.valueOf(i), 12, Color.WHITE, true);
            n.setGravity(Gravity.CENTER);
            n.setBackground(UiKit.roundRect(TEAL, Color.TRANSPARENT, 0, UiKit.dp(ctx, 11)));
            row.addView(n, new LinearLayout.LayoutParams(UiKit.dp(ctx, 22), UiKit.dp(ctx, 22)));
            TextView t = text(ctx, p.get(i), 13.5f, INK, false);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = UiKit.dp(ctx, 9);
            row.addView(t, lp);
            c.addView(row, UiKit.matchWrap(UiKit.dp(ctx, 8)));
        }
        return c;
    }

    private static View sickCard(Context ctx, JSONObject x) {
        LinearLayout c = card(ctx, 14);
        c.addView(cardHead(ctx, "Sick Bank", "Bank: " + UnitedModel.txt(x.opt("sick_bank_hours"))));
        JSONArray list = x.optJSONArray("sick_tracking");
        int n = 0;
        if (list != null) for (int i = 0; i < list.length(); i++) {
            JSONObject s = list.optJSONObject(i);
            if (s == null) continue;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL);
            row.setPadding(0, UiKit.dp(ctx, 7), 0, UiKit.dp(ctx, 7));
            row.addView(text(ctx, UnitedModel.txt(s.opt("date")), 13, INK, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
            LinearLayout bc = new LinearLayout(ctx);
            if (!UnitedModel.blank(s.opt("code"))) bc.addView(badge(ctx, UnitedModel.txt(s.opt("code")), "warn"));
            else bc.addView(text(ctx, "—", 13, MUT, false));
            row.addView(bc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView cr = text(ctx, UnitedModel.txt(s.opt("credit")), 13, INK, false);
            cr.setGravity(Gravity.END);
            row.addView(cr, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.7f));
            TextView am = text(ctx, UnitedModel.usd(s.opt("amount")), 13, INK, true);
            am.setGravity(Gravity.END);
            row.addView(am, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (n > 0) {
                View div = new View(ctx);
                div.setBackgroundColor(0xFFEDF2F7);
                c.addView(div, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
            c.addView(row, UiKit.matchWrap(0));
            if (!UnitedModel.blank(s.opt("notes"))) {
                TextView nt = text(ctx, UnitedModel.txt(s.opt("notes")), 11.5f, MUT2, false);
                nt.setPadding(0, 0, 0, UiKit.dp(ctx, 6));
                c.addView(nt);
            }
            n++;
        }
        if (n == 0) c.addView(text(ctx, "No sick entries tracked.", 13, MUT, false), UiKit.matchWrap(UiKit.dp(ctx, 8)));
        return c;
    }

    // ---- flights ledger ---------------------------------------------------------------------

    private static View flightsCard(Context ctx, JSONObject x, State st, boolean wide) {
        final LinearLayout c = card(ctx, 14);
        final List<JSONObject> flights = UnitedModel.flights(x);
        final JSONArray monthly = x.optJSONArray("monthly_summary");
        final TextView count = text(ctx, "", 12, MUT, false);
        c.addView(cardHead(ctx, "All Flights — Excel-Style Line Ledger", null));
        c.addView(count, UiKit.matchWrap(UiKit.dp(ctx, 2)));

        EditText search = UiKit.input(ctx, "Search pairing, city, month, date, status, pay…");
        search.setText(st.q);
        search.setSingleLine(true);
        search.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setContentDescription("Search all flights");
        c.addView(search, UiKit.matchWrap(UiKit.dp(ctx, 10)));

        final LinearLayout pills = vbox(ctx);
        c.addView(pills, UiKit.matchWrap(UiKit.dp(ctx, 8)));

        final HorizontalScrollView hs = new HorizontalScrollView(ctx);
        hs.setHorizontalScrollBarEnabled(true);
        hs.setFillViewport(true);
        final LinearLayout table = vbox(ctx);
        hs.addView(table);
        hs.setBackground(UiKit.roundRect(Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        c.addView(hs, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        TextView hint = text(ctx, "↔ Swipe the table for Route, Block, Credit, Base, Add/Prem, Total pay & Status · "
                + "Grouped by bid month, newest first · " + flights.size() + " rows loaded", 11.5f, MUT2, false);
        c.addView(hint, UiKit.matchWrap(UiKit.dp(ctx, 8)));

        final Runnable[] refresh = new Runnable[1];
        refresh[0] = () -> {
            List<JSONObject> list = UnitedModel.filterFlights(flights, st.bid, st.status, st.q);
            List<UnitedModel.Group> groups = UnitedModel.groupFlights(list);
            boolean filtered = !st.q.isEmpty() || !st.bid.isEmpty() || !st.status.isEmpty();
            count.setText(list.size() + " of " + flights.size() + " rows" + (filtered ? " match" : "")
                    + " · " + groups.size() + " bid month" + (groups.size() == 1 ? "" : "s"));
            buildPills(ctx, pills, flights, st, refresh[0]);
            buildTable(ctx, table, flights, monthly, groups, st, refresh[0]);
        };
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int d) {}
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString();
                if (q.length() > 80) q = q.substring(0, 80);
                if (q.equals(st.q)) return;
                st.q = q;
                refresh[0].run();
            }
        });
        refresh[0].run();
        return c;
    }

    private static void buildPills(Context ctx, LinearLayout host, List<JSONObject> flights, State st, Runnable refresh) {
        host.removeAllViews();
        ViewGroup months = UiKit.flowRow(ctx, 6, 6);
        TextView all = pill(ctx, "All (" + flights.size() + ")", st.bid.isEmpty() && st.status.isEmpty());
        all.setOnClickListener(v -> { st.bid = ""; st.status = ""; refresh.run(); });
        months.addView(all);
        List<String> bids = UnitedModel.bidMonths(flights);
        for (int i = bids.size() - 1; i >= 0; i--) {
            final String b = bids.get(i);
            TextView p = pill(ctx, UnitedModel.shortMonth(b), b.equals(st.bid));
            p.setOnClickListener(v -> { st.bid = b.equals(st.bid) ? "" : b; refresh.run(); });
            months.addView(p);
        }
        host.addView(months, UiKit.matchWrap(0));
        Map<String, Integer> statuses = UnitedModel.statusCounts(flights);
        if (!statuses.isEmpty()) {
            ViewGroup sr = UiKit.flowRow(ctx, 6, 6);
            for (Map.Entry<String, Integer> e : statuses.entrySet()) {
                final String s = e.getKey();
                TextView p = pill(ctx, s + "  " + e.getValue(), s.equals(st.status));
                p.setOnClickListener(v -> { st.status = s.equals(st.status) ? "" : s; refresh.run(); });
                sr.addView(p);
            }
            host.addView(sr, UiKit.matchWrap(UiKit.dp(ctx, 6)));
        }
    }

    private static int colW(Context ctx, String[] col) { return UiKit.dp(ctx, Integer.parseInt(col[3])); }

    private static int tableW(Context ctx) {
        int w = 0;
        for (String[] col : UnitedModel.FLIGHT_COLS) w += colW(ctx, col);
        return w;
    }

    private static TextView cellView(Context ctx, String s, String[] col, int color, boolean bold) {
        TextView tv = text(ctx, s, 12.5f, color, bold);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setGravity(Gravity.CENTER_VERTICAL | (col[2].equals("n") ? Gravity.END : Gravity.START));
        tv.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 7), UiKit.dp(ctx, 8), UiKit.dp(ctx, 7));
        return tv;
    }

    private static void buildTable(Context ctx, LinearLayout table, List<JSONObject> flights, JSONArray monthly,
                                   List<UnitedModel.Group> groups, State st, Runnable refresh) {
        table.removeAllViews();
        int tw = tableW(ctx);
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setBackgroundColor(BG2);
        for (String[] col : UnitedModel.FLIGHT_COLS) {
            TextView h = cellView(ctx, col[1].toUpperCase(), col, MUT, true);
            h.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            h.setLetterSpacing(0.04f);
            head.addView(h, new LinearLayout.LayoutParams(colW(ctx, col), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        table.addView(head, new LinearLayout.LayoutParams(tw, ViewGroup.LayoutParams.WRAP_CONTENT));
        if (groups.isEmpty()) {
            LinearLayout none = new LinearLayout(ctx);
            none.setGravity(Gravity.CENTER_VERTICAL);
            none.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 12), UiKit.dp(ctx, 10), UiKit.dp(ctx, 12));
            none.addView(text(ctx, "No flights match.  ", 13, MUT, false));
            TextView clr = pill(ctx, "Clear filters", false);
            clr.setOnClickListener(v -> { st.bid = ""; st.status = ""; st.q = ""; refresh.run(); });
            none.addView(clr);
            table.addView(none, new LinearLayout.LayoutParams(tw, ViewGroup.LayoutParams.WRAP_CONTENT));
            return;
        }
        for (UnitedModel.Group g : groups) {
            int inMonth = 0;
            for (JSONObject f : flights) if (g.bid.equals(UnitedModel.str(f.opt("bid_month")))
                    || ("Other".equals(g.bid) && UnitedModel.str(f.opt("bid_month")).trim().isEmpty())) inMonth++;
            LinearLayout div = new LinearLayout(ctx);
            div.setOrientation(LinearLayout.HORIZONTAL);
            div.setGravity(Gravity.CENTER_VERTICAL);
            div.setBackgroundColor(0xFFE6EEF2);
            div.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 6), UiKit.dp(ctx, 8), UiKit.dp(ctx, 6));
            boolean prev = UnitedModel.isPreviewGroup(monthly, g.bid);
            TextView m = text(ctx, g.bid.toUpperCase() + (prev ? "  · PREVIEW" : ""), 12, prev ? 0xFFB45309 : NAVY, true);
            div.addView(m);
            TextView sm = text(ctx, "   " + UnitedModel.groupSummary(monthly, g, inMonth), 12, MUT, false);
            sm.setSingleLine(true);
            div.addView(sm);
            table.addView(div, new LinearLayout.LayoutParams(tw, ViewGroup.LayoutParams.WRAP_CONTENT));
            for (int i = 0; i < g.rows.size(); i++) {
                JSONObject f = g.rows.get(i);
                LinearLayout row = new LinearLayout(ctx);
                row.setOrientation(LinearLayout.HORIZONTAL);
                row.setGravity(Gravity.CENTER_VERTICAL);
                row.setBackgroundColor(i % 2 == 1 ? ROW_ALT : Color.WHITE);
                for (String[] col : UnitedModel.FLIGHT_COLS) {
                    View cv;
                    if ("status".equals(col[0]) && !UnitedModel.blank(f.opt("status"))) {
                        LinearLayout bx = new LinearLayout(ctx);
                        bx.setGravity(Gravity.CENTER_VERTICAL);
                        bx.setPadding(UiKit.dp(ctx, 6), UiKit.dp(ctx, 4), UiKit.dp(ctx, 6), UiKit.dp(ctx, 4));
                        bx.addView(badge(ctx, UnitedModel.txt(f.opt("status")), UnitedModel.statusTone(f.opt("status"))));
                        cv = bx;
                    } else {
                        boolean strong = "pairing".equals(col[0]) || "total_pay".equals(col[0]);
                        cv = cellView(ctx, UnitedModel.cell(f, col[0]), col,
                                "total_pay".equals(col[0]) ? EM : "pairing".equals(col[0]) ? BLUE : INK, strong);
                    }
                    row.addView(cv, new LinearLayout.LayoutParams(colW(ctx, col), ViewGroup.LayoutParams.WRAP_CONTENT));
                }
                if (!UnitedModel.blank(f.opt("pay_summary"))) row.setContentDescription(UnitedModel.txt(f.opt("pay_summary")));
                table.addView(row, new LinearLayout.LayoutParams(tw, ViewGroup.LayoutParams.WRAP_CONTENT));
                View line = new View(ctx);
                line.setBackgroundColor(0xFFEDF2F7);
                table.addView(line, new LinearLayout.LayoutParams(tw, 1));
            }
        }
    }

    // ---- pay summary / notes / sources ------------------------------------------------

    private static View moreCard(Context ctx, JSONObject x, State st, Actions a) {
        JSONArray ps = x.optJSONArray("pay_summary");
        boolean has = (ps != null && ps.length() > 0) || !UnitedModel.blank(x.opt("notes"))
                || !UnitedModel.blank(x.opt("sources_checked")) || !UnitedModel.blank(x.opt("title"));
        if (!has) return null;
        LinearLayout c = card(ctx, 14);
        TextView sum = text(ctx, (st.moreOpen ? "▾ " : "▸ ") + "Pay summary, notes & sources", 14.5f, NAVY, true);
        sum.setClickable(true);
        sum.setOnClickListener(v -> { st.moreOpen = !st.moreOpen; a.onRerender(); });
        c.addView(sum);
        if (!st.moreOpen) return c;
        if (!UnitedModel.blank(x.opt("title")))
            c.addView(text(ctx, UnitedModel.txt(x.opt("title")), 13.5f, INK, true), UiKit.matchWrap(UiKit.dp(ctx, 8)));
        if (ps != null) for (int i = 0; i < ps.length(); i++) {
            JSONObject p = ps.optJSONObject(i);
            if (p == null) continue;
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setPadding(0, UiKit.dp(ctx, 6), 0, UiKit.dp(ctx, 6));
            row.addView(text(ctx, UnitedModel.txt(p.opt("item")), 13, INK, false),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.2f));
            TextView v = text(ctx, UnitedModel.txt(p.opt("value")), 13, NAVY, true);
            v.setGravity(Gravity.END);
            row.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            TextView s = text(ctx, UnitedModel.txt(p.opt("source")), 11.5f, MUT2, false);
            s.setGravity(Gravity.END);
            row.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(row, UiKit.matchWrap(0));
        }
        if (!UnitedModel.blank(x.opt("notes"))) {
            c.addView(text(ctx, "Notes", 13.5f, NAVY, true), UiKit.matchWrap(UiKit.dp(ctx, 10)));
            c.addView(text(ctx, UnitedModel.txt(x.opt("notes")), 13, INK, false));
        }
        if (!UnitedModel.blank(x.opt("sources_checked"))) {
            c.addView(text(ctx, "Sources checked", 13.5f, NAVY, true), UiKit.matchWrap(UiKit.dp(ctx, 10)));
            c.addView(text(ctx, UnitedModel.txt(x.opt("sources_checked")), 13, INK, false));
        }
        return c;
    }
}
