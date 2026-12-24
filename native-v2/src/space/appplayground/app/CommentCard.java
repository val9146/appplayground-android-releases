package space.appplayground.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.text.Editable;
import android.text.InputFilter;
import android.text.InputType;
import android.text.TextWatcher;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.view.inputmethod.InputMethodManager;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;

/**
 * PB-291 v2.6.3: universal "Comment / Request Bot Update" card, appended to the bottom
 * of every report screen (stock and the United ledger included). United Day / Light
 * look. Comments are stored per report on the server and reach the lane's bot through
 * MCP (list_comments / open_comments / resolve_comment).
 *
 * Draft safety: MainActivity rebuilds report screens on refresh. While the same report
 * is shown, the SAME card view is moved into the new screen (text, caret and focus are
 * never rebuilt), and every draft is also kept per report in DRAFTS, so typed text
 * survives background refreshes, report switches and failed sends.
 * All network calls run on the background executor; results post to the UI thread.
 */
public final class CommentCard {

    public interface Host {
        ApiClient api();
        ExecutorService bg();
        Handler ui();
        void onSessionExpired();
        /** False while the app is in the background (no comment polling then). */
        boolean isForeground();
    }

    /** Drafts per comment path (process lifetime). */
    private static final Map<String, String> DRAFTS = new HashMap<>();

    public final String lane;
    public final String key;
    public final String path;
    private final Context ctx;
    private final Host host;

    private final LinearLayout root;
    private final TextView countPill;
    private final LinearLayout listBox;
    private final EditText input;
    private final TextView lenText;
    private final TextView status;
    private final Button send;

    private List<Comments.Comment> list = null; // null = not loaded yet
    private String loadErr = "";
    private String err = "";
    private String sent = "";
    private boolean busy = false;
    private boolean loading = false;
    private boolean reloadPending = false;
    private long lastLoad = 0;
    private boolean disposed = false;

    /** Card for a report, or null when the report key cannot take comments. */
    public static CommentCard create(Context ctx, Host host, String lane, Models.ReportRow row) {
        if (row == null) return null;
        String p = Comments.path(lane, row.key);
        if (p == null) return null;
        return new CommentCard(ctx, host, lane, row.key, p);
    }

    private CommentCard(Context ctx, Host host, String lane, String key, String path) {
        this.ctx = ctx;
        this.host = host;
        this.lane = lane;
        this.key = key;
        this.path = path;
        String bot = Comments.botName(lane);

        root = ReportKit.vbox(ctx);
        root.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.LINE, dp(1), dp(16)));
        root.setPadding(dp(16), dp(14), dp(16), dp(14));
        root.setContentDescription("Comment / Request Bot Update for " + bot);

        // Header: eyebrow + title + "For <Bot> on <report>", count pill on the right.
        LinearLayout head = ReportKit.hbox(ctx);
        head.setGravity(Gravity.TOP);
        LinearLayout titles = ReportKit.vbox(ctx);
        TextView eb = text("OWNER REQUESTS · SENT VIA MCP", 10f, ReportKit.BLUE, true);
        eb.setLetterSpacing(0.07f);
        titles.addView(eb);
        TextView h = text("Comment / Request Bot Update", 16.5f, ReportKit.NAVY, true);
        h.setPadding(0, dp(3), 0, 0);
        titles.addView(h);
        String rep = Comments.reportLabel(lane, key);
        TextView sub = text("For " + bot + (rep.isEmpty() ? "" : " on " + rep), 12.5f, ReportKit.MUT, false);
        sub.setPadding(0, dp(3), 0, 0);
        titles.addView(sub);
        head.addView(titles, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        countPill = text("", 11f, ReportKit.NAVY, true);
        countPill.setBackground(UiKit.roundRect(ReportKit.BG2, ReportKit.LINE, dp(1), dp(12)));
        countPill.setPadding(dp(9), dp(4), dp(9), dp(4));
        countPill.setVisibility(View.GONE);
        LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        cp.leftMargin = dp(10);
        head.addView(countPill, cp);
        root.addView(head);

        // Comment list
        listBox = ReportKit.vbox(ctx);
        listBox.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        root.addView(listBox, UiKit.matchWrap(dp(12)));

        // Input
        input = new EditText(ctx);
        input.setHint("Ask " + bot + " to fix, add or update something in this report…");
        input.setHintTextColor(0xFF8399A0);
        input.setTextColor(ReportKit.INK);
        input.setTextSize(TypedValue.COMPLEX_UNIT_SP, 14.5f);
        input.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_MULTI_LINE
                | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        input.setSingleLine(false);
        input.setMinLines(3);
        input.setMaxLines(8);
        input.setGravity(Gravity.TOP | Gravity.START);
        input.setFilters(new InputFilter[]{new InputFilter.LengthFilter(Comments.MAX + 200)});
        input.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.PILL_LINE, dp(1.2f), dp(12)));
        input.setPadding(dp(13), dp(11), dp(13), dp(11));
        input.setContentDescription("Comment for " + bot);
        String draft = DRAFTS.get(path);
        if (draft != null) input.setText(draft);
        root.addView(input, UiKit.matchWrap(dp(12)));

        // Actions: status (sent / error) + length + Send
        LinearLayout actions = ReportKit.hbox(ctx);
        actions.setPadding(0, dp(8), 0, 0);
        LinearLayout st = ReportKit.vbox(ctx);
        status = text("", 12.5f, ReportKit.EM, true);
        status.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
        st.addView(status);
        lenText = text("", 11f, ReportKit.MUT2, false);
        st.addView(lenText);
        actions.addView(st, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        send = UiKit.primaryButton(ctx, "Send");
        send.setContentDescription("Send comment to " + bot);
        send.setMinWidth(dp(96));
        send.setOnClickListener(v -> doSend());
        LinearLayout.LayoutParams sp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        sp.leftMargin = dp(10);
        actions.addView(send, sp);
        root.addView(actions, UiKit.matchWrap(0));

        input.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void onTextChanged(CharSequence s, int a, int b, int c) {}
            @Override public void afterTextChanged(Editable s) {
                String t = s.toString();
                if (t.isEmpty()) DRAFTS.remove(CommentCard.this.path);
                else DRAFTS.put(CommentCard.this.path, t);
                if (!err.isEmpty() && Comments.validate(t) == null && !busy) { err = ""; paintStatus(); }
                paintLen();
            }
        });

        paintList();
        paintStatus();
        paintLen();
        load();
        scheduleTick();
    }

    private final Runnable tick = new Runnable() {
        @Override public void run() {
            if (disposed) return;
            if (host.isForeground() && root.isAttachedToWindow()
                    && System.currentTimeMillis() - lastLoad >= Comments.REFRESH_MS) load();
            scheduleTick();
        }
    };

    private void scheduleTick() {
        if (!disposed) host.ui().postDelayed(tick, Comments.REFRESH_MS);
    }

    public View view() { return root; }

    /** True when this card belongs to the given report. */
    public boolean isFor(String lane, Models.ReportRow row) {
        return !disposed && row != null && this.lane.equals(lane) && path.equals(Comments.path(lane, row.key));
    }

    /**
     * Moves the card into a freshly built screen, keeping text, caret and focus, and
     * refreshes the list when it is older than Comments.REFRESH_MS.
     */
    public void attachTo(ViewGroup parent, ViewGroup.LayoutParams lp) {
        boolean hadFocus = input.hasFocus();
        int selStart = input.getSelectionStart(), selEnd = input.getSelectionEnd();
        ViewParent old = root.getParent();
        if (old instanceof ViewGroup) ((ViewGroup) old).removeView(root);
        if (lp != null) parent.addView(root, lp);
        else parent.addView(root);
        if (hadFocus) {
            input.requestFocus();
            int len = input.length();
            if (selStart >= 0 && selEnd >= 0 && selStart <= len && selEnd <= len) input.setSelection(selStart, selEnd);
            input.post(() -> {
                InputMethodManager imm = (InputMethodManager) ctx.getSystemService(Context.INPUT_METHOD_SERVICE);
                if (imm != null && input.hasFocus()) imm.showSoftInput(input, 0);
            });
        }
        if (System.currentTimeMillis() - lastLoad > Comments.REFRESH_MS) load();
    }

    /** Stop updating (a different report is shown). The draft stays in DRAFTS. */
    public void dispose() {
        disposed = true;
        host.ui().removeCallbacks(tick);
        ViewParent old = root.getParent();
        if (old instanceof ViewGroup) ((ViewGroup) old).removeView(root);
    }

    // ---- network ---------------------------------------------------------------------

    private void load() {
        if (disposed) return;
        if (loading) { reloadPending = true; return; }
        loading = true;
        reloadPending = false;
        final String p = path;
        host.bg().execute(() -> {
            List<Comments.Comment> res = null;
            String e = null;
            boolean expired = false;
            try {
                res = host.api().listComments(lane, key);
            } catch (ApiClient.ApiException ex) {
                expired = ex.status == 401;
                e = ex.getMessage();
            } catch (Exception ex) {
                e = "Check your connection.";
            }
            final List<Comments.Comment> r = res;
            final String fe = e;
            final boolean fx = expired;
            host.ui().post(() -> {
                loading = false;
                lastLoad = System.currentTimeMillis();
                if (fx) { host.onSessionExpired(); return; }
                if (disposed || !p.equals(path)) return;
                if (r != null) { list = r; loadErr = ""; }
                else loadErr = "Could not load comments" + (fe == null || fe.isEmpty() ? "." : ": " + fe);
                paintList();
                if (reloadPending) load();
            });
        });
    }

    private void doSend() {
        if (busy || disposed) return;
        final String text = input.getText().toString();
        sent = "";
        String v = Comments.validate(text);
        if (v != null) { err = v; paintStatus(); return; }
        busy = true;
        err = "";
        paintStatus();
        host.bg().execute(() -> {
            String e = null;
            boolean expired = false;
            try {
                host.api().addComment(lane, key, text);
            } catch (ApiClient.ApiException ex) {
                expired = ex.status == 401;
                e = ex.getMessage();
            } catch (Exception ex) {
                e = "Check your connection and try again.";
            }
            final String fe = e;
            final boolean fx = expired;
            host.ui().post(() -> {
                busy = false;
                if (fe == null) {
                    // Clear only if the user has not typed more while it was sending.
                    if (input.getText().toString().equals(text)) {
                        input.setText("");
                        DRAFTS.remove(path);
                    }
                    sent = Comments.sentLine(lane);
                    err = "";
                    lastLoad = 0;
                    load();
                } else {
                    // Never lose typed text on failure.
                    if (!DRAFTS.containsKey(path)) DRAFTS.put(path, text);
                    err = "Not sent" + (fe.isEmpty() ? "." : ": " + fe) + " Your text is kept — tap Send to retry.";
                    sent = "";
                }
                paintStatus();
                if (fx) host.onSessionExpired();
            });
        });
    }

    private void doResolve(final Comments.Comment c, final Button b) {
        if (disposed) return;
        b.setEnabled(false);
        b.setText("Resolving…");
        host.bg().execute(() -> {
            String e = null;
            boolean expired = false;
            try {
                host.api().resolveComment(lane, key, c.id, null);
            } catch (ApiClient.ApiException ex) {
                expired = ex.status == 401;
                e = ex.getMessage();
            } catch (Exception ex) {
                e = "Check your connection.";
            }
            final String fe = e;
            final boolean fx = expired;
            host.ui().post(() -> {
                if (fx) { host.onSessionExpired(); return; }
                if (fe != null) {
                    b.setEnabled(true);
                    b.setText("Mark resolved");
                    err = "Could not resolve: " + fe;
                    sent = "";
                    paintStatus();
                    return;
                }
                lastLoad = 0;
                load();
            });
        });
    }

    // ---- painting ------------------------------------------------------------------------

    private void paintLen() {
        int n = Comments.clean(input.getText().toString()).length();
        lenText.setText(n + " / " + Comments.MAX);
        lenText.setTextColor(n > Comments.MAX ? ReportKit.BAD : ReportKit.MUT2);
    }

    private void paintStatus() {
        send.setEnabled(!busy);
        send.setText(busy ? "Sending…" : "Send");
        send.setAlpha(busy ? 0.7f : 1f);
        if (!err.isEmpty()) {
            status.setText(err);
            status.setTextColor(ReportKit.BAD);
            status.setVisibility(View.VISIBLE);
        } else if (!sent.isEmpty()) {
            status.setText("✓ " + sent);
            status.setTextColor(ReportKit.EM);
            status.setVisibility(View.VISIBLE);
        } else {
            status.setText("");
            status.setVisibility(View.GONE);
        }
    }

    private void paintList() {
        listBox.removeAllViews();
        if (list == null) {
            listBox.addView(text(loadErr.isEmpty() ? "Loading comments…" : loadErr, 12.5f,
                    loadErr.isEmpty() ? ReportKit.MUT2 : ReportKit.BAD, false));
            countPill.setVisibility(View.GONE);
            return;
        }
        countPill.setText(Comments.countLine(list));
        countPill.setVisibility(View.VISIBLE);
        if (!loadErr.isEmpty()) {
            TextView le = text(loadErr, 12f, ReportKit.BAD, false);
            listBox.addView(le, UiKit.matchWrap(0));
        }
        if (list.isEmpty()) {
            TextView e = text("No comments on this report yet. Anything you send here goes to "
                    + Comments.botName(lane) + " with this report.", 12.5f, ReportKit.MUT2, false);
            e.setBackground(UiKit.roundRect(ReportKit.ROW_ALT, ReportKit.LINE, dp(1), dp(10)));
            e.setPadding(dp(12), dp(10), dp(12), dp(10));
            listBox.addView(e, UiKit.matchWrap(0));
            return;
        }
        for (int i = 0; i < list.size(); i++) {
            listBox.addView(item(list.get(i)), UiKit.matchWrap(i == 0 && loadErr.isEmpty() ? 0 : dp(8)));
        }
    }

    private View item(final Comments.Comment c) {
        boolean open = c.isOpen();
        LinearLayout box = ReportKit.vbox(ctx);
        box.setBackground(UiKit.roundRect(open ? Color.WHITE : ReportKit.ROW_ALT,
                open ? 0xFFFCD34D : ReportKit.LINE, dp(1), dp(12)));
        box.setPadding(dp(12), dp(10), dp(12), dp(10));

        LinearLayout meta = ReportKit.hbox(ctx);
        TextView pill = text(open ? "Open" : "Resolved", 10.5f, open ? 0xFF92400E : 0xFF065F46, true);
        pill.setBackground(UiKit.roundRect(open ? 0xFFFEF3C7 : 0xFFDCFCE7, Color.TRANSPARENT, 0, dp(10)));
        pill.setPadding(dp(8), dp(2), dp(8), dp(2));
        meta.addView(pill);
        TextView when = text(Comments.fmtWhen(c.createdAt), 11.5f, ReportKit.MUT2, false);
        when.setPadding(dp(8), 0, 0, 0);
        meta.addView(when, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        if (open && Comments.isId(c.id)) {
            final Button res = new Button(ctx);
            res.setText("Mark resolved");
            res.setAllCaps(false);
            res.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12);
            res.setTextColor(ReportKit.BLUE);
            res.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
            res.setBackground(UiKit.rippleCard(ctx, Color.WHITE, ReportKit.PILL_LINE, 10));
            res.setPadding(dp(10), dp(4), dp(10), dp(4));
            res.setMinHeight(dp(32));
            res.setMinimumHeight(dp(32));
            res.setStateListAnimator(null);
            res.setContentDescription("Mark comment resolved");
            res.setOnClickListener(v -> doResolve(c, res));
            meta.addView(res);
        }
        box.addView(meta);

        TextView t = text(c.text, 14f, open ? ReportKit.INK : ReportKit.MUT, false);
        t.setTextIsSelectable(true);
        t.setLineSpacing(dp(2), 1f);
        t.setPadding(0, dp(6), 0, 0);
        box.addView(t);

        if (!open) {
            String by = "Resolved by " + Comments.resolverName(lane, c)
                    + (c.resolvedAt.isEmpty() ? "" : " · " + Comments.fmtWhen(c.resolvedAt));
            TextView r = text(by, 11.5f, ReportKit.MUT2, false);
            r.setPadding(0, dp(6), 0, 0);
            box.addView(r);
            if (!c.resolutionNote.isEmpty()) {
                TextView n = text(c.resolutionNote, 12.5f, ReportKit.MUT, false);
                n.setTextIsSelectable(true);
                n.setPadding(0, dp(2), 0, 0);
                box.addView(n);
            }
        }
        box.setContentDescription((open ? "Open" : "Resolved") + " comment, " + Comments.fmtWhen(c.createdAt) + ": " + c.text);
        return box;
    }

    private TextView text(String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextColor(color);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        if (bold) t.setTypeface(Typeface.create("sans-serif-medium", Typeface.BOLD));
        return t;
    }

    private int dp(float v) { return UiKit.dp(ctx, v); }
}
