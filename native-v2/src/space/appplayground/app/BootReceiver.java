package space.appplayground.app;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;

/**
 * PB-279: re-schedules the periodic new-report check after a reboot or an app
 * update (the job is persisted; this is a safety net).
 */
public final class BootReceiver extends BroadcastReceiver {
    @Override
    public void onReceive(Context ctx, Intent intent) {
        String a = intent == null ? null : intent.getAction();
        if (Intent.ACTION_BOOT_COMPLETED.equals(a) || Intent.ACTION_MY_PACKAGE_REPLACED.equals(a)) {
            try {
                ReportNotifier.schedule(ctx);
            } catch (Exception ignored) {}
        }
    }
}
