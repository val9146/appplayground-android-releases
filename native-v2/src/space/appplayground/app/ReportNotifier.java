package space.appplayground.app;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;

import java.util.List;

/**
 * PB-279: new-report notifications (notification bar + launcher icon badge).
 *
 * One notification (id NOTIF_ID) lists the lanes with unread reports;
 * setNumber(unread count) drives the launcher badge number (Samsung One UI shows
 * the dot / number from the active notification, depending on its "App icon badges"
 * setting). Opening a lane clears it and updates / cancels the notification.
 *
 * PB-286 v2.6.1: the count follows the server's unread_total / per-lane unread map
 * (ReportWatch.applyUnread), first run included, so already-unread reports show on
 * the icon at once. The notification is NOT auto-cancelled (tapping it would wipe the
 * One UI badge before the reports are read); it is cancelled only when the count is 0.
 * State is secret-free app-private SharedPreferences ("apg_report_watch").
 */
public final class ReportNotifier {
    private ReportNotifier() {}

    public static final String CHANNEL_ID = "new_reports";
    static final int NOTIF_ID = 2790;
    static final int TEST_NOTIF_ID = 2791;
    static final int JOB_ID = 2790;
    private static final long PERIOD_MS = 15L * 60L * 1000L; // JobInfo minimum period
    private static final String PREFS = "apg_report_watch";
    private static final String K_STATE = "state";
    private static final String K_ENABLED = "enabled";
    private static final String K_PERM_ASKED = "perm_asked";
    private static final String K_LAST_CHECK = "last_check";
    private static final String K_LAST_RESULT = "last_result";
    private static final String K_POSTED = "posted_sig";
    public static final String PERM = "android.permission.POST_NOTIFICATIONS";

    private static final Object LOCK = new Object();

    private static SharedPreferences prefs(Context ctx) {
        return ctx.getApplicationContext().getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    // ---- Settings -------------------------------------------------------------

    public static boolean isEnabled(Context ctx) { return prefs(ctx).getBoolean(K_ENABLED, true); }

    public static void setEnabled(Context ctx, boolean on) {
        prefs(ctx).edit().putBoolean(K_ENABLED, on).remove(K_POSTED).apply();
        if (on) schedule(ctx);
        else {
            cancelJob(ctx);
            NotificationManager nm = nm(ctx);
            if (nm != null) nm.cancel(NOTIF_ID);
        }
    }

    public static boolean permissionAsked(Context ctx) { return prefs(ctx).getBoolean(K_PERM_ASKED, false); }

    public static void markPermissionAsked(Context ctx) { prefs(ctx).edit().putBoolean(K_PERM_ASKED, true).apply(); }

    /** Android 13+ runtime permission (always true below 33). */
    public static boolean hasPermission(Context ctx) {
        return Build.VERSION.SDK_INT < 33
                || ctx.checkSelfPermission(PERM) == PackageManager.PERMISSION_GRANTED;
    }

    /** Permission granted and notifications not blocked in system settings. */
    public static boolean canPost(Context ctx) {
        NotificationManager nm = nm(ctx);
        if (nm == null || !hasPermission(ctx) || !nm.areNotificationsEnabled()) return false;
        NotificationChannel ch = nm.getNotificationChannel(CHANNEL_ID);
        return ch == null || ch.getImportance() != NotificationManager.IMPORTANCE_NONE;
    }

    public static long lastCheck(Context ctx) { return prefs(ctx).getLong(K_LAST_CHECK, 0L); }

    public static String lastResult(Context ctx) { return prefs(ctx).getString(K_LAST_RESULT, ""); }

    public static Intent systemSettingsIntent(Context ctx) {
        Intent i = new Intent("android.settings.APP_NOTIFICATION_SETTINGS");
        i.putExtra("android.provider.extra.APP_PACKAGE", ctx.getPackageName());
        i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        return i;
    }

    // ---- Channel / scheduling -------------------------------------------------

    private static NotificationManager nm(Context ctx) {
        return (NotificationManager) ctx.getSystemService(Context.NOTIFICATION_SERVICE);
    }

    public static void ensureChannel(Context ctx) {
        NotificationManager nm = nm(ctx);
        if (nm == null || nm.getNotificationChannel(CHANNEL_ID) != null) return;
        NotificationChannel ch = new NotificationChannel(CHANNEL_ID, "New reports",
                NotificationManager.IMPORTANCE_DEFAULT);
        ch.setDescription("A new report or revision arrived in a Reports lane.");
        ch.setShowBadge(true);
        nm.createNotificationChannel(ch);
    }

    /** Periodic 15-minute background check (persisted across reboots). Idempotent. */
    public static void schedule(Context ctx) {
        ensureChannel(ctx);
        if (!isEnabled(ctx)) return;
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js == null) return;
        JobInfo pending = js.getPendingJob(JOB_ID);
        if (pending != null && pending.isPeriodic() && pending.getIntervalMillis() == PERIOD_MS) return;
        JobInfo job = new JobInfo.Builder(JOB_ID, new ComponentName(ctx, ReportCheckJob.class))
                .setPeriodic(PERIOD_MS)
                .setPersisted(true)
                .setRequiredNetworkType(JobInfo.NETWORK_TYPE_ANY)
                .build();
        try {
            js.schedule(job);
        } catch (Exception ignored) {}
    }

    static void cancelJob(Context ctx) {
        JobScheduler js = (JobScheduler) ctx.getSystemService(Context.JOB_SCHEDULER_SERVICE);
        if (js != null) js.cancel(JOB_ID);
    }

    // ---- Check ----------------------------------------------------------------

    /**
     * Fetches latest-meta and posts a notification for lanes with a new report or
     * revision. Blocking: call off the main thread. openLane = lane currently shown
     * in the foreground (cleared right away), may be null. A 401 / no session is a
     * silent skip; network errors are a silent skip too.
     */
    public static void check(Context ctx, String openLane) {
        check(ctx, openLane, false);
    }

    /**
     * force = true (first run / app start): re-post the badge notification even when
     * nothing changed, so the launcher badge shows the real unread count right away.
     */
    public static void check(Context ctx, String openLane, boolean force) {
        Context app = ctx.getApplicationContext();
        if (!isEnabled(app)) return;
        String body;
        try {
            body = new ApiClient(new SessionStore(app)).getLatestMetaQuiet();
        } catch (Exception e) {
            record(app, "offline");
            return;
        }
        if (body == null) {
            record(app, "signed-out");
            return;
        }
        java.util.Map<String, ReportWatch.LaneMeta> latest;
        try {
            latest = ReportWatch.parseLatestMeta(body);
        } catch (Exception e) {
            record(app, "bad-response");
            return;
        }
        ReportWatch.Unread unread = ReportWatch.parseUnread(body);
        synchronized (LOCK) {
            ReportWatch.State st = load(app);
            List<String> fresh = ReportWatch.apply(st, latest);
            ReportWatch.applyUnread(st, unread);
            if (openLane != null) {
                ReportWatch.clearLane(st, openLane);
                fresh.remove(openLane);
            }
            // Only lanes still counted on the badge re-alert (a report read elsewhere does not).
            boolean alert = false;
            for (String lane : fresh) if (st.laneBadge(lane) > 0) { alert = true; break; }
            save(app, st);
            sync(app, st, alert, force);
        }
        record(app, "ok");
    }

    /** The owner opened a lane: drop it from the badge and update / cancel the notification. */
    public static void clearLane(Context ctx, String lane) {
        Context app = ctx.getApplicationContext();
        synchronized (LOCK) {
            ReportWatch.State st = load(app);
            if (!ReportWatch.clearLane(st, lane)) return;
            save(app, st);
            sync(app, st, false, true);
        }
    }

    public static int badgeCount(Context ctx) {
        synchronized (LOCK) {
            return load(ctx.getApplicationContext()).badgeCount();
        }
    }

    private static ReportWatch.State load(Context app) {
        return ReportWatch.State.fromJson(prefs(app).getString(K_STATE, null));
    }

    private static void save(Context app, ReportWatch.State st) {
        prefs(app).edit().putString(K_STATE, st.toJson()).apply();
    }

    private static void record(Context app, String result) {
        prefs(app).edit().putLong(K_LAST_CHECK, System.currentTimeMillis()).putString(K_LAST_RESULT, result).apply();
    }

    private static PendingIntent openIntent(Context ctx, String deepLink, int requestCode) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setAction(Intent.ACTION_VIEW);
        i.setData(Uri.parse(deepLink));
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(ctx, requestCode, i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    /** Signature of what the badge notification shows (count + lanes). */
    static String signature(ReportWatch.State st) {
        StringBuilder sb = new StringBuilder().append(st.badgeCount());
        for (String lane : st.badgeLanes()) sb.append('|').append(lane).append(':').append(st.laneBadge(lane));
        return sb.toString();
    }

    /**
     * PB-286: keeps the badge notification in line with the unread count. Cancels at 0;
     * posts when alerting, forced, the count / lanes changed, or it is not showing.
     */
    private static void sync(Context app, ReportWatch.State st, boolean alert, boolean force) {
        NotificationManager nm = nm(app);
        if (nm == null) return;
        String sig = signature(st);
        String last = prefs(app).getString(K_POSTED, "");
        if (st.badgeCount() == 0) {
            nm.cancel(NOTIF_ID);
            prefs(app).edit().putString(K_POSTED, sig).apply();
            return;
        }
        // A notification the owner swiped away is only re-posted when something changed.
        if (!alert && !force && sig.equals(last)) return;
        if (!canPost(app)) return; // not recorded: posted once permission / settings allow it
        post(app, st, alert);
        prefs(app).edit().putString(K_POSTED, sig).apply();
    }

    /** Posts (alert = true: new report, sound/heads-up) or quietly updates the notification. */
    private static void post(Context app, ReportWatch.State st, boolean alert) {
        NotificationManager nm = nm(app);
        if (nm == null) return;
        int n = st.badgeCount();
        if (n == 0) {
            nm.cancel(NOTIF_ID);
            return;
        }
        if (!canPost(app)) return;
        ensureChannel(app);
        Notification.Builder b = new Notification.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_apg)
                .setColor(UiKit.NAVY)
                .setContentTitle(ReportWatch.notificationTitle(st))
                .setContentText(ReportWatch.notificationText(st))
                .setNumber(n)
                .setAutoCancel(false) // PB-286: tapping must not wipe the One UI badge; cancelled at 0 unread
                .setOnlyAlertOnce(!alert)
                .setCategory(Notification.CATEGORY_STATUS)
                .setBadgeIconType(Notification.BADGE_ICON_SMALL)
                .setShowWhen(true)
                .setWhen(System.currentTimeMillis())
                .setContentIntent(openIntent(app, ReportWatch.deepLink(st), NOTIF_ID));
        if (st.badgeLanes().size() > 1) {
            Notification.InboxStyle style = new Notification.InboxStyle();
            for (String lane : st.badgeLanes()) {
                style.addLine(ReportWatch.laneLine(st, lane));
            }
            style.setSummaryText("Tap to open Reports");
            b.setStyle(style);
        }
        try {
            if (alert) nm.cancel(NOTIF_ID); // re-alert for a genuinely new report
            nm.notify(NOTIF_ID, b.build());
        } catch (SecurityException ignored) {}
    }

    /** Settings "Send test notification": bar + badge check with setNumber. */
    public static boolean postTest(Context ctx) {
        Context app = ctx.getApplicationContext();
        NotificationManager nm = nm(app);
        if (nm == null || !canPost(app)) return false;
        ensureChannel(app);
        int n = Math.max(1, badgeCount(app));
        Notification notif = new Notification.Builder(app, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_apg)
                .setColor(UiKit.NAVY)
                .setContentTitle("Test notification")
                .setContentText("New-report notifications work. The app icon badge should show now.")
                .setNumber(n)
                .setAutoCancel(true)
                .setBadgeIconType(Notification.BADGE_ICON_SMALL)
                .setContentIntent(openIntent(app, "appplayground://open/reports", TEST_NOTIF_ID))
                .build();
        try {
            nm.notify(TEST_NOTIF_ID, notif);
            return true;
        } catch (SecurityException e) {
            return false;
        }
    }
}
