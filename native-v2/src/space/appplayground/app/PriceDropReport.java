package space.appplayground.app;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.Typeface;
import android.net.Uri;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.CheckBox;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

/**
 * PB-393 v2.6.15: native Price Drop Report (lane pricedrop, report_type price_drop),
 * the approved Craft mockup in the Claims &amp; Payouts building blocks: 5 total cards,
 * Active / Archived slider, LedgerList (search, status pills, groups, tap-to-expand)
 * with light row tints + 4dp colour edge, the two checkboxes on every row, legend,
 * Notes and Export. Header and comment card come from MainActivity.
 */
public final class PriceDropReport {
    private PriceDropReport() {}

    public interface Actions {
        void onSide(String side);
        void onOkToContact(String rowId, boolean ok);
        void onExport(String format);
    }

    static final int REC_GREEN = 0xFF15803D;
    /** Mockup .g / .y / .n / .r: {row bg, left edge}. */
    static int[] tint(String color) {
        switch (color) {
            case PriceDropModel.GREEN: return new int[]{0xFFEFFAF4, 0xFF22A565};
            case PriceDropModel.YELLOW: return new int[]{0xFFFFFAEA, 0xFFE3A90B};
            case PriceDropModel.RED: return new int[]{0xFFFDF1F1, 0xFFD64545};
            default: return new int[]{0xFFF6F7F9, 0xFF9AA4B0};
        }
    }

    public static void render(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide,
                              String side, String busyRowId, Actions a) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        ReportKit.LaneState ls = ReportKit.state(PriceDropModel.LANE, row);
        boolean archive = Models.SIDE_ARCHIVED.equals(side);
        String sideKey = archive ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
        String asOf = PriceDropModel.asOf(x, Models.dateOf(row));
        List<JSONObject> act = PriceDropModel.rows(x, "active_rows", asOf);
        List<JSONObject> arch = PriceDropModel.rows(x, "archived_rows", asOf);
        List<JSONObject> all = new ArrayList<>(act);
        all.addAll(arch);
        List<JSONObject> list = archive ? arch : act;

        // 1. Five total cards: 5 across unfolded, 2 + 2 + 1 compact on the cover.
        PriceDropModel.Totals t = PriceDropModel.totals(list, all, asOf);
        List<View> k = new ArrayList<>();
        k.add(kpi(ctx, wide, "Items tracked", Models.fmtNum(t.items, 0), act.size() + " active · " + arch.size() + " archived", "navy"));
        k.add(kpi(ctx, wide, "Drops found", Models.fmtNum(t.drops, 0), "Price now below paid", "amb"));
        k.add(kpi(ctx, wide, "Total claimable", Models.fmtUsd(t.claimable), ReportKit.items(t.open, "open drop"), "em"));
        k.add(kpi(ctx, wide, "Total recovered", Models.fmtUsd(t.recovered), ReportKit.items(t.credits, "credit") + " posted", "sky"));
        k.add(kpi(ctx, wide, "Next deadline", t.next == null ? ReportDesign.DASH : ReportDesign.date(t.next.optString("deadline")),
                t.next == null ? "No open drops" : shortName(t.next.optString("item", "")) + " · " + ReportKit.items(t.nextDays.intValue(), "day"), ""));
        if (wide) {
            ReportKit.add(ctx, root, UiKit.equalGrid(ctx, k, 5, 8));
        } else {
            ReportKit.add(ctx, root, UiKit.equalGrid(ctx, k.subList(0, 4), 2, 8));
            root.addView(UiKit.equalGrid(ctx, k.subList(4, 5), 1, 8), UiKit.matchWrap(UiKit.dp(ctx, 8)));
        }

        // 2. Active (n) | Archived (n)
        ReportKit.add(ctx, root, ReportRenderers.segmentToggle(ctx, sideKey, "Active", act.size(), "Archived", arch.size(), "item", a::onSide));

        if (wide) {
            java.util.Set<String> groups = new java.util.HashSet<>();
            for (JSONObject purchase : list) groups.add(PriceDropModel.group(purchase));
            String view = archive ? "Archived" : "Active";
            List<View> summary = new ArrayList<>();
            summary.add(kpi(ctx, true, view + " view \u00b7 claimable now", Models.fmtUsd(t.claimable), "Open drops, not yet recovered", "amb"));
            summary.add(kpi(ctx, true, view + " items", Models.fmtNum(list.size(), 0), ReportKit.items(groups.size(), "group"), "navy"));
            ReportKit.add(ctx, root, UiKit.equalGrid(ctx, summary, 2, 8));
        }

        // 3. Tracked purchases ledger
        LinearLayout panel = ReportKit.section(ctx, archive ? "ARCHIVED" : "ACTIVE", "Tracked purchases",
                "Prices checked " + ReportDesign.date(asOf) + " · " + ReportKit.items(list.size(), "item"));
        if (list.isEmpty()) {
            TextView empty = ReportKit.muted(ctx, archive ? "No archived purchases yet." : "No tracked purchases in this report.");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 18), UiKit.dp(ctx, 8), UiKit.dp(ctx, 12));
            panel.addView(empty, UiKit.matchWrap(0));
        } else {
            panel.addView(LedgerList.build(ctx, list, ledger(ctx, list, sideKey, asOf, ls, wide, busyRowId, a), wide), ReportKit.top(ctx, 8));
            panel.addView(legend(ctx, wide), ReportKit.top(ctx, 8));
        }
        ReportKit.add(ctx, root, panel);

        // 4. Notes
        if (!ReportDesign.blank(x.opt("notes"))) {
            LinearLayout nc = ReportKit.section(ctx, "NOTES", "Notes", null);
            nc.addView(ReportKit.prose(ctx, x.optString("notes")), ReportKit.top(ctx, 8));
            ReportKit.add(ctx, root, nc);
        }

        // 5. Export (server PB-296 renderers via the owner session)
        LinearLayout ex = ReportKit.section(ctx, "EXPORT", "Download this report", null);
        List<View> btns = new ArrayList<>();
        String[][] f = {{"PDF", "pdf"}, {"Excel", "xlsx"}, {"JSON", "json"}, {"Markdown", "md"}};
        for (String[] e : f) {
            View b = UiKit.outlineButton(ctx, e[0]);
            b.setContentDescription("Export " + e[0]);
            b.setOnClickListener(v -> a.onExport(e[1]));
            btns.add(b);
        }
        ex.addView(UiKit.equalGrid(ctx, btns, 2, 8), ReportKit.top(ctx, 10));
        ReportKit.add(ctx, root, ex);
    }

    /** ReportKit KPI card; compact padding on the cover so the first row + its checkboxes fit. */
    private static View kpi(Context ctx, boolean wide, String label, String value, String sub, String tone) {
        View c = ReportKit.kpi(ctx, new ReportDesign.Kpi(label, value, sub, tone, label));
        if (!wide) {
            c.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 7), UiKit.dp(ctx, 10), UiKit.dp(ctx, 7));
            c.setMinimumHeight(0);
        }
        return c;
    }

    // ---- ledger -------------------------------------------------------------------------

    static LedgerList.Cfg ledger(final Context ctx, final List<JSONObject> list, String side, final String asOf,
                                 ReportKit.LaneState ls, final boolean wide, final String busyRowId, final Actions a) {
        LedgerList.Cfg cfg = new LedgerList.Cfg();
        cfg.id = "pd-" + side;
        cfg.cellGrid = true;
        cfg.name = "Tracked purchases";
        cfg.placeholder = "Search item, store, order #, claim route\u2026";
        cfg.hint = "Tap a row for all details \u00B7 tick \u201COK to contact vendor\u201D to let PurchaseBot ask the vendor about the difference";
        cfg.q = ls.table("lg-pd-" + side, "", 1);
        cfg.open = ls.open;
        cfg.openPrefix = "lg:pd-" + side + ":";
        cfg.key = (i, r) -> r.optString("row_id", String.valueOf(i));
        List<String> seen = new ArrayList<>();
        cfg.groups = new ArrayList<>();
        for (JSONObject r : list) {
            String g = PriceDropModel.group(r);
            if (!seen.contains(g)) seen.add(g);
            cfg.groups.add(new LedgerModel.GroupKey(g, g, String.format(Locale.US, "%04d", seen.indexOf(g)), false));
        }
        cfg.groupInfo = rs -> PriceDropModel.groupInfo(rs, asOf);
        cfg.filterKey = PriceDropModel.K_STATUS;
        cfg.tone = PriceDropModel::tone;
        cfg.tint = (i, r) -> tint(r.optString(PriceDropModel.K_COLOR));

        cfg.cols.add(new LedgerList.Col("item", "Item").flex(1f).min(wide ? 160 : 96)
                .cell((i, r) -> LedgerList.wrapText(ctx, shortName(str(r, "item")), LedgerList.TYPE_SP, ReportKit.INK, true, 0))
                .sort(r -> LedgerModel.sortValue(r.opt("item"), false)));
        cfg.cols.add(new LedgerList.Col("paid_unit", "Paid / now").num()
                .fixed((i, r) -> PriceDropModel.usd(PriceDropModel.num(r.opt("paid_unit"))) + "0", true, 90)
                .cell((i, r) -> twoLine(ctx, PriceDropModel.usd(PriceDropModel.num(r.opt("paid_unit"))), ReportKit.MUT, false,
                        PriceDropModel.usd(PriceDropModel.num(r.opt("now_price"))), ReportKit.INK, true))
                .sort(r -> LedgerModel.sortValue(r.opt("paid_unit"), true)));
        cfg.cols.add(new LedgerList.Col("change", "Change").num()
                .fixed((i, r) -> PriceDropModel.signedUsd(PriceDropModel.change(r)) + "0", true, 90)
                .cell((i, r) -> {
                    Double c = PriceDropModel.change(r);
                    int col = c == null ? ReportKit.MUT2 : c < 0 ? 0xFF0A7A45 : ReportKit.INK;
                    return twoLine(ctx, PriceDropModel.signedUsd(c), col, true, PriceDropModel.signedPct(PriceDropModel.pct(r)), ReportKit.MUT, false);
                })
                .sort(r -> LedgerModel.sortValue(PriceDropModel.change(r), true)));
        cfg.cols.add(new LedgerList.Col(PriceDropModel.K_STATUS, "Status")
                .pill((i, r) -> r.optString(PriceDropModel.K_STATUS), 110)
                .cell((i, r) -> chipBox(ctx, r.optString(PriceDropModel.K_STATUS)))
                .sort(r -> LedgerModel.sortValue(r.opt(PriceDropModel.K_STATUS), false)));
        cfg.detail = (i, r) -> detail(ctx, r, asOf, wide);
        cfg.after = (i, r) -> checks(ctx, r, wide, busyRowId, a);
        return cfg;
    }

    static String shortName(String title) {
        String base = title.replaceAll("\\s*\\([^)]*\\)", "").split(",", 2)[0].trim();
        String[] parts = base.split("\\s+[-\\u2013\\u2014]\\s+", 3);
        String name = parts[0];
        if (parts.length > 1) {
            if (parts[1].matches("(?i).*\\bcaddy\\b.*"))
                return name.replaceFirst("(?i)\\s+EasyStore$", "") + " caddy";
            if (name.split("\\s+").length <= 2) name += " " + parts[1];
        }
        java.util.regex.Matcher product = java.util.regex.Pattern.compile(
                "(?i)\\b(remote extender|nitrile gloves|cord protector|insulin syringe|dryer cord|bed pillows|HDMI to USB C|TruCreatine|mini karaoke|IMINI 2|Space 2 Pro|filter paper|trash can|electric dryer|dryer semi-rigid kit|washer hoses|washer|stacking kit|HDMI dummy plug|battery adapters|multivitamin|bird food|charging case|Galaxy Z Fold8 Ultra|nylon band|ethernet splitter|Ethernet Cable)\\b").matcher(name);
        if (product.find()) {
            String brand = name.replaceFirst("(?i)^(Smart Choice|Nature Made|Nine Stars|Best Buy|\\S+).*", "$1");
            return (product.start() > 0 ? brand + " " : "") + product.group().replaceFirst("(?i)semi-rigid ", "");
        }
        return name.isEmpty() ? title : name.replaceFirst("^((?:\\S+\\s+){4}\\S+)\\s+.*", "$1");
    }

    private static String str(JSONObject r, String k) {
        String s = ReportDesign.blank(r.opt(k)) ? "" : String.valueOf(r.opt(k)).trim();
        return s.isEmpty() ? ReportDesign.DASH : s;
    }

    private static View twoLine(Context ctx, String top, int topColor, boolean topBold, String bottom, int botColor, boolean botBold) {
        LinearLayout b = ReportKit.vbox(ctx);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        TextView t1 = LedgerList.cellText(ctx, top, topColor, topBold, true);
        TextView t2 = LedgerList.cellText(ctx, bottom, botColor, botBold, true);
        b.addView(t1, UiKit.matchWrap(0));
        b.addView(t2, UiKit.matchWrap(0));
        b.setContentDescription(top + ", " + bottom);
        return b;
    }

    /** Status chip in the computed tone (the shared tone regex does not know these labels). */
    static TextView chip(Context ctx, String s) {
        int[] c = ReportKit.badgeColors(PriceDropModel.tone(s));
        TextView tv = LedgerList.text(ctx, s, LedgerList.PILL_SP, c[1], true);
        tv.setSingleLine(true);
        tv.setEllipsize(TextUtils.TruncateAt.END);
        tv.setBackground(UiKit.roundRect(c[0], c[2], UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        tv.setPadding(UiKit.dp(ctx, 6), UiKit.dp(ctx, 2), UiKit.dp(ctx, 6), UiKit.dp(ctx, 2));
        tv.setContentDescription("Status: " + s);
        return tv;
    }

    private static View chipBox(Context ctx, String s) {
        LinearLayout box = new LinearLayout(ctx);
        box.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        box.addView(chip(ctx, s), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        box.setContentDescription(s);
        return box;
    }

    /** Expanded row: every field. */
    private static View detail(final Context ctx, JSONObject r, String asOf, boolean wide) {
        List<LedgerList.Item> it = new ArrayList<>();
        it.add(new LedgerList.Item("Full title", LedgerList.dd(ctx, str(r, "item")), true));
        it.add(new LedgerList.Item("Store", LedgerList.dd(ctx, str(r, "store")), false));
        TextView order = LedgerList.dd(ctx, PriceDropModel.order(r));
        order.setSingleLine(true);
        it.add(new LedgerList.Item("Order #", order, false));
        it.add(new LedgerList.Item("Claim route", LedgerList.dd(ctx, PriceDropModel.route(r)), false));
        Long left = PriceDropModel.daysLeft(r, asOf);
        String dl = ReportDesign.blank(r.opt("deadline")) ? ReportDesign.DASH : ReportDesign.date(r.opt("deadline"))
                + (left == null ? "" : left < 0 ? " (expired)" : " · " + ReportKit.items(left.intValue(), "day") + " left");
        it.add(new LedgerList.Item("Deadline", LedgerList.dd(ctx, dl), false));
        it.add(new LedgerList.Item("Paid (unit, before tax)", LedgerList.dd(ctx, PriceDropModel.usd(PriceDropModel.num(r.opt("paid_unit")))), false));
        it.add(new LedgerList.Item("Now", LedgerList.dd(ctx, r.isNull("now_price") ? "Not verified" : PriceDropModel.usd(PriceDropModel.num(r.opt("now_price")))), false));
        it.add(new LedgerList.Item("Change", LedgerList.dd(ctx, PriceDropModel.signedUsd(PriceDropModel.change(r))
                + " (" + PriceDropModel.signedPct(PriceDropModel.pct(r)) + ")"), false));
        final String url = PriceDropModel.link(r);
        TextView link = LedgerList.dd(ctx, url == null ? ReportDesign.DASH : "View order \u2197");
        if (url != null) {
            link.setTextColor(ReportKit.BLUE);
            link.setTypeface(Typeface.DEFAULT_BOLD);
            link.setPadding(0, UiKit.dp(ctx, 4), 0, UiKit.dp(ctx, 4));
            link.setContentDescription("Open product page in browser");
            link.setOnClickListener(v -> {
                try {
                    ctx.startActivity(new Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
                } catch (ActivityNotFoundException e) {
                    Toast.makeText(ctx, "No browser is installed to open this link.", Toast.LENGTH_SHORT).show();
                }
            });
        }
        it.add(new LedgerList.Item("Link", link, false));
        LinearLayout sb = new LinearLayout(ctx);
        sb.addView(chip(ctx, r.optString(PriceDropModel.K_STATUS)), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        it.add(new LedgerList.Item("Status", sb, false));
        if (PriceDropModel.recovered(r)) {
            it.add(new LedgerList.Item("Recovered", LedgerList.dd(ctx, PriceDropModel.usd(PriceDropModel.num(r.opt("recovered_amount")))
                    + (ReportDesign.blank(r.opt("recovered_at")) ? "" : " · " + ReportDesign.date(r.opt("recovered_at")))), false));
        }
        if (!ReportDesign.blank(r.opt("price_checked_at")))
            it.add(new LedgerList.Item("Price checked", LedgerList.dd(ctx, ReportDesign.date(r.opt("price_checked_at"))), false));
        if (!ReportDesign.blank(r.opt("status_note")))
            it.add(new LedgerList.Item("Note", LedgerList.dd(ctx, r.optString("status_note")), true));
        return LedgerList.dl(ctx, it, wide);
    }

    /** The two checkboxes, always on the row (stacked on the cover). */
    private static View checks(final Context ctx, JSONObject r, boolean wide, String busyRowId, final Actions a) {
        int[] tn = tint(r.optString(PriceDropModel.K_COLOR));
        LinearLayout b = new LinearLayout(ctx);
        b.setOrientation(wide ? LinearLayout.HORIZONTAL : LinearLayout.VERTICAL);
        b.setGravity(Gravity.CENTER_VERTICAL);
        b.setBackground(LedgerList.edgeBg(ctx, tn[0], tn[1], 4));
        b.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 2), UiKit.dp(ctx, 8), UiKit.dp(ctx, 4));

        final String rowId = r.optString("row_id", "");
        final boolean ok = PriceDropModel.okToContact(r);
        final CheckBox cb = new CheckBox(ctx);
        cb.setText("OK to contact vendor");
        cb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        cb.setTextColor(ReportKit.INK);
        cb.setTypeface(Typeface.DEFAULT_BOLD);
        cb.setButtonTintList(ColorStateList.valueOf(ReportKit.BLUE));
        cb.setMinHeight(UiKit.dp(ctx, 36));
        cb.setMinimumHeight(UiKit.dp(ctx, 36));
        cb.setChecked(ok);
        boolean busy = rowId.equals(busyRowId);
        cb.setEnabled(!rowId.isEmpty() && busyRowId == null);
        if (busy) cb.setText("OK to contact vendor (saving\u2026)");
        cb.setOnClickListener(v -> a.onOkToContact(rowId, cb.isChecked()));
        b.addView(cb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        // Difference recovered: read-only, PurchaseBot sets it. Solid green box + white tick when true.
        boolean rec = PriceDropModel.recovered(r);
        LinearLayout rv = new LinearLayout(ctx);
        rv.setGravity(Gravity.CENTER_VERTICAL);
        rv.setMinimumHeight(UiKit.dp(ctx, 32));
        TextView box = new TextView(ctx);
        box.setGravity(Gravity.CENTER);
        box.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        box.setTypeface(Typeface.DEFAULT_BOLD);
        box.setTextColor(Color.WHITE);
        box.setIncludeFontPadding(false);
        box.setText(rec ? "\u2713" : "");
        box.setBackground(rec ? UiKit.roundRect(REC_GREEN, REC_GREEN, UiKit.dp(ctx, 1), UiKit.dp(ctx, 3))
                : UiKit.roundRect(Color.WHITE, 0xFF94A3B8, UiKit.dp(ctx, 1.5f), UiKit.dp(ctx, 3)));
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 18), UiKit.dp(ctx, 18));
        blp.leftMargin = UiKit.dp(ctx, wide ? 16 : 7);
        blp.rightMargin = UiKit.dp(ctx, 9);
        rv.addView(box, blp);
        rv.addView(ReportKit.text(ctx, "Difference recovered", 12.5f, ReportKit.INK, true));
        Double amt = PriceDropModel.num(r.opt("recovered_amount"));
        if (rec && amt != null) {
            TextView am = ReportKit.text(ctx, "  " + Models.fmtUsd(amt), 12.5f, REC_GREEN, true);
            rv.addView(am);
        }
        rv.setContentDescription("Difference recovered: " + (rec ? "yes" + (amt != null ? ", " + Models.fmtUsd(amt) : "") : "no")
                + ". Set by PurchaseBot.");
        b.addView(rv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return b;
    }

    /** Compact colour legend (2 x 2 on the cover, one line unfolded). */
    private static View legend(Context ctx, boolean wide) {
        String[][] l = {{PriceDropModel.GREEN, "Green: drop $3+ with open claim route"},
                {PriceDropModel.YELLOW, "Yellow: drop under $3, or deadline within 5 days"},
                {PriceDropModel.GRAY, "Gray: no change or higher"},
                {PriceDropModel.RED, "Red: expired window or not verified"}};
        List<View> cells = new ArrayList<>();
        for (String[] e : l) {
            int[] tn = tint(e[0]);
            LinearLayout c = new LinearLayout(ctx);
            c.setGravity(Gravity.CENTER_VERTICAL);
            View sq = new View(ctx);
            sq.setBackground(UiKit.roundRect(tn[0], tn[1], UiKit.dp(ctx, 1.5f), UiKit.dp(ctx, 2)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 11), UiKit.dp(ctx, 11));
            lp.rightMargin = UiKit.dp(ctx, 5);
            c.addView(sq, lp);
            c.addView(ReportKit.text(ctx, e[1], 11, ReportKit.MUT, false), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            cells.add(c);
        }
        return UiKit.equalGrid(ctx, cells, wide ? 4 : 2, 6);
    }
}
