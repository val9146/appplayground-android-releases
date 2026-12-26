package space.appplayground.app;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.ColorDrawable;
import android.text.Editable;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.BaseAdapter;
import android.widget.Button;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ListView;
import android.widget.ProgressBar;
import android.widget.ScrollView;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Calendar;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Native report renderers for all App Playground lanes. Zero WebView.
 */
public final class ReportRenderers {
    public interface ReturnActions {
        void onDownloadFridayPdf();
        void onSaveReturn(String date, int revision, String id,
                          String requested, String sent, String received,
                          String hitQuicken, String notes, Dialog dialog, Button saveBtn);
    }

    private static final Set<String> STOCK_BASE = new HashSet<>(Arrays.asList(
            "header", "total", "daily_change", "accounts", "summary", "holdings", "concerns", "tips"));

    private static final String[][] HEALTH_CHARTS = {
            {"weight_trend", "Weight trend", "line"},
            {"daily_steps", "Daily steps", "bar"},
            {"nightly_sleep", "Nightly sleep", "stack"},
            {"heart_rate_trend", "Heart rate trend", "multi"},
            {"readiness_trend", "Readiness trend", "line"}
    };
    private static final String[][] HEALTH_TABLES = {
            {"habits_vs_targets", "Habits vs targets"},
            {"labs", "Labs"},
            {"prescriptions", "Prescriptions"},
            {"appointments", "Appointments"},
            {"open_items", "Open items"},
            {"food_log", "Food log"}
    };
    private static final Set<String> HEALTH_KNOWN = buildHealthKnown();

    private static Set<String> buildHealthKnown() {
        Set<String> s = new HashSet<>(Arrays.asList(
                "header", "last_updated", "sources_checked", "weight", "weight_unit",
                "weight_change", "weight_delta", "weight_change_7d", "weight_change_30d",
                "weight_delta_7d", "weight_delta_30d", "bmi", "sleep", "readiness", "steps",
                "resting_hr", "resting_heart_rate", "food_yesterday", "yesterday_food",
                "food_estimate", "life_expectancy", "charts"));
        for (String[] c : HEALTH_CHARTS) s.add(c[0]);
        for (String[] t : HEALTH_TABLES) s.add(t[0]);
        return s;
    }

    private ReportRenderers() {}

    // ---- 1. STOCKBOT --------------------------------------------------------

    public static void renderStock(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONObject h = x.optJSONObject("header");
        String run = h != null ? Models.optStringOrNull(h, "run") : null;
        String stamp = h != null ? Models.fmtStamp(Models.optStringOrNull(h, "timestamp")) : Models.updatedLabel(row);

        // Dark hero KPI card
        LinearLayout hero = UiKit.darkHeroCard(ctx, 18);
        hero.addView(UiKit.eyebrow(ctx,
                (run == null ? "PORTFOLIO" : run.toUpperCase(Locale.US)) + (stamp.isEmpty() ? "" : " · " + stamp),
                UiKit.LIME));

        if (Models.isFiniteDouble(x.opt("total"))) {
            TextView total = new TextView(ctx);
            total.setText(Models.fmtMoney(x.optDouble("total")));
            total.setTextColor(Color.WHITE);
            total.setTextSize(TypedValue.COMPLEX_UNIT_SP, wide ? 38 : 32);
            total.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            total.setPadding(0, UiKit.dp(ctx, 4), 0, 0);
            hero.addView(total);
        }

        if (Models.isFiniteDouble(x.opt("daily_change"))) {
            double chg = x.optDouble("daily_change");
            TextView chgTv = new TextView(ctx);
            chgTv.setText("Daily change " + (chg > 0 ? "+" : "") + Models.fmtMoney(chg));
            chgTv.setTextColor(chg < 0 ? 0xFFFCA5A5 : UiKit.LIME);
            chgTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
            chgTv.setTypeface(Typeface.DEFAULT_BOLD);
            chgTv.setPadding(0, UiKit.dp(ctx, 4), 0, 0);
            hero.addView(chgTv);
        }

        String summary = Models.optStringOrNull(x, "summary");
        if (summary != null) {
            TextView st = new TextView(ctx);
            st.setText(summary);
            st.setTextColor(0xFFDCE7EA);
            st.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13.5f);
            st.setLineSpacing(UiKit.dp(ctx, 2), 1f);
            st.setPadding(0, UiKit.dp(ctx, 8), 0, 0);
            hero.addView(st);
        }

        // Extra flat header fields as chips
        JSONObject hdrDeep = new JSONObject();
        if (h != null) {
            ViewGroup chips = UiKit.flowRow(ctx, 6, 6);
            boolean anyChip = false;
            Iterator<String> it = h.keys();
            while (it.hasNext()) {
                String k = it.next();
                if ("run".equals(k) || "timestamp".equals(k)) continue;
                Object v = h.opt(k);
                if (v == null || v == JSONObject.NULL) continue;
                if (v instanceof JSONObject || v instanceof JSONArray) {
                    try { hdrDeep.put(k, v); } catch (Exception ignored) {}
                } else {
                    TextView ch = new TextView(ctx);
                    ch.setText(Models.humanLabel(k) + ": " + GenericRenderer.formatScalar(k, v));
                    ch.setTextColor(Color.WHITE);
                    ch.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
                    ch.setBackground(UiKit.roundRect(UiKit.NAVY_CARD, UiKit.NAVY_STROKE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
                    ch.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 3), UiKit.dp(ctx, 8), UiKit.dp(ctx, 3));
                    chips.addView(ch);
                    anyChip = true;
                }
            }
            if (anyChip) {
                LinearLayout.LayoutParams clp = UiKit.matchWrap(UiKit.dp(ctx, 10));
                hero.addView(chips, clp);
            }
        }
        root.addView(hero, UiKit.matchWrap(0));

        // Accounts KPI row
        JSONObject accounts = x.optJSONObject("accounts");
        if (accounts != null && accounts.length() > 0) {
            List<View> accViews = new ArrayList<>();
            Iterator<String> it = accounts.keys();
            while (it.hasNext()) {
                String k = it.next();
                Object v = accounts.opt(k);
                String vs = Models.isFiniteDouble(v) ? Models.fmtMoney(((Number) v).doubleValue()) : GenericRenderer.formatScalar(k, v);
                accViews.add(UiKit.kpiCard(ctx, Models.humanLabel(k), vs, null, 0));
            }
            addKpiGrid(ctx, root, accViews, wide ? 3 : 2, 8);
        }

        // Holdings
        LinearLayout holdCard = UiKit.card(ctx, 14);
        JSONArray holdings = x.optJSONArray("holdings");
        holdCard.addView(UiKit.h2(ctx, "Holdings" + (holdings != null ? " (" + holdings.length() + ")" : "")));
        UiKit.addGap(ctx, holdCard, 8);
        if (holdings == null || holdings.length() == 0) {
            holdCard.addView(UiKit.muted(ctx, "No holdings in this packet."));
        } else {
            for (int i = 0; i < holdings.length(); i++) {
                JSONObject item = holdings.optJSONObject(i);
                if (item == null) continue;
                holdCard.addView(stockHoldingCard(ctx, item), UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 8)));
            }
        }
        root.addView(holdCard, UiKit.matchWrap(UiKit.dp(ctx, 12)));

        // Option concerns + Tips
        LinearLayout cCard = UiKit.card(ctx, 14);
        JSONArray concerns = x.optJSONArray("concerns");
        cCard.addView(UiKit.h2(ctx, "Option concerns" + (concerns != null ? " (" + concerns.length() + ")" : "")));
        UiKit.addGap(ctx, cCard, 8);
        if (concerns == null || concerns.length() == 0) {
            cCard.addView(UiKit.muted(ctx, "No option concerns."));
        } else {
            for (int i = 0; i < concerns.length(); i++) {
                JSONObject c = concerns.optJSONObject(i);
                if (c == null) continue;
                cCard.addView(GenericRenderer.stackedRecordCard(ctx, c, 1), UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 8)));
            }
        }
        UiKit.addGap(ctx, cCard, 12);
        cCard.addView(UiKit.h2(ctx, "Tips"));
        UiKit.addGap(ctx, cCard, 6);
        JSONArray tips = x.optJSONArray("tips");
        if (tips == null || tips.length() == 0) {
            cCard.addView(UiKit.muted(ctx, "No tips."));
        } else {
            GenericRenderer.renderInto(ctx, cCard, "tips", tips, 1);
        }
        root.addView(cCard, UiKit.matchWrap(UiKit.dp(ctx, 12)));

        // Expanded packet sections (KPIs, options book, history charts, watchlists, etc.)
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (STOCK_BASE.contains(k)) continue;
            Object v = x.opt(k);
            if (v == null || v == JSONObject.NULL) continue;
            if (Models.isChartish(k, v)) {
                Models.ChartModel cm = Models.parseChart(Models.humanLabel(k), v, "line");
                if (cm != null) {
                    root.addView(ChartView.buildCard(ctx, cm), UiKit.matchWrap(UiKit.dp(ctx, 12)));
                    continue;
                }
            }
            LinearLayout sec = UiKit.card(ctx, 14);
            sec.addView(UiKit.h2(ctx, Models.humanLabel(k)));
            UiKit.addGap(ctx, sec, 8);
            GenericRenderer.renderInto(ctx, sec, k, v, 0);
            root.addView(sec, UiKit.matchWrap(UiKit.dp(ctx, 12)));
        }
        if (hdrDeep.length() > 0) {
            LinearLayout sec = UiKit.card(ctx, 14);
            sec.addView(UiKit.h2(ctx, "Header details"));
            UiKit.addGap(ctx, sec, 8);
            GenericRenderer.renderInto(ctx, sec, "header_details", hdrDeep, 0);
            root.addView(sec, UiKit.matchWrap(UiKit.dp(ctx, 12)));
        }
    }

    private static LinearLayout stockHoldingCard(Context ctx, JSONObject item) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(UiKit.roundRect(0xFFF8FAFA, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
        int p = UiKit.dp(ctx, 11);
        c.setPadding(p, p, p, p);

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        TextView sym = new TextView(ctx);
        sym.setText(Models.optStringOrNull(item, "stock"));
        sym.setTextColor(UiKit.TEXT);
        sym.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        sym.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        top.addView(sym, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String acct = Models.optStringOrNull(item, "account");
        if (acct != null) top.addView(UiKit.chip(ctx, Models.humanLabel(acct)));
        c.addView(top);

        Double shares = Models.optDoubleObj(item, "shares");
        Double basis = Models.optDoubleObj(item, "cost_basis");
        Double price = Models.optDoubleObj(item, "price");
        if (shares != null && price != null) {
            UiKit.addGap(ctx, c, 6);
            LinearLayout metrics = UiKit.gridRow(ctx, 8);
            String mkt = Models.fmtMoney(shares * price);
            TextView mv = UiKit.bodyText(ctx, "Value: " + mkt);
            mv.setTypeface(Typeface.DEFAULT_BOLD);
            metrics.addView(mv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (basis != null && basis > 0) {
                double pnl = (price - basis) * shares;
                TextView pv = UiKit.bodyText(ctx, (pnl >= 0 ? "+" : "") + Models.fmtMoney(pnl));
                pv.setTextColor(pnl >= 0 ? UiKit.GOOD_FG : UiKit.BAD_FG);
                pv.setTypeface(Typeface.DEFAULT_BOLD);
                pv.setGravity(Gravity.END);
                metrics.addView(pv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            }
            c.addView(metrics);
        }

        UiKit.addGap(ctx, c, 5);
        Iterator<String> it = item.keys();
        while (it.hasNext()) {
            String k = it.next();
            if ("stock".equals(k) || "account".equals(k)) continue;
            Object v = item.opt(k);
            if (v == null || v == JSONObject.NULL) continue;
            c.addView(GenericRenderer.kvRow(ctx, Models.humanLabel(k), k, v), UiKit.matchWrap(UiKit.dp(ctx, 3)));
        }
        return c;
    }

    // ---- 2. RETURN TRACK ----------------------------------------------------

    public static void renderReturns(final Context ctx, LinearLayout root, final Models.ReportRow row,
                                     final boolean isLatest, final String today, final boolean wide,
                                     String activeFilter, final ReturnActions actions, final ReturnPanel.Host host) {
        // PB-304 v2.6.6: modern Return Track (United Day/Light). 4 equal KPI tiles (open,
        // open amount, paid, archived), then uniform return cards (2 columns unfolded, 1 on
        // the cover) each with Paid + Archive, then the Paid and Archived history sections.
        // Tapping "Edit timeline" still opens the "Save timeline" dialog (PB-288).
        final JSONObject x = row.data != null ? row.data : new JSONObject();
        final JSONObject owner = row.owner != null ? row.owner : new JSONObject();
        final List<JSONObject> all = ReportDesign.objs(x.optJSONArray("items"));
        ReportKit.LaneState ls = ReportKit.state("returns", row);
        final boolean canDecide = isLatest && host != null && Models.isNonEmpty(row.date);
        final java.util.Map<String, ReturnDecisions.Decision> local = ReturnPanel.local();
        ReturnDecisions.Totals t = ReturnDecisions.totals(all, owner, local);
        ReturnDecisions.Split split = ReturnDecisions.split(all, owner, local);

        ReportKit.add(ctx, root, ReportKit.kpiGrid(ctx, ReturnDecisions.kpis(t), wide));

        LinearLayout sec = ReportKit.section(ctx, "RETURN TRACK", "Open returns", Models.fmtNum(split.active.size(), 0) + " awaiting your decision");
        LinearLayout bar = ReportKit.hbox(ctx);
        TextView hint = ReportKit.muted(ctx, isLatest
                ? "Mark each return Paid or Archive when it is settled. Edit timeline changes stage dates."
                : "Viewing an archive snapshot (read-only).");
        bar.addView(hint, ReportKit.weight(1f));
        TextView pdf = ReportKit.button(ctx, "Friday PDF", false);
        pdf.setContentDescription("Download Friday summary PDF");
        pdf.setOnClickListener(v -> actions.onDownloadFridayPdf());
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.leftMargin = UiKit.dp(ctx, 10);
        bar.addView(pdf, plp);
        sec.addView(bar, ReportKit.top(ctx, 8));
        View status = ReturnPanel.statusLine(ctx);
        if (status != null) sec.addView(status, ReportKit.top(ctx, 8));
        if (t.discrepancyCount > 0) {
            sec.addView(flagBox(ctx, "Return Bot flagged " + t.discrepancyCount + (t.discrepancyCount == 1 ? " discrepancy" : " discrepancies"),
                    "Its numbers differ from your entry on the card" + (t.discrepancyCount == 1 ? "" : "s") + " marked \u26A0 Discrepancy.", true), ReportKit.top(ctx, 8));
        }
        sec.addView(returnGrid(ctx, split.active, all, owner, local, row, canDecide, today, wide, actions, host,
                "No open returns \u2014 everything is paid or archived."), ReportKit.top(ctx, 10));
        ReportKit.add(ctx, root, sec);

        LinearLayout paid = ReportKit.section(ctx, "COMPLETED", "Paid",
                Models.fmtNum(split.paid.size(), 0) + " paid \u00B7 " + Models.fmtUsd(t.paidAmount));
        paid.addView(returnGrid(ctx, split.paid, all, owner, local, row, false, today, wide, actions, host,
                "Nothing marked paid yet."), ReportKit.top(ctx, 10));
        ReportKit.add(ctx, root, paid);

        LinearLayout arch = ReportKit.section(ctx, "HISTORY", "Archived", Models.fmtNum(split.archived.size(), 0) + " archived");
        arch.addView(returnGrid(ctx, split.archived, all, owner, local, row, false, today, wide, actions, host,
                "Nothing archived yet."), ReportKit.top(ctx, 10));
        ReportKit.add(ctx, root, arch);

        ReportKit.add(ctx, root, ReportKit.more(ctx, "More details", ReportKit.without(x, ReportKit.set("items", "images")), ls, wide));
    }

    /** Uniform return cards: equal width, equal height per row; 2 columns unfolded, 1 folded. */
    private static View returnGrid(Context ctx, List<JSONObject> list, List<JSONObject> all, JSONObject owner,
                                   java.util.Map<String, ReturnDecisions.Decision> local, Models.ReportRow row,
                                   boolean canDecide, String today, boolean wide, ReturnActions actions,
                                   ReturnPanel.Host host, String empty) {
        if (list.isEmpty()) {
            TextView t = ReportKit.text(ctx, empty, 13, ReportKit.MUT2, false);
            t.setGravity(Gravity.CENTER);
            t.setBackground(UiKit.roundRect(ReportKit.ROW_ALT, 0xFFCBD5E1, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
            int p = UiKit.dp(ctx, 14);
            t.setPadding(p, p, p, p);
            return t;
        }
        List<View> cards = new ArrayList<>();
        for (JSONObject item : ReturnDecisions.ordered(list)) {
            String id = item.optString("id", "");
            ReturnDecisions.Decision d = ReturnDecisions.decisionOf(owner, id, local);
            cards.add(buildReturnCard(ctx, item, owner.optJSONObject(id), d, canDecide && d == null
                    ? ReturnPanel.actions(ctx, host, row, item, today) : null,
                    canDecide && d == null ? (View.OnClickListener) v -> showReturnEditDialog(ctx, row, item, owner.optJSONObject(id), true, today, actions) : null));
        }
        return UiKit.equalGrid(ctx, cards, FoldGrid.sectionCols(2, wide), 12);
    }

    private static View flagBox(Context ctx, String head, String body, boolean bad) {
        LinearLayout b = ReportKit.vbox(ctx);
        b.setBackground(UiKit.roundRect(bad ? 0xFFFEF2F2 : 0xFFFFFBEB, bad ? 0xFFFECACA : 0xFFFDE68A, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        int p = UiKit.dp(ctx, 9);
        b.setPadding(p + UiKit.dp(ctx, 1), p, p + UiKit.dp(ctx, 1), p);
        TextView h = ReportKit.text(ctx, head.toUpperCase(Locale.US), 10, bad ? 0xFFB91C1C : 0xFF92400E, true);
        h.setLetterSpacing(0.05f);
        b.addView(h);
        if (body != null && !body.isEmpty()) b.addView(ReportKit.text(ctx, body, 12.5f, bad ? 0xFF7F1D1D : 0xFF78350F, false));
        return b;
    }

    /** One stage tile (Requested / Sent / Received / Hit Quicken): green when set. */
    private static View stageTile(Context ctx, String label, String value) {
        LinearLayout c = ReportKit.vbox(ctx);
        boolean on = value != null;
        c.setBackground(UiKit.roundRect(on ? 0xFFECFDF5 : ReportKit.ROW_ALT, on ? 0xFFA7F3D0 : ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        c.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 6), UiKit.dp(ctx, 8), UiKit.dp(ctx, 6));
        TextView l = ReportKit.text(ctx, label.toUpperCase(Locale.US), 10, ReportKit.MUT, true);
        l.setSingleLine(true);
        l.setEllipsize(android.text.TextUtils.TruncateAt.END);
        l.setLetterSpacing(0.04f);
        c.addView(l);
        TextView v = ReportKit.text(ctx, on ? value : "\u2014", 12.5f, ReportKit.INK, true);
        v.setSingleLine(true);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        c.addView(v);
        return c;
    }

    private static String stageDay(String v) {
        if (v == null) return null;
        return v.matches("^\\d{4}-\\d{2}-\\d{2}$") ? Models.fmtDay(v) : v;
    }

    /**
     * PB-304: modern return card. Vendor eyebrow, product title, amount + id, status chips
     * (status, "Unverified (OnePay)", "⚠ Discrepancy", Paid / Archived), a 2x2 stage grid,
     * evidence / bot notes / owner notes, the discrepancy box, the decision details and, at
     * the bottom, Paid + Archive (open cards) and "Edit timeline".
     */
    static LinearLayout buildReturnCard(Context ctx, JSONObject item, JSONObject ownObj,
                                        ReturnDecisions.Decision d, View decisionActions,
                                        View.OnClickListener onEdit) {
        ReturnDecisions.Flags f = ReturnDecisions.flags(item);
        LinearLayout c = ReportKit.vbox(ctx);
        int border = f.discrepancy ? 0xFFFCA5A5 : ReportKit.LINE;
        c.setBackground(UiKit.roundRect(d != null && !d.isPaid() ? ReportKit.ROW_ALT : Color.WHITE, border, UiKit.dp(ctx, f.discrepancy ? 2 : 1), UiKit.dp(ctx, 14)));
        int p = UiKit.dp(ctx, 12);
        c.setPadding(p + UiKit.dp(ctx, 2), p, p + UiKit.dp(ctx, 2), p);

        LinearLayout top = ReportKit.hbox(ctx);
        top.setGravity(Gravity.TOP);
        LinearLayout left = ReportKit.vbox(ctx);
        String vendor = Models.optStringOrNull(item, "vendor");
        if (vendor != null) left.addView(ReportKit.eyebrow(ctx, vendor.toUpperCase(Locale.US)));
        TextView prodTv = ReportKit.text(ctx, ReturnPanel.title(item), 14.5f, ReportKit.NAVY, true);
        prodTv.setMaxLines(3);
        prodTv.setEllipsize(android.text.TextUtils.TruncateAt.END);
        left.addView(prodTv);
        top.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        LinearLayout right = ReportKit.vbox(ctx);
        right.setGravity(Gravity.END);
        double amt = Models.isFiniteDouble(item.opt("amount")) ? item.optDouble("amount") : 0;
        TextView amtTv = ReportKit.text(ctx, Models.fmtUsd(amt), 17, ReportKit.INK, true);
        amtTv.setGravity(Gravity.END);
        right.addView(amtTv);
        TextView idTv = ReportKit.text(ctx, item.optString("id", ""), 11, ReportKit.MUT2, true);
        idTv.setGravity(Gravity.END);
        right.addView(idTv);
        LinearLayout.LayoutParams rlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        rlp.leftMargin = UiKit.dp(ctx, 10);
        top.addView(right, rlp);
        c.addView(top);

        // Chips: status, verification, discrepancy, decision. Wrap onto lines of 2.
        List<View> chips = new ArrayList<>();
        chips.add(ReportKit.badge(ctx, Models.returnStatus(item)));
        if (f.onepay) chips.add(ReportKit.badge(ctx, ReturnDecisions.ONEPAY_LABEL, "warn"));
        else if (!f.verificationLabel.isEmpty()) chips.add(ReportKit.badge(ctx, f.verificationLabel, "verified".equals(f.verification) ? "good" : "sky"));
        if (f.discrepancy) chips.add(ReportKit.badge(ctx, "\u26A0 Discrepancy", "bad"));
        if (d != null) chips.add(ReportKit.badge(ctx, d.isPaid() ? "Paid" : "Archived", d.isPaid() ? "good" : ""));
        for (int i = 0; i < chips.size(); i += 2) {
            LinearLayout cr = ReportKit.hbox(ctx);
            for (int j = i; j < Math.min(i + 2, chips.size()); j++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                if (j > i) lp.leftMargin = UiKit.dp(ctx, 6);
                ((TextView) chips.get(j)).setMaxWidth(UiKit.dp(ctx, 240));
                cr.addView(chips.get(j), lp);
            }
            c.addView(cr, ReportKit.top(ctx, i == 0 ? 8 : 5));
        }

        // Stages: 2x2 grid (labels never break mid-word).
        String sentOut = Models.optStringOrNull(item, "sent_out");
        String sent = sentOut != null && sentOut.matches("^\\d{4}-\\d{2}-\\d{2}$") ? sentOut
                : Models.optStringOrNull(item, "sent") != null ? Models.optStringOrNull(item, "sent") : sentOut;
        List<View> st = new ArrayList<>();
        st.add(stageTile(ctx, "Requested", stageDay(Models.optStringOrNull(item, "requested"))));
        st.add(stageTile(ctx, "Sent", stageDay(sent)));
        st.add(stageTile(ctx, "Received", stageDay(Models.optStringOrNull(item, "received"))));
        st.add(stageTile(ctx, "Hit Quicken", stageDay(Models.optStringOrNull(item, "hit_quicken"))));
        c.addView(UiKit.equalGrid(ctx, st, 2, 6), ReportKit.top(ctx, 8));

        String ev = Models.optStringOrNull(item, "evidence");
        if (ev != null) c.addView(labelled(ctx, "Evidence", ev, ReportKit.MUT, 4), ReportKit.top(ctx, 8));
        String notes = Models.optStringOrNull(item, "notes");
        if (notes != null) c.addView(labelled(ctx, "Return Bot notes", notes, ReportKit.MUT, 4), ReportKit.top(ctx, 6));
        String ownNotes = ownObj != null ? Models.optStringOrNull(ownObj, "notes") : null;
        if (ownNotes != null) c.addView(labelled(ctx, "Your notes", ownNotes, ReportKit.BLUE, 4), ReportKit.top(ctx, 6));
        if (f.discrepancy) {
            c.addView(flagBox(ctx, "Discrepancy \u00B7 Return Bot's numbers differ from yours",
                    f.note.isEmpty() ? "Return Bot found a mismatch" : f.note, true), ReportKit.top(ctx, 8));
        } else if (f.onepay && !f.note.isEmpty()) {
            c.addView(flagBox(ctx, ReturnDecisions.ONEPAY_LABEL, f.note, false), ReportKit.top(ctx, 8));
        }

        if (d != null) {
            View line = ReportKit.divider(ctx);
            c.addView(line, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 1)));
            ((LinearLayout.LayoutParams) line.getLayoutParams()).topMargin = UiKit.dp(ctx, 8);
            if (d.isPaid()) {
                List<View> kv = new ArrayList<>();
                kv.add(labelled(ctx, "Date paid", d.paidDate != null ? Models.fmtDay(d.paidDate) : "\u2014", ReportKit.MUT, 2));
                kv.add(labelled(ctx, "Card", d.card != null ? d.card : d.originalMethod ? "Original payment method" : "\u2014", ReportKit.MUT, 2));
                c.addView(UiKit.equalGrid(ctx, kv, 2, 8), ReportKit.top(ctx, 8));
                if (d.originalMethod) c.addView(labelled(ctx, "Original payment method", "Return Bot will look it up and finalize", ReportKit.MUT, 3), ReportKit.top(ctx, 6));
                if (d.notes != null) c.addView(labelled(ctx, "Notes", d.notes, ReportKit.MUT, 6), ReportKit.top(ctx, 6));
            } else {
                c.addView(labelled(ctx, ReturnDecisions.ARCHIVE_PROMPT, d.notes != null ? d.notes : "\u2014", ReportKit.MUT, 8), ReportKit.top(ctx, 8));
            }
            c.addView(labelled(ctx, "Return Bot", d.acknowledged() ? "Acknowledged" : "Awaiting Return Bot", ReportKit.MUT, 2), ReportKit.top(ctx, 6));
        }

        // Bottom: Paid + Archive, then Edit timeline (open cards only). A flexible spacer
        // keeps the buttons on the same baseline in equal-height rows.
        View spacer = new View(ctx);
        c.addView(spacer, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));
        if (decisionActions != null) c.addView(decisionActions, ReportKit.top(ctx, 10));
        if (onEdit != null) {
            TextView edit = ReportKit.text(ctx, "Edit timeline", 13, ReportKit.BLUE, true);
            edit.setGravity(Gravity.CENTER);
            edit.setMinHeight(UiKit.dp(ctx, 44));
            edit.setClickable(true);
            edit.setFocusable(true);
            edit.setContentDescription("Edit timeline: " + ReturnPanel.title(item));
            edit.setOnClickListener(onEdit);
            c.addView(edit, ReportKit.top(ctx, 2));
        }
        c.setContentDescription(ReturnPanel.title(item) + ", " + Models.fmtUsd(amt) + ", " + Models.returnStatus(item)
                + (f.discrepancy ? ", discrepancy" : "") + (f.onepay ? ", " + ReturnDecisions.ONEPAY_LABEL : "")
                + (d != null ? (d.isPaid() ? ", paid" : ", archived") : ""));
        return c;
    }

    private static View labelled(Context ctx, String label, String value, int labelColor, int maxLines) {
        LinearLayout ll = ReportKit.vbox(ctx);
        TextView lb = ReportKit.text(ctx, label.toUpperCase(Locale.US), 10, labelColor, true);
        lb.setLetterSpacing(0.04f);
        ll.addView(lb);
        TextView v = ReportKit.text(ctx, value, 12.5f, 0xFF334155, false);
        v.setMaxLines(maxLines);
        v.setEllipsize(android.text.TextUtils.TruncateAt.END);
        ll.addView(v);
        return ll;
    }

    private static LinearLayout miniMeta(Context ctx, String label, String value) {
        LinearLayout ll = new LinearLayout(ctx);
        ll.setOrientation(LinearLayout.VERTICAL);
        TextView lb = UiKit.muted(ctx, label);
        lb.setTextSize(TypedValue.COMPLEX_UNIT_SP, 10.5f);
        TextView vl = new TextView(ctx);
        vl.setText(value);
        vl.setTextColor(UiKit.TEXT);
        vl.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        vl.setTypeface(Typeface.create("sans-serif-medium", Typeface.NORMAL));
        ll.addView(lb);
        ll.addView(vl);
        return ll;
    }

    private static void showReturnEditDialog(Context ctx, Models.ReportRow row, JSONObject item,
                                             JSONObject ownObj, boolean editable, String today,
                                             ReturnActions actions) {
        Dialog dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        ScrollView sv = new ScrollView(ctx);
        LinearLayout box = UiKit.card(ctx, 18);
        box.setBackground(UiKit.roundRect(UiKit.CARD, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 20)));

        String prod = Models.optStringOrNull(item, "product");
        if (prod == null) prod = Models.optStringOrNull(item, "item");
        box.addView(UiKit.eyebrow(ctx, Models.optStringOrNull(item, "vendor") != null ? Models.optStringOrNull(item, "vendor") : "RETURN TIMELINE", ReportKit.BLUE));
        TextView dlgTitle = UiKit.h2(ctx, prod == null ? "Return item" : prod);
        dlgTitle.setTextColor(ReportKit.NAVY);
        box.addView(dlgTitle);
        double amt = Models.isFiniteDouble(item.opt("amount")) ? item.optDouble("amount") : 0;
        box.addView(UiKit.muted(ctx, Models.fmtUsd(amt) + " · " + Models.returnStatus(item)
                + " · Evidence: " + (Models.optStringOrNull(item, "evidence") != null ? Models.optStringOrNull(item, "evidence") : "Pending")));
        UiKit.addGap(ctx, box, 12);

        String[] keys = {"requested", "sent", "received", "hit_quicken"};
        String[] labels = {"Requested", "Sent out", "Received", "Hit Quicken"};
        final String[] vals = new String[4];
        final CheckBox[] cbs = new CheckBox[4];
        final Button[] dateBtns = new Button[4];

        for (int i = 0; i < 4; i++) {
            final int idx = i;
            vals[i] = Models.optStringOrNull(item, keys[i]);
            LinearLayout stage = new LinearLayout(ctx);
            stage.setOrientation(LinearLayout.HORIZONTAL);
            stage.setGravity(Gravity.CENTER_VERTICAL);
            stage.setBackground(UiKit.roundRect(0xFFF8FAFA, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
            stage.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 6), UiKit.dp(ctx, 8), UiKit.dp(ctx, 6));

            CheckBox cb = new CheckBox(ctx);
            cb.setText(labels[i]);
            cb.setTextColor(UiKit.TEXT);
            cb.setChecked(vals[i] != null);
            cb.setEnabled(editable);
            cbs[i] = cb;
            stage.addView(cb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

            Button db = UiKit.outlineButton(ctx, vals[i] != null ? Models.fmtDay(vals[i]) : "Set date");
            db.setEnabled(editable);
            dateBtns[i] = db;
            stage.addView(db);

            cb.setOnCheckedChangeListener((buttonView, checked) -> {
                if (checked && vals[idx] == null) {
                    vals[idx] = Models.isNonEmpty(today) ? today : isoToday();
                    db.setText(Models.fmtDay(vals[idx]));
                } else if (!checked) {
                    vals[idx] = null;
                    db.setText("Set date");
                }
            });
            db.setOnClickListener(v -> {
                Calendar cal = Calendar.getInstance();
                if (vals[idx] != null && vals[idx].matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                    String[] p = vals[idx].split("-");
                    cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
                }
                new DatePickerDialog(ctx, (view, y, m, d) -> {
                    vals[idx] = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
                    cb.setChecked(true);
                    db.setText(Models.fmtDay(vals[idx]));
                }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH)).show();
            });
            box.addView(stage, UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 7)));
        }

        UiKit.addGap(ctx, box, 12);
        box.addView(UiKit.eyebrow(ctx, "Owner notes", ReportKit.MUT));
        EditText notesEt = UiKit.input(ctx, "Add notes (optional)");
        notesEt.setSingleLine(false);
        notesEt.setMinLines(3);
        notesEt.setGravity(Gravity.TOP | Gravity.START);
        notesEt.setEnabled(editable);
        String existingNotes = ownObj != null ? Models.optStringOrNull(ownObj, "notes") : null;
        if (existingNotes != null) notesEt.setText(existingNotes);
        box.addView(notesEt, UiKit.matchWrap(UiKit.dp(ctx, 5)));

        UiKit.addGap(ctx, box, 14);
        LinearLayout btnRow = UiKit.gridRow(ctx, 8);
        Button cancel = UiKit.outlineButton(ctx, editable ? "Cancel" : "Close");
        cancel.setOnClickListener(v -> dlg.dismiss());
        btnRow.addView(cancel, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (editable) {
            Button save = UiKit.primaryButton(ctx, "Save timeline");
            save.setBackground(UiKit.rippleCard(ctx, ReportKit.BLUE, ReportKit.BLUE, 12));
            LinearLayout.LayoutParams slp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.3f);
            slp.leftMargin = UiKit.dp(ctx, 8);
            btnRow.addView(save, slp);
            save.setOnClickListener(v -> actions.onSaveReturn(
                    row.date, row.revision, item.optString("id", ""),
                    vals[0], vals[1], vals[2], vals[3],
                    notesEt.getText().toString(), dlg, save));
        }
        box.addView(btnRow);
        sv.addView(box);
        dlg.setContentView(sv);
        Window w = dlg.getWindow();
        if (w != null) {
            w.setBackgroundDrawable(new ColorDrawable(Color.TRANSPARENT));
            w.setGravity(Gravity.BOTTOM | Gravity.CENTER_HORIZONTAL);
            int maxW = Math.min(ctx.getResources().getDisplayMetrics().widthPixels - UiKit.dp(ctx, 16), UiKit.dp(ctx, 640));
            w.setLayout(maxW, ViewGroup.LayoutParams.WRAP_CONTENT);
        }
        dlg.show();
    }

    private static String isoToday() {
        Calendar c = Calendar.getInstance();
        return String.format(Locale.US, "%04d-%02d-%02d",
                c.get(Calendar.YEAR), c.get(Calendar.MONTH) + 1, c.get(Calendar.DAY_OF_MONTH));
    }

    // ---- 3. HEALTH SUMMARY --------------------------------------------------

    public static void renderHealth(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide) {
        renderHealth(ctx, root, row, wide, null);
    }

    /**
     * PB-336 v2.6.10: "Today at a glance" header card with a prominent "Export PDF"
     * button (Health day/ reports only). The button downloads the server-rendered
     * Health Report PDF and opens the share sheet (MainActivity.exportHealthPdf).
     */
    public static View buildHealthExportCard(Context ctx, Models.ReportRow row, boolean wide, final Runnable onExportPdf) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONObject h = x.optJSONObject("header");
        String upd = h != null ? h.optString("last_updated", "") : "";
        if (upd.isEmpty()) upd = x.optString("last_updated", "");
        LinearLayout card = ReportKit.section(ctx, "HEALTH SUMMARY", "Today at a glance", null);
        TextView note = ReportKit.muted(ctx, !upd.isEmpty() ? "Updated " + upd : "Your health report as a PDF");
        TextView btn = ReportKit.text(ctx, "Export PDF", 15, android.graphics.Color.WHITE, true);
        btn.setGravity(android.view.Gravity.CENTER);
        btn.setSingleLine(true);
        btn.setBackground(UiKit.rippleCard(ctx, ReportKit.BLUE, ReportKit.BLUE, 12));
        btn.setPadding(UiKit.dp(ctx, 18), UiKit.dp(ctx, 10), UiKit.dp(ctx, 18), UiKit.dp(ctx, 10));
        btn.setMinHeight(UiKit.dp(ctx, 46));
        btn.setClickable(true);
        btn.setFocusable(true);
        btn.setContentDescription("Export PDF of this Health report");
        btn.setTag("health_export_pdf");
        btn.setOnClickListener(v -> { if (onExportPdf != null) onExportPdf.run(); });
        if (wide) {
            LinearLayout bar = ReportKit.hbox(ctx);
            bar.setGravity(android.view.Gravity.CENTER_VERTICAL);
            bar.addView(note, ReportKit.weight(1f));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            lp.leftMargin = UiKit.dp(ctx, 12);
            bar.addView(btn, lp);
            card.addView(bar, ReportKit.top(ctx, 8));
        } else {
            card.addView(note, ReportKit.top(ctx, 6));
            card.addView(btn, ReportKit.top(ctx, 10));
        }
        return card;
    }

    public static void renderHealth(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide, Runnable onExportPdf) {
        // PB-289 v2.6.2: United-style KPI cards, life expectancy card, sources drawer,
        // charts and clean tables. Weight / steps / sleep are units, never currency.
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONObject h = x.optJSONObject("header");
        ReportKit.LaneState ls = ReportKit.state("health", row);
        Object srcRaw = h != null && h.has("sources_checked") ? h.opt("sources_checked") : x.opt("sources_checked");
        List<HealthSources.Source> sources = HealthSources.parse(srcRaw);

        if (onExportPdf != null && row.metrics == null && Comments.healthPdfPath(row.key) != null)
            ReportKit.add(ctx, root, buildHealthExportCard(ctx, row, wide, onExportPdf));

        ReportKit.add(ctx, root, ReportKit.kpiGrid(ctx, ReportDesign.healthKpis(x), wide));

        // PB-278: "Life expectancy & how to extend it" directly below the KPI row.
        HealthModel.LifeExpectancy le = HealthModel.parseLifeExpectancy(x.opt("life_expectancy"));
        if (le.hasCard) ReportKit.add(ctx, root, buildLifeCard(ctx, le));

        // Data Sources (N): compact, collapsed-by-default drawer under the KPIs
        if (!sources.isEmpty()) ReportKit.add(ctx, root, buildSourcesDrawer(ctx, sources));

        // 5 Canvas charts
        JSONObject ch = x.optJSONObject("charts");
        List<View> chartCards = new ArrayList<>();
        List<String> emptyNames = new ArrayList<>();
        for (String[] def : HEALTH_CHARTS) {
            Object src = ch != null && ch.has(def[0]) ? ch.opt(def[0]) : x.opt(def[0]);
            Models.ChartModel cm = HealthModel.isEmptyData(src) ? null : Models.parseChart(def[1], src, def[2]);
            if (cm != null) {
                chartCards.add(ChartView.buildCard(ctx, cm));
            } else {
                emptyNames.add(def[1]);
            }
        }
        if (!chartCards.isEmpty()) {
            // PB-291: charts pair 2-up (equal width + height) unfolded, stack folded.
            ReportKit.add(ctx, root, ReportKit.cardRow(ctx, chartCards, wide));
        }

        // Tables as clean section cards (PB-278: empty ones collapse into one line)
        for (String[] tbl : HEALTH_TABLES) {
            Object tv = x.opt(tbl[0]);
            if (HealthModel.isEmptyTable(tv)) {
                emptyNames.add(tbl[1]);
                continue;
            }
            String sub = tv instanceof JSONArray ? ReportKit.items(((JSONArray) tv).length(), "item") : null;
            LinearLayout card = ReportKit.section(ctx, "HEALTH", tbl[1], sub);
            LinearLayout b = ReportKit.vbox(ctx);
            ReportKit.any(ctx, b, tbl[0], tv, 0, ls, wide);
            card.addView(b, ReportKit.top(ctx, 8));
            ReportKit.add(ctx, root, card);
        }
        if (!emptyNames.isEmpty()) {
            LinearLayout nd = ReportKit.card(ctx, 10);
            nd.addView(ReportKit.muted(ctx, "No data yet: " + String.join(" · ", emptyNames)));
            ReportKit.add(ctx, root, nd);
        }

        // Any extra fields in "More details" (never raw JSON)
        JSONObject extra = new JSONObject();
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (!HEALTH_KNOWN.contains(k) && !x.isNull(k) && !"images".equals(k)) {
                try { extra.put(k, x.opt(k)); } catch (Exception ignored) {}
            }
        }
        ReportKit.add(ctx, root, ReportKit.more(ctx, "More details", extra, ls, wide));
    }

    /** PB-278: baseline sentence, Change | Adds (years) list, combined gain line, ONE disclaimer. */
    private static View buildLifeCard(Context ctx, HealthModel.LifeExpectancy le) {
        LinearLayout card = ReportKit.section(ctx, "LONGEVITY", "Life expectancy & how to extend it", null);
        UiKit.addGap(ctx, card, 6);
        if (!le.rows.isEmpty()) {
            if (!le.baseline.isEmpty()) {
                card.addView(UiKit.bodyText(ctx, le.baseline));
                UiKit.addGap(ctx, card, 8);
            }
            card.addView(lifeRow(ctx, "Change", null, "Adds (years)", true));
            for (int i = 0; i < le.rows.size(); i++) {
                HealthModel.Row r = le.rows.get(i);
                View rv = lifeRow(ctx, r.change, r.detail, r.adds, false);
                if (i % 2 == 1) rv.setBackgroundColor(0xFFF8FAFC);
                card.addView(rv);
            }
            for (String o : le.other) {
                UiKit.addGap(ctx, card, 6);
                card.addView(UiKit.bodyText(ctx, o));
            }
            if (!le.combined.isEmpty()) {
                UiKit.addGap(ctx, card, 8);
                TextView c = UiKit.bodyText(ctx, le.combined);
                c.setTypeface(Typeface.DEFAULT_BOLD);
                card.addView(c);
            }
        } else {
            // Unparseable note: plain wrapped text, line breaks kept, no pill/badge.
            card.addView(UiKit.bodyText(ctx, le.plain));
        }
        UiKit.addGap(ctx, card, 8);
        TextView d = UiKit.muted(ctx, HealthModel.LE_DISCLAIMER);
        d.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
        d.setTypeface(Typeface.DEFAULT, Typeface.ITALIC);
        card.addView(d);
        return card;
    }

    private static View lifeRow(Context ctx, String change, String detail, String adds, boolean head) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        int p = UiKit.dp(ctx, 8);
        row.setPadding(p, p, p, p);
        if (head) row.setBackgroundColor(ReportKit.NAVY);
        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        TextView c = new TextView(ctx);
        c.setText(change);
        c.setTextSize(TypedValue.COMPLEX_UNIT_SP, head ? 12.5f : 13.5f);
        c.setTextColor(head ? Color.WHITE : UiKit.TEXT);
        if (head) c.setTypeface(Typeface.DEFAULT_BOLD);
        left.addView(c);
        if (detail != null && !detail.isEmpty()) {
            TextView dt = UiKit.muted(ctx, detail);
            dt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            left.addView(dt);
        }
        row.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        TextView a = new TextView(ctx);
        a.setText(adds);
        a.setTextSize(TypedValue.COMPLEX_UNIT_SP, head ? 12.5f : 13.5f);
        a.setTypeface(Typeface.DEFAULT_BOLD);
        a.setTextColor(head ? Color.WHITE : ReportKit.EM);
        a.setGravity(Gravity.END);
        a.setPadding(UiKit.dp(ctx, 10), 0, 0, 0);
        row.addView(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** Collapsible "Data Sources (N)" card. Collapsed by default so KPIs stay prominent. */
    private static View buildSourcesDrawer(Context ctx, List<HealthSources.Source> sources) {
        LinearLayout card = ReportKit.card(ctx, 12);

        // Header row (tap to toggle)
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setFocusable(true);
        header.setMinimumHeight(UiKit.dp(ctx, 40));

        TextView title = ReportKit.title(ctx, "Data Sources (" + sources.size() + ")");
        title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        header.addView(title);

        // Compact status-dot summary while collapsed
        LinearLayout dots = new LinearLayout(ctx);
        dots.setOrientation(LinearLayout.HORIZONTAL);
        dots.setGravity(Gravity.CENTER_VERTICAL);
        dots.setPadding(UiKit.dp(ctx, 10), 0, 0, 0);
        if (!HealthSources.allPlain(sources)) {
            for (int i = 0; i < Math.min(sources.size(), 16); i++) {
                LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 8), UiKit.dp(ctx, 8));
                dlp.rightMargin = UiKit.dp(ctx, 4);
                dots.addView(statusDot(ctx, sources.get(i).tone(), 8), dlp);
            }
        }
        header.addView(dots, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        final TextView chevron = new TextView(ctx);
        chevron.setText("Show ▾");
        chevron.setTextColor(ReportKit.BLUE);
        chevron.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        chevron.setTypeface(Typeface.DEFAULT_BOLD);
        header.addView(chevron);
        card.addView(header);

        // Body (hidden until expanded)
        final LinearLayout body = new LinearLayout(ctx);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setVisibility(View.GONE);
        body.setPadding(0, UiKit.dp(ctx, 6), 0, 0);

        if (HealthSources.allPlain(sources)) {
            ViewGroup chips = UiKit.flowRow(ctx, 6, 5);
            for (HealthSources.Source s : sources) chips.addView(UiKit.chip(ctx, s.name));
            body.addView(chips);
        } else {
            for (int i = 0; i < sources.size(); i++) {
                HealthSources.Source s = sources.get(i);
                if (i > 0) {
                    View div = new View(ctx);
                    div.setBackgroundColor(ReportKit.LINE);
                    LinearLayout.LayoutParams dv = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1);
                    dv.topMargin = UiKit.dp(ctx, 7);
                    dv.bottomMargin = UiKit.dp(ctx, 7);
                    body.addView(div, dv);
                }
                body.addView(sourceRow(ctx, s));
            }
        }
        card.addView(body);

        final boolean[] open = {false};
        header.setContentDescription("Data Sources, " + sources.size() + " items, collapsed");
        header.setOnClickListener(v -> {
            open[0] = !open[0];
            body.setVisibility(open[0] ? View.VISIBLE : View.GONE);
            chevron.setText(open[0] ? "Hide ▴" : "Show ▾");
            header.setContentDescription("Data Sources, " + sources.size() + " items, " + (open[0] ? "expanded" : "collapsed"));
        });
        return card;
    }

    private static View sourceRow(Context ctx, HealthSources.Source s) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.VERTICAL);

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 10), UiKit.dp(ctx, 10));
        dlp.rightMargin = UiKit.dp(ctx, 8);
        top.addView(statusDot(ctx, s.tone(), 10), dlp);
        TextView name = new TextView(ctx);
        name.setText(s.name);
        name.setTextColor(UiKit.TEXT);
        name.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        name.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        top.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        top.addView(ReportKit.badge(ctx, s.status != null ? s.status : "Unknown",
                s.tone() == HealthSources.TONE_OK ? "good" : s.tone() == HealthSources.TONE_WARN ? "warn" : s.tone() == HealthSources.TONE_BAD ? "bad" : "plain"));
        row.addView(top);

        if (s.notes != null) {
            TextView n = UiKit.muted(ctx, s.notes);
            n.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            n.setPadding(UiKit.dp(ctx, 18), UiKit.dp(ctx, 3), 0, 0);
            row.addView(n);
        }
        if (s.lastChecked != null) {
            TextView lc = UiKit.muted(ctx, "Last checked " + s.lastChecked);
            lc.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            lc.setPadding(UiKit.dp(ctx, 18), UiKit.dp(ctx, 2), 0, 0);
            row.addView(lc);
        }
        return row;
    }

    private static View statusDot(Context ctx, int tone, int sizeDp) {
        int color;
        switch (tone) {
            case HealthSources.TONE_OK: color = 0xFF16A34A; break;     // green
            case HealthSources.TONE_WARN: color = 0xFFF59E0B; break;   // amber
            case HealthSources.TONE_BAD: color = 0xFFDC2626; break;    // red
            default: color = 0xFF94A3B8;                               // grey
        }
        View dot = new View(ctx);
        dot.setBackground(UiKit.roundRect(color, Color.TRANSPARENT, 0, UiKit.dp(ctx, sizeDp / 2f)));
        return dot;
    }

    // ---- 4. CREDIT CARD MAX (virtualized ListView for 2,790+ offers!) -------

    public static View buildCardsScreen(Context ctx, Models.ReportRow row) {
        LinearLayout container = new LinearLayout(ctx);
        container.setOrientation(LinearLayout.VERTICAL);

        JSONArray rawOffers = row.data != null ? row.data.optJSONArray("offers") : null;
        final List<JSONObject> allOffers = new ArrayList<>();
        Set<String> statusSet = new LinkedHashSet<>();
        statusSet.add("All");
        if (rawOffers != null) {
            for (int i = 0; i < rawOffers.length(); i++) {
                JSONObject o = rawOffers.optJSONObject(i);
                if (o == null) continue;
                allOffers.add(o);
                String st = Models.optStringOrNull(o, "status");
                if (st != null) statusSet.add(st);
            }
        }

        final String[] activeStatus = {"All"};
        final List<JSONObject> filtered = new ArrayList<>(allOffers);

        LinearLayout headerCard = UiKit.card(ctx, 12);
        final TextView countTv = UiKit.eyebrow(ctx, allOffers.size() + " offers · instant native filter", UiKit.GREEN);
        headerCard.addView(countTv);
        EditText search = UiKit.input(ctx, "Search merchant, card, category or offer…");
        search.setSingleLine(true);
        headerCard.addView(search, UiKit.matchWrap(UiKit.dp(ctx, 6)));

        final ViewGroup chipRow = UiKit.flowRow(ctx, 6, 5);
        final List<Button> filterBtns = new ArrayList<>();
        final BaseAdapter adapter = new CardsAdapter(ctx, filtered);

        Runnable applyFilter = () -> {
            String q = search.getText().toString();
            String st = activeStatus[0];
            filtered.clear();
            for (JSONObject o : allOffers) {
                if (!"All".equals(st) && !st.equalsIgnoreCase(Models.optStringOrNull(o, "status"))) continue;
                if (!Models.matchesSearch(q, o)) continue;
                filtered.add(o);
            }
            countTv.setText(filtered.size() + " of " + allOffers.size() + " offers");
            adapter.notifyDataSetChanged();
        };

        for (final String st : statusSet) {
            Button b = new Button(ctx);
            b.setText(st);
            b.setAllCaps(false);
            b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11.5f);
            b.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 4), UiKit.dp(ctx, 10), UiKit.dp(ctx, 4));
            b.setMinHeight(UiKit.dp(ctx, 30));
            b.setMinimumHeight(UiKit.dp(ctx, 30));
            b.setOnClickListener(v -> {
                activeStatus[0] = st;
                for (Button fb : filterBtns) styleChipBtn(ctx, fb, fb.getText().toString().equals(st));
                applyFilter.run();
            });
            styleChipBtn(ctx, b, "All".equals(st));
            filterBtns.add(b);
            chipRow.addView(b);
        }
        if (statusSet.size() > 1) {
            headerCard.addView(chipRow, UiKit.matchWrap(UiKit.dp(ctx, 8)));
        }
        container.addView(headerCard, UiKit.matchWrap(0));

        ListView lv = new ListView(ctx);
        lv.setDivider(new ColorDrawable(Color.TRANSPARENT));
        lv.setDividerHeight(UiKit.dp(ctx, 8));
        lv.setClipToPadding(false);
        lv.setPadding(0, UiKit.dp(ctx, 10), 0, UiKit.dp(ctx, 20));
        lv.setAdapter(adapter);
        container.addView(lv, new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, 0, 1f));

        search.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { applyFilter.run(); }
        });
        return container;
    }

    private static final class CardsAdapter extends BaseAdapter {
        private final Context ctx;
        private final List<JSONObject> data;
        CardsAdapter(Context ctx, List<JSONObject> data) { this.ctx = ctx; this.data = data; }
        @Override public int getCount() { return data.size(); }
        @Override public Object getItem(int position) { return data.get(position); }
        @Override public long getItemId(int position) { return position; }

        static final class Holder {
            TextView merchant, amount, status, cardName, desc, meta;
        }

        @Override
        public View getView(int position, View convertView, ViewGroup parent) {
            Holder h;
            LinearLayout root;
            if (convertView == null) {
                root = UiKit.card(ctx, 13);
                h = new Holder();

                LinearLayout top = new LinearLayout(ctx);
                top.setOrientation(LinearLayout.HORIZONTAL);
                top.setGravity(Gravity.CENTER_VERTICAL);
                h.merchant = UiKit.h2(ctx, "");
                h.merchant.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
                top.addView(h.merchant, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                h.amount = new TextView(ctx);
                h.amount.setTextColor(UiKit.GREEN);
                h.amount.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
                h.amount.setTypeface(Typeface.DEFAULT_BOLD);
                top.addView(h.amount);
                root.addView(top);

                h.desc = UiKit.bodyText(ctx, "");
                h.desc.setPadding(0, UiKit.dp(ctx, 4), 0, 0);
                root.addView(h.desc);

                LinearLayout bot = new LinearLayout(ctx);
                bot.setOrientation(LinearLayout.HORIZONTAL);
                bot.setGravity(Gravity.CENTER_VERTICAL);
                bot.setPadding(0, UiKit.dp(ctx, 7), 0, 0);
                h.cardName = UiKit.chip(ctx, "");
                bot.addView(h.cardName);
                h.meta = UiKit.muted(ctx, "");
                h.meta.setPadding(UiKit.dp(ctx, 8), 0, UiKit.dp(ctx, 8), 0);
                bot.addView(h.meta, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                h.status = UiKit.pill(ctx, "", 0);
                bot.addView(h.status);
                root.addView(bot);

                root.setTag(h);
            } else {
                root = (LinearLayout) convertView;
                h = (Holder) root.getTag();
            }
            JSONObject o = data.get(position);
            h.merchant.setText(orDash(Models.optStringOrNull(o, "merchant")));
            h.amount.setText(orEmpty(Models.optStringOrNull(o, "amount")));
            h.desc.setText(orDash(Models.optStringOrNull(o, "description")));
            h.cardName.setText(orDash(Models.optStringOrNull(o, "card")));
            String exp = Models.optStringOrNull(o, "expiry");
            String cat = Models.optStringOrNull(o, "category");
            h.meta.setText(joinNonEmpty(cat, exp != null ? "Exp " + exp : null));
            String st = orDash(Models.optStringOrNull(o, "status"));
            h.status.setText(st);
            int tone = Models.pillTone(st);
            int fg = tone == 1 ? UiKit.GOOD_FG : tone == 2 ? UiKit.WARN_FG : tone == 3 ? UiKit.BAD_FG : UiKit.NEUTRAL_FG;
            int bg = tone == 1 ? UiKit.GOOD_BG : tone == 2 ? UiKit.WARN_BG : tone == 3 ? UiKit.BAD_BG : UiKit.NEUTRAL_BG;
            h.status.setTextColor(fg);
            h.status.setBackground(UiKit.roundRect(bg, Color.TRANSPARENT, 0, UiKit.dp(ctx, 10)));
            return root;
        }
    }

    // ---- 5. CLAIMS & PAYOUTS ------------------------------------------------

    public static void renderClaims(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONArray casesArr = x.optJSONArray("cases");
        if (casesArr == null) {
            renderGeneric(ctx, root, "claims", row, wide);
            return;
        }
        // PB-289 v2.6.2: legacy claims board as KPI cards + one clean table.
        ReportKit.LaneState ls = ReportKit.state("claims", row);
        List<JSONObject> cases = ReportDesign.objs(casesArr);
        ReportKit.add(ctx, root, ReportKit.kpiGrid(ctx, ReportDesign.casesKpis(cases), wide));
        LinearLayout sec = ReportKit.section(ctx, "CASES", "Claims board", ReportKit.items(cases.size(), "record"));
        ReportKit.TableOpts o = new ReportKit.TableOpts();
        o.name = "claims board";
        o.unit = "cases";
        o.filter = r -> r.opt("status");
        sec.addView(ReportKit.table(ctx, "claims-board", cases,
                ReportDesign.cols(cases, new String[]{"status"}, ReportDesign.types("expected", "money")), o, ls, wide), ReportKit.top(ctx, 10));
        ReportKit.add(ctx, root, sec);
        ReportKit.add(ctx, root, ReportKit.more(ctx, "More details", ReportKit.without(x, ReportKit.set("cases", "images")), ls, wide));
    }

    // ---- 5b. CLAIMS AND PAYOUTS (UA) v2: united_pay_claims_v2 ---------------
    // Native mirror of client.js claimsV2(): always-visible SNAPSHOT, Active /
    // Archived segmented slider, per-view snapshot, row list with per-row
    // Archive / Restore buttons (newest v2 report only, fingerprints required).

    public interface ClaimActions {
        /** User picked a side ("active" / "archived"). */
        void onClaimsSide(String side);
        /** Archive (active row) or restore (archived row) one claim. */
        void onClaimMove(String direction, int sourceIndex, String fingerprint);
    }

    /** UI state owned by the activity so it survives re-render / refresh. */
    public static final class ClaimsUiState {
        public final String side;
        public final String busyFingerprint;
        public final String errFingerprint;
        public final String errMessage;
        public ClaimsUiState(String side, String busyFingerprint, String errFingerprint, String errMessage) {
            this.side = Models.SIDE_ARCHIVED.equals(side) ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
            this.busyFingerprint = busyFingerprint;
            this.errFingerprint = errFingerprint;
            this.errMessage = errMessage;
        }
    }

    private static final String[] CLAIM_TITLE_KEYS = {
            "claim", "title", "name", "description", "item", "claim_type", "type", "category",
            "reason", "trip", "flight", "pairing", "case", "case_name"};
    private static final String[] CLAIM_PILL_KEYS = {"status", "severity", "state", "verdict", "flag"};

    public static void renderClaimsV2(final Context ctx, LinearLayout root, Models.ReportRow row, final boolean wide,
                                      boolean isNewestV2, final ClaimsUiState st, final ClaimActions actions) {
        // PB-289 v2.6.2: United-style KPI cards, the animated Active / Archived toggle, a
        // per-view snapshot and a searchable / filterable / sortable claims table with
        // the Archive / Restore move button on each row (newest v2 report only).
        JSONObject x = row.data != null ? row.data : new JSONObject();
        final Models.ClaimsView v = Models.claimsView(row, isNewestV2);
        String side = st.side;
        boolean archivedSide = Models.SIDE_ARCHIVED.equals(side);
        ReportKit.LaneState ls = ReportKit.state("claims", row);

        // 1. Always-visible SNAPSHOT
        View snap = ReportKit.kpiGrid(ctx, ReportDesign.claimsKpis(v), wide);
        snap.setContentDescription("Claims snapshot");
        ReportKit.add(ctx, root, snap);

        // 2. Segmented slider toggle: Active (N) | Archived (M)
        ReportKit.add(ctx, root, claimsSegment(ctx, side, v.active.size(), v.archived.size(), actions));

        // 3. Per-view snapshot (always live from that folder's rows)
        List<ReportDesign.Kpi> vk = new ArrayList<>();
        if (archivedSide) {
            vk.add(new ReportDesign.Kpi("Amount requested", Models.fmtUsd(v.archivedRequested), "Sum of amount claimed", "navy", "req"));
            vk.add(new ReportDesign.Kpi("Amount paid", Models.fmtUsd(v.archivedPaid), "Sum of amount paid", "em", "paid"));
            vk.add(new ReportDesign.Kpi("Archived items", ReportDesign.count(v.archived.size()), "Verified paid", "sky", "n"));
        } else {
            vk.add(new ReportDesign.Kpi("Amount requested", Models.fmtUsd(v.activeRequested), "Sum of amount claimed", "navy", "req"));
            vk.add(new ReportDesign.Kpi("Active items", ReportDesign.count(v.active.size()), "Open / unpaid", "amb", "n"));
        }
        View vs = ReportKit.kpiGrid(ctx, vk, wide);
        vs.setContentDescription(archivedSide ? "Archived view snapshot" : "Active view snapshot");
        vs.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        ReportKit.add(ctx, root, vs);

        // 4. Claims table for the selected side
        List<Models.ClaimRow> list = v.side(side);
        LinearLayout panel = ReportKit.section(ctx, archivedSide ? "ARCHIVED" : "ACTIVE",
                archivedSide ? "Archived claims" : "Active claims",
                (archivedSide ? "Verified paid" : "Open, unpaid or not yet verified") + " · " + claimsN(list.size()));
        boolean errOnRow = false;
        if (st.errFingerprint != null) {
            for (Models.ClaimRow c : list) if (st.errFingerprint.equals(c.fingerprint)) { errOnRow = true; break; }
        }
        if (st.errMessage != null && !errOnRow) panel.addView(claimErrText(ctx, st.errMessage), ReportKit.top(ctx, 8));
        if (list.isEmpty()) {
            TextView empty = ReportKit.muted(ctx, archivedSide
                    ? "No archived claims yet. Verified paid claims will appear here."
                    : "No active claims. Everything open has been paid and verified.");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 18), UiKit.dp(ctx, 8), UiKit.dp(ctx, 12));
            panel.addView(empty, UiKit.matchWrap(0));
        } else {
            // PB-314 v2.6.8: compact ledger list (United pay-table format).
            List<JSONObject> rows = new ArrayList<>();
            for (Models.ClaimRow c : list) rows.add(c.row);
            final String dir = v.movable ? (archivedSide ? "restore" : "archive") : null;
            panel.addView(LedgerList.build(ctx, rows, claimsLedger(ctx, list, side, dir, st, actions, ls, wide), wide),
                    ReportKit.top(ctx, 10));
        }
        ReportKit.add(ctx, root, panel);

        // 5. Highlights / Notes, then anything else the bot sent ("More details")
        String[][] notes = {{"highlights", "Highlights"}, {"notes", "Notes"}};
        for (String[] n : notes) {
            Object nv = x.opt(n[0]);
            if (ReportDesign.blank(nv)) continue;
            if (nv instanceof JSONArray && ((JSONArray) nv).length() == 0) continue;
            LinearLayout nc = ReportKit.section(ctx, "CLAIMS", n[1], null);
            LinearLayout b = ReportKit.vbox(ctx);
            ReportKit.any(ctx, b, n[0], nv, 0, ls, wide);
            nc.addView(b, ReportKit.top(ctx, 8));
            ReportKit.add(ctx, root, nc);
        }
        JSONObject more = new JSONObject();
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object mv = x.opt(k);
            if (Models.CLAIMS_KNOWN.contains(k) || mv == null || mv == JSONObject.NULL || "images".equals(k)) continue;
            try { more.put(k, mv); } catch (Exception ignored) {}
        }
        ReportKit.add(ctx, root, ReportKit.more(ctx, "More details", more, ls, wide));
    }

    // ---- PB-314 v2.6.8: claims ledger (web claimsV2 lgTable) --------------------------------
    // Grouped by month of the flight date (else paid date), newest first, NO DATE last.
    // Cover: Date · Status · Claimed (Active) or Paid (Archived) · Archive/Restore; inner
    // screen: Date · Flight · Type · Pairing · Status · Paid date · Claimed · Paid · Notes.
    // Every field (full status, notes, confirmation, ...) is in the tap-to-expand row.

    private static final String[] CLAIM_DETAIL_PREF = {"flight_date", "flight", "claim_type", "pairing_or_report",
            "status", "confirmation", "paid_date", "amount_claimed", "amount_paid", "notes"};

    private static String lgStr(Object v) {
        return ReportDesign.blank(v) ? "" : String.valueOf(v).trim();
    }

    private static String lgCell(Object v) {
        return ReportDesign.blank(v) ? ReportDesign.DASH : ReportDesign.text(v);
    }

    private static LedgerList.Col lgTextCol(final Context ctx, final String key, String title, float w, int color,
                                            boolean bold) {
        return new LedgerList.Col(key, title).flex(w)
                .cell((i, r) -> LedgerList.cellText(ctx, lgCell(r.opt(key)), color, bold, false))
                .sort(r -> LedgerModel.sortValue(r.opt(key), false));
    }

    private static LedgerList.Cfg claimsLedger(final Context ctx, final List<Models.ClaimRow> list, final String side,
                                               final String dir, final ClaimsUiState st, final ClaimActions actions,
                                               ReportKit.LaneState ls, final boolean wide) {
        final boolean archived = Models.SIDE_ARCHIVED.equals(side);
        final int avail = LedgerList.availDp(ctx, wide);
        LedgerList.Cfg cfg = new LedgerList.Cfg();
        cfg.id = "claims-" + side;
        cfg.name = archived ? "Archived claims" : "Active claims";
        cfg.placeholder = "Search flight, type, confirmation, notes…";
        cfg.q = ls.table("lg-claims-" + side, "flight_date", -1);
        cfg.open = ls.open;
        cfg.openPrefix = "lg:claims-" + side + ":";
        cfg.key = (i, r) -> {
            Models.ClaimRow c = list.get(i);
            return c.fingerprint != null ? c.fingerprint : side + ":" + c.sourceIndex;
        };
        cfg.groupCol = "flight_date";
        cfg.groups = new ArrayList<>();
        boolean anyStatus = false, anyFp = false;
        for (Models.ClaimRow c : list) {
            cfg.groups.add(LedgerModel.claimGroup(c.row));
            if (!ReportDesign.blank(c.row.opt("status"))) anyStatus = true;
            if (c.fingerprint != null) anyFp = true;
        }
        cfg.groupInfo = rs -> LedgerModel.claimsGroupInfo(rs, archived);
        cfg.filterKey = anyStatus ? "status" : null;
        cfg.tooltip = (i, r) -> ReportDesign.blank(r.opt("status")) ? null : lgStr(r.opt("status"));
        // PB-314b v2.6.9: readable columns. Claim type and the FULL status wrap instead of
        // being cut; columns that are empty for most rows of this list (flight, paid date)
        // and money columns with no amount at all are left out of the row (they stay in
        // the tap-to-expand row) and their width goes to Type and Status. Notes show as a
        // two-line preview only when they get a readable width, else only when expanded.
        // (Short pill labels, LedgerModel.CLAIMS_COVER_CAP, are no longer used in rows.)
        final List<JSONObject> rowsAll = new ArrayList<>();
        for (Models.ClaimRow c : list) rowsAll.add(c.row);
        final boolean showFlight = !LedgerModel.mostlyEmpty(rowsAll, "flight");
        final boolean showPaidDate = !LedgerModel.mostlyEmpty(rowsAll, "paid_date");
        final boolean showClaimed = LedgerModel.anyAmount(rowsAll, "amount_claimed");
        final boolean showPaid = LedgerModel.anyAmount(rowsAll, "amount_paid");

        cfg.cols.add(new LedgerList.Col("flight_date", "Date").date()
                .fixed((i, r) -> LedgerModel.shortDay(LedgerModel.claimDateValue(r)), false, 110)
                .cell((i, r) -> LedgerList.cellText(ctx, LedgerModel.shortDay(LedgerModel.claimDateValue(r)),
                        LedgerList.CELL_FG, false, false))
                .sort(r -> LedgerModel.sortValue(LedgerModel.claimDateValue(r), false)));
        if (wide) {
            if (showFlight) cfg.cols.add(new LedgerList.Col("flight", "Flight").flex(0.75f).min(70).drop(2)
                    .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("flight")), LedgerList.TYPE_SP, LedgerList.CELL_FG, false, 0))
                    .sort(r -> LedgerModel.sortValue(r.opt("flight"), false)));
            cfg.cols.add(new LedgerList.Col("claim_type", "Type").flex(1.1f).min(96)
                    .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("claim_type")), LedgerList.TYPE_SP, ReportKit.NAVY, true, 0))
                    .sort(r -> LedgerModel.sortValue(r.opt("claim_type"), false)));
            cfg.cols.add(new LedgerList.Col("status", "Status").flex(1.7f).min(140)
                    .cell((i, r) -> LedgerList.pillCell(ctx, lgStr(r.opt("status")), lgStr(r.opt("status")), wide, true))
                    .sort(r -> LedgerModel.sortValue(r.opt("status"), false)));
            if (avail >= 900) {
                cfg.cols.add(new LedgerList.Col("pairing_or_report", "Pairing").flex(0.8f).min(90).drop(5)
                        .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("pairing_or_report")), LedgerList.NOTE_SP, LedgerList.CELL_FG, false, 2))
                        .sort(r -> LedgerModel.sortValue(r.opt("pairing_or_report"), false)));
                if (!LedgerModel.mostlyEmpty(rowsAll, "confirmation"))
                    cfg.cols.add(new LedgerList.Col("confirmation", "Conf.").flex(0.8f).min(90).drop(6)
                            .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("confirmation")), LedgerList.NOTE_SP, LedgerList.CELL_FG, false, 2))
                            .sort(r -> LedgerModel.sortValue(r.opt("confirmation"), false)));
            }
            if (showPaidDate) {
                cfg.cols.add(new LedgerList.Col("paid_date", "Paid date").date().drop(3)
                        .fixed((i, r) -> LedgerModel.shortDay(r.opt("paid_date")), false, 110)
                        .cell((i, r) -> LedgerList.cellText(ctx, LedgerModel.shortDay(r.opt("paid_date")), LedgerList.CELL_FG, false, false))
                        .sort(r -> LedgerModel.sortValue(r.opt("paid_date"), false)));
            }
        } else {
            // Cover: claim type over the full status in one stacked cell (two sortable header parts).
            cfg.cols.add(new LedgerList.Col("claim_type", "Type").flex(1f)
                    .cell((i, r) -> claimTypeStatus(ctx, r, wide))
                    .sort(r -> LedgerModel.sortValue(r.opt("claim_type"), false))
                    .sub("status", "Status", r -> LedgerModel.sortValue(r.opt("status"), false)));
        }
        for (final String mk : new String[]{"amount_claimed", "amount_paid"}) {
            boolean claimed = "amount_claimed".equals(mk);
            if (claimed ? !showClaimed : !showPaid) continue;
            // cover: Claimed (Active) or Paid (Archived); the other one when that one has no amounts
            if (!wide && claimed == archived && (claimed ? showPaid : showClaimed)) continue;
            cfg.cols.add(new LedgerList.Col(mk, claimed ? "Claimed" : "Paid").num()
                    .fixed((i, r) -> ReportDesign.money(r.opt(mk)), true, 140)
                    .cell((i, r) -> LedgerList.moneyCell(ctx, ReportDesign.money(r.opt(mk))))
                    .sort(r -> LedgerModel.sortValue(r.opt(mk), true)));
        }
        if (wide) cfg.cols.add(new LedgerList.Col("notes", "Notes").flex(1.4f).min(170).drop(4)
                .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("notes")), LedgerList.NOTE_SP, ReportKit.MUT, false, 2))
                .sort(r -> LedgerModel.sortValue(r.opt("notes"), false)));

        if (dir != null && anyFp) {
            final boolean withText = wide && avail >= 900;
            cfg.actionDp = withText ? 112 : 44;
            cfg.action = (i, r) -> claimMoveButton(ctx, list.get(i), dir, st, withText, actions);
        }
        cfg.after = (i, r) -> {
            Models.ClaimRow c = list.get(i);
            if (st.errMessage == null || c.fingerprint == null || !c.fingerprint.equals(st.errFingerprint)) return null;
            LinearLayout e = ReportKit.vbox(ctx);
            e.setBackgroundColor(0xFFFEF2F2);
            e.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 6), UiKit.dp(ctx, 8), UiKit.dp(ctx, 6));
            e.addView(claimErrText(ctx, st.errMessage), UiKit.matchWrap(0));
            return e;
        };
        cfg.detail = (i, r) -> claimDetail(ctx, r, wide);
        return cfg;
    }

    /** Cover-screen claims cell: bold claim type (wraps) over the full status pill (wraps). */
    private static View claimTypeStatus(Context ctx, JSONObject r, boolean wide) {
        LinearLayout b = ReportKit.vbox(ctx);
        b.setGravity(Gravity.CENTER_VERTICAL);
        String type = lgCell(r.opt("claim_type"));
        String status = lgStr(r.opt("status"));
        b.addView(LedgerList.wrapText(ctx, type, LedgerList.TYPE_SP, ReportKit.NAVY, true, 0), UiKit.matchWrap(0));
        if (!status.isEmpty()) {
            View pill = LedgerList.pillCell(ctx, status, status, wide, true);
            b.addView(pill, UiKit.matchWrap(UiKit.dp(ctx, 3)));
        }
        b.setContentDescription(type + (status.isEmpty() ? "" : ". Status: " + status));
        return b;
    }

    /** Compact Archive / Restore control at the end of a claim row (same call, busy and disabled states). */
    private static View claimMoveButton(Context ctx, final Models.ClaimRow c, final String dir, ClaimsUiState st,
                                        boolean withText, final ClaimActions actions) {
        if (c == null || c.fingerprint == null) return null;
        String busyFp = st.busyFingerprint;
        boolean busy = c.fingerprint.equals(busyFp);
        boolean archive = "archive".equals(dir);
        String full = archive ? "Archive" : "Restore · Move to Active";
        String label = busy ? (archive ? "Archiving…" : "Restoring…") : (archive ? "Archive" : "Restore");
        final int idx = c.sourceIndex;
        final String fp = c.fingerprint;
        View btn = LedgerList.actionButton(ctx, archive ? R.drawable.ic_lg_archive : R.drawable.ic_lg_restore,
                archive ? LedgerList.BTN_ARCHIVE : LedgerList.BTN_RESTORE, label,
                busy ? label : (archive ? "Archive this claim" : "Restore this claim, move to Active"),
                withText, busy, busyFp == null, vw -> {
                    vw.setEnabled(false);
                    actions.onClaimMove(dir, idx, fp);
                });
        btn.setTooltipText(busy ? label : full);
        return btn;
    }

    /** Expanded claim row: every field (full status), then the notes (web claimDetail). */
    private static View claimDetail(Context ctx, JSONObject r, boolean wide) {
        List<String> keys = new ArrayList<>();
        List<String> pref = Arrays.asList(CLAIM_DETAIL_PREF);
        for (String k : CLAIM_DETAIL_PREF) if (r.has(k)) keys.add(k);
        Iterator<String> it = r.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (!pref.contains(k)) keys.add(k);
        }
        keys.remove("notes");
        List<LedgerList.Item> items = new ArrayList<>();
        for (String k : keys) {
            Object v = r.opt(k);
            View val;
            if ("status".equals(k)) {
                val = LedgerList.fullBadge(ctx, lgStr(v));
            } else if (ReportDesign.blank(v)) {
                val = LedgerList.dd(ctx, ReportDesign.DASH);
            } else if (v instanceof JSONObject || v instanceof JSONArray) {
                LinearLayout b = ReportKit.vbox(ctx);
                GenericRenderer.renderInto(ctx, b, k, v, 2);
                val = b;
            } else if ("amount_claimed".equals(k) || "amount_paid".equals(k)) {
                TextView t = LedgerList.dd(ctx, ReportDesign.money(v));
                t.setTextColor(ReportKit.NAVY);
                t.setTypeface(Typeface.DEFAULT_BOLD);
                val = t;
            } else if (v instanceof String && ((String) v).trim().matches("^\\d{4}-\\d{2}-\\d{2}$")) {
                val = LedgerList.dd(ctx, Models.fmtDay(((String) v).trim()));
            } else {
                val = LedgerList.dd(ctx, Models.claimCellText(k, v));
            }
            items.add(new LedgerList.Item(Models.humanLabel(k), val, "status".equals(k)));
        }
        LinearLayout box = ReportKit.vbox(ctx);
        box.addView(LedgerList.dl(ctx, items, wide), UiKit.matchWrap(0));
        Object n = r.opt("notes");
        if (!ReportDesign.blank(n)) {
            if (n instanceof String) {
                box.addView(LedgerList.noteBlock(ctx, DisplayText.cleanString(((String) n).trim())), ReportKit.top(ctx, 10));
            } else {
                LinearLayout nb = ReportKit.vbox(ctx);
                nb.addView(ReportKit.eyebrow(ctx, "Notes", ReportKit.MUT2));
                GenericRenderer.renderInto(ctx, nb, "notes", n, 2);
                box.addView(nb, ReportKit.top(ctx, 10));
            }
        }
        return box;
    }

    private static String claimsN(double c) {
        return Models.fmtNum(c, 0) + " claim" + (c == 1 ? "" : "s");
    }

    private static TextView claimErrText(Context ctx, String msg) {
        TextView t = new TextView(ctx);
        t.setText(msg);
        t.setTextColor(UiKit.BAD_FG);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        t.setBackground(UiKit.roundRect(UiKit.BAD_BG, Color.TRANSPARENT, 0, UiKit.dp(ctx, 10)));
        t.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 7), UiKit.dp(ctx, 10), UiKit.dp(ctx, 7));
        t.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_ASSERTIVE);
        return t;
    }

    /** Animated two-segment slider. The thumb slides, then the side is applied. */
    private static View claimsSegment(final Context ctx, final String side, int activeN, int archivedN,
                                      final ClaimActions actions) {
        return segmentToggle(ctx, side, "Active", activeN, "Archived", archivedN, "claim", actions::onClaimsSide);
    }

    /**
     * PB-338: Website Analytics "This week (n)" / "Archive (n)" toggle. The same
     * animated claims slider (segmentToggle); the rep screen keeps its own side
     * ("active" = This week, "archived" = Archive) in MainActivity.repSide.
     */
    public static View repSegment(final Context ctx, final String side, int weekN, int archiveN,
                                  final SideListener listener) {
        return segmentToggle(ctx, side, "This week", weekN, "Archive", archiveN, "row", listener);
    }

    /** Picks a side ("active" / "archived"). */
    public interface SideListener {
        void onSide(String side);
    }

    /** Animated two-segment slider shared by Claims (PB-273) and Settlements (PB-274). */
    private static View segmentToggle(final Context ctx, final String side, String leftText, int activeN,
                                      String rightText, int archivedN, String unit, final SideListener listener) {
        final int pad = UiKit.dp(ctx, 4);
        final FrameLayout track = new FrameLayout(ctx);
        track.setBackground(UiKit.roundRect(ReportKit.BG2, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 24)));
        track.setPadding(pad, pad, pad, pad);
        final View thumb = new View(ctx);
        thumb.setBackground(UiKit.roundRect(ReportKit.BLUE, ReportKit.BLUE, 0, UiKit.dp(ctx, 20)));
        track.addView(thumb, new FrameLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT));

        LinearLayout segs = new LinearLayout(ctx);
        segs.setOrientation(LinearLayout.HORIZONTAL);
        final boolean arch = Models.SIDE_ARCHIVED.equals(side);
        final TextView a = segLabel(ctx, leftText, activeN, !arch, unit);
        final TextView b = segLabel(ctx, rightText, archivedN, arch, unit);
        segs.addView(a, new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 44), 1f));
        segs.addView(b, new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 44), 1f));
        track.addView(segs, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));

        track.addOnLayoutChangeListener((vw, l, t, r, btm, ol, ot, or, ob) -> {
            int half = (r - l - 2 * pad) / 2;
            ViewGroup.LayoutParams lp = thumb.getLayoutParams();
            if (lp.width != half) {
                lp.width = half;
                thumb.setLayoutParams(lp);
            }
            if (thumb.getTag() == null) thumb.setTranslationX(arch ? half : 0);
        });

        final View.OnClickListener pick = clicked -> {
            final String to = clicked == b ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
            if (to.equals(side) || thumb.getTag() != null) return;
            thumb.setTag("moving");
            boolean toArchived = Models.SIDE_ARCHIVED.equals(to);
            styleSeg(ctx, a, !toArchived);
            styleSeg(ctx, b, toArchived);
            float target = Models.SIDE_ARCHIVED.equals(to) ? thumb.getWidth() : 0;
            thumb.animate().translationX(target).setDuration(170)
                    .withEndAction(() -> listener.onSide(to)).start();
        };
        a.setOnClickListener(pick);
        b.setOnClickListener(pick);
        return track;
    }

    private static TextView segLabel(Context ctx, String text, int n, boolean on, String unit) {
        TextView t = new TextView(ctx);
        t.setText(text + " (" + Models.fmtNum(n, 0) + ")");
        t.setGravity(Gravity.CENTER);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14);
        t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        t.setClickable(true);
        t.setFocusable(true);
        t.setContentDescription(text + ", " + n + " " + unit + (n == 1 ? "" : "s"));
        styleSeg(ctx, t, on);
        t.setAccessibilityDelegate(new View.AccessibilityDelegate() {
            @Override
            public void onInitializeAccessibilityNodeInfo(View host, android.view.accessibility.AccessibilityNodeInfo info) {
                super.onInitializeAccessibilityNodeInfo(host, info);
                info.setClassName("android.widget.RadioButton");
                info.setCheckable(true);
                info.setChecked(host.isSelected());
            }
        });
        return t;
    }

    private static void styleSeg(Context ctx, TextView t, boolean on) {
        t.setSelected(on);
        t.setTextColor(on ? Color.WHITE : ReportKit.NAVY);
    }

    private static String findClaimTitle(JSONObject row) {
        for (String k : CLAIM_TITLE_KEYS) {
            Object v = row.opt(k);
            if (v instanceof String && !((String) v).trim().isEmpty() && !Models.isMoneyKey(k)
                    && ((String) v).length() <= 120) return k;
        }
        return null;
    }

    private static boolean isPillKey(String k) {
        for (String p : CLAIM_PILL_KEYS) if (p.equals(k)) return true;
        return false;
    }

    private static View claimRowCard(Context ctx, final Models.ClaimRow c, List<String> cols, boolean wide,
                                     final String dir, String busyFp, String err, final ClaimActions actions) {
        JSONObject row = c.row;
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.roundRect(0xFFF8FAFA, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
        int p = UiKit.dp(ctx, 12);
        card.setPadding(p, p, p, p);

        String titleKey = findClaimTitle(row);
        String pillKey = null;
        for (String k : CLAIM_PILL_KEYS) {
            if (row.opt(k) instanceof String && !((String) row.opt(k)).isEmpty()) { pillKey = k; break; }
        }
        if (titleKey != null || pillKey != null) {
            LinearLayout top = new LinearLayout(ctx);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView tv = new TextView(ctx);
            tv.setText(titleKey != null ? DisplayText.cleanString(row.optString(titleKey)) : "");
            tv.setTextColor(UiKit.TEXT);
            tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
            tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            top.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            if (pillKey != null) {
                String pv = DisplayText.cleanString(row.optString(pillKey));
                top.addView(UiKit.pill(ctx, pv, Models.pillTone(pv)));
            }
            card.addView(top);
            UiKit.addGap(ctx, card, 6);
        }

        // Short fields: 2-column grid when unfolded, one per line on the cover screen.
        List<View> shortCells = new ArrayList<>();
        List<View> wideCells = new ArrayList<>();
        for (String k : cols) {
            if (k.equals(titleKey) || k.equals(pillKey)) continue;
            Object v = row.opt(k);
            String label = Models.humanLabel(k);
            if (v instanceof JSONObject || v instanceof JSONArray) {
                LinearLayout box = new LinearLayout(ctx);
                box.setOrientation(LinearLayout.VERTICAL);
                box.addView(UiKit.eyebrow(ctx, label, UiKit.MUTED));
                GenericRenderer.renderInto(ctx, box, k, v, 2);
                wideCells.add(box);
            } else if (v instanceof String && ((String) v).length() > 48) {
                LinearLayout box = new LinearLayout(ctx);
                box.setOrientation(LinearLayout.VERTICAL);
                TextView lt = UiKit.muted(ctx, label);
                box.addView(lt);
                TextView body = UiKit.bodyText(ctx, DisplayText.cleanString((String) v));
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                box.addView(body);
                wideCells.add(box);
            } else if (isPillKey(k) && v instanceof String) {
                LinearLayout r = new LinearLayout(ctx);
                r.setOrientation(LinearLayout.HORIZONTAL);
                r.setGravity(Gravity.CENTER_VERTICAL);
                TextView lt = UiKit.muted(ctx, label);
                r.addView(lt, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.42f));
                LinearLayout w = new LinearLayout(ctx);
                w.setGravity(Gravity.END);
                String pv = DisplayText.cleanString((String) v);
                w.addView(UiKit.pill(ctx, pv, Models.pillTone(pv)));
                r.addView(w, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.58f));
                shortCells.add(r);
            } else {
                shortCells.add(claimKv(ctx, label, Models.claimCellText(k, v), Models.isMoneyKey(k)));
            }
        }
        int perRow = wide ? 2 : 1;
        for (int i = 0; i < shortCells.size(); i += perRow) {
            if (perRow == 1) {
                card.addView(shortCells.get(i), UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 4)));
            } else {
                LinearLayout r = UiKit.gridRow(ctx, 16);
                UiKit.addGridCell(ctx, r, shortCells.get(i), 16, true);
                if (i + 1 < shortCells.size()) UiKit.addGridCell(ctx, r, shortCells.get(i + 1), 16, false);
                else UiKit.addGridSpacer(ctx, r, 16);
                card.addView(r, UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 4)));
            }
        }
        for (View w : wideCells) card.addView(w, UiKit.matchWrap(UiKit.dp(ctx, 8)));

        if (dir != null && c.fingerprint != null) {
            if (err != null) card.addView(claimErrText(ctx, err), UiKit.matchWrap(UiKit.dp(ctx, 10)));
            boolean busy = c.fingerprint.equals(busyFp);
            boolean archive = "archive".equals(dir);
            String label = busy ? (archive ? "Archiving…" : "Restoring…")
                    : (archive ? "Archive" : "Restore · Move to Active");
            Button btn = archive ? UiKit.outlineButton(ctx, label) : UiKit.primaryButton(ctx, label);
            btn.setEnabled(busyFp == null);
            if (busyFp != null) btn.setAlpha(busy ? 0.85f : 0.5f);
            btn.setContentDescription(busy ? label : (archive ? "Archive this claim" : "Restore this claim, move to Active"));
            final int idx = c.sourceIndex;
            final String fp = c.fingerprint;
            btn.setOnClickListener(vw -> {
                vw.setEnabled(false);
                actions.onClaimMove(dir, idx, fp);
            });
            LinearLayout br = new LinearLayout(ctx);
            br.setGravity(Gravity.END);
            br.addView(btn, new LinearLayout.LayoutParams(
                    wide ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT));
            card.addView(br, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }
        return card;
    }

    private static LinearLayout claimKv(Context ctx, String label, String value, boolean money) {
        LinearLayout r = new LinearLayout(ctx);
        r.setOrientation(LinearLayout.HORIZONTAL);
        r.setGravity(Gravity.CENTER_VERTICAL);
        TextView k = UiKit.muted(ctx, label);
        k.setTextColor(ReportKit.MUT);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.45f);
        klp.rightMargin = UiKit.dp(ctx, 8);
        r.addView(k, klp);
        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextColor(money ? ReportKit.NAVY : ReportKit.INK);
        v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
        v.setGravity(Gravity.END);
        if (money) v.setTypeface(Typeface.DEFAULT_BOLD);
        r.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.55f));
        return r;
    }

    /** client.js richText(): text paragraph, bullet list, table of objects, or nested display. */
    private static void richText(Context ctx, LinearLayout target, String key, Object v) {
        if (v instanceof String) {
            target.addView(UiKit.bodyText(ctx, DisplayText.cleanString((String) v)));
        } else if (v instanceof JSONArray) {
            JSONArray a = (JSONArray) v;
            boolean allObj = a.length() > 0;
            for (int i = 0; i < a.length(); i++) if (a.optJSONObject(i) == null) { allObj = false; break; }
            if (allObj) {
                GenericRenderer.renderInto(ctx, target, key, a, 0);
            } else {
                for (int i = 0; i < a.length(); i++) {
                    Object item = a.opt(i);
                    if (item == null || item == JSONObject.NULL) continue;
                    TextView li = UiKit.bodyText(ctx, "•  " + DisplayText.of(item));
                    li.setPadding(0, UiKit.dp(ctx, i == 0 ? 0 : 4), 0, 0);
                    target.addView(li);
                }
            }
        } else if (v instanceof JSONObject) {
            GenericRenderer.renderInto(ctx, target, key, v, 0);
        } else {
            target.addView(UiKit.bodyText(ctx, DisplayText.formatScalar(key, v)));
        }
    }

    // ---- 5c. CLASS ACTION SETTLEMENTS (PB-274) --------------------------------
    // Native mirror of client.js settlements(): KPI snapshot, Active / Archives
    // segmented toggle with live counts, swipeable settlement cards (right =
    // Archive / Restore, left = Delete) with small Archive / Restore / Delete
    // buttons as the non-gesture alternative, Notes, and a collapsed "Report
    // details" card with archived / deleted rows hidden from the section lists.

    public interface SettleActions {
        void onSettleSide(String side);
        /** action = archive | restore | delete. */
        void onSettleAction(String itemId, String action, String name);
        void onToggleNotes(String itemId);
        void onToggleDetails();
    }

    public static final class SettleUiState {
        public final String side;
        public final java.util.Map<String, String> states;
        public final Set<String> openNotes;
        public final boolean detailsOpen;
        public final String today;
        public SettleUiState(String side, java.util.Map<String, String> states, Set<String> openNotes,
                             boolean detailsOpen, String today) {
            this.side = Models.SIDE_ARCHIVED.equals(side) ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
            this.states = states == null ? new java.util.HashMap<String, String>() : states;
            this.openNotes = openNotes == null ? new HashSet<String>() : openNotes;
            this.detailsOpen = detailsOpen;
            this.today = today == null ? "" : today;
        }
    }

    private static final String[][] SETTLE_FIELDS = {
            {"deadline", "Deadline"},
            {"date_filed", "Date filed"},
            {"estimated_amount", "Estimated"},
            {"paid_amount", "Paid"},
            {"payout_method", "Payout method"},
            {"confirmation_id", "Claim ID / confirmation"},
    };
    private static final Set<String> SETTLE_SKIP = new HashSet<>(Arrays.asList(
            "case_name", "candidate", "item", "title", "claimant", "status", "notes", "id",
            "deadline", "date_filed", "estimated_amount", "paid_amount", "payout_method", "confirmation_id"));

    private static Double settleNum(Object v) {
        return Models.isFiniteDouble(v) ? ((Number) v).doubleValue() : null;
    }

    public static void renderSettlements(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide,
                                         SettleUiState st, final SettleActions actions) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONArray casesArr = x.optJSONArray("cases");
        List<JSONObject> cases = new ArrayList<>();
        if (casesArr != null) for (int i = 0; i < casesArr.length(); i++) {
            JSONObject c = casesArr.optJSONObject(i);
            if (c != null) cases.add(c);
        }
        JSONObject s = x.optJSONObject("summary");
        if (s == null) s = new JSONObject();

        // 1. KPI snapshot (PB-289: United-style KPI cards; counts are counts, totals are money)
        ReportKit.LaneState ls = ReportKit.state("settlements", row);
        View snap = ReportKit.kpiGrid(ctx, ReportDesign.settlementsKpis(x), wide);
        snap.setContentDescription("Settlements snapshot");
        ReportKit.add(ctx, root, snap);

        // 2. Active / Archives toggle with live counts
        List<Models.SettleItem> items = Models.settleItems(x);
        int[] counts = Models.settleCounts(items, st.states);
        boolean archivedSide = Models.SIDE_ARCHIVED.equals(st.side);
        ReportKit.add(ctx, root, segmentToggle(ctx, st.side, "Active", counts[0], "Archives", counts[1], "settlement",
                actions::onSettleSide));

        // 3. Card list for the selected side
        List<Models.SettleItem> list = Models.settleSide(items, st.states, st.side);
        LinearLayout panel = ReportKit.section(ctx, archivedSide ? "ARCHIVES" : "ROBO 2",
                archivedSide ? "Archives" : "Active settlements",
                Models.fmtNum(list.size(), 0) + " item" + (list.size() == 1 ? "" : "s")
                        + (counts[2] > 0 ? " · " + counts[2] + " deleted" : ""));
        panel.addView(ReportKit.muted(ctx, archivedSide ? "Tap a row for details · swipe right to restore · swipe left to delete"
                : "Tap a row for details · swipe right to archive · swipe left to delete"), ReportKit.top(ctx, 4));
        if (list.isEmpty()) {
            TextView empty = UiKit.muted(ctx, archivedSide
                    ? "Nothing archived yet. Swipe a settlement right to archive it."
                    : "No active settlements. Archived ones are under Archives.");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 18), UiKit.dp(ctx, 8), UiKit.dp(ctx, 12));
            panel.addView(empty, UiKit.matchWrap(0));
        } else {
            // PB-314 v2.6.8: compact ledger list (United pay-table format).
            panel.addView(settleLedger(ctx, items, list, archivedSide, wide, st, actions, ls), ReportKit.top(ctx, 10));
        }
        ReportKit.add(ctx, root, panel);

        // 4. Notes
        Object nv = x.opt("notes");
        if (nv != null && nv != JSONObject.NULL && !(nv instanceof String && ((String) nv).trim().isEmpty())) {
            LinearLayout nc = ReportKit.section(ctx, "ROBO 2", "Notes", null);
            LinearLayout nb = ReportKit.vbox(ctx);
            ReportKit.any(ctx, nb, "notes", nv, 0, ls, wide);
            nc.addView(nb, ReportKit.top(ctx, 8));
            ReportKit.add(ctx, root, nc);
        }

        // 5. Report details (collapsed; archived / deleted rows hidden)
        JSONObject rest = Models.settleDetails(x, st.states);
        if (rest.length() > 0) {
            LinearLayout dc = ReportKit.card(ctx);
            TextView head = ReportKit.text(ctx, (st.detailsOpen ? "\u25BE  " : "\u25B8  ") + "Report details", 14.5f, ReportKit.NAVY, true);
            head.setClickable(true);
            head.setFocusable(true);
            head.setContentDescription("Report details, " + (st.detailsOpen ? "expanded" : "collapsed"));
            head.setOnClickListener(v -> actions.onToggleDetails());
            dc.addView(head);
            dc.addView(ReportKit.muted(ctx, "Robo 2's section lists · archived and deleted items hidden"));
            if (st.detailsOpen) {
                LinearLayout db = ReportKit.vbox(ctx);
                ReportKit.any(ctx, db, "details", rest, 0, ls, wide);
                dc.addView(db, ReportKit.top(ctx, 8));
            }
            ReportKit.add(ctx, root, dc);
        }
    }

    private static double pick(JSONObject s, String k, double fallback) {
        Double v = settleNum(s.opt(k));
        return v != null ? v : fallback;
    }

    private static String nameOr(JSONObject row) {
        String n = Models.settleName(row);
        return n.isEmpty() ? "Untitled settlement" : n;
    }

    // ---- PB-314 v2.6.8: settlements ledger (web settleTable) ---------------------------------
    // Grouped by status, most urgent first (Blocked / Missed, Pending / Not open yet, Filed,
    // Paid, Skipped / Ineligible / other, NO STATUS). Cover: Case · Status · Archive/Restore +
    // Delete; inner screen adds Deadline · Filed · Estimated · Paid · Notes. Rows still swipe
    // (right = Archive / Restore, left = Delete); tap a row for every field and the notes.

    private static String settleFieldText(Object v, String k) {
        if (("estimated_amount".equals(k) || "paid_amount".equals(k)) && Models.isFiniteDouble(v))
            return Models.fmtUsd(((Number) v).doubleValue());
        if (v instanceof String && ((String) v).trim().matches("^\\d{4}-\\d{2}-\\d{2}$")) return Models.fmtDay(((String) v).trim());
        return DisplayText.formatScalar(k, v);
    }

    private static String settleMoney(Object v, String k) {
        return ReportDesign.blank(v) ? ReportDesign.DASH : settleFieldText(v, k);
    }

    private static View settleLedger(final Context ctx, final List<Models.SettleItem> items,
                                     final List<Models.SettleItem> list, final boolean archivedSide, final boolean wide,
                                     final SettleUiState st, final SettleActions actions, ReportKit.LaneState ls) {
        final String side = archivedSide ? Models.SIDE_ARCHIVED : Models.SIDE_ACTIVE;
        final String primary = Models.settlePrimaryClaimant(items);
        final int avail = LedgerList.availDp(ctx, wide);
        final List<JSONObject> rows = new ArrayList<>();
        final boolean[] showWho = new boolean[list.size()];
        for (int i = 0; i < list.size(); i++) {
            Models.SettleItem it = list.get(i);
            rows.add(it.row);
            showWho[i] = Models.settleShowClaimant(items, it, primary);
        }
        LedgerList.Cfg cfg = new LedgerList.Cfg();
        cfg.id = "settle-" + side;
        cfg.name = archivedSide ? "Archived settlements" : "Active settlements";
        cfg.placeholder = "Search case, claimant, status, notes…";
        cfg.hint = "Grouped by status · tap a column header to sort within each group";
        cfg.q = ls.table("lg-settle-" + side, "", 1);
        cfg.open = st.openNotes;
        cfg.key = (i, r) -> list.get(i).id != null ? list.get(i).id : "row:" + side + ":" + i;
        cfg.groups = LedgerModel.settleGroups(rows);
        cfg.groupInfo = rs -> LedgerModel.settleGroupInfo(rs);
        boolean anyStatus = false;
        for (JSONObject r : rows) if (!ReportDesign.blank(r.opt("status"))) anyStatus = true;
        cfg.filterKey = anyStatus ? "status" : null;
        cfg.soon = (i, r) -> LedgerModel.settleSoon(r.opt("deadline"), st.today);
        cfg.tooltip = (i, r) -> ReportDesign.blank(r.opt("status")) ? null : lgStr(r.opt("status"));
        final int cap = wide ? LedgerModel.CAP : LedgerModel.SETTLE_COVER_CAP;

        // PB-314b v2.6.9: readable columns. The case name wraps (never cut). Estimated and
        // Paid are merged into one Amount column (paid, else the estimate, labelled), shown
        // when any row has an amount. Filed (and Payout / Claim ID on very wide screens) is
        // left out when empty for most rows; notes show as a two-line preview only when they
        // get a readable width. Everything left out is in the tap-to-expand row. On the cover
        // screen the status pill, deadline and amount sit under the case name.
        final boolean showFiled = !LedgerModel.mostlyEmpty(rows, "date_filed");
        final boolean showAmount = LedgerModel.anyAmount(rows, "estimated_amount", "paid_amount");
        if (wide) {
            cfg.cols.add(new LedgerList.Col("case_name", "Case").flex(2f).min(170)
                    .cell((i, r) -> settleCaseCell(ctx, list.get(i), showWho[i]))
                    .sort(r -> LedgerModel.sortValue(Models.settleName(r), false)));
            cfg.cols.add(new LedgerList.Col("status", "Status")
                    .pill((i, r) -> LedgerModel.pillLabel(r.opt("status"), cap), 230)
                    .cell((i, r) -> LedgerList.pillCell(ctx, LedgerModel.pillLabel(r.opt("status"), cap), lgStr(r.opt("status")), wide))
                    .sort(r -> LedgerModel.sortValue(r.opt("status"), false)));
            cfg.cols.add(new LedgerList.Col("deadline", "Deadline").date().drop(2)
                    .fixed((i, r) -> LedgerModel.listDay(r.opt("deadline"), st.today), true, 130)
                    .cell((i, r) -> {
                        boolean soon = LedgerModel.settleSoon(r.opt("deadline"), st.today);
                        return LedgerList.cellText(ctx, LedgerModel.listDay(r.opt("deadline"), st.today),
                                soon ? LedgerList.SOON_FG : LedgerList.CELL_FG, soon, false);
                    })
                    .sort(r -> LedgerModel.sortValue(r.opt("deadline"), false)));
            if (showFiled) cfg.cols.add(new LedgerList.Col("date_filed", "Filed").date().drop(3)
                    .fixed((i, r) -> LedgerModel.listDay(r.opt("date_filed"), st.today), false, 130)
                    .cell((i, r) -> LedgerList.cellText(ctx, LedgerModel.listDay(r.opt("date_filed"), st.today),
                            LedgerList.CELL_FG, false, false))
                    .sort(r -> LedgerModel.sortValue(r.opt("date_filed"), false)));
            if (showAmount) cfg.cols.add(new LedgerList.Col("amount", "Amount").num()
                    .fixed((i, r) -> {
                        LedgerModel.Amount a = LedgerModel.settleAmount(r);
                        String v = a.value == null ? ReportDesign.DASH : Models.fmtUsd(a.value);
                        return a.label().length() > v.length() ? a.label() : v;
                    }, true, 150)
                    .cell((i, r) -> settleAmountCell(ctx, r))
                    .sort(r -> LedgerModel.settleAmount(r).value));
            if (avail >= 900) {
                if (!LedgerModel.mostlyEmpty(rows, "payout_method"))
                    cfg.cols.add(new LedgerList.Col("payout_method", "Payout").flex(0.8f).min(80).drop(6)
                            .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("payout_method")), LedgerList.NOTE_SP, LedgerList.CELL_FG, false, 2))
                            .sort(r -> LedgerModel.sortValue(r.opt("payout_method"), false)));
                if (!LedgerModel.mostlyEmpty(rows, "confirmation_id"))
                    cfg.cols.add(new LedgerList.Col("confirmation_id", "Claim ID").flex(0.9f).min(90).drop(5)
                            .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("confirmation_id")), LedgerList.NOTE_SP, LedgerList.CELL_FG, false, 2))
                            .sort(r -> LedgerModel.sortValue(r.opt("confirmation_id"), false)));
            }
            cfg.cols.add(new LedgerList.Col("notes", "Notes").flex(1.4f).min(170).drop(4)
                    .cell((i, r) -> LedgerList.wrapText(ctx, lgCell(r.opt("notes")), LedgerList.NOTE_SP, ReportKit.MUT, false, 2))
                    .sort(r -> LedgerModel.sortValue(r.opt("notes"), false)));
        } else {
            cfg.cols.add(new LedgerList.Col("case_name", "Case").flex(1f)
                    .cell((i, r) -> {
                        LinearLayout b = ReportKit.vbox(ctx);
                        View name = settleCaseCell(ctx, list.get(i), showWho[i]);
                        b.addView(name, UiKit.matchWrap(0));
                        b.addView(settleCoverMeta(ctx, r, cap, wide, st.today), UiKit.matchWrap(UiKit.dp(ctx, 4)));
                        CharSequence cd = name.getContentDescription();
                        b.setContentDescription((cd == null ? "" : cd) + ". Status: " + lgStr(r.opt("status")));
                        return b;
                    })
                    .sort(r -> LedgerModel.sortValue(Models.settleName(r), false))
                    .sub("status", "Status", r -> LedgerModel.sortValue(r.opt("status"), false)));
        }

        // Small buttons: the non-gesture alternative (and for accessibility)
        cfg.actionDp = 82;
        cfg.action = (i, r) -> {
            Models.SettleItem it = list.get(i);
            if (it.id == null) return null;
            final String id = it.id, name = nameOr(r);
            LinearLayout acts = ReportKit.hbox(ctx);
            acts.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            final String firstAction = archivedSide ? "restore" : "archive";
            View first = archivedSide
                    ? LedgerList.actionButton(ctx, R.drawable.ic_lg_restore, LedgerList.BTN_RESTORE, "Restore",
                    "Restore " + name + " to Active", false, false, true, null)
                    : LedgerList.actionButton(ctx, R.drawable.ic_lg_archive, LedgerList.BTN_ARCHIVE, "Archive",
                    "Archive " + name, false, false, true, null);
            first.setOnClickListener(v -> {
                v.setEnabled(false);
                actions.onSettleAction(id, firstAction, name);
            });
            View del = LedgerList.actionButton(ctx, R.drawable.ic_lg_delete, LedgerList.BTN_DELETE, "Delete",
                    "Delete " + name, false, false, true, null);
            del.setOnClickListener(v -> {
                v.setEnabled(false);
                actions.onSettleAction(id, "delete", name);
            });
            acts.addView(first);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = UiKit.dp(ctx, 4);
            acts.addView(del, dlp);
            return acts;
        };
        // Swipe right = Archive / Restore, left = Delete (same SettleSwipeRow as the cards).
        cfg.wrap = (i, r, unit) -> {
            Models.SettleItem it = list.get(i);
            if (it.id == null) return unit;
            final String id = it.id, name = nameOr(r);
            final boolean arch = archivedSide;
            return new SettleSwipeRow(ctx, unit, arch ? "Restore" : "Archive",
                    arch ? SettleSwipeRow.RESTORE_COLOR : SettleSwipeRow.ARCHIVE_COLOR,
                    right -> actions.onSettleAction(id, right ? (arch ? "restore" : "archive") : "delete", name), 0);
        };
        cfg.detail = (i, r) -> settleDetail(ctx, list.get(i), showWho[i], st, wide);
        return LedgerList.build(ctx, rows, cfg, wide);
    }

    /** Case name (wraps, never cut) with the claimant (display rules) and section in small muted text. */
    private static TextView settleCaseCell(Context ctx, Models.SettleItem it, boolean showWho) {
        JSONObject r = it.row;
        String who = r.opt("claimant") instanceof String ? ((String) r.opt("claimant")).trim() : "";
        return LedgerList.caseCell(ctx, DisplayText.cleanString(nameOr(r)),
                showWho && !who.isEmpty() ? DisplayText.cleanString(who) : null, it.section);
    }

    /** Merged settlement Amount cell: bold right-aligned amount, small "est" / "paid" label under it. */
    private static View settleAmountCell(Context ctx, JSONObject r) {
        LedgerModel.Amount a = LedgerModel.settleAmount(r);
        if (a.value == null) return LedgerList.moneyCell(ctx, ReportDesign.DASH);
        LinearLayout b = ReportKit.vbox(ctx);
        b.setGravity(Gravity.CENTER_VERTICAL | Gravity.END);
        TextView v = LedgerList.moneyCell(ctx, Models.fmtUsd(a.value));
        b.addView(v, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        TextView l = LedgerList.wrapText(ctx, a.label(), 10.5f, ReportKit.MUT2, false, 0);
        l.setGravity(Gravity.END);
        b.addView(l, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        b.setContentDescription(Models.fmtUsd(a.value) + " " + a.label());
        return b;
    }

    /** Cover-screen line under the case name: status pill, then deadline and amount when present. */
    private static View settleCoverMeta(Context ctx, JSONObject r, int cap, boolean wide, String today) {
        LinearLayout h = ReportKit.hbox(ctx);
        h.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
        h.setBaselineAligned(false);
        String status = lgStr(r.opt("status"));
        if (!status.isEmpty()) h.addView(LedgerList.pillCell(ctx, LedgerModel.pillLabel(r.opt("status"), cap), status, wide),
                new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        android.text.SpannableStringBuilder sb = new android.text.SpannableStringBuilder();
        if (!ReportDesign.blank(r.opt("deadline"))) {
            boolean soon = LedgerModel.settleSoon(r.opt("deadline"), today);
            int st = sb.length();
            sb.append(LedgerModel.listDay(r.opt("deadline"), today));
            sb.setSpan(new android.text.style.ForegroundColorSpan(soon ? LedgerList.SOON_FG : LedgerList.CELL_FG), st, sb.length(), 0);
            if (soon) sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), st, sb.length(), 0);
        }
        LedgerModel.Amount a = LedgerModel.settleAmount(r);
        if (a.value != null) {
            if (sb.length() > 0) sb.append(LedgerModel.SEP);
            int st = sb.length();
            sb.append(Models.fmtUsd(a.value));
            sb.setSpan(new android.text.style.ForegroundColorSpan(ReportKit.NAVY), st, sb.length(), 0);
            sb.setSpan(new android.text.style.StyleSpan(Typeface.BOLD), st, sb.length(), 0);
            int s2 = sb.length();
            sb.append(" ").append(a.label());
            sb.setSpan(new android.text.style.ForegroundColorSpan(ReportKit.MUT2), s2, sb.length(), 0);
        }
        if (sb.length() > 0) {
            TextView t = LedgerList.wrapText(ctx, "", 11.5f, LedgerList.CELL_FG, false, 0);
            t.setText(sb);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            lp.leftMargin = UiKit.dp(ctx, 8);
            h.addView(t, lp);
        }
        return h;
    }

    /** Expanded settlement row: case, claimant (display rules), section, full status, every field, notes. */
    private static View settleDetail(Context ctx, Models.SettleItem it, boolean showClaimant, SettleUiState st, boolean wide) {
        JSONObject r = it.row;
        List<LedgerList.Item> items = new ArrayList<>();
        TextView name = LedgerList.dd(ctx, DisplayText.cleanString(nameOr(r)));
        name.setTextColor(ReportKit.NAVY);
        name.setTypeface(Typeface.DEFAULT_BOLD);
        items.add(new LedgerList.Item("Case", name, true));
        String who = r.opt("claimant") instanceof String ? ((String) r.opt("claimant")).trim() : "";
        if (showClaimant && !who.isEmpty()) items.add(new LedgerList.Item("Claimant", LedgerList.dd(ctx, DisplayText.cleanString(who)), false));
        if (it.section != null) items.add(new LedgerList.Item("Section", LedgerList.dd(ctx, it.section), false));
        items.add(new LedgerList.Item("Status", LedgerList.fullBadge(ctx, lgStr(r.opt("status"))), true));
        for (String[] f : SETTLE_FIELDS) {
            Object v = r.opt(f[0]);
            if (v == null || v == JSONObject.NULL || "".equals(v)) continue;
            TextView t = LedgerList.dd(ctx, settleFieldText(v, f[0]));
            if (f[0].endsWith("_amount") && Models.isFiniteDouble(v)) {
                t.setTextColor(ReportKit.NAVY);
                t.setTypeface(Typeface.DEFAULT_BOLD);
            }
            if ("deadline".equals(f[0]) && LedgerModel.settleSoon(v, st.today)) {
                t.setTextColor(LedgerList.SOON_FG);
                t.setTypeface(Typeface.DEFAULT_BOLD);
            }
            items.add(new LedgerList.Item(f[1], t, false));
        }
        Iterator<String> keys = r.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            Object v = r.opt(k);
            if (SETTLE_SKIP.contains(k) || v == null || v == JSONObject.NULL || "".equals(v)
                    || v instanceof JSONObject || v instanceof JSONArray) continue;
            items.add(new LedgerList.Item(Models.humanLabel(k), LedgerList.dd(ctx, settleFieldText(v, k)), false));
        }
        LinearLayout box = ReportKit.vbox(ctx);
        box.addView(LedgerList.dl(ctx, items, wide), UiKit.matchWrap(0));
        String notes = r.opt("notes") instanceof String ? ((String) r.opt("notes")).trim() : "";
        if (!notes.isEmpty()) box.addView(LedgerList.noteBlock(ctx, DisplayText.cleanString(notes)), ReportKit.top(ctx, 10));
        return box;
    }

    // ---- 6. USAGE OPS (PB-289) ----------------------------------------------
    // Weekly usage as KPI cards (used / cap as %, reset, bots, proposals), status card,
    // daily trend stacked bars, bots with share bars, proposal cards, leaderboards.
    // Percentages are always %, never $.

    private static final String[] USAGE_KNOWN = {"used", "cap", "reset", "as_of", "status_summary", "data_notes",
            "bots", "proposals", "daily_trend_this_week", "daily_trend_last_7_days", "routine_leaderboard_this_week",
            "routine_leaderboard_last_30_days", "last_7_days_by_bot", "last_30_days_by_bot", "window_snapshots", "images"};

    public static void renderUsage(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide) {
        renderUsage(ctx, root, row, wide, null);
    }

    /** PB-297 fix1 v2.6.5: {@code ph} (may be null) adds Approve / Deny on day/rolling usage proposals. */
    public static void renderUsage(final Context ctx, LinearLayout root, Models.ReportRow row, final boolean wide,
                                   ProposalPanel.Host ph) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        final ReportKit.LaneState ls = ReportKit.state("usage", row);
        List<JSONObject> props = ReportDesign.objs(x.optJSONArray("proposals"));
        ProposalPanel.mount(ph, row);
        Integer awaiting = ProposalPanel.enabled(ph, row) && x.optJSONArray("proposals") != null
                ? ProposalPanel.active(ph, row, props).size() : null;
        ReportKit.add(ctx, root, ReportKit.kpiGrid(ctx, ReportDesign.usageKpis(x, awaiting), wide));

        if (!ReportDesign.blank(x.opt("status_summary")) || !ReportDesign.blank(x.opt("data_notes"))) {
            LinearLayout c = ReportKit.section(ctx, "USAGE OPS", "Status", null);
            LinearLayout b = ReportKit.vbox(ctx);
            if (!ReportDesign.blank(x.opt("status_summary"))) ReportKit.any(ctx, b, "status_summary", x.opt("status_summary"), 0, ls, wide);
            c.addView(b, ReportKit.top(ctx, 6));
            if (!ReportDesign.blank(x.opt("data_notes"))) {
                LinearLayout n = ReportKit.vbox(ctx);
                n.setBackground(UiKit.roundRect(ReportKit.BG2, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
                n.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 8), UiKit.dp(ctx, 11), UiKit.dp(ctx, 8));
                n.addView(ReportKit.eyebrow(ctx, "Data notes", ReportKit.MUT));
                ReportKit.any(ctx, n, "data_notes", x.opt("data_notes"), 0, ls, wide);
                c.addView(n, ReportKit.top(ctx, 10));
            }
            ReportKit.add(ctx, root, c);
        }

        View t1 = trendCard(ctx, x.optJSONArray("daily_trend_this_week"), "This week", ls, wide);
        View t2 = trendCard(ctx, x.optJSONArray("daily_trend_last_7_days"), "Last 7 days", ls, wide);
        pairOrStack(ctx, root, t1, t2, wide);

        List<JSONObject> bots = ReportDesign.objs(x.optJSONArray("bots"));
        if (!bots.isEmpty()) {
            LinearLayout c = ReportKit.section(ctx, "BOTS", "Usage by bot", ReportKit.items(bots.size(), "bot"));
            boolean tier = false;
            for (JSONObject b : bots) if (!ReportDesign.blank(b.opt("load_tier"))) { tier = true; break; }
            ReportKit.TableOpts o = usageOpts(ctx, bots, "bots");
            if (tier) { o.filter = r -> r.opt("load_tier"); o.filterName = "Load tier"; }
            o.sortCol = "share";
            o.sortDir = -1;
            o.titleKey = "bot";
            c.addView(ReportKit.table(ctx, "usage-bots", bots, ReportDesign.usageCols(bots,
                    new String[]{"bot", "share", "bot_pct", "routines_pct", "chats_pct", "state", "load_tier", "top_routine", "last_active"}),
                    o, ls, wide), ReportKit.top(ctx, 10));
            ReportKit.add(ctx, root, c);
        }

        if (!props.isEmpty()) {
            LinearLayout c = ReportKit.section(ctx, "SAVINGS", "Proposals", ProposalPanel.sub(ph, row, props));
            ProposalPanel.fill(ctx, c, ph, row, props, (p, rank, actions) -> proposalCard(ctx, p, rank, ls, wide, actions));
            ReportKit.add(ctx, root, c);
        }

        View b1 = usageBoard(ctx, x, "routine_leaderboard_this_week", "Routine leaderboard · this week", "ROUTINES", new String[]{"rank", "routine", "bot"}, ls, wide);
        View b2 = usageBoard(ctx, x, "routine_leaderboard_last_30_days", "Routine leaderboard · last 30 days", "ROUTINES", new String[]{"rank", "routine", "bot"}, ls, wide);
        pairOrStack(ctx, root, b1, b2, wide);
        ReportKit.add(ctx, root, usageBoard(ctx, x, "last_7_days_by_bot", "Last 7 days by bot", "BOTS", new String[]{"bot", "share"}, ls, wide));
        ReportKit.add(ctx, root, usageBoard(ctx, x, "last_30_days_by_bot", "Last 30 days by bot", "BOTS", new String[]{"bot", "share"}, ls, wide));
        ReportKit.add(ctx, root, usageBoard(ctx, x, "window_snapshots", "Window snapshots", "WINDOWS", new String[]{}, ls, wide));
        ReportKit.add(ctx, root, ReportKit.more(ctx, "More details", ReportKit.without(x, ReportKit.set(USAGE_KNOWN)), ls, wide));
    }

    private static void pairOrStack(Context ctx, LinearLayout root, View a, View b, boolean wide) {
        if (a == null && b == null) return;
        // PB-291: equal width + equal height pair unfolded (FoldGrid.sectionCols), stacked folded.
        List<View> pair = new ArrayList<>();
        if (a != null) pair.add(a);
        if (b != null) pair.add(b);
        ReportKit.add(ctx, root, ReportKit.cardRow(ctx, pair, wide));
    }

    private static ReportKit.TableOpts usageOpts(final Context ctx, final List<JSONObject> rows, String name) {
        ReportKit.TableOpts o = new ReportKit.TableOpts();
        o.name = name;
        o.empty = "No rows in this report.";
        double top = 0;
        for (JSONObject r : rows) { Double d = ReportDesign.shareNum(r); if (d != null) top = Math.max(top, d); }
        final double max = top > 0 ? top : 100;
        // Share cell: the real % label plus a bar scaled to the largest share in the table.
        o.cells.put("share", r -> {
            LinearLayout c = ReportKit.vbox(ctx);
            TextView t = ReportKit.text(ctx, ReportDesign.shareText(r), 12.5f, ReportKit.INK, true);
            t.setGravity(Gravity.END);
            c.addView(t, UiKit.matchWrap(0));
            Double d = ReportDesign.shareNum(r);
            c.addView(ReportKit.bar(ctx, d == null ? 0 : d / max * 100, "sky"),
                    new LinearLayout.LayoutParams(UiKit.dp(ctx, 90), ViewGroup.LayoutParams.WRAP_CONTENT));
            c.setGravity(Gravity.END);
            return c;
        });
        return o;
    }

    private static View usageBoard(Context ctx, JSONObject x, String key, String title, String eyebrow, String[] prefer,
                                   ReportKit.LaneState ls, boolean wide) {
        List<JSONObject> rows = ReportDesign.objs(x.optJSONArray(key));
        if (rows.isEmpty()) return null;
        LinearLayout c = ReportKit.section(ctx, eyebrow, title, ReportKit.items(rows.size(), "row"));
        ReportKit.TableOpts o = usageOpts(ctx, rows, title.toLowerCase(Locale.US));
        c.addView(ReportKit.table(ctx, "usage-" + key, rows, ReportDesign.usageCols(rows, prefer), o, ls, wide), ReportKit.top(ctx, 10));
        return c;
    }

    // PB-297 fix1: header = rank + title only (title always gets the full remaining width
    // and wraps normally); the approval_needed badge sits on its own line under the title
    // and wraps (Dec 22 reports send a long sentence there, which squeezed the title to
    // ~0 width as a single-line badge). Approve / Deny (when given) go at the bottom.
    private static View proposalCard(Context ctx, JSONObject p, int rank, ReportKit.LaneState ls, boolean wide, View actions) {
        LinearLayout c = ReportKit.vbox(ctx);
        c.setBackground(UiKit.roundRect(ReportKit.ROW_ALT, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
        c.setPadding(UiKit.dp(ctx, 12), UiKit.dp(ctx, 11), UiKit.dp(ctx, 12), UiKit.dp(ctx, 11));
        LinearLayout head = ReportKit.hbox(ctx);
        head.setGravity(Gravity.TOP);
        TextView n = ReportKit.text(ctx, String.valueOf(rank), 12, Color.WHITE, true);
        n.setGravity(Gravity.CENTER);
        n.setBackground(UiKit.roundRect(0xFF0F766E, Color.TRANSPARENT, 0, UiKit.dp(ctx, 11)));
        head.addView(n, new LinearLayout.LayoutParams(UiKit.dp(ctx, 22), UiKit.dp(ctx, 22)));
        TextView t = ReportKit.text(ctx, ReportDesign.blank(p.opt("proposal")) ? "Proposal" : DisplayText.cleanString(p.optString("proposal")),
                14, ReportKit.NAVY, true);
        LinearLayout.LayoutParams tlp = ReportKit.weight(1f);
        tlp.leftMargin = UiKit.dp(ctx, 9);
        head.addView(t, tlp);
        c.addView(head, UiKit.matchWrap(0));
        Object ap = p.opt("approval_needed");
        if (ap != null && ap != JSONObject.NULL) {
            String lbl = Boolean.TRUE.equals(ap) ? "Approval needed" : Boolean.FALSE.equals(ap) ? "No approval needed" : DisplayText.of(ap);
            String tone = Boolean.TRUE.equals(ap) ? "warn" : Boolean.FALSE.equals(ap) ? "good" : "plain";
            TextView badge = ReportKit.badge(ctx, lbl, tone);
            badge.setSingleLine(false);
            badge.setMaxLines(Integer.MAX_VALUE);
            badge.setEllipsize(null);
            badge.setLineSpacing(UiKit.dp(ctx, 1), 1f);
            badge.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 3), UiKit.dp(ctx, 8), UiKit.dp(ctx, 3));
            LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            blp.leftMargin = UiKit.dp(ctx, 31); // under the title (22dp rank + 9dp gap)
            blp.topMargin = UiKit.dp(ctx, 6);
            c.addView(badge, blp);
        }
        Object sv = p.opt("savings");
        c.addView(ReportKit.kv(ctx, "Savings", ReportDesign.blank(sv) ? ReportDesign.DASH
                : Models.isFiniteDouble(sv) ? ReportDesign.pct(sv) : DisplayText.of(sv)), ReportKit.top(ctx, 6));
        c.addView(ReportKit.kv(ctx, "Functionality cost", ReportDesign.blank(p.opt("functionality_cost")) ? ReportDesign.DASH
                : DisplayText.of(p.opt("functionality_cost"))));
        // Always shown, like the web ("Not estimated" when missing / blank).
        c.addView(ReportKit.kv(ctx, "Estimated credit savings", ProposalId.savingsLine(p.opt("est_credit_savings"))));
        for (String[] k : new String[][]{{"expected_saving_note", "Expected saving"}, {"measured_evidence", "Measured evidence"}}) {
            if (ReportDesign.blank(p.opt(k[0]))) continue;
            LinearLayout nb = ReportKit.vbox(ctx);
            nb.addView(ReportKit.eyebrow(ctx, k[1], ReportKit.MUT));
            ReportKit.any(ctx, nb, k[0], p.opt(k[0]), 1, ls, wide);
            c.addView(nb, ReportKit.top(ctx, 8));
        }
        JSONObject rest = ReportKit.without(p, ReportKit.set("proposal", "savings", "functionality_cost", "approval_needed",
                "expected_saving_note", "measured_evidence", "id", "est_credit_savings"));
        if (rest.length() > 0) {
            LinearLayout rb = ReportKit.vbox(ctx);
            ReportKit.kvList(ctx, rb, rest);
            c.addView(rb, ReportKit.top(ctx, 6));
        }
        if (actions != null) c.addView(actions, ReportKit.top(ctx, 12));
        return c;
    }

    private static View trendCard(Context ctx, JSONArray list, String title, ReportKit.LaneState ls, boolean wide) {
        final List<ReportDesign.TrendDay> days = ReportDesign.trend(list);
        if (days.isEmpty()) return null;
        LinearLayout c = ReportKit.section(ctx, "DAILY TREND", title,
                ReportKit.items(days.size(), "day") + " · share of weekly usage");
        ViewGroup legend = UiKit.flowRow(ctx, 12, 4);
        legend.addView(legendItem(ctx, ReportKit.SKY, "Bots"));
        legend.addView(legendItem(ctx, ReportKit.EM, "Routines"));
        legend.addView(legendItem(ctx, ReportKit.AMB, "Chats"));
        c.addView(legend, ReportKit.top(ctx, 8));
        final TextView detail = ReportKit.note(ctx, "Tap a day for the bots / routines / chats split.");
        ReportKit.TrendView tv = new ReportKit.TrendView(ctx, days);
        tv.listener = i -> {
            if (i < 0) { detail.setText("Tap a day for the bots / routines / chats split."); return; }
            ReportDesign.TrendDay d = days.get(i);
            detail.setText(d.label + " · Bots " + ReportDesign.pct(d.bot) + " · Routines " + ReportDesign.pct(d.routines)
                    + " · Chats " + ReportDesign.pct(d.chats) + " · Total " + ReportDesign.pct(d.total));
        };
        c.addView(tv, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 190)));
        c.addView(detail, ReportKit.top(ctx, 8));
        // Data table (collapsed)
        final String id = "trend-data:" + title;
        final List<JSONObject> rows = ReportDesign.objs(list);
        final LinearLayout data = ReportKit.vbox(ctx);
        final TextView tog = ReportKit.text(ctx, "", 13, ReportKit.BLUE, true);
        tog.setPadding(0, UiKit.dp(ctx, 10), 0, UiKit.dp(ctx, 2));
        tog.setClickable(true);
        final Runnable paint = () -> {
            boolean open = ls.isOpen(id);
            tog.setText((open ? "▾ " : "▸ ") + "Data table");
            data.setVisibility(open ? View.VISIBLE : View.GONE);
            if (open && data.getChildCount() == 0) {
                ReportKit.TableOpts o = new ReportKit.TableOpts();
                o.search = false;
                o.stackedAlways = !wide;
                o.titleKey = "day";
                data.addView(ReportKit.table(ctx, "usage-trend-" + title, rows, ReportDesign.usageCols(rows, new String[]{"day"}), o, ls, wide));
            }
        };
        tog.setOnClickListener(v -> { ls.toggle(id); paint.run(); });
        c.addView(tog);
        c.addView(data);
        paint.run();
        return c;
    }

    private static View legendItem(Context ctx, int color, String label) {
        LinearLayout l = ReportKit.hbox(ctx);
        View sw = new View(ctx);
        sw.setBackground(UiKit.roundRect(color, Color.TRANSPARENT, 0, UiKit.dp(ctx, 3)));
        l.addView(sw, new LinearLayout.LayoutParams(UiKit.dp(ctx, 10), UiKit.dp(ctx, 10)));
        TextView t = ReportKit.text(ctx, label, 11.5f, ReportKit.MUT, false);
        t.setPadding(UiKit.dp(ctx, 5), 0, 0, 0);
        l.addView(t);
        return l;
    }

    // ---- 5d. PRIVACY SCRUBBER (PB-289) ---------------------------------------
    // KPI cards from the *_count fields, executive summary, what changed, the three
    // removal sections as tables with status pills, all tracked sites with search +
    // status filter, and every unknown key in a tidy "More details" (never raw JSON).

    public static void renderPrivacy(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        ReportKit.LaneState ls = ReportKit.state("privacy", row);
        final int start = root.getChildCount();
        List<ReportDesign.Kpi> k = ReportDesign.privacyKpis(x);
        if (!k.isEmpty()) ReportKit.add(ctx, root, ReportKit.kpiGrid(ctx, k, wide));

        boolean hasMeta = !ReportDesign.blank(x.opt("report_date")) || !ReportDesign.blank(x.opt("last_rescan_date"));
        if (!ReportDesign.blank(x.opt("executive_summary")) || !ReportDesign.blank(x.opt("household_scope")) || hasMeta) {
            LinearLayout c = ReportKit.section(ctx, "PRIVACY SCRUBBER", "Executive summary", null);
            if (hasMeta) {
                ViewGroup meta = UiKit.flowRow(ctx, 18, 6);
                if (!ReportDesign.blank(x.opt("report_date"))) meta.addView(metaItem(ctx, "Report date", ReportDesign.date(x.opt("report_date"))));
                if (!ReportDesign.blank(x.opt("last_rescan_date"))) meta.addView(metaItem(ctx, "Last rescan", ReportDesign.date(x.opt("last_rescan_date"))));
                c.addView(meta, ReportKit.top(ctx, 8));
            }
            if (!ReportDesign.blank(x.opt("executive_summary"))) {
                LinearLayout b = ReportKit.vbox(ctx);
                ReportKit.any(ctx, b, "executive_summary", x.opt("executive_summary"), 0, ls, wide);
                c.addView(b, ReportKit.top(ctx, 10));
            }
            if (!ReportDesign.blank(x.opt("household_scope"))) {
                LinearLayout n = ReportKit.vbox(ctx);
                n.setBackground(UiKit.roundRect(ReportKit.BG2, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
                n.setPadding(UiKit.dp(ctx, 11), UiKit.dp(ctx, 8), UiKit.dp(ctx, 11), UiKit.dp(ctx, 8));
                n.addView(ReportKit.eyebrow(ctx, "Household scope", ReportKit.MUT));
                ReportKit.any(ctx, n, "household_scope", x.opt("household_scope"), 0, ls, wide);
                c.addView(n, ReportKit.top(ctx, 10));
            }
            ReportKit.add(ctx, root, c);
        }

        Object ch = x.opt("changes_since_last_report");
        if (!ReportDesign.blank(ch) && !(ch instanceof JSONArray && ((JSONArray) ch).length() == 0)) {
            LinearLayout c = ReportKit.section(ctx, "WHAT CHANGED", "Changes since last report", null);
            LinearLayout b = ReportKit.vbox(ctx);
            ReportKit.any(ctx, b, "changes_since_last_report", ch, 0, ls, wide);
            c.addView(b, ReportKit.top(ctx, 8));
            ReportKit.add(ctx, root, c);
        }

        for (String[] sec : ReportDesign.PRIVACY_SECTIONS) {
            JSONArray arr = x.optJSONArray(sec[0]);
            if (arr == null) continue;
            List<JSONObject> list = ReportDesign.objs(arr);
            LinearLayout c = ReportKit.section(ctx, sec[2], sec[1], ReportKit.items(list.size(), "item"));
            ReportKit.TableOpts o = new ReportKit.TableOpts();
            o.name = sec[1].toLowerCase(Locale.US);
            o.unit = "items";
            o.empty = "Nothing in this section.";
            o.titleKey = "site";
            boolean hasStatus = false;
            for (JSONObject r : list) if (!ReportDesign.blank(r.opt("status"))) { hasStatus = true; break; }
            if (hasStatus) o.filter = r -> r.opt("status");
            c.addView(ReportKit.table(ctx, "privacy-" + sec[0], list,
                    ReportDesign.cols(list, sec[3].split(","), ReportDesign.privacyTypes()), o, ls, wide), ReportKit.top(ctx, 10));
            ReportKit.add(ctx, root, c);
        }

        List<JSONObject> sites = ReportDesign.objs(x.optJSONArray("sites"));
        if (!sites.isEmpty()) {
            LinearLayout c = ReportKit.section(ctx, "SITES", "All tracked sites", ReportKit.items(sites.size(), "site"));
            ReportKit.TableOpts o = new ReportKit.TableOpts();
            o.name = "sites";
            o.unit = "sites";
            o.placeholder = "Search site, status, next action…";
            o.filter = r -> r.opt("status");
            o.sortCol = "site";
            o.sortDir = 1;
            o.titleKey = "site";
            c.addView(ReportKit.table(ctx, "privacy-sites", sites,
                    ReportDesign.cols(sites, new String[]{"site", "status", "last_check", "next_action"}, ReportDesign.privacyTypes()),
                    o, ls, wide), ReportKit.top(ctx, 10));
            ReportKit.add(ctx, root, c);
        }

        ReportKit.add(ctx, root, ReportKit.more(ctx, "More details",
                ReportKit.without(x, unionImages(ReportDesign.privacyKnown(x))), ls, wide));
        if (root.getChildCount() == start) {
            LinearLayout c = ReportKit.card(ctx);
            c.addView(ReportKit.muted(ctx, "This report has no fields yet."));
            ReportKit.add(ctx, root, c);
        }
    }

    private static Set<String> unionImages(Set<String> s) {
        Set<String> o = new HashSet<>(s);
        o.add("images");
        return o;
    }

    private static View metaItem(Context ctx, String label, String value) {
        LinearLayout l = ReportKit.vbox(ctx);
        l.addView(ReportKit.text(ctx, label.toUpperCase(Locale.US), 10, ReportKit.MUT, true));
        l.addView(ReportKit.text(ctx, value, 13.5f, ReportKit.NAVY, true));
        return l;
    }

    // ---- generic (PB-289): any other non-stock report ----------------------------

    public static void renderGeneric(Context ctx, LinearLayout root, String lane, Models.ReportRow row, boolean wide) {
        ReportKit.LaneState ls = ReportKit.state(lane == null ? "generic" : lane, row);
        ReportKit.generic(ctx, root, row.data, ReportKit.set("images"), ls, wide);
    }

    // ---- 7 & 8. UNITED / PRIVACY / GENERIC ----------------------------------

    public static void renderGenericCard(Context ctx, LinearLayout root, String heading, JSONObject data) {
        LinearLayout c = UiKit.card(ctx, 14);
        if (heading != null && !heading.isEmpty()) {
            c.addView(UiKit.h2(ctx, heading));
            UiKit.addGap(ctx, c, 8);
        }
        GenericRenderer.renderInto(ctx, c, heading, data == null ? new JSONObject() : data, 0);
        root.addView(c, UiKit.matchWrap(0));
    }

    // ---- Helpers ------------------------------------------------------------

    public static void addKpiGrid(Context ctx, LinearLayout parent, List<View> items, int cols, int gapDp) {
        int c = Math.max(1, cols);
        for (int i = 0; i < items.size(); i += c) {
            LinearLayout row = UiKit.gridRow(ctx, gapDp);
            for (int j = 0; j < c; j++) {
                if (i + j < items.size()) {
                    UiKit.addGridCell(ctx, row, items.get(i + j), gapDp, j == 0);
                } else {
                    UiKit.addGridSpacer(ctx, row, gapDp);
                }
            }
            parent.addView(row, UiKit.matchWrap(i == 0 ? UiKit.dp(ctx, 10) : UiKit.dp(ctx, gapDp)));
        }
    }

    private static void styleChipBtn(Context ctx, Button b, boolean selected) {
        b.setTextColor(selected ? Color.WHITE : UiKit.NAVY);
        b.setBackground(UiKit.roundRect(
                selected ? UiKit.NAVY : UiKit.NEUTRAL_BG,
                selected ? UiKit.NAVY : UiKit.BORDER,
                UiKit.dp(ctx, 1), UiKit.dp(ctx, 14)));
    }

    private static JSONObject objOrScalar(Object v, String key) {
        if (v instanceof JSONObject) return (JSONObject) v;
        return wrap(key, v);
    }

    private static JSONObject wrap(String key, Object v) {
        JSONObject o = new JSONObject();
        try { if (v != null) o.put(key, v); } catch (Exception ignored) {}
        return o;
    }

    private static Object pick(Object... vals) {
        for (Object v : vals) {
            if (v == null || v == JSONObject.NULL) continue;
            if (v instanceof String && ((String) v).trim().isEmpty()) continue;
            return v;
        }
        return null;
    }

    private static String pickStr(Object a, Object b, String fallback) {
        Object p = pick(a, b);
        return p != null ? DisplayText.of(p) : fallback;
    }

    private static String fmtVal(Object v, String unit, int dec) {
        if (v == null || v == JSONObject.NULL) return "—";
        if (Models.isFiniteDouble(v)) {
            return Models.fmtNum(((Number) v).doubleValue(), dec) + (unit == null || unit.isEmpty() ? "" : " " + unit);
        }
        String s = DisplayText.of(v);
        return s.isEmpty() ? "—" : s;
    }

    private static void addDelta(List<String> out, String label, Object v, String unit) {
        if (v == null || v == JSONObject.NULL) return;
        if (Models.isFiniteDouble(v)) {
            double d = ((Number) v).doubleValue();
            String sign = d > 0 ? "+" : (d < 0 ? "−" : "±");
            out.add(label + " " + sign + Models.fmtNum(Math.abs(d), 1) + " " + unit);
        } else {
            String s = DisplayText.of(v);
            if (!s.isEmpty()) out.add(label + " " + s);
        }
    }

    private static String joinNonEmpty(String... parts) {
        StringBuilder sb = new StringBuilder();
        for (String p : parts) {
            if (p == null || p.trim().isEmpty()) continue;
            if (sb.length() > 0) sb.append(" · ");
            sb.append(p.trim());
        }
        return sb.toString();
    }

    private static String orDash(String s) { return s == null || s.isEmpty() ? "—" : s; }
    private static String orEmpty(String s) { return s == null ? "" : s; }
}
