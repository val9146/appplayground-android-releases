package space.appplayground.app;

import android.content.ContentResolver;
import android.content.ContentValues;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.Environment;
import android.provider.MediaStore;

import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

/**
 * Pure HTTPS REST client for App Playground 2.0.1.
 * Enforces server rules:
 *  - No query strings anywhere
 *  - Origin: https://appplayground.space and Content-Type: application/json on every POST
 *  - __Host-apg cookie persisted via Android Keystore AES-GCM
 *  - Never logs passwords or cookie values
 */
public final class ApiClient {
    public static final class ApiException extends IOException {
        public final int status;
        public ApiException(int status, String message) {
            super(message);
            this.status = status;
        }
    }

    public static final class PdfResult {
        public final Uri uri;
        public final String displayName;
        public final long bytes;
        /** PB-336: name of the private cache copy served by ShareFileProvider (Health PDF), else null. */
        public final String shareName;
        public PdfResult(Uri uri, String displayName, long bytes) {
            this(uri, displayName, bytes, null);
        }
        public PdfResult(Uri uri, String displayName, long bytes, String shareName) {
            this.uri = uri;
            this.displayName = displayName;
            this.bytes = bytes;
            this.shareName = shareName;
        }
    }

    private final SessionStore store;

    public ApiClient(SessionStore store) {
        this.store = store;
    }

    public boolean hasCookie() {
        return store.getCookie() != null;
    }

    public Models.AuthStatus getAuthMethods() throws IOException {
        HttpResp r = request("GET", "/auth/methods", null, false);
        if (r.code >= 200 && r.code < 300) return Models.parseAuthMethods(r.body);
        return new Models.AuthStatus(true, false);
    }

    public Models.LoginResult loginPassword(String password) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("password", password);
            // PB-279: trusted phone -> 7-day session without 10-minute idle expiry.
            body.put("device_id", store.deviceId());
            body.put("device_label", SessionPolicy.deviceLabel(Build.MANUFACTURER, Build.MODEL));
        } catch (Exception e) {
            throw new ApiException(400, "Invalid password input");
        }
        HttpResp r = request("POST", "/auth/password", body.toString(), false);
        if (r.code == 429) throw new ApiException(429, "Too many attempts. Try again later.");
        if (r.code == 401 || r.code == 403) throw new ApiException(r.code, "Incorrect password.");
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Sign-in failed."));
        }
        String cookieVal = Models.extractCookieValue(r.setCookies, Models.COOKIE_NAME);
        if (cookieVal == null || cookieVal.isEmpty()) {
            throw new ApiException(500, "Server did not issue a session cookie.");
        }
        boolean mustChange = false, trusted = false;
        long expiresAt = 0L;
        try {
            JSONObject o = new JSONObject(r.body);
            mustChange = o.optBoolean("must_change", false);
            trusted = o.optBoolean("trusted", false);
            expiresAt = SessionPolicy.parseIso(o.optString("expires_at", ""));
        } catch (Exception ignored) {}
        store.saveCookie(cookieVal, mustChange, expiresAt, trusted);
        return new Models.LoginResult(true, mustChange, cookieVal);
    }

    /**
     * PB-279 v2.5.1: POST /auth/biometric { device_id, refresh_token, device_label }.
     * The token was just decrypted after a successful biometric prompt; it is never
     * logged or stored in plaintext. On success the new 7-day trusted session cookie
     * is saved exactly like a password sign-in. Failures throw ApiException with the
     * HTTP status (see BiometricPolicy.onServerStatus) and never clear anything here.
     */
    public Models.LoginResult loginBiometric(String refreshToken) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("device_id", store.deviceId());
            body.put("refresh_token", refreshToken);
            body.put("device_label", SessionPolicy.deviceLabel(Build.MANUFACTURER, Build.MODEL));
        } catch (Exception e) {
            throw new ApiException(400, "Invalid biometric input");
        }
        HttpResp r = request("POST", "/auth/biometric", body.toString(), false);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, BiometricPolicy.serverMessage(r.code));
        }
        String cookieVal = Models.extractCookieValue(r.setCookies, Models.COOKIE_NAME);
        if (cookieVal == null || cookieVal.isEmpty()) {
            throw new ApiException(502, "Server did not issue a session cookie.");
        }
        boolean mustChange = false, trusted = false;
        long expiresAt = 0L;
        try {
            JSONObject o = new JSONObject(r.body);
            mustChange = o.optBoolean("must_change", false);
            trusted = o.optBoolean("trusted", false);
            expiresAt = SessionPolicy.parseIso(o.optString("expires_at", ""));
        } catch (Exception ignored) {}
        store.saveCookie(cookieVal, mustChange, expiresAt, trusted);
        return new Models.LoginResult(true, mustChange, cookieVal);
    }

    /** PB-279 v2.5.1: issues this trusted device's biometric refresh token (returned once). */
    public String enrollBiometric() throws IOException {
        HttpResp r = request("POST", "/api/devices/biometric/enroll", "{}", true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not turn on biometric sign-in."));
        }
        String token = BiometricPolicy.parseEnrollResponse(r.body);
        if (token == null) throw new ApiException(502, "Invalid biometric enrollment response.");
        return token;
    }

    /** PB-279 v2.5.1: revokes this device's biometric refresh token on the server. */
    public void disableBiometric() throws IOException {
        HttpResp r = request("POST", "/api/devices/biometric/disable", "{}", true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not turn off biometric sign-in."));
        }
    }

    public void touchSession() throws IOException {
        HttpResp r = request("POST", "/api/touch", "{}", true);
        if (r.code == 401) {
            store.clear();
            throw new ApiException(401, "Session expired");
        }
    }

    public void lock() {
        try {
            request("POST", "/api/lock", "{}", true);
        } catch (Exception ignored) {
        } finally {
            store.clear();
        }
    }

    public Models.SettingsInfo getSettings() throws IOException {
        HttpResp r = request("GET", "/api/settings", null, true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not load settings."));
        }
        try {
            return Models.parseSettings(r.body);
        } catch (Exception e) {
            throw new ApiException(500, "Invalid settings response.");
        }
    }

    public void changePassword(String current, String next, String confirm) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("current", current);
            body.put("password", next);
            body.put("confirm", confirm);
        } catch (Exception e) {
            throw new ApiException(400, "Invalid input");
        }
        HttpResp r = request("POST", "/api/settings/password", body.toString(), true);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not change password."));
        }
        String newCookie = Models.extractCookieValue(r.setCookies, Models.COOKIE_NAME);
        if (newCookie != null && !newCookie.isEmpty()) {
            // The server keeps this session's trust and absolute expiry on a password change.
            store.saveCookie(newCookie, false, store.getServerExpiresAt(), store.isTrusted());
        } else {
            store.setRestricted(false);
        }
    }

    /**
     * PB-279: GET /api/reports/latest-meta for the background new-report check.
     * Returns the JSON body, or null when there is no session or the server says 401
     * (expired / revoked). Never clears the stored session (the foreground app handles
     * a real sign-out) and, being a GET, never extends or shortens the session.
     */
    public String getLatestMetaQuiet() throws IOException {
        if (store.getCookie() == null) return null;
        HttpResp r;
        try {
            r = request("GET", "/api/reports/latest-meta", null, true);
        } catch (ApiException e) {
            if (e.status == 401) return null;
            throw e;
        }
        if (r.code == 401 || r.code == 403) return null;
        if (r.code < 200 || r.code >= 300) throw new ApiException(r.code, "Report check failed");
        return r.body;
    }

    /** PB-279: sign out every trusted device and every other session (this one stays). */
    public int revokeAllDevices() throws IOException {
        HttpResp r = request("POST", "/api/settings/devices/revoke-all", "{}", true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not sign out other devices."));
        }
        try {
            return new JSONObject(r.body).optInt("revoked", 0);
        } catch (Exception e) {
            return 0;
        }
    }

    public Models.LanesState getLanes() throws IOException {
        HttpResp r = request("GET", "/api/lanes", null, true);
        checkAuth(r);
        if (r.code == 403 && r.body.contains("Password change required")) {
            store.setRestricted(true);
            throw new ApiException(403, "Password change required");
        }
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not load App Playground."));
        }
        try {
            Models.LanesState state = Models.parseLanes(r.body);
            store.setRestricted(false);
            store.saveUnreadCache(state.unread, state.unreadTotal, state.today);
            return state;
        } catch (Exception e) {
            throw new ApiException(500, "Malformed lanes payload.");
        }
    }

    public static final class LanePayload {
        public final String today;
        public final List<Models.ReportRow> reports;
        /** PB-274: settlements lane only ({itemId: "archived"|"deleted"}); empty elsewhere. */
        public final Map<String, String> settleStates;
        /** PB-373: unread reports with change summaries (empty on an older server). */
        public final List<Models.WhatsNew> whatsNew;
        public LanePayload(String today, List<Models.ReportRow> reports) {
            this(today, reports, new java.util.HashMap<String, String>());
        }
        public LanePayload(String today, List<Models.ReportRow> reports, Map<String, String> settleStates) {
            this(today, reports, settleStates, new java.util.ArrayList<Models.WhatsNew>());
        }
        public LanePayload(String today, List<Models.ReportRow> reports, Map<String, String> settleStates,
                           List<Models.WhatsNew> whatsNew) {
            this.today = today;
            this.reports = reports;
            this.settleStates = settleStates;
            this.whatsNew = whatsNew;
        }
    }

    public LanePayload getLaneReports(String lane) throws IOException {
        HttpResp r = request("GET", "/api/" + lane, null, true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not load " + Models.laneTitle(lane)));
        }
        try {
            return new LanePayload(Models.parseLaneToday(r.body), Models.parseLaneReports(r.body),
                    Models.parseSettlementsState(r.body), Models.parseWhatsNew(r.body));
        } catch (Exception e) {
            throw new ApiException(500, "Could not parse " + Models.laneTitle(lane));
        }
    }

    public Models.UnreadUpdate markRead(String lane, String key, int revision) throws IOException {
        JSONObject body = new JSONObject();
        try {
            body.put("key", key);
            body.put("revision", revision);
        } catch (Exception e) {
            throw new ApiException(400, "Invalid read marker");
        }
        HttpResp r = request("POST", "/api/" + lane + "/read", body.toString(), true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not mark report read."));
        }
        try {
            Models.UnreadUpdate u = Models.parseUnread(r.body);
            store.saveUnreadCache(u.unread, u.unreadTotal, null);
            return u;
        } catch (Exception e) {
            throw new ApiException(500, "Invalid unread update.");
        }
    }

    /** PB-373: "Clear New" for a whole lane (POST /api/:lane/read-all). */
    public Models.UnreadUpdate markAllRead(String lane) throws IOException {
        HttpResp r = request("POST", "/api/" + lane + "/read-all", "{}", true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not clear new reports."));
        }
        try {
            Models.UnreadUpdate u = Models.parseUnread(r.body);
            store.saveUnreadCache(u.unread, u.unreadTotal, null);
            return u;
        } catch (Exception e) {
            throw new ApiException(500, "Invalid unread update.");
        }
    }

    public void editReturn(String date, int revision, String id,
                           String requested, String sent, String received, String hitQuicken,
                           String notes) throws IOException {
        JSONObject dates = new JSONObject();
        JSONObject body = new JSONObject();
        try {
            dates.put("requested", emptyToNull(requested));
            dates.put("sent", emptyToNull(sent));
            dates.put("received", emptyToNull(received));
            dates.put("hit_quicken", emptyToNull(hitQuicken));
            body.put("date", date);
            body.put("revision", revision);
            body.put("id", id);
            body.put("dates", dates);
            body.put("notes", notes == null ? "" : notes.trim());
        } catch (Exception e) {
            throw new ApiException(400, "Invalid return update.");
        }
        HttpResp r = request("POST", "/api/returns/edit", body.toString(), true);
        checkAuth(r);
        if (r.code == 409) {
            throw new ApiException(409, "Report updated on server. Refresh and try again.");
        }
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Check date order and notes."));
        }
    }

    /**
     * PB-273: owner manual Archive / Restore of one claims v2 row.
     * POST /api/claims/move { date, revision, direction, index, fingerprint }
     * with session cookie, Origin and JSON content type (see request()).
     * Returns the updated report from { report: {..., fingerprints} }.
     * 401 -> session cleared; 409 / 404 -> ApiException with that status
     * (caller refreshes the claims lane).
     */
    public Models.ReportRow moveClaim(String date, int revision, String direction, int index,
                                      String fingerprint) throws IOException {
        if (!("archive".equals(direction) || "restore".equals(direction))
                || index < 0 || !Models.isFingerprint(fingerprint) || date == null || date.isEmpty()) {
            throw new ApiException(400, "Could not move this claim. Try again.");
        }
        String body = Models.claimMovePayload(date, revision, direction, index, fingerprint);
        HttpResp r = request("POST", "/api/claims/move", body, true);
        checkAuth(r);
        if (r.code == 409 || r.code == 404) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Refresh the latest report"));
        }
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not move this claim. Try again."));
        }
        Models.ReportRow updated = Models.parseClaimMoveResponse(r.body);
        if (updated == null) throw new ApiException(500, "Could not move this claim. Try again.");
        return updated;
    }

    /**
     * PB-274: owner Archive / Restore / Delete of one Class Action Settlements item.
     * POST /api/settlements/state { itemId, action } with session cookie, Origin
     * and JSON content type (see request()). Returns the server's full states map
     * ({itemId: "archived"|"deleted"}). 401 -> session cleared.
     */
    public Map<String, String> setSettlementState(String itemId, String action) throws IOException {
        if (!Models.isSettleId(itemId) || Models.settleTarget(action) == null) {
            throw new ApiException(400, "Could not update this settlement.");
        }
        HttpResp r = request("POST", "/api/settlements/state", Models.settleStatePayload(itemId, action), true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not update this settlement."));
        }
        Map<String, String> states = Models.parseSettleStateResponse(r.body);
        if (states == null) throw new ApiException(500, "Could not update this settlement.");
        return states;
    }

    // ---- PB-291 v2.6.3: owner comments / bot update requests (delivered via MCP) ----

    /** GET /api/reports/:lane/:date/:type[/:trip]/comments -> newest first. */
    public List<Comments.Comment> listComments(String lane, String reportKey) throws IOException {
        String path = Comments.path(lane, reportKey);
        if (path == null) throw new ApiException(400, "Comments are not available for this report.");
        HttpResp r = request("GET", path, null, true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not load comments."));
        }
        try {
            return Comments.parseList(r.body);
        } catch (Exception e) {
            throw new ApiException(500, "Could not read comments.");
        }
    }

    /** POST /api/reports/:lane/:date/:type[/:trip]/comments { text } -> the saved comment. */
    public Comments.Comment addComment(String lane, String reportKey, String text) throws IOException {
        String path = Comments.path(lane, reportKey);
        if (path == null) throw new ApiException(400, "Comments are not available for this report.");
        String err = Comments.validate(text);
        if (err != null) throw new ApiException(400, err);
        HttpResp r = request("POST", path, Comments.payload(text), true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not send your comment."));
        }
        return Comments.parseOne(r.body);
    }

    /** POST .../comments/:id/resolve { resolution_note? } -> the resolved comment. */
    public Comments.Comment resolveComment(String lane, String reportKey, String id, String note) throws IOException {
        String path = Comments.resolvePath(lane, reportKey, id);
        if (path == null) throw new ApiException(400, "Could not resolve this comment.");
        HttpResp r = request("POST", path, Comments.resolvePayload(note), true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not resolve this comment."));
        }
        return Comments.parseOne(r.body);
    }

    // ---- PB-297 fix1 v2.6.5: Usage Ops proposals Approve / Deny ----

    /** GET /api/reports/usage/:date/:type/proposals/decisions -> decided proposal ids. */
    public java.util.Set<String> listProposalDecisions(String reportKey) throws IOException {
        String path = ProposalId.decisionsPath("usage", reportKey);
        if (path == null) throw new ApiException(400, "Decisions are not available for this report.");
        HttpResp r = request("GET", path, null, true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not load proposal decisions."));
        }
        try {
            return ProposalId.parseDecided(r.body);
        } catch (Exception e) {
            throw new ApiException(500, "Could not read proposal decisions.");
        }
    }

    /** POST .../proposals/decision { proposal_id, decision } -> 201 created / 200 already decided. */
    public ProposalId.Result decideProposal(String reportKey, String proposalId, String decision) throws IOException {
        String path = ProposalId.decisionPath("usage", reportKey);
        if (path == null) throw new ApiException(400, "Decisions are not available for this report.");
        if (!ProposalId.validDecision(decision)) throw new ApiException(400, "Invalid decision.");
        HttpResp r = request("POST", path, ProposalId.payload(proposalId, decision), true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not save your decision."));
        }
        try {
            return ProposalId.parseResult(r.body, proposalId, decision);
        } catch (Exception e) {
            // 2xx means it was recorded even if the body is unreadable.
            return new ProposalId.Result(r.code == 201, proposalId, decision);
        }
    }

    // ---- PB-304 v2.6.6: Return Track Paid / Archive ----

    /**
     * POST /api/returns/decision (owner session, Origin + JSON via request()). A paid decision
     * without a valid paid_date is refused locally (and with 400 by the server).
     * 201 created / 200 already decided -> Result; 401 -> session cleared; else ApiException.
     */
    public ReturnDecisions.Result decideReturn(String date, String id, String decision, String paidDate,
                                               String card, boolean originalMethod, String notes,
                                               String today) throws IOException {
        if (!ReturnDecisions.validDecision(decision)) throw new ApiException(400, "Invalid decision.");
        String body;
        try {
            body = ReturnDecisions.payload(date, id, decision, paidDate, card, originalMethod, notes, today);
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, e.getMessage());
        }
        HttpResp r = request("POST", ReturnDecisions.PATH, body, true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not save your decision."));
        }
        try {
            return ReturnDecisions.parseResult(r.body, id, decision);
        } catch (Exception e) {
            // 2xx means it was recorded even if the body is unreadable.
            return new ReturnDecisions.Result(r.code == 201, id, null);
        }
    }

    /** PB-393: POST /api/pricedrop/decision { date, row_id, ok_to_contact } (owner session). */
    public void decidePriceDrop(String date, String rowId, boolean ok) throws IOException {
        String body;
        try {
            body = PriceDropModel.payload(date, rowId, ok);
        } catch (IllegalArgumentException e) {
            throw new ApiException(400, e.getMessage());
        }
        HttpResp r = request("POST", PriceDropModel.DECISION_PATH, body, true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300)
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not save your decision."));
    }

    /** GET /api/returns/decisions -> every decision (newest first). */
    public List<ReturnDecisions.Decision> listReturnDecisions() throws IOException {
        HttpResp r = request("GET", ReturnDecisions.LIST_PATH, null, true);
        checkAuth(r);
        if (r.code < 200 || r.code >= 300) {
            throw new ApiException(r.code, Models.parseErrorMessage(r.body, "Could not load return decisions."));
        }
        try {
            return ReturnDecisions.parseList(r.body);
        } catch (Exception e) {
            throw new ApiException(500, "Could not read return decisions.");
        }
    }

    /**
     * Fetches single-use 30s SSO launch URL by stopping at the 302 redirect.
     */
    public String resolveSsoLaunch(String appSlug) throws IOException {
        String cookie = store.getCookie();
        if (cookie == null) throw new ApiException(401, "Sign in required");
        URL url = new URL(Models.ORIGIN + "/api/sso/launch/" + appSlug);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setInstanceFollowRedirects(false);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(20000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Cookie", Models.COOKIE_NAME + "=" + cookie);
            conn.setRequestProperty("Accept", "*/*");
            int code = conn.getResponseCode();
            if (code == 401) {
                store.clear();
                throw new ApiException(401, "Session expired");
            }
            if (code == 302 || code == 303 || code == 307 || code == 308) {
                String loc = Models.extractSsoLocation(conn.getHeaderField("Location"));
                if (loc != null) return loc;
            }
            String errBody = readStream(code >= 400 ? conn.getErrorStream() : conn.getInputStream());
            throw new ApiException(code, Models.parseErrorMessage(errBody, "Single sign-on launch unavailable."));
        } finally {
            conn.disconnect();
        }
    }

    /**
     * Streams /api/returns/friday.pdf with session cookie straight to Downloads.
     */
    public PdfResult downloadFridayPdf(Context ctx) throws IOException {
        String cookie = store.getCookie();
        if (cookie == null) throw new ApiException(401, "Sign in required");
        URL url = new URL(Models.ORIGIN + "/api/returns/friday.pdf");
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(30000);
            conn.setUseCaches(false);
            conn.setRequestProperty("Cookie", Models.COOKIE_NAME + "=" + cookie);
            int code = conn.getResponseCode();
            if (code == 401) {
                store.clear();
                throw new ApiException(401, "Session expired");
            }
            if (code < 200 || code >= 300) {
                throw new ApiException(code, "Could not download Friday PDF (HTTP " + code + ").");
            }
            String disp = conn.getHeaderField("Content-Disposition");
            String fileName = "returns-friday.pdf";
            if (disp != null && disp.contains("filename=")) {
                String fn = disp.substring(disp.indexOf("filename=") + 9).replace("\"", "").trim();
                int semi = fn.indexOf(';');
                if (semi > 0) fn = fn.substring(0, semi).trim();
                if (fn.endsWith(".pdf") && fn.length() < 80) fileName = fn;
            }

            InputStream in = conn.getInputStream();
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver cr = ctx.getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IOException("Could not create download entry.");
                long total = 0;
                try (OutputStream out = cr.openOutputStream(uri)) {
                    if (out == null) throw new IOException("Could not open output stream.");
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        out.write(buf, 0, n);
                        total += n;
                    }
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Downloads.IS_PENDING, 0);
                cr.update(uri, done, null, null);
                return new PdfResult(uri, fileName, total);
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, fileName);
                long total = 0;
                try (FileOutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        out.write(buf, 0, n);
                        total += n;
                    }
                }
                return new PdfResult(Uri.fromFile(f), fileName, total);
            }
        } finally {
            conn.disconnect();
        }
    }

    /**
     * PB-336 v2.6.10: streams the designed Health Report PDF
     * (/api/reports/health/<date>/<type>/export/pdf, owner session cookie) to
     * Downloads with the same MediaStore pattern as the Friday PDF. Only Health
     * day/ report keys are accepted (Comments.healthPdfPath).
     */
    public PdfResult downloadHealthPdf(Context ctx, String key) throws IOException {
        String path = Comments.healthPdfPath(key);
        if (path == null) throw new ApiException(400, "This Health report cannot be exported.");
        String cookie = store.getCookie();
        if (cookie == null) throw new ApiException(401, "Sign in required");
        URL url = new URL(Models.ORIGIN + path);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Cookie", Models.COOKIE_NAME + "=" + cookie);
            conn.setRequestProperty("Accept", "application/pdf");
            int code = conn.getResponseCode();
            if (code == 401) {
                store.clear();
                throw new ApiException(401, "Session expired");
            }
            if (code == 404) throw new ApiException(404, "This Health report is no longer available.");
            if (code < 200 || code >= 300) throw new ApiException(code, "Could not export the Health PDF (HTTP " + code + ").");
            String type = conn.getContentType();
            if (type == null || !type.toLowerCase(java.util.Locale.ROOT).startsWith("application/pdf"))
                throw new ApiException(502, "The server did not return a PDF.");
            String fileName = Comments.healthPdfName(conn.getHeaderField("Content-Disposition"), key);
            String shareName = ShareFileProvider.validName(fileName) ? fileName : "Health-Report.pdf";
            // 1) Private cache copy (served to the share sheet by ShareFileProvider).
            File shared = ShareFileProvider.file(ctx, shareName);
            File part = new File(shared.getParentFile(), shareName + ".part");
            long total = 0;
            try (InputStream in = conn.getInputStream(); OutputStream out = new FileOutputStream(part)) {
                byte[] buf = new byte[8192];
                int n;
                while ((n = in.read(buf)) >= 0) {
                    out.write(buf, 0, n);
                    total += n;
                }
            } catch (IOException e) {
                part.delete();
                throw e;
            }
            if (shared.exists() && !shared.delete()) throw new IOException("Could not replace the previous export.");
            if (!part.renameTo(shared)) throw new IOException("Could not save the export.");
            // 2) Downloads copy (MediaStore on Android 10+, like the Friday PDF).
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver cr = ctx.getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, fileName);
                cv.put(MediaStore.Downloads.MIME_TYPE, "application/pdf");
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IOException("Could not create download entry.");
                try (InputStream in = new java.io.FileInputStream(shared); OutputStream out = cr.openOutputStream(uri)) {
                    if (out == null) throw new IOException("Could not open output stream.");
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                } catch (IOException e) {
                    try { cr.delete(uri, null, null); } catch (Exception ignored) {}
                    throw e;
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Downloads.IS_PENDING, 0);
                cr.update(uri, done, null, null);
                // MediaStore may rename on a clash ("... (1).pdf"): report the real name.
                String saved = fileName;
                try (android.database.Cursor c = cr.query(uri, new String[]{MediaStore.Downloads.DISPLAY_NAME}, null, null, null)) {
                    if (c != null && c.moveToFirst() && c.getString(0) != null) saved = c.getString(0);
                } catch (Exception ignored) {}
                return new PdfResult(uri, saved, total, shareName);
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, fileName);
                try (InputStream in = new java.io.FileInputStream(shared); OutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) out.write(buf, 0, n);
                }
                return new PdfResult(Uri.fromFile(f), fileName, total, shareName);
            }
        } finally {
            conn.disconnect();
        }
    }

    /**
     * PB-281 v2.6.0: streams a Travel Reports attachment
     * (/api/reports/travel/attachments/&lt;id&gt;) with the session cookie to
     * Downloads (same MediaStore pattern as the Friday PDF). Only that exact
     * path shape and the allowlisted MIME types are accepted.
     */
    public PdfResult downloadTravelAttachment(Context ctx, String path, String fileName, String mime) throws IOException {
        if (path == null || !path.matches("^/api/reports/travel/attachments/att_[A-Za-z0-9_-]{22}$"))
            throw new ApiException(400, "Invalid attachment link.");
        String type = java.util.Arrays.asList("application/pdf", "image/png", "image/jpeg", "text/plain", "text/markdown")
                .contains(mime) ? mime : "application/octet-stream";
        String name = fileName == null ? "" : fileName.replaceAll("[^A-Za-z0-9 ._()-]", "_").replaceAll("^[ .]+", "");
        if (name.isEmpty()) name = "travel-attachment";
        if (name.length() > 120) name = name.substring(name.length() - 120);
        return download(ctx, path, name, type, "Attachment not found.", "Could not download attachment");
    }

    /**
     * PB-393 v2.6.15: Price Drop Report export (/api/reports/pricedrop/<date>/price_drop/export/<format>,
     * the server's PB-296 renderers) to Downloads, like a Travel attachment.
     */
    public PdfResult downloadPriceDropExport(Context ctx, String key, String format) throws IOException {
        String[] p = Comments.keyParts(key);
        int f = java.util.Arrays.asList("pdf", "xlsx", "json", "md").indexOf(format);
        if (p == null || p[2] != null || f < 0 || !p[0].matches("^\\d{4}-\\d{2}-\\d{2}$") || !PriceDropModel.TYPE.equals(p[1]))
            throw new ApiException(400, "This report cannot be exported.");
        String[] mime = {"application/pdf", "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet",
                "application/json", "text/markdown"};
        return download(ctx, "/api/reports/pricedrop/" + p[0] + "/" + p[1] + "/export/" + format,
                "Price-Drop-Report-" + p[0] + "." + format, mime[f], "This report is no longer available.", "Could not export the report");
    }

    /** Streams an owner-session GET to Downloads (MediaStore on Android 10+). */
    private PdfResult download(Context ctx, String path, String name, String type, String notFound, String failed) throws IOException {
        String cookie = store.getCookie();
        if (cookie == null) throw new ApiException(401, "Sign in required");
        URL url = new URL(Models.ORIGIN + path);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod("GET");
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(60000);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Cookie", Models.COOKIE_NAME + "=" + cookie);
            int code = conn.getResponseCode();
            if (code == 401) {
                store.clear();
                throw new ApiException(401, "Session expired");
            }
            if (code == 404) throw new ApiException(404, notFound);
            if (code < 200 || code >= 300) throw new ApiException(code, failed + " (HTTP " + code + ").");
            InputStream in = conn.getInputStream();
            if (Build.VERSION.SDK_INT >= 29) {
                ContentResolver cr = ctx.getContentResolver();
                ContentValues cv = new ContentValues();
                cv.put(MediaStore.Downloads.DISPLAY_NAME, name);
                cv.put(MediaStore.Downloads.MIME_TYPE, type);
                cv.put(MediaStore.Downloads.RELATIVE_PATH, Environment.DIRECTORY_DOWNLOADS);
                cv.put(MediaStore.Downloads.IS_PENDING, 1);
                Uri uri = cr.insert(MediaStore.Downloads.EXTERNAL_CONTENT_URI, cv);
                if (uri == null) throw new IOException("Could not create download entry.");
                long total = 0;
                try (OutputStream out = cr.openOutputStream(uri)) {
                    if (out == null) throw new IOException("Could not open output stream.");
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        out.write(buf, 0, n);
                        total += n;
                    }
                }
                ContentValues done = new ContentValues();
                done.put(MediaStore.Downloads.IS_PENDING, 0);
                cr.update(uri, done, null, null);
                return new PdfResult(uri, name, total);
            } else {
                File dir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS);
                if (!dir.exists()) dir.mkdirs();
                File f = new File(dir, name);
                long total = 0;
                try (FileOutputStream out = new FileOutputStream(f)) {
                    byte[] buf = new byte[8192];
                    int n;
                    while ((n = in.read(buf)) >= 0) {
                        out.write(buf, 0, n);
                        total += n;
                    }
                }
                return new PdfResult(Uri.fromFile(f), name, total);
            }
        } finally {
            conn.disconnect();
        }
    }

    private static Object emptyToNull(String s) {
        if (s == null || s.trim().isEmpty()) return JSONObject.NULL;
        return s.trim();
    }

    private void checkAuth(HttpResp r) throws ApiException {
        if (r.code == 401) {
            store.clear();
            throw new ApiException(401, "Session expired");
        }
    }

    private static final class HttpResp {
        final int code;
        final String body;
        final List<String> setCookies;
        HttpResp(int code, String body, List<String> setCookies) {
            this.code = code;
            this.body = body;
            this.setCookies = setCookies;
        }
    }

    private HttpResp request(String method, String path, String jsonBody, boolean sendCookie) throws IOException {
        if (path.contains("?")) throw new ApiException(400, "Query strings are not allowed");
        URL url = new URL(Models.ORIGIN + path);
        HttpURLConnection conn = (HttpURLConnection) url.openConnection();
        try {
            conn.setRequestMethod(method);
            conn.setConnectTimeout(15000);
            conn.setReadTimeout(25000);
            conn.setUseCaches(false);
            conn.setInstanceFollowRedirects(false);
            conn.setRequestProperty("Accept", "application/json");
            if (sendCookie) {
                String cookie = store.getCookie();
                if (cookie == null) throw new ApiException(401, "Sign in required");
                conn.setRequestProperty("Cookie", Models.COOKIE_NAME + "=" + cookie);
            }
            if ("POST".equals(method)) {
                conn.setRequestProperty("Origin", Models.ORIGIN);
                conn.setRequestProperty("Content-Type", "application/json");
                conn.setDoOutput(true);
                byte[] bytes = (jsonBody == null ? "{}" : jsonBody).getBytes(StandardCharsets.UTF_8);
                conn.setFixedLengthStreamingMode(bytes.length);
                try (OutputStream out = conn.getOutputStream()) {
                    out.write(bytes);
                }
            }
            int code = conn.getResponseCode();
            InputStream stream = code >= 400 ? conn.getErrorStream() : conn.getInputStream();
            String body = readStream(stream);
            Map<String, List<String>> hdrs = conn.getHeaderFields();
            List<String> setCookies = null;
            for (Map.Entry<String, List<String>> e : hdrs.entrySet()) {
                if (e.getKey() != null && e.getKey().equalsIgnoreCase("Set-Cookie")) {
                    setCookies = e.getValue();
                    break;
                }
            }
            return new HttpResp(code, body, setCookies);
        } finally {
            conn.disconnect();
        }
    }

    private static String readStream(InputStream in) throws IOException {
        if (in == null) return "";
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buf = new byte[8192];
        int n;
        while ((n = in.read(buf)) >= 0) {
            out.write(buf, 0, n);
        }
        return out.toString("UTF-8");
    }
}
