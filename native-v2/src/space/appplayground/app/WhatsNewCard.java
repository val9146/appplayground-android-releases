package space.appplayground.app;

import android.content.Context;
import android.graphics.Color;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.List;

/**
 * PB-373: "What's New" card + "Clear New" for every lane screen (web client.js wnCard /
 * wnHead). Same United Day / Light look as ReportKit: white cards, 1 px slate borders around
 * every row, sky accent. Data comes from GET /api/:lane whats_new (Models.parseWhatsNew);
 * Clear New calls POST /api/:lane/read-all (ApiClient.markAllRead).
 */
final class WhatsNewCard {
    private WhatsNewCard() {}

    interface Actions {
        void onOpen(Models.ReportRow row);
        void onClear();
    }

    private static final int SKY_LINE = 0xFFBAE6FD;
    private static final int SKY_BG = 0xFFF0F9FF;
    private static final int SKY_INK = 0xFF0369A1;

    private static int dp(Context c, float v) { return UiKit.dp(c, v); }

    /** "N new" pill (web .wn-count). */
    static TextView countPill(Context ctx, int n) {
        TextView tv = ReportKit.text(ctx, Models.fmtNum(n, 0) + " new", 12, SKY_INK, true);
        tv.setSingleLine(true);
        tv.setBackground(UiKit.roundRect(SKY_BG, SKY_LINE, dp(ctx, 1), dp(ctx, 12)));
        tv.setPadding(dp(ctx, 9), dp(ctx, 3), dp(ctx, 9), dp(ctx, 3));
        tv.setContentDescription(n + " new reports");
        return tv;
    }

    /** Top-bar strip: "N new" pill + Clear New button; null when nothing is new. */
    static View headerStrip(Context ctx, int n, boolean busy, final Actions a) {
        if (n <= 0) return null;
        LinearLayout row = ReportKit.hbox(ctx);
        row.addView(countPill(ctx, n));
        TextView clear = ReportKit.button(ctx, busy ? "Clearing…" : "Clear New", false);
        clear.setMinHeight(dp(ctx, 34));
        clear.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 6));
        clear.setEnabled(!busy);
        clear.setContentDescription("Clear new reports");
        clear.setOnClickListener(v -> { if (!busy) a.onClear(); });
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        lp.setMargins(dp(ctx, 6), 0, dp(ctx, 6), 0);
        row.addView(clear, lp);
        return row;
    }

    /** The card, or null when there is nothing to show. */
    static View build(Context ctx, List<Models.WhatsNew> list, List<Models.ReportRow> rows,
                      Models.ReportRow current, boolean busy, final Actions a) {
        if (list == null || list.isEmpty()) return null;
        int n = Models.unreadOthers(rows, current);
        LinearLayout card = ReportKit.card(ctx);
        card.setBackground(UiKit.roundRect(Color.WHITE, SKY_LINE, dp(ctx, 1), dp(ctx, 16)));

        LinearLayout head = ReportKit.hbox(ctx);
        LinearLayout left = ReportKit.vbox(ctx);
        left.addView(ReportKit.eyebrow(ctx, n > 0 ? Models.fmtNum(n, 0) + " new" : "Recent changes", SKY_INK));
        TextView h = ReportKit.title(ctx, "What's New");
        h.setPadding(0, dp(ctx, 2), 0, 0);
        left.addView(h);
        head.addView(left, ReportKit.weight(1f));
        TextView clear = ReportKit.button(ctx, busy ? "Clearing…" : n > 0 ? "Clear New" : "Dismiss", false);
        clear.setEnabled(!busy);
        clear.setOnClickListener(v -> { if (!busy) a.onClear(); });
        head.addView(clear);
        card.addView(head);

        for (Models.WhatsNew e : list) {
            final Models.ReportRow r = Models.rowForKey(rows, e.key);
            boolean here = r != null && current != null && r.key.equals(current.key);
            boolean isNew = r != null && r.unread && !here;
            card.addView(entry(ctx, e, r, here, isNew, a), ReportKit.top(ctx, 10));
        }
        return card;
    }

    private static View entry(Context ctx, Models.WhatsNew e, final Models.ReportRow r, boolean here, boolean isNew,
                              final Actions a) {
        LinearLayout box = ReportKit.vbox(ctx);
        box.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.LINE, dp(ctx, 1), dp(ctx, 12)));
        box.setPadding(dp(ctx, 12), dp(ctx, 10), dp(ctx, 12), dp(ctx, 10));

        LinearLayout top = ReportKit.hbox(ctx);
        top.setGravity(Gravity.TOP);
        LinearLayout col = ReportKit.vbox(ctx);
        LinearLayout nameRow = ReportKit.hbox(ctx);
        TextView name = ReportKit.text(ctx, e.name, 14, ReportKit.NAVY, true);
        nameRow.addView(name, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        col.addView(nameRow);
        if (isNew || here) {
            TextView tag = isNew ? ReportKit.badge(ctx, "new", "sky") : ReportKit.text(ctx, "on screen", 11.5f, ReportKit.EM, true);
            LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            tlp.topMargin = dp(ctx, 2);
            col.addView(tag, tlp);
        }
        String sub = e.heading + (e.updatedCt == null || e.updatedCt.isEmpty() ? "" : " · " + e.updatedCt);
        TextView subT = ReportKit.text(ctx, sub, 12, ReportKit.MUT, false);
        subT.setPadding(0, dp(ctx, 2), 0, 0);
        col.addView(subT);
        top.addView(col, ReportKit.weight(1f));
        if (r != null && !here) {
            TextView open = ReportKit.button(ctx, "Open", false);
            open.setMinHeight(dp(ctx, 32));
            open.setPadding(dp(ctx, 12), dp(ctx, 5), dp(ctx, 12), dp(ctx, 5));
            open.setContentDescription("Open " + e.name);
            open.setOnClickListener(v -> a.onOpen(r));
            LinearLayout.LayoutParams olp = new LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
            olp.leftMargin = dp(ctx, 8);
            top.addView(open, olp);
        }
        box.addView(top);

        if (e.title != null && !e.title.isEmpty())
            box.addView(ReportKit.text(ctx, e.title, 13, ReportKit.INK, true), ReportKit.top(ctx, 6));
        if (e.summary != null && !e.summary.isEmpty())
            box.addView(ReportKit.text(ctx, e.summary, 13, ReportKit.MUT, false), ReportKit.top(ctx, 4));

        for (Models.WnSection s : e.sections) {
            box.addView(ReportKit.eyebrow(ctx, s.section, ReportKit.MUT), ReportKit.top(ctx, 8));
            LinearLayout list = ReportKit.vbox(ctx);
            list.setBackground(UiKit.roundRect(Color.WHITE, ReportKit.LINE, dp(ctx, 1), dp(ctx, 9)));
            int i = 0;
            for (Models.WnLine l : s.items) {
                if (i++ > 0) list.addView(line(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1)));
                list.addView(row(ctx, l));
            }
            if (s.more > 0) {
                if (i > 0) list.addView(line(ctx), new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, dp(ctx, 1)));
                TextView more = ReportKit.text(ctx, "…and " + Models.fmtNum(s.more, 0) + " more", 12.5f, ReportKit.MUT, false);
                more.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 6));
                list.addView(more);
            }
            box.addView(list, ReportKit.top(ctx, 4));
        }
        return box;
    }

    private static View line(Context ctx) {
        View d = new View(ctx);
        d.setBackgroundColor(ReportKit.LINE);
        return d;
    }

    private static View row(Context ctx, Models.WnLine l) {
        LinearLayout r = ReportKit.hbox(ctx);
        r.setGravity(Gravity.TOP);
        r.setPadding(dp(ctx, 10), dp(ctx, 6), dp(ctx, 10), dp(ctx, 6));
        String label = "added".equals(l.change) ? "ADDED" : "removed".equals(l.change) ? "REMOVED" : "CHANGED";
        int color = "added".equals(l.change) ? ReportKit.EM : "removed".equals(l.change) ? ReportKit.BAD : ReportKit.AMB;
        TextView tag = ReportKit.text(ctx, label, 10.5f, color, true);
        tag.setLetterSpacing(0.05f);
        tag.setMinWidth(dp(ctx, 66));
        tag.setPadding(0, dp(ctx, 1), dp(ctx, 6), 0);
        r.addView(tag);
        r.addView(ReportKit.text(ctx, Models.wnLineText(l), 13, ReportKit.INK, false), ReportKit.weight(1f));
        return r;
    }
}
