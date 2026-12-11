package org.aevora.pocket;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.widget.RemoteViews;

/** A launcher control widget. No conversation data is shared with the launcher. */
public final class EchoWidget extends AppWidgetProvider {
    private static final String TALK_ACTION = "org.aevora.pocket.WIDGET_TALK";

    @Override public void onUpdate(Context context, AppWidgetManager manager, int[] widgetIds) {
        if (widgetIds.length > 0) manager.updateAppWidget(widgetIds, render(context));
    }

    static RemoteViews render(Context context) {
        RemoteViews views = new RemoteViews(context.getPackageName(), resource(context, "echo_widget", "layout"));
        views.setOnClickPendingIntent(resource(context, "echo_widget_chat", "id"), shortcut(context, false));
        views.setOnClickPendingIntent(resource(context, "echo_widget_talk", "id"), shortcut(context, true));
        return views;
    }

    static PendingIntent shortcut(Context context, boolean talk) {
        Intent launch = talk ? new Intent(TALK_ACTION).setComponent(talkComponent(context))
            : new Intent(context, Chat.class).setAction(Intent.ACTION_MAIN);
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
        return PendingIntent.getActivity(context, 0, launch, PendingIntent.FLAG_IMMUTABLE);
    }

    static boolean acceptsTalk(Context context, Intent incoming) {
        return TALK_ACTION.equals(incoming.getAction()) && talkComponent(context).equals(incoming.getComponent());
    }

    private static ComponentName talkComponent(Context context) {
        return new ComponentName(context.getPackageName(), context.getPackageName() + ".WidgetTalk");
    }

    private static int resource(Context context, String name, String type) {
        return context.getResources().getIdentifier(name, type, context.getPackageName());
    }
}
