package space.appplayground.app;

import android.content.Context;
import android.content.SharedPreferences;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.Base64;

import org.json.JSONObject;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * Hardware-backed Android Keystore (AES-256-GCM) encrypted storage for the
 * __Host-apg session cookie, plus a secret-free widget unread cache.
 */
public final class SessionStore {
    private static final String PREF_SESSION = "apg_session_v2";
    private static final String PREF_WIDGET = "apg_widget_cache";
    private static final String KEY_ALIAS = "apg_session_aes_key_v1";
    private static final String K_COOKIE_ENC = "c_enc";
    private static final String K_COOKIE_IV = "c_iv";
    private static final String K_SAVED_AT = "saved_at";
    private static final String K_RESTRICTED = "restricted";
    private static final String K_EXPIRES_AT = "expires_at";   // server-reported expiry (ms), 0 = unknown
    private static final String K_TRUSTED = "trusted";
    // PB-279: stable per-install device id (not a secret) in its own prefs file so
    // clearing the session never changes it.
    private static final String PREF_DEVICE = "apg_device";
    private static final String K_DEVICE_ID = "device_id";

    private final SharedPreferences sessionPrefs;
    private final SharedPreferences widgetPrefs;
    private final SharedPreferences devicePrefs;

    public SessionStore(Context ctx) {
        Context app = ctx.getApplicationContext();
        this.sessionPrefs = app.getSharedPreferences(PREF_SESSION, Context.MODE_PRIVATE);
        this.widgetPrefs = app.getSharedPreferences(PREF_WIDGET, Context.MODE_PRIVATE);
        this.devicePrefs = app.getSharedPreferences(PREF_DEVICE, Context.MODE_PRIVATE);
    }

    private static SecretKey getOrCreateKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) {
            return (SecretKey) ks.getKey(KEY_ALIAS, null);
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(new KeyGenParameterSpec.Builder(
                KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .build());
        return kg.generateKey();
    }

    public synchronized void saveCookie(String cookieValue, boolean restricted) {
        saveCookie(cookieValue, restricted, 0L, false);
    }

    /** PB-279: also stores the server expiry (ms, 0 = unknown) and whether the session is trusted. */
    public synchronized void saveCookie(String cookieValue, boolean restricted, long expiresAt, boolean trusted) {
        if (cookieValue == null || cookieValue.isEmpty()) return;
        try {
            SecretKey key = getOrCreateKey();
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.ENCRYPT_MODE, key);
            byte[] iv = c.getIV();
            byte[] enc = c.doFinal(cookieValue.getBytes(StandardCharsets.UTF_8));
            sessionPrefs.edit()
                    .putString(K_COOKIE_ENC, Base64.encodeToString(enc, Base64.NO_WRAP))
                    .putString(K_COOKIE_IV, Base64.encodeToString(iv, Base64.NO_WRAP))
                    .putLong(K_SAVED_AT, System.currentTimeMillis())
                    .putBoolean(K_RESTRICTED, restricted)
                    .putLong(K_EXPIRES_AT, Math.max(0L, expiresAt))
                    .putBoolean(K_TRUSTED, trusted)
                    .apply();
        } catch (Exception e) {
            // Do not store plaintext cookie if Keystore fails; force re-login.
            clear();
        }
    }

    public synchronized String getCookie() {
        String encB64 = sessionPrefs.getString(K_COOKIE_ENC, null);
        String ivB64 = sessionPrefs.getString(K_COOKIE_IV, null);
        if (encB64 == null || ivB64 == null) return null;
        // PB-279: the old hardcoded 8 h local discard is gone. Keep the cookie until the
        // server-reported expiry (trusted phone: 7 days), fallback 7 days from save. The
        // server stays the authority: a real 401 still clears it.
        long saved = sessionPrefs.getLong(K_SAVED_AT, 0L);
        long expires = sessionPrefs.getLong(K_EXPIRES_AT, 0L);
        if (SessionPolicy.isExpired(System.currentTimeMillis(), saved, expires)) {
            clear();
            return null;
        }
        try {
            SecretKey key = getOrCreateKey();
            Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
            c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, Base64.decode(ivB64, Base64.NO_WRAP)));
            byte[] raw = c.doFinal(Base64.decode(encB64, Base64.NO_WRAP));
            return new String(raw, StandardCharsets.UTF_8);
        } catch (Exception e) {
            clear();
            return null;
        }
    }

    public synchronized boolean isRestricted() {
        return sessionPrefs.getBoolean(K_RESTRICTED, false);
    }

    public synchronized void setRestricted(boolean restricted) {
        sessionPrefs.edit().putBoolean(K_RESTRICTED, restricted).apply();
    }

    public synchronized void clear() {
        sessionPrefs.edit().clear().apply();
    }

    public synchronized boolean hasStoredCookie() {
        return sessionPrefs.getString(K_COOKIE_ENC, null) != null;
    }

    /** Effective local expiry (ms) of the stored session, 0 when none. */
    public synchronized long getExpiresAt() {
        if (!hasStoredCookie()) return 0L;
        return SessionPolicy.effectiveExpiry(sessionPrefs.getLong(K_SAVED_AT, 0L),
                sessionPrefs.getLong(K_EXPIRES_AT, 0L));
    }

    public synchronized long getServerExpiresAt() {
        return sessionPrefs.getLong(K_EXPIRES_AT, 0L);
    }

    public synchronized boolean isTrusted() {
        return hasStoredCookie() && sessionPrefs.getBoolean(K_TRUSTED, false);
    }

    /** Updates trust/expiry from /api/settings without touching the encrypted cookie. */
    public synchronized void setSessionInfo(boolean trusted, long expiresAt) {
        if (!hasStoredCookie()) return;
        SharedPreferences.Editor e = sessionPrefs.edit().putBoolean(K_TRUSTED, trusted);
        if (expiresAt > 0L) e.putLong(K_EXPIRES_AT, expiresAt);
        e.apply();
    }

    /** Stable random per-install device id (SecureRandom UUID), created once. Not a secret. */
    public synchronized String deviceId() {
        String id = devicePrefs.getString(K_DEVICE_ID, null);
        if (!SessionPolicy.isValidDeviceId(id)) {
            id = SessionPolicy.newDeviceId();
            devicePrefs.edit().putString(K_DEVICE_ID, id).commit();
        }
        return id;
    }

    // ---- Secret-free widget cache -------------------------------------------

    public void saveUnreadCache(Map<String, Integer> unread, int total, String today) {
        JSONObject o = new JSONObject();
        try {
            if (unread != null) {
                for (Map.Entry<String, Integer> e : unread.entrySet()) {
                    o.put(e.getKey(), Math.max(0, e.getValue() == null ? 0 : e.getValue()));
                }
            }
        } catch (Exception ignored) {}
        widgetPrefs.edit()
                .putString("unread_json", o.toString())
                .putInt("unread_total", Math.max(0, total))
                .putString("today", today == null ? "" : today)
                .putLong("updated_at", System.currentTimeMillis())
                .apply();
    }

    public int getCachedUnreadTotal() {
        return widgetPrefs.getInt("unread_total", 0);
    }

    public Map<String, Integer> getCachedUnread() {
        Map<String, Integer> out = new LinkedHashMap<>();
        String raw = widgetPrefs.getString("unread_json", "{}");
        try {
            JSONObject o = new JSONObject(raw);
            Iterator<String> it = o.keys();
            while (it.hasNext()) {
                String k = it.next();
                out.put(k, Math.max(0, o.optInt(k, 0)));
            }
        } catch (Exception ignored) {}
        return out;
    }

    public long getCachedUpdatedAt() {
        return widgetPrefs.getLong("updated_at", 0L);
    }
}
