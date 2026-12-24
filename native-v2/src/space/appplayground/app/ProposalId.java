package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.text.Normalizer;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * PB-297 fix1 (v2.6.5): Usage Ops proposal identity + Approve / Deny API contract
 * (pure JVM, unit tested). Exact port of the server/web module proposal-id.js so the
 * id the app sends is the id the server records:
 *   - explicit "id" (trimmed) when it matches ^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$
 *   - else "p-" + 11-char base36 cyrb53 hash of the normalized title ("proposal"),
 *     normalized = NFKC, lowercased, every run of non letters/digits -> one space, trimmed.
 * Endpoints (owner session, same Origin/JSON handling as comments):
 *   GET  /api/reports/usage/:date/:type/proposals/decisions -> { decided_ids: [...] }
 *   POST /api/reports/usage/:date/:type/proposals/decision  { proposal_id, decision }
 * Only day/ and rolling/ usage reports take decisions.
 */
public final class ProposalId {
    private ProposalId() {}

    public static final Pattern ID_RE = Pattern.compile("^[A-Za-z0-9][A-Za-z0-9_-]{0,63}$");
    private static final Pattern NON_ALNUM = Pattern.compile("[^\\p{L}\\p{N}]+");
    private static final Pattern DATE_RE = Pattern.compile("^\\d{4}-\\d{2}-\\d{2}$");

    /** JS normalizeProposalTitle: NFKC, toLowerCase, non letter/digit runs -> " ", trim. */
    public static String normalizeTitle(Object title) {
        String s = title == null || title == JSONObject.NULL ? "" : String.valueOf(title);
        s = Normalizer.normalize(s, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        s = NON_ALNUM.matcher(s).replaceAll(" ");
        return s.trim();
    }

    /** cyrb53 (seed 0), identical to the JS version: UTF-16 code units, Math.imul, >>>. */
    public static long cyrb53(String str) {
        int h1 = 0xdeadbeef, h2 = 0x41c6ce57;
        for (int i = 0; i < str.length(); i++) {
            int ch = str.charAt(i);
            h1 = (h1 ^ ch) * (int) 2654435761L;
            h2 = (h2 ^ ch) * 1597334677;
        }
        h1 = ((h1 ^ (h1 >>> 16)) * (int) 2246822507L) ^ ((h2 ^ (h2 >>> 13)) * (int) 3266489909L);
        h2 = ((h2 ^ (h2 >>> 16)) * (int) 2246822507L) ^ ((h1 ^ (h1 >>> 13)) * (int) 3266489909L);
        return 4294967296L * (2097151L & h2) + (h1 & 0xFFFFFFFFL);
    }

    /** "p-" + 11 base36 chars of the hash of the normalized title. */
    public static String derived(Object title) {
        String b = Long.toString(cyrb53(normalizeTitle(title)), 36);
        StringBuilder sb = new StringBuilder("p-");
        for (int i = b.length(); i < 11; i++) sb.append('0');
        return sb.append(b).toString();
    }

    /** Resolved id: the proposal's own valid "id", else the derived one. */
    public static String of(JSONObject p) {
        if (p == null) return derived(null);
        Object own = p.opt("id");
        if (own instanceof String) {
            String t = jsTrim((String) own);
            if (!t.isEmpty() && ID_RE.matcher(t).matches()) return t;
        }
        Object title = p.opt("proposal");
        return derived(title == null || title == JSONObject.NULL ? null : title);
    }

    /** JS String.prototype.trim (whitespace + line terminators incl. U+FEFF/U+00A0). */
    static String jsTrim(String s) {
        int a = 0, b = s.length();
        while (a < b && isJsSpace(s.charAt(a))) a++;
        while (b > a && isJsSpace(s.charAt(b - 1))) b--;
        return s.substring(a, b);
    }

    private static boolean isJsSpace(char c) {
        return c == '\t' || c == '\n' || c == 0x0B || c == '\f' || c == '\r' || c == ' ' || c == 0xA0
                || c == 0xFEFF || c == 0x2028 || c == 0x2029 || Character.getType(c) == Character.SPACE_SEPARATOR;
    }

    /**
     * JS savingsText: display text for est_credit_savings, or null when missing/blank.
     * {value: 12, unit: "credits/week"} -> "12 credits/week"; {value: 8, unit: "% of weekly limit"}
     * -> "8% of weekly limit"; "about 10 credits" -> same; 12 -> "12" (no invented unit).
     */
    public static String savingsText(Object v) {
        if (v == null || v == JSONObject.NULL) return null;
        if (v instanceof Number) return plainNumber((Number) v);
        if (v instanceof String) { String t = jsTrim((String) v); return t.isEmpty() ? null : t; }
        if (v instanceof JSONObject) {
            JSONObject o = (JSONObject) v;
            Object u = o.opt("unit"), val = o.opt("value");
            String unit = u instanceof String ? jsTrim((String) u) : "";
            String value = val instanceof Number ? plainNumber((Number) val)
                    : val instanceof String ? jsTrim((String) val) : "";
            if (value == null) value = "";
            if (value.isEmpty()) return unit.isEmpty() ? null : unit;
            if (unit.isEmpty()) return value;
            return unit.startsWith("%") ? value + unit : value + " " + unit;
        }
        return null;
    }

    /** Text shown on the "Estimated credit savings" row of every proposal card (web: "Not estimated"). */
    public static final String NOT_ESTIMATED = "Not estimated";

    public static String savingsLine(Object v) {
        String t = savingsText(v);
        return t == null ? NOT_ESTIMATED : t;
    }

    /** JS String(n) for finite numbers (12 -> "12", 4.5 -> "4.5"); null for NaN/Infinity. */
    static String plainNumber(Number n) {
        double d = n.doubleValue();
        if (Double.isNaN(d) || Double.isInfinite(d)) return null;
        if (d == Math.rint(d) && Math.abs(d) < 1e15) return Long.toString((long) d);
        return new java.math.BigDecimal(Double.toString(d)).stripTrailingZeros().toPlainString();
    }

    // ---- API contract ----------------------------------------------------------------

    /** /api/reports/usage/<date>/<type>/proposals for a day/ or rolling/ usage report key, else null. */
    public static String basePath(String lane, String key) {
        if (!"usage".equals(lane) || key == null) return null;
        String[] p = key.split("/", -1);
        if (p.length != 3) return null;
        if (!("day".equals(p[0]) || "rolling".equals(p[0]))) return null;
        if (!DATE_RE.matcher(p[1]).matches() || p[2].isEmpty()) return null;
        return "/api/reports/usage/" + Comments.enc(p[1]) + "/" + Comments.enc(p[2]) + "/proposals";
    }

    public static String decisionsPath(String lane, String key) {
        String b = basePath(lane, key);
        return b == null ? null : b + "/decisions";
    }

    public static String decisionPath(String lane, String key) {
        String b = basePath(lane, key);
        return b == null ? null : b + "/decision";
    }

    public static boolean validDecision(String d) {
        return "approve".equals(d) || "deny".equals(d);
    }

    /** {"proposal_id": id, "decision": "approve"|"deny"}. */
    public static String payload(String id, String decision) {
        try {
            return new JSONObject().put("proposal_id", id).put("decision", decision).toString();
        } catch (Exception e) {
            throw new IllegalStateException(e);
        }
    }

    /** decided_ids of a GET .../proposals/decisions body. */
    public static Set<String> parseDecided(String body) throws Exception {
        JSONObject o = new JSONObject(body);
        JSONArray a = o.optJSONArray("decided_ids");
        Set<String> out = new HashSet<>();
        if (a != null) for (int i = 0; i < a.length(); i++) {
            Object v = a.opt(i);
            if (v instanceof String) out.add((String) v);
        }
        return Collections.unmodifiableSet(out);
    }

    /** Result of POST .../proposals/decision. */
    public static final class Result {
        public final boolean created;
        public final String proposalId;
        /** The recorded decision ("approve"/"deny"); may differ from the tap if already decided. */
        public final String decision;
        public Result(boolean created, String proposalId, String decision) {
            this.created = created;
            this.proposalId = proposalId;
            this.decision = decision;
        }
    }

    public static Result parseResult(String body, String fallbackId, String fallbackDecision) throws Exception {
        JSONObject o = new JSONObject(body);
        JSONObject d = o.optJSONObject("decision");
        String id = o.optString("proposal_id", "");
        String dec = d != null ? d.optString("decision", "") : "";
        return new Result(o.optBoolean("created", true), id.isEmpty() ? fallbackId : id,
                validDecision(dec) ? dec : fallbackDecision);
    }

    /** Status line after a decision (mirrors the web copy). */
    public static String successMessage(String title, String tapped, Result r) {
        String bot = Comments.botName("usage");
        if (r != null && !r.created && r.decision != null && !r.decision.equals(tapped))
            return "\u201C" + title + "\u201D was already " + ("approve".equals(r.decision) ? "approved" : "denied") + ".";
        return "approve".equals(tapped)
                ? "Approved \u201C" + title + "\u201D. Sent to " + bot + " to implement."
                : "Denied \u201C" + title + "\u201D. " + bot + " has been notified.";
    }

    public static String errorMessage(String title, String tapped, int status, String serverMsg) {
        String what = "Could not " + tapped + " \u201C" + title + "\u201D. ";
        if (status == 404 && "Proposal not found".equals(serverMsg))
            return what + "This proposal is no longer in the report; refresh.";
        if (serverMsg == null || serverMsg.isEmpty()) return what + "Check your connection and try again.";
        return what + serverMsg;
    }

    /** "N proposals awaiting review". */
    public static String awaiting(int n) {
        return n + " proposal" + (n == 1 ? "" : "s") + " awaiting review";
    }
}
