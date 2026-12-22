package space.appplayground.app;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.net.Uri;
import android.view.View;
import android.widget.RemoteViews;

import java.util.Map;

/**
 * Live-updating, resizable native Android home-screen widgets for App Playground.
 * Reads cached unread counts from secret-free SessionStore widget cache and
 * deep-links directly into the native screens of MainActivity.
 */
final class WidgetHelper {
    private static final String ACTION_VIEW = Intent.ACTION_VIEW;

    private WidgetHelper() {}

    static PendingIntent pending(Context ctx, String deepLink, int requestCode) {
        Intent i = new Intent(ctx, MainActivity.class);
        i.setAction(ACTION_VIEW);
        i.setData(Uri.parse(deepLink));
        i.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_SINGLE_TOP | Intent.FLAG_ACTIVITY_CLEAR_TOP);
        return PendingIntent.getActivity(
                ctx,
                requestCode,
                i,
                PendingIntent.FLAG_UPDATE_CURRENT | PendingIntent.FLAG_IMMUTABLE);
    }

    static void applyBadge(RemoteViews rv, int viewId, int count) {
        if (count > 0) {
            rv.setTextViewText(viewId, Models.badgeText(count));
            rv.setViewVisibility(viewId, View.VISIBLE);
        } else {
            rv.setViewVisibility(viewId, View.GONE);
        }
    }

    static void refreshAll(Context ctx) {
        AppWidgetManager mgr = AppWidgetManager.getInstance(ctx);
        int[] hubIds = mgr.getAppWidgetIds(new ComponentName(ctx, HubWidgetProvider.class));
        if (hubIds != null && hubIds.length > 0) {
            new HubWidgetProvider().onUpdate(ctx, mgr, hubIds);
        }
        int[] repIds = mgr.getAppWidgetIds(new ComponentName(ctx, ReportsWidgetProvider.class));
        if (repIds != null && repIds.length > 0) {
            new ReportsWidgetProvider().onUpdate(ctx, mgr, repIds);
        }
    }
}

public class HubWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] appWidgetIds) {
        SessionStore store = new SessionStore(ctx);
        int total = store.getCachedUnreadTotal();
        for (int id : appWidgetIds) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_hub);
            rv.setOnClickPendingIntent(R.id.w_hub_header, WidgetHelper.pending(ctx, "appplayground://open/home", 100));
            rv.setOnClickPendingIntent(R.id.w_btn_home, WidgetHelper.pending(ctx, "appplayground://open/home", 101));
            rv.setOnClickPendingIntent(R.id.w_btn_reports, WidgetHelper.pending(ctx, "appplayground://open/reports", 102));
            rv.setOnClickPendingIntent(R.id.w_btn_rcalc, WidgetHelper.pending(ctx, "appplayground://open/sso/rcalc", 103));
            rv.setOnClickPendingIntent(R.id.w_btn_options, WidgetHelper.pending(ctx, "appplayground://open/sso/options", 104));
            rv.setOnClickPendingIntent(R.id.w_btn_delivery, WidgetHelper.pending(ctx, "appplayground://open/ext/delivery", 105));
            WidgetHelper.applyBadge(rv, R.id.w_hub_badge, total);
            WidgetHelper.applyBadge(rv, R.id.w_rep_badge, total);
            mgr.updateAppWidget(id, rv);
        }
    }
}
