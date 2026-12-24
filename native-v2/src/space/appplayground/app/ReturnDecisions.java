package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.util.ArrayList;
import java.util.Calendar;
import java.util.Collections;
import java.util.GregorianCalendar;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TimeZone;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * PB-304 (v2.6.6): Return Track Paid / Archive decisions + discrepancy flags (pure JVM,
 * unit tested). Port of the server/web module returns-model.js, so the app and the web
 * agree on what a decided item, a discrepancy and an unverifiable OnePay card are.
 *
 * API (owner session; same Origin / JSON handling as /api/returns/edit):
 *   POST /api/returns/decision
 *     paid:    { date, id, decision: "paid", paid_date: "YYYY-MM-DD" (REQUIRED), card: text|null,
 *                original_payment_method: boolean[, notes] }
 *     archive: { date, id, decision: "archive", notes: text|null }   ("What happened?")
 *   -> 201 { created: true, item_id, decision: {...} } | 200 { created: false, ... } (already decided)
 *   -> 400 (paid without paid_date: "Date paid is required"), 404 unknown item, 409 not the latest report.
 *   GET  /api/returns/decisions -> { decisions: [...] }
 * A decision also rides on the report row: row.owner[item_id].decision (GET /api/returns).
 */
public final class ReturnDecisions {
    private ReturnDecisions() {}

    public static final String PATH = "/api/returns/decision";
    public static final String LIST_PATH = "/api/returns/decisions";
    public static final String PAID = "paid";
    public static final String ARCHIVE = "archive";
    public static final String ONEPAY = "unverified_onepay";
    public static final String ONEPAY_LABEL = "Unverified (OnePay)";
    public static final String ORIGINAL_METHOD_LABEL = "Refunded to original payment method (Return Bot will look it up)";
    public static final String ARCHIVE_PROMPT = "What happened?";
    public static final String PAID_DATE_REQUIRED = "Date paid is required";

    public static final Pattern ID_RE = Pattern.compile("^[a-zA-Z0-9-]{1,48}$");
    private static final Pattern DATE_RE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");
    private static final Pattern LONG_DIGITS = Pattern.compile("(?:\\d[ .-]*){8,}");
    private static final Pattern CARD_RE = Pattern.compile(
            "\\b((?:Amex|American Express|OnePay|Best Buy|Chase|Citi|Capital One|Discover|Apple Card|Wells Fargo|Bank of America|Synchrony|Target|Nordstrom|PayPal|Venmo|Visa|Mastercard|Costco|Prime|Amazon)(?:[ \\t]+[A-Z][A-Za-z&+'-]*){0,4}[ \\t]+\\d{4,5})\\b");

    public static boolean validDecision(String d) {
        return PAID.equals(d) || ARCHIVE.equals(d);
    }

    /** A real calendar date YYYY-MM-DD, not after {@code max} (when given). */
    public static boolean validPaidDate(String v, String max) {
        if (v == null || !DATE_RE.matcher(v).matches()) return false;
        try {
            int y = Integer.parseInt(v.substring(0, 4)), m = Integer.parseInt(v.substring(5, 7)), d = Integer.parseInt(v.substring(8, 10));
            GregorianCalendar c = new GregorianCalendar(TimeZone.getTimeZone("UTC"));
            c.setLenient(false);
            c.clear();
            c.set(y, m - 1, d);
            c.getTimeInMillis();
            if (c.get(Calendar.YEAR) != y || c.get(Calendar.MONTH) != m - 1 || c.get(Calendar.DAY_OF_MONTH) != d) return false;
        } catch (Exception e) {
            return false;
        }
        return max == null || max.isEmpty() || v.compareTo(max) <= 0;
    }

    private static String str(Object v) {
        return v instanceof String ? ((String) v).trim() : "";
    }

    /**
     * POST body. Throws IllegalArgumentException(message) for bad input, so a paid decision
     * without a valid date is never sent (the server refuses it with 400 as well).
     */
    public static String payload(String date, String id, String decision, String paidDate, String card,
                                 boolean originalMethod, String notes, String today) {
        if (date == null || !DATE_RE.matcher(date).matches()) throw new IllegalArgumentException("Refresh the latest report");
        if (id == null || !ID_RE.matcher(id).matches()) throw new IllegalArgumentException("Return not found");
        String n = notes == null ? "" : notes.trim();
        if (n.length() > 1500) throw new IllegalArgumentException("Notes are too long (1500 characters max)");
        try {
            JSONObject o = new JSONObject().put("date", date).put("id", id).put("decision", decision);
            if (ARCHIVE.equals(decision)) {
                o.put("notes", n.isEmpty() ? JSONObject.NULL : n);
                return o.toString();
            }
            if (!PAID.equals(decision)) throw new IllegalArgumentException("Invalid decision");
            if (!validPaidDate(paidDate, null)) throw new IllegalArgumentException(PAID_DATE_REQUIRED);
            if (today != null && !today.isEmpty() && paidDate.compareTo(today) > 0)
                throw new IllegalArgumentException("Date paid cannot be in the future");
            String c = card == null ? "" : card.trim();
            if (c.length() > 80) throw new IllegalArgumentException("Card is too long (80 characters max)");
            if (LONG_DIGITS.matcher(c).find()) throw new IllegalArgumentException("Enter the card name and last 4 digits only");
            o.put("paid_date", paidDate);
            o.put("card", c.isEmpty() ? JSONObject.NULL : c);
            o.put("original_payment_method", originalMethod);
            if (!n.isEmpty()) o.put("notes", n);
            return o.toString();
        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException("Could not save your decision.");
        }
    }

    /** A decision as the app shows it. */
    public static final class Decision {
        public final String decisionId, itemId, decision, notes, paidDate, card, decidedAt, status;
        public final boolean originalMethod;

        Decision(String decisionId, String itemId, String decision, String notes, String paidDate, String card,
                 boolean originalMethod, String decidedAt, String status) {
            this.decisionId = decisionId;
            this.itemId = itemId;
            this.decision = decision;
            this.notes = notes;
            this.paidDate = paidDate;
            this.card = card;
            this.originalMethod = originalMethod;
            this.decidedAt = decidedAt;
            this.status = status;
        }

        public boolean isPaid() { return PAID.equals(decision); }
        public boolean acknowledged() { return "acknowledged".equals(status); }
    }

    private static String textOrNull(JSONObject o, String k) {
        Object v = o.opt(k);
        return v instanceof String && !((String) v).trim().isEmpty() ? (String) v : null;
    }

    /** Parses one decision object (owner copy or full record); null when not a decision. */
    public static Decision parseDecision(JSONObject o, String itemId) {
        if (o == null) return null;
        String d = o.optString("decision", "");
        if (!validDecision(d)) return null;
        String id = textOrNull(o, "item_id");
        return new Decision(textOrNull(o, "decision_id"), id != null ? id : itemId, d, textOrNull(o, "notes"),
                textOrNull(o, "paid_date"), textOrNull(o, "card"), o.optBoolean("original_payment_method", false),
                textOrNull(o, "decided_at"), o.optString("status", "open"));
    }

    /** Decision for an item: the report row's owner copy, else one saved locally this session. */
    public static Decision decisionOf(JSONObject owner, String id, Map<String, Decision> local) {
        if (id == null) return null;
        JSONObject own = owner == null ? null : owner.optJSONObject(id);
        Decision d = own == null ? null : parseDecision(own.optJSONObject("decision"), id);
        if (d != null) return d;
        return local == null ? null : local.get(id);
    }

    /** Result of POST /api/returns/decision. */
    public static final class Result {
        public final boolean created;
        public final String itemId;
        public final Decision decision;

        public Result(boolean created, String itemId, Decision decision) {
            this.created = created;
            this.itemId = itemId;
            this.decision = decision;
        }
    }

    public static Result parseResult(String body, String id, String decision) throws Exception {
        JSONObject o = new JSONObject(body);
        String itemId = o.optString("item_id", id);
        Decision d = parseDecision(o.optJSONObject("decision"), itemId);
        if (d == null) throw new Exception("No decision in response");
        return new Result(o.optBoolean("created", true), itemId, d);
    }

    /** All decisions of a GET /api/returns/decisions body, newest first as sent. */
    public static List<Decision> parseList(String body) throws Exception {
        JSONArray a = new JSONObject(body).optJSONArray("decisions");
        List<Decision> out = new ArrayList<>();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            Decision d = parseDecision(a.optJSONObject(i), null);
            if (d != null) out.add(d);
        }
        return out;
    }

    // ---- split + KPIs ------------------------------------------------------------------

    public static final class Split {
        public final List<JSONObject> active = new ArrayList<>(), paid = new ArrayList<>(), archived = new ArrayList<>();
    }

    public static Split split(List<JSONObject> items, JSONObject owner, Map<String, Decision> local) {
        Split s = new Split();
        for (JSONObject it : items) {
            Decision d = decisionOf(owner, it.optString("id", null), local);
            if (d == null) s.active.add(it);
            else if (d.isPaid()) s.paid.add(it);
            else s.archived.add(it);
        }
        return s;
    }

    private static double amount(JSONObject v) {
        Object a = v.opt("amount");
        return a instanceof Number && Models.isFiniteDouble(a) ? ((Number) a).doubleValue() : 0;
    }

    private static boolean has(JSONObject v, String k) {
        Object o = v.opt(k);
        return o instanceof String ? !((String) o).trim().isEmpty() : o != null && o != JSONObject.NULL;
    }

    public static final class Totals {
        public int openCount, activeCount, paidCount, archivedCount, discrepancyCount;
        public double openAmount, paidAmount;
    }

    /** KPI numbers. open = undecided and not yet in Quicken. */
    public static Totals totals(List<JSONObject> items, JSONObject owner, Map<String, Decision> local) {
        Split s = split(items, owner, local);
        Totals t = new Totals();
        t.activeCount = s.active.size();
        for (JSONObject v : s.active) {
            if (!has(v, "hit_quicken")) { t.openCount++; t.openAmount += amount(v); }
            if (flags(v).discrepancy) t.discrepancyCount++;
        }
        for (JSONObject v : s.paid) { t.paidCount++; t.paidAmount += amount(v); }
        t.archivedCount = s.archived.size();
        t.openAmount = Math.round(t.openAmount * 100) / 100.0;
        t.paidAmount = Math.round(t.paidAmount * 100) / 100.0;
        return t;
    }

    /** United-style KPI strip: Open returns, Open amount, Paid, Archived (4 equal tiles). */
    public static List<ReportDesign.Kpi> kpis(Totals t) {
        List<ReportDesign.Kpi> k = new ArrayList<>();
        String openSub = Models.fmtNum(t.activeCount, 0) + " awaiting your decision"
                + (t.discrepancyCount > 0 ? " · " + Models.fmtNum(t.discrepancyCount, 0) + (t.discrepancyCount == 1 ? " discrepancy" : " discrepancies") : "");
        k.add(new ReportDesign.Kpi("Open returns", Models.fmtNum(t.openCount, 0), openSub, "amb", "open"));
        k.add(new ReportDesign.Kpi("Open amount", Models.fmtUsd(t.openAmount), "outstanding refunds", "navy", "open_amount"));
        k.add(new ReportDesign.Kpi("Paid", Models.fmtNum(t.paidCount, 0), Models.fmtUsd(t.paidAmount) + " marked paid", "em", "paid"));
        k.add(new ReportDesign.Kpi("Archived", Models.fmtNum(t.archivedCount, 0), "closed, kept in history", "sky", "archived"));
        return k;
    }

    /** Open (no hit_quicken) first, then newest date first (web order). */
    public static List<JSONObject> ordered(List<JSONObject> list) {
        List<JSONObject> out = new ArrayList<>(list);
        Collections.sort(out, (a, b) -> {
            int qa = has(a, "hit_quicken") ? 1 : 0, qb = has(b, "hit_quicken") ? 1 : 0;
            if (qa != qb) return qa - qb;
            String da = has(a, "date") ? a.optString("date") : a.optString("requested", "");
            String db = has(b, "date") ? b.optString("date") : b.optString("requested", "");
            return db.compareTo(da);
        });
        return out;
    }

    // ---- discrepancy / verification -------------------------------------------------------

    public static final class Flags {
        public final boolean discrepancy, onepay;
        public final String note, verification, verificationLabel;

        Flags(boolean discrepancy, boolean onepay, String note, String verification, String verificationLabel) {
            this.discrepancy = discrepancy;
            this.onepay = onepay;
            this.note = note;
            this.verification = verification;
            this.verificationLabel = verificationLabel;
        }
    }

    private static String money(Object x) {
        if (x instanceof Number) return Models.fmtUsd(((Number) x).doubleValue());
        return str(x);
    }

    /**
     * discrepancy: Return Bot's numbers differ materially from Val's entry.
     * onepay: Return Bot cannot verify the card (OnePay) - NEVER a discrepancy.
     */
    public static Flags flags(JSONObject v) {
        Object d = v == null ? null : v.opt("discrepancy");
        String ver = str(v == null ? null : v.opt("verification")).toLowerCase(Locale.ROOT);
        JSONObject o = d instanceof JSONObject ? (JSONObject) d : null;
        String dStatus = o == null ? "" : str(o.opt("status")).toLowerCase(Locale.ROOT);
        boolean onepay = ONEPAY.equals(ver) || ONEPAY.equals(dStatus);
        String note = d instanceof String ? ((String) d).trim() : o == null ? "" : str(o.opt("note"));
        if (o != null && note.isEmpty()) {
            List<String> parts = new ArrayList<>();
            if (!str(o.opt("field")).isEmpty()) parts.add(str(o.opt("field")));
            Object bot = o.has("bot_amount") && !o.isNull("bot_amount") ? o.opt("bot_amount") : o.opt("bot_value");
            Object own = o.has("owner_amount") && !o.isNull("owner_amount") ? o.opt("owner_amount") : o.opt("owner_value");
            String b = money(bot == JSONObject.NULL ? null : bot), w = money(own == JSONObject.NULL ? null : own);
            if (!b.isEmpty() || !w.isEmpty())
                parts.add("Return Bot: " + (b.isEmpty() ? "—" : b) + " · You: " + (w.isEmpty() ? "—" : w));
            note = String.join(": ", parts);
        }
        boolean disc = (d instanceof String && !((String) d).trim().isEmpty())
                || (o != null && !ONEPAY.equals(dStatus) && !"resolved".equals(dStatus) && !"none".equals(dStatus)
                && (!note.isEmpty() || (o.has("bot_amount") && !o.isNull("bot_amount")) || (o.has("owner_amount") && !o.isNull("owner_amount"))));
        String label = onepay ? ONEPAY_LABEL : "verified".equals(ver) ? "Verified" : "pending".equals(ver) ? "Verification pending"
                : ver.isEmpty() ? "" : ver.replace('_', ' ');
        return new Flags(disc, onepay, note, ver, label);
    }

    // ---- card suggestions -------------------------------------------------------------

    /** Card / payment method names seen in the returns data and earlier decisions (sorted). */
    public static List<String> cardOptions(List<JSONObject> items, JSONObject owner) {
        Map<String, String> seen = new LinkedHashMap<>();
        for (JSONObject it : items)
            for (String k : new String[]{"evidence", "notes", "status", "card", "payment_method"}) {
                Object v = it.opt(k);
                if (!(v instanceof String)) continue;
                Matcher m = CARD_RE.matcher((String) v);
                while (m.find()) addCard(seen, m.group(1));
            }
        if (owner != null) {
            Iterator<String> it = owner.keys();
            while (it.hasNext()) {
                JSONObject o = owner.optJSONObject(it.next());
                JSONObject dec = o == null ? null : o.optJSONObject("decision");
                if (dec != null) addCard(seen, dec.optString("card", ""));
            }
        }
        List<String> out = new ArrayList<>(seen.values());
        Collections.sort(out, String::compareTo);
        return out;
    }

    private static void addCard(Map<String, String> seen, String s) {
        String c = s == null ? "" : s.trim().replaceAll("\\s+", " ");
        if (!c.isEmpty() && c.length() <= 80 && !seen.containsKey(c.toLowerCase(Locale.ROOT))) seen.put(c.toLowerCase(Locale.ROOT), c);
    }

    // ---- messages ----------------------------------------------------------------------

    public static String successMessage(String title, String decision, Result r, String bot) {
        String t = "\"" + title + "\"";
        if (r != null && !r.created && r.decision != null)
            return t + " was already " + (r.decision.isPaid() ? "marked paid." : "archived.");
        if (PAID.equals(decision)) {
            Decision d = r == null ? null : r.decision;
            return "Marked " + t + " paid" + (d != null && d.paidDate != null ? " on " + Models.fmtDay(d.paidDate) : "")
                    + ". Sent to " + bot + (d != null && d.originalMethod ? " to look up the original payment method." : " to verify.");
        }
        return "Archived " + t + ". Sent to " + bot + ".";
    }

    public static String errorMessage(String title, String decision, int status, String serverMsg) {
        String head = PAID.equals(decision) ? "Could not mark \"" + title + "\" paid. " : "Could not archive \"" + title + "\". ";
        if (status == 409) return head + "The report changed; refresh and try again.";
        if (status == 404) return head + "This return is no longer in the report; refresh.";
        if (serverMsg == null || serverMsg.isEmpty()) return head + "Network error; try again.";
        return head + serverMsg;
    }
}
