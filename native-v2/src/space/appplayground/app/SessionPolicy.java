package space.appplayground.app;

import java.time.Instant;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * PB-279: pure (no Android framework) session lifetime rules for the trusted phone.
 *
 * v2.4.0 discarded the stored cookie 8 hours after saving it. The server now gives
 * this device a trusted 7-day session, so the local copy lives until the server's
 * reported expiry (fallback: 7 days from save when the server did not report one).
 * Only a real HTTP 401 clears the stored cookie; network errors, timeouts and 5xx
 * responses (e.g. while the server restarts) never do.
 */
public final class SessionPolicy {
    private SessionPolicy() {}

    public static final long TRUSTED_MS = 7L * 24L * 3600L * 1000L;
    /** The removed v2.4.0 local limit, kept only so tests can prove it is gone. */
    public static final long LEGACY_LOCAL_MS = 8L * 3600L * 1000L;
    private static final Pattern DEVICE_ID = Pattern.compile("^[A-Za-z0-9_-]{16,128}$");

    /** Local expiry: server expiry when known, else savedAt + 7 days. 0 = unknown. */
    public static long effectiveExpiry(long savedAt, long serverExpiresAt) {
        if (serverExpiresAt > 0L) return serverExpiresAt;
        if (savedAt > 0L) return savedAt + TRUSTED_MS;
        return 0L;
    }

    /** True when the locally stored cookie should be discarded without asking the server. */
    public static boolean isExpired(long now, long savedAt, long serverExpiresAt) {
        long exp = effectiveExpiry(savedAt, serverExpiresAt);
        return exp > 0L && now >= exp;
    }

    /** Only a real 401 from the server signs the app out. */
    public static boolean shouldClearOn(int httpStatus) {
        return httpStatus == 401;
    }

    /** ISO-8601 instant (e.g. 2026-12-30T07:00:00.000Z) -> epoch ms, 0 when missing/invalid. */
    public static long parseIso(String iso) {
        if (iso == null || iso.trim().isEmpty()) return 0L;
        try {
            return Instant.parse(iso.trim()).toEpochMilli();
        } catch (Exception e) {
            return 0L;
        }
    }

    public static boolean isValidDeviceId(String id) {
        return id != null && DEVICE_ID.matcher(id).matches();
    }

    /** Random per-install id: 32 hex chars of a SecureRandom-backed UUID. */
    public static String newDeviceId() {
        return UUID.randomUUID().toString().replace("-", "");
    }

    /** "samsung SM-F9xx" style label, printable, max 80 chars. */
    public static String deviceLabel(String manufacturer, String model) {
        String m = manufacturer == null ? "" : manufacturer.trim();
        String d = model == null ? "" : model.trim();
        String s = d.toLowerCase().startsWith(m.toLowerCase()) && !m.isEmpty() ? d : (m + " " + d).trim();
        s = s.replaceAll("[\\p{Cntrl}<>]", "").trim();
        if (s.isEmpty()) s = "Android phone";
        return s.length() > 80 ? s.substring(0, 80) : s;
    }
}
