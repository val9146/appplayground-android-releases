package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * PB-291 v2.6.3: owner "Comment / Request Bot Update" model (pure JVM, unit tested).
 * Mirrors the web client (client.js cmtPath / cmtWhen / BOT_NAMES) and the server
 * contract (server.js commentPaths):
 *   GET  /api/reports/:lane/:date/:type[/:trip]/comments           -> { comments: [...] }
 *   POST /api/reports/:lane/:date/:type[/:trip]/comments           { text }
 *   POST /api/reports/:lane/:date/:type[/:trip]/comments/:id/resolve { resolution_note? }
 * The address comes from the report key: day/|rolling/|month/|year/ + date + type
 * (+ trip id for Travel briefs). No query strings, ever.
 */
public final class Comments {
    private Comments() {}

    /** Server limit after trimming (database.js commentText). */
    public static final int MAX = 2000;
    /** Comment list refresh interval while the same report is shown. */
    public static final long REFRESH_MS = 15_000L;

    public static final class Comment {
        public final String id;
        public final String text;
        public final String createdAt;
        public final String status;
        public final String resolvedAt;
        public final String resolutionNote;
        public final String resolvedBy;

        public Comment(String id, String text, String createdAt, String status,
                       String resolvedAt, String resolutionNote, String resolvedBy) {
            this.id = id == null ? "" : id;
            this.text = text == null ? "" : text;
            this.createdAt = createdAt == null ? "" : createdAt;
            this.status = status == null || status.isEmpty() ? "open" : status;
            this.resolvedAt = resolvedAt == null ? "" : resolvedAt;
            this.resolutionNote = resolutionNote == null ? "" : resolutionNote;
            this.resolvedBy = resolvedBy == null ? "" : resolvedBy;
        }

        public boolean isOpen() { return !"resolved".equals(status); }
    }

    // ---- bot names ---------------------------------------------------------------------

    public static String botName(String lane) {
        if (lane == null) return "the bot";
        switch (lane) {
            case "stock": return "Stock Bot";
            case "returns": return "Return Bot";
            case "cards": return "Credit Card Max";
            case "health": return "Health Bot";
            case "united": return "UNITED FA BOT";
            case "claims": return "UNITED FA BOT";
            case "privacy": return "Privacy Scrubber";
            case "usage": return "Usage Ops";
            case "settlements": return "Robo 2";
            case "travel": return "Travel Bot";
            case "rep": return "Rep Bot";
            case "pricedrop": return "PurchaseBot";
            default: return Models.humanLabel(lane) + " bot";
        }
    }

    /** "Resolved by you" (owner) or the resolving bot's name. */
    public static String resolverName(String lane, Comment c) {
        if (c == null || c.resolvedBy.isEmpty()) return botName(lane);
        if ("owner".equals(c.resolvedBy)) return "you";
        return botName(c.resolvedBy);
    }

    // ---- API paths -----------------------------------------------------------------------

    /** RFC 3986 path-segment encoding (URLEncoder's '+' for space is wrong in a path). */
    public static String enc(String s) {
        if (s == null) return "";
        try {
            return URLEncoder.encode(s, "UTF-8").replace("+", "%20").replace("*", "%2A").replace("%7E", "~");
        } catch (UnsupportedEncodingException e) {
            throw new IllegalStateException(e);
        }
    }

    /** Parts of a supported report key: {date, type, trip-or-null}, or null. */
    public static String[] keyParts(String key) {
        if (key == null) return null;
        String[] p = key.split("/", -1);
        if (p.length < 3 || p.length > 4) return null;
        if (!("day".equals(p[0]) || "rolling".equals(p[0]) || "month".equals(p[0]) || "year".equals(p[0]))) return null;
        if (p[1].isEmpty() || p[2].isEmpty()) return null;
        String trip = p.length == 4 && !p[3].isEmpty() ? p[3] : null;
        if (p.length == 4 && trip == null) return null;
        return new String[]{p[1], p[2], trip};
    }

    /** /api/reports/<lane>/<date>/<type>[/<trip>]/comments for a report key, or null. */
    public static String path(String lane, String key) {
        if (lane == null || lane.isEmpty()) return null;
        String[] p = keyParts(key);
        if (p == null) return null;
        return "/api/reports/" + enc(lane) + "/" + enc(p[0]) + "/" + enc(p[1])
                + (p[2] != null ? "/" + enc(p[2]) : "") + "/comments";
    }

    /**
     * PB-336 v2.6.10: /api/reports/health/<date>/<type>/export/pdf for a Health day/
     * report key (the designed Health Report PDF), or null for any other key shape.
     */
    public static String healthPdfPath(String key) {
        if (key == null || !key.startsWith("day/")) return null;
        String[] p = keyParts(key);
        if (p == null || p[2] != null) return null;
        if (!p[0].matches("^\\d{4}-\\d{2}-\\d{2}$") || !p[1].matches("^[a-z0-9_-]{1,64}$")) return null;
        return "/api/reports/health/" + p[0] + "/" + p[1] + "/export/pdf";
    }

    /**
     * PB-336: download name for the Health PDF. The server's Content-Disposition
     * filename when it is a plain "*.pdf" name, else Health-Report-<date>.pdf.
     */
    public static String healthPdfName(String contentDisposition, String key) {
        if (contentDisposition != null) {
            int i = contentDisposition.indexOf("filename=");
            if (i >= 0) {
                String fn = contentDisposition.substring(i + 9).replace("\"", "").trim();
                int semi = fn.indexOf(';');
                if (semi > 0) fn = fn.substring(0, semi).trim();
                if (fn.matches("^[A-Za-z0-9][A-Za-z0-9._-]{0,79}\\.pdf$")) return fn;
            }
        }
        String[] p = keyParts(key);
        String date = p != null && p[0].matches("^\\d{4}-\\d{2}-\\d{2}$") ? p[0] : null;
        return date != null ? "Health-Report-" + date + ".pdf" : "Health-Report.pdf";
    }

    /** .../comments/<id>/resolve, or null when the id is not a server comment id. */
    public static String resolvePath(String lane, String key, String id) {
        String base = path(lane, key);
        if (base == null || !isId(id)) return null;
        return base + "/" + enc(id) + "/resolve";
    }

    public static boolean isId(String id) {
        return id != null && id.matches("^[a-z0-9]{12,40}$");
    }

    // ---- payloads / validation -------------------------------------------------------------

    /** Error text for an invalid draft, or null when it can be sent. */
    public static String validate(String text) {
        String t = clean(text);
        if (t.isEmpty()) return "Type a comment first.";
        if (t.length() > MAX) return "Keep it under " + MAX + " characters.";
        return null;
    }

    /** Same normalisation the server applies before its length check (CRLF -> LF, trim). */
    public static String clean(String text) {
        if (text == null) return "";
        return text.replace("\r\n", "\n").replace('\r', '\n').trim();
    }

    public static String payload(String text) {
        JSONObject o = new JSONObject();
        try { o.put("text", clean(text)); } catch (Exception ignored) {}
        return o.toString();
    }

    public static String resolvePayload(String note) {
        JSONObject o = new JSONObject();
        String n = clean(note);
        try { if (!n.isEmpty()) o.put("resolution_note", n); } catch (Exception ignored) {}
        return o.toString();
    }

    // ---- parsing -------------------------------------------------------------------------

    private static String str(JSONObject o, String k) {
        if (o == null || !o.has(k) || o.isNull(k)) return "";
        Object v = o.opt(k);
        return v == null ? "" : String.valueOf(v);
    }

    public static Comment fromJson(JSONObject o) {
        if (o == null) return null;
        String id = str(o, "id");
        String text = str(o, "text");
        if (id.isEmpty() && text.isEmpty()) return null;
        return new Comment(id, text, str(o, "created_at"), str(o, "status"), str(o, "resolved_at"),
                str(o, "resolution_note"), str(o, "resolved_by"));
    }

    /** { comments: [...] } (or a bare array) -> newest first. Malformed entries are skipped. */
    public static List<Comment> parseList(String body) {
        List<Comment> out = new ArrayList<>();
        if (body == null) return out;
        String b = body.trim();
        if (b.isEmpty()) return out;
        try {
            JSONArray arr = b.startsWith("[") ? new JSONArray(b) : new JSONObject(b).optJSONArray("comments");
            if (arr == null) return out;
            for (int i = 0; i < arr.length(); i++) {
                Comment c = fromJson(arr.optJSONObject(i));
                if (c != null) out.add(c);
            }
        } catch (Exception e) {
            throw new IllegalArgumentException("Invalid comments response");
        }
        // Server sends newest first; keep that order stable even if it ever changes.
        List<Comment> sorted = new ArrayList<>(out);
        Collections.sort(sorted, (a, c) -> {
            int r = c.createdAt.compareTo(a.createdAt);
            return r != 0 ? r : c.id.compareTo(a.id);
        });
        return sorted;
    }

    public static Comment parseOne(String body) {
        try {
            JSONObject o = new JSONObject(body);
            if (o.optJSONObject("comment") != null) o = o.optJSONObject("comment");
            return fromJson(o);
        } catch (Exception e) {
            return null;
        }
    }

    public static int openCount(List<Comment> list) {
        int n = 0;
        if (list != null) for (Comment c : list) if (c.isOpen()) n++;
        return n;
    }

    /** "2 open · 1 resolved" (web cmtCount). */
    public static String countLine(List<Comment> list) {
        if (list == null) return "";
        int open = openCount(list);
        return open + " open · " + (list.size() - open) + " resolved";
    }

    // ---- time --------------------------------------------------------------------------------

    private static final ZoneId CENTRAL = ZoneId.of("America/Chicago");
    private static final DateTimeFormatter WHEN =
            DateTimeFormatter.ofPattern("MMM d, yyyy, h:mm a z", Locale.US).withZone(CENTRAL);

    /** ISO instant -> "Dec 23, 2026, 6:45 PM CST" (America/Chicago), "" when unparseable. */
    public static String fmtWhen(String iso) {
        if (iso == null || iso.trim().isEmpty()) return "";
        String s = iso.trim();
        Instant t;
        try {
            t = Instant.parse(s);
        } catch (Exception e) {
            try {
                t = OffsetDateTime.parse(s).toInstant();
            } catch (Exception e2) {
                return "";
            }
        }
        return WHEN.format(t);
    }

    // ---- labels ----------------------------------------------------------------------------

    /** "Holding Pay · Dec 23, 2026" / "Trip Brief · ABC123 · Dec 23, 2026" / "Monthly · 2026-11". */
    public static String reportLabel(String lane, String key) {
        String[] p = keyParts(key);
        if (p == null) return "";
        String name = Models.typeLabel(lane, p[1]);
        String when = p[0].matches("^\\d{4}-\\d{2}-\\d{2}$") ? Models.fmtDay(p[0]) : p[0];
        return name + (p[2] != null ? " · " + p[2] : "") + " · " + when;
    }

    /** "Sent to <Bot> via MCP". */
    public static String sentLine(String lane) {
        return "Sent to " + botName(lane) + " via MCP";
    }
}
