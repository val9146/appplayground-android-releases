package space.appplayground.app;

import android.app.Activity;
import android.app.KeyguardManager;
import android.content.Context;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.biometrics.BiometricManager;
import android.hardware.biometrics.BiometricPrompt;
import android.os.Build;
import android.os.CancellationSignal;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyPermanentlyInvalidatedException;
import android.security.keystore.KeyProperties;

import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.util.Arrays;
import java.util.concurrent.Executor;

import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/**
 * PB-279 v2.5.1: biometric sign-in (framework BiometricPrompt, API 28+; no AndroidX).
 *
 * The server-issued refresh token is encrypted with an Android Keystore AES-256-GCM
 * key that requires a strong biometric for EVERY use (API 30+:
 * setUserAuthenticationParameters(0, AUTH_BIOMETRIC_STRONG); API 28-29:
 * setUserAuthenticationValidityDurationSeconds(-1)) and is invalidated when a new
 * biometric is enrolled. The Cipher is unlocked only via BiometricPrompt.CryptoObject.
 * Only "v1:iv:ciphertext" is stored (prefs apg_biometric). The raw password is never
 * stored; tokens are never logged. Every API 28+ call is behind an SDK check: on
 * API 26-27 availability() returns UNSUPPORTED_SDK and the UI hides all options.
 */
public final class BiometricAuth {
    private BiometricAuth() {}

    private static final String PREFS = "apg_biometric";
    private static final String KEY_ALIAS = "apg_biometric_token_key_v1";
    private static final String K_BLOB = "blob";
    private static final String K_ENROLLED_AT = "enrolled_at";
    private static final String K_OFFERED = "offered";

    public interface Callback {
        /** Biometric accepted; the cipher is now authorized for one operation. */
        void onAuthenticated(Cipher cipher);
        /** Prompt ended without success (cancel, lockout, error). */
        void onError(int code, String message);
    }

    private static SharedPreferences prefs(Context c) {
        return c.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Availability -------------------------------------------------------

    @SuppressWarnings("deprecation") // canAuthenticate() is the only API 29 option
    public static BiometricPolicy.Availability availability(Context ctx) {
        int sdk = Build.VERSION.SDK_INT;
        if (sdk < BiometricPolicy.MIN_SDK) return BiometricPolicy.Availability.UNSUPPORTED_SDK;
        try {
            if (sdk >= 30) {
                BiometricManager bm = ctx.getSystemService(BiometricManager.class);
                if (bm == null) return BiometricPolicy.Availability.NO_HARDWARE;
                return BiometricPolicy.availability(sdk,
                        bm.canAuthenticate(BiometricManager.Authenticators.BIOMETRIC_STRONG));
            }
            if (sdk == 29) {
                BiometricManager bm = ctx.getSystemService(BiometricManager.class);
                if (bm == null) return BiometricPolicy.Availability.NO_HARDWARE;
                return BiometricPolicy.availability(sdk, bm.canAuthenticate());
            }
            PackageManager pm = ctx.getPackageManager();
            boolean feature = pm.hasSystemFeature(PackageManager.FEATURE_FINGERPRINT)
                    || pm.hasSystemFeature("android.hardware.biometrics.face")
                    || pm.hasSystemFeature("android.hardware.biometrics.iris");
            KeyguardManager km = ctx.getSystemService(KeyguardManager.class);
            return BiometricPolicy.availabilityApi28(feature, km != null && km.isDeviceSecure());
        } catch (Exception e) {
            return BiometricPolicy.Availability.UNAVAILABLE;
        }
    }

    // ---- Local enrollment state --------------------------------------------

    public static boolean isEnrolled(Context ctx) {
        return BiometricPolicy.parseBlob(prefs(ctx).getString(K_BLOB, null)) != null;
    }

    public static long enrolledAt(Context ctx) {
        return prefs(ctx).getLong(K_ENROLLED_AT, 0L);
    }

    public static boolean wasOffered(Context ctx) {
        return prefs(ctx).getBoolean(K_OFFERED, false);
    }

    public static void markOffered(Context ctx) {
        prefs(ctx).edit().putBoolean(K_OFFERED, true).apply();
    }

    /** Drops the encrypted token and the Keystore key (the offer flag is kept). */
    public static synchronized void clear(Context ctx) {
        prefs(ctx).edit().remove(K_BLOB).remove(K_ENROLLED_AT).commit();
        try {
            KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
            ks.load(null);
            if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        } catch (Exception ignored) {}
    }

    // ---- Keystore -----------------------------------------------------------

    @SuppressWarnings("deprecation")
    private static SecretKey createKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        if (ks.containsAlias(KEY_ALIAS)) ks.deleteEntry(KEY_ALIAS);
        KeyGenParameterSpec.Builder b = new KeyGenParameterSpec.Builder(KEY_ALIAS,
                KeyProperties.PURPOSE_ENCRYPT | KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE)
                .setKeySize(256)
                .setUserAuthenticationRequired(true)
                .setInvalidatedByBiometricEnrollment(true);
        if (Build.VERSION.SDK_INT >= 30) {
            b.setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG);
        } else {
            b.setUserAuthenticationValidityDurationSeconds(-1);
        }
        KeyGenerator kg = KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES, "AndroidKeyStore");
        kg.init(b.build());
        return kg.generateKey();
    }

    private static SecretKey existingKey() throws Exception {
        KeyStore ks = KeyStore.getInstance("AndroidKeyStore");
        ks.load(null);
        return (SecretKey) ks.getKey(KEY_ALIAS, null);
    }

    /** Fresh key + ENCRYPT cipher for enrollment (needs a biometric before doFinal). */
    public static Cipher newEncryptCipher() throws Exception {
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.ENCRYPT_MODE, createKey());
        return c;
    }

    /**
     * DECRYPT cipher for the stored token. Throws KeyPermanentlyInvalidatedException
     * when biometrics changed (new fingerprint/face enrolled, or all removed).
     */
    public static Cipher decryptCipher(Context ctx) throws Exception {
        BiometricPolicy.Blob blob = BiometricPolicy.parseBlob(prefs(ctx).getString(K_BLOB, null));
        if (blob == null) throw new IllegalStateException("not enrolled");
        SecretKey key = existingKey();
        if (key == null) throw new KeyPermanentlyInvalidatedException("key missing");
        Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
        c.init(Cipher.DECRYPT_MODE, key, new GCMParameterSpec(128, blob.iv));
        return c;
    }

    public static boolean isInvalidatedKey(Throwable e) {
        for (Throwable t = e; t != null; t = t.getCause()) {
            if (t instanceof KeyPermanentlyInvalidatedException) return true;
            if (t instanceof java.security.UnrecoverableKeyException) return true;
        }
        return false;
    }

    /** After an authenticated ENCRYPT cipher: encrypts and stores the token. */
    public static synchronized void storeToken(Context ctx, Cipher authorizedEncrypt, String token) throws Exception {
        if (!BiometricPolicy.isValidToken(token)) throw new IllegalArgumentException("invalid token");
        byte[] raw = token.getBytes(StandardCharsets.UTF_8);
        try {
            byte[] ct = authorizedEncrypt.doFinal(raw);
            String blob = BiometricPolicy.formatBlob(authorizedEncrypt.getIV(), ct);
            prefs(ctx).edit().putString(K_BLOB, blob)
                    .putLong(K_ENROLLED_AT, System.currentTimeMillis()).commit();
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    /** After an authenticated DECRYPT cipher: returns the token (caller must not log it). */
    public static String readToken(Context ctx, Cipher authorizedDecrypt) throws Exception {
        BiometricPolicy.Blob blob = BiometricPolicy.parseBlob(prefs(ctx).getString(K_BLOB, null));
        if (blob == null) throw new IllegalStateException("not enrolled");
        byte[] raw = authorizedDecrypt.doFinal(blob.ciphertext);
        try {
            String t = new String(raw, StandardCharsets.UTF_8);
            if (!BiometricPolicy.isValidToken(t)) throw new IllegalStateException("bad token");
            return t;
        } finally {
            Arrays.fill(raw, (byte) 0);
        }
    }

    // ---- Prompt -------------------------------------------------------------

    /** Shows the system biometric prompt bound to the cipher. API 28+ only. */
    public static CancellationSignal prompt(final Activity activity, String title, String subtitle,
                                            final Cipher cipher, final Callback cb) {
        if (Build.VERSION.SDK_INT < BiometricPolicy.MIN_SDK) {
            cb.onError(BiometricPolicy.BP_ERROR_HW_NOT_PRESENT, BiometricPolicy.promptErrorMessage(BiometricPolicy.BP_ERROR_HW_NOT_PRESENT));
            return null;
        }
        final Executor main = activity.getMainExecutor();
        final boolean[] done = {false};
        BiometricPrompt.Builder b = new BiometricPrompt.Builder(activity)
                .setTitle(title)
                .setSubtitle(subtitle)
                // The framework prompt reports the negative button ONLY through this
                // listener (not onAuthenticationError), so finish the flow here.
                .setNegativeButton("Use password", main, (d, w) -> {
                    if (done[0]) return;
                    done[0] = true;
                    cb.onError(BiometricPolicy.BP_ERROR_NEGATIVE_BUTTON, "");
                });
        if (Build.VERSION.SDK_INT >= 29) b.setConfirmationRequired(false);
        if (Build.VERSION.SDK_INT >= 30) b.setAllowedAuthenticators(BiometricManager.Authenticators.BIOMETRIC_STRONG);
        BiometricPrompt p = b.build();
        CancellationSignal cancel = new CancellationSignal();
        BiometricPrompt.AuthenticationCallback acb = new BiometricPrompt.AuthenticationCallback() {
            @Override
            public void onAuthenticationSucceeded(BiometricPrompt.AuthenticationResult result) {
                if (done[0]) return;
                done[0] = true;
                Cipher c = null;
                try {
                    BiometricPrompt.CryptoObject co = result.getCryptoObject();
                    c = co == null ? null : co.getCipher();
                } catch (Exception ignored) {}
                if (c == null) cb.onError(BiometricPolicy.BP_ERROR_UNABLE_TO_PROCESS, BiometricPolicy.promptErrorMessage(BiometricPolicy.BP_ERROR_UNABLE_TO_PROCESS));
                else cb.onAuthenticated(c);
            }

            @Override
            public void onAuthenticationError(int errorCode, CharSequence errString) {
                if (done[0]) return;
                done[0] = true;
                cb.onError(errorCode, BiometricPolicy.promptErrorMessage(errorCode));
            }
            // onAuthenticationFailed (finger not recognised): the prompt stays open.
        };
        try {
            p.authenticate(new BiometricPrompt.CryptoObject(cipher), cancel, main, acb);
        } catch (Exception e) {
            if (!done[0]) {
                done[0] = true;
                cb.onError(BiometricPolicy.BP_ERROR_HW_UNAVAILABLE, BiometricPolicy.promptErrorMessage(BiometricPolicy.BP_ERROR_HW_UNAVAILABLE));
            }
        }
        return cancel;
    }
}
