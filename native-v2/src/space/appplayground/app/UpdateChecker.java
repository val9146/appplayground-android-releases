package space.appplayground.app;

import org.json.JSONArray;
import org.json.JSONException;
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
import java.util.Locale;

/**
 * GitHub Releases update checker. Pure Java (java.net + org.json) so version
 * comparison and release parsing are unit-testable on the JVM host.
 * Android-specific install steps live in MainActivity / ApkFileProvider.
 */
public final class UpdateChecker {
    /** The ONE place the releases repository (owner/repo) is configured. */
    public static final String RELEASES_REPO = "val9146/appplayground-android-releases";

    public static final String LATEST_URL = "https://api.github.com/repos/" + RELEASES_REPO + "/releases/latest";
    public static final String APK_MIME = "application/vnd.android.package-archive";
    private static final String USER_AGENT = "AppPlayground-Android-Updater";
    private static final long MAX_APK_BYTES = 200L * 1024 * 1024;

    private UpdateChecker() {}

    public static final class Release {
        public final String tag;        // as published, e.g. "v2.1.0"
        public final String version;    // tag without leading "v", e.g. "2.1.0"
        public final String name;
        public final String notes;
        public final String apkUrl;     // browser_download_url of the first .apk asset, may be null
        public final String apkName;
        public final long apkSize;
        public final String htmlUrl;

        Release(String tag, String version, String name, String notes, String apkUrl, String apkName, long apkSize, String htmlUrl) {
            this.tag = tag;
            this.version = version;
            this.name = name;
            this.notes = notes;
            this.apkUrl = apkUrl;
            this.apkName = apkName;
            this.apkSize = apkSize;
            this.htmlUrl = htmlUrl;
        }
    }

    public enum Status { UPDATE_AVAILABLE, UP_TO_DATE, NO_RELEASES, RATE_LIMITED, NETWORK_ERROR, ERROR }

    public static final class Result {
        public final Status status;
        public final Release release;   // non-null for UPDATE_AVAILABLE / UP_TO_DATE
        public final String message;    // friendly, user-facing

        Result(Status status, Release release, String message) {
            this.status = status;
            this.release = release;
            this.message = message;
        }
    }

    /** Strips a leading "v"/"V" and whitespace. */
    public static String normalizeVersion(String v) {
        if (v == null) return "";
        String s = v.trim();
        if (s.startsWith("v") || s.startsWith("V")) s = s.substring(1);
        return s.trim();
    }

    /**
     * Semantic version compare: returns &lt;0 if a&lt;b, 0 if equal, &gt;0 if a&gt;b.
     * Handles a leading "v", missing components (2.1 == 2.1.0), build metadata
     * (+...), and pre-release tags (2.1.0-beta.1 &lt; 2.1.0).
     */
    public static int compareVersions(String a, String b) {
        String x = normalizeVersion(a);
        String y = normalizeVersion(b);
        int plusX = x.indexOf('+');
        if (plusX >= 0) x = x.substring(0, plusX);
        int plusY = y.indexOf('+');
        if (plusY >= 0) y = y.substring(0, plusY);
        String preX = null, preY = null;
        int dx = x.indexOf('-');
        if (dx >= 0) { preX = x.substring(dx + 1); x = x.substring(0, dx); }
        int dy = y.indexOf('-');
        if (dy >= 0) { preY = y.substring(dy + 1); y = y.substring(0, dy); }

        String[] px = x.isEmpty() ? new String[0] : x.split("\\.");
        String[] py = y.isEmpty() ? new String[0] : y.split("\\.");
        int n = Math.max(px.length, py.length);
        for (int i = 0; i < n; i++) {
            long ix = i < px.length ? parseNum(px[i]) : 0;
            long iy = i < py.length ? parseNum(py[i]) : 0;
            if (ix != iy) return ix < iy ? -1 : 1;
        }
        if (preX == null && preY == null) return 0;
        if (preX == null) return 1;   // release > pre-release
        if (preY == null) return -1;
        return comparePre(preX, preY);
    }

    private static int comparePre(String a, String b) {
        String[] pa = a.split("\\.");
        String[] pb = b.split("\\.");
        int n = Math.max(pa.length, pb.length);
        for (int i = 0; i < n; i++) {
            if (i >= pa.length) return -1;
            if (i >= pb.length) return 1;
            boolean na = pa[i].matches("\\d+"), nb = pb[i].matches("\\d+");
            int c;
            if (na && nb) c = Long.compare(Long.parseLong(pa[i]), Long.parseLong(pb[i]));
            else if (na) c = -1;
            else if (nb) c = 1;
            else c = pa[i].compareTo(pb[i]);
            if (c != 0) return c < 0 ? -1 : 1;
        }
        return 0;
    }

    private static long parseNum(String s) {
        StringBuilder d = new StringBuilder();
        for (char c : s.trim().toCharArray()) {
            if (Character.isDigit(c)) d.append(c); else break;
        }
        if (d.length() == 0) return 0;
        try { return Long.parseLong(d.toString()); } catch (NumberFormatException e) { return 0; }
    }

    /** Parses a GitHub "release" JSON object. Returns null if it has no tag. */
    public static Release parseRelease(String json) throws JSONException {
        JSONObject o = new JSONObject(json);
        String tag = o.optString("tag_name", "").trim();
        if (tag.isEmpty()) return null;
        String name = o.optString("name", "").trim();
        String notes = o.isNull("body") ? "" : o.optString("body", "").trim();
        String apkUrl = null, apkName = null;
        long apkSize = 0;
        JSONArray assets = o.optJSONArray("assets");
        if (assets != null) {
            for (int i = 0; i < assets.length(); i++) {
                JSONObject a = assets.optJSONObject(i);
                if (a == null) continue;
                String an = a.optString("name", "");
                String ct = a.optString("content_type", "");
                String url = a.optString("browser_download_url", "");
                boolean isApk = an.toLowerCase(Locale.US).endsWith(".apk") || APK_MIME.equals(ct);
                if (isApk && url.startsWith("https://")) {
                    apkUrl = url;
                    apkName = an;
                    apkSize = a.optLong("size", 0);
                    break;
                }
            }
        }
        String html = o.optString("html_url", "");
        return new Release(tag, normalizeVersion(tag), name.isEmpty() ? tag : name, notes, apkUrl, apkName, apkSize, html);
    }

    /** Classifies an HTTP response from the releases/latest endpoint. Pure, unit-testable. */
    public static Result evaluate(int httpCode, String body, String rateRemaining, String installedVersion) {
        if (httpCode == 404) {
            return new Result(Status.NO_RELEASES, null, "No releases published yet. You're on the latest build.");
        }
        if ((httpCode == 403 || httpCode == 429) && ("0".equals(rateRemaining) || httpCode == 429
                || (body != null && body.toLowerCase(Locale.US).contains("rate limit")))) {
            return new Result(Status.RATE_LIMITED, null, "GitHub is rate-limiting update checks right now. Try again in a little while.");
        }
        if (httpCode < 200 || httpCode >= 300) {
            return new Result(Status.ERROR, null, "Couldn't check for updates (HTTP " + httpCode + "). Try again later.");
        }
        Release r;
        try {
            r = parseRelease(body);
        } catch (JSONException e) {
            return new Result(Status.ERROR, null, "Couldn't read the update information. Try again later.");
        }
        if (r == null) {
            return new Result(Status.NO_RELEASES, null, "No releases published yet. You're on the latest build.");
        }
        if (compareVersions(r.version, installedVersion) > 0) {
            return new Result(Status.UPDATE_AVAILABLE, r, "Version " + r.version + " is available.");
        }
        return new Result(Status.UP_TO_DATE, r, "Up to date");
    }

    /** Network call (run on a background thread). Never throws; returns a friendly Result. */
    public static Result checkLatest(String installedVersion) {
        HttpURLConnection c = null;
        try {
            c = (HttpURLConnection) new URL(LATEST_URL).openConnection();
            c.setRequestMethod("GET");
            c.setConnectTimeout(15000);
            c.setReadTimeout(20000);
            c.setRequestProperty("Accept", "application/vnd.github+json");
            c.setRequestProperty("X-GitHub-Api-Version", "2022-11-28");
            c.setRequestProperty("User-Agent", USER_AGENT);
            int code = c.getResponseCode();
            InputStream in = code >= 400 ? c.getErrorStream() : c.getInputStream();
            String body = in == null ? "" : readAll(in, 2 * 1024 * 1024);
            return evaluate(code, body, c.getHeaderField("X-RateLimit-Remaining"), installedVersion);
        } catch (IOException e) {
            return new Result(Status.NETWORK_ERROR, null, "Couldn't reach GitHub. Check your connection and try again.");
        } catch (Exception e) {
            return new Result(Status.ERROR, null, "Couldn't check for updates. Try again later.");
        } finally {
            if (c != null) c.disconnect();
        }
    }

    public interface Progress {
        void onProgress(long bytes, long total);
    }

    /** Streams the APK asset into {@code dest} (follows GitHub's HTTPS redirects). */
    public static File downloadApk(String url, File dest, Progress progress) throws IOException {
        if (url == null || !url.startsWith("https://")) throw new IOException("Invalid download URL");
        String current = url;
        HttpURLConnection c = null;
        for (int hop = 0; hop < 6; hop++) {
            c = (HttpURLConnection) new URL(current).openConnection();
            c.setInstanceFollowRedirects(false);
            c.setConnectTimeout(20000);
            c.setReadTimeout(60000);
            c.setRequestProperty("User-Agent", USER_AGENT);
            c.setRequestProperty("Accept", "application/octet-stream");
            int code = c.getResponseCode();
            if (code >= 300 && code < 400) {
                String loc = c.getHeaderField("Location");
                c.disconnect();
                if (loc == null || !loc.startsWith("https://")) throw new IOException("Download redirect refused");
                current = loc;
                continue;
            }
            if (code != 200) {
                c.disconnect();
                throw new IOException("Download failed (HTTP " + code + ")");
            }
            break;
        }
        if (c == null) throw new IOException("Download failed");
        long total = c.getContentLengthLong();
        if (total > MAX_APK_BYTES) { c.disconnect(); throw new IOException("Update file is too large"); }
        File tmp = new File(dest.getParentFile(), dest.getName() + ".part");
        try (InputStream in = c.getInputStream(); OutputStream out = new FileOutputStream(tmp)) {
            byte[] buf = new byte[64 * 1024];
            long done = 0;
            int r;
            while ((r = in.read(buf)) != -1) {
                out.write(buf, 0, r);
                done += r;
                if (done > MAX_APK_BYTES) throw new IOException("Update file is too large");
                if (progress != null) progress.onProgress(done, total);
            }
        } finally {
            c.disconnect();
        }
        if (dest.exists() && !dest.delete()) throw new IOException("Could not replace old download");
        if (!tmp.renameTo(dest)) throw new IOException("Could not save download");
        return dest;
    }

    private static String readAll(InputStream in, int max) throws IOException {
        try (InputStream is = in) {
            ByteArrayOutputStream bos = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            int r;
            while ((r = is.read(buf)) != -1) {
                bos.write(buf, 0, r);
                if (bos.size() > max) break;
            }
            return new String(bos.toByteArray(), StandardCharsets.UTF_8);
        }
    }
}
