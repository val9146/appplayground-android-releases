package space.appplayground.app;

import org.json.JSONObject;

import java.util.Base64;
import java.util.regex.Pattern;

/**
 * PB-279 v2.5.1: pure (no Android framework) rules for biometric sign-in, so they
 * can be unit tested on the JVM.
 *
 * Security model: the raw password is never stored. After a password sign-in the
 * server issues a random, device-bound refresh token (only its SHA-256 digest is
 * kept server-side). The phone encrypts that token with an Android Keystore
 * AES-256-GCM key that requires a strong biometric for every use, and stores only
 * "v1:" + base64(iv) + ":" + base64(ciphertext) in app-private prefs.
 */
public final class BiometricPolicy {
    private BiometricPolicy() {}

    public static final int MIN_SDK = 28;          // framework BiometricPrompt
    public static final String BLOB_PREFIX = "v1:";
    private static final Pattern TOKEN = Pattern.compile("^[A-Za-z0-9_-]{43}$");

    // android.hardware.biometrics.BiometricManager result codes (API 29+), copied
    // so this class stays framework-free.
    public static final int BM_SUCCESS = 0;
    public static final int BM_ERROR_HW_UNAVAILABLE = 1;
    public static final int BM_ERROR_NONE_ENROLLED = 11;
    public static final int BM_ERROR_NO_HARDWARE = 12;
    public static final int BM_ERROR_SECURITY_UPDATE_REQUIRED = 15;

    // android.hardware.biometrics.BiometricPrompt error codes.
    public static final int BP_ERROR_HW_UNAVAILABLE = 1;
    public static final int BP_ERROR_UNABLE_TO_PROCESS = 2;
    public static final int BP_ERROR_TIMEOUT = 3;
    public static final int BP_ERROR_CANCELED = 5;
    public static final int BP_ERROR_LOCKOUT = 7;
    public static final int BP_ERROR_LOCKOUT_PERMANENT = 9;
    public static final int BP_ERROR_USER_CANCELED = 10;
    public static final int BP_ERROR_NO_BIOMETRICS = 11;
    public static final int BP_ERROR_HW_NOT_PRESENT = 12;
    public static final int BP_ERROR_NEGATIVE_BUTTON = 13;

    public enum Availability { UNSUPPORTED_SDK, NO_HARDWARE, NOT_ENROLLED, UNAVAILABLE, AVAILABLE }

    /** Maps SDK level + BiometricManager.canAuthenticate(BIOMETRIC_STRONG) result. */
    public static Availability availability(int sdk, int canAuthenticate) {
        if (sdk < MIN_SDK) return Availability.UNSUPPORTED_SDK;
        switch (canAuthenticate) {
            case BM_SUCCESS: return Availability.AVAILABLE;
            case BM_ERROR_NONE_ENROLLED: return Availability.NOT_ENROLLED;
            case BM_ERROR_NO_HARDWARE: return Availability.NO_HARDWARE;
            default: return Availability.UNAVAILABLE;
        }
    }

    /** API 28 has no BiometricManager: decide from hardware features + secure lock screen. */
    public static Availability availabilityApi28(boolean hasBiometricFeature, boolean deviceSecure) {
        if (!hasBiometricFeature) return Availability.NO_HARDWARE;
        if (!deviceSecure) return Availability.NOT_ENROLLED;
        return Availability.AVAILABLE;
    }

    /** Whether to show any biometric UI at all (API 26-27 / no hardware: hidden). */
    public static boolean showSettingsCard(Availability a) {
        return a != Availability.UNSUPPORTED_SDK && a != Availability.NO_HARDWARE;
    }

    public static String availabilityText(Availability a) {
        switch (a) {
            case AVAILABLE: return "Available";
            case NOT_ENROLLED: return "No fingerprint or face enrolled on this phone";
            case NO_HARDWARE: return "No biometric hardware";
            case UNSUPPORTED_SDK: return "Requires Android 9 or later";
            default: return "Temporarily unavailable";
        }
    }

    /** Login screen: show "Sign in with Biometrics" only when enrolled here and usable now. */
    public static boolean showLoginButton(Availability a, boolean enrolledLocally) {
        return enrolledLocally && a == Availability.AVAILABLE;
    }

    /**
     * Offer "Use fingerprint / face to sign in next time?" once, after a successful
     * password sign-in on a trusted (7-day) session that is not restricted.
     */
    public static boolean shouldOfferEnrollment(Availability a, boolean enrolledLocally, boolean alreadyOffered,
                                                boolean trustedSession, boolean mustChange) {
        return a == Availability.AVAILABLE && !enrolledLocally && !alreadyOffered && trustedSession && !mustChange;
    }

    /** Auto-prompt once when the login screen appears because the session expired. */
    public static boolean shouldAutoPrompt(boolean sessionExpired, Availability a, boolean enrolledLocally,
                                           boolean alreadyAutoPrompted) {
        return sessionExpired && !alreadyAutoPrompted && showLoginButton(a, enrolledLocally);
    }

    // ---- Prompt outcome -----------------------------------------------------

    public enum PromptAction { SILENT_FALLBACK, SHOW_MESSAGE, CLEAR_ENROLLMENT }

    /** What to do with a BiometricPrompt onAuthenticationError code. */
    public static PromptAction onPromptError(int code) {
        switch (code) {
            case BP_ERROR_CANCELED:
            case BP_ERROR_USER_CANCELED:
            case BP_ERROR_NEGATIVE_BUTTON:
                return PromptAction.SILENT_FALLBACK;
            case BP_ERROR_NO_BIOMETRICS:
                // Every fingerprint/face was removed: the bound key is useless now.
                return PromptAction.CLEAR_ENROLLMENT;
            default:
                return PromptAction.SHOW_MESSAGE;
        }
    }

    public static String promptErrorMessage(int code) {
        switch (code) {
            case BP_ERROR_LOCKOUT:
                return "Too many biometric attempts. Use your password, or try again in 30 seconds.";
            case BP_ERROR_LOCKOUT_PERMANENT:
                return "Biometrics are locked. Unlock your phone with its PIN first, or use your password.";
            case BP_ERROR_NO_BIOMETRICS:
                return "No fingerprint or face is enrolled anymore. Sign in with your password.";
            case BP_ERROR_TIMEOUT:
                return "Biometric prompt timed out. Try again or use your password.";
            case BP_ERROR_HW_UNAVAILABLE:
            case BP_ERROR_HW_NOT_PRESENT:
                return "Biometrics are unavailable right now. Use your password.";
            case BP_ERROR_CANCELED:
            case BP_ERROR_USER_CANCELED:
            case BP_ERROR_NEGATIVE_BUTTON:
                return "";
            default:
                return "Biometric sign-in failed. Use your password.";
        }
    }

    public static final String KEY_INVALIDATED_MESSAGE =
            "Biometrics changed on this phone. Sign in with your password, then turn biometric sign-in on again.";

    // ---- Server response handling ------------------------------------------

    public enum ServerAction { SIGNED_IN, CLEAR_ENROLLMENT, LOCKED_KEEP, KEEP_RETRY }

    /** POST /auth/biometric HTTP status -> action. Only 401 / 400 drop the enrollment. */
    public static ServerAction onServerStatus(int status) {
        if (status >= 200 && status < 300) return ServerAction.SIGNED_IN;
        if (status == 401 || status == 400) return ServerAction.CLEAR_ENROLLMENT;
        if (status == 429) return ServerAction.LOCKED_KEEP;
        return ServerAction.KEEP_RETRY; // 5xx, 403 (proxy), network: keep for later
    }

    public static String serverMessage(int status) {
        switch (onServerStatus(status)) {
            case CLEAR_ENROLLMENT:
                return "Biometric sign-in was turned off for this phone (password changed or devices signed out). Sign in with your password.";
            case LOCKED_KEEP:
                return "Too many attempts. Try again later or use your password.";
            case KEEP_RETRY:
                return "App Playground is not reachable right now. Try again or use your password.";
            default:
                return "";
        }
    }

    /** Refresh token from POST /api/devices/biometric/enroll, or null when invalid. */
    public static String parseEnrollResponse(String json) {
        try {
            JSONObject o = new JSONObject(json);
            if (!o.optBoolean("ok", false)) return null;
            String t = o.optString("refresh_token", "");
            return isValidToken(t) ? t : null;
        } catch (Exception e) {
            return null;
        }
    }

    public static boolean isValidToken(String t) {
        return t != null && TOKEN.matcher(t).matches();
    }

    /**
     * Local/server consistency: if the server reports this trusted session's device is
     * no longer enrolled (revoked elsewhere: password change, revoke-all), drop the
     * local copy. Unknown server state (untrusted session / not loaded) keeps it.
     */
    public static boolean shouldDropLocal(boolean enrolledLocally, boolean sessionTrusted,
                                          Boolean serverEnrolled) {
        return enrolledLocally && sessionTrusted && serverEnrolled != null && !serverEnrolled;
    }

    // ---- Encrypted token storage format (no crypto here) --------------------

    public static final class Blob {
        public final byte[] iv;
        public final byte[] ciphertext;
        Blob(byte[] iv, byte[] ciphertext) {
            this.iv = iv;
            this.ciphertext = ciphertext;
        }
    }

    /** "v1:" + base64(iv) + ":" + base64(ciphertext). GCM IV is 12 bytes; ciphertext includes the 16-byte tag. */
    public static String formatBlob(byte[] iv, byte[] ciphertext) {
        if (iv == null || ciphertext == null || iv.length < 12 || iv.length > 16 || ciphertext.length < 17) {
            throw new IllegalArgumentException("invalid blob");
        }
        Base64.Encoder e = Base64.getEncoder();
        return BLOB_PREFIX + e.encodeToString(iv) + ":" + e.encodeToString(ciphertext);
    }

    /** Parses a stored blob; null when missing / malformed / unknown version. */
    public static Blob parseBlob(String s) {
        if (s == null || !s.startsWith(BLOB_PREFIX)) return null;
        String rest = s.substring(BLOB_PREFIX.length());
        int i = rest.indexOf(':');
        if (i <= 0 || i != rest.lastIndexOf(':') || i == rest.length() - 1) return null;
        try {
            Base64.Decoder d = Base64.getDecoder();
            byte[] iv = d.decode(rest.substring(0, i));
            byte[] ct = d.decode(rest.substring(i + 1));
            if (iv.length < 12 || iv.length > 16 || ct.length < 17 || ct.length > 512) return null;
            return new Blob(iv, ct);
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
