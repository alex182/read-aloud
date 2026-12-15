package dev.readaloud

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.Context
import android.content.Intent
import android.widget.RemoteViews

/** A home screen widget: one big button that opens the camera, ready to read. */
class ReadTextWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        manager.updateAppWidget(ids, views(context))
    }

    companion object {
        fun views(context: Context): RemoteViews {
            val intent = Intent(context, MainActivity::class.java)
                .setAction(MainActivity.ACTION_READ_TEXT)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            val open = PendingIntent.getActivity(context, 0, intent, PendingIntent.FLAG_IMMUTABLE)
            return RemoteViews(context.packageName, R.layout.widget_read_text).apply {
                setOnClickPendingIntent(R.id.widget_read_text, open)
            }
        }
    }
}
