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
        // PB-289 v2.6.2: United-style KPI cards, life expectancy card, sources drawer,
        // charts and clean tables. Weight / steps / sleep are units, never currency.
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONObject h = x.optJSONObject("header");
        ReportKit.LaneState ls = ReportKit.state("health", row);
        Object srcRaw = h != null && h.has("sources_checked") ? h.opt("sources_checked") : x.opt("sources_checked");
        List<HealthSources.Source> sources = HealthSources.parse(srcRaw);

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
            final java.util.IdentityHashMap<JSONObject, Models.ClaimRow> byRow = new java.util.IdentityHashMap<>();
            List<JSONObject> rows = new ArrayList<>();
            for (Models.ClaimRow c : list) { byRow.put(c.row, c); rows.add(c.row); }
            final String dir = v.movable ? (archivedSide ? "restore" : "archive") : null;
            ReportKit.TableOpts o = new ReportKit.TableOpts();
            o.name = archivedSide ? "archived claims" : "active claims";
            o.unit = "claims";
            o.placeholder = "Search flight, type, confirmation, notes…";
            o.filter = r -> r.opt("status");
            String tk = findClaimTitle(rows.get(0));
            o.titleKey = tk != null ? tk : null;
            if (dir != null) o.extra = r -> claimMoveBox(ctx, byRow.get(r), dir, st, wide, actions);
            panel.addView(ReportKit.table(ctx, "claims-" + side, rows,
                    ReportDesign.cols(rows, ReportDesign.CLAIM_PREFER, ReportDesign.claimTypes()), o, ls, wide), ReportKit.top(ctx, 10));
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

    /** Archive / Restore button (and a row error) for one claim row. */
    private static View claimMoveBox(Context ctx, final Models.ClaimRow c, final String dir, ClaimsUiState st,
                                     boolean wide, final ClaimActions actions) {
        if (c == null || c.fingerprint == null) return null;
        LinearLayout box = ReportKit.vbox(ctx);
        String err = st.errMessage != null && c.fingerprint.equals(st.errFingerprint) ? st.errMessage : null;
        if (err != null) box.addView(claimErrText(ctx, err), UiKit.matchWrap(0));
        String busyFp = st.busyFingerprint;
        boolean busy = c.fingerprint.equals(busyFp);
        boolean archive = "archive".equals(dir);
        String label = busy ? (archive ? "Archiving…" : "Restoring…") : (archive ? "Archive" : "Restore · Move to Active");
        TextView btn = ReportKit.button(ctx, label, !archive);
        btn.setEnabled(busyFp == null);
        if (busyFp != null) btn.setAlpha(busy ? 0.85f : 0.5f);
        btn.setContentDescription(busy ? label : (archive ? "Archive this claim" : "Restore this claim, move to Active"));
        final int idx = c.sourceIndex;
        final String fp = c.fingerprint;
        btn.setOnClickListener(vw -> {
            vw.setEnabled(false);
            actions.onClaimMove(dir, idx, fp);
        });
        LinearLayout br = ReportKit.hbox(ctx);
        br.setGravity(Gravity.END);
        br.addView(btn, new LinearLayout.LayoutParams(
                wide ? ViewGroup.LayoutParams.WRAP_CONTENT : ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT));
        box.addView(br, UiKit.matchWrap(err != null ? UiKit.dp(ctx, 6) : 0));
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
        panel.addView(ReportKit.muted(ctx, archivedSide ? "Swipe right to restore, left to delete"
                : "Swipe right to archive, left to delete"), ReportKit.top(ctx, 4));
        if (list.isEmpty()) {
            TextView empty = UiKit.muted(ctx, archivedSide
                    ? "Nothing archived yet. Swipe a settlement right to archive it."
                    : "No active settlements. Archived ones are under Archives.");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 18), UiKit.dp(ctx, 8), UiKit.dp(ctx, 12));
            panel.addView(empty, UiKit.matchWrap(0));
        } else {
            String primary = Models.settlePrimaryClaimant(items);
            String soonLimit = "";
            try {
                soonLimit = java.time.LocalDate.parse(st.today).plusDays(14).toString();
            } catch (Exception ignored) {}
            for (int i = 0; i < list.size(); i++) {
                Models.SettleItem it = list.get(i);
                View card = settleCard(ctx, it, Models.settleShowClaimant(items, it, primary), archivedSide, wide,
                        st, soonLimit, actions);
                View rowView = card;
                if (it.id != null) {
                    final String id = it.id, name = nameOr(it.row);
                    final boolean arch = archivedSide;
                    rowView = new SettleSwipeRow(ctx, card, arch ? "Restore" : "Archive",
                            arch ? SettleSwipeRow.RESTORE_COLOR : SettleSwipeRow.ARCHIVE_COLOR,
                            right -> actions.onSettleAction(id, right ? (arch ? "restore" : "archive") : "delete", name));
                }
                panel.addView(rowView, UiKit.matchWrap(UiKit.dp(ctx, i == 0 ? 10 : 8)));
            }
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

    private static View settleCard(Context ctx, Models.SettleItem it, boolean showClaimant, boolean archivedSide,
                                   boolean wide, SettleUiState st, String soonLimit, final SettleActions actions) {
        JSONObject r = it.row;
        LinearLayout card = new LinearLayout(ctx);
        card.setOrientation(LinearLayout.VERTICAL);
        card.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
        int p = UiKit.dp(ctx, 12);
        card.setPadding(p, p, p, p);

        // Title, claimant / section, status pill
        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.TOP);
        LinearLayout titles = new LinearLayout(ctx);
        titles.setOrientation(LinearLayout.VERTICAL);
        TextView tv = new TextView(ctx);
        tv.setText(DisplayText.cleanString(nameOr(r)));
        tv.setTextColor(ReportKit.NAVY);
        tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15);
        tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        titles.addView(tv);
        if (showClaimant) {
            TextView cl = UiKit.muted(ctx, DisplayText.cleanString(Models.settleClaimant(r)));
            cl.setTypeface(Typeface.DEFAULT_BOLD);
            titles.addView(cl);
        }
        if (it.section != null) {
            TextView sec = new TextView(ctx);
            sec.setText(it.section.toUpperCase(Locale.US));
            sec.setTextColor(ReportKit.BLUE);
            sec.setLetterSpacing(0.06f);
            sec.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            sec.setTypeface(Typeface.DEFAULT_BOLD);
            titles.addView(sec);
        }
        top.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        String status = r.opt("status") instanceof String ? ((String) r.opt("status")).trim() : "";
        if (!status.isEmpty()) {
            LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            plp.leftMargin = UiKit.dp(ctx, 8);
            top.addView(ReportKit.badge(ctx, DisplayText.cleanString(status)), plp);
        }
        card.addView(top);

        // Fields: known ones in tracker order, then other scalar fields
        List<View> cells = new ArrayList<>();
        for (String[] f : SETTLE_FIELDS) {
            Object v = r.opt(f[0]);
            if (v == null || v == JSONObject.NULL || "".equals(v)) continue;
            boolean money = f[0].endsWith("_amount");
            String text = money && Models.isFiniteDouble(v) ? Models.fmtUsd(((Number) v).doubleValue())
                    : DisplayText.formatScalar(f[0], v);
            LinearLayout kv = claimKv(ctx, f[1], text, money);
            if ("deadline".equals(f[0]) && v instanceof String && !soonLimit.isEmpty()
                    && ((String) v).compareTo(st.today) >= 0 && ((String) v).compareTo(soonLimit) <= 0) {
                TextView val = (TextView) kv.getChildAt(1);
                val.setTextColor(ReportKit.BAD);
                val.setTypeface(Typeface.DEFAULT_BOLD);
            }
            cells.add(kv);
        }
        Iterator<String> keys = r.keys();
        while (keys.hasNext()) {
            String k = keys.next();
            Object v = r.opt(k);
            if (SETTLE_SKIP.contains(k) || v == null || v == JSONObject.NULL || "".equals(v)
                    || v instanceof JSONObject || v instanceof JSONArray) continue;
            cells.add(claimKv(ctx, Models.humanLabel(k), DisplayText.formatScalar(k, v), false));
        }
        int perRow = wide ? 2 : 1;
        for (int i = 0; i < cells.size(); i += perRow) {
            if (perRow == 1) {
                card.addView(cells.get(i), UiKit.matchWrap(UiKit.dp(ctx, i == 0 ? 8 : 4)));
            } else {
                LinearLayout gr = UiKit.gridRow(ctx, 16);
                UiKit.addGridCell(ctx, gr, cells.get(i), 16, true);
                if (i + 1 < cells.size()) UiKit.addGridCell(ctx, gr, cells.get(i + 1), 16, false);
                else UiKit.addGridSpacer(ctx, gr, 16);
                card.addView(gr, UiKit.matchWrap(UiKit.dp(ctx, i == 0 ? 8 : 4)));
            }
        }

        // Notes (long notes collapsible)
        String notes = r.opt("notes") instanceof String ? ((String) r.opt("notes")).trim() : "";
        if (!notes.isEmpty()) {
            if (notes.length() > 140 && it.id != null) {
                final String id = it.id;
                boolean open = st.openNotes.contains(id);
                TextView tog = UiKit.muted(ctx, (open ? "\u25BE  Hide notes" : "\u25B8  Notes"));
                tog.setTypeface(Typeface.DEFAULT_BOLD);
                tog.setClickable(true);
                tog.setFocusable(true);
                tog.setPadding(0, UiKit.dp(ctx, 4), 0, UiKit.dp(ctx, 4));
                tog.setOnClickListener(v -> actions.onToggleNotes(id));
                card.addView(tog, UiKit.matchWrap(UiKit.dp(ctx, 6)));
                if (open) {
                    TextView body = UiKit.bodyText(ctx, DisplayText.cleanString(notes));
                    body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                    card.addView(body, UiKit.matchWrap(UiKit.dp(ctx, 2)));
                }
            } else {
                TextView body = UiKit.bodyText(ctx, DisplayText.cleanString(notes));
                body.setTextSize(TypedValue.COMPLEX_UNIT_SP, 13);
                card.addView(body, UiKit.matchWrap(UiKit.dp(ctx, 8)));
            }
        }

        // Small buttons: the non-gesture alternative (and for accessibility)
        if (it.id != null) {
            final String id = it.id, name = nameOr(r);
            LinearLayout acts = new LinearLayout(ctx);
            acts.setOrientation(LinearLayout.HORIZONTAL);
            acts.setGravity(Gravity.END);
            Button first = archivedSide
                    ? settleBtn(ctx, "Restore", SettleSwipeRow.RESTORE_COLOR, "Restore " + name + " to Active")
                    : settleBtn(ctx, "Archive", SettleSwipeRow.ARCHIVE_COLOR, "Archive " + name);
            final String firstAction = archivedSide ? "restore" : "archive";
            first.setOnClickListener(v -> {
                v.setEnabled(false);
                actions.onSettleAction(id, firstAction, name);
            });
            Button del = settleBtn(ctx, "Delete", SettleSwipeRow.DELETE_COLOR, "Delete " + name);
            del.setOnClickListener(v -> {
                v.setEnabled(false);
                actions.onSettleAction(id, "delete", name);
            });
            acts.addView(first);
            LinearLayout.LayoutParams dlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            dlp.leftMargin = UiKit.dp(ctx, 8);
            acts.addView(del, dlp);
            card.addView(acts, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }
        return card;
    }

    private static Button settleBtn(Context ctx, String text, int color, String description) {
        Button b = new Button(ctx);
        b.setText(text);
        b.setAllCaps(false);
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
        b.setTypeface(Typeface.DEFAULT_BOLD);
        b.setTextColor(color);
        b.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.PILL_LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 10)));
        b.setMinHeight(UiKit.dp(ctx, 36));
        b.setMinimumHeight(UiKit.dp(ctx, 36));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(UiKit.dp(ctx, 14), 0, UiKit.dp(ctx, 14), 0);
        b.setStateListAnimator(null);
        b.setContentDescription(description);
        return b;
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
