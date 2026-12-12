package com.jckfr.salah

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.widget.RemoteViews
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime

class PrayerWidget : AppWidgetProvider() {
    override fun onUpdate(ctx: Context, mgr: AppWidgetManager, ids: IntArray) = update(ctx)

    companion object {
        private val DOTS = intArrayOf(R.id.w_p0, R.id.w_p1, R.id.w_p2, R.id.w_p3, R.id.w_p4)
        private val NAMES = intArrayOf(R.id.w_n0, R.id.w_n1, R.id.w_n2, R.id.w_n3, R.id.w_n4)
        private val DAYS = intArrayOf(R.id.w_d0, R.id.w_d1, R.id.w_d2, R.id.w_d3, R.id.w_d4, R.id.w_d5, R.id.w_d6)

        // The app's status colors, lifted for the dark green background.
        private fun color(status: Int) = when (status) {
            St.ON_TIME -> 0xFF7FD3B8.toInt()
            St.LATE -> 0xFFE2C27A.toInt()
            St.MISSED -> 0xFFE5484D.toInt()
            St.EXCUSED -> 0xFFD9779B.toInt()
            else -> 0xFFF2ECE0.toInt()
        }

        /** Refreshes everything that shows the day at a glance: this widget and the always-on notification. */
        fun update(context: Context) {
            Alarms.status(context)
            val mgr = AppWidgetManager.getInstance(context)
            val ids = mgr.getAppWidgetIds(ComponentName(context, PrayerWidget::class.java))
            if (ids.isNotEmpty()) mgr.updateAppWidget(ids, views(context))
        }

        fun added(ctx: Context) = AppWidgetManager.getInstance(ctx).getAppWidgetIds(ComponentName(ctx, PrayerWidget::class.java)).isNotEmpty()

        /** Asks the launcher to place the widget; false when it can't, so the user adds it by hand. */
        fun requestPin(ctx: Context): Boolean {
            val mgr = AppWidgetManager.getInstance(ctx)
            val preview = Bundle().apply { putParcelable(AppWidgetManager.EXTRA_APPWIDGET_PREVIEW, views(ctx)) } // today's times, not the blank layout
            return mgr.isRequestPinAppWidgetSupported && mgr.requestPinAppWidget(ComponentName(ctx, PrayerWidget::class.java), preview, null)
        }

        fun lastSevenDays(today: LocalDate): List<LocalDate> = (7 downTo 1).map { today.minusDays(it.toLong()) }

        fun views(context: Context): RemoteViews {
            val ctx = context.localized()
            val p = Prefs(ctx)
            val log = LogDb.get(ctx).all()
            val now = ZonedDateTime.now()
            val today = LocalDate.now()
            val v = RemoteViews(ctx.packageName, R.layout.widget)

            v.setTextViewText(R.id.w_label, ctx.getString(R.string.next_prayer))
            val next = p.next(now)
            if (next == null) {
                v.setTextViewText(R.id.w_next, ctx.getString(R.string.widget_setup))
                v.setViewVisibility(R.id.w_count, View.GONE)
            } else {
                v.setTextViewText(R.id.w_next, ctx.prayerName(next.first))
                v.setTextViewText(R.id.w_time, ctx.hm(next.second))
                v.setViewVisibility(R.id.w_count, View.VISIBLE)
                val left = Duration.between(now, next.second).toMillis()
                v.setChronometer(R.id.w_count, SystemClock.elapsedRealtime() + left, ctx.getString(R.string.in_s), true)
                v.setChronometerCountDown(R.id.w_count, true)
            }

            val streak = Stats.streaks(log, today).first
            v.setTextViewText(R.id.w_streak, if (streak > 0) ctx.resources.getQuantityString(R.plurals.streak_days, streak, streak) else "")

            val todayLog = log[today] ?: IntArray(5)
            for (i in 0..4) {
                v.setTextViewText(NAMES[i], ctx.prayerName(i))
                v.setInt(DOTS[i], "setColorFilter", color(todayLog[i]))
                v.setInt(DOTS[i], "setImageAlpha", if (todayLog[i] == St.NONE) 70 else 255)
            }

            // Last seven completed days before today, oldest first: gold for a full day, otherwise cream that fills in with each prayer.
            v.setTextViewText(R.id.w_week, ctx.getString(R.string.widget_week))
            val days = lastSevenDays(today)
            for (d in 0..6) {
                val n = log[days[d]]?.count(Stats::prayed) ?: 0
                v.setInt(DAYS[d], "setColorFilter", if (n == 5) 0xFFC9A24A.toInt() else 0xFFF2ECE0.toInt())
                v.setInt(DAYS[d], "setImageAlpha", if (n == 0) 50 else 90 + 33 * n)
            }

            v.setOnClickPendingIntent(R.id.widget_root, Alarms.openApp(ctx))
            return v
        }
    }
}
