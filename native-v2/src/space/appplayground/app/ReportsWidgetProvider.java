package space.appplayground.app;

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.widget.RemoteViews;

import java.util.Map;

public class ReportsWidgetProvider extends AppWidgetProvider {
    @Override
    public void onUpdate(Context ctx, AppWidgetManager mgr, int[] appWidgetIds) {
        SessionStore store = new SessionStore(ctx);
        int total = store.getCachedUnreadTotal();
        Map<String, Integer> unread = store.getCachedUnread();
        for (int id : appWidgetIds) {
            RemoteViews rv = new RemoteViews(ctx.getPackageName(), R.layout.widget_reports);
            rv.setOnClickPendingIntent(R.id.w_rep_header, WidgetHelper.pending(ctx, "appplayground://open/reports", 200));
            WidgetHelper.applyBadge(rv, R.id.w_rep_total_badge, total);

            bind(ctx, rv, R.id.w_lane_stock, R.id.wb_stock, "stock", unread, 201);
            bind(ctx, rv, R.id.w_lane_returns, R.id.wb_returns, "returns", unread, 202);
            bind(ctx, rv, R.id.w_lane_cards, R.id.wb_cards, "cards", unread, 203);
            bind(ctx, rv, R.id.w_lane_health, R.id.wb_health, "health", unread, 204);
            bind(ctx, rv, R.id.w_lane_united, R.id.wb_united, "united", unread, 205);
            bind(ctx, rv, R.id.w_lane_claims, R.id.wb_claims, "claims", unread, 206);
            bind(ctx, rv, R.id.w_lane_privacy, R.id.wb_privacy, "privacy", unread, 207);
            bind(ctx, rv, R.id.w_lane_usage, R.id.wb_usage, "usage", unread, 208);

            mgr.updateAppWidget(id, rv);
        }
    }

    private static void bind(Context ctx, RemoteViews rv, int tileId, int badgeId,
                             String lane, Map<String, Integer> unread, int code) {
        rv.setOnClickPendingIntent(tileId, WidgetHelper.pending(ctx, "appplayground://open/reports/" + lane, code));
        Integer v = unread.get(lane);
        WidgetHelper.applyBadge(rv, badgeId, v == null ? 0 : v);
    }
}
