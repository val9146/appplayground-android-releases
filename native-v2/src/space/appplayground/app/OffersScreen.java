package space.appplayground.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.GradientDrawable;
import android.text.Editable;
import android.text.TextUtils;
import android.text.TextWatcher;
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

    // Palette (same hex values as the web).
    static final int NAVY = 0xFF1E3A5F, CREAM = 0xFFFFFAF5, LINE = 0xFFE5E7EB, BLUE_BAR = 0xFF3B82F6,
            GREEN_BAR = 0xFF10B981, GREEN_HEAD = 0xFF065F46, WARN_BG = 0xFFFEF2F2, WARN_FG = 0xFF991B1B,
            ORANGE_BG = 0xFFFFF7ED, ORANGE_FG = 0xFF9A3412, GREEN_BG = 0xFFECFDF5, GREEN_FG = 0xFF065F46,
            BLUE_BG = 0xFFEFF6FF, BLUE_FG = 0xFF1E3A8A, SLATE = 0xFF334155, SLATE_MUTED = 0xFF64748B;

    /** Owner UI state kept by MainActivity across re-renders (refresh, rotation of fold). */
    public static final class State {
        public final Offers.Filter f = new Offers.Filter();
        public boolean filtersOpen = false, allOpen = false, moreOpen = false;
        public String reportKey = null;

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
    static final int T_HEAD = 0, T_COLS = 1, T_ROW = 2, T_NOTE = 3, T_EMPTY = 4, T_NONE = 5, T_ALLHEAD = 6, T_MOREHEAD = 7;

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
        st.follow(row != null ? row.key : null);
        final JSONObject x = row != null && row.data != null ? row.data : new JSONObject();
        final boolean v2 = row != null && Offers.isV2(row.reportType);
        final List<Offers.Item> items = Offers.items(x, v2 ? Offers.V2 : Offers.LEGACY);
        final long ref = Offers.refDay(v2 ? x : null, today);
        final Offers.Facets facets = Offers.facets(items);
        final Offers.Filter f = st.f;

        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);

        // Fixed search bar (outside the ListView: focus is never lost while typing).
        LinearLayout bar = UiKit.card(ctx, 10);
        bar.setBackground(UiKit.roundRect(Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 14)));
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

        LinearLayout row2 = new LinearLayout(ctx);
        row2.setOrientation(LinearLayout.HORIZONTAL);
        row2.setGravity(Gravity.CENTER_VERTICAL);
        row2.setPadding(0, UiKit.dp(ctx, 8), 0, 0);
        final TextView count = new TextView(ctx);
        count.setTextColor(Color.WHITE);
        count.setTypeface(Typeface.DEFAULT_BOLD);
        count.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        count.setBackground(UiKit.roundRect(NAVY, NAVY, 0, UiKit.dp(ctx, 14)));
        count.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 5), UiKit.dp(ctx, 11), UiKit.dp(ctx, 5));
        count.setContentDescription("Filtered count");
        row2.addView(count);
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
        for (View h : headerViews(ctx, row, x, v2, items, ref, wide)) lv.addHeaderView(h, null, false);
        final List<Entry> data = new ArrayList<>();
        final Adapter adapter = new Adapter(ctx, data, ref, wide);
        final Runnable[] refresh = new Runnable[1];
        adapter.onToggleAll = () -> { st.allOpen = !st.allOpen; refresh[0].run(); };
        adapter.onReset = () -> { f.reset(); search.setText(""); refresh[0].run(); };
        lv.setAdapter(adapter);
        container.addView(lv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        refresh[0] = () -> {
            data.clear();
            data.addAll(entries(x, v2, items, f, ref, st, wide));
            int shown = Offers.filter(items, f, ref).size();
            count.setText(Offers.showing(shown, items.size()));
            int n = activeFilterCount(f);
            filtersBtn.setText((st.filtersOpen ? "Filters ▴" : "Filters ▾") + (n > 0 ? " (" + n + ")" : ""));
            styleChip(ctx, filtersBtn, n > 0);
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
            panel.addView(sortSpinner(ctx, sortLabels, sortKeys, f.sort, v -> { f.sort = v; refresh[0].run(); }));
            if (facets.quicken) {
                CheckBox cb = new CheckBox(ctx);
                cb.setText("Quicken matched only");
                cb.setTextColor(NAVY);
                cb.setChecked(f.quicken);
                cb.setOnCheckedChangeListener((b, on) -> { f.quicken = on; refresh[0].run(); });
                panel.addView(cb, UiKit.matchWrap(UiKit.dp(ctx, 4)));
            }
        };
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
        buildPanel[0].run();
        refresh[0].run();
        return container;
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
        View accent = new View(ctx);
        accent.setBackground(UiKit.roundRect(NAVY, NAVY, 0, UiKit.dp(ctx, 2)));
        head.addView(accent, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 4)));
        TextView title = new TextView(ctx);
        title.setText(v2 ? orDefault(txt(x, "title"), "Rewards Offers Report") : "Credit Card Max offers");
        title.setTextColor(NAVY);
        title.setTypeface(Typeface.DEFAULT_BOLD);
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, wide ? 24 : 20);
        title.setPadding(0, UiKit.dp(ctx, 10), 0, 0);
        head.addView(title);
        View rule = new View(ctx);
        rule.setBackgroundColor(NAVY);
        LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 64), UiKit.dp(ctx, 3));
        rp.topMargin = UiKit.dp(ctx, 6);
        rp.bottomMargin = UiKit.dp(ctx, 6);
        head.addView(rule, rp);
        TextView sub = new TextView(ctx);
        sub.setText(v2 ? orDefault(txt(x, "subtitle"), Offers.DEFAULT_SUBTITLE) : "Card-linked offers · legacy table view");
        sub.setTextColor(SLATE);
        sub.setTypeface(Typeface.DEFAULT_BOLD);
        sub.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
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
            w.setBackground(UiKit.roundRect(WARN_BG, 0xFFFECACA, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
            w.setPadding(p, UiKit.dp(ctx, 11), p, UiKit.dp(ctx, 11));
            TextView wt = new TextView(ctx);
            wt.setText("HEADS UP");
            wt.setTextColor(WARN_FG);
            wt.setTypeface(Typeface.DEFAULT_BOLD);
            wt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            wt.setLetterSpacing(0.08f);
            w.addView(wt);
            TextView wb = new TextView(ctx);
            wb.setText(txt(x, "warning_note"));
            wb.setTextColor(WARN_FG);
            wb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            wb.setPadding(0, UiKit.dp(ctx, 3), 0, 0);
            w.addView(wb);
            out.add(spaced(ctx, w, 10));
        }

        List<View> tiles = new ArrayList<>();
        if (v2) {
            JSONObject s = x.optJSONObject("summary");
            if (s != null) {
                String a = nice(s.opt("groups_retained")), b = nice(s.opt("card_level_rows")), c = nice(s.opt("activation_status"));
                if (!a.isEmpty()) tiles.add(tile(ctx, ORANGE_BG, ORANGE_FG, a, "Cashback offer / issuer groups retained"));
                if (!b.isEmpty()) tiles.add(tile(ctx, GREEN_BG, GREEN_FG, b, "Eligible card-level rows"));
                if (!c.isEmpty()) tiles.add(tile(ctx, BLUE_BG, BLUE_FG, c, "Activation / sync status"));
                Iterator<String> it = s.keys();
                int extra = 0;
                while (it.hasNext() && extra < 6) {
                    String k = it.next();
                    if (k.equals("groups_retained") || k.equals("card_level_rows") || k.equals("activation_status")) continue;
                    String v = nice(s.opt(k));
                    if (v.isEmpty()) continue;
                    tiles.add(tile(ctx, 0xFFF8FAFC, NAVY, v, Models.humanLabel(k)));
                    extra++;
                }
            }
        } else {
            int[] k = Offers.legacyKpis(items, ref);
            tiles.add(tile(ctx, ORANGE_BG, ORANGE_FG, fmt(k[0]), "Total offers"));
            tiles.add(tile(ctx, GREEN_BG, GREEN_FG, fmt(k[1]), "Distinct merchants"));
            tiles.add(tile(ctx, BLUE_BG, BLUE_FG, fmt(k[2]), "Distinct cards"));
            tiles.add(tile(ctx, WARN_BG, WARN_FG, fmt(k[3]), "Expiring ≤7 days"));
        }
        if (!tiles.isEmpty()) {
            LinearLayout grid = new LinearLayout(ctx);
            grid.setOrientation(LinearLayout.VERTICAL);
            int perRow = wide ? Math.min(4, tiles.size()) : (tiles.size() == 4 ? 2 : Math.min(3, tiles.size()));
            for (int i = 0; i < tiles.size(); i += perRow) {
                LinearLayout r = UiKit.gridRow(ctx, 8);
                for (int j = 0; j < perRow; j++) {
                    if (i + j < tiles.size()) UiKit.addGridCell(ctx, r, tiles.get(i + j), 8, j == 0);
                    else UiKit.addGridSpacer(ctx, r, 8);
                }
                grid.addView(r, UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 8)));
            }
            out.add(spaced(ctx, grid, 10));
        }
        // Unknown top-level fields: one collapsed "More" card (never a raw dump).
        if (x != null) {
            final List<String> keys = new ArrayList<>();
            Iterator<String> it = x.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = x.opt(k);
                if ((v2 ? Offers.V2_TOP.contains(k) : "offers".equals(k)) || v == null || v == JSONObject.NULL || "".equals(v)) continue;
                keys.add(k);
            }
            if (!keys.isEmpty()) {
                final LinearLayout more = new LinearLayout(ctx);
                more.setOrientation(LinearLayout.VERTICAL);
                more.setBackground(UiKit.roundRect(Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
                more.setPadding(p, UiKit.dp(ctx, 10), p, UiKit.dp(ctx, 10));
                final TextView mh = new TextView(ctx);
                mh.setText("▸ More (" + keys.size() + ")");
                mh.setTextColor(NAVY);
                mh.setTypeface(Typeface.DEFAULT_BOLD);
                more.addView(mh);
                final TextView body = new TextView(ctx);
                StringBuilder sb = new StringBuilder();
                for (String k : keys) {
                    if (sb.length() > 0) sb.append("\n\n");
                    sb.append(Models.humanLabel(k)).append(": ").append(DisplayText.of(k, x.opt(k)));
                }
                body.setText(sb.toString());
                body.setTextColor(SLATE);
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                body.setPadding(0, UiKit.dp(ctx, 6), 0, 0);
                body.setVisibility(View.GONE);
                more.addView(body);
                more.setOnClickListener(v -> {
                    boolean open = body.getVisibility() != View.VISIBLE;
                    body.setVisibility(open ? View.VISIBLE : View.GONE);
                    mh.setText((open ? "▾ More (" : "▸ More (") + keys.size() + ")");
                });
                out.add(spaced(ctx, more, 10));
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
        b.setBackground(UiKit.roundRect(on ? NAVY : Color.WHITE, on ? NAVY : 0xFFCBD5E1, UiKit.dp(ctx, 1), UiKit.dp(ctx, 16)));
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

        Adapter(Context ctx, List<Entry> data, long ref, boolean wide) {
            this.ctx = ctx; this.data = data; this.ref = ref; this.wide = wide;
        }
        @Override public int getCount() { return data.size(); }
        @Override public Object getItem(int i) { return data.get(i); }
        @Override public long getItemId(int i) { return i; }
        @Override public int getViewTypeCount() { return 8; }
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
                    t.setTypeface(Typeface.DEFAULT_BOLD);
                    t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
                    h.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                    if (e.count >= 0) {
                        TextView n = new TextView(ctx);
                        n.setText(fmt(e.count));
                        n.setTextColor(BLUE_FG);
                        n.setTypeface(Typeface.DEFAULT_BOLD);
                        n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
                        n.setBackground(UiKit.roundRect(BLUE_BG, BLUE_BG, 0, UiKit.dp(ctx, 10)));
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
                    r.setBackgroundColor(NAVY);
                    for (String[] c : e.cols) {
                        TextView t = new TextView(ctx);
                        t.setText(c[1]);
                        t.setTextColor(Color.WHITE);
                        t.setTypeface(Typeface.DEFAULT_BOLD);
                        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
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
                    t.setBackground(UiKit.roundRect(0xFFF8FAFC, 0xFFF8FAFC, 0, UiKit.dp(ctx, 10)));
                    t.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 9), UiKit.dp(ctx, 11), UiKit.dp(ctx, 9));
                    return barred(e.bar, t, 8);
                }
                case T_NONE: {
                    LinearLayout c = UiKit.card(ctx, 18);
                    c.setGravity(Gravity.CENTER_HORIZONTAL);
                    TextView t = UiKit.h2(ctx, "No offers match");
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
                        t.setTextColor(i == 0 ? 0xFF0F172A : SLATE);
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
                    h.offer.setTextColor(0xFF0F172A);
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
                    h.more.setTextColor(0xFF2563EB);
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
                    if ("merchant".equals(k) && !it.more.isEmpty()) v = v + "\n" + moreText(it);
                    t.setText(v.isEmpty() ? "—" : v);
                    boolean q = ("already_pays".equals(k) || "prior_shopping".equals(k) || "quicken_note".equals(k)) && Offers.quickenYes(v);
                    if (i > 0) {
                        t.setTextColor(q ? GREEN_FG : SLATE);
                        t.setTypeface(q ? Typeface.DEFAULT_BOLD : Typeface.DEFAULT);
                    }
                }
            } else {
                h.box.setBackground(UiKit.roundRect(e.alt ? CREAM : Color.WHITE, LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
                h.merchant.setText(it.merchant.isEmpty() ? "—" : it.merchant);
                h.offer.setText(it.offer.isEmpty() ? "—" : it.offer);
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
