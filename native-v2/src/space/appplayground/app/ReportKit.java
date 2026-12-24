package space.appplayground.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.text.Editable;
import android.text.InputType;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PB-289 v2.6.2: native report design kit (United Day / Light look) shared by every
 * lane EXCEPT stock and the United Pay & Flights ledger. Header strip with "Last
 * updated" pill and a collapsible "Earlier reports & archive (N)", KPI card grid
 * (2 columns folded, 4 unfolded), section cards with uppercase eyebrows, status
 * badges, an interactive table (search, status pills with counts, sorting; stacked
 * rows on the cover screen, an Excel-style grid unfolded) and a "More details"
 * renderer that never shows raw JSON. Pure logic lives in ReportDesign.
 */
public final class ReportKit {
    private ReportKit() {}

    // United Day / Light palette (web .rp --ul-*; same values as UnitedScreen)
    public static final int LINE = 0xFFE2E8F0;
    public static final int INK = 0xFF0F172A;
    public static final int NAVY = 0xFF002244;
    public static final int MUT = 0xFF475569;
    public static final int MUT2 = 0xFF64748B;
    public static final int BLUE = 0xFF005DAA;
    public static final int SKY = 0xFF0284C7;
    public static final int EM = 0xFF059669;
    public static final int AMB = 0xFFD97706;
    public static final int BAD = 0xFFDC2626;
    public static final int BG2 = 0xFFF1F5F9;
    public static final int ROW_ALT = 0xFFF8FAFC;
    public static final int PILL_LINE = 0xFFCBD5E1;
    public static final int DIV = 0xFFEDF2F7;

    // ---- per-lane UI state (survives re-renders / refresh while the same report shows) ----

    public static final class LaneState {
        String key;
        public boolean archiveOpen = false;
        final Map<String, ReportDesign.Query> tables = new HashMap<>();
        final Set<String> open = new HashSet<>();

        void follow(String k) {
            if (k != null && k.equals(key)) return;
            key = k;
            archiveOpen = false;
            tables.clear();
            open.clear();
        }

        public ReportDesign.Query table(String id, String sortCol, int dir) {
            ReportDesign.Query q = tables.get(id);
            if (q == null) {
                q = new ReportDesign.Query(sortCol == null ? "" : sortCol, dir == 0 ? 1 : dir);
                tables.put(id, q);
            }
            return q;
        }

        public boolean isOpen(String id) { return open.contains(id); }
        public void toggle(String id) { if (!open.remove(id)) open.add(id); }
    }

    private static final Map<String, LaneState> STATES = new HashMap<>();

    /** State for a lane, reset when a different report is shown. */
    public static LaneState state(String lane, Models.ReportRow r) {
        LaneState s = STATES.get(lane);
        if (s == null) { s = new LaneState(); STATES.put(lane, s); }
        s.follow(r == null ? null : r.key);
        return s;
    }

    // ---- primitives --------------------------------------------------------------

    public static int dp(Context ctx, float v) { return UiKit.dp(ctx, v); }

    public static LinearLayout vbox(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    public static LinearLayout hbox(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    public static void gap(Context ctx, LinearLayout p, int dpv) { UiKit.addGap(ctx, p, dpv); }

    public static LinearLayout.LayoutParams top(Context ctx, int dpv) { return UiKit.matchWrap(dp(ctx, dpv)); }

    public static LinearLayout.LayoutParams weight(float w) {
        return new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, w);
    }

    public static LinearLayout card(Context ctx) { return card(ctx, 14); }

    public static LinearLayout card(Context ctx, int padDp) {
        LinearLayout ll = vbox(ctx);
        ll.setBackground(UiKit.roundRect(Color.WHITE, LINE, dp(ctx, 1), dp(ctx, 16)));
        int p = dp(ctx, padDp);
        ll.setPadding(p + dp(ctx, 2), p, p + dp(ctx, 2), p);
        return ll;
    }

    public static TextView text(Context ctx, String s, float sp, int color, boolean bold) {
        TextView tv = new TextView(ctx);
        tv.setText(s == null ? "" : s);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        tv.setTextColor(color);
        if (bold) tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return tv;
    }

    public static TextView eyebrow(Context ctx, String s) { return eyebrow(ctx, s, BLUE); }

    public static TextView eyebrow(Context ctx, String s, int color) {
        TextView t = text(ctx, s == null ? "" : s.toUpperCase(java.util.Locale.US), 10.5f, color, true);
        t.setLetterSpacing(0.09f);
        return t;
    }

    public static TextView title(Context ctx, String s) { return text(ctx, s, 15.5f, NAVY, true); }

    public static TextView prose(Context ctx, String s) {
        TextView t = text(ctx, s, 13.5f, 0xFF1E293B, false);
        t.setLineSpacing(dp(ctx, 3), 1f);
        return t;
    }

    public static TextView muted(Context ctx, String s) { return text(ctx, s, 12.5f, MUT2, false); }

    public static TextView note(Context ctx, String s) {
        TextView n = text(ctx, s, 12.5f, MUT, false);
        n.setBackground(UiKit.roundRect(BG2, LINE, dp(ctx, 1), dp(ctx, 10)));
        n.setPadding(dp(ctx, 11), dp(ctx, 7), dp(ctx, 11), dp(ctx, 7));
        return n;
    }

    /** Amber notice (web .rp-notice). */
    public static TextView notice(Context ctx, String s) {
        TextView n = text(ctx, s, 13, 0xFF92400E, false);
        n.setBackground(UiKit.roundRect(0xFFFFFBEB, 0xFFFDE68A, dp(ctx, 1), dp(ctx, 10)));
        n.setPadding(dp(ctx, 12), dp(ctx, 8), dp(ctx, 12), dp(ctx, 8));
        return n;
    }

    public static int toneColor(String tone) {
        switch (tone == null ? "" : tone) {
            case "em": return EM;
            case "sky": return SKY;
            case "amb": return AMB;
            case "bad": return BAD;
            case "navy": return NAVY;
            default: return INK;
        }
    }

    /** Badge colours (web .b-* / .rp-badge.t-*): {bg, fg, border}. */
    public static int[] badgeColors(String tone) {
        switch (tone == null ? "" : tone) {
            case "good": return new int[]{0xFFECFDF5, 0xFF047857, 0xFFA7F3D0};
            case "sky": return new int[]{0xFFF0F9FF, 0xFF0369A1, 0xFFBAE6FD};
            case "warn": return new int[]{0xFFFFFBEB, 0xFFB45309, 0xFFFDE68A};
            case "bad": return new int[]{0xFFFEF2F2, 0xFFB91C1C, 0xFFFECACA};
            case "violet": return new int[]{0xFFF5F3FF, 0xFF6D28D9, 0xFFDDD6FE};
            case "teal": return new int[]{0xFFF0FDFA, 0xFF0F766E, 0xFF99F6E4};
            default: return new int[]{0xFFF1F5F9, 0xFF334155, 0xFFE2E8F0};
        }
    }

    public static TextView badge(Context ctx, String s) { return badge(ctx, s, ReportDesign.tone(s)); }

    public static TextView badge(Context ctx, String s, String tone) {
        int[] c = badgeColors(tone);
        TextView tv = text(ctx, s, 11, c[1], true);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setBackground(UiKit.roundRect(c[0], c[2], dp(ctx, 1), dp(ctx, 10)));
        tv.setPadding(dp(ctx, 8), dp(ctx, 2), dp(ctx, 8), dp(ctx, 2));
        return tv;
    }

    /** Filter / tab pill: blue when on (web .rp-tab.active), white with slate border otherwise. */
    public static TextView pill(Context ctx, String s, boolean on) {
        TextView tv = text(ctx, s, 12.5f, on ? Color.WHITE : NAVY, true);
        tv.setSingleLine(true);
        tv.setBackground(UiKit.rippleCard(ctx, on ? BLUE : Color.WHITE, on ? BLUE : PILL_LINE, 14));
        tv.setPadding(dp(ctx, 11), dp(ctx, 6), dp(ctx, 11), dp(ctx, 6));
        tv.setClickable(true);
        tv.setFocusable(true);
        tv.setContentDescription(s + (on ? ", selected" : ""));
        return tv;
    }

    /** Outline button in the ledger look (blue text). */
    public static TextView button(Context ctx, String s, boolean primary) {
        TextView tv = text(ctx, s, 13, primary ? Color.WHITE : BLUE, true);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setBackground(UiKit.rippleCard(ctx, primary ? BLUE : Color.WHITE, primary ? BLUE : PILL_LINE, 10));
        tv.setPadding(dp(ctx, 13), dp(ctx, 8), dp(ctx, 13), dp(ctx, 8));
        tv.setMinHeight(dp(ctx, 38));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    public static View divider(Context ctx) {
        View d = new View(ctx);
        d.setBackgroundColor(DIV);
        return d;
    }

    // ---- section card ------------------------------------------------------------

    /** Card with an uppercase eyebrow, a navy title and a muted right-hand sub line. */
    public static LinearLayout section(Context ctx, String eyebrow, String title, String sub) {
        LinearLayout c = card(ctx);
        if ((eyebrow == null || eyebrow.isEmpty()) && (title == null || title.isEmpty()) && (sub == null || sub.isEmpty())) return c;
        LinearLayout head = hbox(ctx);
        head.setGravity(Gravity.BOTTOM);
        LinearLayout left = vbox(ctx);
        if (eyebrow != null && !eyebrow.isEmpty()) left.addView(eyebrow(ctx, eyebrow));
        if (title != null && !title.isEmpty()) {
            TextView t = title(ctx, title);
            t.setPadding(0, dp(ctx, 2), 0, 0);
            left.addView(t);
        }
        head.addView(left, weight(1f));
        if (sub != null && !sub.isEmpty()) {
            TextView s = text(ctx, sub, 12, MUT2, false);
            s.setGravity(Gravity.END);
            s.setPadding(dp(ctx, 8), 0, 0, dp(ctx, 1));
            head.addView(s);
        }
        c.addView(head);
        return c;
    }

    public static String items(int n, String one) {
        return Models.fmtNum(n, 0) + " " + one + (n == 1 ? "" : "s");
    }

    // ---- header strip ---------------------------------------------------------------

    public interface OpenRow { void open(Models.ReportRow r); }

    /**
     * United-style lane header: eyebrow, lane title, "Type · revision N", green
     * "Last updated" pill, an "earlier report" notice and the collapsible
     * "Earlier reports & archive (N)" list (every other report stays reachable).
     */
    public static View header(final Context ctx, final String lane, List<Models.ReportRow> rows, Models.ReportRow r,
                              final LaneState st, Models.ReportRow current, final OpenRow open) {
        LinearLayout c = card(ctx);
        LinearLayout row = hbox(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout brand = vbox(ctx);
        brand.addView(eyebrow(ctx, "LIVING PAGE · " + Models.laneSubtitle(lane)));
        TextView h = text(ctx, Models.laneTitle(lane), 21, NAVY, true);
        h.setPadding(0, dp(ctx, 2), 0, 0);
        brand.addView(h);
        String sync = ReportDesign.syncLine(lane, r);
        if (!sync.isEmpty()) {
            TextView s = text(ctx, sync, 12.5f, MUT, false);
            s.setPadding(0, dp(ctx, 2), 0, 0);
            brand.addView(s);
        }
        row.addView(brand, weight(1f));
        c.addView(row);
        if (r != null) {
            c.addView(livePill(ctx, Models.updatedLabel(r)), wrapTop(ctx, 10));
        }
        if (r != null && current != null && !current.key.equals(r.key)) {
            final Models.ReportRow cur = current;
            LinearLayout nb = vbox(ctx);
            nb.addView(notice(ctx, "Showing an earlier report from " + ReportDesign.archiveLabel(lane, r) + "."));
            TextView back = pill(ctx, "Open the current page", false);
            back.setOnClickListener(v -> open.open(cur));
            LinearLayout br = hbox(ctx);
            br.addView(back);
            nb.addView(br, top(ctx, 6));
            c.addView(nb, top(ctx, 10));
        }
        final List<Models.ReportRow> arch = ReportDesign.archiveRows(rows, r);
        if (!arch.isEmpty()) {
            final TextView sum = text(ctx, "", 13.5f, BLUE, true);
            sum.setPadding(0, dp(ctx, 12), 0, dp(ctx, 2));
            sum.setClickable(true);
            sum.setFocusable(true);
            c.addView(sum);
            final LinearLayout list = vbox(ctx);
            for (final Models.ReportRow a : arch) {
                LinearLayout b = hbox(ctx);
                b.setBackground(UiKit.rippleCard(ctx, Color.WHITE, LINE, 10));
                b.setPadding(dp(ctx, 12), dp(ctx, 9), dp(ctx, 12), dp(ctx, 9));
                TextView t = text(ctx, ReportDesign.archiveLabel(lane, a), 13, INK, false);
                b.addView(t, weight(1f));
                if (a.unread) b.addView(badge(ctx, "new", "sky"));
                b.setClickable(true);
                b.setContentDescription("Open " + ReportDesign.archiveLabel(lane, a));
                b.setOnClickListener(v -> open.open(a));
                list.addView(b, top(ctx, 6));
            }
            final Runnable paint = () -> {
                sum.setText((st.archiveOpen ? "▾ " : "▸ ") + "Earlier reports & archive (" + Models.fmtNum(arch.size(), 0) + ")");
                sum.setContentDescription("Earlier reports and archive, " + arch.size() + (st.archiveOpen ? ", expanded" : ", collapsed"));
                list.setVisibility(st.archiveOpen ? View.VISIBLE : View.GONE);
            };
            sum.setOnClickListener(v -> { st.archiveOpen = !st.archiveOpen; paint.run(); });
            paint.run();
            c.addView(list);
        }
        return c;
    }

    private static LinearLayout.LayoutParams wrapTop(Context ctx, int dpv) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.topMargin = dp(ctx, dpv);
        return lp;
    }

    /** Green "● LAST UPDATED  Dec 18 · 9:05 AM CT" pill (web .rp-live). */
    public static View livePill(Context ctx, String when) {
        LinearLayout p = hbox(ctx);
        p.setBackground(UiKit.roundRect(0xFFECFDF5, 0xFFA7F3D0, dp(ctx, 1), dp(ctx, 16)));
        p.setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 13), dp(ctx, 5));
        View dot = new View(ctx);
        dot.setBackground(UiKit.roundRect(EM, 0x2605966E, dp(ctx, 3), dp(ctx, 7)));
        p.addView(dot, new LinearLayout.LayoutParams(dp(ctx, 10), dp(ctx, 10)));
        LinearLayout col = vbox(ctx);
        col.setPadding(dp(ctx, 8), 0, 0, 0);
        TextView l = text(ctx, "LAST UPDATED", 9.5f, 0xFF047857, true);
        l.setLetterSpacing(0.06f);
        col.addView(l);
        col.addView(text(ctx, when == null || when.isEmpty() ? ReportDesign.DASH : when, 12.5f, 0xFF065F46, true));
        p.addView(col);
        p.setContentDescription("Last updated " + when);
        return p;
    }

    // ---- KPI grid -------------------------------------------------------------------

    /**
     * PB-291 v2.6.3: KPI grid with the Z Fold column rules (FoldGrid.kpiCols: 2 folded,
     * 4 unfolded, 2/3 when that keeps the rows balanced). Every box has the same width
     * and every box in a row the same height.
     */
    public static View kpiGrid(Context ctx, List<ReportDesign.Kpi> kpis, boolean wide) {
        return kpiGrid(ctx, kpis, FoldGrid.kpiCols(kpis.size(), wide));
    }

    public static View kpiGrid(Context ctx, List<ReportDesign.Kpi> kpis, int cols) {
        List<View> cells = new ArrayList<>();
        for (ReportDesign.Kpi k : kpis) cells.add(kpi(ctx, k));
        return UiKit.equalGrid(ctx, cells, cols, FoldGrid.GAP_DP);
    }

    /** Equal-size row(s) of section cards: 2 columns unfolded, stacked folded. */
    public static View cardRow(Context ctx, List<View> cards, boolean wide) {
        List<View> list = new ArrayList<>();
        for (View v : cards) if (v != null) list.add(v);
        return UiKit.equalGrid(ctx, list, FoldGrid.sectionCols(list.size(), wide), 12);
    }

    public static View kpi(Context ctx, ReportDesign.Kpi k) {
        LinearLayout c = vbox(ctx);
        c.setBackground(UiKit.roundRect(Color.WHITE, LINE, dp(ctx, 1), dp(ctx, 14)));
        c.setPadding(dp(ctx, 13), dp(ctx, 12), dp(ctx, 13), dp(ctx, 12));
        c.setMinimumHeight(dp(ctx, FoldGrid.KPI_MIN_DP));
        if ("navy".equals(k.tone)) {
            View bar = new View(ctx);
            bar.setBackground(UiKit.roundRect(BLUE, Color.TRANSPARENT, 0, dp(ctx, 2)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(ctx, 28), dp(ctx, 3));
            lp.bottomMargin = dp(ctx, 6);
            c.addView(bar, lp);
        }
        TextView l = text(ctx, k.label.toUpperCase(java.util.Locale.US), 10.5f, MUT, true);
        l.setLetterSpacing(0.05f);
        l.setMaxLines(FoldGrid.LABEL_LINES);
        l.setEllipsize(TextUtils.TruncateAt.END);
        c.addView(l);
        TextView v = text(ctx, k.value, k.value.length() > 14 ? 16 : 20, toneColor(k.tone), true);
        v.setMaxLines(2);
        v.setEllipsize(TextUtils.TruncateAt.END);
        v.setPadding(0, dp(ctx, 4), 0, 0);
        c.addView(v);
        if (k.bar != null) c.addView(bar(ctx, k.bar, k.tone), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 6)));
        if (!k.sub.isEmpty()) {
            TextView s = text(ctx, k.sub, 11.5f, MUT2, false);
            s.setPadding(0, dp(ctx, 4), 0, 0);
            c.addView(s);
        }
        c.setContentDescription(k.label + ": " + k.value + (k.sub.isEmpty() ? "" : ", " + k.sub));
        return c;
    }

    /** Thin progress bar (0..100). */
    public static View bar(Context ctx, double pct, String tone) {
        final double p = Math.max(0, Math.min(100, pct));
        LinearLayout track = new LinearLayout(ctx);
        track.setBackground(UiKit.roundRect(BG2, Color.TRANSPARENT, 0, dp(ctx, 3)));
        View fill = new View(ctx);
        int col = "bad".equals(tone) ? BAD : "amb".equals(tone) ? AMB : "em".equals(tone) ? EM : SKY;
        fill.setBackground(UiKit.roundRect(col, Color.TRANSPARENT, 0, dp(ctx, 3)));
        float fw = (float) Math.max(p, 0.5);
        track.addView(fill, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, fw));
        track.addView(new View(ctx), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, Math.max(0f, 100f - fw)));
        LinearLayout wrap = vbox(ctx);
        wrap.setPadding(0, dp(ctx, 6), 0, 0);
        wrap.addView(track, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 6)));
        return wrap;
    }

    // ---- label / value ----------------------------------------------------------------

    public static View kv(Context ctx, String label, String value) {
        LinearLayout r = hbox(ctx);
        r.setGravity(Gravity.TOP);
        r.setPadding(0, dp(ctx, 5), 0, dp(ctx, 5));
        TextView k = text(ctx, label, 12.5f, MUT, false);
        LinearLayout.LayoutParams klp = weight(0.42f);
        klp.rightMargin = dp(ctx, 10);
        r.addView(k, klp);
        TextView v = text(ctx, value, 13, INK, true);
        v.setGravity(Gravity.END);
        v.setTextIsSelectable(true);
        r.addView(v, weight(0.58f));
        return r;
    }

    /** Label / value list (web rpKV); status-like keys become badges, long text wraps below. */
    public static void kvList(Context ctx, LinearLayout target, JSONObject obj) {
        Iterator<String> it = obj.keys();
        int n = 0;
        while (it.hasNext()) {
            String k = it.next();
            Object v = obj.opt(k);
            if (v == null || v == JSONObject.NULL) continue;
            if (n++ > 0) target.addView(divider(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            if (v instanceof String && ((String) v).length() > 80) {
                LinearLayout b = vbox(ctx);
                b.setPadding(0, dp(ctx, 6), 0, dp(ctx, 6));
                b.addView(text(ctx, Models.humanLabel(k), 12.5f, MUT, false));
                TextView p = prose(ctx, DisplayText.cleanString((String) v));
                p.setPadding(0, dp(ctx, 2), 0, 0);
                b.addView(p);
                target.addView(b);
            } else if (ReportDesign.isStatusKey(k) && v instanceof String && ((String) v).length() <= 48) {
                LinearLayout r = hbox(ctx);
                r.setPadding(0, dp(ctx, 5), 0, dp(ctx, 5));
                r.addView(text(ctx, Models.humanLabel(k), 12.5f, MUT, false), weight(0.42f));
                LinearLayout w = hbox(ctx);
                w.setGravity(Gravity.END);
                w.addView(badge(ctx, DisplayText.cleanString((String) v)));
                r.addView(w, weight(0.58f));
                target.addView(r);
            } else {
                target.addView(kv(ctx, Models.humanLabel(k), ReportDesign.auto(v, k)));
            }
        }
    }

    // ---- any value (web rpAny) ---------------------------------------------------------

    private static int seq = 0;

    /** Clean cards / tables / label-value lists for any JSON value. Never raw JSON. */
    public static void any(Context ctx, LinearLayout target, String key, Object v, int depth, LaneState st, boolean wide) {
        if (ReportDesign.blank(v)) {
            target.addView(muted(ctx, ReportDesign.DASH));
            return;
        }
        if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            if (a.length() == 0) { target.addView(muted(ctx, "None")); return; }
            boolean allObj = true, allPrim = true, anyLong = false;
            for (int i = 0; i < a.length(); i++) {
                Object x = a.opt(i);
                if (!(x instanceof JSONObject)) allObj = false;
                if (x instanceof JSONObject || x instanceof JSONArray) allPrim = false;
                if (x instanceof String && ((String) x).length() > 60) anyLong = true;
            }
            if (allObj && depth < 4) {
                List<JSONObject> rows = ReportDesign.objs(a);
                TableOpts o = new TableOpts();
                o.name = Models.humanLabel(key).toLowerCase(java.util.Locale.US);
                target.addView(table(ctx, "any-" + key + "-" + depth + "-" + (seq++ % 64), rows,
                        ReportDesign.cols(rows, null, null), o, st, wide), UiKit.matchWrap(0));
                return;
            }
            if (allPrim) {
                if (anyLong) {
                    for (int i = 0; i < a.length(); i++) {
                        if (ReportDesign.blank(a.opt(i))) continue;
                        TextView li = prose(ctx, "•  " + ReportDesign.auto(a.opt(i), key));
                        li.setPadding(0, dp(ctx, i == 0 ? 0 : 4), 0, 0);
                        target.addView(li);
                    }
                } else {
                    ViewGroup chips = UiKit.flowRow(ctx, 6, 6);
                    for (int i = 0; i < a.length(); i++) {
                        if (ReportDesign.blank(a.opt(i))) continue;
                        TextView ch = text(ctx, ReportDesign.auto(a.opt(i), key), 12.5f, INK, false);
                        ch.setBackground(UiKit.roundRect(BG2, LINE, dp(ctx, 1), dp(ctx, 12)));
                        ch.setPadding(dp(ctx, 9), dp(ctx, 4), dp(ctx, 9), dp(ctx, 4));
                        chips.addView(ch);
                    }
                    target.addView(chips);
                }
                return;
            }
            for (int i = 0; i < a.length(); i++) {
                LinearLayout box = vbox(ctx);
                box.setBackground(UiKit.roundRect(ROW_ALT, LINE, dp(ctx, 1), dp(ctx, 12)));
                box.setPadding(dp(ctx, 11), dp(ctx, 8), dp(ctx, 11), dp(ctx, 8));
                if (depth > 4) box.addView(prose(ctx, DisplayText.of(key, a.opt(i))));
                else any(ctx, box, key, a.opt(i), depth + 1, st, wide);
                target.addView(box, UiKit.matchWrap(i == 0 ? 0 : dp(ctx, 8)));
            }
            return;
        }
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            JSONObject flat = new JSONObject();
            List<String> deep = new ArrayList<>();
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object x = o.opt(k);
                if (x == null || x == JSONObject.NULL) continue;
                if (x instanceof JSONObject || x instanceof JSONArray) deep.add(k);
                else try { flat.put(k, x); } catch (Exception ignored) {}
            }
            if (flat.length() > 0) kvList(ctx, target, flat);
            for (String k : deep) {
                TextView h = text(ctx, Models.humanLabel(k).toUpperCase(java.util.Locale.US), 11.5f, MUT, true);
                h.setLetterSpacing(0.06f);
                h.setPadding(0, dp(ctx, 12), 0, dp(ctx, 6));
                target.addView(h);
                if (depth > 4) target.addView(prose(ctx, DisplayText.of(k, o.opt(k))));
                else any(ctx, target, k, o.opt(k), depth + 1, st, wide);
            }
            return;
        }
        if (v instanceof String && ((String) v).length() > 90) {
            target.addView(prose(ctx, DisplayText.cleanString((String) v)));
            return;
        }
        target.addView(text(ctx, ReportDesign.auto(v, key), 13.5f, INK, false));
    }

    /** Collapsible "More details (N)" card for unknown fields (web rpMore). Null when empty. */
    public static View more(final Context ctx, String title, JSONObject obj, final LaneState st, final boolean wide) {
        if (obj == null) return null;
        final JSONObject clean = new JSONObject();
        Iterator<String> it = obj.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object v = obj.opt(k);
            if (ReportDesign.blank(v)) continue;
            try { clean.put(k, v); } catch (Exception ignored) {}
        }
        if (clean.length() == 0) return null;
        final String id = "more:" + title;
        final LinearLayout c = card(ctx);
        final TextView head = text(ctx, "", 14.5f, NAVY, true);
        head.setClickable(true);
        head.setFocusable(true);
        head.setMinHeight(dp(ctx, 30));
        head.setGravity(Gravity.CENTER_VERTICAL);
        c.addView(head);
        final LinearLayout body = vbox(ctx);
        c.addView(body, top(ctx, 6));
        final String label = title + " (" + clean.length() + ")";
        final Runnable paint = () -> {
            boolean open = st.isOpen(id);
            head.setText((open ? "▾ " : "▸ ") + label);
            head.setContentDescription(label + (open ? ", expanded" : ", collapsed"));
            body.setVisibility(open ? View.VISIBLE : View.GONE);
            if (open && body.getChildCount() == 0) any(ctx, body, "more", clean, 0, st, wide);
        };
        head.setOnClickListener(v -> { st.toggle(id); paint.run(); });
        paint.run();
        return c;
    }

    // ---- interactive table ----------------------------------------------------------------

    public interface RowClick { void on(JSONObject r); }
    public interface RowExtra { View build(JSONObject r); }
    public interface CellView { View build(JSONObject r); }

    public static final class TableOpts {
        public String name = "rows", unit = "rows", placeholder = null, empty = "Nothing to show yet.";
        public Boolean search = null;
        public ReportDesign.Getter filter;
        public String filterName = "Status";
        public List<String[]> extraPills; // {value, label} pills placed before the status pills (e.g. "Open")
        public ReportDesign.TextOf text;
        public RowClick onRow;
        public RowExtra extra;
        public Map<String, CellView> cells = new HashMap<>();
        public String titleKey;
        public String sortCol = "";
        public int sortDir = 1;
        public int limit = 100;
        public String selectedKey; // highlight a row (matching JSON identity)
        public JSONObject selected;
        public boolean stackedAlways = false;
    }

    /** Custom filter function for pills that are not plain equality (e.g. returns "Open"). */
    public interface PillMatch { boolean match(JSONObject r, String value); }

    public static View table(final Context ctx, String id, final List<JSONObject> rows, final List<ReportDesign.Col> cols,
                             final TableOpts o, final LaneState st, final boolean wide) {
        return table(ctx, id, rows, cols, o, st, wide, null);
    }

    public static View table(final Context ctx, String id, final List<JSONObject> rows, final List<ReportDesign.Col> cols,
                             final TableOpts o, final LaneState st, final boolean wide, final PillMatch pillMatch) {
        final LinearLayout wrap = vbox(ctx);
        if (rows.isEmpty()) {
            wrap.addView(muted(ctx, o.empty));
            return wrap;
        }
        final ReportDesign.Query q = st.table(id, o.sortCol, o.sortDir);
        boolean search = o.search != null ? o.search : rows.size() > 6;
        final Runnable[] refresh = new Runnable[1];
        final TextView count = text(ctx, "", 12, MUT2, false);
        count.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        if (search) {
            EditText s = UiKit.input(ctx, o.placeholder != null ? o.placeholder : "Search all columns…");
            s.setBackground(UiKit.roundRect(Color.WHITE, PILL_LINE, dp(ctx, 1.5f), dp(ctx, 12)));
            s.setTextColor(INK);
            s.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
            s.setText(q.q);
            s.setSingleLine(true);
            s.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS);
            s.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
            s.setContentDescription("Search " + o.name);
            wrap.addView(s, UiKit.matchWrap(0));
            s.addTextChangedListener(new TextWatcher() {
                @Override public void beforeTextChanged(CharSequence a, int b, int c, int d) {}
                @Override public void onTextChanged(CharSequence a, int b, int c, int d) {}
                @Override public void afterTextChanged(Editable e) {
                    String v = e.toString();
                    if (v.length() > 100) v = v.substring(0, 100);
                    if (v.equals(q.q)) return;
                    q.q = v;
                    q.limit = o.limit;
                    if (refresh[0] != null) refresh[0].run();
                }
            });
        }
        wrap.addView(count, top(ctx, search ? 6 : 0));
        final LinearLayout pills = vbox(ctx);
        wrap.addView(pills, top(ctx, 6));
        final LinearLayout body = vbox(ctx);
        wrap.addView(body, top(ctx, 8));
        if (q.limit <= 0) q.limit = o.limit;

        refresh[0] = () -> {
            List<JSONObject> base = rows;
            ReportDesign.Getter filter = o.filter;
            List<JSONObject> list;
            if (pillMatch != null && !q.filter.isEmpty()) {
                List<JSONObject> pre = new ArrayList<>();
                for (JSONObject r : rows) if (pillMatch.match(r, q.filter)) pre.add(r);
                String keep = q.filter;
                q.filter = "";
                list = ReportDesign.apply(pre, cols, q, null, o.text);
                q.filter = keep;
            } else {
                list = ReportDesign.apply(base, cols, q, filter, o.text);
            }
            boolean filtered = !q.q.trim().isEmpty() || !q.filter.isEmpty();
            count.setText(ReportDesign.countLine(list.size(), rows.size(), filtered, o.unit));
            buildPills(ctx, pills, rows, o, q, refresh[0], pillMatch);
            buildBody(ctx, body, list, cols, o, q, refresh[0], wide);
        };
        refresh[0].run();
        return wrap;
    }

    private static void buildPills(Context ctx, LinearLayout host, List<JSONObject> rows, TableOpts o,
                                   ReportDesign.Query q, Runnable refresh, PillMatch pm) {
        host.removeAllViews();
        boolean hasFilter = o.filter != null || (o.extraPills != null && !o.extraPills.isEmpty());
        ViewGroup flow = UiKit.flowRow(ctx, 6, 6);
        if (hasFilter) {
            TextView all = pill(ctx, "All  " + Models.fmtNum(rows.size(), 0), q.filter.isEmpty());
            all.setOnClickListener(v -> { q.filter = ""; q.limit = o.limit; refresh.run(); });
            flow.addView(all);
            if (o.extraPills != null) for (final String[] p : o.extraPills) {
                int n = 0;
                for (JSONObject r : rows) if (pm != null && pm.match(r, p[0])) n++;
                TextView t = pill(ctx, p[1] + "  " + Models.fmtNum(n, 0), p[0].equals(q.filter));
                t.setOnClickListener(v -> { q.filter = p[0].equals(q.filter) ? "" : p[0]; q.limit = o.limit; refresh.run(); });
                flow.addView(t);
            }
            for (Map.Entry<String, Integer> e : ReportDesign.filterCounts(rows, o.filter).entrySet()) {
                final String f = e.getKey();
                TextView t = pill(ctx, f + "  " + Models.fmtNum(e.getValue(), 0), f.equals(q.filter));
                t.setOnClickListener(v -> { q.filter = f.equals(q.filter) ? "" : f; q.limit = o.limit; refresh.run(); });
                flow.addView(t);
            }
            host.addView(flow);
        }
    }

    private static String sortArrow(ReportDesign.Query q, ReportDesign.Col c) {
        if (!c.key.equals(q.sortCol)) return " ↕";
        return q.dir > 0 ? " ▲" : " ▼";
    }

    private static int colWidth(Context ctx, ReportDesign.Col c) {
        switch (c.type) {
            case "long": return dp(ctx, 260);
            case "money": case "pct": return dp(ctx, 108);
            case "count": return dp(ctx, 92);
            case "date": return dp(ctx, 116);
            case "status": return dp(ctx, 140);
            default: return dp(ctx, 156);
        }
    }

    private static String titleKey(List<ReportDesign.Col> cols, TableOpts o) {
        if (o.titleKey != null) return o.titleKey;
        for (ReportDesign.Col c : cols) if (("text".equals(c.type) || "auto".equals(c.type)) && !ReportDesign.isStatusKey(c.key)) return c.key;
        return cols.isEmpty() ? "" : cols.get(0).key;
    }

    private static void buildBody(final Context ctx, LinearLayout body, List<JSONObject> list, final List<ReportDesign.Col> cols,
                                  final TableOpts o, final ReportDesign.Query q, final Runnable refresh, boolean wide) {
        body.removeAllViews();
        if (list.isEmpty()) {
            LinearLayout none = hbox(ctx);
            none.setPadding(dp(ctx, 4), dp(ctx, 10), dp(ctx, 4), dp(ctx, 10));
            none.addView(text(ctx, "No rows match.  ", 13, MUT, false));
            TextView clr = pill(ctx, "Clear search & filters", false);
            clr.setOnClickListener(v -> { q.q = ""; q.filter = ""; q.limit = o.limit; refresh.run(); });
            none.addView(clr);
            body.addView(none);
            return;
        }
        int shown = Math.min(list.size(), Math.max(1, q.limit));
        if (wide && !o.stackedAlways) gridView(ctx, body, list.subList(0, shown), cols, o, q, refresh);
        else stackedView(ctx, body, list.subList(0, shown), cols, o, q, refresh);
        if (list.size() > shown) {
            int left = list.size() - shown;
            TextView more = button(ctx, "Show " + Models.fmtNum(Math.min(100, left), 0) + " more of " + Models.fmtNum(left, 0), false);
            more.setOnClickListener(v -> { q.limit += 100; refresh.run(); });
            LinearLayout r = hbox(ctx);
            r.setGravity(Gravity.CENTER_HORIZONTAL);
            r.addView(more);
            body.addView(r, top(ctx, 10));
        }
    }

    private static View cell(Context ctx, JSONObject r, ReportDesign.Col c, TableOpts o, boolean grid) {
        CellView cv = o.cells.get(c.key);
        if (cv != null) return cv.build(r);
        Object v = c.val(r);
        if ("status".equals(c.type) && !ReportDesign.blank(v)) {
            LinearLayout bx = hbox(ctx);
            bx.addView(badge(ctx, ReportDesign.fmt(v, c.type, c.key)));
            return bx;
        }
        String s = ReportDesign.fmt(v, c.type, c.key);
        TextView t = text(ctx, s, grid ? 12.5f : 13, ReportDesign.DASH.equals(s) ? 0xFF94A3B8 : INK, "money".equals(c.type));
        if ("money".equals(c.type) && !ReportDesign.DASH.equals(s)) t.setTextColor(NAVY);
        if (c.numeric()) t.setGravity(Gravity.END);
        if (grid && !"long".equals(c.type)) { t.setMaxLines(2); t.setEllipsize(TextUtils.TruncateAt.END); }
        if (grid && "long".equals(c.type)) { t.setMaxLines(5); t.setEllipsize(TextUtils.TruncateAt.END); }
        return t;
    }

    private static void gridView(final Context ctx, LinearLayout body, List<JSONObject> list, final List<ReportDesign.Col> cols,
                                 final TableOpts o, final ReportDesign.Query q, final Runnable refresh) {
        HorizontalScrollView hs = new HorizontalScrollView(ctx);
        hs.setFillViewport(true);
        hs.setBackground(UiKit.roundRect(Color.WHITE, LINE, dp(ctx, 1), dp(ctx, 10)));
        LinearLayout table = vbox(ctx);
        hs.addView(table);
        int tw = 0;
        for (ReportDesign.Col c : cols) tw += colWidth(ctx, c);
        int actW = o.extra != null ? dp(ctx, 190) : 0;
        tw += actW;
        LinearLayout head = hbox(ctx);
        head.setBackgroundColor(BG2);
        for (final ReportDesign.Col c : cols) {
            TextView h = text(ctx, c.title.toUpperCase(java.util.Locale.US) + sortArrow(q, c), 10.5f,
                    c.key.equals(q.sortCol) ? BLUE : MUT, true);
            h.setLetterSpacing(0.04f);
            h.setSingleLine(true);
            h.setEllipsize(TextUtils.TruncateAt.END);
            h.setGravity(Gravity.CENTER_VERTICAL | (c.numeric() ? Gravity.END : Gravity.START));
            h.setPadding(dp(ctx, 9), dp(ctx, 9), dp(ctx, 9), dp(ctx, 9));
            h.setClickable(true);
            h.setFocusable(true);
            h.setContentDescription("Sort by " + c.title);
            h.setOnClickListener(v -> { ReportDesign.toggleSort(q, c); refresh.run(); });
            head.addView(h, new LinearLayout.LayoutParams(colWidth(ctx, c), ViewGroup.LayoutParams.WRAP_CONTENT));
        }
        if (actW > 0) head.addView(text(ctx, "", 10.5f, MUT, true), new LinearLayout.LayoutParams(actW, 1));
        table.addView(head, new LinearLayout.LayoutParams(tw, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (int i = 0; i < list.size(); i++) {
            final JSONObject r = list.get(i);
            LinearLayout row = hbox(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            boolean sel = o.selected != null && o.selected == r;
            row.setBackgroundColor(sel ? 0xFFE0F2FE : i % 2 == 1 ? ROW_ALT : Color.WHITE);
            for (ReportDesign.Col c : cols) {
                View cv = cell(ctx, r, c, o, true);
                cv.setPadding(dp(ctx, 9), dp(ctx, 8), dp(ctx, 9), dp(ctx, 8));
                if (o.onRow != null && c.key.equals(titleKey(cols, o)) && cv instanceof TextView) {
                    ((TextView) cv).setTextColor(BLUE);
                    ((TextView) cv).setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                }
                row.addView(cv, new LinearLayout.LayoutParams(colWidth(ctx, c), ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            if (actW > 0) {
                View ex = o.extra.build(r);
                LinearLayout ac = hbox(ctx);
                ac.setPadding(dp(ctx, 6), dp(ctx, 4), dp(ctx, 8), dp(ctx, 4));
                if (ex != null) ac.addView(ex);
                row.addView(ac, new LinearLayout.LayoutParams(actW, ViewGroup.LayoutParams.WRAP_CONTENT));
            }
            if (o.onRow != null) {
                row.setClickable(true);
                row.setFocusable(true);
                row.setForeground(UiKit.rippleCard(ctx, Color.TRANSPARENT, Color.TRANSPARENT, 0));
                row.setOnClickListener(v -> o.onRow.on(r));
            }
            table.addView(row, new LinearLayout.LayoutParams(tw, ViewGroup.LayoutParams.WRAP_CONTENT));
            View line = divider(ctx);
            table.addView(line, new LinearLayout.LayoutParams(tw, 1));
        }
        body.addView(hs, UiKit.matchWrap(0));
        if (tw > ctx.getResources().getDisplayMetrics().widthPixels * 0.8f) {
            TextView hint = text(ctx, "↔ Swipe the table for more columns · tap a header to sort", 11.5f, MUT2, false);
            body.addView(hint, top(ctx, 6));
        }
    }

    private static void stackedView(final Context ctx, LinearLayout body, List<JSONObject> list, final List<ReportDesign.Col> cols,
                                    final TableOpts o, final ReportDesign.Query q, final Runnable refresh) {
        // Sort control (the stacked layout has no header row).
        ViewGroup sorts = UiKit.flowRow(ctx, 6, 6);
        TextView sl = text(ctx, "SORT", 10.5f, MUT, true);
        sl.setLetterSpacing(0.06f);
        sl.setPadding(0, dp(ctx, 7), dp(ctx, 2), 0);
        sorts.addView(sl);
        int ns = 0;
        for (final ReportDesign.Col c : cols) {
            if ("long".equals(c.type) || ns >= 6) continue;
            ns++;
            boolean on = c.key.equals(q.sortCol);
            TextView p = pill(ctx, c.title + (on ? (q.dir > 0 ? " ▲" : " ▼") : ""), on);
            p.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            p.setPadding(dp(ctx, 9), dp(ctx, 4), dp(ctx, 9), dp(ctx, 4));
            p.setOnClickListener(v -> { ReportDesign.toggleSort(q, c); refresh.run(); });
            sorts.addView(p);
        }
        body.addView(sorts, UiKit.matchWrap(0));

        LinearLayout box = vbox(ctx);
        box.setBackground(UiKit.roundRect(Color.WHITE, LINE, dp(ctx, 1), dp(ctx, 12)));
        String tk = titleKey(cols, o);
        ReportDesign.Col statusCol = null;
        for (ReportDesign.Col c : cols) if ("status".equals(c.type)) { statusCol = c; break; }
        for (int i = 0; i < list.size(); i++) {
            final JSONObject r = list.get(i);
            LinearLayout item = vbox(ctx);
            boolean sel = o.selected != null && o.selected == r;
            item.setBackgroundColor(sel ? 0xFFE0F2FE : i % 2 == 1 ? ROW_ALT : Color.WHITE);
            item.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));
            LinearLayout top = hbox(ctx);
            ReportDesign.Col tc = null;
            for (ReportDesign.Col c : cols) if (c.key.equals(tk)) tc = c;
            String title = tc != null ? ReportDesign.fmt(tc.val(r), tc.type, tc.key) : "";
            TextView tt = text(ctx, title, 14.5f, o.onRow != null ? BLUE : NAVY, true);
            top.addView(tt, weight(1f));
            if (statusCol != null && !ReportDesign.blank(statusCol.val(r))) {
                View b = cell(ctx, r, statusCol, o, false);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.leftMargin = dp(ctx, 8);
                top.addView(b, lp);
            }
            item.addView(top);
            for (ReportDesign.Col c : cols) {
                if (c == tc || c == statusCol) continue;
                Object v = c.val(r);
                if (ReportDesign.blank(v) && o.cells.get(c.key) == null) continue;
                if ("long".equals(c.type)) {
                    LinearLayout lb = vbox(ctx);
                    lb.setPadding(0, dp(ctx, 5), 0, 0);
                    lb.addView(text(ctx, c.title, 11.5f, MUT2, false));
                    TextView p = text(ctx, ReportDesign.fmt(v, c.type, c.key), 13, INK, false);
                    p.setLineSpacing(dp(ctx, 2), 1f);
                    lb.addView(p);
                    item.addView(lb);
                    continue;
                }
                LinearLayout kvr = hbox(ctx);
                kvr.setGravity(Gravity.TOP);
                kvr.setPadding(0, dp(ctx, 3), 0, 0);
                kvr.addView(text(ctx, c.title, 12, MUT2, false), weight(0.42f));
                View cv = cell(ctx, r, c, o, false);
                LinearLayout w = hbox(ctx);
                w.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
                w.addView(cv);
                if (cv instanceof TextView) ((TextView) cv).setGravity(Gravity.END);
                kvr.addView(w, weight(0.58f));
                item.addView(kvr);
            }
            if (o.extra != null) {
                View ex = o.extra.build(r);
                if (ex != null) item.addView(ex, top(ctx, 8));
            }
            if (o.onRow != null) {
                item.setClickable(true);
                item.setFocusable(true);
                item.setForeground(UiKit.rippleCard(ctx, Color.TRANSPARENT, Color.TRANSPARENT, 0));
                item.setContentDescription("Open " + title);
                item.setOnClickListener(v -> o.onRow.on(r));
            }
            if (i > 0) box.addView(divider(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1));
            box.addView(item, UiKit.matchWrap(0));
        }
        body.addView(box, top(ctx, 8));
    }

    // ---- generic report (web rpGeneric) -------------------------------------------------------

    /** Numbers -> KPI cards, short fields -> Overview, long text -> prose cards, lists -> tables. */
    public static void generic(Context ctx, LinearLayout root, JSONObject x, Set<String> skip, LaneState st, boolean wide) {
        if (x == null) x = new JSONObject();
        List<List<String>> parts = ReportDesign.genericSplit(x, skip);
        List<String> nums = parts.get(0), shorts = parts.get(1), longs = parts.get(2), deep = parts.get(3);
        boolean any = false;
        if (!nums.isEmpty()) {
            List<ReportDesign.Kpi> k = new ArrayList<>();
            for (int i = 0; i < nums.size() && i < 12; i++)
                k.add(new ReportDesign.Kpi(Models.humanLabel(nums.get(i)), ReportDesign.auto(x.opt(nums.get(i)), nums.get(i)), "", i == 0 ? "navy" : "", nums.get(i)));
            add(ctx, root, kpiGrid(ctx, k, wide));
            any = true;
        }
        if (!shorts.isEmpty()) {
            LinearLayout c = section(ctx, "REPORT", "Overview", null);
            JSONObject o = new JSONObject();
            for (String k : shorts) try { o.put(k, x.opt(k)); } catch (Exception ignored) {}
            LinearLayout list = vbox(ctx);
            kvList(ctx, list, o);
            c.addView(list, top(ctx, 6));
            add(ctx, root, c);
            any = true;
        }
        for (String k : longs) {
            LinearLayout c = section(ctx, null, Models.humanLabel(k), null);
            c.addView(prose(ctx, DisplayText.cleanString(x.optString(k))), top(ctx, 6));
            add(ctx, root, c);
            any = true;
        }
        for (String k : deep) {
            Object v = x.opt(k);
            String sub = v instanceof JSONArray ? items(((JSONArray) v).length(), "item") : null;
            LinearLayout c = section(ctx, null, Models.humanLabel(k), sub);
            LinearLayout b = vbox(ctx);
            if (Models.isChartish(k, v)) {
                Models.ChartModel cm = Models.parseChart(Models.humanLabel(k), v, "line");
                if (cm != null) { add(ctx, root, ChartView.buildCard(ctx, cm)); any = true; continue; }
            }
            any(ctx, b, k, v, 0, st, wide);
            c.addView(b, top(ctx, 8));
            add(ctx, root, c);
            any = true;
        }
        if (nums.size() > 12) {
            JSONObject rest = new JSONObject();
            for (int i = 12; i < nums.size(); i++) try { rest.put(nums.get(i), x.opt(nums.get(i))); } catch (Exception ignored) {}
            View m = more(ctx, "More details", rest, st, wide);
            if (m != null) add(ctx, root, m);
        }
        if (!any) {
            LinearLayout c = card(ctx);
            c.addView(muted(ctx, "This report has no fields yet."));
            add(ctx, root, c);
        }
    }

    /** Adds a view with the standard 12dp gap (none for the first child). */
    public static void add(Context ctx, LinearLayout root, View v) {
        if (v == null) return;
        root.addView(v, UiKit.matchWrap(root.getChildCount() == 0 ? 0 : dp(ctx, 12)));
    }

    public static JSONObject without(JSONObject x, Set<String> skip) {
        JSONObject o = new JSONObject();
        if (x == null) return o;
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (skip.contains(k)) continue;
            try { o.put(k, x.opt(k)); } catch (Exception ignored) {}
        }
        return o;
    }

    public static Set<String> set(String... s) {
        Set<String> out = new HashSet<>();
        for (String x : s) out.add(x);
        return out;
    }

    // ---- daily trend chart (web rpTrend) ---------------------------------------------------

    public interface BarTap { void on(int i); }

    /** Stacked daily bars (bots sky, routines emerald, chats amber) on a % axis; tap selects a day. */
    public static final class TrendView extends View {
        final List<ReportDesign.TrendDay> days;
        final List<Double> ticks;
        final double top;
        int sel = -1;
        public BarTap listener;
        final android.graphics.Paint p = new android.graphics.Paint(android.graphics.Paint.ANTI_ALIAS_FLAG);
        final android.graphics.RectF rf = new android.graphics.RectF();
        final float d;

        public TrendView(Context ctx, List<ReportDesign.TrendDay> days) {
            super(ctx);
            this.days = days;
            double max = 0;
            for (ReportDesign.TrendDay x : days) max = Math.max(max, x.total);
            ticks = ReportDesign.niceTicks(Math.max(1, max));
            double t = ticks.get(ticks.size() - 1);
            top = t > 0 ? t : 1;
            d = getResources().getDisplayMetrics().density;
            setContentDescription("Daily usage trend chart. Tap a day for details.");
        }

        private float sp(float v) {
            return TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, v, getResources().getDisplayMetrics());
        }

        @Override
        protected void onDraw(android.graphics.Canvas c) {
            float w = getWidth(), h = getHeight();
            float left = 34 * d, right = w - 4 * d, topY = 16 * d, bottom = h - 22 * d;
            p.setTextSize(sp(9.5f));
            for (Double t : ticks) {
                float y = (float) (bottom - (t / top) * (bottom - topY));
                p.setColor(LINE);
                p.setStrokeWidth(d);
                c.drawLine(left, y, right, y, p);
                p.setColor(MUT2);
                p.setTextAlign(android.graphics.Paint.Align.RIGHT);
                c.drawText(Models.fmtNum(t, 1) + "%", left - 4 * d, y + 3 * d, p);
            }
            int n = days.size();
            if (n == 0) return;
            float slot = (right - left) / n, bw = Math.max(6 * d, Math.min(34 * d, slot * 0.58f));
            for (int k = 0; k < n; k++) {
                ReportDesign.TrendDay x = days.get(k);
                float cx = left + slot * k + slot / 2f;
                if (k == sel) {
                    p.setColor(0x140284C7);
                    rf.set(cx - slot / 2f + d, topY - 12 * d, cx + slot / 2f - d, h - 2 * d);
                    c.drawRoundRect(rf, 6 * d, 6 * d, p);
                }
                float y = bottom;
                double[] parts = {x.bot, x.routines, x.chats};
                int[] cols = {SKY, EM, AMB};
                double sum = x.bot + x.routines + x.chats;
                double scale = sum > 0 ? x.total / sum : 0;
                for (int j = 0; j < 3; j++) {
                    if (parts[j] <= 0) continue;
                    float hh = (float) (parts[j] * scale / top * (bottom - topY));
                    p.setColor(cols[j]);
                    rf.set(cx - bw / 2f, y - hh, cx + bw / 2f, y);
                    c.drawRect(rf, p);
                    y -= hh;
                }
                p.setTextAlign(android.graphics.Paint.Align.CENTER);
                p.setTextSize(sp(9));
                p.setColor(MUT);
                c.drawText(Models.fmtNum(x.total, 1) + "%", cx, y - 3 * d, p);
                p.setTextSize(sp(10));
                p.setColor(k == sel ? BLUE : INK);
                p.setTypeface(k == sel ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                c.drawText(x.label, cx, bottom + 15 * d, p);
                p.setTypeface(Typeface.DEFAULT);
            }
        }

        @android.annotation.SuppressLint("ClickableViewAccessibility")
        @Override
        public boolean onTouchEvent(android.view.MotionEvent e) {
            if (e.getAction() == android.view.MotionEvent.ACTION_DOWN) return true;
            if (e.getAction() == android.view.MotionEvent.ACTION_UP) {
                int n = days.size();
                float left = 34 * d, right = getWidth() - 4 * d;
                if (n == 0 || e.getX() < left) return true;
                int k = (int) Math.min(n - 1, Math.max(0, (e.getX() - left) / ((right - left) / n)));
                sel = sel == k ? -1 : k;
                invalidate();
                if (listener != null) listener.on(sel);
                performClick();
                return true;
            }
            return super.onTouchEvent(e);
        }

        @Override
        public boolean performClick() { return super.performClick(); }
    }
}
