package space.appplayground.app;

import android.content.Context;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.Iterator;
import java.util.Locale;

/**
 * Clean native renderer for arbitrary App Playground JSON payloads (StockBot
 * expanded packet sections, United boards, Privacy ledger, Health tables &
 * extras, rollups). Renders stacked cards with zero horizontal scrolling and
 * automatically upgrades chart-shaped data into native Canvas ChartViews.
 */
public final class GenericRenderer {
    private static final int MAX_ARRAY_ITEMS = 120;

    private GenericRenderer() {}

    public static void renderInto(Context ctx, LinearLayout target, String key, Object value, int depth) {
        if (value == null || value == JSONObject.NULL) {
            target.addView(UiKit.muted(ctx, "—"));
            return;
        }
        if (depth <= 2 && Models.isChartish(key, value)) {
            Models.ChartModel cm = Models.parseChart(Models.humanLabel(key), value, "line");
            if (cm != null) {
                target.addView(ChartView.buildCard(ctx, cm), UiKit.matchWrap(UiKit.dp(ctx, 6)));
                return;
            }
        }
        if (value instanceof JSONObject) {
            JSONObject o = (JSONObject) value;
            if (o.length() == 0) {
                target.addView(UiKit.muted(ctx, "Nothing to show yet."));
                return;
            }
            LinearLayout kvBox = new LinearLayout(ctx);
            kvBox.setOrientation(LinearLayout.VERTICAL);
            Iterator<String> it = o.keys();
            int idx = 0;
            while (it.hasNext()) {
                String k = it.next();
                Object v = o.opt(k);
                if (v == null || v == JSONObject.NULL) continue;
                if (v instanceof JSONObject || v instanceof JSONArray) {
                    if (idx > 0) UiKit.addGap(ctx, kvBox, 10);
                    TextView hdr = UiKit.eyebrow(ctx, Models.humanLabel(k), UiKit.GREEN);
                    kvBox.addView(hdr);
                    UiKit.addGap(ctx, kvBox, 4);
                    if (depth >= 4) {
                        kvBox.addView(UiKit.muted(ctx, DisplayText.of(k, v)));
                    } else {
                        renderInto(ctx, kvBox, k, v, depth + 1);
                    }
                } else {
                    LinearLayout row = kvRow(ctx, Models.humanLabel(k), k, v);
                    kvBox.addView(row, UiKit.matchWrap(idx == 0 ? 0 : UiKit.dp(ctx, 5)));
                }
                idx++;
            }
            target.addView(kvBox);
        } else if (value instanceof JSONArray) {
            JSONArray a = (JSONArray) value;
            if (a.length() == 0) {
                target.addView(UiKit.muted(ctx, "Nothing to show yet."));
                return;
            }
            boolean allObj = true;
            boolean allPrim = true;
            for (int i = 0; i < Math.min(a.length(), 10); i++) {
                Object el = a.opt(i);
                if (!(el instanceof JSONObject)) allObj = false;
                if (el instanceof JSONObject || el instanceof JSONArray) allPrim = false;
            }
            if (allPrim) {
                if (a.length() <= 10 && allShortStrings(a)) {
                    ViewGroup chips = UiKit.flowRow(ctx, 6, 6);
                    for (int i = 0; i < a.length(); i++) {
                        chips.addView(UiKit.chip(ctx, formatScalar("", a.opt(i))));
                    }
                    target.addView(chips);
                } else {
                    for (int i = 0; i < Math.min(a.length(), MAX_ARRAY_ITEMS); i++) {
                        LinearLayout line = new LinearLayout(ctx);
                        line.setOrientation(LinearLayout.HORIZONTAL);
                        line.setPadding(0, UiKit.dp(ctx, 3), 0, UiKit.dp(ctx, 3));
                        TextView bullet = UiKit.bodyText(ctx, "• ");
                        bullet.setTextColor(UiKit.GREEN);
                        bullet.setTypeface(Typeface.DEFAULT_BOLD);
                        TextView tv = UiKit.bodyText(ctx, formatScalar(key, a.opt(i)));
                        line.addView(bullet);
                        line.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
                        target.addView(line);
                    }
                }
            } else if (allObj) {
                int cap = Math.min(a.length(), MAX_ARRAY_ITEMS);
                for (int i = 0; i < cap; i++) {
                    JSONObject rowObj = a.optJSONObject(i);
                    if (rowObj == null) continue;
                    LinearLayout itemCard = stackedRecordCard(ctx, rowObj, depth + 1);
                    target.addView(itemCard, UiKit.matchWrap(i == 0 ? 0 : UiKit.dp(ctx, 8)));
                }
                if (a.length() > cap) {
                    TextView more = UiKit.muted(ctx, "Showing first " + cap + " of " + a.length() + " items.");
                    more.setPadding(0, UiKit.dp(ctx, 8), 0, 0);
                    target.addView(more);
                }
            } else {
                for (int i = 0; i < Math.min(a.length(), MAX_ARRAY_ITEMS); i++) {
                    renderInto(ctx, target, key, a.opt(i), depth + 1);
                }
            }
        } else {
            TextView tv = UiKit.bodyText(ctx, formatScalar(key, value));
            target.addView(tv);
        }
    }

    public static LinearLayout stackedRecordCard(Context ctx, JSONObject row, int depth) {
        LinearLayout c = new LinearLayout(ctx);
        c.setOrientation(LinearLayout.VERTICAL);
        c.setBackground(UiKit.roundRect(0xFFF8FAFA, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
        int p = UiKit.dp(ctx, 11);
        c.setPadding(p, p, p, p);

        // Promote a primary title field and optional status/severity pill to the top row
        String titleKey = findFirst(row, "stock", "symbol", "ticker", "name", "title", "site", "item",
                "product", "merchant", "case_name", "habit", "metric", "lab", "medication", "rx",
                "bot", "proposal", "appointment", "category", "field", "label", "option");
        String pillKey = findFirst(row, "status", "severity", "state", "verdict", "flag");

        if (titleKey != null || pillKey != null) {
            LinearLayout top = new LinearLayout(ctx);
            top.setOrientation(LinearLayout.HORIZONTAL);
            top.setGravity(Gravity.CENTER_VERTICAL);
            if (titleKey != null) {
                TextView tv = new TextView(ctx);
                tv.setText(formatScalar(titleKey, row.opt(titleKey)));
                tv.setTextColor(UiKit.TEXT);
                tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
                tv.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
                top.addView(tv, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            } else {
                top.addView(new View(ctx), new LinearLayout.LayoutParams(0, 1, 1f));
            }
            if (pillKey != null) {
                String pv = formatScalar(pillKey, row.opt(pillKey));
                TextView pill = UiKit.pill(ctx, pv, Models.pillTone(pv));
                top.addView(pill);
            }
            c.addView(top);
            UiKit.addGap(ctx, c, 6);
        }

        Iterator<String> it = row.keys();
        int added = 0;
        while (it.hasNext()) {
            String k = it.next();
            if (k.equals(titleKey) || k.equals(pillKey)) continue;
            Object v = row.opt(k);
            if (v == null || v == JSONObject.NULL) continue;
            if (v instanceof JSONObject || v instanceof JSONArray) {
                if (depth >= 4) {
                    // Too deep for nested cards: readable one-line summary, never raw JSON
                    c.addView(kvRow(ctx, Models.humanLabel(k), k, DisplayText.of(k, v)),
                            UiKit.matchWrap(added == 0 ? 0 : UiKit.dp(ctx, 4)));
                    added++;
                    continue;
                }
                UiKit.addGap(ctx, c, 4);
                c.addView(UiKit.eyebrow(ctx, Models.humanLabel(k), UiKit.MUTED));
                renderInto(ctx, c, k, v, depth + 1);
            } else {
                c.addView(kvRow(ctx, Models.humanLabel(k), k, v), UiKit.matchWrap(added == 0 ? 0 : UiKit.dp(ctx, 4)));
            }
            added++;
        }
        return c;
    }

    public static LinearLayout kvRow(Context ctx, String label, String rawKey, Object value) {
        LinearLayout row = new LinearLayout(ctx);
        row.setOrientation(LinearLayout.HORIZONTAL);
        row.setGravity(Gravity.CENTER_VERTICAL);

        TextView k = UiKit.muted(ctx, label);
        k.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
        LinearLayout.LayoutParams klp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.42f);
        klp.rightMargin = UiKit.dp(ctx, 8);
        row.addView(k, klp);

        String lk = rawKey == null ? "" : rawKey.toLowerCase(Locale.US);
        String formatted = formatScalar(rawKey, value);
        if (lk.equals("status") || lk.equals("severity") || lk.equals("state") || lk.equals("verdict") || lk.equals("flag")) {
            LinearLayout wrap = new LinearLayout(ctx);
            wrap.setGravity(Gravity.END);
            wrap.addView(UiKit.pill(ctx, formatted, Models.pillTone(formatted)));
            row.addView(wrap, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.58f));
        } else {
            TextView v = new TextView(ctx);
            v.setText(formatted);
            v.setTextColor(UiKit.TEXT);
            v.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.8f);
            v.setGravity(Gravity.END);
            if (isSignedChangeKey(lk) && Models.isFiniteDouble(value)) {
                double d = ((Number) value).doubleValue();
                if (d > 0) v.setTextColor(UiKit.GOOD_FG);
                else if (d < 0) v.setTextColor(UiKit.BAD_FG);
            }
            row.addView(v, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 0.58f));
        }
        return row;
    }

    /** Delegates to the shared {@link DisplayText} helper: objects/arrays never render as raw JSON. */
    public static String formatScalar(String key, Object v) {
        return DisplayText.formatScalar(key, v);
    }

    private static boolean isSignedChangeKey(String lk) {
        return lk.contains("change") || lk.contains("pnl") || lk.contains("delta") || lk.contains("return") || lk.contains("gain");
    }

    private static boolean allShortStrings(JSONArray a) {
        for (int i = 0; i < a.length(); i++) {
            String s = DisplayText.of(a.opt(i));
            if (s.length() > 36) return false;
        }
        return true;
    }

    private static String findFirst(JSONObject o, String... keys) {
        for (String k : keys) {
            if (o.has(k) && !o.isNull(k)) {
                Object v = o.opt(k);
                if (!(v instanceof JSONObject) && !(v instanceof JSONArray)) return k;
            }
        }
        return null;
    }
}
