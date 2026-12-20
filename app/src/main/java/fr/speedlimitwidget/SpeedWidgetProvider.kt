package fr.speedlimitwidget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.widget.RemoteViews
import java.text.DateFormat
import java.util.Date

/** Widget d'ecran d'accueil : Compact ou Detaille, contenu sans doublon avec OsmAnd. */
class SpeedWidgetProvider : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        for (appWidgetId in appWidgetIds) {
            render(context, appWidgetManager, appWidgetId)
        }
    }

    override fun onDeleted(context: Context, appWidgetIds: IntArray) {
        val prefs = Prefs(context)
        for (appWidgetId in appWidgetIds) {
            prefs.removeWidget(appWidgetId)
        }
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        appWidgetManager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        render(context, appWidgetManager, appWidgetId)
    }

    companion object {
        fun updateAllWidgets(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val component = ComponentName(context, SpeedWidgetProvider::class.java)
            val ids = manager.getAppWidgetIds(component)
            for (id in ids) {
                render(context, manager, id)
            }
        }

        fun render(context: Context, manager: AppWidgetManager, appWidgetId: Int) {
            val prefs = Prefs(context)
            val runtime = prefs.readState()
            val detailed = prefs.widgetLayout(appWidgetId) == Prefs.LAYOUT_DETAILED
            val layoutRes = if (detailed) R.layout.widget_detailed else R.layout.widget_compact
            val views = RemoteViews(context.packageName, layoutRes)

            val nowMs = System.currentTimeMillis()
            views.setTextViewText(R.id.widgetStateText, stateLabel(context, runtime, nowMs))
            views.setInt(R.id.widgetRoot, "setBackgroundResource", backgroundFor(runtime, nowMs))

            if (detailed) {
                val timeText = if (runtime.lastUpdateMs > 0L) {
                    val time = DateFormat.getTimeInstance(DateFormat.SHORT).format(Date(runtime.lastUpdateMs))
                    context.getString(R.string.widget_time_format, time)
                } else {
                    ""
                }
                views.setTextViewText(R.id.widgetTimeText, timeText)
            }

            val pendingIntent = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            views.setOnClickPendingIntent(R.id.widgetRoot, pendingIntent)
            manager.updateAppWidget(appWidgetId, views)
        }

        internal fun backgroundFor(runtime: RuntimeState, nowMs: Long = System.currentTimeMillis()): Int =
            when (RuntimePresentation.displayState(runtime, nowMs)) {
                DisplayState.NOT_MONITORING,
                DisplayState.WAITING_GPS,
                DisplayState.STOPPED -> R.drawable.widget_bg_stopped
                DisplayState.OVERSPEED -> R.drawable.widget_bg_overspeed
                DisplayState.UNKNOWN_LIMIT -> R.drawable.widget_bg_unknown
                DisplayState.OK -> R.drawable.widget_bg_ok
            }

        internal fun stateLabel(
            context: Context,
            runtime: RuntimeState,
            nowMs: Long = System.currentTimeMillis()
        ): String = when (RuntimePresentation.displayState(runtime, nowMs)) {
            DisplayState.NOT_MONITORING -> context.getString(R.string.state_not_monitoring)
            DisplayState.WAITING_GPS -> context.getString(R.string.state_waiting_gps)
            DisplayState.OVERSPEED -> context.getString(R.string.state_overspeed, runtime.overspeedKmh)
            DisplayState.UNKNOWN_LIMIT -> context.getString(R.string.state_unknown_limit)
            DisplayState.STOPPED -> context.getString(R.string.state_stopped)
            DisplayState.OK -> context.getString(R.string.state_ok)
        }

        /** Ligne detail de la bulle (vitesse et limite), ou null si aucun releve exploitable. */
        internal fun detailLabel(
            context: Context,
            runtime: RuntimeState,
            nowMs: Long = System.currentTimeMillis()
        ): String? = when (val detail = RuntimePresentation.detail(runtime, nowMs)) {
            null -> null
            is SpeedDetail.SpeedOnly ->
                context.getString(R.string.bubble_detail_speed_format, detail.speedKmh)
            is SpeedDetail.SpeedAndLimit -> context.getString(
                R.string.bubble_detail_speed_limit_format,
                detail.speedKmh,
                detail.limitKmh
            )
        }
    }
}
