package space.appplayground.app;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.RectF;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextUtils;
import android.text.TextWatcher;
import android.text.style.ReplacementSpan;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.inputmethod.EditorInfo;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Map;

/**
 * PB-275: native Credit Card Max screen. offers_v2 renders the "Rewards Offers
 * Report" Pages/PDF layout (navy header, red warning, 3 KPI tiles, the 4
 * sections in PDF order, collapsible All offers); legacy offers get the same
 * palette with computed KPI tiles. Real-time search + multi-way filters work
 * on both (logic in Offers.java, identical to the web). The search box lives
 * outside the virtualized ListView so typing never loses focus.
 */
public final class OffersScreen {
    private OffersScreen() {}

    // PB-289 v2.6.2: United Day / Light palette (web .rp --ul-*).
    static final int NAVY = 0xFF002244, CREAM = 0xFFF8FAFC, LINE = 0xFFE2E8F0, BLUE_BAR = 0xFF0284C7,
            GREEN_BAR = 0xFF059669, GREEN_HEAD = 0xFF047857, WARN_BG = 0xFFFEF2F2, WARN_FG = 0xFFB91C1C,
            ORANGE_BG = 0xFFFFFBEB, ORANGE_FG = 0xFFB45309, GREEN_BG = 0xFFECFDF5, GREEN_FG = 0xFF047857,
            BLUE_BG = 0xFFF0F9FF, BLUE_FG = 0xFF0369A1, SLATE = 0xFF475569, SLATE_MUTED = 0xFF64748B,
            INK = 0xFF0F172A, BLUE = 0xFF005DAA, BG2 = 0xFFF1F5F9;
    // PB-292: "Shopped before" chip / pill (web .ofchip.ofshop, .ofshopped; --ul-em #059669).
    static final int SHOP_FG = 0xFF047857, SHOP_BG = 0xFFECFDF5, SHOP_LINE = 0xFFA7F3D0, SHOP_ON = 0xFF059669;
    static final String SHOPPED_LABEL = "Shopped before";
    // PB-375: quick filters (web .qbox.qnew violet / .qbox.qpct amber, .qall slate).
    static final int NEW_FG = 0xFF6D28D9, NEW_TEXT = 0xFF5B21B6, NEW_BTN_LINE = 0xFFA78BFA, NEW_LINE = 0xFFC4B5FD,
            NEW_BG = 0xFFFAF5FF, NEW_TAG_BG = 0xFFF5F3FF;
    static final int PCT_FG = 0xFFB45309, PCT_TEXT = 0xFF92400E, PCT_BTN_LINE = 0xFFF59E0B, PCT_LINE = 0xFFFCD34D,
            PCT_BG = 0xFFFFFBEB;
    static final int ALL_ON = 0xFF334155, XL_LINE = 0xFFCBD5E1;
    static final String NEEDS_EARLIER = "Needs an earlier report to compare";

    /** Owner UI state kept by MainActivity across re-renders (refresh, rotation of fold). */
    public static final class State {
        public final Offers.Filter f = new Offers.Filter();
        public boolean filtersOpen = false, allOpen = false, moreOpen = false;
        public String reportKey = null;
        /** PB-375: previous offers_v2 report of the lane (set by the lane screen before build). */
        public Models.ReportRow prev = null;

        /** Reset the filters when a different report is shown. */
        public void follow(String key) {
            if (key == null ? reportKey != null : !key.equals(reportKey)) {
                f.reset();
                filtersOpen = false;
                allOpen = false;
                moreOpen = false;
                reportKey = key;
            }
        }
    }

    // ---- list entries ----------------------------------------------------------
    static final int T_HEAD = 0, T_COLS = 1, T_ROW = 2, T_NOTE = 3, T_EMPTY = 4, T_NONE = 5, T_ALLHEAD = 6, T_MOREHEAD = 7,
            T_STATUS = 8;

    /** PB-375: what the quick-filter status line / row decorations need. */
    static final class Quick {
        boolean canNewest;
        String added = "", prevDay = "";
        Offers.Facets facets;
        List<Offers.Item> items;
    }

    static final class Entry {
        final int type;
        int bar = BLUE_BAR;
        String text = "", sub = "";
        int count = -1;
        Offers.Item item;
        List<String[]> cols;
        boolean alt, open;
        Entry(int type) { this.type = type; }
    }

    private static String txt(JSONObject x, String k) {
        return x == null ? "" : Offers.str(x.opt(k));
    }

    static List<Entry> entries(JSONObject x, boolean v2, List<Offers.Item> items, Offers.Filter f, long ref, State st, boolean wide) {
        return entries(x, v2, items, f, ref, st, wide, null);
    }

    /** PB-375: status line (which quick filters are on, distinct offers · rows, top rate, honest note). */
    static String statusText(Offers.Filter f, Quick qk, List<Offers.Item> list) {
        boolean newOn = f.newest && qk != null && qk.canNewest;
        if (!newOn && !f.toppct) return "";
        List<String> parts = new ArrayList<>();
        if (newOn) parts.add("Newest Added: offers in the " + qk.added + " report that were not in the " + qk.prevDay + " report");
        if (f.toppct) parts.add("Top % Off: percentage-back offers only, highest % first (flat $ back excluded)");
        StringBuilder sb = new StringBuilder(TextUtils.join(" + ", parts));
        sb.append(" — ").append(fmt(Offers.distinctCount(list))).append(" offers · ").append(fmt(list.size())).append(" rows");
        if (f.toppct && !list.isEmpty())
            sb.append(" · top rate ").append(Offers.pctText(list.get(0).pct)).append(" (").append(list.get(0).merchant).append(")");
        if (newOn && f.toppct && qk.items != null) {
            int nRows = 0, nPct = 0;
            for (Offers.Item i : qk.items) if (i.newest) { nRows++; if (i.pct != null) nPct++; }
            sb.append('\n').append(nPct == nRows
                    ? "All " + fmt(qk.facets.newestOffers) + " newest offers happen to be % offers, so turning on Top % Off keeps every one of them and only ranks them by %."
                    : fmt(nRows - nPct) + " newest rows are flat $ offers and are hidden by Top % Off.");
        }
        return sb.toString();
    }

    static List<Entry> entries(JSONObject x, boolean v2, List<Offers.Item> items, Offers.Filter f, long ref, State st, boolean wide,
                               Quick qk) {
        List<Entry> out = new ArrayList<>();
        if (items.isEmpty()) {
            Entry e = new Entry(T_EMPTY);
            e.text = "No offers in this report yet.";
            out.add(e);
            if (v2) addRedemptions(out, x, f);
            return out;
        }
        List<Offers.Item> list = Offers.filter(items, f, ref);
        boolean active = f.active();
        String status = statusText(f, qk, list);
        if (!status.isEmpty()) {
            Entry se = new Entry(T_STATUS);
            se.text = status;
            out.add(se);
        }
        if (list.isEmpty()) {
            out.add(new Entry(T_NONE));
            return out;
        }
        if (!v2) {
            addSection(out, null, "All active offers", BLUE_BAR, list, Offers.columns(list, null), null, wide);
            return out;
        }
        for (Offers.Section s : Offers.SECTIONS) {
            if ("alloffers".equals(s.id) || x == null || x.optJSONArray(s.key) == null) continue;
            List<Offers.Item> rows = new ArrayList<>();
            for (Offers.Item i : list) if (s.id.equals(i.sec)) rows.add(i);
            if (active && rows.isEmpty()) continue;
            String note = s.note != null && (f.sec.isEmpty() || f.sec.equals(s.id)) ? txt(x, s.note) : "";
            addSection(out, s, s.title, BLUE_BAR, rows, Offers.columns(rows, s), note, wide);
        }
        addRedemptions(out, x, f);
        if (x != null && x.optJSONArray("all_offers") != null) {
            List<Offers.Item> rows = new ArrayList<>();
            for (Offers.Item i : list) if ("alloffers".equals(i.sec)) rows.add(i);
            if (!active || !rows.isEmpty()) {
                Entry h = new Entry(T_ALLHEAD);
                h.text = "All Active Cashback Offers";
                h.count = rows.size();
                h.open = st.allOpen || "alloffers".equals(f.sec) || (active && !rows.isEmpty());
                out.add(h);
                if (h.open) addRows(out, rows, Offers.columns(rows, null), BLUE_BAR, wide, "No offers listed.");
            }
        }
        return out;
    }

    private static void addRedemptions(List<Entry> out, JSONObject x, Offers.Filter f) {
        String red = txt(x, "redemptions_note"), src = txt(x, "source_footer");
        if (!f.sec.isEmpty() || !f.q.trim().isEmpty() || (red.isEmpty() && src.isEmpty())) return;
        Entry h = new Entry(T_HEAD);
        h.bar = GREEN_BAR;
        h.text = "Redemptions & credits — prior snapshot only";
        out.add(h);
        if (!red.isEmpty()) { Entry n = new Entry(T_NOTE); n.bar = GREEN_BAR; n.text = red; out.add(n); }
        if (!src.isEmpty()) { Entry n = new Entry(T_NOTE); n.bar = GREEN_BAR; n.text = src; n.sub = "src"; out.add(n); }
    }

    private static void addSection(List<Entry> out, Offers.Section s, String title, int bar, List<Offers.Item> rows,
                                   List<String[]> cols, String note, boolean wide) {
        Entry h = new Entry(T_HEAD);
        h.bar = bar;
        h.text = title;
        h.count = rows.size();
        out.add(h);
        addRows(out, rows, cols, bar, wide, "No offers in this section.");
        if (note != null && !note.isEmpty()) {
            Entry n = new Entry(T_NOTE);
            n.bar = bar;
            n.text = note;
            out.add(n);
        }
    }

    private static void addRows(List<Entry> out, List<Offers.Item> rows, List<String[]> cols, int bar, boolean wide, String empty) {
        if (rows.isEmpty()) {
            Entry e = new Entry(T_EMPTY);
            e.bar = bar;
            e.text = empty;
            out.add(e);
            return;
        }
        if (wide) {
            Entry c = new Entry(T_COLS);
            c.bar = bar;
            c.cols = cols;
            out.add(c);
        }
        for (int i = 0; i < rows.size(); i++) {
            Entry r = new Entry(T_ROW);
            r.bar = bar;
            r.item = rows.get(i);
            r.cols = cols;
            r.alt = i % 2 == 1;
            out.add(r);
        }
    }

    // ---- screen ------------------------------------------------------------------
    public static View build(final Context ctx, final Models.ReportRow row, String today, final boolean wide, final State st) {
        return build(ctx, row, today, wide, st, null);
    }

    /** PB-289: laneHeader (United-style header strip + archive) is the first list header. */
    public static View build(final Context ctx, final Models.ReportRow row, String today, final boolean wide, final State st,
                             View laneHeader) {
        return build(ctx, row, today, wide, st, laneHeader, null);
    }

    /** PB-291: footer (the universal "Comment / Request Bot Update" card) is the last list footer. */
    public static View build(final Context ctx, final Models.ReportRow row, String today, final boolean wide, final State st,
                             View laneHeader, View footer) {
        return build(ctx, row, today, wide, st, laneHeader, footer, st.prev);
    }

    /** PB-375: prev = Offers.previousV2(laneRows, row), the offers_v2 report "Newest Added" diffs against. */
    public static View build(final Context ctx, final Models.ReportRow row, String today, final boolean wide, final State st,
                             View laneHeader, View footer, Models.ReportRow prev) {
        st.follow(row != null ? row.key : null);
        final JSONObject x = row != null && row.data != null ? row.data : new JSONObject();
        final boolean v2 = row != null && Offers.isV2(row.reportType);
        final java.util.Set<String> prevKeys = v2 && prev != null ? Offers.previousKeys(prev.data) : null;
        final List<Offers.Item> items = Offers.items(x, v2 ? Offers.V2 : Offers.LEGACY, prevKeys);
        final long ref = Offers.refDay(v2 ? x : null, today);
        final Offers.Facets facets = prevKeys == null ? Offers.facets(items, x) : Offers.facets(items, x, prevKeys);
        final Offers.Filter f = st.f;
        if (!facets.canNewest) f.newest = false;
        final Quick qk = new Quick();
        qk.canNewest = facets.canNewest;
        qk.facets = facets;
        qk.items = items;
        String asOf = txt(x, "as_of");
        qk.added = Models.fmtDay(asOf.isEmpty() ? Models.dateOf(row) : asOf);
        qk.prevDay = prev != null ? Models.fmtDay(Models.dateOf(prev)) : "";

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);

        // Fixed search bar (outside the ListView: focus is never lost while typing).
        LinearLayout bar = UiKit.card(ctx, 10);
        bar.setBackground(UiKit.roundRect(Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 16)));
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        final EditText search = UiKit.input(ctx, "Search merchant, offer, card, issuer, Quicken…");
        search.setSingleLine(true);
        search.setImeOptions(EditorInfo.IME_ACTION_SEARCH);
        search.setContentDescription("Search offers");
        search.setText(f.q);
        top.addView(search, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        bar.addView(top);

        // PB-292: "Shopped before (N)" toggle, always one tap away in the fixed bar (hidden without history).
        // Folded (narrow): its own row under the search box; unfolded (wide): right of the search box
        // (the search field takes the flexible width, so the count / Filters / Reset row is unchanged).
        final Button shopBtn = facets.hasShopped ? chipButton(ctx, shopChipText(facets.shopped), false) : null;
        if (shopBtn != null && wide) {
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            slp.leftMargin = UiKit.dp(ctx, 8);
            top.addView(shopBtn, slp);
        }
        if (shopBtn != null && !wide) {
            LinearLayout shopRow = new LinearLayout(ctx);
            shopRow.setOrientation(LinearLayout.HORIZONTAL);
            shopRow.setGravity(Gravity.CENTER_VERTICAL);
            shopRow.setPadding(0, UiKit.dp(ctx, 8), 0, 0);
            shopRow.addView(shopBtn);
            bar.addView(shopRow);
        }

        // PB-375: one fixed-bar row, always visible: "All" + two separate bordered boxes
        // (violet Newest Added, amber Top % Off). Cover (<520dp): two equal-width boxes,
        // count on a second line inside each button.
        LinearLayout quick = new LinearLayout(ctx);
        quick.setOrientation(LinearLayout.HORIZONTAL);
        quick.setGravity(Gravity.CENTER_VERTICAL);
        quick.setPadding(0, UiKit.dp(ctx, 8), 0, 0);
        final Button allBtn = chipButton(ctx, "All", false);
        quick.addView(allBtn);
        final Button newBtn = quickButton(ctx);
        final Button pctBtn = quickButton(ctx);
        LinearLayout newBox = quickBox(ctx, NEW_LINE, NEW_BG), pctBox = quickBox(ctx, PCT_LINE, PCT_BG);
        newBox.addView(newBtn, wide ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        pctBox.addView(pctBtn, wide ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                : new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        for (LinearLayout b : new LinearLayout[]{newBox, pctBox}) {
            LinearLayout.LayoutParams qlp = wide
                    ? new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT)
                    : new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            qlp.leftMargin = UiKit.dp(ctx, wide ? 8 : 6);
            quick.addView(b, qlp);
        }
        newBtn.setEnabled(facets.canNewest);
        bar.addView(quick);

        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setPadding(0, UiKit.dp(ctx, 8), 0, 0);
        final TextView count = new TextView(ctx);
        count.setTextColor(Color.WHITE);
        count.setTypeface(Typeface.DEFAULT_BOLD);
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        count.setBackground(UiKit.roundRect(BLUE, BLUE, 0, UiKit.dp(ctx, 14)));
        count.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 5), UiKit.dp(ctx, 11), UiKit.dp(ctx, 5));
        count.setContentDescription("Filtered count");
        row2.addView(count);
        // PB-375: distinct-offer label next to the count (wide screens only).
        final TextView countD = new TextView(ctx);
        countD.setTextColor(SLATE);
        countD.setTypeface(Typeface.DEFAULT_BOLD);
        countD.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        countD.setPadding(UiKit.dp(ctx, 8), 0, 0, 0);
        countD.setSingleLine(true);
        if (wide) row2.addView(countD);
        View spacer = new View(ctx);
        row2.addView(spacer, new LinearLayout.LayoutParams(0, 1, 1f));
        final Button filtersBtn = chipButton(ctx, "", false);
        row2.addView(filtersBtn);
        Button reset = chipButton(ctx, "Reset", false);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = UiKit.dp(ctx, 6);
        row2.addView(reset, rlp);
        bar.addView(row2);

        final LinearLayout panel = new LinearLayout(ctx);
        panel.setOrientation(LinearLayout.VERTICAL);
        panel.setPadding(0, UiKit.dp(ctx, 6), 0, 0);
        bar.addView(panel);
        container.addView(bar, UiKit.matchWrap(0));

        // Virtualized list with the report header as list headers.
        final ListView lv = new ListView(ctx);
        lv.setDivider(new ColorDrawable(Color.TRANSPARENT));
        lv.setDividerHeight(0);
        lv.setClipToPadding(false);
        lv.setPadding(0, UiKit.dp(ctx, 8), 0, UiKit.dp(ctx, 24));
        lv.setItemsCanFocus(true);
        if (laneHeader != null) lv.addHeaderView(spaced(ctx, laneHeader, 0), null, false);
        for (View h : headerViews(ctx, row, x, v2, items, ref, wide)) lv.addHeaderView(h, null, false);
        final List<Entry> data = new ArrayList<>();
        final Adapter adapter = new Adapter(ctx, data, ref, wide);
        adapter.added = qk.added;
        final Runnable[] refresh = new Runnable[1];
        final Runnable[] buildPanelRef = new Runnable[1];
        adapter.onToggleAll = () -> { st.allOpen = !st.allOpen; refresh[0].run(); };
        adapter.onReset = () -> { f.reset(); search.setText(""); if (buildPanelRef[0] != null) buildPanelRef[0].run(); refresh[0].run(); };
        if (footer != null) {
            // Typing in the footer card must not lose focus to the list.
            lv.setDescendantFocusability(ViewGroup.FOCUS_AFTER_DESCENDANTS);
            lv.addFooterView(footer, null, false);
        }
        lv.setAdapter(adapter);
        container.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        refresh[0] = () -> {
            data.clear();
            data.addAll(entries(x, v2, items, f, ref, st, wide, qk));
            List<Offers.Item> shownList = Offers.filter(items, f, ref);
            int shown = shownList.size();
            count.setText(Offers.showing(shown, items.size()));
            boolean newOn = f.newest && facets.canNewest;
            adapter.showNew = newOn;
            adapter.showPct = f.toppct;
            countD.setText(newOn || f.toppct
                    ? fmt(Offers.distinctCount(shownList)) + (newOn && f.toppct ? " new % offers" : newOn ? " new offers" : " % offers")
                    + " · " + fmt(shown) + " rows" : "");
            countD.setVisibility(newOn || f.toppct ? View.VISIBLE : View.GONE);
            boolean anyQuick = newOn || f.toppct;
            styleAllChip(ctx, allBtn, !anyQuick);
            allBtn.setContentDescription("All, clear Newest Added and Top % Off, " + (anyQuick ? "off" : "on"));
            String newCount = facets.canNewest
                    ? (wide ? fmt(facets.newestOffers) + " new offers · " + fmt(facets.newestRows) + " rows" : fmt(facets.newestOffers) + " new offers")
                    : "—";
            newBtn.setText(quickText(ctx, "NEW", "Newest Added", newCount, wide, newOn, NEW_FG, NEW_LINE, NEW_TAG_BG));
            styleNewChip(ctx, newBtn, newOn, facets.canNewest);
            newBtn.setContentDescription(facets.canNewest
                    ? "Newest Added, " + fmt(facets.newestOffers) + " new offers, " + fmt(facets.newestRows) + " rows, not in the "
                    + qk.prevDay + " report, " + (newOn ? "on" : "off")
                    : "Newest Added, unavailable, " + NEEDS_EARLIER + ", off");
            String pctCount = wide ? fmt(facets.pctOffers) + " % offers · " + fmt(facets.pctRows) + " rows" : fmt(facets.pctOffers) + " % offers";
            pctBtn.setText(quickText(ctx, "%", "Top % Off", pctCount, wide, f.toppct, PCT_FG, PCT_LINE, PCT_BG));
            stylePctChip(ctx, pctBtn, f.toppct);
            pctBtn.setContentDescription("Top % Off, " + fmt(facets.pctOffers) + " percentage offers, " + fmt(facets.pctRows)
                    + " rows, highest percent first, " + (f.toppct ? "on" : "off"));
            int n = activeFilterCount(f);
            filtersBtn.setText((st.filtersOpen ? "Filters ▴" : "Filters ▾") + (n > 0 ? " (" + n + ")" : ""));
            styleChip(ctx, filtersBtn, n > 0);
            if (shopBtn != null) {
                styleShopChip(ctx, shopBtn, f.shopped);
                shopBtn.setContentDescription(shopChipText(facets.shopped) + ", only vendors you shopped at previously, "
                        + (f.shopped ? "on" : "off"));
            }
            adapter.notifyDataSetChanged();
        };
        final Runnable[] buildPanel = new Runnable[1];
        buildPanel[0] = () -> {
            panel.removeAllViews();
            panel.setVisibility(st.filtersOpen ? View.VISIBLE : View.GONE);
            if (!st.filtersOpen) return;
            if (v2 && facets.sections.size() > 1) {
                List<String[]> o = new ArrayList<>();
                o.add(new String[]{"", "All"});
                for (String id : facets.sections) o.add(new String[]{id, Offers.section(id).chip});
                panel.addView(chipGroup(ctx, "Section", o, f.sec, v -> { f.sec = v; buildPanel[0].run(); refresh[0].run(); }));
            }
            if (facets.issuers.size() + (facets.other ? 1 : 0) > 1 || !f.issuer.isEmpty()) {
                List<String[]> o = new ArrayList<>();
                o.add(new String[]{"", "All"});
                for (String i : facets.issuers) o.add(new String[]{i, i});
                if (facets.other) o.add(new String[]{"Other", "Other"});
                panel.addView(chipGroup(ctx, "Issuer", o, f.issuer, v -> { f.issuer = v; buildPanel[0].run(); refresh[0].run(); }));
            }
            List<String[]> eo = new ArrayList<>();
            eo.add(new String[]{"", "All"});
            eo.add(new String[]{"7", "Expiring ≤7d"});
            eo.add(new String[]{"30", "Expiring ≤30d"});
            eo.add(new String[]{"none", "No expiry"});
            panel.addView(chipGroup(ctx, "Expiry", eo, f.exp, v -> { f.exp = v; buildPanel[0].run(); refresh[0].run(); }));
            if (!facets.cards.isEmpty())
                panel.addView(spinner(ctx, "Card", "All cards", facets.cards, f.card, v -> { f.card = v; refresh[0].run(); }));
            if (facets.categories.size() > 1)
                panel.addView(spinner(ctx, "Category", "All categories", facets.categories, f.category, v -> { f.category = v; refresh[0].run(); }));
            if (facets.statuses.size() > 1)
                panel.addView(spinner(ctx, "Status", "All statuses", facets.statuses, f.status, v -> { f.status = v; refresh[0].run(); }));
            List<String> sortLabels = new ArrayList<>();
            final String[] sortKeys = {"", "soon", "value", "az"};
            sortLabels.add(v2 ? "PDF order" : "Default order");
            sortLabels.add("Soonest expiring");
            sortLabels.add("Highest value");
            sortLabels.add("Merchant A–Z");
            View sortView = sortSpinner(ctx, sortLabels, sortKeys, f.sort, v -> { f.sort = v; refresh[0].run(); });
            // PB-375: Top % Off takes over the order; the chosen Sort is kept and applies again after.
            if (f.toppct) {
                setTreeEnabled(sortView, false);
                sortView.setAlpha(0.55f);
            }
            panel.addView(sortView);
            if (f.toppct) {
                TextView sn = new TextView(ctx);
                sn.setText("Top % Off is on — ranked highest % first");
                sn.setTextColor(PCT_FG);
                sn.setTypeface(Typeface.DEFAULT_BOLD);
                sn.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                sn.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
                panel.addView(sn);
            }
            if (facets.quicken) {
                CheckBox cb = new CheckBox(ctx);
                cb.setText("Quicken matched only");
                cb.setTextColor(NAVY);
                cb.setChecked(f.quicken);
                cb.setOnCheckedChangeListener((b, on) -> { f.quicken = on; refresh[0].run(); });
                panel.addView(cb, UiKit.matchWrap(UiKit.dp(ctx, 4)));
            }
        };
        if (shopBtn != null) shopBtn.setOnClickListener(v -> { f.shopped = !f.shopped; refresh[0].run(); });
        // PB-375: All clears only the two quick toggles; Reset (below) clears everything incl. both.
        allBtn.setOnClickListener(v -> { f.newest = false; f.toppct = false; buildPanel[0].run(); refresh[0].run(); });
        newBtn.setOnClickListener(v -> { if (!facets.canNewest) return; f.newest = !f.newest; refresh[0].run(); });
        pctBtn.setOnClickListener(v -> { f.toppct = !f.toppct; buildPanel[0].run(); refresh[0].run(); });
        filtersBtn.setOnClickListener(v -> { st.filtersOpen = !st.filtersOpen; buildPanel[0].run(); refresh[0].run(); });
        reset.setOnClickListener(v -> {
            f.reset();
            search.setText("");
            buildPanel[0].run();
            refresh[0].run();
        });
        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                String q = s.toString();
                if (q.equals(f.q)) return;
                f.q = q;
                refresh[0].run();
            }
        });
        buildPanelRef[0] = buildPanel[0];
        buildPanel[0].run();
        refresh[0].run();
        return container;
    }

    private static void setTreeEnabled(View v, boolean on) {
        v.setEnabled(on);
        if (v instanceof ViewGroup) {
            ViewGroup g = (ViewGroup) v;
            for (int i = 0; i < g.getChildCount(); i++) setTreeEnabled(g.getChildAt(i), on);
        }
    }

    // ---- PB-375 quick-filter widgets -------------------------------------------------
    /** A separate 1px bordered box (web .qbox) holding one quick-filter button. */
    static LinearLayout quickBox(Context ctx, int line, int bg) {
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(LinearLayout.HORIZONTAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(UiKit.roundRect(bg, line, UiKit.dp(ctx, 1), UiKit.dp(ctx, 6)));
        int p = UiKit.dp(ctx, 3);
        b.setPadding(p, p, p, p);
        return b;
    }

    static Button quickButton(Context ctx) {
        Button b = new Button(ctx);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        b.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 4), UiKit.dp(ctx, 8), UiKit.dp(ctx, 4));
        b.setMinHeight(UiKit.dp(ctx, 34));
        b.setMinimumHeight(UiKit.dp(ctx, 34));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setStateListAnimator(null);
        return b;
    }

    /** "[NEW] Newest Added  7 new offers · 15 rows" (cover: the count on a second line). */
    static CharSequence quickText(Context ctx, String tag, String name, String countText, boolean wide, boolean on,
                                  int fg, int line, int tagBg) {
        SpannableStringBuilder sb = new SpannableStringBuilder();
        sb.append(tag);
        sb.setSpan(on ? new PillSpan(ctx, Color.WHITE, Color.WHITE, fg, 10f, false)
                : new PillSpan(ctx, tagBg, line, fg, 10f, false), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(' ').append(name);
        int a = sb.length();
        sb.append(wide ? "  " : "\n").append(countText);
        sb.setSpan(new android.text.style.StyleSpan(Typeface.NORMAL), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.setSpan(new android.text.style.RelativeSizeSpan(wide ? 1f : 0.92f), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        return sb;
    }

    /** Newest Added: violet (web .qnew .qbtn). Disabled (no earlier report) = faded. */
    static void styleNewChip(Context ctx, Button b, boolean on, boolean enabled) {
        b.setTextColor(on ? Color.WHITE : NEW_TEXT);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setBackground(UiKit.roundRect(on ? NEW_FG : Color.WHITE, on ? NEW_FG : NEW_BTN_LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 4)));
        b.setAlpha(enabled ? 1f : 0.55f);
    }

    /** Top % Off: amber (web .qpct .qbtn). */
    static void stylePctChip(Context ctx, Button b, boolean on) {
        b.setTextColor(on ? Color.WHITE : PCT_TEXT);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setBackground(UiKit.roundRect(on ? PCT_FG : Color.WHITE, on ? PCT_FG : PCT_BTN_LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 4)));
    }

    /** "All" (web .qall): slate when neither quick filter is on. */
    static void styleAllChip(Context ctx, Button b, boolean on) {
        b.setTextColor(on ? Color.WHITE : SLATE);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setStateListAnimator(null);
        b.setBackground(UiKit.roundRect(on ? ALL_ON : Color.WHITE, on ? ALL_ON : XL_LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 6)));
    }

    /** Offer text with an amber "50%" badge in front while Top % Off is on (web .ofpct). */
    static CharSequence offerText(Context ctx, Offers.Item it, boolean showPct) {
        String o = it.offer.isEmpty() ? "—" : it.offer;
        if (!showPct || it.pct == null) return o;
        SpannableStringBuilder sb = new SpannableStringBuilder(Offers.pctText(it.pct));
        sb.setSpan(new PillSpan(ctx, PCT_BG, PCT_BTN_LINE, PCT_TEXT, 12f, false), 0, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        sb.append(' ').append(o);
        return sb;
    }

    static int activeFilterCount(Offers.Filter f) {
        int n = 0;
        for (String v : new String[]{f.sec, f.issuer, f.card, f.exp, f.sort, f.category, f.status}) if (!v.isEmpty()) n++;
        if (f.quicken) n++;
        return n;
    }

    // ---- header: title, warning, KPI tiles ------------------------------------
    private static List<View> headerViews(Context ctx, Models.ReportRow row, JSONObject x, boolean v2,
                                          List<Offers.Item> items, long ref, boolean wide) {
        List<View> out = new ArrayList<>();
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.VERTICAL);
        GradientDrawable hb = UiKit.roundRect(Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 14));
        head.setBackground(hb);
        int p = UiKit.dp(ctx, 14);
        head.setPadding(p, p, p, p);
        head.addView(ReportKit.eyebrow(ctx, v2 ? "REWARDS OFFERS" : "CARD-LINKED OFFERS"));
        TextView title = new TextView(ctx);
        title.setText(v2 ? orDefault(txt(x, "title"), "Rewards Offers Report") : "Credit Card Max offers");
        title.setTextColor(NAVY);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, wide ? 19 : 17);
        title.setPadding(0, UiKit.dp(ctx, 3), 0, UiKit.dp(ctx, 3));
        head.addView(title);
        TextView sub = new TextView(ctx);
        sub.setText(v2 ? orDefault(txt(x, "subtitle"), Offers.DEFAULT_SUBTITLE) : "Card-linked offers · legacy table view");
        sub.setTextColor(SLATE);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
        head.addView(sub);
        List<String> meta = new ArrayList<>();
        if (v2) {
            String asOf = txt(x, "as_of");
            if (!asOf.isEmpty()) meta.add("As of " + (asOf.matches("\\d{4}-\\d{2}-\\d{2}") ? Models.fmtDay(asOf) : asOf));
            if (!txt(x, "pull_note").isEmpty()) meta.add(txt(x, "pull_note"));
            if (!txt(x, "generated_note").isEmpty()) meta.add(txt(x, "generated_note"));
        } else if (row != null) {
            meta.add("Report " + Models.fmtDay(Models.dateOf(row)));
        }
        if (!meta.isEmpty()) {
            TextView m = new TextView(ctx);
            m.setText(TextUtils.join("  ·  ", meta));
            m.setTextColor(SLATE_MUTED);
            m.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            m.setPadding(0, UiKit.dp(ctx, 5), 0, 0);
            head.addView(m);
        }
        out.add(spaced(ctx, head, 0));

        if (v2 && !txt(x, "warning_note").isEmpty()) {
            LinearLayout w = new LinearLayout(ctx);
            w.setOrientation(LinearLayout.VERTICAL);
            w.setBackground(UiKit.roundRect(0xFFFFFBEB, 0xFFFDE68A, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
            w.setPadding(p, UiKit.dp(ctx, 11), p, UiKit.dp(ctx, 11));
            TextView wt = new TextView(ctx);
            wt.setText("HEADS UP");
            wt.setTextColor(0xFFB45309);
            wt.setTypeface(Typeface.DEFAULT_BOLD);
            wt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            wt.setLetterSpacing(0.08f);
            w.addView(wt);
            TextView wb = new TextView(ctx);
            wb.setText(txt(x, "warning_note"));
            wb.setTextColor(0xFF92400E);
            wb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            wb.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
            w.addView(wb);
            out.add(spaced(ctx, w, 10));
        }

        // PB-289: summary tiles are United-style KPI cards (counts are plain integers).
        List<ReportDesign.Kpi> kpis = ReportDesign.cardsKpis(x, v2, v2 ? null : Offers.legacyKpis(items, ref));
        if (!kpis.isEmpty()) out.add(spaced(ctx, ReportKit.kpiGrid(ctx, kpis, wide), 12));
        // Unknown top-level fields: one collapsed "More" card (never a raw dump).
        if (x != null) {
            final List<String> keys = new ArrayList<>();
            Iterator<String> it = x.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = x.opt(k);
                if ((v2 ? Offers.V2_TOP.contains(k) : "offers".equals(k) || "shopped_merchants".equals(k)) || v == null || v == JSONObject.NULL || "".equals(v)) continue;
                keys.add(k);
            }
            if (!keys.isEmpty()) {
                JSONObject rest = new JSONObject();
                for (String k : keys) try { rest.put(k, x.opt(k)); } catch (Exception ignored) {}
                View more = ReportKit.more(ctx, "More details", rest, ReportKit.state("cards-more", row), wide);
                if (more != null) out.add(spaced(ctx, more, 12));
            }
        }
        return out;
    }

    private static View spaced(Context ctx, View v, int topDp) {
        LinearLayout wrap = new LinearLayout(ctx);
        wrap.setOrientation(LinearLayout.VERTICAL);
        wrap.setPadding(0, UiKit.dp(ctx, topDp), 0, 0);
        wrap.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return wrap;
    }

    private static String orDefault(String s, String d) { return s == null || s.isEmpty() ? d : s; }

    private static String fmt(int n) { return String.format(java.util.Locale.US, "%,d", n); }

    private static String nice(Object v) {
        if (v instanceof Number) {
            double d = ((Number) v).doubleValue();
            return d == Math.rint(d) ? String.format(java.util.Locale.US, "%,d", (long) d) : Models.fmtNum(d, 2);
        }
        return Offers.str(v);
    }

    private static View tile(Context ctx, int bg, int fg, String value, String label) {
        LinearLayout t = new LinearLayout(ctx);
        t.setOrientation(LinearLayout.VERTICAL);
        t.setBackground(UiKit.roundRect(bg, 0x0D000000, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
        int p = UiKit.dp(ctx, 12);
        t.setPadding(p, p, p, p);
        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextColor(fg);
        v.setTypeface(Typeface.DEFAULT_BOLD);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, value.length() > 9 ? 16 : 22);
        t.addView(v);
        TextView l = new TextView(ctx);
        l.setText(label);
        l.setTextColor(fg);
        l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        l.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
        t.addView(l);
        t.setContentDescription(label + ": " + value);
        return t;
    }

    // ---- filter widgets ------------------------------------------------------------
    interface Pick { void on(String v); }

    static Button chipButton(Context ctx, String text, boolean on) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f);
        b.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 4), UiKit.dp(ctx, 11), UiKit.dp(ctx, 4));
        b.setMinHeight(UiKit.dp(ctx, 34));
        b.setMinimumHeight(UiKit.dp(ctx, 34));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        styleChip(ctx, b, on);
        return b;
    }

    static void styleChip(Context ctx, Button b, boolean on) {
        b.setTextColor(on ? Color.WHITE : NAVY);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setStateListAnimator(null);
        b.setBackground(UiKit.roundRect(on ? BLUE : Color.WHITE, on ? BLUE : 0xFFCBD5E1, UiKit.dp(ctx, 1), UiKit.dp(ctx, 16)));
    }

    static String shopChipText(int n) { return SHOPPED_LABEL + " (" + fmt(n) + ")"; }

    /** PB-292: same size/shape as the other chips; green Day/Light accent (web .ofchip.ofshop). */
    static void styleShopChip(Context ctx, Button b, boolean on) {
        b.setTextColor(on ? Color.WHITE : SHOP_FG);
        b.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        b.setStateListAnimator(null);
        b.setBackground(UiKit.roundRect(on ? SHOP_ON : Color.WHITE, on ? SHOP_ON : SHOP_LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 16)));
    }

    /** Merchant name plus a subtle "Shopped before" pill when the row matches (web .ofshopped). */
    static CharSequence merchantText(Context ctx, Offers.Item it, String more) {
        return merchantText(ctx, it, more, false, "");
    }

    /** PB-375: plus a violet NEW pill and an "Added <as_of>" line while Newest Added is on. */
    static CharSequence merchantText(Context ctx, Offers.Item it, String more, boolean showNew, String added) {
        SpannableStringBuilder sb = new SpannableStringBuilder(it.merchant.isEmpty() ? "—" : it.merchant);
        boolean isNew = showNew && it.newest;
        if (isNew) {
            sb.append(' ');
            int a = sb.length();
            sb.append("NEW");
            sb.setSpan(new PillSpan(ctx, NEW_FG, NEW_FG, Color.WHITE, 10f, false), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (it.shopped) {
            sb.append(' ');
            int a = sb.length();
            sb.append(SHOPPED_LABEL);
            sb.setSpan(new PillSpan(ctx), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (isNew && added != null && !added.isEmpty()) {
            sb.append('\n');
            int a = sb.length();
            sb.append("Added ").append(added);
            sb.setSpan(new android.text.style.ForegroundColorSpan(NEW_FG), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
            sb.setSpan(new android.text.style.RelativeSizeSpan(0.85f), a, sb.length(), Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
        }
        if (more != null && !more.isEmpty()) sb.append('\n').append(more);
        return sb;
    }

    /** Rounded green pill drawn in-line (never breaks inside; the line can wrap before it). */
    static final class PillSpan extends ReplacementSpan {
        final float textPx, padH, padV, gap, stroke;
        final int bgColor, lineColor, fgColor;
        final boolean round;

        PillSpan(Context ctx) {
            this(ctx, SHOP_BG, SHOP_LINE, SHOP_FG, 10.5f, true);
        }

        /** PB-375: colored variant (violet NEW pill, amber % badge / tag); round=false = 3dp corners. */
        PillSpan(Context ctx, int bg, int line, int fg, float sp, boolean round) {
            textPx = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, ctx.getResources().getDisplayMetrics());
            padH = UiKit.dp(ctx, round ? 7 : 5);
            padV = UiKit.dp(ctx, 1.5f);
            gap = UiKit.dp(ctx, 2);
            stroke = UiKit.dp(ctx, 1);
            bgColor = bg;
            lineColor = line;
            fgColor = fg;
            this.round = round;
        }

        private Paint pillPaint(Paint base) {
            Paint p = new Paint(base);
            p.setTextSize(textPx);
            p.setTypeface(Typeface.DEFAULT_BOLD);
            p.setFakeBoldText(false);
            return p;
        }

        @Override
        public int getSize(Paint paint, CharSequence text, int start, int end, Paint.FontMetricsInt fm) {
            return Math.round(gap + padH * 2 + pillPaint(paint).measureText(text, start, end) + stroke);
        }

        @Override
        public void draw(Canvas c, CharSequence text, int start, int end, float x, int top, int y, int bottom, Paint paint) {
            Paint p = pillPaint(paint);
            float w = p.measureText(text, start, end);
            Paint.FontMetrics fm = p.getFontMetrics();
            float h = (fm.descent - fm.ascent) + padV * 2;
            float cy = y + (paint.descent() + paint.ascent()) / 2f;
            RectF r = new RectF(x + gap, cy - h / 2f, x + gap + w + padH * 2, cy + h / 2f);
            float rad = round ? h / 2f : stroke * 3f;
            Paint bg = new Paint(Paint.ANTI_ALIAS_FLAG);
            bg.setStyle(Paint.Style.FILL);
            bg.setColor(bgColor);
            c.drawRoundRect(r, rad, rad, bg);
            bg.setStyle(Paint.Style.STROKE);
            bg.setStrokeWidth(stroke);
            bg.setColor(lineColor);
            c.drawRoundRect(r, rad, rad, bg);
            p.setColor(fgColor);
            c.drawText(text, start, end, r.left + padH, cy - (fm.ascent + fm.descent) / 2f, p);
        }
    }

    private static TextView groupLabel(Context ctx, String text) {
        TextView t = new TextView(ctx);
        t.setText(text.toUpperCase());
        t.setTextColor(SLATE_MUTED);
        t.setTypeface(Typeface.DEFAULT_BOLD);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        t.setLetterSpacing(0.06f);
        t.setPadding(0, UiKit.dp(ctx, 6), 0, UiKit.dp(ctx, 3));
        return t;
    }

    private static View chipGroup(Context ctx, String label, List<String[]> opts, String cur, final Pick pick) {
        LinearLayout g = new LinearLayout(ctx);
        g.setOrientation(LinearLayout.VERTICAL);
        g.addView(groupLabel(ctx, label));
        ViewGroup flow = UiKit.flowRow(ctx, 6, 6);
        for (final String[] o : opts) {
            Button b = chipButton(ctx, o[1], o[0].equals(cur));
            b.setContentDescription(label + ": " + o[1] + (o[0].equals(cur) ? ", selected" : ""));
            b.setOnClickListener(v -> pick.on(o[0]));
            flow.addView(b);
        }
        g.addView(flow);
        return g;
    }

    private static View spinner(Context ctx, String label, String all, List<String> values, String cur, final Pick pick) {
        final List<String> keys = new ArrayList<>();
        List<String> labels = new ArrayList<>();
        keys.add("");
        labels.add(all);
        for (String v : values) { keys.add(v); labels.add(v); }
        return spinnerView(ctx, label, labels, keys, cur, pick);
    }

    private static View sortSpinner(Context ctx, List<String> labels, String[] keys, String cur, final Pick pick) {
        List<String> k = new ArrayList<>();
        for (String s : keys) k.add(s);
        return spinnerView(ctx, "Sort", labels, k, cur, pick);
    }

    private static View spinnerView(Context ctx, String label, List<String> labels, final List<String> keys, String cur, final Pick pick) {
        LinearLayout g = new LinearLayout(ctx);
        g.setOrientation(LinearLayout.VERTICAL);
        g.addView(groupLabel(ctx, label));
        Spinner sp = new Spinner(ctx);
        sp.setBackground(UiKit.roundRect(Color.WHITE, 0xFFCBD5E1, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        sp.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 2), UiKit.dp(ctx, 10), UiKit.dp(ctx, 2));
        sp.setContentDescription(label);
        ArrayAdapter<String> ad = new ArrayAdapter<>(ctx, android.R.layout.simple_spinner_item, labels);
        ad.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        sp.setAdapter(ad);
        final int sel = Math.max(0, keys.indexOf(cur));
        sp.setSelection(sel, false);
        sp.setOnItemSelectedListener(new AdapterView.OnItemSelectedListener() {
            int last = sel;
            @Override public void onItemSelected(AdapterView<?> parent, View view, int pos, long id) {
                if (pos == last) return;
                last = pos;
                pick.on(keys.get(pos));
            }
            @Override public void onNothingSelected(AdapterView<?> parent) {}
        });
        g.addView(sp, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 40)));
        return g;
    }

    // ---- adapter -----------------------------------------------------------------------
    static final class Adapter extends BaseAdapter {
        final Context ctx;
        final List<Entry> data;
        final long ref;
        final boolean wide;
        Runnable onToggleAll, onReset;
        /** PB-375: row decorations while the quick filters are on. */
        boolean showNew, showPct;
        String added = "";

        Adapter(Context ctx, List<Entry> data, long ref, boolean wide) {
            this.ctx = ctx; this.data = data; this.ref = ref; this.wide = wide;
        }
        @Override public int getCount() { return data.size(); }
        @Override public Object getItem(int i) { return data.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 9; }
        @Override public int getItemViewType(int i) { return data.get(i).type; }
        @Override public boolean areAllItemsEnabled() { return false; }
        @Override public boolean isEnabled(int i) { return false; }

        @Override
        public View getView(int pos, View convert, ViewGroup parent) {
            Entry e = data.get(pos);
            if (e.type == T_ROW) return rowView(e, convert);
            return otherView(e);
        }

        /** Left colored bar + content; mimics the PDF section rule. */
        private LinearLayout barred(int color, View content, int topDp) {
            LinearLayout wrap = new LinearLayout(ctx);
            wrap.setOrientation(LinearLayout.HORIZONTAL);
            wrap.setPadding(0, UiKit.dp(ctx, topDp), 0, 0);
            View bar = new View(ctx);
            bar.setBackgroundColor(color);
            wrap.addView(bar, new LinearLayout.LayoutParams(UiKit.dp(ctx, 5), ViewGroup.LayoutParams.MATCH_PARENT));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = UiKit.dp(ctx, 8);
            wrap.addView(content, lp);
            return wrap;
        }

        private View otherView(final Entry e) {
            switch (e.type) {
                case T_HEAD:
                case T_ALLHEAD: {
                    LinearLayout h = new LinearLayout(ctx);
                    h.setOrientation(LinearLayout.HORIZONTAL);
                    h.setGravity(Gravity.CENTER_VERTICAL);
                    h.setPadding(0, UiKit.dp(ctx, 10), 0, UiKit.dp(ctx, 8));
                    TextView t = new TextView(ctx);
                    t.setText((e.type == T_ALLHEAD ? (e.open ? "▾ " : "▸ ") : "") + e.text);
                    t.setTextColor(e.bar == GREEN_BAR ? GREEN_HEAD : NAVY);
                    t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
                    h.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    if (e.count >= 0) {
                        TextView n = new TextView(ctx);
                        n.setText(fmt(e.count));
                        n.setTextColor(BLUE_FG);
                        n.setTypeface(Typeface.DEFAULT_BOLD);
                        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                        n.setBackground(UiKit.roundRect(BLUE_BG, 0xFFBAE6FD, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
                        n.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 2), UiKit.dp(ctx, 8), UiKit.dp(ctx, 2));
                        h.addView(n);
                    }
                    View v = barred(e.bar, h, 14);
                    if (e.type == T_ALLHEAD) {
                        h.setClickable(true);
                        h.setContentDescription(e.text + ", " + (e.open ? "expanded" : "collapsed") + ", " + e.count + " offers");
                        h.setOnClickListener(x -> { if (onToggleAll != null) onToggleAll.run(); });
                    }
                    return v;
                }
                case T_COLS: {
                    LinearLayout r = new LinearLayout(ctx);
                    r.setOrientation(LinearLayout.HORIZONTAL);
                    r.setBackgroundColor(BG2);
                    for (String[] c : e.cols) {
                        TextView t = new TextView(ctx);
                        t.setText(c[1].toUpperCase(java.util.Locale.US));
                        t.setTextColor(SLATE);
                        t.setTypeface(Typeface.DEFAULT_BOLD);
                        t.setLetterSpacing(0.04f);
                        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
                        t.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 7), UiKit.dp(ctx, 8), UiKit.dp(ctx, 7));
                        r.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, weight(c[0])));
                    }
                    return barred(e.bar, r, 0);
                }
                case T_NOTE: {
                    TextView t = new TextView(ctx);
                    t.setText(e.text);
                    t.setTextColor("src".equals(e.sub) ? SLATE_MUTED : SLATE);
                    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, "src".equals(e.sub) ? 12.5f : 13.5f);
                    t.setBackground(UiKit.roundRect(BG2, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
                    t.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 9), UiKit.dp(ctx, 11), UiKit.dp(ctx, 9));
                    return barred(e.bar, t, 8);
                }
                case T_STATUS: {
                    // PB-375: web .qstatus (1px slate border, white).
                    TextView t = new TextView(ctx);
                    t.setText(e.text);
                    t.setTextColor(0xFF334155);
                    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13f);
                    t.setBackground(UiKit.roundRect(Color.WHITE, XL_LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 6)));
                    t.setPadding(UiKit.dp(ctx, 12), UiKit.dp(ctx, 8), UiKit.dp(ctx, 12), UiKit.dp(ctx, 8));
                    t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
                    LinearLayout wrap = new LinearLayout(ctx);
                    wrap.setPadding(0, UiKit.dp(ctx, 12), 0, 0);
                    wrap.addView(t, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    return wrap;
                }
                case T_NONE: {
                    LinearLayout c = ReportKit.card(ctx, 18);
                    c.setGravity(Gravity.CENTER_HORIZONTAL);
                    TextView t = ReportKit.title(ctx, "No offers match");
                    t.setTextColor(NAVY);
                    c.addView(t);
                    TextView s = UiKit.muted(ctx, "Nothing matches your search and filters. Try fewer words or a wider filter.");
                    s.setGravity(Gravity.CENTER_HORIZONTAL);
                    s.setPadding(0, UiKit.dp(ctx, 4), 0, UiKit.dp(ctx, 10));
                    c.addView(s);
                    Button b = chipButton(ctx, "Reset filters", true);
                    b.setOnClickListener(x -> { if (onReset != null) onReset.run(); });
                    c.addView(b);
                    LinearLayout wrap = new LinearLayout(ctx);
                    wrap.setPadding(0, UiKit.dp(ctx, 14), 0, 0);
                    wrap.addView(c, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
                    return wrap;
                }
                default: {
                    TextView t = UiKit.muted(ctx, e.text);
                    t.setPadding(UiKit.dp(ctx, 4), UiKit.dp(ctx, 8), 0, UiKit.dp(ctx, 8));
                    return barred(e.bar, t, 0);
                }
            }
        }

        static float weight(String key) {
            switch (key) {
                case "merchant": return 2.2f;
                case "cashback_offer": return 3f;
                case "cards": return 2.6f;
                case "expires": return 1.4f;
                default: return 1.6f;
            }
        }

        static final class Holder {
            int bar;
            boolean wide;
            int ncols;
            LinearLayout box;
            TextView merchant, offer, cards, expires, extra, meta, more;
            TextView[] cells;
        }

        private View rowView(Entry e, View convert) {
            Holder h = convert != null && convert.getTag() instanceof Holder ? (Holder) convert.getTag() : null;
            if (h == null || h.bar != e.bar || h.wide != wide || (wide && h.ncols != e.cols.size())) {
                h = new Holder();
                h.bar = e.bar;
                h.wide = wide;
                h.ncols = e.cols.size();
                h.box = new LinearLayout(ctx);
                if (wide) {
                    h.box.setOrientation(LinearLayout.HORIZONTAL);
                    h.cells = new TextView[e.cols.size()];
                    for (int i = 0; i < e.cols.size(); i++) {
                        TextView t = new TextView(ctx);
                        t.setTextColor(i == 0 ? NAVY : INK);
                        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                        if (i == 0) t.setTypeface(Typeface.DEFAULT_BOLD);
                        t.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 7), UiKit.dp(ctx, 8), UiKit.dp(ctx, 7));
                        t.setBackground(UiKit.roundRect(Color.TRANSPARENT, LINE, UiKit.dp(ctx, 0.75f), 0));
                        h.box.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, weight(e.cols.get(i)[0])));
                        h.cells[i] = t;
                    }
                } else {
                    h.box.setOrientation(LinearLayout.VERTICAL);
                    int p = UiKit.dp(ctx, 11);
                    h.box.setPadding(p, UiKit.dp(ctx, 9), p, UiKit.dp(ctx, 9));
                    h.merchant = new TextView(ctx);
                    h.merchant.setTextColor(NAVY);
                    h.merchant.setTypeface(Typeface.DEFAULT_BOLD);
                    h.merchant.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                    h.box.addView(h.merchant);
                    h.offer = new TextView(ctx);
                    h.offer.setTextColor(INK);
                    h.offer.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
                    h.offer.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
                    h.box.addView(h.offer);
                    h.cards = labeled(h.box);
                    LinearLayout two = new LinearLayout(ctx);
                    two.setOrientation(LinearLayout.HORIZONTAL);
                    h.expires = labeled(two);
                    h.extra = labeled(two);
                    for (int i = 0; i < two.getChildCount(); i++)
                        two.getChildAt(i).setLayoutParams(new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    h.box.addView(two);
                    h.meta = labeled(h.box);
                    h.more = new TextView(ctx);
                    h.more.setTextColor(BLUE);
                    h.more.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
                    h.more.setPadding(0, UiKit.dp(ctx, 4), 0, 0);
                    h.box.addView(h.more);
                }
                LinearLayout outer = barred(e.bar, h.box, wide ? 0 : 6);
                outer.setTag(h);
                convert = outer;
            }
            Offers.Item it = e.item;
            if (wide) {
                h.box.setBackgroundColor(e.alt ? CREAM : Color.WHITE);
                for (int i = 0; i < e.cols.size(); i++) {
                    String k = e.cols.get(i)[0];
                    TextView t = h.cells[i];
                    String v;
                    if ("cards".equals(k)) v = it.cards.replaceAll("\\s*;\\s*", "\n");
                    else if ("expires".equals(k)) v = expText(it);
                    else v = it.field(k);
                    if ("merchant".equals(k)) {
                        // PB-292: "Shopped before" pill next to the merchant name (PB-375: + NEW / Added).
                        t.setText(merchantText(ctx, it, it.more.isEmpty() ? null : moreText(it), showNew, added));
                    } else if ("cashback_offer".equals(k)) t.setText(offerText(ctx, it, showPct));
                    else t.setText(v.isEmpty() ? "—" : v);
                    boolean q = ("already_pays".equals(k) || "prior_shopping".equals(k) || "quicken_note".equals(k)) && Offers.quickenYes(v);
                    if (i > 0) {
                        t.setTextColor(q ? GREEN_FG : INK);
                        t.setTypeface(q ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    }
                }
            } else {
                h.box.setBackground(UiKit.roundRect(e.alt ? CREAM : Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
                h.merchant.setText(showNew ? merchantText(ctx, it, null, true, added) : merchantText(ctx, it, null));
                h.offer.setText(offerText(ctx, it, showPct));
                h.offer.setVisibility(it.offer.isEmpty() ? View.GONE : View.VISIBLE);
                setLabeled(h.cards, "CARD(S)", it.cards.replaceAll("\\s*;\\s*", "\n"));
                setLabeled(h.expires, "EXPIRES", expText(it));
                String extraKey = null, extraLabel = null;
                for (String[] c : e.cols)
                    if (!c[0].equals("merchant") && !c[0].equals("cashback_offer") && !c[0].equals("cards") && !c[0].equals("expires")) {
                        if (extraKey == null) { extraKey = c[0]; extraLabel = c[1]; }
                    }
                String ev = extraKey != null ? it.field(extraKey) : "";
                setLabeled(h.extra, extraLabel != null ? extraLabel.toUpperCase() : "", ev);
                ((TextView) h.extra.getTag()).setTextColor(Offers.quickenYes(ev) ? GREEN_FG : SLATE);
                // Remaining optional columns (all_offers / legacy) in one meta line.
                List<String> meta = new ArrayList<>();
                boolean skip = true;
                for (String[] c : e.cols) {
                    if (c[0].equals(extraKey) && skip) { skip = false; continue; }
                    if (c[0].equals("merchant") || c[0].equals("cashback_offer") || c[0].equals("cards") || c[0].equals("expires")) continue;
                    String v = it.field(c[0]);
                    if (!v.isEmpty()) meta.add(c[1] + ": " + v);
                }
                setLabeled(h.meta, "DETAILS", TextUtils.join("  ·  ", meta));
                h.more.setText(it.more.isEmpty() ? "" : moreText(it));
                h.more.setVisibility(it.more.isEmpty() ? View.GONE : View.VISIBLE);
            }
            return convert;
        }

        private String expText(Offers.Item it) {
            if (it.expires.isEmpty()) return "—";
            Integer d = Offers.daysLeft(it, ref);
            if (d != null && d >= 0 && d <= 7) return it.expires + (d == 0 ? "  · today" : "  · " + d + "d");
            return it.expires;
        }

        private String moreText(Offers.Item it) {
            StringBuilder sb = new StringBuilder("More: ");
            boolean first = true;
            for (Map.Entry<String, Object> m : it.more.entrySet()) {
                if (!first) sb.append(" · ");
                first = false;
                sb.append(Models.humanLabel(m.getKey())).append(" ").append(DisplayText.of(m.getKey(), m.getValue()));
            }
            return sb.toString();
        }

        private TextView labeled(LinearLayout parent) {
            LinearLayout box = new LinearLayout(ctx);
            box.setOrientation(LinearLayout.VERTICAL);
            box.setPadding(0, UiKit.dp(ctx, 6), UiKit.dp(ctx, 6), 0);
            TextView l = new TextView(ctx);
            l.setTextColor(SLATE_MUTED);
            l.setTypeface(Typeface.DEFAULT_BOLD);
            l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
            l.setLetterSpacing(0.05f);
            box.addView(l);
            TextView v = new TextView(ctx);
            v.setTextColor(SLATE);
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
            box.addView(v);
            l.setTag(v);
            parent.addView(box);
            return l;
        }

        private static void setLabeled(TextView label, String name, String value) {
            View box = (View) label.getParent();
            if (value == null || value.isEmpty() || name.isEmpty()) {
                box.setVisibility(View.GONE);
                return;
            }
            box.setVisibility(View.VISIBLE);
            label.setText(name);
            ((TextView) label.getTag()).setText(value);
        }
    }
}
