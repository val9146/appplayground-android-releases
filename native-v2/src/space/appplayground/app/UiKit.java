package space.appplayground.app;

import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

/**
 * Native App Playground design system: crisp light workspace paired with
 * deep navy chrome and lime accents. Zero WebView components.
 */
public final class UiKit {
    public static final int BG = 0xFFF3F6F6;
    public static final int CARD = 0xFFFFFFFF;
    public static final int NAVY = 0xFF102831;
    public static final int NAVY_DEEP = 0xFF0B1E26;
    public static final int NAVY_CARD = 0xFF173742;
    public static final int NAVY_STROKE = 0xFF244854;
    public static final int LIME = 0xFFBDFF57;
    public static final int GREEN = 0xFF007961;
    public static final int TEXT = 0xFF102831;
    public static final int MUTED = 0xFF5A6F76;
    public static final int MUTED_LIGHT = 0xFFA9BFC4;
    public static final int BORDER = 0xFFDCE4E6;
    public static final int BADGE_RED = 0xFFE11D48;

    public static final int GOOD_FG = 0xFF065F46;
    public static final int GOOD_BG = 0xFFDCFCE7;
    public static final int WARN_FG = 0xFF92400E;
    public static final int WARN_BG = 0xFFFEF3C7;
    public static final int BAD_FG = 0xFF9F1239;
    public static final int BAD_BG = 0xFFFFE4E6;
    public static final int NEUTRAL_FG = 0xFF334E58;
    public static final int NEUTRAL_BG = 0xFFE8EFF0;

    // 5 harmonious icon tones
    private static final int[] TONE_BG = {0xFFE0F2FE, 0xFFDCFCE7, 0xFFFEF3C7, 0xFFEDE9FE, 0xFFFFE4E6};
    private static final int[] TONE_FG = {0xFF0369A1, 0xFF047857, 0xFFB45309, 0xFF6D28D9, 0xFFBE123C};

    private UiKit() {}

    public static int dp(Context ctx, float v) {
        return Math.round(TypedValue.applyDimension(
                TypedValue.COMPLEX_UNIT_DIP, v, ctx.getResources().getDisplayMetrics()));
    }

    public static int laneIconRes(String lane) {
        if (lane == null) return R.drawable.ic_w_reports;
        switch (lane) {
            case "stock": return R.drawable.ic_w_stock;
            case "returns": return R.drawable.ic_w_returns;
            case "cards": return R.drawable.ic_w_cards;
            case "health": return R.drawable.ic_w_health;
            case "united": return R.drawable.ic_w_united;
            case "claims": return R.drawable.ic_w_claims;
            case "privacy": return R.drawable.ic_w_privacy;
            case "usage": return R.drawable.ic_w_usage;
            case "settlements": return R.drawable.ic_w_settlements;
            case "travel": return R.drawable.ic_w_travel;
            default: return R.drawable.ic_w_reports;
        }
    }

    public static int laneTone(String lane) {
        if (lane == null) return 0;
        switch (lane) {
            case "stock": return 1;
            case "returns": return 2;
            case "cards": return 3;
            case "health": return 4;
            case "united": return 0;
            case "claims": return 2;
            case "privacy": return 1;
            case "usage": return 3;
            case "settlements": return 4;
            case "travel": return 1;
            default: return Math.abs(lane.hashCode()) % 5;
        }
    }

    public static GradientDrawable roundRect(int fill, int stroke, float strokePx, float radiusPx) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radiusPx);
        if (stroke != Color.TRANSPARENT && strokePx > 0) {
            d.setStroke(Math.max(1, Math.round(strokePx)), stroke);
        }
        return d;
    }

    public static Drawable rippleCard(Context ctx, int fill, int stroke, float radiusDp) {
        GradientDrawable content = roundRect(fill, stroke, dp(ctx, 1), dp(ctx, radiusDp));
        GradientDrawable mask = roundRect(0xFFFFFFFF, Color.TRANSPARENT, 0, dp(ctx, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(0x1E102831), content, mask);
    }

    public static Drawable rippleDark(Context ctx, int fill, int stroke, float radiusDp) {
        GradientDrawable content = roundRect(fill, stroke, dp(ctx, 1), dp(ctx, radiusDp));
        GradientDrawable mask = roundRect(0xFFFFFFFF, Color.TRANSPARENT, 0, dp(ctx, radiusDp));
        return new RippleDrawable(ColorStateList.valueOf(0x33BDFF57), content, mask);
    }

    public static LinearLayout card(Context ctx, int padDp) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(roundRect(CARD, BORDER, dp(ctx, 1), dp(ctx, 16)));
        int p = dp(ctx, padDp);
        ll.setPadding(p, p, p, p);
        return ll;
    }

    public static LinearLayout darkHeroCard(Context ctx, int padDp) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.VERTICAL);
        ll.setBackground(roundRect(NAVY, NAVY_STROKE, dp(ctx, 1), dp(ctx, 18)));
        int p = dp(ctx, padDp);
        ll.setPadding(p, p, p, p);
        return ll;
    }

    public static FrameLayout iconBadge(Context ctx, int iconRes, int toneIdx, int boxDp) {
        int t = Math.abs(toneIdx) % TONE_BG.length;
        FrameLayout fl = new FrameLayout(ctx);
        fl.setBackground(roundRect(TONE_BG[t], Color.TRANSPARENT, 0, dp(ctx, 12)));
        int b = dp(ctx, boxDp);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(b, b);
        fl.setLayoutParams(lp);
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(TONE_FG[t]);
        int ip = dp(ctx, boxDp * 0.24f);
        iv.setPadding(ip, ip, ip, ip);
        fl.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return fl;
    }

    public static FrameLayout darkIconBadge(Context ctx, int iconRes, int boxDp) {
        FrameLayout fl = new FrameLayout(ctx);
        fl.setBackground(roundRect(NAVY_CARD, NAVY_STROKE, dp(ctx, 1), dp(ctx, 12)));
        int b = dp(ctx, boxDp);
        fl.setLayoutParams(new LinearLayout.LayoutParams(b, b));
        ImageView iv = new ImageView(ctx);
        iv.setImageResource(iconRes);
        iv.setColorFilter(LIME);
        int ip = dp(ctx, boxDp * 0.24f);
        iv.setPadding(ip, ip, ip, ip);
        fl.addView(iv, new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        return fl;
    }

    public static TextView unreadBadge(Context ctx, int count) {
        TextView tv = new TextView(ctx);
        tv.setText(Models.badgeText(count));
        tv.setTextColor(Color.WHITE);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setGravity(Gravity.CENTER);
        tv.setBackground(roundRect(BADGE_RED, Color.WHITE, dp(ctx, 1.5f), dp(ctx, 12)));
        tv.setPadding(dp(ctx, 7), dp(ctx, 2), dp(ctx, 7), dp(ctx, 2));
        tv.setMinimumWidth(dp(ctx, 22));
        tv.setVisibility(count > 0 ? View.VISIBLE : View.GONE);
        return tv;
    }

    public static TextView pill(Context ctx, String text, int tone) {
        int fg = NEUTRAL_FG, bg = NEUTRAL_BG;
        if (tone == 1) { fg = GOOD_FG; bg = GOOD_BG; }
        else if (tone == 2) { fg = WARN_FG; bg = WARN_BG; }
        else if (tone == 3) { fg = BAD_FG; bg = BAD_BG; }
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(fg);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setBackground(roundRect(bg, Color.TRANSPARENT, 0, dp(ctx, 10)));
        tv.setPadding(dp(ctx, 8), dp(ctx, 3), dp(ctx, 8), dp(ctx, 3));
        return tv;
    }

    public static TextView chip(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(NAVY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        tv.setBackground(roundRect(NEUTRAL_BG, BORDER, dp(ctx, 0.75f), dp(ctx, 12)));
        tv.setPadding(dp(ctx, 9), dp(ctx, 4), dp(ctx, 9), dp(ctx, 4));
        return tv;
    }

    public static TextView eyebrow(Context ctx, String text, int color) {
        TextView tv = new TextView(ctx);
        tv.setText(text.toUpperCase());
        tv.setTextColor(color);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        tv.setTypeface(Typeface.DEFAULT_BOLD);
        tv.setLetterSpacing(0.08f);
        return tv;
    }

    public static TextView h2(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16.5f);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return tv;
    }

    public static TextView bodyText(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(TEXT);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        tv.setLineSpacing(dp(ctx, 2), 1f);
        return tv;
    }

    public static TextView muted(Context ctx, String text) {
        TextView tv = new TextView(ctx);
        tv.setText(text);
        tv.setTextColor(MUTED);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        return tv;
    }

    public static LinearLayout kpiCard(Context ctx, String label, String value, String sub, int accentColor) {
        LinearLayout ll = card(ctx, 12);
        TextView lb = eyebrow(ctx, label, MUTED);
        lb.setSingleLine(true);
        lb.setEllipsize(TextUtils.TruncateAt.END);
        ll.addView(lb);

        TextView val = new TextView(ctx);
        val.setText(value == null || value.isEmpty() ? "—" : value);
        val.setTextColor(accentColor == 0 ? TEXT : accentColor);
        val.setTextSize(TypedValue.COMPLEX_UNIT_SP, 19);
        val.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        val.setPadding(0, dp(ctx, 4), 0, 0);
        ll.addView(val);

        if (sub != null && !sub.isEmpty()) {
            TextView s = muted(ctx, sub);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            s.setPadding(0, dp(ctx, 3), 0, 0);
            ll.addView(s);
        }
        return ll;
    }

    public static Button primaryButton(Context ctx, String label) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(Color.WHITE);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setBackground(rippleDark(ctx, NAVY, NAVY, 12));
        b.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
        b.setMinHeight(dp(ctx, 44));
        b.setStateListAnimator(null); // v2.1.1: no elevation/shadow drawn over scrolled cards
        return b;
    }

    public static Button limeButton(Context ctx, String label) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(NAVY);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setBackground(rippleCard(ctx, LIME, LIME, 12));
        b.setPadding(dp(ctx, 16), dp(ctx, 10), dp(ctx, 16), dp(ctx, 10));
        b.setMinHeight(dp(ctx, 44));
        b.setStateListAnimator(null); // v2.1.1: no elevation/shadow drawn over scrolled cards
        return b;
    }

    public static Button outlineButton(Context ctx, String label) {
        Button b = new Button(ctx);
        b.setText(label);
        b.setAllCaps(false);
        b.setTextColor(NAVY);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setBackground(rippleCard(ctx, CARD, BORDER, 12));
        b.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        b.setMinHeight(dp(ctx, 40));
        b.setStateListAnimator(null); // v2.1.1: no elevation/shadow drawn over scrolled cards
        return b;
    }

    public static EditText input(Context ctx, String hint) {
        EditText et = new EditText(ctx);
        et.setHint(hint);
        et.setHintTextColor(0xFF8399A0);
        et.setTextColor(TEXT);
        et.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        et.setBackground(roundRect(CARD, BORDER, dp(ctx, 1.2f), dp(ctx, 12)));
        et.setPadding(dp(ctx, 13), dp(ctx, 11), dp(ctx, 13), dp(ctx, 11));
        et.setMinHeight(dp(ctx, 46));
        return et;
    }

    public static void addGap(Context ctx, LinearLayout parent, int dpVal) {
        View v = new View(ctx);
        parent.addView(v, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, dpVal)));
    }

    public static LinearLayout.LayoutParams matchWrap(int topMarginDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = topMarginDp;
        return lp;
    }

    /**
     * Responsive wrapping horizontal flow row (for chips, filter buttons, badges).
     */
    public static ViewGroup flowRow(Context ctx, int hGapDp, int vGapDp) {
        return new FlowLayout(ctx, dp(ctx, hGapDp), dp(ctx, vGapDp));
    }

    public static final class FlowLayout extends ViewGroup {
        private final int hGap, vGap;
        public FlowLayout(Context ctx, int hGap, int vGap) {
            super(ctx);
            this.hGap = hGap;
            this.vGap = vGap;
        }
        @Override
        protected void onMeasure(int wSpec, int hSpec) {
            int maxW = MeasureSpec.getSize(wSpec) - getPaddingLeft() - getPaddingRight();
            int x = 0, y = 0, rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                measureChild(c, MeasureSpec.makeMeasureSpec(maxW, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
                if (x > 0 && x + cw > maxW) {
                    x = 0;
                    y += rowH + vGap;
                    rowH = 0;
                }
                x += cw + hGap;
                rowH = Math.max(rowH, ch);
            }
            int totalH = y + rowH + getPaddingTop() + getPaddingBottom();
            setMeasuredDimension(resolveSize(MeasureSpec.getSize(wSpec), wSpec),
                    resolveSize(totalH, hSpec));
        }
        @Override
        protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int maxW = r - l - getPaddingLeft() - getPaddingRight();
            int x = getPaddingLeft(), y = getPaddingTop(), rowH = 0;
            for (int i = 0; i < getChildCount(); i++) {
                View c = getChildAt(i);
                if (c.getVisibility() == GONE) continue;
                int cw = c.getMeasuredWidth(), ch = c.getMeasuredHeight();
                if (x > getPaddingLeft() && x - getPaddingLeft() + cw > maxW) {
                    x = getPaddingLeft();
                    y += rowH + vGap;
                    rowH = 0;
                }
                c.layout(x, y, x + cw, y + ch);
                x += cw + hGap;
                rowH = Math.max(rowH, ch);
            }
        }
    }

    /**
     * Responsive 2-col or N-col equal-width grid row builder (zero horizontal overflow).
     */
    public static LinearLayout gridRow(Context ctx, int gapDp) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setBaselineAligned(false);
        return row;
    }

    public static void addGridCell(Context ctx, LinearLayout row, View child, int gapDp, boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        if (!first) lp.leftMargin = dp(ctx, gapDp);
        row.addView(child, lp);
    }

    public static void addGridSpacer(Context ctx, LinearLayout row, int gapDp) {
        View v = new View(ctx);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
        lp.leftMargin = dp(ctx, gapDp);
        row.addView(v, lp);
    }

    // ---- PB-291 v2.6.3: equal-size grids (non-stock lanes) -----------------------------
    // addGridCell / addGridSpacer above stay exactly as in v2.6.2: Stock and the United
    // ledger use them. The equal-size helpers below give every cell in a row the same
    // width (0dp, weight 1) AND the same height (MATCH_PARENT inside a wrap_content row,
    // which LinearLayout stretches to the tallest cell).

    /** Equal width + equal height cell. */
    public static void addEqualCell(Context ctx, LinearLayout row, View child, int gapDp, boolean first) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (!first) lp.leftMargin = dp(ctx, gapDp);
        row.addView(child, lp);
    }

    /** Invisible spacer that keeps leftover boxes in a partial last row the same width. */
    public static void addEqualSpacer(Context ctx, LinearLayout row, int gapDp, boolean first) {
        View v = new View(ctx);
        v.setVisibility(View.INVISIBLE);
        v.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, 1, 1f);
        if (!first) lp.leftMargin = dp(ctx, gapDp);
        row.addView(v, lp);
    }

    /**
     * Equal-size grid: cols columns, every box the same width and every box in a row
     * the same height. Rows are separated by gapDp.
     */
    public static LinearLayout equalGrid(Context ctx, java.util.List<? extends View> items, int cols, int gapDp) {
        LinearLayout grid = new LinearLayout(ctx);
        grid.setOrientation(LinearLayout.VERTICAL);
        int c = Math.max(1, cols);
        for (int i = 0; i < items.size(); i += c) {
            LinearLayout row = gridRow(ctx, gapDp);
            for (int j = 0; j < c; j++) {
                if (i + j < items.size()) addEqualCell(ctx, row, items.get(i + j), gapDp, j == 0);
                else addEqualSpacer(ctx, row, gapDp, j == 0);
            }
            grid.addView(row, matchWrap(i == 0 ? 0 : dp(ctx, gapDp)));
        }
        return grid;
    }

    /** MainActivity.isWide() for code that only has a Context (same 600dp threshold). */
    public static boolean isWide(Context ctx) {
        return FoldGrid.isWide(ctx.getResources().getConfiguration().screenWidthDp);
    }
}
