package space.appplayground.app;

import android.content.Context;
import android.graphics.Color;
import android.os.Handler;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import org.json.JSONObject;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;

/**
 * PB-297 fix1 v2.6.5: Approve / Deny on Usage Ops proposals (day/ and rolling/ usage
 * reports). Mirrors the web client (client.js propLoad / propDecide):
 *  - on open, GET .../proposals/decisions; decided proposals are hidden and the
 *    "N proposals awaiting review" sub + Proposals KPI count only the rest;
 *  - Approve / Deny POST .../proposals/decision; on success the card leaves the list
 *    with a clear status line (+ toast); on failure the card stays with an error line.
 * State is kept per report path for the process lifetime, so background refreshes and
 * report switches never bring a decided card back; reopening reloads from the server.
 * All network calls run on the background executor; results post to the UI thread,
 * then the detail screen is re-rendered (scroll kept) through Host.rerender().
 */
public final class ProposalPanel {

    public interface Host {
        ApiClient api();
        ExecutorService bg();
        Handler ui();
        void onSessionExpired();
        /** Re-render the shown report detail (keeping scroll) if it is still {@code key}. */
        void rerender(String key);
    }

    /** Minimum gap between automatic decision reloads for the same report. */
    static final long RELOAD_MS = 15_000L;

    private static final class State {
        Set<String> decided = null; // null = not loaded yet
        final Map<String, String> pending = new HashMap<>(); // id -> decision in flight
        String msg = "";
        String err = "";
        boolean loading = false;
        long lastLoad = 0;
    }

    private static final Map<String, State> STATES = new HashMap<>();

    private ProposalPanel() {}

    private static State state(String key) {
        State s = STATES.get(key);
        if (s == null) { s = new State(); STATES.put(key, s); }
        return s;
    }

    /** True when this report can take decisions (and the host can send them). */
    public static boolean enabled(Host host, Models.ReportRow row) {
        return host != null && row != null && ProposalId.basePath("usage", row.key) != null;
    }

    /** Proposals still awaiting review (decided ones removed); all of them while not loaded. */
    public static List<JSONObject> active(Host host, Models.ReportRow row, List<JSONObject> props) {
        if (!enabled(host, row)) return props;
        State s = state(row.key);
        if (s.decided == null) return props;
        List<JSONObject> out = new ArrayList<>();
        for (JSONObject p : props) {
            if (s.decided.contains(ProposalId.of(p))) continue;
            out.add(p);
        }
        return out;
    }

    /** Whether decisions for this report are known yet (decided ids loaded or failed). */
    public static boolean ready(Host host, Models.ReportRow row) {
        return !enabled(host, row) || state(row.key).decided != null;
    }

    /** Called on every render of a usage report: (re)load decisions when stale. */
    public static void mount(Host host, Models.ReportRow row) {
        if (!enabled(host, row)) return;
        State s = state(row.key);
        if (s.loading) return;
        if (s.decided != null && System.currentTimeMillis() - s.lastLoad < RELOAD_MS) return;
        load(host, row.key);
    }

    private static void load(final Host host, final String key) {
        final State s = state(key);
        s.loading = true;
        host.bg().execute(() -> {
            Set<String> res = null;
            String e = null;
            boolean expired = false;
            try {
                res = host.api().listProposalDecisions(key);
            } catch (ApiClient.ApiException ex) {
                expired = ex.status == 401;
                e = ex.getMessage();
            } catch (Exception ex) {
                e = "Check your connection.";
            }
            final Set<String> r = res;
            final String fe = e;
            final boolean fx = expired;
            host.ui().post(() -> {
                s.loading = false;
                s.lastLoad = System.currentTimeMillis();
                if (fx) { host.onSessionExpired(); return; }
                if (r != null) {
                    Set<String> merged = new HashSet<>(r);
                    // Keep locally confirmed decisions even if a stale list raced them.
                    if (s.decided != null) merged.addAll(s.decided);
                    s.decided = merged;
                    if (s.err.startsWith("Could not load")) s.err = "";
                } else {
                    if (s.decided == null) s.decided = new HashSet<>();
                    s.err = "Could not load proposal decisions. " + (fe == null || fe.isEmpty() ? "" : fe);
                }
                host.rerender(key);
            });
        });
    }

    private static void decide(final Context ctx, final Host host, final String key, final String id,
                                final String title, final String decision) {
        final State s = state(key);
        if (s.pending.containsKey(id) || (s.decided != null && s.decided.contains(id))) return;
        s.pending.put(id, decision);
        s.err = "";
        s.msg = "";
        host.rerender(key);
        host.bg().execute(() -> {
            ProposalId.Result res = null;
            String e = null;
            int status = 0;
            boolean expired = false;
            try {
                res = host.api().decideProposal(key, id, decision);
            } catch (ApiClient.ApiException ex) {
                expired = ex.status == 401;
                status = ex.status;
                e = ex.getMessage();
            } catch (Exception ex) {
                e = null;
            }
            final ProposalId.Result r = res;
            final String fe = e;
            final int fs = status;
            final boolean fx = expired;
            host.ui().post(() -> {
                s.pending.remove(id);
                if (fx) { host.onSessionExpired(); return; }
                if (r != null) {
                    if (s.decided == null) s.decided = new HashSet<>();
                    s.decided.add(id);
                    if (!r.proposalId.isEmpty()) s.decided.add(r.proposalId);
                    s.msg = ProposalId.successMessage(title, decision, r);
                    s.err = "";
                    Toast.makeText(ctx, "approve".equals(decision) ? "Proposal approved" : "Proposal denied",
                            Toast.LENGTH_SHORT).show();
                } else {
                    s.msg = "";
                    s.err = ProposalId.errorMessage(title, decision, fs, fe);
                }
                host.rerender(key);
            });
        });
    }

    // ---- rendering -------------------------------------------------------------------

    /** Sub line of the Proposals section. */
    public static String sub(Host host, Models.ReportRow row, List<JSONObject> props) {
        if (!enabled(host, row)) return ReportKit.items(props.size(), "proposal");
        return ProposalId.awaiting(active(host, row, props).size());
    }

    /** Status line + (when ready) one card per active proposal, each with Approve / Deny. */
    public static void fill(Context ctx, LinearLayout section, Host host, Models.ReportRow row,
                            List<JSONObject> props, CardFactory cards) {
        if (!enabled(host, row)) {
            for (int i = 0; i < props.size(); i++)
                section.addView(cards.card(props.get(i), i + 1, null), ReportKit.top(ctx, 10));
            return;
        }
        State s = state(row.key);
        String line = !s.err.isEmpty() ? s.err : s.msg;
        if (!line.isEmpty()) {
            TextView st = ReportKit.text(ctx, line, 13, !s.err.isEmpty() ? 0xFFB91C1C : ReportKit.BLUE, !s.err.isEmpty());
            st.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            section.addView(st, ReportKit.top(ctx, 8));
        }
        if (s.decided == null) {
            section.addView(empty(ctx, "Loading proposals\u2026", false), ReportKit.top(ctx, 10));
            return;
        }
        List<JSONObject> act = active(host, row, props);
        if (act.isEmpty()) {
            section.addView(empty(ctx, "No proposals awaiting review", true), ReportKit.top(ctx, 10));
            return;
        }
        for (JSONObject p : act) {
            int rank = props.indexOf(p) + 1;
            section.addView(cards.card(p, rank, actions(ctx, host, row.key, p)), ReportKit.top(ctx, 10));
        }
    }

    public interface CardFactory {
        /** Proposal card; {@code actions} (may be null) goes at the bottom. */
        View card(JSONObject p, int rank, View actions);
    }

    private static View empty(Context ctx, String s, boolean boxed) {
        TextView t = ReportKit.text(ctx, s, 13, ReportKit.MUT2, false);
        t.setGravity(Gravity.CENTER);
        if (boxed) {
            t.setBackground(UiKit.roundRect(ReportKit.ROW_ALT, 0xFFCBD5E1, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
            int p = UiKit.dp(ctx, 14);
            t.setPadding(p, p, p, p);
        }
        return t;
    }

    static String title(JSONObject p) {
        return ReportDesign.blank(p.opt("proposal")) ? "Proposal" : DisplayText.cleanString(p.optString("proposal"));
    }

    /** Approve (filled United blue) + Deny (white, slate outline): equal width, >= 44dp, 12dp radius. */
    static View actions(final Context ctx, final Host host, final String key, final JSONObject p) {
        final String id = ProposalId.of(p);
        final String title = title(p);
        LinearLayout row = ReportKit.hbox(ctx);
        row.setGravity(Gravity.CENTER_VERTICAL);
        String busy = state(key).pending.get(id);
        TextView ok = button(ctx, "approve".equals(busy) ? "Approving\u2026" : "Approve", true);
        TextView no = button(ctx, "deny".equals(busy) ? "Denying\u2026" : "Deny", false);
        if (busy != null) {
            for (TextView t : new TextView[]{ok, no}) { t.setEnabled(false); t.setClickable(false); t.setAlpha(0.6f); }
        }
        ok.setContentDescription("Approve proposal: " + title);
        no.setContentDescription("Deny proposal: " + title);
        ok.setOnClickListener(v -> decide(ctx, host, key, id, title, "approve"));
        no.setOnClickListener(v -> decide(ctx, host, key, id, title, "deny"));
        LinearLayout.LayoutParams a = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        LinearLayout.LayoutParams b = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
        b.leftMargin = UiKit.dp(ctx, 8);
        row.addView(ok, a);
        row.addView(no, b);
        return row;
    }

    private static TextView button(Context ctx, String s, boolean primary) {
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
}
