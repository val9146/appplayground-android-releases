package space.appplayground.app;

import android.app.DatePickerDialog;
import android.app.Dialog;
import android.content.Context;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.os.Handler;
import android.text.Editable;
import android.text.InputFilter;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.HorizontalScrollView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.Calendar;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/**
 * PB-304 v2.6.6: Paid / Archive on Return Track items. Mirrors the web client (client.js
 * rtOpen / rtSave) and ProposalPanel:
 *  - every open return card has Paid (United blue) + Archive (white, slate outline): equal
 *    width, side by side, >= 44dp;
 *  - Paid opens a small form: Date paid (date picker, REQUIRED: Save stays disabled until it
 *    is set), Card (optional, free text with suggestions from the returns data) and
 *    "Refunded to original payment method (Return Bot will look it up)" (optional);
 *  - Archive opens "What happened?" notes;
 *  - POST /api/returns/decision; success moves the card to Paid / Archived (kept locally
 *    until the refreshed report carries owner[id].decision) with a status line + toast;
 *    failure keeps the card (and the dialog) with an error line.
 * Network calls run on the background executor; results post to the UI thread.
 */
public final class ReturnPanel {

    public interface Host {
        ApiClient api();
        ExecutorService bg();
        Handler ui();
        void onSessionExpired();
        /** Re-render the shown returns report (keeping scroll) if it is still {@code key}. */
        void rerender(String key);
        /** Reload the returns lane from the server (picks up owner[id].decision). */
        void refresh();
    }

    private static final class State {
        final Map<String, ReturnDecisions.Decision> local = new HashMap<>();
        String pending = null; // item id in flight
        String msg = "";
        String err = "";
    }

    private static final State S = new State();

    private ReturnPanel() {}

    /** Decisions saved this session (until the refreshed report carries them). */
    public static Map<String, ReturnDecisions.Decision> local() { return S.local; }

    /** Status line (success / error) for the Open returns section, or null. */
    public static View statusLine(Context ctx) {
        String line = !S.err.isEmpty() ? S.err : S.msg;
        if (line.isEmpty()) return null;
        TextView st = ReportKit.text(ctx, line, 13, !S.err.isEmpty() ? 0xFFB91C1C : ReportKit.BLUE, !S.err.isEmpty());
        st.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        return st;
    }

    static String title(JSONObject v) {
        String p = Models.optStringOrNull(v, "product");
        if (p == null) p = Models.optStringOrNull(v, "item");
        return p == null ? "Return item" : DisplayText.cleanString(p);
    }

    /** Paid (filled United blue) + Archive (white, slate outline): equal width, >= 44dp, 12dp radius. */
    static View actions(final Context ctx, final Host host, final Models.ReportRow row, final JSONObject item,
                        final String today) {
        final String id = item.optString("id", "");
        final String title = title(item);
        LinearLayout bar = ReportKit.hbox(ctx);
        bar.setGravity(Gravity.CENTER_VERTICAL);
        boolean busy = id.equals(S.pending);
        TextView paid = button(ctx, busy ? "Saving\u2026" : "Paid", true);
        TextView arch = button(ctx, "Archive", false);
        if (busy || S.pending != null) {
            for (TextView t : new TextView[]{paid, arch}) { t.setEnabled(false); t.setClickable(false); t.setAlpha(0.6f); }
        }
        paid.setContentDescription("Paid: " + title);
        arch.setContentDescription("Archive: " + title);
        paid.setOnClickListener(v -> showPaidDialog(ctx, host, row, item, today));
        arch.setOnClickListener(v -> showArchiveDialog(ctx, host, row, item, today));
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b.leftMargin = UiKit.dp(ctx, 8);
        bar.addView(paid, a);
        bar.addView(arch, b);
        return bar;
    }

    static TextView button(Context ctx, String s, boolean primary) {
        TextView tv = ReportKit.text(ctx, s, 15, primary ? Color.WHITE : 0xFF334155, true);
        tv.setGravity(Gravity.CENTER);
        tv.setSingleLine(true);
        tv.setBackground(UiKit.rippleCard(ctx, primary ? ReportKit.BLUE : Color.WHITE,
                primary ? ReportKit.BLUE : 0xFFCBD5E1, 12));
        tv.setPadding(UiKit.dp(ctx, 12), UiKit.dp(ctx, 10), UiKit.dp(ctx, 12), UiKit.dp(ctx, 10));
        tv.setMinHeight(UiKit.dp(ctx, 44));
        tv.setMinimumHeight(UiKit.dp(ctx, 44));
        tv.setClickable(true);
        tv.setFocusable(true);
        return tv;
    }

    private static void setSaveEnabled(TextView save, boolean on) {
        save.setEnabled(on);
        save.setClickable(on);
        save.setAlpha(on ? 1f : 0.5f);
    }

    private static LinearLayout dialogBox(Context ctx, JSONObject item, String eyebrow) {
        LinearLayout box = UiKit.card(ctx, 18);
        box.setBackground(UiKit.roundRect(UiKit.CARD, UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 20)));
        box.addView(UiKit.eyebrow(ctx, eyebrow, ReportKit.BLUE));
        TextView t = UiKit.h2(ctx, title(item));
        t.setTextColor(ReportKit.NAVY);
        box.addView(t);
        double amt = Models.isFiniteDouble(item.opt("amount")) ? item.optDouble("amount") : 0;
        String vendor = Models.optStringOrNull(item, "vendor");
        box.addView(UiKit.muted(ctx, (vendor != null ? vendor + " · " : "") + Models.fmtUsd(amt) + " · " + item.optString("id", "")));
        UiKit.addGap(ctx, box, 12);
        return box;
    }

    private static void show(Context ctx, Dialog dlg, LinearLayout box) {
        ScrollView sv = new ScrollView(ctx);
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

    private static TextView label(Context ctx, String s, String tag, boolean required) {
        TextView l = ReportKit.text(ctx, s + "  " + tag, 13, 0xFF334155, true);
        if (required) {
            android.text.SpannableString sp = new android.text.SpannableString(s + "  " + tag);
            sp.setSpan(new android.text.style.ForegroundColorSpan(0xFFB91C1C), s.length() + 2, sp.length(), 0);
            l.setText(sp);
        }
        return l;
    }

    /** Paid form: Date paid (required), Card (optional), original payment method (optional). */
    static void showPaidDialog(final Context ctx, final Host host, final Models.ReportRow row, final JSONObject item,
                               final String today) {
        final Dialog dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = dialogBox(ctx, item, "MARK AS PAID");
        final String[] date = {null};

        box.addView(label(ctx, "Date paid", "required", true));
        final TextView dateBtn = button(ctx, "Set date paid", false);
        dateBtn.setContentDescription("Date paid, required");
        box.addView(dateBtn, UiKit.matchWrap(UiKit.dp(ctx, 5)));

        UiKit.addGap(ctx, box, 12);
        box.addView(label(ctx, "Card", "optional", false));
        final EditText card = UiKit.input(ctx, "Which card, if you know");
        card.setSingleLine(true);
        card.setFilters(new InputFilter[]{new InputFilter.LengthFilter(80)});
        card.setMinHeight(UiKit.dp(ctx, 44));
        box.addView(card, UiKit.matchWrap(UiKit.dp(ctx, 5)));
        List<String> opts = ReturnDecisions.cardOptions(ReportDesign.objs(row.data == null ? null : row.data.optJSONArray("items")), row.owner);
        if (!opts.isEmpty()) {
            HorizontalScrollView hs = new HorizontalScrollView(ctx);
            hs.setHorizontalScrollBarEnabled(false);
            LinearLayout chips = ReportKit.hbox(ctx);
            for (final String o : opts) {
                TextView chip = ReportKit.pill(ctx, o, false);
                chip.setMinHeight(UiKit.dp(ctx, 44));
                chip.setGravity(Gravity.CENTER_VERTICAL);
                chip.setOnClickListener(v -> { card.setText(o); card.setSelection(card.length()); });
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
                lp.rightMargin = UiKit.dp(ctx, 6);
                chips.addView(chip, lp);
            }
            hs.addView(chips);
            box.addView(hs, UiKit.matchWrap(UiKit.dp(ctx, 6)));
        }

        UiKit.addGap(ctx, box, 10);
        final CheckBox orig = new CheckBox(ctx);
        orig.setText(ReturnDecisions.ORIGINAL_METHOD_LABEL);
        orig.setTextColor(UiKit.TEXT);
        orig.setMinHeight(UiKit.dp(ctx, 44));
        box.addView(orig, UiKit.matchWrap(0));

        final TextView err = ReportKit.text(ctx, "", 13, 0xFFB91C1C, true);
        err.setVisibility(View.GONE);
        err.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        box.addView(err, UiKit.matchWrap(UiKit.dp(ctx, 8)));

        UiKit.addGap(ctx, box, 12);
        LinearLayout btns = ReportKit.hbox(ctx);
        final TextView save = button(ctx, "Save paid", true);
        TextView cancel = button(ctx, "Cancel", false);
        setSaveEnabled(save, false); // Date paid is required.
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b.leftMargin = UiKit.dp(ctx, 8);
        btns.addView(save, a);
        btns.addView(cancel, b);
        box.addView(btns);

        dateBtn.setOnClickListener(v -> {
            Calendar cal = Calendar.getInstance();
            if (date[0] != null) {
                String[] p = date[0].split("-");
                cal.set(Integer.parseInt(p[0]), Integer.parseInt(p[1]) - 1, Integer.parseInt(p[2]));
            }
            DatePickerDialog dp = new DatePickerDialog(ctx, (view, y, m, d) -> {
                String iso = String.format(Locale.US, "%04d-%02d-%02d", y, m + 1, d);
                if (!ReturnDecisions.validPaidDate(iso, today)) {
                    err.setText("Date paid cannot be in the future.");
                    err.setVisibility(View.VISIBLE);
                    return;
                }
                date[0] = iso;
                dateBtn.setText(Models.fmtDay(iso));
                dateBtn.setContentDescription("Date paid, " + Models.fmtDay(iso));
                err.setVisibility(View.GONE);
                setSaveEnabled(save, S.pending == null);
            }, cal.get(Calendar.YEAR), cal.get(Calendar.MONTH), cal.get(Calendar.DAY_OF_MONTH));
            dp.getDatePicker().setMaxDate(System.currentTimeMillis());
            dp.show();
        });
        cancel.setOnClickListener(v -> dlg.dismiss());
        save.setOnClickListener(v -> {
            if (date[0] == null) { // never sent without a date
                err.setText(ReturnDecisions.PAID_DATE_REQUIRED + ".");
                err.setVisibility(View.VISIBLE);
                return;
            }
            decide(ctx, host, row, item, ReturnDecisions.PAID, date[0], card.getText().toString(), orig.isChecked(),
                    null, today, dlg, save, err);
        });
        show(ctx, dlg, box);
    }

    /** Archive form: "What happened?" notes. */
    static void showArchiveDialog(final Context ctx, final Host host, final Models.ReportRow row, final JSONObject item,
                                  final String today) {
        final Dialog dlg = new Dialog(ctx);
        dlg.requestWindowFeature(Window.FEATURE_NO_TITLE);
        LinearLayout box = dialogBox(ctx, item, "ARCHIVE THIS RETURN");
        box.addView(ReportKit.text(ctx, ReturnDecisions.ARCHIVE_PROMPT, 13, 0xFF334155, true));
        final EditText notes = UiKit.input(ctx, "e.g. Vendor refused the return; kept the item");
        notes.setSingleLine(false);
        notes.setMinLines(3);
        notes.setGravity(Gravity.TOP | Gravity.START);
        notes.setFilters(new InputFilter[]{new InputFilter.LengthFilter(1500)});
        box.addView(notes, UiKit.matchWrap(UiKit.dp(ctx, 5)));
        final TextView err = ReportKit.text(ctx, "", 13, 0xFFB91C1C, true);
        err.setVisibility(View.GONE);
        box.addView(err, UiKit.matchWrap(UiKit.dp(ctx, 8)));
        UiKit.addGap(ctx, box, 12);
        LinearLayout btns = ReportKit.hbox(ctx);
        final TextView save = button(ctx, "Save archive", true);
        TextView cancel = button(ctx, "Cancel", false);
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b.leftMargin = UiKit.dp(ctx, 8);
        btns.addView(save, a);
        btns.addView(cancel, b);
        box.addView(btns);
        cancel.setOnClickListener(v -> dlg.dismiss());
        save.setOnClickListener(v -> decide(ctx, host, row, item, ReturnDecisions.ARCHIVE, null, null, false,
                notes.getText().toString(), today, dlg, save, err));
        show(ctx, dlg, box);
    }

    private static void decide(final Context ctx, final Host host, final Models.ReportRow row, final JSONObject item,
                               final String decision, final String paidDate, final String card, final boolean orig,
                               final String notes, final String today, final Dialog dlg, final TextView save,
                               final TextView errView) {
        final String id = item.optString("id", "");
        final String title = title(item);
        if (S.pending != null) return;
        // Local validation first (same rules as the server): paid needs a valid date.
        try {
            ReturnDecisions.payload(row.date, id, decision, paidDate, card, orig, notes, today);
        } catch (IllegalArgumentException e) {
            errView.setText(e.getMessage());
            errView.setVisibility(View.VISIBLE);
            return;
        }
        S.pending = id;
        S.err = "";
        S.msg = "";
        final CharSequence label = save.getText();
        save.setText("Saving\u2026");
        setSaveEnabled(save, false);
        host.bg().execute(() -> {
            ReturnDecisions.Result res = null;
            String e = null;
            int status = 0;
            boolean expired = false;
            try {
                res = host.api().decideReturn(row.date, id, decision, paidDate, card, orig, notes, today);
            } catch (ApiClient.ApiException ex) {
                expired = ex.status == 401;
                status = ex.status;
                e = ex.getMessage();
            } catch (Exception ex) {
                e = null;
            }
            final ReturnDecisions.Result r = res;
            final String fe = e;
            final int fs = status;
            final boolean fx = expired;
            host.ui().post(() -> {
                S.pending = null;
                if (fx) { dlg.dismiss(); host.onSessionExpired(); return; }
                if (r != null) {
                    ReturnDecisions.Decision d = r.decision != null ? r.decision
                            : ReturnDecisions.parseDecision(localJson(decision, paidDate, card, orig, notes), id);
                    if (d != null) S.local.put(id, d);
                    S.msg = ReturnDecisions.successMessage(title, decision, r, "Return Bot");
                    S.err = "";
                    dlg.dismiss();
                    Toast.makeText(ctx, ReturnDecisions.PAID.equals(decision) ? "Marked paid" : "Archived", Toast.LENGTH_SHORT).show();
                    host.rerender(row.key);
                    host.refresh();
                } else {
                    // Failure: the card stays in the open list; the dialog stays open to retry.
                    S.msg = "";
                    S.err = ReturnDecisions.errorMessage(title, decision, fs, fe);
                    errView.setText(S.err);
                    errView.setVisibility(View.VISIBLE);
                    save.setText(label);
                    setSaveEnabled(save, true);
                    host.rerender(row.key);
                }
            });
        });
    }

    private static JSONObject localJson(String decision, String paidDate, String card, boolean orig, String notes) {
        try {
            return new JSONObject().put("decision", decision).put("paid_date", paidDate == null ? JSONObject.NULL : paidDate)
                    .put("card", card == null || card.trim().isEmpty() ? JSONObject.NULL : card.trim())
                    .put("original_payment_method", orig)
                    .put("notes", notes == null || notes.trim().isEmpty() ? JSONObject.NULL : notes.trim())
                    .put("status", "open");
        } catch (Exception e) {
            return null;
        }
    }

    /** Clears a stale success / error line (e.g. when another lane opens). */
    public static void clearMessages() {
        S.msg = "";
        S.err = "";
    }
}
