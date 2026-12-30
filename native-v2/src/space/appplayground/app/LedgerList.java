package space.appplayground.app;

import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.LayerDrawable;
import android.text.Editable;
import android.text.InputType;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.AbsoluteSizeSpan;
import android.text.style.ForegroundColorSpan;
import android.text.style.StyleSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ProgressBar;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PB-314 v2.6.8: native compact ledger list in the United "All Flights - Excel-Style
 * Line Ledger" look (web PB-314 lgTable): single-line rows with thin dividers,
 * uppercase navy column headers with sort arrows (sorting within each group), shaded
 * group header rows with count + total on the right, short one-line status pills,
 * right-aligned bold money, the last text column (notes) truncated with an ellipsis
 * and tap-to-expand rows that show every field. The table never scrolls sideways:
 * fixed columns (dates, money, pills, actions) get the width of their widest value
 * (measured with the same paint they are drawn with, so they are never clipped);
 * text columns share the rest and truncate. Columns that do not fit the screen move
 * to the expanded row (nothing is dropped). Used by Claims and Payouts (UA) and Class
 * Action Settlements. Pure logic lives in LedgerModel.
 */
public final class LedgerList {
    private LedgerList() {}

    // Web PB-314 ledger palette (.rp .lg-*; United Day / Light)
    static final int HEAD_BG = 0xFFEEF4FB;
    static final int HEAD_LINE = 0xFFCBD5E1;
    static final int ARROW = 0xFF94A3B8;
    static final int GRP_BG = 0xFFE0ECF8;
    static final int GRP_LINE = 0xFFBFD4EA;
    static final int ROW_ALT = 0xFFF8FAFC;
    static final int OPEN_BG = 0xFFE0F2FE;
    static final int EXP_BG = 0xFFF8FBFF;
    static final int DIV = 0xFFEDF2F7;
    static final int SOON_EDGE = 0xFFF59E0B;
    static final int SOON_FG = 0xFFB45309;
    static final int CELL_FG = 0xFF1E293B;
    static final int NOTE_FG = 0xFF334155;
    static final int BTN_ARCHIVE = ReportKit.BLUE;
    static final int BTN_RESTORE = 0xFF047857;
    static final int BTN_DELETE = 0xFFB91C1C;

    static final float CELL_SP = 12.5f;
    static final float HEAD_SP = 10.5f;
    static final float PILL_SP = 11f;
    /** PB-314b: wrapped full-status pills and wrapped claim types / case names. */
    static final float PILL_WRAP_SP = 11f;
    static final float TYPE_SP = 12f;
    static final float NOTE_SP = 11.5f;

    // ---- configuration ------------------------------------------------------------------

    public interface Cell { View build(int i, JSONObject r); }
    public interface Text { String of(int i, JSONObject r); }
    public interface RowView { View build(int i, JSONObject r); }
    public interface Wrap { View wrap(int i, JSONObject r, View rowWithDetail); }
    public interface Flag { boolean on(int i, JSONObject r); }
    public interface GroupInfo { String of(List<JSONObject> rows); }

    /** One column. Either flexible (weight > 0) or fixed (measured from {@link #measure}). */
    public static final class Col {
        final String key, title;
        boolean num, date;
        float weight;
        Text measure;
        boolean measureBold, measurePill;
        float measureSp = CELL_SP;
        int maxDp = 140;
        /** Flexible columns: the narrowest useful width (dp); below it the column moves to the expanded row (if droppable). */
        int minDp = 44;
        /** 0 = always shown; higher numbers are moved to the expanded row first when there is no room. */
        int drop;
        Cell cell;
        LedgerModel.SortKey sort;
        /** PB-314b: a second sortable header part for a stacked cell (e.g. "TYPE ↕ · STATUS ↕"). */
        String subKey, subTitle;
        boolean subNum;
        LedgerModel.SortKey subSort;

        public Col(String key, String title) { this.key = key; this.title = title; }
        public Col flex(float w) { weight = w; return this; }
        public Col fixed(Text t, boolean bold, int maxDp) { measure = t; measureBold = bold; this.maxDp = maxDp; return this; }
        public Col pill(Text t, int maxDp) { measure = t; measurePill = true; this.maxDp = maxDp; return this; }
        public Col num() { num = true; return this; }
        public Col date() { date = true; return this; }
        public Col drop(int p) { drop = p; return this; }
        public Col cell(Cell c) { cell = c; return this; }
        public Col sort(LedgerModel.SortKey s) { sort = s; return this; }
        public Col min(int dpv) { minDp = dpv; return this; }
        /** Second header part (own sort) for a stacked cell. */
        public Col sub(String key, String title, LedgerModel.SortKey s) { subKey = key; subTitle = title; subSort = s; return this; }
    }

    private static void cellDividers(LinearLayout row) {
        android.graphics.drawable.GradientDrawable rule = new android.graphics.drawable.GradientDrawable();
        rule.setColor(0xFFD5DEE7);
        rule.setSize(1, 1);
        row.setDividerDrawable(rule);
        row.setShowDividers(LinearLayout.SHOW_DIVIDER_MIDDLE | LinearLayout.SHOW_DIVIDER_END);
    }

    public static final class Cfg {
        public boolean cellGrid;
        public String id, name, placeholder, hint, unit;
        public final List<Col> cols = new ArrayList<>();
        /** Search / filter / sort state (survives re-renders of the same report). */
        public ReportDesign.Query q;
        /** Expanded row keys (survives re-renders). */
        public Set<String> open;
        public String openPrefix = "";
        public Text key;
        /** Group of each row (index into rows), or null for no groups. */
        public List<LedgerModel.GroupKey> groups;
        public String groupCol;
        public GroupInfo groupInfo;
        /** Status field for the filter pills (full value), or null. */
        public String filterKey;
        public RowView detail, action, after;
        public int actionDp;
        public Text actionTitle;
        public Wrap wrap;
        public Flag soon;
        /** Full status shown on long-press (tooltip). */
        public Text tooltip;
        /** PB-393: optional {row bg, 4dp left edge} per row (null = the default zebra rows). */
        public Tint tint;
        /** PB-393: optional filter-pill tone for a status (null = ReportDesign.tone). */
        public java.util.function.UnaryOperator<String> tone;
    }

    public interface Tint { int[] of(int i, JSONObject r); }

    // ---- geometry -------------------------------------------------------------------------

    /** Approximate width of the list (dp): screen minus nav rail, page padding and card padding. */
    public static int availDp(Context ctx, boolean wide) {
        Configuration c = ctx.getResources().getConfiguration();
        int w = c.screenWidthDp > 0 ? c.screenWidthDp : (wide ? 900 : 400);
        return Math.max(240, w - (wide ? 80 : 0) - 2 * (wide ? 16 : 12) - 32 - 2);
    }

    static int dp(Context ctx, float v) { return UiKit.dp(ctx, v); }

    static float sp(Context ctx, float v) {
        return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, ctx.getResources().getDisplayMetrics());
    }

    static Typeface bold() { return Typeface.create("sans-serif-medium", Typeface.BOLD); }

    static float textW(Context ctx, String s, float spv, boolean b, float letter) {
        TextPaint p = new TextPaint(TextPaint.ANTI_ALIAS_FLAG);
        p.setTextSize(sp(ctx, spv));
        p.setTypeface(b ? bold() : Typeface.DEFAULT);
        p.setLetterSpacing(letter);
        return p.measureText(s == null ? "" : s);
    }

    static int cellPad(Context ctx, boolean wide) { return dp(ctx, wide ? 8 : 6); }

    static int pillPad(Context ctx, boolean wide) { return dp(ctx, wide ? 8 : 6); }

    // ---- small views ------------------------------------------------------------------------

    static TextView text(Context ctx, String s, float spv, int color, boolean b) {
        TextView t = new TextView(ctx);
        t.setText(s == null ? "" : s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, spv);
        t.setTextColor(color);
        if (b) t.setTypeface(bold());
        t.setIncludeFontPadding(true);
        return t;
    }

    /** Single-line cell text (ellipsis at the end). */
    public static TextView cellText(Context ctx, String s, int color, boolean b, boolean right) {
        TextView t = text(ctx, s, CELL_SP, ReportDesign.DASH.equals(s) ? 0xFF94A3B8 : color, b);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setGravity(Gravity.CENTER_VERTICAL | (right ? Gravity.END : Gravity.START));
        return t;
    }

    /**
     * PB-314b: multi-line cell text. {@code maxLines} 0 = no limit (the text is never
     * cut); otherwise it ends with an ellipsis after that many lines (notes preview).
     */
    public static TextView wrapText(Context ctx, String s, float spv, int color, boolean b, int maxLines) {
        TextView t = text(ctx, s, spv, ReportDesign.DASH.equals(s) ? 0xFF94A3B8 : color, b);
        t.setSingleLine(false);
        if (maxLines > 0) {
            t.setMaxLines(maxLines);
            t.setEllipsize(TextUtils.TruncateAt.END);
        }
        t.setLineSpacing(0, 1.05f);
        t.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        return t;
    }

    /** Right-aligned bold navy money cell. */
    public static TextView moneyCell(Context ctx, String s) { return cellText(ctx, s, ReportKit.NAVY, true, true); }

    /** Short one-line status pill (tone of the full status). */
    public static View pillCell(Context ctx, String label, String full, boolean wide) {
        return pillCell(ctx, label, full, wide, false);
    }

    /**
     * Status pill. With {@code wrap} the label wraps onto as many lines as it needs
     * (PB-314b: the full status is shown, never cut or clipped).
     */
    public static View pillCell(Context ctx, String label, String full, boolean wide, boolean wrap) {
        if (label == null || label.isEmpty()) return cellText(ctx, ReportDesign.DASH, ReportKit.INK, false, false);
        int[] c = ReportKit.badgeColors(ReportDesign.tone(full));
        TextView tv = text(ctx, label, wrap ? PILL_WRAP_SP : PILL_SP, c[1], true);
        if (wrap) {
            tv.setSingleLine(false);
            tv.setLineSpacing(0, 1.05f);
        } else {
            tv.setSingleLine(true);
            tv.setEllipsize(TextUtils.TruncateAt.END);
        }
        tv.setBackground(UiKit.roundRect(c[0], c[2], dp(ctx, 1), dp(ctx, 10)));
        tv.setPadding(pillPad(ctx, wide), dp(ctx, 2), pillPad(ctx, wide), dp(ctx, 2));
        tv.setContentDescription("Status: " + full);
        LinearLayout box = new LinearLayout(ctx);
        box.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        box.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.setContentDescription(full);
        return box;
    }

    /** Full status badge for the expanded row (wraps, never cut). */
    public static View fullBadge(Context ctx, String full) {
        if (full == null || full.trim().isEmpty()) return dd(ctx, ReportDesign.DASH);
        int[] c = ReportKit.badgeColors(ReportDesign.tone(full));
        TextView tv = text(ctx, full.trim(), 12, c[1], true);
        tv.setBackground(UiKit.roundRect(c[0], c[2], dp(ctx, 1), dp(ctx, 10)));
        tv.setPadding(dp(ctx, 9), dp(ctx, 3), dp(ctx, 9), dp(ctx, 3));
        LinearLayout box = new LinearLayout(ctx);
        box.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return box;
    }

    /** Value text in the expanded row (wraps). */
    public static TextView dd(Context ctx, String s) {
        TextView t = text(ctx, s, 13, ReportKit.INK, false);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        return t;
    }

    /** One label / value pair of the expanded row. */
    public static final class Item {
        final String label;
        final View value;
        final boolean span;
        public Item(String label, View value, boolean span) { this.label = label; this.value = value; this.span = span; }
    }

    /** Expanded-row field grid (web .lg-dl: auto-fill columns of ~150dp; span items full width). */
    public static View dl(Context ctx, List<Item> items, boolean wide) {
        int cols = Math.max(1, Math.min(4, availDp(ctx, wide) / 150));
        LinearLayout box = ReportKit.vbox(ctx);
        LinearLayout row = null;
        int inRow = 0;
        boolean firstRow = true;
        for (Item it : items) {
            LinearLayout cell = ReportKit.vbox(ctx);
            TextView l = text(ctx, it.label.toUpperCase(java.util.Locale.US), 10.5f, ReportKit.MUT2, true);
            l.setLetterSpacing(0.06f);
            cell.addView(l);
            LinearLayout.LayoutParams vlp = UiKit.matchWrap(0);
            vlp.topMargin = dp(ctx, 1);
            cell.addView(it.value, vlp);
            if (it.span || cols == 1) {
                if (row != null) { pad(ctx, row, cols - inRow); row = null; inRow = 0; }
                box.addView(cell, UiKit.matchWrap(firstRow ? 0 : dp(ctx, 8)));
                firstRow = false;
                continue;
            }
            if (row == null) {
                row = ReportKit.hbox(ctx);
                row.setGravity(Gravity.TOP);
                row.setBaselineAligned(false);
                box.addView(row, UiKit.matchWrap(firstRow ? 0 : dp(ctx, 8)));
                firstRow = false;
            }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            if (inRow > 0) lp.leftMargin = dp(ctx, 14);
            row.addView(cell, lp);
            if (++inRow == cols) { row = null; inRow = 0; }
        }
        if (row != null) pad(ctx, row, cols - inRow);
        return box;
    }

    private static void pad(Context ctx, LinearLayout row, int n) {
        for (int i = 0; i < n; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
            lp.leftMargin = dp(ctx, 14);
            row.addView(new View(ctx), lp);
        }
    }

    /** "NOTES" block of the expanded row. */
    public static View noteBlock(Context ctx, String notes) {
        LinearLayout b = ReportKit.vbox(ctx);
        TextView l = text(ctx, "NOTES", 10.5f, ReportKit.MUT2, true);
        l.setLetterSpacing(0.06f);
        b.addView(l);
        TextView p = text(ctx, notes, 13, NOTE_FG, false);
        p.setLineSpacing(dp(ctx, 2), 1f);
        p.setTextIsSelectable(false);
        b.addView(p, UiKit.matchWrap(dp(ctx, 2)));
        return b;
    }

    /**
     * Compact row action button (web .lg-btn): 34dp pill with an icon, plus the text
     * when {@code withText}. While busy the icon becomes a small spinner.
     */
    public static View actionButton(Context ctx, int iconRes, int color, String label, String description,
                                    boolean withText, boolean busy, boolean enabled, View.OnClickListener click) {
        LinearLayout b = ReportKit.hbox(ctx);
        b.setGravity(Gravity.CENTER);
        b.setBackground(UiKit.rippleCard(ctx, Color.WHITE, HEAD_LINE, 17));
        b.setMinimumWidth(dp(ctx, 34));
        b.setMinimumHeight(dp(ctx, 34));
        int ph = withText ? dp(ctx, 9) : 0;
        b.setPadding(ph, 0, ph, 0);
        if (busy) {
            ProgressBar pb = new ProgressBar(ctx, null, android.R.attr.progressBarStyleSmall);
            pb.setIndeterminate(true);
            if (pb.getIndeterminateDrawable() != null) pb.getIndeterminateDrawable().mutate().setTint(color);
            b.addView(pb, new LinearLayout.LayoutParams(dp(ctx, 16), dp(ctx, 16)));
        } else {
            ImageView iv = new ImageView(ctx);
            Drawable d = ctx.getResources().getDrawable(iconRes, null).mutate();
            d.setTint(color);
            iv.setImageDrawable(d);
            b.addView(iv, new LinearLayout.LayoutParams(dp(ctx, 16), dp(ctx, 16)));
        }
        if (withText) {
            TextView t = text(ctx, label, 12, color, true);
            t.setSingleLine(true);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(ctx, 4);
            b.addView(t, lp);
        }
        b.setClickable(true);
        b.setFocusable(true);
        b.setEnabled(enabled);
        if (!enabled && !busy) b.setAlpha(0.55f);
        b.setContentDescription(description);
        b.setTooltipText(description);
        if (click != null) b.setOnClickListener(click);
        return b;
    }

    /** Background with an optional coloured 3dp left edge (open row / soon deadline). */
    static Drawable edgeBg(Context ctx, int bg, int edge) { return edgeBg(ctx, bg, edge, 3); }

    static Drawable edgeBg(Context ctx, int bg, int edge, int edgeDp) {
        if (edge == 0) return new ColorDrawable(bg);
        GradientDrawable e = new GradientDrawable();
        e.setColor(edge);
        LayerDrawable ld = new LayerDrawable(new Drawable[]{new ColorDrawable(bg), e});
        ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        ld.setLayerWidth(1, dp(ctx, edgeDp));
        return ld;
    }

    static View line(Context ctx, int color) {
        View v = new View(ctx);
        v.setBackgroundColor(color);
        return v;
    }

    // ---- the list -----------------------------------------------------------------------------

    /** Visible columns for this screen, with their pixel widths (0 = flexible). */
    static final class Layout {
        final List<Col> cols = new ArrayList<>();
        final List<Integer> px = new ArrayList<>();
        int actionPx;
    }

    static Layout layout(Context ctx, List<JSONObject> rows, Cfg cfg, boolean wide) {
        Layout L = new Layout();
        int avail = dp(ctx, availDp(ctx, wide));
        int pad2 = 2 * cellPad(ctx, wide);
        L.actionPx = cfg.action != null ? dp(ctx, cfg.actionDp) : 0;
        List<Col> cand = new ArrayList<>(cfg.cols);
        List<Integer> w = new ArrayList<>();
        for (Col c : cand) {
            if (c.weight > 0 || c.measure == null) { w.add(0); continue; }
            float hw = textW(ctx, c.title.toUpperCase(java.util.Locale.US) + " \u2195", HEAD_SP, true, 0.04f);
            float mx = hw;
            for (int i = 0; i < rows.size(); i++) {
                String s = c.measure.of(i, rows.get(i));
                float tw = c.measurePill
                        ? textW(ctx, s, PILL_SP, true, 0) + 2 * pillPad(ctx, wide) + dp(ctx, 2)
                        : textW(ctx, s, c.measureSp, c.measureBold, 0);
                if (tw > mx) mx = tw;
            }
            int px = (int) Math.ceil(mx) + pad2 + dp(ctx, 2);
            w.add(Math.min(px, dp(ctx, c.maxDp)));
        }
        // Move the lowest-priority columns to the expanded row until everything fits
        // (each flexible column keeps at least its minimum width; LedgerModel.fit).
        int n = cand.size();
        int[] fx = new int[n], mn = new int[n], dr = new int[n];
        float[] wt = new float[n];
        for (int i = 0; i < n; i++) {
            Col c = cand.get(i);
            wt[i] = c.weight > 0 ? c.weight : 0;
            fx[i] = c.weight > 0 ? 0 : w.get(i);
            mn[i] = dp(ctx, c.minDp);
            dr[i] = c.drop;
            if (c.weight <= 0 && c.measure == null) { wt[i] = 1f; }
        }
        boolean[] keep = LedgerModel.fit(avail - L.actionPx, fx, wt, mn, dr);
        for (int i = 0; i < n; i++) {
            if (!keep[i]) continue;
            L.cols.add(cand.get(i));
            L.px.add(w.get(i));
        }
        return L;
    }

    static LinearLayout.LayoutParams lp(Layout L, int i) {
        int px = L.px.get(i);
        Col c = L.cols.get(i);
        if (px > 0) return new LinearLayout.LayoutParams(px, ViewGroup.LayoutParams.MATCH_PARENT);
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, c.weight > 0 ? c.weight : 1f);
    }

    public static View build(final Context ctx, final List<JSONObject> rows, final Cfg cfg, final boolean wide) {
        final LinearLayout wrap = ReportKit.vbox(ctx);
        final ReportDesign.Query q = cfg.q != null ? cfg.q : new ReportDesign.Query();
        final Layout L = layout(ctx, rows, cfg, wide);

        // Search + count
        LinearLayout tools = ReportKit.hbox(ctx);
        final EditText s = UiKit.input(ctx, cfg.placeholder != null ? cfg.placeholder : "Search…");
        s.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.PILL_LINE, dp(ctx, 1.5f), dp(ctx, 12)));
        s.setTextColor(ReportKit.INK);
        s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        s.setText(q.q);
        s.setSingleLine(true);
        s.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
        s.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        s.setContentDescription("Search " + (cfg.name == null ? "list" : cfg.name));
        tools.addView(s, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        final TextView count = text(ctx, "", wide ? 12 : 11, ReportKit.MUT2, false);
        count.setSingleLine(true);
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        LinearLayout.LayoutParams clp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        clp.leftMargin = dp(ctx, 10);
        tools.addView(count, clp);
        wrap.addView(tools, UiKit.matchWrap(0));

        // Status filter pills: one line (web .lg-pills scrolls sideways; the table never does)
        final LinearLayout pills = ReportKit.hbox(ctx);
        if (cfg.filterKey != null) {
            HorizontalScrollView ps = new HorizontalScrollView(ctx);
            ps.setHorizontalScrollBarEnabled(false);
            ps.setOverScrollMode(View.OVER_SCROLL_NEVER);
            ps.addView(pills);
            wrap.addView(ps, UiKit.matchWrap(dp(ctx, 8)));
        }

        // Table: rounded box, header + body
        final LinearLayout table = ReportKit.vbox(ctx);
        table.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.LINE, dp(ctx, 1), dp(ctx, 12)));
        table.setClipToOutline(true);
        int bpx = dp(ctx, 1);
        table.setPadding(bpx, bpx, bpx, bpx);
        final LinearLayout head = ReportKit.hbox(ctx);
        final LinearLayout body = ReportKit.vbox(ctx);
        table.addView(head, UiKit.matchWrap(0));
        table.addView(line(ctx, HEAD_LINE), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        table.addView(body, UiKit.matchWrap(0));
        wrap.addView(table, UiKit.matchWrap(dp(ctx, 8)));

        String hint = cfg.hint != null ? cfg.hint : "Tap a row for all details · tap a column header to sort within each group";
        wrap.addView(text(ctx, hint, 11.5f, ReportKit.MUT2, false), UiKit.matchWrap(dp(ctx, 6)));

        final Runnable[] refresh = new Runnable[1];
        final Runnable[] clear = new Runnable[1];
        clear[0] = () -> {
            q.q = "";
            q.filter = "";
            s.setText("");
            refresh[0].run();
        };
        refresh[0] = () -> {
            buildPills(ctx, pills, rows, cfg, q, refresh[0]);
            buildHead(ctx, head, L, q, cfg, wide, refresh[0]);
            buildBody(ctx, body, count, rows, L, cfg, q, wide, refresh[0], clear[0]);
        };
        s.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) {}
            @Override public void onTextChanged(CharSequence a, int b, int c, int d) {}
            @Override public void afterTextChanged(Editable e) {
                String v = e.toString();
                if (v.length() > 100) v = v.substring(0, 100);
                if (v.equals(q.q)) return;
                q.q = v;
                refresh[0].run();
            }
        });
        refresh[0].run();
        return wrap;
    }

    private static String fv(JSONObject r, Cfg cfg) {
        if (cfg.filterKey == null) return "";
        Object v = r.opt(cfg.filterKey);
        return ReportDesign.blank(v) ? "" : String.valueOf(v).trim();
    }

    private static void buildPills(Context ctx, LinearLayout host, List<JSONObject> rows, Cfg cfg,
                                   ReportDesign.Query q, Runnable refresh) {
        host.removeAllViews();
        if (cfg.filterKey == null) return;
        Map<String, Integer> counts = LedgerModel.statusCounts(rows, cfg.filterKey);
        if (counts.isEmpty()) return;
        Map<String, String> labels = LedgerModel.filterLabels(new ArrayList<>(counts.keySet()));
        host.addView(filterPill(ctx, "All", rows.size(), q.filter.isEmpty(), "", "All", () -> { q.filter = ""; refresh.run(); }));
        for (Map.Entry<String, Integer> e : counts.entrySet()) {
            final String f = e.getKey();
            View p = filterPill(ctx, labels.get(f), e.getValue(), f.equals(q.filter), cfg.tone != null ? cfg.tone.apply(f) : ReportDesign.tone(f), f,
                    () -> { q.filter = f.equals(q.filter) ? "" : f; refresh.run(); });
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = dp(ctx, 6);
            host.addView(p, lp);
        }
    }

    private static View filterPill(Context ctx, String label, int n, boolean on, String tone, String full, Runnable click) {
        int fg = on ? Color.WHITE : "good".equals(tone) ? 0xFF047857 : "warn".equals(tone) ? 0xFFB45309
                : "bad".equals(tone) ? 0xFFB91C1C : "sky".equals(tone) ? 0xFF0369A1 : ReportKit.MUT;
        SpannableStringBuilder sb = new SpannableStringBuilder(label);
        int st = sb.length();
        sb.append("  ").append(Models.fmtNum(n, 0));
        sb.setSpan(new ForegroundColorSpan(on ? 0xFFE0F2FE : ReportKit.MUT2), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView t = text(ctx, "", 12, fg, true);
        t.setText(sb);
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        t.setMaxWidth(dp(ctx, 210));
        t.setBackground(UiKit.rippleCard(ctx, on ? ReportKit.BLUE : Color.WHITE, on ? ReportKit.BLUE : HEAD_LINE, 14));
        t.setPadding(dp(ctx, 11), dp(ctx, 5), dp(ctx, 11), dp(ctx, 5));
        t.setClickable(true);
        t.setFocusable(true);
        t.setContentDescription("Filter " + full + ", " + n + (on ? ", selected" : ""));
        t.setTooltipText(full);
        t.setOnClickListener(v -> click.run());
        return t;
    }

    private static void buildHead(Context ctx, LinearLayout head, Layout L, ReportDesign.Query q, Cfg cfg, boolean wide,
                                  Runnable refresh) {
        head.removeAllViews();
        head.setBackgroundColor(HEAD_BG);
        if (cfg.cellGrid) cellDividers(head);
        for (int i = 0; i < L.cols.size(); i++) {
            final Col c = L.cols.get(i);
            if (c.subKey != null) {
                LinearLayout hh = ReportKit.hbox(ctx);
                hh.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
                hh.addView(headCell(ctx, c.key, c.title, c.num, c.date, c.sort, q, wide, refresh),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
                TextView dot = text(ctx, "\u00B7", HEAD_SP, ARROW, true);
                dot.setGravity(Gravity.CENTER_VERTICAL);
                hh.addView(dot, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
                hh.addView(headCell(ctx, c.subKey, c.subTitle, c.subNum, false, c.subSort, q, wide, refresh),
                        new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.MATCH_PARENT));
                head.addView(hh, lp(L, i));
                continue;
            }
            boolean on = c.key.equals(q.sortCol);
            String arrow = on ? (q.dir > 0 ? "\u25B2" : "\u25BC") : "\u2195";
            SpannableStringBuilder sb = new SpannableStringBuilder(c.title.toUpperCase(java.util.Locale.US));
            int st = sb.length();
            sb.append(" ").append(arrow);
            sb.setSpan(new ForegroundColorSpan(on ? ReportKit.BLUE : ARROW), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            TextView h = text(ctx, "", HEAD_SP, ReportKit.NAVY, true);
            h.setText(sb);
            h.setLetterSpacing(0.04f);
            h.setSingleLine(true);
            h.setEllipsize(TextUtils.TruncateAt.END);
            h.setGravity(Gravity.CENTER_VERTICAL | (c.num ? Gravity.END : Gravity.START));
            int p = cellPad(ctx, wide);
            h.setPadding(p, dp(ctx, 8), p, dp(ctx, 8));
            if (c.sort != null) {
                h.setClickable(true);
                h.setFocusable(true);
                h.setBackground(UiKit.rippleCard(ctx, Color.TRANSPARENT, Color.TRANSPARENT, 0));
                h.setContentDescription("Sort by " + c.title + (on ? (q.dir > 0 ? ", ascending" : ", descending") : ""));
                h.setOnClickListener(v -> {
                    if (c.key.equals(q.sortCol)) q.dir = -q.dir;
                    else {
                        q.sortCol = c.key;
                        q.dir = c.num || c.date ? -1 : 1;
                    }
                    refresh.run();
                });
            }
            head.addView(h, lp(L, i));
        }
        if (L.actionPx > 0) {
            View a = new View(ctx);
            a.setContentDescription(cfg.name == null ? "Actions" : "Actions");
            head.addView(a, new LinearLayout.LayoutParams(L.actionPx, 1));
        }
    }

    /** One sortable header label (used for the two parts of a stacked column). */
    private static TextView headCell(Context ctx, final String key, final String title, final boolean num, final boolean date,
                                     LedgerModel.SortKey sort, final ReportDesign.Query q, boolean wide, final Runnable refresh) {
        boolean on = key.equals(q.sortCol);
        String arrow = on ? (q.dir > 0 ? "\u25B2" : "\u25BC") : "\u2195";
        SpannableStringBuilder sb = new SpannableStringBuilder(title.toUpperCase(java.util.Locale.US));
        int st = sb.length();
        sb.append(" ").append(arrow);
        sb.setSpan(new ForegroundColorSpan(on ? ReportKit.BLUE : ARROW), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        TextView h = text(ctx, "", HEAD_SP, ReportKit.NAVY, true);
        h.setText(sb);
        h.setLetterSpacing(0.04f);
        h.setSingleLine(true);
        h.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        int p = cellPad(ctx, wide);
        h.setPadding(p, dp(ctx, 8), p, dp(ctx, 8));
        if (sort != null) {
            h.setClickable(true);
            h.setFocusable(true);
            h.setBackground(UiKit.rippleCard(ctx, Color.TRANSPARENT, Color.TRANSPARENT, 0));
            h.setContentDescription("Sort by " + title + (on ? (q.dir > 0 ? ", ascending" : ", descending") : ""));
            h.setOnClickListener(v -> {
                if (key.equals(q.sortCol)) q.dir = -q.dir;
                else {
                    q.sortCol = key;
                    q.dir = num || date ? -1 : 1;
                }
                refresh.run();
            });
        }
        return h;
    }

    private static void buildBody(final Context ctx, final LinearLayout body, TextView count, final List<JSONObject> rows,
                                  final Layout L, final Cfg cfg, final ReportDesign.Query q, final boolean wide,
                                  final Runnable refresh, final Runnable clear) {
        body.removeAllViews();
        // Filter (full status value) + search
        if (!q.filter.isEmpty()) {
            boolean seen = false;
            for (JSONObject r : rows) if (fv(r, cfg).equals(q.filter)) { seen = true; break; }
            if (!seen) q.filter = "";
        }
        String qq = q.q == null ? "" : q.q.trim();
        List<Integer> idx = new ArrayList<>();
        for (int i = 0; i < rows.size(); i++) {
            JSONObject r = rows.get(i);
            if (!q.filter.isEmpty() && !fv(r, cfg).equals(q.filter)) continue;
            if (!qq.isEmpty() && !Models.matchesSearch(qq, r)) continue;
            idx.add(i);
        }
        // Sort (within groups)
        LedgerModel.SortKey sk = null;
        for (Col c : cfg.cols) {
            if (c.key.equals(q.sortCol) && c.sort != null) sk = c.sort;
            else if (c.subKey != null && c.subKey.equals(q.sortCol) && c.subSort != null) sk = c.subSort;
        }
        if (sk != null) idx = LedgerModel.sort(rows, idx, sk, q.dir);
        List<LedgerModel.Group> groups;
        if (cfg.groups != null) {
            boolean rev = cfg.groupCol != null && cfg.groupCol.equals(q.sortCol) && q.dir > 0;
            groups = LedgerModel.group(idx, cfg.groups, rev);
        } else {
            groups = LedgerModel.group(idx, allSame(rows.size()), false);
        }
        boolean filtered = !qq.isEmpty() || !q.filter.isEmpty();
        count.setText(LedgerModel.countLine(idx.size(), rows.size(), filtered, cfg.groups != null ? groups.size() : 0)
                .replaceAll(" \u00B7 0 groups$", ""));

        if (idx.isEmpty()) {
            LinearLayout none = ReportKit.hbox(ctx);
            none.setGravity(Gravity.CENTER);
            none.setPadding(dp(ctx, 10), dp(ctx, 16), dp(ctx, 10), dp(ctx, 16));
            none.addView(text(ctx, "No rows match.  ", 13, ReportKit.MUT, false));
            TextView clr = text(ctx, "Clear search & filters", 13, ReportKit.BLUE, true);
            clr.setPaintFlags(clr.getPaintFlags() | android.graphics.Paint.UNDERLINE_TEXT_FLAG);
            clr.setClickable(true);
            clr.setFocusable(true);
            clr.setPadding(0, dp(ctx, 6), 0, dp(ctx, 6));
            clr.setOnClickListener(v -> clear.run());
            none.addView(clr);
            body.addView(none, UiKit.matchWrap(0));
            return;
        }

        for (LedgerModel.Group g : groups) {
            if (cfg.groups != null) {
                List<JSONObject> gr = new ArrayList<>();
                for (int i : g.rows) gr.add(rows.get(i));
                body.addView(groupRow(ctx, g.g.label, cfg.groupInfo != null ? cfg.groupInfo.of(gr) : Models.fmtNum(gr.size(), 0), wide),
                        UiKit.matchWrap(0));
            }
            for (int k = 0; k < g.rows.size(); k++) {
                final int i = g.rows.get(k);
                final JSONObject r = rows.get(i);
                final String key = cfg.openPrefix + (cfg.key != null ? cfg.key.of(i, r) : String.valueOf(i));
                final boolean open = cfg.open != null && cfg.open.contains(key);
                boolean soon = cfg.soon != null && cfg.soon.on(i, r);
                LinearLayout row = ReportKit.hbox(ctx);
                row.setBaselineAligned(false);
                int bg = open ? OPEN_BG : k % 2 == 1 ? ROW_ALT : Color.WHITE;
                final int[] tint = cfg.tint != null ? cfg.tint.of(i, r) : null;
                if (cfg.cellGrid) cellDividers(row);
                row.setBackground(tint != null ? edgeBg(ctx, tint[0], tint[1], 4)
                        : edgeBg(ctx, bg, open ? ReportKit.BLUE : soon ? SOON_EDGE : 0));
                row.setMinimumHeight(dp(ctx, 34));
                StringBuilder desc = new StringBuilder();
                for (int c = 0; c < L.cols.size(); c++) {
                    Col col = L.cols.get(c);
                    View cv = col.cell != null ? col.cell.build(i, r) : cellText(ctx, ReportDesign.text(r.opt(col.key)).isEmpty()
                            ? ReportDesign.DASH : ReportDesign.text(r.opt(col.key)), CELL_FG, false, col.num);
                    int p = cellPad(ctx, wide);
                    cv.setPadding(p, dp(ctx, 7), p, dp(ctx, 7));
                    row.addView(cv, lp(L, c));
                    CharSequence cd = cv.getContentDescription();
                    String t = cd != null ? cd.toString() : cv instanceof TextView ? ((TextView) cv).getText().toString() : "";
                    if (!t.isEmpty() && !ReportDesign.DASH.equals(t)) desc.append(col.title).append(": ").append(t).append(". ");
                }
                if (L.actionPx > 0) {
                    LinearLayout ac = ReportKit.hbox(ctx);
                    ac.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
                    ac.setPadding(dp(ctx, 3), dp(ctx, 3), dp(ctx, wide ? 6 : 4), dp(ctx, 3));
                    View a = cfg.action.build(i, r);
                    if (a != null) ac.addView(a);
                    row.addView(ac, new LinearLayout.LayoutParams(L.actionPx, ViewGroup.LayoutParams.MATCH_PARENT));
                }
                row.setClickable(true);
                row.setFocusable(true);
                row.setForeground(UiKit.rippleCard(ctx, Color.TRANSPARENT, Color.TRANSPARENT, 0));
                row.setContentDescription(desc + (open ? "Expanded. Double tap to collapse." : "Collapsed. Double tap for all details."));
                if (cfg.tooltip != null) {
                    String tt = cfg.tooltip.of(i, r);
                    if (tt != null && !tt.isEmpty()) row.setTooltipText(tt);
                }
                row.setOnClickListener(v -> {
                    if (cfg.open == null) return;
                    if (!cfg.open.remove(key)) cfg.open.add(key);
                    refresh.run();
                });

                LinearLayout unit = ReportKit.vbox(ctx);
                unit.addView(row, UiKit.matchWrap(0));
                if (open && cfg.detail != null) {
                    LinearLayout ex = ReportKit.vbox(ctx);
                    ex.setBackground(tint != null ? edgeBg(ctx, tint[0], tint[1], 4) : edgeBg(ctx, EXP_BG, ReportKit.BLUE));
                    ex.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 12));
                    ex.addView(cfg.detail.build(i, r), UiKit.matchWrap(0));
                    unit.addView(line(ctx, DIV), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                    unit.addView(ex, UiKit.matchWrap(0));
                    unit.addView(line(ctx, HEAD_LINE), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                }
                View placed = cfg.wrap != null ? cfg.wrap.wrap(i, r, unit) : unit;
                body.addView(placed, UiKit.matchWrap(0));
                if (cfg.after != null) {
                    View af = cfg.after.build(i, r);
                    if (cfg.cellGrid && af != null) body.addView(line(ctx, HEAD_LINE), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
                    if (af != null) body.addView(af, UiKit.matchWrap(0));
                }
                body.addView(line(ctx, cfg.cellGrid ? HEAD_LINE : DIV), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            }
        }
    }

    private static List<LedgerModel.GroupKey> allSame(int n) {
        List<LedgerModel.GroupKey> out = new ArrayList<>();
        LedgerModel.GroupKey g = new LedgerModel.GroupKey("", "", "0", false);
        for (int i = 0; i < n; i++) out.add(g);
        return out;
    }

    /** Shaded group header row: label left, count + total right (web .lg-grp). */
    static View groupRow(Context ctx, String label, String info, boolean wide) {
        LinearLayout box = ReportKit.vbox(ctx);
        box.setBackgroundColor(GRP_BG);
        box.addView(line(ctx, GRP_LINE), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        float spv = wide ? 12 : 11.5f;
        int avail = dp(ctx, availDp(ctx, wide)) - dp(ctx, 2 * (wide ? 10 : 8) + 10);
        boolean stack = textW(ctx, label, spv, true, 0.02f) + textW(ctx, info, spv, true, 0.02f) > avail;
        LinearLayout r = stack ? ReportKit.vbox(ctx) : ReportKit.hbox(ctx);
        r.setPadding(dp(ctx, wide ? 10 : 8), dp(ctx, 7), dp(ctx, wide ? 10 : 8), dp(ctx, 7));
        TextView l = text(ctx, label, spv, ReportKit.BLUE, true);
        l.setLetterSpacing(0.02f);
        l.setSingleLine(true);
        l.setEllipsize(TextUtils.TruncateAt.END);
        TextView n = text(ctx, info, spv, ReportKit.BLUE, true);
        n.setLetterSpacing(0.02f);
        n.setSingleLine(true);
        n.setEllipsize(TextUtils.TruncateAt.END);
        if (stack) {
            r.addView(l, UiKit.matchWrap(0));
            n.setGravity(Gravity.END);
            r.addView(n, UiKit.matchWrap(dp(ctx, 1)));
        } else {
            r.addView(l, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            nlp.leftMargin = dp(ctx, 10);
            r.addView(n, nlp);
        }
        box.addView(r, UiKit.matchWrap(0));
        box.addView(line(ctx, GRP_LINE), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
        box.setContentDescription(label + ", " + info);
        box.setFocusable(true);
        return box;
    }

    /** "Name  claimant  section" case cell: bold navy name, small muted extras, one line. */
    public static TextView caseCell(Context ctx, String name, String who, String section) {
        SpannableStringBuilder sb = new SpannableStringBuilder(name);
        sb.setSpan(new StyleSpan(Typeface.BOLD), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new ForegroundColorSpan(ReportKit.NAVY), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        for (String x : new String[]{who, section}) {
            if (x == null || x.trim().isEmpty()) continue;
            int st = sb.length();
            sb.append("  ").append(x.trim());
            sb.setSpan(new ForegroundColorSpan(ReportKit.MUT2), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new AbsoluteSizeSpan(11, true), st, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        TextView t = wrapText(ctx, "", TYPE_SP, CELL_FG, false, 0);
        t.setText(sb);
        t.setContentDescription(sb.toString());
        return t;
    }
}
