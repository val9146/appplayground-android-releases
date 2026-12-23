package space.appplayground.app;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Iterator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * PB-281 v2.6.0: native Travel Reports screen (Travel Bot), mirroring the web
 * page: "Overview & Calendar" (risk callout, interactive month calendar, day
 * detail, active / upcoming trips) and "Trip Briefs Archive" (dated briefs).
 * A brief opens as a day-by-day timeline with typed cards, checklists and
 * attachments. One accent colour (TravelModel.RISK) marks risk.
 */
public final class TravelScreen {
    private TravelScreen() {}

    public static final class State {
        public String view = "overview"; // or "archive"
        public String month;             // YYYY-MM
        public String day;               // selected YYYY-MM-DD or null
    }

    public interface Actions {
        void onView(String view);
        void onMonth(int delta);
        void onDay(String day);
        void onOpen(Models.ReportRow brief);
        void onBack();
        void onAttachment(TravelModel.Attachment a);
    }

    private static final String O = TravelModel.OVERVIEW;

    // ---- entry point -----------------------------------------------------------

    public static void render(Context ctx, LinearLayout body, List<Models.ReportRow> rows,
                              Models.ReportRow selected, State st, String today, boolean wide, Actions a) {
        if (st.month == null || st.month.length() != 7)
            st.month = (today != null && today.length() >= 7 ? today : java.time.LocalDate.now().toString()).substring(0, 7);
        if (selected != null && TravelModel.isBrief(selected)) {
            renderTrip(ctx, body, selected, a);
            return;
        }
        body.addView(segment(ctx, st, a), UiKit.matchWrap(0));
        gap(ctx, body, 12);
        if ("archive".equals(st.view)) {
            renderArchive(ctx, body, rows, a);
            return;
        }
        Models.ReportRow ov = TravelModel.latestOverview(rows);
        JSONObject o = ov != null ? ov.data : new JSONObject();
        View snap = snapshot(ctx, o.optJSONObject("source_snapshot"), false);
        if (snap != null) { body.addView(snap); gap(ctx, body, 8); }
        body.addView(riskCard(ctx, TravelModel.riskFlags(rows), "Top risk flags"), UiKit.matchWrap(0));
        gap(ctx, body, 12);
        View cal = calendar(ctx, rows, st, today, a);
        View dayPanel = st.day != null ? dayPanel(ctx, rows, st.day, a) : null;
        View tripsCard = tripCards(ctx, rows, a);
        if (wide) {
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(false);
            LinearLayout left = vbox(ctx);
            left.addView(cal, UiKit.matchWrap(0));
            if (dayPanel != null) { gap(ctx, left, 12); left.addView(dayPanel, UiKit.matchWrap(0)); }
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1.55f);
            row.addView(left, lp);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f);
            rp.leftMargin = UiKit.dp(ctx, 14);
            row.addView(tripsCard, rp);
            body.addView(row, UiKit.matchWrap(0));
        } else {
            body.addView(cal, UiKit.matchWrap(0));
            if (dayPanel != null) { gap(ctx, body, 12); body.addView(dayPanel, UiKit.matchWrap(0)); }
            gap(ctx, body, 12);
            body.addView(tripsCard, UiKit.matchWrap(0));
        }
        addIf(ctx, body, conflicts(ctx, o.optJSONArray("calendar_conflicts")));
        addIf(ctx, body, weather(ctx, o.optJSONArray("weather")));
        addIf(ctx, body, perks(ctx, o.optJSONArray("perks")));
        addIf(ctx, body, attachments(ctx, o, a));
        String notes = TravelModel.opt(o, "notes");
        if (!notes.isEmpty()) {
            LinearLayout c = ReportKit.card(ctx, 14);
            c.addView(ReportKit.title(ctx, "Notes"));
            c.addView(UiKit.bodyText(ctx, notes));
            addIf(ctx, body, c);
        }
        if (rows == null || rows.isEmpty()) {
            gap(ctx, body, 12);
            body.addView(UiKit.muted(ctx, "Waiting for Travel Bot's first report."));
        }
    }

    // ---- small view helpers ----------------------------------------------------

    private static LinearLayout vbox(Context ctx) {
        LinearLayout l = new LinearLayout(ctx);
        l.setOrientation(LinearLayout.VERTICAL);
        return l;
    }

    private static void gap(Context ctx, LinearLayout p, int dp) {
        UiKit.addGap(ctx, p, dp);
    }

    private static void addIf(Context ctx, LinearLayout body, View v) {
        if (v == null) return;
        gap(ctx, body, 12);
        body.addView(v, UiKit.matchWrap(0));
    }

    private static TextView text(Context ctx, String s, float sp, int color, boolean bold) {
        TextView t = new TextView(ctx);
        t.setText(s);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        if (bold) t.setTypeface(Typeface.DEFAULT_BOLD);
        return t;
    }

    private static TextView badge(Context ctx, String s, boolean risk) {
        TextView t = text(ctx, s, 11.5f, risk ? Color.WHITE : 0xFF35525A, true);
        t.setBackground(UiKit.roundRect(risk ? TravelModel.RISK : 0xFFEDF1F4, Color.TRANSPARENT, 0, UiKit.dp(ctx, 7)));
        t.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 3), UiKit.dp(ctx, 8), UiKit.dp(ctx, 3));
        t.setSingleLine(true);
        t.setEllipsize(TextUtils.TruncateAt.END);
        return t;
    }

    private static TextView conf(Context ctx, String code) {
        TextView t = text(ctx, "Conf " + code, 11.5f, UiKit.NAVY, true);
        t.setTypeface(Typeface.MONOSPACE, Typeface.BOLD);
        t.setBackground(UiKit.roundRect(0xFFF1F6F6, 0xFFB7D0CC, UiKit.dp(ctx, 1), UiKit.dp(ctx, 6)));
        t.setPadding(UiKit.dp(ctx, 6), UiKit.dp(ctx, 2), UiKit.dp(ctx, 6), UiKit.dp(ctx, 2));
        t.setTextIsSelectable(true);
        return t;
    }

    private static String day(String d, boolean year) {
        if (!TravelModel.isDay(d)) return d == null ? "" : d;
        java.time.LocalDate x = java.time.LocalDate.parse(d);
        String m = x.getMonth().getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US);
        return m + " " + x.getDayOfMonth() + (year ? ", " + x.getYear() : "");
    }

    /** "06:45 EST · 05:45 CT" (CT part only when the zone is not Central). */
    static String timeLine(String local, String tz, String dayDate) {
        String[] lp = TravelModel.localParts(local, dayDate);
        if (lp[1].isEmpty() && lp[0].isEmpty()) return local == null ? "" : local;
        StringBuilder sb = new StringBuilder(lp[1].isEmpty() ? day(lp[0], false) : lp[1]);
        String z = TravelModel.zoneShort(tz, lp[0].isEmpty() ? dayDate : lp[0]);
        if (!z.isEmpty()) sb.append(' ').append(z);
        String[] ct = TravelModel.toCT(local, tz, dayDate);
        if (ct != null && !TravelModel.HOME_TZ.equals(tz)) {
            sb.append(" · ").append(ct[1]).append(" CT");
            String own = lp[0].isEmpty() ? dayDate : lp[0];
            if (!ct[0].equals(own)) sb.append(' ').append(day(ct[0], false));
        }
        return sb.toString();
    }

    private static Button chipButton(Context ctx, String label, boolean active) {
        Button b = UiKit.outlineButton(ctx, label);
        if (active) {
            b.setTextColor(Color.WHITE);
            b.setBackground(UiKit.rippleCard(ctx, ReportKit.BLUE, ReportKit.BLUE, 12));
        }
        return b;
    }

    // ---- segment ------------------------------------------------------------------

    private static View segment(Context ctx, State st, Actions a) {
        LinearLayout seg = new LinearLayout(ctx);
        seg.setOrientation(LinearLayout.HORIZONTAL);
        seg.setBackground(UiKit.roundRect(ReportKit.BG2, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 22)));
        int p = UiKit.dp(ctx, 4);
        seg.setPadding(p, p, p, p);
        String[][] tabs = {{"overview", "Overview & Calendar"}, {"archive", "Trip Briefs Archive"}};
        for (int i = 0; i < tabs.length; i++) {
            final String id = tabs[i][0];
            boolean on = id.equals(st.view);
            TextView t = text(ctx, tabs[i][1], 14, on ? Color.WHITE : ReportKit.NAVY, true);
            t.setGravity(Gravity.CENTER);
            t.setSingleLine(true);
            t.setEllipsize(TextUtils.TruncateAt.END);
            t.setPadding(UiKit.dp(ctx, 8), UiKit.dp(ctx, 10), UiKit.dp(ctx, 8), UiKit.dp(ctx, 10));
            if (on) t.setBackground(UiKit.roundRect(ReportKit.BLUE, Color.TRANSPARENT, 0, UiKit.dp(ctx, 20)));
            t.setContentDescription(tabs[i][1] + (on ? ", selected" : ""));
            t.setOnClickListener(v -> a.onView(id));
            seg.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        return seg;
    }

    // ---- risk -----------------------------------------------------------------------

    static View riskCard(Context ctx, List<JSONObject> flags, String heading) {
        LinearLayout c = vbox(ctx);
        int p = UiKit.dp(ctx, 14);
        c.setPadding(p, p, p, p);
        boolean none = flags == null || flags.isEmpty();
        GradientDrawable bg = UiKit.roundRect(none ? UiKit.CARD : TravelModel.RISK_BG, none ? ReportKit.LINE : TravelModel.RISK, UiKit.dp(ctx, 1), UiKit.dp(ctx, 16));
        c.setBackground(bg);
        c.addView(UiKit.eyebrow(ctx, heading + (none ? "" : " · " + flags.size()), none ? UiKit.MUTED : TravelModel.RISK));
        if (none) {
            gap(ctx, c, 6);
            c.addView(UiKit.bodyText(ctx, "No open risk flags."));
            return c;
        }
        for (JSONObject f : flags) {
            gap(ctx, c, 8);
            LinearLayout row = new LinearLayout(ctx);
            row.setOrientation(LinearLayout.HORIZONTAL);
            String sev = TravelModel.opt(f, "severity");
            boolean high = "high".equals(sev);
            TextView s = text(ctx, sev.toUpperCase(java.util.Locale.US), 10.5f, high ? Color.WHITE : "info".equals(sev) ? UiKit.MUTED : TravelModel.RISK, true);
            s.setGravity(Gravity.CENTER);
            s.setBackground(UiKit.roundRect(high ? TravelModel.RISK : Color.WHITE, "info".equals(sev) ? UiKit.BORDER : TravelModel.RISK, UiKit.dp(ctx, 1), UiKit.dp(ctx, 6)));
            s.setPadding(UiKit.dp(ctx, 6), UiKit.dp(ctx, 3), UiKit.dp(ctx, 6), UiKit.dp(ctx, 3));
            s.setMinWidth(UiKit.dp(ctx, 60));
            row.addView(s, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT));
            LinearLayout col = vbox(ctx);
            col.setPadding(UiKit.dp(ctx, 10), 0, 0, 0);
            col.addView(text(ctx, TravelModel.opt(f, "title"), 14, UiKit.TEXT, true));
            String d = TravelModel.opt(f, "detail");
            if (!d.isEmpty()) col.addView(UiKit.muted(ctx, d));
            String meta = TravelModel.label(TravelModel.opt(f, "category"))
                    + (TravelModel.opt(f, "trip_id").isEmpty() ? "" : " · " + TravelModel.opt(f, "trip_id"))
                    + (TravelModel.opt(f, "date").isEmpty() ? "" : " · " + day(TravelModel.opt(f, "date"), false));
            TextView m = UiKit.muted(ctx, meta);
            m.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            col.addView(m);
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            c.addView(row);
        }
        return c;
    }

    private static View snapshot(Context ctx, JSONObject s, boolean dark) {
        if (s == null) return null;
        boolean stale = s.optBoolean("snapshot_stale", false);
        String note = TravelModel.opt(s, "dependency_note");
        String ts = TravelModel.opt(s, "timestamp");
        String[] ct = TravelModel.wall(TravelModel.instant(ts, null, ""), TravelModel.HOME_TZ);
        String when = ct != null ? day(ct[0], false) + " " + ct[1] + " CT" : ts;
        TextView t = text(ctx, (stale ? "Stale snapshot · " : "Snapshot · ") + when + (note.isEmpty() ? "" : " · " + note), 12.5f,
                stale ? (dark ? 0xFFFFB48A : TravelModel.RISK) : (dark ? 0xFFBAD2D2 : UiKit.MUTED), stale);
        return t;
    }

    // ---- calendar ------------------------------------------------------------------

    private static int kindColor(String k) {
        switch (k) {
            case "flight": return UiKit.NAVY;
            case "hotel": return 0xFF8A6D3B;
            case "ground": return 0xFF4C9AA6;
            case "lounge": return 0xFF9AA9AD;
            case "deadline": return 0xFFB08900;
            case "report": case "release": return 0xFF2D6B5F;
            case "conflict": case "vac": return Color.WHITE;
            default: return UiKit.MUTED;
        }
    }

    private static View dot(Context ctx, String kind) {
        View v = new View(ctx);
        boolean ring = "conflict".equals(kind) || "vac".equals(kind);
        GradientDrawable d = new GradientDrawable();
        d.setShape("deadline".equals(kind) ? GradientDrawable.RECTANGLE : GradientDrawable.OVAL);
        d.setColor(kindColor(kind));
        if (ring) d.setStroke(UiKit.dp(ctx, 1.5f), UiKit.NAVY);
        v.setBackground(d);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 7), UiKit.dp(ctx, 7));
        lp.rightMargin = UiKit.dp(ctx, 2);
        v.setLayoutParams(lp);
        return v;
    }

    static View calendar(Context ctx, List<Models.ReportRow> rows, State st, String today, Actions a) {
        TravelModel.Calendar cal = TravelModel.buildCalendar(rows, st.month);
        LinearLayout c = UiKit.card(ctx, 12);
        LinearLayout head = new LinearLayout(ctx);
        head.setOrientation(LinearLayout.HORIZONTAL);
        head.setGravity(Gravity.CENTER_VERTICAL);
        Button prev = UiKit.outlineButton(ctx, "←");
        prev.setContentDescription("Previous month");
        prev.setOnClickListener(v -> a.onMonth(-1));
        Button next = UiKit.outlineButton(ctx, "→");
        next.setContentDescription("Next month");
        next.setOnClickListener(v -> a.onMonth(1));
        Button now = UiKit.outlineButton(ctx, "Today");
        now.setOnClickListener(v -> a.onMonth(0));
        java.time.LocalDate first = java.time.LocalDate.parse(st.month + "-01");
        TextView title = ReportKit.title(ctx, first.getMonth().getDisplayName(java.time.format.TextStyle.FULL, java.util.Locale.US) + " " + first.getYear());
        title.setGravity(Gravity.CENTER);
        head.addView(prev);
        head.addView(title, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        head.addView(next);
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT);
        nlp.leftMargin = UiKit.dp(ctx, 6);
        head.addView(now, nlp);
        c.addView(head);
        gap(ctx, c, 8);
        LinearLayout wd = new LinearLayout(ctx);
        for (String s : new String[]{"S", "M", "T", "W", "T", "F", "S"}) {
            TextView t = text(ctx, s, 11.5f, UiKit.MUTED, true);
            t.setGravity(Gravity.CENTER);
            wd.addView(t, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        }
        c.addView(wd);
        int offset = TravelModel.firstWeekday(st.month);
        List<String> cells = new ArrayList<>();
        for (int i = 0; i < offset; i++) cells.add(null);
        cells.addAll(cal.days);
        while (cells.size() % 7 != 0) cells.add(null);
        Map<String, Integer> spanRow = new java.util.HashMap<>();
        for (int i = 0; i < cal.spans.size(); i++) spanRow.put(cal.spans.get(i).tripId, i % 3);
        for (int r = 0; r < cells.size(); r += 7) {
            LinearLayout week = new LinearLayout(ctx);
            week.setOrientation(LinearLayout.HORIZONTAL);
            for (int i = r; i < r + 7; i++) {
                String d = cells.get(i);
                View cell = d == null ? new View(ctx) : dayCell(ctx, cal, d, st, today, spanRow, a);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, UiKit.dp(ctx, 62), 1f);
                lp.setMargins(UiKit.dp(ctx, 1), UiKit.dp(ctx, 2), UiKit.dp(ctx, 1), 0);
                week.addView(cell, lp);
            }
            c.addView(week);
        }
        gap(ctx, c, 10);
        ViewGroup legend = UiKit.flowRow(ctx, 10, 4);
        for (String t : new String[]{"crew_pairing", "personal", "family_pass_travel"}) {
            LinearLayout item = new LinearLayout(ctx);
            item.setGravity(Gravity.CENTER_VERTICAL);
            View sw = new View(ctx);
            sw.setBackground(UiKit.roundRect(TravelModel.tripColor(t), Color.TRANSPARENT, 0, UiKit.dp(ctx, 4)));
            item.addView(sw, new LinearLayout.LayoutParams(UiKit.dp(ctx, 14), UiKit.dp(ctx, 7)));
            TextView l = UiKit.muted(ctx, " " + TravelModel.tripTypeLabel(t));
            l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            item.addView(l);
            legend.addView(item);
        }
        for (String k : new String[]{"flight", "hotel", "ground", "conflict", "deadline"}) {
            LinearLayout item = new LinearLayout(ctx);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.addView(dot(ctx, k));
            TextView l = UiKit.muted(ctx, TravelModel.label(k));
            l.setTextSize(TypedValue.COMPLEX_UNIT_SP, 11);
            item.addView(l);
            legend.addView(item);
        }
        c.addView(legend);
        return c;
    }

    private static View dayCell(Context ctx, TravelModel.Calendar cal, final String d, State st, String today,
                                Map<String, Integer> spanRow, Actions a) {
        List<TravelModel.Event> ev = cal.on(d);
        boolean sel = d.equals(st.day), isToday = d.equals(today), risk = false;
        for (TravelModel.Event e : ev) if (e.risk || ("conflict".equals(e.kind) && e.overlaps)) risk = true;
        LinearLayout cell = vbox(ctx);
        cell.setPadding(0, UiKit.dp(ctx, 3), 0, UiKit.dp(ctx, 3));
        cell.setBackground(UiKit.rippleCard(ctx, sel ? Color.WHITE : 0xFFF7FAF9, sel ? UiKit.NAVY : (risk ? TravelModel.RISK : Color.TRANSPARENT), 9));
        TextView n = text(ctx, String.valueOf(Integer.parseInt(d.substring(8))), 12, isToday ? Color.WHITE : UiKit.TEXT, true);
        n.setGravity(Gravity.CENTER);
        if (isToday) n.setBackground(UiKit.roundRect(UiKit.NAVY, Color.TRANSPARENT, 0, UiKit.dp(ctx, 10)));
        LinearLayout.LayoutParams nlp = new LinearLayout.LayoutParams(UiKit.dp(ctx, 20), UiKit.dp(ctx, 20));
        nlp.leftMargin = UiKit.dp(ctx, 3);
        cell.addView(n, nlp);
        // Up to three trip span bars (fixed rows), rounded at trip start / end.
        FrameLayout bars = new FrameLayout(ctx);
        for (TravelModel.Span s : cal.spansOn(d)) {
            Integer row = spanRow.get(s.tripId);
            int r = row == null ? 0 : row;
            View bar = new View(ctx);
            boolean start = d.equals(s.start), end = d.equals(s.end);
            GradientDrawable g = new GradientDrawable();
            g.setColor(TravelModel.tripColor(s.tripType));
            float rad = UiKit.dp(ctx, 3);
            g.setCornerRadii(new float[]{start ? rad : 0, start ? rad : 0, end ? rad : 0, end ? rad : 0,
                    end ? rad : 0, end ? rad : 0, start ? rad : 0, start ? rad : 0});
            bar.setBackground(g);
            FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 5));
            lp.topMargin = UiKit.dp(ctx, 7) * r;
            lp.leftMargin = start ? UiKit.dp(ctx, 3) : 0;
            lp.rightMargin = end ? UiKit.dp(ctx, 3) : 0;
            bars.addView(bar, lp);
        }
        cell.addView(bars, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, UiKit.dp(ctx, 19)));
        LinearLayout dots = new LinearLayout(ctx);
        dots.setPadding(UiKit.dp(ctx, 3), 0, 0, 0);
        Set<String> kinds = new LinkedHashSet<>();
        for (TravelModel.Event e : ev) kinds.add(e.kind);
        int shown = 0;
        for (String k : kinds) {
            if (shown++ >= 4) break;
            dots.addView(dot(ctx, k));
        }
        cell.addView(dots);
        cell.setContentDescription(day(d, true) + ", " + ev.size() + (ev.size() == 1 ? " item" : " items") + (risk ? ", risk" : ""));
        cell.setOnClickListener(v -> a.onDay(d));
        return cell;
    }

    static View dayPanel(Context ctx, List<Models.ReportRow> rows, String d, Actions a) {
        TravelModel.Calendar cal = TravelModel.buildCalendar(rows, d.substring(0, 7));
        Map<String, Models.ReportRow> briefs = TravelModel.latestBriefs(rows);
        LinearLayout c = ReportKit.card(ctx, 14);
        LinearLayout head = new LinearLayout(ctx);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout tc = vbox(ctx);
        tc.addView(UiKit.eyebrow(ctx, "Day detail", UiKit.GREEN));
        tc.addView(ReportKit.title(ctx, day(d, true)));
        head.addView(tc, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button close = UiKit.outlineButton(ctx, "Close");
        close.setOnClickListener(v -> a.onDay(null));
        head.addView(close);
        c.addView(head);
        List<TravelModel.Span> spans = cal.spansOn(d);
        if (!spans.isEmpty()) {
            gap(ctx, c, 8);
            ViewGroup trips = UiKit.flowRow(ctx, 6, 6);
            for (TravelModel.Span s : spans) {
                final Models.ReportRow b = briefs.get(s.tripId);
                Button tb = UiKit.outlineButton(ctx, s.title + (b != null ? "  · Open brief" : ""));
                tb.setTextColor(TravelModel.tripColor(s.tripType));
                if (b != null) tb.setOnClickListener(v -> a.onOpen(b));
                else tb.setEnabled(false);
                trips.addView(tb);
            }
            c.addView(trips);
        }
        List<TravelModel.Event> ev = cal.on(d);
        if (ev.isEmpty()) {
            gap(ctx, c, 8);
            c.addView(UiKit.muted(ctx, "Nothing scheduled on this day."));
        }
        for (TravelModel.Event e : ev) {
            gap(ctx, c, 6);
            c.addView(eventLine(ctx, e), UiKit.matchWrap(0));
        }
        return c;
    }

    private static String kindName(String k) {
        switch (k) {
            case "vac": return "VAC";
            case "ground": return "Ground";
            default: return TravelModel.label(k);
        }
    }

    static View eventLine(Context ctx, TravelModel.Event e) {
        boolean risk = e.risk || ("conflict".equals(e.kind) && e.overlaps);
        LinearLayout row = vbox(ctx);
        row.setPadding(UiKit.dp(ctx, risk ? 9 : 0), UiKit.dp(ctx, 8), 0, UiKit.dp(ctx, 6));
        if (risk) row.setBackground(stripe(ctx, TravelModel.RISK));
        String when;
        if (!e.timeLocal.isEmpty()) {
            if ("conflict".equals(e.kind) || "vac".equals(e.kind)) when = e.timeLocal + " CT";
            else {
                String z = TravelModel.zoneShort(e.tz, e.date);
                when = e.timeLocal + (z.isEmpty() ? "" : " " + z);
                if (e.ct != null && !e.tz.isEmpty() && !TravelModel.HOME_TZ.equals(e.tz)) when += " · " + e.ct[1] + " CT";
            }
        } else when = "hotel".equals(e.kind) && "stay".equals(e.role) ? "Overnight" : "All day";
        TextView k = UiKit.eyebrow(ctx, kindName(e.kind) + " · " + when, risk ? TravelModel.RISK : UiKit.MUTED);
        row.addView(k);
        row.addView(text(ctx, e.title, 14.5f, UiKit.TEXT, true));
        ViewGroup badges = UiKit.flowRow(ctx, 5, 4);
        if ("flight".equals(e.kind)) {
            if (!e.arrLocal.isEmpty()) {
                String az = TravelModel.zoneShort(e.arrTz, e.arrDate.isEmpty() ? e.date : e.arrDate);
                badges.addView(UiKit.muted(ctx, "arr " + e.arrLocal + (az.isEmpty() ? "" : " " + az) + (e.arrCt != null ? " (" + e.arrCt[1] + " CT)" : "")));
            }
            if (e.deadhead) badges.addView(badge(ctx, "Deadhead", false));
            if (e.standby) badges.addView(badge(ctx, "Standby", false));
            if (e.tight) badges.addView(badge(ctx, "Tight connection", true));
        }
        if ("hotel".equals(e.kind)) {
            badges.addView(badge(ctx, TravelModel.label(e.role), false));
            String lay = TravelModel.opt(e.item, "layover_duration");
            if (!lay.isEmpty()) badges.addView(UiKit.muted(ctx, "layover " + lay));
        }
        if ("ground".equals(e.kind)) {
            String un = TravelModel.opt(e.item, "unconfirmed_note");
            if (!un.isEmpty()) badges.addView(badge(ctx, un, true));
            String drop = TravelModel.opt(e.item, "dropoff_local");
            if (!drop.isEmpty()) badges.addView(UiKit.muted(ctx, "drop-off " + TravelModel.localParts(drop, e.date)[1]));
        }
        if ("conflict".equals(e.kind) || "vac".equals(e.kind)) {
            badges.addView(UiKit.muted(ctx, TravelModel.label(e.conflictType) + (e.calendarName.isEmpty() ? "" : " · " + e.calendarName)));
            if (e.overlaps) badges.addView(badge(ctx, "Overlaps trip", true));
        }
        if ("deadline".equals(e.kind)) badges.addView(UiKit.muted(ctx, TravelModel.label(e.deadlineType.isEmpty() ? "deadline" : e.deadlineType)));
        if ("lounge".equals(e.kind)) {
            String s = TravelModel.opt(e.item, "status");
            if (!s.isEmpty()) badges.addView(badge(ctx, TravelModel.label(s), "gap".equals(s)));
        }
        if (!e.confirmation.isEmpty()) badges.addView(conf(ctx, e.confirmation));
        if (!e.tripId.isEmpty()) badges.addView(UiKit.muted(ctx, e.tripId));
        if (badges.getChildCount() > 0) {
            gap(ctx, row, 4);
            row.addView(badges);
        }
        return row;
    }

    /** Left accent stripe background. */
    private static android.graphics.drawable.Drawable stripe(Context ctx, int color) {
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(color);
        GradientDrawable fill = new GradientDrawable();
        fill.setColor(Color.TRANSPARENT);
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{fill, bar});
        ld.setLayerWidth(1, UiKit.dp(ctx, 3));
        ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        return ld;
    }

    // ---- trips -----------------------------------------------------------------------

    static View tripCards(Context ctx, List<Models.ReportRow> rows, Actions a) {
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Active & upcoming trips"));
        int n = 0;
        for (TravelModel.Trip t : TravelModel.trips(rows)) {
            String s = t.status();
            if ("completed".equals(s) || "cancelled".equals(s)) continue;
            n++;
            gap(ctx, c, 10);
            LinearLayout tc = vbox(ctx);
            int p = UiKit.dp(ctx, 12);
            tc.setPadding(p + UiKit.dp(ctx, 4), p, p, p);
            tc.setBackground(cardWithStripe(ctx, TravelModel.tripColor(t.type())));
            LinearLayout top = new LinearLayout(ctx);
            top.setGravity(Gravity.CENTER_VERTICAL);
            TextView k = UiKit.eyebrow(ctx, TravelModel.tripTypeLabel(t.type()), TravelModel.tripColor(t.type()));
            top.addView(k, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            top.addView(UiKit.pill(ctx, TravelModel.label(s), "in_progress".equals(s) ? 1 : "changed".equals(s) ? 2 : 0));
            tc.addView(top);
            tc.addView(text(ctx, t.title(), 15, UiKit.TEXT, true));
            String rep = TravelModel.opt(t.data, "report_time");
            String repTz = TravelModel.opt(t.data, "report_tz").isEmpty()
                    ? (TravelModel.opt(t.data, "home_tz").isEmpty() ? TravelModel.HOME_TZ : TravelModel.opt(t.data, "home_tz"))
                    : TravelModel.opt(t.data, "report_tz");
            tc.addView(UiKit.muted(ctx, day(t.start(), false) + " – " + day(t.end(), false)
                    + (rep.isEmpty() ? "" : " · Report " + timeLine(rep, repTz, t.start()))));
            int high = TravelModel.highRisks(t.data);
            ViewGroup btns = UiKit.flowRow(ctx, 6, 6);
            if (high > 0) btns.addView(badge(ctx, high + " high risk", true));
            final String start = t.start();
            Button calB = UiKit.outlineButton(ctx, "Calendar");
            calB.setOnClickListener(v -> a.onDay(start));
            btns.addView(calB);
            if (t.brief != null) {
                final Models.ReportRow b = t.brief;
                Button open = UiKit.primaryButton(ctx, "Open brief");
                open.setOnClickListener(v -> a.onOpen(b));
                btns.addView(open);
            } else btns.addView(UiKit.muted(ctx, "No brief yet"));
            gap(ctx, tc, 6);
            tc.addView(btns);
            c.addView(tc, UiKit.matchWrap(0));
        }
        if (n == 0) {
            gap(ctx, c, 8);
            c.addView(UiKit.muted(ctx, "No active or upcoming trips."));
        }
        return c;
    }

    private static android.graphics.drawable.Drawable cardWithStripe(Context ctx, int color) {
        GradientDrawable base = UiKit.roundRect(UiKit.CARD, ReportKit.LINE, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12));
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(color);
        float r = UiKit.dp(ctx, 12);
        bar.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(
                new android.graphics.drawable.Drawable[]{base, bar});
        ld.setLayerWidth(1, UiKit.dp(ctx, 5));
        ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        return ld;
    }

    // ---- archive ----------------------------------------------------------------------

    static void renderArchive(Context ctx, LinearLayout body, List<Models.ReportRow> rows, Actions a) {
        List<Models.ReportRow> list = TravelModel.archive(rows);
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Trip Briefs Archive"));
        c.addView(UiKit.muted(ctx, list.size() + (list.size() == 1 ? " brief" : " briefs")));
        if (list.isEmpty()) {
            gap(ctx, c, 8);
            c.addView(UiKit.muted(ctx, "No trip briefs yet."));
        }
        String lastDate = null;
        for (final Models.ReportRow r : list) {
            if (!r.date.equals(lastDate)) {
                lastDate = r.date;
                gap(ctx, c, 12);
                c.addView(UiKit.eyebrow(ctx, day(r.date, true), UiKit.MUTED));
            }
            gap(ctx, c, 6);
            JSONObject d = r.data;
            String type = TravelModel.opt(d, "trip_type");
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            int p = UiKit.dp(ctx, 12);
            row.setPadding(p + UiKit.dp(ctx, 4), p, p, p);
            row.setBackground(cardWithStripe(ctx, TravelModel.tripColor(type)));
            LinearLayout col = vbox(ctx);
            col.addView(text(ctx, TravelModel.tripIdOf(r) + " · " + TravelModel.opt(d, "title") + (r.unread ? "  ● new" : ""), 14.5f, UiKit.TEXT, true));
            col.addView(UiKit.muted(ctx, TravelModel.tripTypeLabel(type) + " · " + day(TravelModel.opt(d, "start_date"), false)
                    + " – " + day(TravelModel.opt(d, "end_date"), false) + " · " + TravelModel.label(TravelModel.opt(d, "status"))));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            int high = TravelModel.highRisks(d);
            if (high > 0) row.addView(badge(ctx, high + " high", true));
            row.addView(text(ctx, "  →", 16, UiKit.MUTED, true));
            row.setClickable(true);
            row.setForeground(UiKit.rippleCard(ctx, Color.TRANSPARENT, Color.TRANSPARENT, 12));
            row.setContentDescription("Open brief " + TravelModel.tripIdOf(r) + " " + day(r.date, true));
            row.setOnClickListener(v -> a.onOpen(r));
            c.addView(row, UiKit.matchWrap(0));
        }
        body.addView(c, UiKit.matchWrap(0));
    }

    // ---- trip detail -----------------------------------------------------------------

    private static final List<String> TRIP_KNOWN = Arrays.asList("trip_id", "pairing_code", "title", "trip_type", "status",
            "start_date", "end_date", "home_tz", "report_time", "report_tz", "release_time", "release_tz", "source_snapshot",
            "next_hop", "summary", "risk_flags", "days", "weather", "calendar_conflicts", "perks", "book_these",
            "packing_docs", "sourced_costs", "notes", "attachments");

    static void renderTrip(Context ctx, LinearLayout body, Models.ReportRow r, Actions a) {
        JSONObject t = r.data;
        String type = TravelModel.opt(t, "trip_type");
        String home = TravelModel.opt(t, "home_tz").isEmpty() ? TravelModel.HOME_TZ : TravelModel.opt(t, "home_tz");
        LinearLayout hero = UiKit.darkHeroCard(ctx, 16);
        LinearLayout top = new LinearLayout(ctx);
        top.setGravity(Gravity.CENTER_VERTICAL);
        String code = TravelModel.opt(t, "pairing_code").isEmpty() ? TravelModel.tripIdOf(r) : TravelModel.opt(t, "pairing_code");
        TextView eb = UiKit.eyebrow(ctx, TravelModel.tripTypeLabel(type) + " · " + code, UiKit.LIME);
        top.addView(eb, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        Button back = UiKit.limeButton(ctx, "← Back");
        back.setOnClickListener(v -> a.onBack());
        top.addView(back);
        hero.addView(top);
        TextView h = text(ctx, TravelModel.opt(t, "title"), 22, Color.WHITE, true);
        hero.addView(h);
        hero.addView(text(ctx, day(TravelModel.opt(t, "start_date"), true) + " – " + day(TravelModel.opt(t, "end_date"), true)
                + " · " + TravelModel.label(TravelModel.opt(t, "status")) + " · brief " + day(r.date, false) + " · rev " + r.revision, 12.5f, 0xFFBAD2D2, false));
        ViewGroup chips = UiKit.flowRow(ctx, 6, 6);
        String rep = TravelModel.opt(t, "report_time"), rel = TravelModel.opt(t, "release_time");
        if (!rep.isEmpty()) chips.addView(heroChip(ctx, "Report " + timeLine(rep, TravelModel.opt(t, "report_tz").isEmpty() ? home : TravelModel.opt(t, "report_tz"), TravelModel.opt(t, "start_date"))));
        if (!rel.isEmpty()) chips.addView(heroChip(ctx, "Release " + timeLine(rel, TravelModel.opt(t, "release_tz").isEmpty() ? home : TravelModel.opt(t, "release_tz"), TravelModel.opt(t, "end_date"))));
        if (chips.getChildCount() > 0) { UiKit.addGap(ctx, hero, 8); hero.addView(chips); }
        String sum = TravelModel.opt(t, "summary");
        if (!sum.isEmpty()) { UiKit.addGap(ctx, hero, 8); hero.addView(text(ctx, sum, 13.5f, 0xFFDBE9E9, false)); }
        JSONObject hop = t.optJSONObject("next_hop");
        if (hop != null) {
            String ht = TravelModel.opt(hop, "title").isEmpty() ? TravelModel.opt(hop, "trip_id") : TravelModel.opt(hop, "title");
            String gapTxt = TravelModel.opt(hop, "turnaround_gap");
            UiKit.addGap(ctx, hero, 6);
            hero.addView(text(ctx, "Next: " + ht + (TravelModel.opt(hop, "start_date").isEmpty() ? "" : " · " + day(TravelModel.opt(hop, "start_date"), false))
                    + (gapTxt.isEmpty() ? "" : " · " + gapTxt), 13, 0xFFDBE9E9, false));
        }
        View snap = snapshot(ctx, t.optJSONObject("source_snapshot"), true);
        if (snap != null) { UiKit.addGap(ctx, hero, 6); hero.addView(snap); }
        body.addView(hero, UiKit.matchWrap(0));
        gap(ctx, body, 12);
        List<JSONObject> flags = TravelModel.objs(t.optJSONArray("risk_flags"));
        body.addView(riskCard(ctx, flags, "Risk flags"), UiKit.matchWrap(0));
        addIf(ctx, body, timeline(ctx, t.optJSONArray("days")));
        addIf(ctx, body, weather(ctx, t.optJSONArray("weather")));
        addIf(ctx, body, conflicts(ctx, t.optJSONArray("calendar_conflicts")));
        addIf(ctx, body, perks(ctx, t.optJSONArray("perks")));
        addIf(ctx, body, checklists(ctx, t));
        addIf(ctx, body, costs(ctx, t.optJSONObject("sourced_costs")));
        addIf(ctx, body, attachments(ctx, t, a));
        String notes = TravelModel.opt(t, "notes");
        if (!notes.isEmpty()) {
            LinearLayout c = ReportKit.card(ctx, 14);
            c.addView(ReportKit.title(ctx, "Notes"));
            c.addView(UiKit.bodyText(ctx, notes));
            addIf(ctx, body, c);
        }
        JSONObject extra = new JSONObject();
        for (Iterator<String> it = t.keys(); it.hasNext(); ) {
            String k = it.next();
            if (!TRIP_KNOWN.contains(k) && !t.isNull(k)) try { extra.put(k, t.opt(k)); } catch (Exception ignored) {}
        }
        if (extra.length() > 0) {
            LinearLayout c = ReportKit.card(ctx, 14);
            c.addView(ReportKit.title(ctx, "More"));
            GenericRenderer.renderInto(ctx, c, "more", extra, 0);
            addIf(ctx, body, c);
        }
    }

    private static TextView heroChip(Context ctx, String s) {
        TextView t = text(ctx, s, 12, Color.WHITE, false);
        t.setBackground(UiKit.roundRect(0x22FFFFFF, Color.TRANSPARENT, 0, UiKit.dp(ctx, 8)));
        t.setPadding(UiKit.dp(ctx, 9), UiKit.dp(ctx, 4), UiKit.dp(ctx, 9), UiKit.dp(ctx, 4));
        return t;
    }

    static View timeline(Context ctx, JSONArray days) {
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Timeline"));
        List<JSONObject> list = TravelModel.objs(days);
        if (list.isEmpty()) {
            gap(ctx, c, 6);
            c.addView(UiKit.muted(ctx, "No day-by-day items in this report."));
            return c;
        }
        for (JSONObject d : list) {
            gap(ctx, c, 12);
            String dd = TravelModel.opt(d, "date");
            String lbl = TravelModel.opt(d, "label");
            c.addView(text(ctx, day(dd, true) + (lbl.isEmpty() ? "" : "  ·  " + lbl), 14, UiKit.TEXT, true));
            for (JSONObject it : TravelModel.objs(d.optJSONArray("items"))) {
                View v = itemCard(ctx, it, dd);
                if (v == null) continue;
                gap(ctx, c, 6);
                c.addView(v, UiKit.matchWrap(0));
            }
        }
        return c;
    }

    private static View itemCard(Context ctx, JSONObject it, String dd) {
        String type = TravelModel.opt(it, "type");
        String kind;
        boolean risk = false;
        LinearLayout card = vbox(ctx);
        int p = UiKit.dp(ctx, 12);
        card.setPadding(p + UiKit.dp(ctx, 4), p, p, p);
        ViewGroup badges = UiKit.flowRow(ctx, 5, 4);
        String head;
        List<String> lines = new ArrayList<>();
        String confirmation = TravelModel.opt(it, "confirmation_code");
        switch (type) {
            case "flight": {
                kind = "Flight";
                Object cm = it.opt("connection_minutes");
                boolean tight = cm instanceof Number && ((Number) cm).doubleValue() < 60;
                Object rf = it.opt("risk_flag");
                risk = tight || Boolean.TRUE.equals(rf) || (rf instanceof String && !((String) rf).isEmpty());
                head = TravelModel.opt(it, "flight_number") + "  " + TravelModel.opt(it, "origin") + " → " + TravelModel.opt(it, "dest")
                        + (TravelModel.opt(it, "airline").isEmpty() ? "" : "  ·  " + TravelModel.opt(it, "airline"));
                lines.add("Departs " + TravelModel.opt(it, "origin") + "  " + timeLine(TravelModel.opt(it, "dep_local"), TravelModel.opt(it, "dep_tz"), dd));
                lines.add("Arrives " + TravelModel.opt(it, "dest") + "  " + timeLine(TravelModel.opt(it, "arr_local"), TravelModel.opt(it, "arr_tz"), dd));
                if (!TravelModel.opt(it, "position").isEmpty()) badges.addView(badge(ctx, TravelModel.opt(it, "position"), false));
                if (it.optBoolean("is_deadhead", false)) badges.addView(badge(ctx, "Deadhead", false));
                if (it.optBoolean("is_standby", false)) badges.addView(badge(ctx, "Standby", false));
                if (cm instanceof Number) badges.addView(badge(ctx, ((Number) cm).intValue() + " min connection" + (tight ? " · tight" : ""), tight));
                if (rf instanceof String && !((String) rf).isEmpty()) badges.addView(badge(ctx, (String) rf, true));
                else if (Boolean.TRUE.equals(rf) && !tight) badges.addView(badge(ctx, "Risk", true));
                break;
            }
            case "hotel_layover": {
                kind = "Hotel";
                String tz = TravelModel.opt(it, "tz");
                head = TravelModel.opt(it, "hotel_name") + "  ·  " + TravelModel.opt(it, "city");
                if (!TravelModel.opt(it, "address").isEmpty()) lines.add(TravelModel.opt(it, "address"));
                lines.add("Check-in  " + timeLine(TravelModel.opt(it, "check_in"), tz, dd));
                lines.add("Check-out  " + timeLine(TravelModel.opt(it, "check_out"), tz, dd));
                if (!TravelModel.opt(it, "layover_duration").isEmpty()) badges.addView(badge(ctx, "Layover " + TravelModel.opt(it, "layover_duration"), false));
                if (!TravelModel.opt(it, "rate_type").isEmpty()) badges.addView(badge(ctx, TravelModel.label(TravelModel.opt(it, "rate_type")), false));
                if (it.has("rate_verified") && !it.isNull("rate_verified")) {
                    boolean ok = it.optBoolean("rate_verified", false);
                    badges.addView(badge(ctx, ok ? "Rate verified" : "Rate unverified", !ok));
                    risk = !ok;
                }
                break;
            }
            case "ground_transport": {
                kind = "Ground";
                String prov = TravelModel.opt(it, "provider_or_code");
                head = TravelModel.label(TravelModel.opt(it, "mode")) + (prov.isEmpty() ? "" : "  ·  " + prov);
                String from = TravelModel.opt(it, "from"), to = TravelModel.opt(it, "to");
                lines.add("Pickup" + (from.isEmpty() ? "" : " · " + from) + "  " + timeLine(TravelModel.opt(it, "pickup_local"), TravelModel.opt(it, "pickup_tz"), dd));
                if (!TravelModel.opt(it, "dropoff_local").isEmpty()) {
                    String dtz = TravelModel.opt(it, "dropoff_tz").isEmpty() ? TravelModel.opt(it, "pickup_tz") : TravelModel.opt(it, "dropoff_tz");
                    lines.add("Drop-off" + (to.isEmpty() ? "" : " · " + to) + "  " + timeLine(TravelModel.opt(it, "dropoff_local"), dtz, dd));
                }
                String un = TravelModel.opt(it, "unconfirmed_note");
                if (!un.isEmpty()) { badges.addView(badge(ctx, un, true)); risk = true; }
                break;
            }
            case "lounge": {
                kind = "Lounge";
                String st = TravelModel.opt(it, "status");
                head = TravelModel.opt(it, "lounge_name") + "  ·  " + TravelModel.opt(it, "airport");
                if (!st.isEmpty()) badges.addView(badge(ctx, TravelModel.label(st), "gap".equals(st)));
                if (!TravelModel.opt(it, "access_method").isEmpty()) badges.addView(badge(ctx, TravelModel.opt(it, "access_method"), false));
                risk = "gap".equals(st);
                break;
            }
            case "note": {
                kind = "Note";
                head = TravelModel.opt(it, "title");
                if (!TravelModel.opt(it, "time_local").isEmpty()) lines.add(timeLine(TravelModel.opt(it, "time_local"), null, dd));
                if (!TravelModel.opt(it, "detail").isEmpty()) lines.add(TravelModel.opt(it, "detail"));
                break;
            }
            default:
                return null;
        }
        if (!confirmation.isEmpty()) badges.addView(conf(ctx, confirmation));
        int stripeColor = risk ? TravelModel.RISK : "Hotel".equals(kind) ? 0xFF8A6D3B : "Ground".equals(kind) ? 0xFF4C9AA6 : "Lounge".equals(kind) ? 0xFF9AA9AD : UiKit.NAVY;
        GradientDrawable base = UiKit.roundRect(0xFFFBFDFD, risk ? TravelModel.RISK : UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12));
        GradientDrawable bar = new GradientDrawable();
        bar.setColor(stripeColor);
        float r = UiKit.dp(ctx, 12);
        bar.setCornerRadii(new float[]{r, r, 0, 0, 0, 0, r, r});
        android.graphics.drawable.LayerDrawable ld = new android.graphics.drawable.LayerDrawable(new android.graphics.drawable.Drawable[]{base, bar});
        ld.setLayerWidth(1, UiKit.dp(ctx, 4));
        ld.setLayerGravity(1, Gravity.START | Gravity.FILL_VERTICAL);
        card.setBackground(ld);
        card.addView(UiKit.eyebrow(ctx, kind, risk ? TravelModel.RISK : UiKit.MUTED));
        card.addView(text(ctx, head, 15, UiKit.TEXT, true));
        for (String l : lines) card.addView(UiKit.bodyText(ctx, l));
        if (badges.getChildCount() > 0) {
            gap(ctx, card, 6);
            card.addView(badges);
        }
        List<String> known = new ArrayList<>(Arrays.asList("type", "flight_number", "airline", "origin", "dest", "dep_local", "dep_tz",
                "arr_local", "arr_tz", "position", "is_deadhead", "is_standby", "confirmation_code", "connection_minutes", "risk_flag",
                "city", "hotel_name", "address", "layover_duration", "check_in", "check_out", "tz", "rate_type", "rate_verified",
                "mode", "provider_or_code", "pickup_local", "pickup_tz", "dropoff_local", "dropoff_tz", "from", "to", "unconfirmed_note",
                "lounge_name", "access_method", "status", "title", "detail", "time_local"));
        JSONObject extra = new JSONObject();
        for (Iterator<String> i = it.keys(); i.hasNext(); ) {
            String k = i.next();
            if (!known.contains(k) && !it.isNull(k)) try { extra.put(k, it.opt(k)); } catch (Exception ignored) {}
        }
        if (extra.length() > 0) GenericRenderer.renderInto(ctx, card, "more", extra, 1);
        return card;
    }

    static View weather(Context ctx, JSONArray arr) {
        List<JSONObject> list = TravelModel.objs(arr);
        if (list.isEmpty()) return null;
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Weather"));
        ViewGroup grid = UiKit.flowRow(ctx, 8, 8);
        for (JSONObject w : list) {
            LinearLayout b = vbox(ctx);
            Object uf = w.opt("unusual_flag");
            boolean odd = Boolean.TRUE.equals(uf) || (uf instanceof String && !((String) uf).isEmpty());
            b.setBackground(UiKit.roundRect(UiKit.CARD, odd ? TravelModel.RISK : UiKit.BORDER, UiKit.dp(ctx, 1), UiKit.dp(ctx, 12)));
            b.setPadding(UiKit.dp(ctx, 10), UiKit.dp(ctx, 8), UiKit.dp(ctx, 10), UiKit.dp(ctx, 8));
            b.setMinimumWidth(UiKit.dp(ctx, 140));
            b.addView(UiKit.muted(ctx, TravelModel.opt(w, "city") + " · " + day(TravelModel.opt(w, "date"), false)));
            String hi = w.has("high_f") && !w.isNull("high_f") ? Math.round(w.optDouble("high_f")) + "°" : "—";
            String lo = w.has("low_f") && !w.isNull("low_f") ? Math.round(w.optDouble("low_f")) + "°F" : "—";
            b.addView(text(ctx, hi + " / " + lo, 18, UiKit.TEXT, true));
            List<String> bits = new ArrayList<>();
            for (String k : new String[]{"conditions", "wind"}) if (!TravelModel.opt(w, k).isEmpty()) bits.add(TravelModel.opt(w, k));
            if (!TravelModel.opt(w, "uv_index").isEmpty()) bits.add("UV " + TravelModel.opt(w, "uv_index"));
            if (!bits.isEmpty()) b.addView(UiKit.muted(ctx, TextUtils.join(" · ", bits)));
            if (uf instanceof String && !((String) uf).isEmpty()) b.addView(badge(ctx, (String) uf, true));
            else if (Boolean.TRUE.equals(uf)) b.addView(badge(ctx, "Unusual", true));
            if (!TravelModel.opt(w, "source").isEmpty()) b.addView(UiKit.muted(ctx, TravelModel.opt(w, "source")));
            grid.addView(b);
        }
        gap(ctx, c, 8);
        c.addView(grid);
        return c;
    }

    static View conflicts(Context ctx, JSONArray arr) {
        List<JSONObject> list = TravelModel.objs(arr);
        if (list.isEmpty()) return null;
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Calendar conflicts"));
        c.addView(UiKit.muted(ctx, "Read-only"));
        for (JSONObject x : list) {
            boolean ov = x.optBoolean("overlaps_trip", false);
            LinearLayout row = vbox(ctx);
            row.setPadding(UiKit.dp(ctx, ov ? 9 : 0), UiKit.dp(ctx, 8), 0, UiKit.dp(ctx, 4));
            if (ov) row.setBackground(stripe(ctx, TravelModel.RISK));
            String when = day(TravelModel.opt(x, "date"), false) + (TravelModel.opt(x, "end_date").isEmpty() ? "" : " – " + day(TravelModel.opt(x, "end_date"), false))
                    + (TravelModel.opt(x, "time_ct").isEmpty() ? "" : " · " + TravelModel.opt(x, "time_ct") + " CT");
            row.addView(text(ctx, when + "  ·  " + TravelModel.opt(x, "event_title"), 14, UiKit.TEXT, true));
            row.addView(UiKit.muted(ctx, TravelModel.label(TravelModel.opt(x, "conflict_type"))
                    + (TravelModel.opt(x, "calendar_name").isEmpty() ? "" : " · " + TravelModel.opt(x, "calendar_name"))
                    + (ov ? " · overlaps trip" : "")));
            c.addView(row, UiKit.matchWrap(0));
        }
        return c;
    }

    static View perks(Context ctx, JSONArray arr) {
        List<JSONObject> list = TravelModel.objs(arr);
        if (list.isEmpty()) return null;
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Perks"));
        for (JSONObject x : list) {
            String st = TravelModel.opt(x, "status");
            boolean bad = "expiring".equals(st) || "unavailable".equals(st);
            gap(ctx, c, 8);
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout col = vbox(ctx);
            col.addView(text(ctx, TravelModel.opt(x, "program"), 14, UiKit.TEXT, true));
            String sub = (TravelModel.opt(x, "expires_on").isEmpty() ? "" : "Expires " + day(TravelModel.opt(x, "expires_on"), true))
                    + (TravelModel.opt(x, "note").isEmpty() ? "" : (TravelModel.opt(x, "expires_on").isEmpty() ? "" : " · ") + TravelModel.opt(x, "note"));
            if (!sub.isEmpty()) col.addView(UiKit.muted(ctx, sub));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(badge(ctx, TravelModel.label(st), bad));
            c.addView(row);
        }
        return c;
    }

    static View checklists(Context ctx, JSONObject t) {
        List<JSONObject> book = TravelModel.objs(t.optJSONArray("book_these"));
        JSONArray pack = t.optJSONArray("packing_docs");
        if (book.isEmpty() && (pack == null || pack.length() == 0)) return null;
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Checklists"));
        if (!book.isEmpty()) {
            gap(ctx, c, 8);
            c.addView(UiKit.eyebrow(ctx, "Book these", UiKit.MUTED));
            for (JSONObject b : book) {
                List<String> bits = new ArrayList<>();
                if (b.has("verified_price") && !b.isNull("verified_price")) bits.add(Models.fmtUsd(b.optDouble("verified_price")) + " verified");
                Object rc = b.opt("rebate_check");
                if (rc instanceof String && !((String) rc).isEmpty()) bits.add((String) rc);
                else if (Boolean.TRUE.equals(rc)) bits.add("Rebate checked");
                if (!TravelModel.opt(b, "free_cancel_by").isEmpty()) bits.add("Free cancel by " + day(TravelModel.opt(b, "free_cancel_by"), false));
                if (b.has("approved") && !b.optBoolean("approved", false)) bits.add("Not approved");
                c.addView(checkRow(ctx, TravelModel.opt(b, "item"), TextUtils.join(" · ", bits), b.optBoolean("approved", false)));
            }
        }
        if (pack != null && pack.length() > 0) {
            gap(ctx, c, 10);
            c.addView(UiKit.eyebrow(ctx, "Packing & documents", UiKit.MUTED));
            for (int i = 0; i < pack.length(); i++) {
                Object v = pack.opt(i);
                if (v instanceof JSONObject) {
                    JSONObject o = (JSONObject) v;
                    c.addView(checkRow(ctx, TravelModel.opt(o, "item"), TravelModel.opt(o, "note"), o.optBoolean("done", false)));
                } else if (v instanceof String) c.addView(checkRow(ctx, (String) v, "", false));
            }
        }
        return c;
    }

    private static View checkRow(Context ctx, String item, String sub, boolean done) {
        LinearLayout row = new LinearLayout(ctx);
        row.setPadding(0, UiKit.dp(ctx, 6), 0, 0);
        TextView box = text(ctx, done ? "✓" : "", 12, Color.WHITE, true);
        box.setGravity(Gravity.CENTER);
        box.setBackground(UiKit.roundRect(done ? UiKit.GREEN : Color.WHITE, done ? UiKit.GREEN : 0xFF9FB6B6, UiKit.dp(ctx, 2), UiKit.dp(ctx, 5)));
        row.addView(box, new LinearLayout.LayoutParams(UiKit.dp(ctx, 20), UiKit.dp(ctx, 20)));
        LinearLayout col = vbox(ctx);
        col.setPadding(UiKit.dp(ctx, 10), 0, 0, 0);
        TextView t = text(ctx, item, 14, done ? UiKit.MUTED : UiKit.TEXT, true);
        if (done) t.setPaintFlags(t.getPaintFlags() | android.graphics.Paint.STRIKE_THRU_TEXT_FLAG);
        col.addView(t);
        if (sub != null && !sub.isEmpty()) col.addView(UiKit.muted(ctx, sub));
        row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
        row.setContentDescription((done ? "Done: " : "To do: ") + item);
        return row;
    }

    static View costs(Context ctx, JSONObject c0) {
        if (c0 == null) return null;
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Sourced costs"));
        if (c0.has("estimated_total") && !c0.isNull("estimated_total"))
            c.addView(text(ctx, Models.fmtUsd(c0.optDouble("estimated_total")), 22, UiKit.TEXT, true));
        for (JSONObject li : TravelModel.objs(c0.optJSONArray("line_items"))) {
            LinearLayout row = new LinearLayout(ctx);
            row.setPadding(0, UiKit.dp(ctx, 6), 0, 0);
            row.addView(UiKit.bodyText(ctx, TravelModel.opt(li, "label") + (li.has("verified") && !li.optBoolean("verified", true) ? " (unverified)" : "")),
                    new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            row.addView(text(ctx, Models.fmtUsd(li.optDouble("amount", 0)), 14, UiKit.TEXT, true));
            c.addView(row);
        }
        return c;
    }

    static View attachments(Context ctx, JSONObject data, Actions a) {
        List<TravelModel.Attachment> list = TravelModel.attachments(data);
        if (list.isEmpty()) return null;
        LinearLayout c = ReportKit.card(ctx, 14);
        c.addView(ReportKit.title(ctx, "Attachments"));
        for (final TravelModel.Attachment f : list) {
            gap(ctx, c, 8);
            LinearLayout row = new LinearLayout(ctx);
            row.setGravity(Gravity.CENTER_VERTICAL);
            LinearLayout col = vbox(ctx);
            col.addView(text(ctx, f.label.isEmpty() ? f.filename : f.label, 14, UiKit.TEXT, true));
            col.addView(UiKit.muted(ctx, f.filename + " · " + TravelModel.size(f.size) + " · " + f.mime));
            row.addView(col, new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f));
            Button open = UiKit.primaryButton(ctx, "Open");
            open.setContentDescription("Open " + f.filename);
            open.setOnClickListener(v -> a.onAttachment(f));
            row.addView(open);
            c.addView(row);
        }
        return c;
    }
}
