package space.appplayground.app;

import java.util.Arrays;

/**
 * PB-279 v2.5.1 pure-JVM tests for biometric sign-in: availability / fallback
 * decisions, enrollment-offer and auto-prompt rules, prompt error handling,
 * server response handling, encrypted-token storage format (no crypto), settings
 * parsing and the version pin (10 / 2.6.0 since PB-281). Run by build-v2.ps1.
 */
public class BiometricTest {
    private static int passed = 0;

    private static void eq(String name, Object expected, Object actual) {
        if (expected == null ? actual != null : !expected.equals(actual)) {
            throw new AssertionError(name + " FAILED: expected=" + expected + " actual=" + actual);
        }
        passed++;
    }

    private static void ok(String name, boolean cond) {
        if (!cond) throw new AssertionError(name + " FAILED");
        passed++;
    }

    private static byte[] bytes(int n, int seed) {
        byte[] b = new byte[n];
        for (int i = 0; i < n; i++) b[i] = (byte) (i * 31 + seed);
        return b;
    }

    public static void main(String[] args) throws Exception {
        BiometricPolicy.Availability A = BiometricPolicy.Availability.AVAILABLE,
                NE = BiometricPolicy.Availability.NOT_ENROLLED,
                NH = BiometricPolicy.Availability.NO_HARDWARE,
                UN = BiometricPolicy.Availability.UNAVAILABLE,
                OLD = BiometricPolicy.Availability.UNSUPPORTED_SDK;

        // ---- Availability ---------------------------------------------------
        eq("avail.api26", OLD, BiometricPolicy.availability(26, BiometricPolicy.BM_SUCCESS));
        eq("avail.api27", OLD, BiometricPolicy.availability(27, BiometricPolicy.BM_SUCCESS));
        eq("avail.api36.ok", A, BiometricPolicy.availability(36, BiometricPolicy.BM_SUCCESS));
        eq("avail.api28.ok", A, BiometricPolicy.availability(28, 0));
        eq("avail.none", NE, BiometricPolicy.availability(34, BiometricPolicy.BM_ERROR_NONE_ENROLLED));
        eq("avail.nohw", NH, BiometricPolicy.availability(34, BiometricPolicy.BM_ERROR_NO_HARDWARE));
        eq("avail.hwbusy", UN, BiometricPolicy.availability(34, BiometricPolicy.BM_ERROR_HW_UNAVAILABLE));
        eq("avail.secupd", UN, BiometricPolicy.availability(34, BiometricPolicy.BM_ERROR_SECURITY_UPDATE_REQUIRED));
        eq("avail.unknown", UN, BiometricPolicy.availability(34, 99));
        eq("api28.nofeature", NH, BiometricPolicy.availabilityApi28(false, true));
        eq("api28.insecure", NE, BiometricPolicy.availabilityApi28(true, false));
        eq("api28.ok", A, BiometricPolicy.availabilityApi28(true, true));

        // Settings card hidden on API 26-27 and without hardware.
        ok("card.old.hidden", !BiometricPolicy.showSettingsCard(OLD));
        ok("card.nohw.hidden", !BiometricPolicy.showSettingsCard(NH));
        ok("card.avail", BiometricPolicy.showSettingsCard(A));
        ok("card.notenrolled.shown", BiometricPolicy.showSettingsCard(NE));
        ok("card.unavail.shown", BiometricPolicy.showSettingsCard(UN));
        eq("text.old", "Requires Android 9 or later", BiometricPolicy.availabilityText(OLD));
        eq("text.ok", "Available", BiometricPolicy.availabilityText(A));
        ok("text.ne", BiometricPolicy.availabilityText(NE).contains("enrolled"));

        // ---- Login button / auto prompt -----------------------------------
        ok("btn.enrolled.avail", BiometricPolicy.showLoginButton(A, true));
        ok("btn.not.enrolled", !BiometricPolicy.showLoginButton(A, false));
        ok("btn.old", !BiometricPolicy.showLoginButton(OLD, true));
        ok("btn.ne (fingerprints removed) -> password", !BiometricPolicy.showLoginButton(NE, true));
        ok("btn.unavail -> password", !BiometricPolicy.showLoginButton(UN, true));
        ok("auto.expired", BiometricPolicy.shouldAutoPrompt(true, A, true, false));
        ok("auto.once", !BiometricPolicy.shouldAutoPrompt(true, A, true, true));
        ok("auto.manual.lock", !BiometricPolicy.shouldAutoPrompt(false, A, true, false));
        ok("auto.not.enrolled", !BiometricPolicy.shouldAutoPrompt(true, A, false, false));
        ok("auto.unavailable", !BiometricPolicy.shouldAutoPrompt(true, UN, true, false));

        // ---- Enrollment offer ---------------------------------------------
        ok("offer.yes", BiometricPolicy.shouldOfferEnrollment(A, false, false, true, false));
        ok("offer.already.enrolled", !BiometricPolicy.shouldOfferEnrollment(A, true, false, true, false));
        ok("offer.only.once", !BiometricPolicy.shouldOfferEnrollment(A, false, true, true, false));
        ok("offer.untrusted", !BiometricPolicy.shouldOfferEnrollment(A, false, false, false, false));
        ok("offer.mustchange", !BiometricPolicy.shouldOfferEnrollment(A, false, false, true, true));
        ok("offer.no.biometrics", !BiometricPolicy.shouldOfferEnrollment(NE, false, false, true, false));
        ok("offer.old.sdk", !BiometricPolicy.shouldOfferEnrollment(OLD, false, false, true, false));

        // ---- Prompt errors -> fallback --------------------------------------
        eq("err.cancel", BiometricPolicy.PromptAction.SILENT_FALLBACK, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_CANCELED));
        eq("err.user", BiometricPolicy.PromptAction.SILENT_FALLBACK, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_USER_CANCELED));
        eq("err.negative", BiometricPolicy.PromptAction.SILENT_FALLBACK, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_NEGATIVE_BUTTON));
        eq("err.lockout", BiometricPolicy.PromptAction.SHOW_MESSAGE, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_LOCKOUT));
        eq("err.lockout.perm", BiometricPolicy.PromptAction.SHOW_MESSAGE, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_LOCKOUT_PERMANENT));
        eq("err.timeout", BiometricPolicy.PromptAction.SHOW_MESSAGE, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_TIMEOUT));
        eq("err.hw", BiometricPolicy.PromptAction.SHOW_MESSAGE, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_HW_UNAVAILABLE));
        eq("err.no.biometrics", BiometricPolicy.PromptAction.CLEAR_ENROLLMENT, BiometricPolicy.onPromptError(BiometricPolicy.BP_ERROR_NO_BIOMETRICS));
        eq("err.msg.cancel.empty", "", BiometricPolicy.promptErrorMessage(BiometricPolicy.BP_ERROR_USER_CANCELED));
        ok("err.msg.lockout", BiometricPolicy.promptErrorMessage(BiometricPolicy.BP_ERROR_LOCKOUT).contains("password"));
        ok("err.msg.other", BiometricPolicy.promptErrorMessage(42).contains("password"));
        ok("err.msg.invalidated", BiometricPolicy.KEY_INVALIDATED_MESSAGE.contains("password"));

        // ---- Server response handling -------------------------------------
        eq("srv.200", BiometricPolicy.ServerAction.SIGNED_IN, BiometricPolicy.onServerStatus(200));
        eq("srv.401", BiometricPolicy.ServerAction.CLEAR_ENROLLMENT, BiometricPolicy.onServerStatus(401));
        eq("srv.400", BiometricPolicy.ServerAction.CLEAR_ENROLLMENT, BiometricPolicy.onServerStatus(400));
        eq("srv.429", BiometricPolicy.ServerAction.LOCKED_KEEP, BiometricPolicy.onServerStatus(429));
        eq("srv.502", BiometricPolicy.ServerAction.KEEP_RETRY, BiometricPolicy.onServerStatus(502));
        eq("srv.503", BiometricPolicy.ServerAction.KEEP_RETRY, BiometricPolicy.onServerStatus(503));
        eq("srv.403", BiometricPolicy.ServerAction.KEEP_RETRY, BiometricPolicy.onServerStatus(403));
        eq("srv.msg.200", "", BiometricPolicy.serverMessage(200));
        ok("srv.msg.401", BiometricPolicy.serverMessage(401).contains("password"));
        ok("srv.msg.429", BiometricPolicy.serverMessage(429).contains("Too many"));
        ok("srv.msg.5xx", BiometricPolicy.serverMessage(500).contains("not reachable"));

        String tok = "AbCdEfGhIjKlMnOpQrStUvWxYz0123456789-_abcde";
        eq("tok.len", 43, tok.length());
        ok("tok.valid", BiometricPolicy.isValidToken(tok));
        ok("tok.short", !BiometricPolicy.isValidToken(tok.substring(1)));
        ok("tok.long", !BiometricPolicy.isValidToken(tok + "x"));
        ok("tok.bad.char", !BiometricPolicy.isValidToken(tok.substring(1) + "="));
        ok("tok.null", !BiometricPolicy.isValidToken(null));
        eq("enroll.ok", tok, BiometricPolicy.parseEnrollResponse(
                "{\"ok\":true,\"refresh_token\":\"" + tok + "\",\"created_at\":\"2026-12-23T08:00:00.000Z\"}"));
        eq("enroll.notok", null, BiometricPolicy.parseEnrollResponse("{\"ok\":false,\"refresh_token\":\"" + tok + "\"}"));
        eq("enroll.missing", null, BiometricPolicy.parseEnrollResponse("{\"ok\":true}"));
        eq("enroll.bad", null, BiometricPolicy.parseEnrollResponse("{\"ok\":true,\"refresh_token\":\"short\"}"));
        eq("enroll.garbage", null, BiometricPolicy.parseEnrollResponse("<html>"));
        eq("enroll.error", null, BiometricPolicy.parseEnrollResponse("{\"error\":\"Trusted device session required\"}"));

        // ---- Local / server consistency -----------------------------------
        ok("drop.revoked", BiometricPolicy.shouldDropLocal(true, true, Boolean.FALSE));
        ok("keep.enrolled", !BiometricPolicy.shouldDropLocal(true, true, Boolean.TRUE));
        ok("keep.unknown", !BiometricPolicy.shouldDropLocal(true, true, null));
        ok("keep.untrusted", !BiometricPolicy.shouldDropLocal(true, false, Boolean.FALSE));
        ok("nothing.local", !BiometricPolicy.shouldDropLocal(false, true, Boolean.FALSE));

        // ---- Storage format (no crypto) ------------------------------------
        byte[] iv = bytes(12, 1), ct = bytes(59, 7); // 43-byte token + 16-byte GCM tag
        String blob = BiometricPolicy.formatBlob(iv, ct);
        ok("blob.prefix", blob.startsWith("v1:"));
        eq("blob.parts", 3, blob.split(":").length);
        ok("blob.no.plain", !blob.contains(tok));
        BiometricPolicy.Blob b = BiometricPolicy.parseBlob(blob);
        ok("blob.roundtrip.iv", b != null && Arrays.equals(iv, b.iv));
        ok("blob.roundtrip.ct", b != null && Arrays.equals(ct, b.ciphertext));
        eq("blob.null", null, BiometricPolicy.parseBlob(null));
        eq("blob.empty", null, BiometricPolicy.parseBlob(""));
        eq("blob.v0", null, BiometricPolicy.parseBlob("v0:" + blob.substring(3)));
        eq("blob.noparts", null, BiometricPolicy.parseBlob("v1:abc"));
        eq("blob.extra", null, BiometricPolicy.parseBlob(blob + ":AAAA"));
        eq("blob.empty.ct", null, BiometricPolicy.parseBlob(blob.substring(0, blob.lastIndexOf(':') + 1)));
        eq("blob.bad.b64", null, BiometricPolicy.parseBlob("v1:!!!!:@@@@"));
        eq("blob.short.iv", null, BiometricPolicy.parseBlob(
                "v1:" + java.util.Base64.getEncoder().encodeToString(bytes(4, 1)) + ":" + java.util.Base64.getEncoder().encodeToString(ct)));
        eq("blob.short.ct", null, BiometricPolicy.parseBlob(
                "v1:" + java.util.Base64.getEncoder().encodeToString(iv) + ":" + java.util.Base64.getEncoder().encodeToString(bytes(16, 1))));
        eq("blob.plaintext.token", null, BiometricPolicy.parseBlob(tok));
        boolean threw = false;
        try { BiometricPolicy.formatBlob(bytes(4, 1), ct); } catch (IllegalArgumentException e) { threw = true; }
        ok("blob.format.rejects.short.iv", threw);
        threw = false;
        try { BiometricPolicy.formatBlob(iv, null); } catch (IllegalArgumentException e) { threw = true; }
        ok("blob.format.rejects.null", threw);

        // ---- Settings parsing (session.biometric) --------------------------
        String base = "{\"downloads\":[],\"password\":{\"enabled\":true,\"must_change\":false,\"changed_at\":null,\"min_length\":8},"
                + "\"passkey\":{\"enrolled\":false,\"fingerprint\":null},";
        Models.SettingsInfo s1 = Models.parseSettings(base
                + "\"session\":{\"method\":\"biometric\",\"restricted\":false,\"trusted\":true,\"expires_at\":\"2026-12-30T08:00:00.000Z\","
                + "\"biometric\":{\"enrolled\":true,\"created_at\":\"2026-12-23T08:00:00.000Z\",\"last_used\":null}},\"trusted_devices\":[]}");
        eq("settings.bio.enrolled", Boolean.TRUE, s1.biometricEnrolled);
        eq("settings.method", "biometric", s1.sessionMethod);
        ok("settings.trusted", s1.sessionTrusted);
        Models.SettingsInfo s2 = Models.parseSettings(base
                + "\"session\":{\"method\":\"password\",\"restricted\":false,\"trusted\":true,\"expires_at\":\"2026-12-30T08:00:00.000Z\","
                + "\"biometric\":{\"enrolled\":false}},\"trusted_devices\":[]}");
        eq("settings.bio.off", Boolean.FALSE, s2.biometricEnrolled);
        Models.SettingsInfo s3 = Models.parseSettings(base
                + "\"session\":{\"method\":\"password\",\"restricted\":false,\"trusted\":true,\"expires_at\":\"2026-12-30T08:00:00.000Z\"},\"trusted_devices\":[]}");
        eq("settings.bio.v250.server", null, s3.biometricEnrolled);
        ok("settings.v250.keeps.local", !BiometricPolicy.shouldDropLocal(true, s3.sessionTrusted, s3.biometricEnrolled));

        // ---- Version pin + manifest -----------------------------------------
        String mf = new String(java.nio.file.Files.readAllBytes(new java.io.File("AndroidManifest.xml").toPath()), "UTF-8");
        ok("version.code.20", mf.contains("android:versionCode=\"20\""));
        ok("version.name.2.6.10", mf.contains("android:versionName=\"2.6.10\""));
        ok("perm.use_biometric", mf.contains("android.permission.USE_BIOMETRIC"));
        ok("perm.post_notifications.kept", mf.contains("android.permission.POST_NOTIFICATIONS"));
        ok("perm.boot.kept", mf.contains("android.permission.RECEIVE_BOOT_COMPLETED"));
        ok("min.sdk.26", mf.contains("android:minSdkVersion=\"26\""));

        // ---- Source guards: no AndroidX, no logging of secrets, SDK checks ------
        String src = new String(java.nio.file.Files.readAllBytes(
                new java.io.File("src/space/appplayground/app/BiometricAuth.java").toPath()), "UTF-8");
        ok("src.no.androidx", !src.contains("androidx."));
        ok("src.no.log", !src.contains("android.util.Log") && !src.contains("System.out"));
        ok("src.framework.prompt", src.contains("android.hardware.biometrics.BiometricPrompt"));
        ok("src.crypto.object", src.contains("new BiometricPrompt.CryptoObject(cipher)"));
        ok("src.auth.required", src.contains("setUserAuthenticationRequired(true)"));
        ok("src.api30.strong", src.contains("setUserAuthenticationParameters(0, KeyProperties.AUTH_BIOMETRIC_STRONG)"));
        ok("src.api28.per.use", src.contains("setUserAuthenticationValidityDurationSeconds(-1)"));
        ok("src.invalidated.by.enrollment", src.contains("setInvalidatedByBiometricEnrollment(true)"));
        ok("src.sdk.guard", src.contains("Build.VERSION.SDK_INT < BiometricPolicy.MIN_SDK"));
        String api = new String(java.nio.file.Files.readAllBytes(
                new java.io.File("src/space/appplayground/app/ApiClient.java").toPath()), "UTF-8");
        ok("api.no.log", !api.contains("android.util.Log"));
        ok("api.bio.endpoint", api.contains("\"/auth/biometric\""));
        ok("api.no.password.store", !api.contains("putString(\"password\""));

        System.out.println("BIOMETRIC_TESTS_PASSED count=" + passed);
    }
}
