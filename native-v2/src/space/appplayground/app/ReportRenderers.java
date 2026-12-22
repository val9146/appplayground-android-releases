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

    public static void renderReturns(Context ctx, LinearLayout root, Models.ReportRow row,
                                     boolean isLatest, String today, boolean wide,
                                     String activeFilter, ReturnActions actions) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONObject owner = row.owner != null ? row.owner : new JSONObject();
        JSONArray items = x.optJSONArray("items");
        List<JSONObject> all = new ArrayList<>();
        double totalAmt = 0, outstanding = 0;
        int openCnt = 0, transitCnt = 0, awaitingCnt = 0, doneCnt = 0;
        if (items != null) {
            for (int i = 0; i < items.length(); i++) {
                JSONObject it = items.optJSONObject(i);
                if (it == null) continue;
                all.add(it);
                double amt = Models.isFiniteDouble(it.opt("amount")) ? it.optDouble("amount") : 0;
                totalAmt += amt;
                boolean hitQ = Models.isNonEmpty(Models.optStringOrNull(it, "hit_quicken"));
                boolean recv = Models.isNonEmpty(Models.optStringOrNull(it, "received"));
                boolean sent = Models.isNonEmpty(Models.optStringOrNull(it, "sent_out"))
                        || Models.isNonEmpty(Models.optStringOrNull(it, "sent"));
                if (hitQ) doneCnt++;
                else {
                    openCnt++;
                    outstanding += amt;
                    if (recv) awaitingCnt++;
                    else if (sent) transitCnt++;
                }
            }
        }

        // 5-KPI summary strip
        List<View> kpis = Arrays.<View>asList(
                UiKit.kpiCard(ctx, "Open returns", String.valueOf(openCnt), Models.fmtUsd(outstanding) + " outstanding", UiKit.WARN_FG),
                UiKit.kpiCard(ctx, "In transit", String.valueOf(transitCnt), null, 0),
                UiKit.kpiCard(ctx, "Awaiting refund", String.valueOf(awaitingCnt), null, 0),
                UiKit.kpiCard(ctx, "Hit Quicken", String.valueOf(doneCnt), "Refunded", UiKit.GOOD_FG),
                UiKit.kpiCard(ctx, "Total amount", Models.fmtUsd(totalAmt), all.size() + " item" + (all.size() == 1 ? "" : "s"), 0)
        );
        addKpiGrid(ctx, root, kpis, wide ? 5 : 2, 8);

        // PDF button bar
        LinearLayout topBar = UiKit.card(ctx, 12);
        LinearLayout barRow = new LinearLayout(ctx);
        barRow.setOrientation(LinearLayout.HORIZONTAL);
        barRow.setGravity(Gravity.CENTER_VERTICAL);
        TextView hint = UiKit.muted(ctx, isLatest
                ? "Tap any return to update stage dates or owner notes."
                : "Viewing archive snapshot (read-only).");
        barRow.addView(hint, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button pdfBtn = UiKit.outlineButton(ctx, "Friday PDF");
        pdfBtn.setOnClickListener(v -> actions.onDownloadFridayPdf());
        LinearLayout.LayoutParams blp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        blp.leftMargin = UiKit.dp(ctx, 8);
        barRow.addView(pdfBtn, blp);
        topBar.addView(barRow);
        root.addView(topBar, UiKit.matchWrap(UiKit.dp(ctx, 10)));

        // Return cards (filtered)
        LinearLayout listWrap = new LinearLayout(ctx);
        listWrap.setOrientation(LinearLayout.VERTICAL);
        String f = activeFilter == null ? "All" : activeFilter;
        int shown = 0;
        for (JSONObject item : all) {
            String st = Models.returnStatus(item);
            if (!"All".equals(f)) {
                if ("Open".equals(f) && Models.isNonEmpty(Models.optStringOrNull(item, "hit_quicken"))) continue;
                if (!"Open".equals(f) && !st.equalsIgnoreCase(f)) continue;
            }
            JSONObject ownObj = owner.optJSONObject(item.optString("id", ""));
            LinearLayout card = buildReturnCard(ctx, item, ownObj, st);
            card.setOnClickListener(v -> showReturnEditDialog(ctx, row, item, ownObj, isLatest, today, actions));
            listWrap.addView(card, UiKit.matchWrap(shown == 0 ? 0 : UiKit.dp(ctx, 10)));
            shown++;
        }
        if (shown == 0) {
            LinearLayout empty = UiKit.card(ctx, 18);
            empty.addView(UiKit.muted(ctx, "No returns match this filter."));
            listWrap.addView(empty);
        }
        root.addView(listWrap, UiKit.matchWrap(UiKit.dp(ctx, 10)));
    }

    private static LinearLayout buildReturnCard(Context ctx, JSONObject item, JSONObject ownObj, String status) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(UiKit.rippleCard(ctx, UiKit.CARD, UiKit.BORDER, 14));
        int p = UiKit.dp(ctx, 14);
        c.setPadding(p, p, p, p);

        LinearLayout top = new LinearLayout(ctx);
        top.setOrientation(LinearLayout.HORIZONTAL);
        top.setGravity(Gravity.TOP);

        LinearLayout left = new LinearLayout(ctx);
        left.setOrientation(LinearLayout.VERTICAL);
        String vendor = Models.optStringOrNull(item, "vendor");
        if (vendor != null) {
            left.addView(UiKit.eyebrow(ctx, vendor, UiKit.GREEN));
        }
        String prod = Models.optStringOrNull(item, "product");
        if (prod == null) prod = Models.optStringOrNull(item, "item");
        TextView prodTv = UiKit.h2(ctx, prod == null ? "Return item" : prod);
        prodTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 15.5f);
        left.addView(prodTv);
        top.addView(left, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout right = new LinearLayout(ctx);
        right.setOrientation(LinearLayout.VERTICAL);
        right.setGravity(Gravity.END);
        double amt = Models.isFiniteDouble(item.opt("amount")) ? item.optDouble("amount") : 0;
        TextView amtTv = new TextView(ctx);
        amtTv.setText(Models.fmtUsd(amt));
        amtTv.setTextColor(UiKit.TEXT);
        amtTv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 16);
        amtTv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        right.addView(amtTv);
        TextView pill = UiKit.pill(ctx, status, Models.pillTone(status));
        LinearLayout.LayoutParams plp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        plp.topMargin = UiKit.dp(ctx, 4);
        right.addView(pill, plp);
        top.addView(right);
        c.addView(top);

        UiKit.addGap(ctx, c, 8);
        String dStr = Models.optStringOrNull(item, "date");
        if (dStr == null) dStr = Models.optStringOrNull(item, "requested");
        String timeStr = Models.optStringOrNull(item, "time");
        String when = (dStr != null ? Models.fmtDay(dStr) : "—") + (timeStr != null ? " · " + timeStr : "");
        String sentOut = Models.optStringOrNull(item, "sent_out");
        String sent = sentOut != null ? (sentOut.matches("^\\d{4}-\\d{2}-\\d{2}$") ? Models.fmtDay(sentOut) : sentOut)
                : Models.fmtDay(Models.optStringOrNull(item, "sent"));
        String recv = Models.fmtDay(Models.optStringOrNull(item, "received"));
        String qk = Models.fmtDay(Models.optStringOrNull(item, "hit_quicken"));

        LinearLayout r1 = UiKit.gridRow(ctx, 8);
        r1.addView(miniMeta(ctx, "Date / Time", when), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r1.addView(miniMeta(ctx, "Sent Out", sent.isEmpty() ? "—" : sent), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(r1);
        UiKit.addGap(ctx, c, 5);
        LinearLayout r2 = UiKit.gridRow(ctx, 8);
        r2.addView(miniMeta(ctx, "Received", recv.isEmpty() ? "—" : recv), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        r2.addView(miniMeta(ctx, "Hit Quicken", qk.isEmpty() ? "—" : qk), new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        c.addView(r2);

        String notes = Models.optStringOrNull(item, "notes");
        String ownNotes = ownObj != null ? Models.optStringOrNull(ownObj, "notes") : null;
        if (notes != null || ownNotes != null) {
            UiKit.addGap(ctx, c, 8);
            LinearLayout nBox = new LinearLayout(ctx);
            nBox.setOrientation(LinearLayout.VERTICAL);
            nBox.setBackground(UiKit.roundRect(0xFFF3F6F6, Color.TRANSPARENT, 0, UiKit.dp(ctx, 10)));
            int np = UiKit.dp(ctx, 9);
            nBox.setPadding(np, np, np, np);
            if (notes != null) {
                nBox.addView(UiKit.eyebrow(ctx, "Notes", UiKit.MUTED));
                nBox.addView(UiKit.bodyText(ctx, notes));
            }
            if (ownNotes != null) {
                if (notes != null) UiKit.addGap(ctx, nBox, 6);
                nBox.addView(UiKit.eyebrow(ctx, "Owner notes", UiKit.GREEN));
                nBox.addView(UiKit.bodyText(ctx, ownNotes));
            }
            c.addView(nBox);
        }
        return c;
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
        box.addView(UiKit.eyebrow(ctx, Models.optStringOrNull(item, "vendor") != null ? Models.optStringOrNull(item, "vendor") : "RETURN TIMELINE", UiKit.GREEN));
        box.addView(UiKit.h2(ctx, prod == null ? "Return item" : prod));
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
        box.addView(UiKit.eyebrow(ctx, "Owner notes", UiKit.MUTED));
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
        JSONObject x = row.data != null ? row.data : new JSONObject();
        JSONObject h = x.optJSONObject("header");

        // Compact summary header (sources moved to a collapsed drawer below the KPIs)
        LinearLayout hdrCard = UiKit.card(ctx, 14);
        hdrCard.addView(UiKit.eyebrow(ctx, "HEALTH SUMMARY", UiKit.GREEN));
        hdrCard.addView(UiKit.h2(ctx, "Today at a glance"));
        Object srcRaw = h != null && h.has("sources_checked") ? h.opt("sources_checked") : x.opt("sources_checked");
        List<HealthSources.Source> sources = HealthSources.parse(srcRaw);
        root.addView(hdrCard, UiKit.matchWrap(0));

        // 7-KPI card grid
        JSONObject w = objOrScalar(x.opt("weight"), "value");
        String wUnit = pickStr(w.opt("unit"), x.opt("weight_unit"), "lb");
        String wVal = fmtVal(pick(w.opt("value"), w.opt("latest"), w.opt("current")), wUnit, 1);
        List<String> wSubParts = new ArrayList<>();
        addDelta(wSubParts, "7d", pick(w.opt("change_7d"), w.opt("delta_7d"), x.opt("weight_change_7d"), x.opt("weight_delta_7d")), wUnit);
        addDelta(wSubParts, "30d", pick(w.opt("change_30d"), w.opt("delta_30d"), x.opt("weight_change_30d"), x.opt("weight_delta_30d")), wUnit);
        Object bmi = pick(w.opt("bmi"), x.opt("bmi"));
        if (bmi != null) wSubParts.add("BMI " + fmtVal(bmi, "", 1));

        JSONObject sl = objOrScalar(x.opt("sleep"), "hours");
        Object slRaw = pick(sl.opt("hours"), sl.opt("value"), sl.opt("duration"));
        String slVal = Models.isFiniteDouble(slRaw) ? fmtVal(slRaw, "h", 1) : fmtVal(slRaw, "", 1);
        String slSub = joinNonEmpty(
                sl.has("score") && !sl.isNull("score") ? "Score " + fmtVal(sl.opt("score"), "", 0) : null,
                Models.optStringOrNull(sl, "note"));

        JSONObject rd = objOrScalar(x.opt("readiness"), "score");
        String rdVal = fmtVal(pick(rd.opt("score"), rd.opt("value")), "", 0);
        String rdSub = Models.optStringOrNull(rd, "note");

        JSONObject st = objOrScalar(x.opt("steps"), "latest");
        String stVal = fmtVal(pick(st.opt("latest"), st.opt("value"), st.opt("yesterday"), st.opt("today")), "", 0);
        Object st7 = pick(st.opt("avg_7d"), st.opt("average_7d"), st.opt("seven_day_avg"));
        Object st30 = pick(st.opt("avg_30d"), st.opt("average_30d"), st.opt("thirty_day_avg"));
        String stSub = "7d avg " + fmtVal(st7, "", 0) + " · 30d avg " + fmtVal(st30, "", 0);

        Object hrRaw = x.has("resting_hr") ? x.opt("resting_hr") : x.opt("resting_heart_rate");
        JSONObject hr = objOrScalar(hrRaw, "latest");
        String hrVal = fmtVal(pick(hr.opt("latest"), hr.opt("value"), hr.opt("bpm")), "bpm", 0);
        Object hr7 = pick(hr.opt("avg_7d"), hr.opt("average_7d"));
        String hrSub = hr7 != null ? "7d avg " + fmtVal(hr7, "bpm", 0) : null;

        Object fdRaw = pick(x.opt("food_yesterday"), x.opt("yesterday_food"), x.opt("food_estimate"));
        JSONObject fd = fdRaw instanceof JSONObject ? (JSONObject) fdRaw
                : (Models.isFiniteDouble(fdRaw) ? wrap("calories", fdRaw) : wrap("summary", fdRaw));
        Object fdCal = pick(fd.opt("calories"), fd.opt("kcal"), fd.opt("estimate"));
        String fdVal = fdCal != null ? fmtVal(fdCal, "kcal", 0) : fmtVal(pick(fd.opt("summary"), fd.opt("note")), "", 0);
        List<String> macros = new ArrayList<>();
        if (fd.has("protein_g") && !fd.isNull("protein_g")) macros.add("P " + fmtVal(fd.opt("protein_g"), "g", 0));
        if (fd.has("carbs_g") && !fd.isNull("carbs_g")) macros.add("C " + fmtVal(fd.opt("carbs_g"), "g", 0));
        if (fd.has("fat_g") && !fd.isNull("fat_g")) macros.add("F " + fmtVal(fd.opt("fat_g"), "g", 0));
        String fdSub = joinNonEmpty(String.join(" · ", macros), fdCal != null ? Models.optStringOrNull(fd, "summary") : null);

        // PB-278: compact tile ("76 yrs" + "73–79 yr range"); the long note gets its own card.
        HealthModel.LifeExpectancy le = HealthModel.parseLifeExpectancy(x.opt("life_expectancy"));
        String leVal = le.value instanceof Number ? fmtVal(le.value, "yrs", 0) : fmtVal(le.value, "", 0);
        String leSub = le.tileSub();

        List<View> kpis = Arrays.<View>asList(
                UiKit.kpiCard(ctx, "Weight", wVal, String.join(" · ", wSubParts), 0),
                UiKit.kpiCard(ctx, "Sleep", slVal, slSub, 0),
                UiKit.kpiCard(ctx, "Readiness", rdVal, rdSub, 0),
                UiKit.kpiCard(ctx, "Steps", stVal, stSub, 0),
                UiKit.kpiCard(ctx, "Resting HR", hrVal, hrSub, 0),
                UiKit.kpiCard(ctx, "Yesterday's food", fdVal, fdSub, 0),
                UiKit.kpiCard(ctx, "Life expectancy", leVal, leSub, 0)
        );
        addKpiGrid(ctx, root, kpis, wide ? 3 : 2, 8);

        // PB-278: "Life expectancy & how to extend it" directly below the KPI row.
        if (le.hasCard) root.addView(buildLifeCard(ctx, le), UiKit.matchWrap(UiKit.dp(ctx, 10)));

        // Data Sources (N) — compact, collapsed-by-default drawer under the KPIs
        if (!sources.isEmpty()) {
            root.addView(buildSourcesDrawer(ctx, sources), UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }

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
            addKpiGrid(ctx, root, chartCards, wide ? 2 : 1, 10);
        }

        // 6 Tables as stacked native cards (PB-278: empty ones collapse into one line)
        for (String[] tbl : HEALTH_TABLES) {
            Object tv = x.opt(tbl[0]);
            if (HealthModel.isEmptyTable(tv)) {
                emptyNames.add(tbl[1]);
                continue;
            }
            LinearLayout card = UiKit.card(ctx, 14);
            card.addView(UiKit.h2(ctx, tbl[1]));
            UiKit.addGap(ctx, card, 8);
            GenericRenderer.renderInto(ctx, card, tbl[0], tv, 0);
            root.addView(card, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }
        if (!emptyNames.isEmpty()) {
            LinearLayout nd = UiKit.card(ctx, 10);
            TextView t = UiKit.muted(ctx, "No data yet: " + String.join(" · ", emptyNames));
            t.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f);
            nd.addView(t);
            root.addView(nd, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }

        // Any extra fields in "More"
        JSONObject extra = new JSONObject();
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            if (!HEALTH_KNOWN.contains(k) && !x.isNull(k)) {
                try { extra.put(k, x.opt(k)); } catch (Exception ignored) {}
            }
        }
        if (extra.length() > 0) {
            LinearLayout more = UiKit.card(ctx, 14);
            more.addView(UiKit.h2(ctx, "More"));
            UiKit.addGap(ctx, more, 8);
            GenericRenderer.renderInto(ctx, more, "more", extra, 0);
            root.addView(more, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }
    }

    /** PB-278: baseline sentence, Change | Adds (years) list, combined gain line, ONE disclaimer. */
    private static View buildLifeCard(Context ctx, HealthModel.LifeExpectancy le) {
        LinearLayout card = UiKit.card(ctx, 14);
        card.addView(UiKit.h2(ctx, "Life expectancy & how to extend it"));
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
        if (head) row.setBackgroundColor(UiKit.NAVY);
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
        a.setTextColor(head ? Color.WHITE : UiKit.GREEN);
        a.setGravity(Gravity.END);
        a.setPadding(UiKit.dp(ctx, 10), 0, 0, 0);
        row.addView(a, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
        return row;
    }

    /** Collapsible "Data Sources (N)" card. Collapsed by default so KPIs stay prominent. */
    private static View buildSourcesDrawer(Context ctx, List<HealthSources.Source> sources) {
        LinearLayout card = UiKit.card(ctx, 12);

        // Header row (tap to toggle)
        LinearLayout header = new LinearLayout(ctx);
        header.setOrientation(LinearLayout.HORIZONTAL);
        header.setGravity(Gravity.CENTER_VERTICAL);
        header.setClickable(true);
        header.setFocusable(true);
        header.setMinimumHeight(UiKit.dp(ctx, 40));

        TextView title = UiKit.h2(ctx, "Data Sources (" + sources.size() + ")");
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
        chevron.setTextColor(UiKit.GREEN);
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
                    div.setBackgroundColor(UiKit.BORDER);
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
        top.addView(UiKit.pill(ctx, s.status != null ? s.status : "Unknown", s.tone()));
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
        JSONArray cases = x.optJSONArray("cases");
        if (cases == null) {
            renderGenericCard(ctx, root, Models.humanLabel(row.reportType), x);
            return;
        }
        double expected = 0;
        int wait = 0, appr = 0, paid = 0;
        for (int i = 0; i < cases.length(); i++) {
            JSONObject c = cases.optJSONObject(i);
            if (c == null) continue;
            if (Models.isFiniteDouble(c.opt("expected"))) expected += c.optDouble("expected");
            String st = c.optString("status", "");
            if ("waiting".equalsIgnoreCase(st)) wait++;
            else if ("approved".equalsIgnoreCase(st)) appr++;
            else if ("paid".equalsIgnoreCase(st)) paid++;
        }
        addKpiGrid(ctx, root, Arrays.<View>asList(
                UiKit.kpiCard(ctx, "Expected", Models.fmtUsd(expected), cases.length() + " cases", 0),
                UiKit.kpiCard(ctx, "Waiting", String.valueOf(wait), null, UiKit.WARN_FG),
                UiKit.kpiCard(ctx, "Approved", String.valueOf(appr), null, UiKit.GREEN),
                UiKit.kpiCard(ctx, "Paid", String.valueOf(paid), null, UiKit.GOOD_FG)
        ), wide ? 4 : 2, 8);

        LinearLayout listCard = UiKit.card(ctx, 14);
        listCard.addView(UiKit.h2(ctx, "Cases"));
        UiKit.addGap(ctx, listCard, 8);
        GenericRenderer.renderInto(ctx, listCard, "cases", cases, 0);
        root.addView(listCard, UiKit.matchWrap(UiKit.dp(ctx, 10)));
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

    public static void renderClaimsV2(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide,
                                      boolean isNewestV2, ClaimsUiState st, ClaimActions actions) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        Models.ClaimsView v = Models.claimsView(row, isNewestV2);
        String side = st.side;
        boolean archivedSide = Models.SIDE_ARCHIVED.equals(side);

        // 1. Always-visible SNAPSHOT
        LinearLayout snap = UiKit.card(ctx, 14);
        snap.setContentDescription("Claims snapshot");
        snap.addView(UiKit.eyebrow(ctx, "SNAPSHOT", UiKit.GREEN));
        snap.addView(UiKit.h2(ctx, "Claims and payouts at a glance"));
        List<View> kpis = new ArrayList<>();
        kpis.add(UiKit.kpiCard(ctx, "Total claimed", Models.usdOrDash(v.totalClaimed), "Active + Archived", 0));
        kpis.add(UiKit.kpiCard(ctx, "Total paid", Models.usdOrDash(v.totalPaid), "Active + Archived", UiKit.GOOD_FG));
        kpis.add(UiKit.kpiCard(ctx, "Active · open / unpaid", Models.usdOrDash(v.activeAmount), claimsN(v.activeCount), UiKit.WARN_FG));
        kpis.add(UiKit.kpiCard(ctx, "Archived · paid", Models.usdOrDash(v.archivedAmount), claimsN(v.archivedCount), UiKit.GREEN));
        int extras = 0;
        for (Models.ClaimsSummaryExtra e : v.summary.extra) {
            if (extras++ >= 8) break;
            Double amt = Models.claimAmount(e.value);
            String val = Models.isMoneyKey(e.key) && amt != null ? Models.fmtUsd(amt)
                    : Models.isFiniteDouble(e.value) ? Models.fmtNum(((Number) e.value).doubleValue(), 2)
                    : DisplayText.of(e.value);
            kpis.add(UiKit.kpiCard(ctx, e.label, val, null, 0));
        }
        addKpiGrid(ctx, snap, kpis, wide ? 4 : 2, 8);
        root.addView(snap, UiKit.matchWrap(0));

        // 2. Segmented slider toggle: Active (N) | Archived (M)
        root.addView(claimsSegment(ctx, side, v.active.size(), v.archived.size(), actions),
                UiKit.matchWrap(UiKit.dp(ctx, 12)));

        // 3. Per-view snapshot (always live from that folder's rows)
        LinearLayout vs = UiKit.card(ctx, 14);
        vs.setContentDescription(archivedSide ? "Archived view snapshot" : "Active view snapshot");
        vs.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        vs.addView(UiKit.eyebrow(ctx, archivedSide ? "ARCHIVED VIEW" : "ACTIVE VIEW", archivedSide ? UiKit.GREEN : UiKit.WARN_FG));
        List<View> vk = new ArrayList<>();
        if (archivedSide) {
            vk.add(UiKit.kpiCard(ctx, "Amount requested", Models.fmtUsd(v.archivedRequested), "Sum of amount claimed", 0));
            vk.add(UiKit.kpiCard(ctx, "Amount paid", Models.fmtUsd(v.archivedPaid), "Sum of amount paid", UiKit.GOOD_FG));
            vk.add(UiKit.kpiCard(ctx, "Archived items", Models.fmtNum(v.archived.size(), 0), "Verified paid", 0));
        } else {
            vk.add(UiKit.kpiCard(ctx, "Amount requested", Models.fmtUsd(v.activeRequested), "Sum of amount claimed", 0));
            vk.add(UiKit.kpiCard(ctx, "Active items", Models.fmtNum(v.active.size(), 0), "Open / unpaid", 0));
        }
        addKpiGrid(ctx, vs, vk, wide ? vk.size() : 2, 8);
        root.addView(vs, UiKit.matchWrap(UiKit.dp(ctx, 12)));

        // 4. Row list for the selected side
        List<Models.ClaimRow> list = v.side(side);
        LinearLayout panel = UiKit.card(ctx, 14);
        panel.addView(UiKit.h2(ctx, archivedSide ? "Archived claims" : "Active claims"));
        panel.addView(UiKit.muted(ctx, (archivedSide ? "Verified paid" : "Open, unpaid or not yet verified")
                + " · " + claimsN(list.size())));
        boolean errOnRow = false;
        if (st.errFingerprint != null) {
            for (Models.ClaimRow c : list) if (st.errFingerprint.equals(c.fingerprint)) { errOnRow = true; break; }
        }
        if (st.errMessage != null && !errOnRow) {
            TextView err = claimErrText(ctx, st.errMessage);
            panel.addView(err, UiKit.matchWrap(UiKit.dp(ctx, 8)));
        }
        if (list.isEmpty()) {
            TextView empty = UiKit.muted(ctx, archivedSide
                    ? "No archived claims yet. Verified paid claims will appear here."
                    : "No active claims. Everything open has been paid and verified.");
            empty.setGravity(Gravity.CENTER);
            empty.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 18), UiKit.dp(ctx, 8), UiKit.dp(ctx, 12));
            panel.addView(empty, UiKit.matchWrap(0));
        } else {
            List<String> cols = new ArrayList<>();
            for (Models.ClaimRow c : list) {
                Iterator<String> it = c.row.keys();
                while (it.hasNext()) { String k = it.next(); if (!cols.contains(k)) cols.add(k); }
            }
            String dir = archivedSide ? "restore" : "archive";
            for (int i = 0; i < list.size(); i++) {
                Models.ClaimRow c = list.get(i);
                String err = st.errMessage != null && c.fingerprint != null && c.fingerprint.equals(st.errFingerprint)
                        ? st.errMessage : null;
                panel.addView(claimRowCard(ctx, c, cols, wide, v.movable ? dir : null, st.busyFingerprint, err, actions),
                        UiKit.matchWrap(UiKit.dp(ctx, i == 0 ? 10 : 8)));
            }
        }
        root.addView(panel, UiKit.matchWrap(UiKit.dp(ctx, 12)));

        // 5. Highlights / Notes, then anything else the bot sent ("More")
        String[][] notes = {{"highlights", "Highlights"}, {"notes", "Notes"}};
        for (String[] n : notes) {
            Object nv = x.opt(n[0]);
            if (nv == null || nv == JSONObject.NULL) continue;
            if (nv instanceof String && ((String) nv).isEmpty()) continue;
            if (nv instanceof JSONArray && ((JSONArray) nv).length() == 0) continue;
            LinearLayout nc = UiKit.card(ctx, 14);
            nc.addView(UiKit.h2(ctx, n[1]));
            UiKit.addGap(ctx, nc, 6);
            richText(ctx, nc, n[0], nv);
            root.addView(nc, UiKit.matchWrap(UiKit.dp(ctx, 12)));
        }
        JSONObject more = new JSONObject();
        Iterator<String> it = x.keys();
        while (it.hasNext()) {
            String k = it.next();
            Object mv = x.opt(k);
            if (Models.CLAIMS_KNOWN.contains(k) || mv == null || mv == JSONObject.NULL) continue;
            try { more.put(k, mv); } catch (Exception ignored) {}
        }
        if (more.length() > 0) {
            LinearLayout mc = UiKit.card(ctx, 14);
            mc.addView(UiKit.h2(ctx, "More"));
            UiKit.addGap(ctx, mc, 8);
            GenericRenderer.renderInto(ctx, mc, "more", more, 0);
            root.addView(mc, UiKit.matchWrap(UiKit.dp(ctx, 12)));
        }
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
        track.setBackground(UiKit.roundRect(UiKit.NEUTRAL_BG, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 24)));
        track.setPadding(pad, pad, pad, pad);
        final View thumb = new View(ctx);
        thumb.setBackground(UiKit.roundRect(UiKit.NAVY, UiKit.NAVY, 0, UiKit.dp(ctx, 20)));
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
        t.setTextColor(on ? Color.WHITE : UiKit.NAVY);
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
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.45f);
        klp.rightMargin = UiKit.dp(ctx, 8);
        r.addView(k, klp);
        TextView v = new TextView(ctx);
        v.setText(value);
        v.setTextColor(UiKit.TEXT);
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

        // 1. KPI snapshot (web: Settlements at a glance)
        LinearLayout snap = UiKit.card(ctx, 14);
        snap.setContentDescription("Settlements snapshot");
        snap.addView(UiKit.eyebrow(ctx, "ROBO 2", UiKit.GREEN));
        snap.addView(UiKit.h2(ctx, "Settlements at a glance"));
        double est = 0, paid = 0;
        boolean hasEst = false, hasPaid = false;
        int filed = 0, pending = 0, paidN = 0;
        for (JSONObject c : cases) {
            Double e = settleNum(c.opt("estimated_amount")), p = settleNum(c.opt("paid_amount"));
            if (e != null) { est += e; hasEst = true; }
            if (p != null) { paid += p; hasPaid = true; }
            String status = Models.settleNorm(c.optString("status", ""));
            if (status.equals("filed")) filed++;
            else if (status.equals("pending")) pending++;
            else if (status.equals("paid")) paidN++;
        }
        List<View> kpis = new ArrayList<>();
        kpis.add(UiKit.kpiCard(ctx, "Cases", Models.fmtNum(pick(s, "total_cases", cases.size()), 0), null, 0));
        kpis.add(UiKit.kpiCard(ctx, "Filed", Models.fmtNum(pick(s, "filed", filed), 0), null, UiKit.WARN_FG));
        kpis.add(UiKit.kpiCard(ctx, "Pending", Models.fmtNum(pick(s, "pending", pending), 0), null, UiKit.WARN_FG));
        kpis.add(UiKit.kpiCard(ctx, "Paid", Models.fmtNum(pick(s, "paid", paidN), 0), null, UiKit.GOOD_FG));
        Double estTotal = settleNum(s.opt("estimated_total")), paidTotal = settleNum(s.opt("paid_total"));
        kpis.add(UiKit.kpiCard(ctx, "Estimated total",
                Models.usdOrDash(estTotal != null ? estTotal : hasEst ? Double.valueOf(est) : null), null, 0));
        kpis.add(UiKit.kpiCard(ctx, "Paid total",
                Models.usdOrDash(paidTotal != null ? paidTotal : hasPaid ? Double.valueOf(paid) : null), null, UiKit.GOOD_FG));
        addKpiGrid(ctx, snap, kpis, wide ? 3 : 2, 8);
        root.addView(snap, UiKit.matchWrap(0));

        // 2. Active / Archives toggle with live counts
        List<Models.SettleItem> items = Models.settleItems(x);
        int[] counts = Models.settleCounts(items, st.states);
        boolean archivedSide = Models.SIDE_ARCHIVED.equals(st.side);
        root.addView(segmentToggle(ctx, st.side, "Active", counts[0], "Archives", counts[1], "settlement",
                actions::onSettleSide), UiKit.matchWrap(UiKit.dp(ctx, 12)));

        // 3. Card list for the selected side
        List<Models.SettleItem> list = Models.settleSide(items, st.states, st.side);
        LinearLayout panel = UiKit.card(ctx, 14);
        panel.addView(UiKit.h2(ctx, archivedSide ? "Archives" : "Active settlements"));
        panel.addView(UiKit.muted(ctx, Models.fmtNum(list.size(), 0) + " item" + (list.size() == 1 ? "" : "s")
                + (counts[2] > 0 ? " · " + counts[2] + " deleted" : "")
                + "  ·  " + (archivedSide ? "Swipe right to restore, left to delete"
                : "Swipe right to archive, left to delete")));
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
        root.addView(panel, UiKit.matchWrap(UiKit.dp(ctx, 12)));

        // 4. Notes
        Object nv = x.opt("notes");
        if (nv != null && nv != JSONObject.NULL && !(nv instanceof String && ((String) nv).trim().isEmpty())) {
            LinearLayout nc = UiKit.card(ctx, 14);
            nc.addView(UiKit.h2(ctx, "Notes"));
            UiKit.addGap(ctx, nc, 6);
            richText(ctx, nc, "notes", nv);
            root.addView(nc, UiKit.matchWrap(UiKit.dp(ctx, 12)));
        }

        // 5. Report details (collapsed; archived / deleted rows hidden)
        JSONObject rest = Models.settleDetails(x, st.states);
        if (rest.length() > 0) {
            LinearLayout dc = UiKit.card(ctx, 14);
            TextView head = UiKit.h2(ctx, (st.detailsOpen ? "\u25BE  " : "\u25B8  ") + "Report details");
            head.setClickable(true);
            head.setFocusable(true);
            head.setContentDescription("Report details, " + (st.detailsOpen ? "expanded" : "collapsed"));
            head.setOnClickListener(v -> actions.onToggleDetails());
            dc.addView(head);
            dc.addView(UiKit.muted(ctx, "Robo 2's section lists · archived and deleted items hidden"));
            if (st.detailsOpen) {
                UiKit.addGap(ctx, dc, 8);
                GenericRenderer.renderInto(ctx, dc, "details", rest, 0);
            }
            root.addView(dc, UiKit.matchWrap(UiKit.dp(ctx, 12)));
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
        card.setBackground(UiKit.roundRect(UiKit.CARD, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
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
        tv.setTextColor(UiKit.TEXT);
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
            sec.setTextColor(0xFF624ACC);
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
            top.addView(UiKit.pill(ctx, DisplayText.cleanString(status), Models.settlePillTone(status)), plp);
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
                val.setTextColor(UiKit.BAD_FG);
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
        b.setBackground(UiKit.roundRect(UiKit.CARD, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 16)));
        b.setMinHeight(UiKit.dp(ctx, 36));
        b.setMinimumHeight(UiKit.dp(ctx, 36));
        b.setMinWidth(0);
        b.setMinimumWidth(0);
        b.setPadding(UiKit.dp(ctx, 14), 0, UiKit.dp(ctx, 14), 0);
        b.setStateListAnimator(null);
        b.setContentDescription(description);
        return b;
    }

    // ---- 6. USAGE -----------------------------------------------------------

    public static void renderUsage(Context ctx, LinearLayout root, Models.ReportRow row, boolean wide) {
        JSONObject x = row.data != null ? row.data : new JSONObject();
        double used = Models.isFiniteDouble(x.opt("used")) ? x.optDouble("used") : 0;
        double cap = Models.isFiniteDouble(x.opt("cap")) ? x.optDouble("cap") : 100;
        int pct = cap > 0 ? (int) Math.round(Math.min(100, Math.max(0, (used / cap) * 100.0))) : 0;

        LinearLayout hero = UiKit.darkHeroCard(ctx, 16);
        hero.addView(UiKit.eyebrow(ctx, "WEEKLY USAGE", UiKit.LIME));
        TextView big = new TextView(ctx);
        big.setText(Models.fmtNum(used, 1) + " / " + Models.fmtNum(cap, 0) + "  (" + pct + "%)");
        big.setTextColor(Color.WHITE);
        big.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
        big.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        big.setPadding(0, UiKit.dp(ctx, 4), 0, UiKit.dp(ctx, 8));
        hero.addView(big);

        ProgressBar pb = new ProgressBar(ctx, null, android.R.attr.progressBarStyleHorizontal);
        pb.setMax(100);
        pb.setProgress(pct);
        pb.getProgressDrawable().setColorFilter(pct >= 85 ? 0xFFF87171 : UiKit.LIME, android.graphics.PorterDuff.Mode.SRC_IN);
        hero.addView(pb, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 10)));

        String reset = Models.optStringOrNull(x, "reset");
        if (reset != null) {
            TextView rt = new TextView(ctx);
            rt.setText("Resets " + Models.fmtStamp(reset));
            rt.setTextColor(UiKit.MUTED_LIGHT);
            rt.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            rt.setPadding(0, UiKit.dp(ctx, 6), 0, 0);
            hero.addView(rt);
        }
        root.addView(hero, UiKit.matchWrap(0));

        JSONArray proposals = x.optJSONArray("proposals");
        if (proposals != null && proposals.length() > 0) {
            LinearLayout pc = UiKit.card(ctx, 14);
            pc.addView(UiKit.h2(ctx, "Top proposals"));
            UiKit.addGap(ctx, pc, 8);
            GenericRenderer.renderInto(ctx, pc, "proposals", proposals, 0);
            root.addView(pc, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }

        JSONArray bots = x.optJSONArray("bots");
        if (bots != null && bots.length() > 0) {
            List<JSONObject> sorted = new ArrayList<>();
            for (int i = 0; i < bots.length(); i++) {
                JSONObject b = bots.optJSONObject(i);
                if (b != null) sorted.add(b);
            }
            Collections.sort(sorted, Comparator.comparingDouble((JSONObject b) -> b.optDouble("share", 0)).reversed());
            LinearLayout bc = UiKit.card(ctx, 14);
            bc.addView(UiKit.h2(ctx, "Usage by bot"));
            UiKit.addGap(ctx, bc, 8);
            for (int i = 0; i < sorted.size(); i++) {
                JSONObject b = sorted.get(i);
                bc.addView(GenericRenderer.stackedRecordCard(ctx, b, 1), UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 8)));
            }
            root.addView(bc, UiKit.matchWrap(UiKit.dp(ctx, 10)));
        }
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
