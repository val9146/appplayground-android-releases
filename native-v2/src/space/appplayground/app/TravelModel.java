package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-281 v2.6.0: Travel Reports model. Pure Java (org.json + java.time, no
 * android.*) port of the server/web travel-calendar.js so the native calendar,
 * archive and trip list match the web page and are JVM unit-testable.
 *
 * Rows come from GET /api/travel: travel_overview (living page, newest wins)
 * and trip_brief / personal_trip archive entries keyed
 * day/&lt;date&gt;/&lt;type&gt;/&lt;trip_id&gt;. The newest brief of a trip replaces the
 * overview's copy of that trip.
 */
public final class TravelModel {
    private TravelModel() {}

    public static final String LANE = "travel";
    public static final String HOME_TZ = "America/Chicago";
    public static final String OVERVIEW = "travel_overview";
    public static final List<String> BRIEF_TYPES = Arrays.asList("trip_brief", "personal_trip");

    private static final Pattern DT = Pattern.compile(
            "^(\\d{4}-\\d{2}-\\d{2})T(\\d{2}):(\\d{2})(?::(\\d{2})(?:\\.\\d+)?)?(Z|[+-]\\d{2}:\\d{2})?$");
    private static final Pattern DAY = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern HM = Pattern.compile("^(\\d{2}):(\\d{2})$");

    // ---- small helpers -------------------------------------------------------

    static String str(Object v) {
        if (v == null || v == JSONObject.NULL) return "";
        return String.valueOf(v);
    }

    static String opt(JSONObject o, String k) {
        if (o == null || !o.has(k) || o.isNull(k)) return "";
        Object v = o.opt(k);
        return v instanceof JSONObject || v instanceof JSONArray ? "" : String.valueOf(v);
    }

    static boolean isDay(String s) {
        return s != null && DAY.matcher(s).matches();
    }

    static List<JSONObject> objs(JSONArray a) {
        List<JSONObject> out = new ArrayList<>();
        if (a == null) return out;
        for (int i = 0; i < a.length(); i++) {
            JSONObject o = a.optJSONObject(i);
            if (o != null) out.add(o);
        }
        return out;
    }

    public static boolean validZone(String tz) {
        if (tz == null || tz.isEmpty() || !tz.matches("^[A-Za-z][A-Za-z0-9_+\\-]*(/[A-Za-z0-9_+\\-]+){0,2}$")) return false;
        try {
            ZoneId.of(tz);
            return true;
        } catch (Exception e) {
            return false;
        }
    }

    public static String label(String v) {
        if (v == null || v.isEmpty()) return "";
        String s = v.replace('_', ' ');
        return Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    public static String tripTypeLabel(String t) {
        if ("crew_pairing".equals(t)) return "Crew pairing";
        if ("personal".equals(t)) return "Personal";
        if ("family_pass_travel".equals(t)) return "Family pass travel";
        return label(t);
    }

    /** ARGB colour per trip type (crew blue, personal green, family purple). */
    public static int tripColor(String t) {
        if ("crew_pairing".equals(t)) return 0xFF257DE0;
        if ("personal".equals(t)) return 0xFF00A37A;
        if ("family_pass_travel".equals(t)) return 0xFF6A4CE2;
        return 0xFF5A6F76;
    }

    /** The single risk accent colour. */
    public static final int RISK = 0xFFE8590C;
    public static final int RISK_BG = 0xFFFFF1E8;

    // ---- time ----------------------------------------------------------------

    /** Epoch millis of a local wall time in tz (or of an ISO time with offset); null if unknown. */
    public static Long instant(String local, String tz, String fallbackDate) {
        String s = local == null ? "" : local.trim();
        if (HM.matcher(s).matches() && isDay(fallbackDate)) s = fallbackDate + "T" + s;
        Matcher m = DT.matcher(s);
        if (!m.matches()) return null;
        try {
            if (m.group(5) != null) {
                return OffsetDateTime.parse(s, DateTimeFormatter.ISO_OFFSET_DATE_TIME).toInstant().toEpochMilli();
            }
            if (!validZone(tz)) return null;
            LocalDateTime ldt = LocalDateTime.of(LocalDate.parse(m.group(1)),
                    java.time.LocalTime.of(Integer.parseInt(m.group(2)), Integer.parseInt(m.group(3)),
                            m.group(4) == null ? 0 : Integer.parseInt(m.group(4))));
            return ldt.atZone(ZoneId.of(tz)).toInstant().toEpochMilli();
        } catch (Exception e) {
            return null;
        }
    }

    /** {date, time} of an instant in a zone. */
    public static String[] wall(Long ms, String tz) {
        if (ms == null || !validZone(tz)) return null;
        ZonedDateTime z = java.time.Instant.ofEpochMilli(ms).atZone(ZoneId.of(tz));
        return new String[]{z.toLocalDate().toString(), String.format(java.util.Locale.US, "%02d:%02d", z.getHour(), z.getMinute())};
    }

    /** Central (home) equivalent of a local time: {date, time} or null. */
    public static String[] toCT(String local, String tz, String fallbackDate) {
        return wall(instant(local, tz, fallbackDate), HOME_TZ);
    }

    /** {date, time} as written ("" when absent). */
    public static String[] localParts(String v, String fallbackDate) {
        String s = v == null ? "" : v.trim();
        Matcher m = DT.matcher(s);
        if (m.matches()) return new String[]{m.group(1), m.group(2) + ":" + m.group(3)};
        if (isDay(s)) return new String[]{s, ""};
        if (HM.matcher(s).matches()) return new String[]{isDay(fallbackDate) ? fallbackDate : "", s};
        return new String[]{isDay(fallbackDate) ? fallbackDate : "", ""};
    }

    /** Short zone name (CST, EST ...) for display; "" when unknown. */
    public static String zoneShort(String tz, String date) {
        if (!validZone(tz)) return "";
        try {
            LocalDate d = isDay(date) ? LocalDate.parse(date) : LocalDate.now();
            return d.atTime(12, 0).atZone(ZoneId.of(tz)).format(DateTimeFormatter.ofPattern("zzz", java.util.Locale.US));
        } catch (Exception e) {
            return tz;
        }
    }

    public static String addDays(String day, int n) {
        return LocalDate.parse(day).plusDays(n).toString();
    }

    public static List<String> monthDays(String month) {
        LocalDate first = LocalDate.parse(month + "-01");
        List<String> out = new ArrayList<>();
        for (int i = 0; i < first.lengthOfMonth(); i++) out.add(first.plusDays(i).toString());
        return out;
    }

    public static String shiftMonth(String month, int n) {
        return LocalDate.parse(month + "-01").plusMonths(n).toString().substring(0, 7);
    }

    /** Weekday of the 1st (0 = Sunday) for the month grid offset. */
    public static int firstWeekday(String month) {
        return LocalDate.parse(month + "-01").getDayOfWeek().getValue() % 7;
    }

    // ---- rows ----------------------------------------------------------------

    public static String keyTrip(String key) {
        if (key == null) return "";
        String[] p = key.split("/");
        return p.length > 3 ? p[3] : "";
    }

    public static boolean isBrief(Models.ReportRow r) {
        return r != null && BRIEF_TYPES.contains(r.reportType);
    }

    static String tripIdOf(Models.ReportRow r) {
        String id = opt(r.data, "trip_id");
        return id.isEmpty() ? keyTrip(r.key) : id;
    }

    private static boolean newer(Models.ReportRow a, Models.ReportRow b) {
        if (b == null) return true;
        int c = str(a.date).compareTo(str(b.date));
        if (c != 0) return c > 0;
        return str(a.updatedAt).compareTo(str(b.updatedAt)) > 0;
    }

    private static List<Models.ReportRow> daily(List<Models.ReportRow> rows) {
        List<Models.ReportRow> out = new ArrayList<>();
        if (rows == null) return out;
        for (Models.ReportRow r : rows) if (r != null && r.isDaily() && r.data != null) out.add(r);
        return out;
    }

    public static Models.ReportRow latestOverview(List<Models.ReportRow> rows) {
        Models.ReportRow best = null;
        for (Models.ReportRow r : daily(rows)) if (OVERVIEW.equals(r.reportType) && newer(r, best)) best = r;
        return best;
    }

    /** Newest brief per trip_id. */
    public static Map<String, Models.ReportRow> latestBriefs(List<Models.ReportRow> rows) {
        Map<String, Models.ReportRow> out = new LinkedHashMap<>();
        for (Models.ReportRow r : daily(rows)) {
            if (!isBrief(r)) continue;
            String id = tripIdOf(r);
            if (id.isEmpty()) continue;
            if (newer(r, out.get(id))) out.put(id, r);
        }
        return out;
    }

    /** Every stored brief, newest date first, then trip_id. */
    public static List<Models.ReportRow> archive(List<Models.ReportRow> rows) {
        List<Models.ReportRow> out = new ArrayList<>();
        for (Models.ReportRow r : daily(rows)) if (isBrief(r)) out.add(r);
        Collections.sort(out, (a, b) -> {
            int c = str(b.date).compareTo(str(a.date));
            return c != 0 ? c : tripIdOf(a).compareTo(tripIdOf(b));
        });
        return out;
    }

    public static int highRisks(JSONObject trip) {
        int n = 0;
        for (JSONObject f : objs(trip == null ? null : trip.optJSONArray("risk_flags")))
            if ("high".equals(opt(f, "severity"))) n++;
        return n;
    }

    /** Merged trip (header + days ...) with source / brief_key fields. */
    public static final class Trip {
        public final String tripId;
        public final JSONObject data;
        public final Models.ReportRow brief;
        Trip(String id, JSONObject data, Models.ReportRow brief) {
            this.tripId = id;
            this.data = data;
            this.brief = brief;
        }
        public String type() { return opt(data, "trip_type"); }
        public String title() { String t = opt(data, "title"); return t.isEmpty() ? tripId : t; }
        public String start() { return opt(data, "start_date"); }
        public String end() { String e = opt(data, "end_date"); return isDay(e) && e.compareTo(start()) >= 0 ? e : start(); }
        public String status() { return opt(data, "status"); }
    }

    public static List<Trip> trips(List<Models.ReportRow> rows) {
        Models.ReportRow ov = latestOverview(rows);
        Map<String, Trip> out = new LinkedHashMap<>();
        if (ov != null)
            for (JSONObject t : objs(ov.data.optJSONArray("trips"))) {
                String id = opt(t, "trip_id");
                if (!id.isEmpty()) out.put(id, new Trip(id, t, null));
            }
        for (Map.Entry<String, Models.ReportRow> e : latestBriefs(rows).entrySet()) {
            Trip base = out.get(e.getKey());
            JSONObject merged = new JSONObject();
            try {
                if (base != null) for (java.util.Iterator<String> it = base.data.keys(); it.hasNext(); ) {
                    String k = it.next();
                    merged.put(k, base.data.opt(k));
                }
                for (java.util.Iterator<String> it = e.getValue().data.keys(); it.hasNext(); ) {
                    String k = it.next();
                    merged.put(k, e.getValue().data.opt(k));
                }
                merged.put("trip_id", e.getKey());
            } catch (Exception ignored) {}
            out.put(e.getKey(), new Trip(e.getKey(), merged, e.getValue()));
        }
        List<Trip> list = new ArrayList<>(out.values());
        Collections.sort(list, (a, b) -> {
            int c = a.start().compareTo(b.start());
            return c != 0 ? c : a.tripId.compareTo(b.tripId);
        });
        return list;
    }

    // ---- calendar --------------------------------------------------------------

    public static final class Event {
        public String kind = "other", date = "", title = "", timeLocal = "", tz = "", tripId = "", tripType = "";
        public String[] ct, arrCt;
        public String arrLocal = "", arrDate = "", arrTz = "", role = "", conflictType = "", deadlineType = "";
        public String calendarName = "", confirmation = "", endDate = "", startDate = "";
        public boolean deadhead, standby, tight, risk, overlaps, continued;
        public JSONObject item = new JSONObject();

        Event copyOn(String day) {
            Event e = new Event();
            e.kind = kind; e.date = day; e.title = title; e.timeLocal = timeLocal; e.tz = tz; e.tripId = tripId;
            e.tripType = tripType; e.ct = ct; e.arrCt = arrCt; e.arrLocal = arrLocal; e.arrDate = arrDate; e.arrTz = arrTz;
            e.role = role; e.conflictType = conflictType; e.deadlineType = deadlineType; e.calendarName = calendarName;
            e.confirmation = confirmation; e.endDate = endDate; e.startDate = startDate; e.deadhead = deadhead;
            e.standby = standby; e.tight = tight; e.risk = risk; e.overlaps = overlaps; e.item = item; e.continued = true;
            return e;
        }

        String sortKey() {
            if (ct != null) return ct[0] + "T" + ct[1];
            String t = timeLocal != null && timeLocal.length() >= 5 && HM.matcher(timeLocal.substring(0, 5)).matches()
                    ? timeLocal.substring(0, 5) : "99:99";
            return date + "T" + t;
        }
    }

    public static final class Span {
        public String tripId, title, tripType, status, start, end, from, to;
    }

    public static final class Calendar {
        public String month, first, last;
        public List<String> days = new ArrayList<>();
        public List<Span> spans = new ArrayList<>();
        public Map<String, List<Event>> events = new HashMap<>();
        public List<Event> on(String day) {
            List<Event> l = events.get(day);
            return l == null ? Collections.<Event>emptyList() : l;
        }
        public List<Span> spansOn(String day) {
            List<Span> out = new ArrayList<>();
            for (Span s : spans) if (s.from.compareTo(day) <= 0 && s.to.compareTo(day) >= 0) out.add(s);
            return out;
        }
    }

    private static Event ev(String kind, String date, String title, Trip t) {
        Event e = new Event();
        e.kind = kind;
        e.date = date;
        e.title = title;
        if (t != null) {
            e.tripId = t.tripId;
            e.tripType = t.type();
        }
        return e;
    }

    private static List<Event> tripEvents(Trip t) {
        List<Event> out = new ArrayList<>();
        JSONObject d0 = t.data;
        String home = validZone(opt(d0, "home_tz")) ? opt(d0, "home_tz") : HOME_TZ;
        String code = opt(d0, "pairing_code").isEmpty() ? t.tripId : opt(d0, "pairing_code");
        String[] times = {"report_time", "release_time"};
        for (int i = 0; i < 2; i++) {
            String v = opt(d0, times[i]);
            if (v.isEmpty()) continue;
            String tzk = i == 0 ? "report_tz" : "release_tz";
            String tz = opt(d0, tzk).isEmpty() ? home : opt(d0, tzk);
            String fb = i == 0 ? t.start() : t.end();
            String[] lp = localParts(v, fb);
            if (lp[0].isEmpty()) continue;
            Event e = ev(i == 0 ? "report" : "release", lp[0], (i == 0 ? "Report " : "Release ") + code, t);
            e.timeLocal = lp[1];
            e.tz = tz;
            e.ct = toCT(v, tz, fb);
            out.add(e);
        }
        for (JSONObject d : objs(d0.optJSONArray("days"))) {
            String dd = opt(d, "date");
            for (JSONObject it : objs(d.optJSONArray("items"))) {
                String type = opt(it, "type");
                if ("flight".equals(type)) {
                    String[] dep = localParts(opt(it, "dep_local"), dd);
                    String depDate = dep[0].isEmpty() ? dd : dep[0];
                    String[] arr = localParts(opt(it, "arr_local"), depDate);
                    Event e = ev("flight", depDate, (opt(it, "flight_number") + " " + opt(it, "origin") + "→" + opt(it, "dest")).trim(), t);
                    e.timeLocal = dep[1];
                    e.tz = opt(it, "dep_tz");
                    e.ct = toCT(opt(it, "dep_local"), e.tz, dd);
                    e.arrLocal = arr[1];
                    e.arrDate = arr[0];
                    e.arrTz = opt(it, "arr_tz");
                    e.arrCt = toCT(opt(it, "arr_local"), e.arrTz, depDate);
                    e.deadhead = it.optBoolean("is_deadhead", false);
                    e.standby = it.optBoolean("is_standby", false);
                    Object cm = it.opt("connection_minutes");
                    e.tight = cm instanceof Number && ((Number) cm).doubleValue() < 60;
                    Object rf = it.opt("risk_flag");
                    boolean rflag = rf instanceof Boolean ? (Boolean) rf : (rf instanceof String && !((String) rf).isEmpty());
                    e.risk = rflag || e.tight;
                    e.confirmation = opt(it, "confirmation_code");
                    e.item = it;
                    out.add(e);
                } else if ("hotel_layover".equals(type)) {
                    String tz = opt(it, "tz");
                    String[] ci = localParts(opt(it, "check_in"), dd);
                    String start = ci[0].isEmpty() ? dd : ci[0];
                    String[] co = localParts(opt(it, "check_out"), start);
                    String end = !co[0].isEmpty() && co[0].compareTo(start) >= 0 ? co[0] : start;
                    if (!isDay(start)) continue;
                    String x = start;
                    for (int n = 0; x.compareTo(end) <= 0 && n < 60; x = addDays(x, 1), n++) {
                        String city = opt(it, "city");
                        Event e = ev("hotel", x, opt(it, "hotel_name") + (city.isEmpty() ? "" : " · " + city), t);
                        e.role = x.equals(start) ? "check_in" : x.equals(end) ? "check_out" : "stay";
                        e.timeLocal = x.equals(start) ? ci[1] : x.equals(end) ? co[1] : "";
                        e.tz = tz;
                        e.ct = x.equals(start) ? toCT(opt(it, "check_in"), tz, dd)
                                : x.equals(end) ? toCT(opt(it, "check_out"), tz, start) : null;
                        e.startDate = start;
                        e.endDate = end;
                        e.confirmation = opt(it, "confirmation_code");
                        e.item = it;
                        out.add(e);
                    }
                } else if ("ground_transport".equals(type)) {
                    String[] p = localParts(opt(it, "pickup_local"), dd);
                    String prov = opt(it, "provider_or_code");
                    Event e = ev("ground", p[0].isEmpty() ? dd : p[0], label(opt(it, "mode")) + (prov.isEmpty() ? "" : " · " + prov), t);
                    e.timeLocal = p[1];
                    e.tz = opt(it, "pickup_tz");
                    e.ct = toCT(opt(it, "pickup_local"), e.tz, dd);
                    e.confirmation = opt(it, "confirmation_code");
                    e.risk = !opt(it, "unconfirmed_note").isEmpty();
                    e.item = it;
                    out.add(e);
                } else if ("lounge".equals(type)) {
                    Event e = ev("lounge", dd, opt(it, "lounge_name") + " · " + opt(it, "airport"), t);
                    e.risk = "gap".equals(opt(it, "status"));
                    e.item = it;
                    out.add(e);
                } else if ("note".equals(type)) {
                    Event e = ev("note", dd, opt(it, "title"), t);
                    e.timeLocal = opt(it, "time_local");
                    e.item = it;
                    out.add(e);
                }
            }
        }
        return out;
    }

    private static List<Event> conflictEvents(JSONArray list, String trip) {
        List<Event> out = new ArrayList<>();
        for (JSONObject c : objs(list)) {
            if (!isDay(opt(c, "date"))) continue;
            String ctype = opt(c, "conflict_type");
            String title = opt(c, "event_title");
            Event e = ev("vac_block".equals(ctype) ? "vac" : "conflict", opt(c, "date"), title.isEmpty() ? label(ctype) : title, null);
            e.endDate = isDay(opt(c, "end_date")) ? opt(c, "end_date") : "";
            e.timeLocal = opt(c, "time_ct");
            e.tz = HOME_TZ;
            e.conflictType = ctype;
            e.overlaps = c.optBoolean("overlaps_trip", false);
            e.calendarName = opt(c, "calendar_name");
            e.tripId = trip == null ? "" : trip;
            e.item = c;
            out.add(e);
        }
        return out;
    }

    private static List<Event> deadlineEvents(JSONObject src, String trip) {
        List<Event> out = new ArrayList<>();
        if (src == null) return out;
        for (JSONObject d : objs(src.optJSONArray("deadlines"))) {
            if (!isDay(opt(d, "date"))) continue;
            Event e = ev("deadline", opt(d, "date"), opt(d, "title"), null);
            e.deadlineType = opt(d, "kind");
            e.tripId = opt(d, "trip_id").isEmpty() ? (trip == null ? "" : trip) : opt(d, "trip_id");
            e.item = d;
            out.add(e);
        }
        for (JSONObject p : objs(src.optJSONArray("perks"))) {
            if (!isDay(opt(p, "expires_on"))) continue;
            Event e = ev("deadline", opt(p, "expires_on"), opt(p, "program") + " expires", null);
            e.deadlineType = "perk_expiry";
            e.tripId = trip == null ? "" : trip;
            e.item = p;
            out.add(e);
        }
        for (JSONObject b : objs(src.optJSONArray("book_these"))) {
            if (!isDay(opt(b, "free_cancel_by"))) continue;
            Event e = ev("deadline", opt(b, "free_cancel_by"), "Free cancel: " + opt(b, "item"), null);
            e.deadlineType = "free_cancel";
            e.tripId = trip == null ? "" : trip;
            e.item = b;
            out.add(e);
        }
        return out;
    }

    private static final List<String> KINDS = Arrays.asList(
            "conflict", "vac", "deadline", "report", "ground", "flight", "lounge", "hotel", "release", "note", "other");
    private static int kindRank(String k) {
        if ("vac".equals(k)) return 0;
        int i = KINDS.indexOf(k);
        return i < 0 ? 99 : i == 0 ? 0 : i - 1;
    }

    public static Calendar buildCalendar(List<Models.ReportRow> rows, String month) {
        Calendar cal = new Calendar();
        cal.month = month;
        cal.days = monthDays(month);
        cal.first = cal.days.get(0);
        cal.last = cal.days.get(cal.days.size() - 1);
        List<Trip> list = trips(rows);
        Models.ReportRow ov = latestOverview(rows);
        List<Event> all = new ArrayList<>();
        for (Trip t : list) {
            all.addAll(tripEvents(t));
            all.addAll(conflictEvents(t.data.optJSONArray("calendar_conflicts"), t.tripId));
            all.addAll(deadlineEvents(t.data, t.tripId));
        }
        if (ov != null) {
            all.addAll(conflictEvents(ov.data.optJSONArray("calendar_conflicts"), null));
            all.addAll(deadlineEvents(ov.data, null));
            List<String> allowed = Arrays.asList("flight", "hotel", "ground", "conflict", "deadline", "vac", "report", "release", "lounge");
            for (JSONObject c : objs(ov.data.optJSONArray("calendar_items"))) {
                if (!isDay(opt(c, "date"))) continue;
                String k = allowed.contains(opt(c, "kind")) ? opt(c, "kind") : "other";
                Event e = ev(k, opt(c, "date"), opt(c, "title"), null);
                e.endDate = isDay(opt(c, "end_date")) ? opt(c, "end_date") : "";
                e.timeLocal = opt(c, "time_local");
                e.tz = opt(c, "tz");
                e.ct = !e.timeLocal.isEmpty() && !e.tz.isEmpty() ? toCT(e.timeLocal, e.tz, e.date) : null;
                e.confirmation = opt(c, "confirmation_code");
                e.tripId = opt(c, "trip_id");
                e.item = c;
                all.add(e);
            }
        }
        Set<String> seen = new HashSet<>();
        for (Event e : all) {
            String span = !"hotel".equals(e.kind) && isDay(e.endDate) && e.endDate.compareTo(e.date) > 0 ? e.endDate : e.date;
            if (!isDay(e.date)) continue;
            String x = e.date;
            for (int n = 0; x.compareTo(span) <= 0 && n < 60; x = addDays(x, 1), n++) {
                String id = e.kind + "|" + x + "|" + e.title + "|" + e.timeLocal + "|" + e.tripId + "|" + e.role;
                if (!seen.add(id)) continue;
                if (x.compareTo(cal.first) < 0 || x.compareTo(cal.last) > 0) continue;
                Event put = x.equals(e.date) ? e : e.copyOn(x);
                List<Event> l = cal.events.get(x);
                if (l == null) cal.events.put(x, l = new ArrayList<>());
                l.add(put);
            }
        }
        for (List<Event> l : cal.events.values())
            Collections.sort(l, (a, b) -> {
                int c = a.sortKey().compareTo(b.sortKey());
                return c != 0 ? c : kindRank(a.kind) - kindRank(b.kind);
            });
        for (Trip t : list) {
            if (!isDay(t.start())) continue;
            if (t.end().compareTo(cal.first) < 0 || t.start().compareTo(cal.last) > 0) continue;
            Span s = new Span();
            s.tripId = t.tripId;
            s.title = t.title();
            s.tripType = t.type();
            s.status = t.status();
            s.start = t.start();
            s.end = t.end();
            s.from = s.start.compareTo(cal.first) < 0 ? cal.first : s.start;
            s.to = s.end.compareTo(cal.last) > 0 ? cal.last : s.end;
            cal.spans.add(s);
        }
        return cal;
    }

    /** Overview flags first, then high/medium flags of trips that have briefs; high first. */
    public static List<JSONObject> riskFlags(List<Models.ReportRow> rows) {
        List<JSONObject> out = new ArrayList<>();
        Models.ReportRow ov = latestOverview(rows);
        if (ov != null) out.addAll(objs(ov.data.optJSONArray("risk_flags")));
        for (Trip t : trips(rows)) {
            if (t.brief == null) continue;
            for (JSONObject f : objs(t.data.optJSONArray("risk_flags"))) {
                if ("info".equals(opt(f, "severity"))) continue;
                boolean dup = false;
                for (JSONObject o : out)
                    if (opt(o, "title").equals(opt(f, "title")) && opt(o, "trip_id").equals(t.tripId)) dup = true;
                if (dup) continue;
                try {
                    JSONObject c = new JSONObject(f.toString());
                    c.put("trip_id", t.tripId);
                    out.add(c);
                } catch (Exception ignored) {}
            }
        }
        final List<String> rank = Arrays.asList("high", "medium", "info");
        Collections.sort(out, (a, b) -> {
            int ra = rank.indexOf(opt(a, "severity")), rb = rank.indexOf(opt(b, "severity"));
            return (ra < 0 ? 3 : ra) - (rb < 0 ? 3 : rb);
        });
        return out;
    }

    /** Attachment references of a report (only owner-API download URLs). */
    public static final class Attachment {
        public String id, filename, label, mime, url;
        public long size;
    }

    public static List<Attachment> attachments(JSONObject data) {
        List<Attachment> out = new ArrayList<>();
        for (JSONObject a : objs(data == null ? null : data.optJSONArray("attachments"))) {
            String url = opt(a, "url");
            if (!url.matches("^/api/reports/travel/attachments/att_[A-Za-z0-9_-]{22}$")) continue;
            Attachment x = new Attachment();
            x.id = opt(a, "id");
            x.filename = opt(a, "filename");
            x.label = opt(a, "label");
            x.mime = opt(a, "mime_type");
            x.url = url;
            x.size = a.optLong("size", 0);
            out.add(x);
        }
        return out;
    }

    public static String size(long n) {
        if (n >= 1048576) return String.format(java.util.Locale.US, "%.1f MB", n / 1048576.0);
        if (n >= 1024) return Math.round(n / 1024.0) + " KB";
        return n + " bytes";
    }
}
