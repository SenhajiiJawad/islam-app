package com.jckfr.salah

import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.VolumeProvider
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import android.provider.Settings
import android.text.format.DateFormat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import java.time.Instant
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter

fun Context.hm(t: ZonedDateTime): String =
    t.format(DateTimeFormatter.ofPattern(if (DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm a", appLocale()))

object Alarms {
    const val ADHAN = 0
    const val PRE = 1
    const val LOCK = 2
    const val READ = 3
    const val IQAMAH = 4

    data class Ev(val at: ZonedDateTime, val prayer: Int, val kind: Int, val date: LocalDate)

    /** The first event after [now]. A lower kind wins a shared minute, so an adhan is never swallowed by a block or iqamah event. */
    fun nextEvent(
        days: List<DayTimes>,
        now: ZonedDateTime,
        preMin: Int,
        lockDelayMin: Int,
        snoozeUntil: Long,
        readAt: Int = -1,
        adhkarLock: Boolean = false,
        adhkarSnoozeUntil: Long = 0L,
        iqamahEnabled: Boolean = false,
        iqamahOffsets: IntArray = IQAMAH_DEFAULTS,
        iqamahLead: Int = 0,
        quranLock: Boolean = false,
        quranLockMode: String = Khatm.MODE_TIME,
        quranLockTime: Int = 21 * 60,
        quranRandomSeed: Long = 0L,
        quranSnoozeUntil: Long = 0L,
    ): Ev? {
        val events = days.flatMap { day ->
            day.prayers.flatMapIndexed { i, t ->
                listOfNotNull(
                    Ev(t, i, ADHAN, day.date),
                    if (preMin > 0) Ev(t.minusMinutes(preMin.toLong()), i, PRE, day.date) else null,
                    if (lockDelayMin > 0) Ev(t.plusMinutes(lockDelayMin.toLong()), i, LOCK, day.date) else null,
                    if (iqamahEnabled && iqamahLead > 0) day.iqamahReminderAt(i, iqamahOffsets[i], iqamahLead)?.let { Ev(it, i, IQAMAH, day.date) } else null,
                )
            }
        } + Ev(Instant.ofEpochMilli(snoozeUntil).atZone(now.zone), -1, LOCK, now.toLocalDate()) + // "remind me later" is over
            Instant.ofEpochMilli(adhkarSnoozeUntil).atZone(now.zone).let { Ev(it, -1, LOCK, it.toLocalDate()) } + // adhkar snooze is over
            Instant.ofEpochMilli(quranSnoozeUntil).atZone(now.zone).let { Ev(it, -1, LOCK, it.toLocalDate()) } + // quran snooze is over
            days.filter { quranLock }.map {
                val at = Khatm.blockTriggerTime(it, quranLockMode, quranLockTime, quranRandomSeed)
                Ev(at, -1, LOCK, it.date)
            } +
            days.map { Ev(it.date.atStartOfDay(now.zone), -1, LOCK, it.date) } + // midnight: the day's tally starts over
            days.filter { readAt >= 0 }.map { Ev(it.date.atStartOfDay(now.zone).plusMinutes(readAt.toLong()), -1, READ, it.date) }
        return events.filter { it.at.isAfter(now) }.minWithOrNull(compareBy({ it.at }, { it.kind }))
    }

    /** Arms one alarm for the next adhan, iqamah, reminder or block; each firing arms the following one. */
    fun schedule(ctx: Context) {
        val p = Prefs(ctx)
        val am = ctx.getSystemService(AlarmManager::class.java)
        val now = ZonedDateTime.now()
        val days = (-1L..1L).mapNotNull { p.day(now.toLocalDate().plusDays(it)) }
        val quranActive = p.quranLockEnabled && p.khatmPos in 0 until Khatm.TOTAL
        val next = nextEvent(
            days = days,
            now = now,
            preMin = p.preReminder,
            lockDelayMin = if (p.lockEnabled) p.lockDelay else 0,
            snoozeUntil = p.snoozeUntil,
            readAt = p.readAt,
            adhkarLock = p.adhkarLockEnabled,
            adhkarSnoozeUntil = if (p.adhkarLockEnabled) p.adhkarSnoozeUntil else 0L,
            iqamahEnabled = p.iqamahEnabled,
            iqamahOffsets = p.iqamahOffsets(),
            iqamahLead = p.iqamahLead,
            quranLock = quranActive,
            quranLockMode = p.quranLockMode,
            quranLockTime = p.quranLockTime,
            quranRandomSeed = if (quranActive) p.quranRandomSeed else 0L,
            quranSnoozeUntil = if (quranActive) p.quranSnoozeUntil else 0L,
        ) ?: return
        val pi = PendingIntent.getBroadcast(
            ctx, 0,
            Intent(ctx, AlarmReceiver::class.java)
                .putExtra("prayer", next.prayer).putExtra("kind", next.kind)
                .putExtra("at", next.at.toInstant().toEpochMilli())
                // The prayer's own day: a high-latitude Isha can fall after midnight.
                .putExtra("date", next.date.toString()),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
        )
        val at = next.at.toInstant().toEpochMilli()
        // An alarm clock is never deferred by Doze or battery savers, so the adhan starts on the minute.
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setAlarmClock(AlarmManager.AlarmClockInfo(at, openApp(ctx)), pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi) // may be a few minutes late without the exact-alarm grant
    }

    fun openApp(ctx: Context, tab: Int = 0) = PendingIntent.getActivity(
        ctx, tab, Intent(ctx, MainActivity::class.java).putExtra("tab", tab), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    private fun broadcast(ctx: Context, action: String, prayer: Int, date: LocalDate) = PendingIntent.getBroadcast(
        ctx, prayer + 100 * (if (action == AlarmReceiver.ACTION_MARK) 1 else 2),
        Intent(ctx, AlarmReceiver::class.java).setAction(action).putExtra("prayer", prayer).putExtra("date", date.toString()),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )

    /** Notification id per prayer; 0 isn't allowed for a foreground service. */
    fun id(prayer: Int) = prayer + 1
    fun iqamahId(prayer: Int) = 20 + prayer

    /** [loud]: the notification makes its own sound (reminders, or the adhan when the player couldn't start). */
    private fun channels(ctx: Context) {
        val nm = ctx.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannels(listOf(
            // Silent: AdhanService plays the adhan itself, so notification sound limits can't cut it short.
            NotificationChannel(CH_ADHAN, ctx.getString(R.string.ch_adhan), NotificationManager.IMPORTANCE_HIGH).apply { setSound(null, null) },
            NotificationChannel(CH_REMIND, ctx.getString(R.string.ch_reminders), NotificationManager.IMPORTANCE_HIGH),
            NotificationChannel(CH_STATUS, ctx.getString(R.string.ch_status), NotificationManager.IMPORTANCE_LOW).apply { setShowBadge(false) },
        ))
        // Older builds played the adhan through one notification channel per sound.
        nm.notificationChannels.filter { it.id.startsWith("adhan_v1_") }.forEach { nm.deleteNotificationChannel(it.id) }
    }

    /** [loud]: the notification makes its own sound (reminders, or the adhan when the player couldn't start). */
    fun notification(context: Context, prayer: Int, date: LocalDate, pre: Boolean, playing: Boolean = false, loud: Boolean = pre): Notification {
        val ctx = context.localized()
        channels(ctx)
        val name = ctx.prayerName(prayer)
        val p = Prefs(ctx)
        val b = NotificationCompat.Builder(ctx, if (loud) CH_REMIND else CH_ADHAN)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(if (pre) ctx.getString(R.string.n_pre_title, name, p.preReminder) else ctx.getString(R.string.n_time_title, name))
            .setContentText(if (pre) ctx.getString(R.string.n_pre_text, name) else ctx.getString(R.string.n_time_text))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(!playing)
            .setCategory(if (pre) NotificationCompat.CATEGORY_REMINDER else NotificationCompat.CATEGORY_ALARM)
        if (!pre) b.addAction(0, ctx.getString(R.string.i_prayed), broadcast(ctx, AlarmReceiver.ACTION_MARK, prayer, date))
        if (playing) {
            val stop = broadcast(ctx, AlarmReceiver.ACTION_STOP, prayer, date)
            b.addAction(0, ctx.getString(R.string.stop_adhan), stop).setOngoing(true)
        }
        return b.build()
    }

    /** Heads-up reminder [leadMin] minutes before Iqamah at the mosque. */
    fun iqamahNotification(context: Context, prayer: Int, date: LocalDate, iqamahAt: ZonedDateTime, leadMin: Int): Notification {
        val ctx = context.localized()
        channels(ctx)
        val name = ctx.prayerName(prayer)
        return NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(ctx.getString(R.string.n_iqamah_title, name, leadMin))
            .setContentText(ctx.getString(R.string.n_iqamah_text, ctx.hm(iqamahAt)))
            .setContentIntent(openApp(ctx))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .addAction(0, ctx.getString(R.string.i_prayed), broadcast(ctx, AlarmReceiver.ACTION_MARK, prayer, date))
            .build()
    }

    /** Ayahs left in today's khatm portion, or null when no khatm is running. */
    fun quranLeft(ctx: Context): Int? {
        val p = Prefs(ctx)
        if (p.khatmPos !in 0 until Khatm.TOTAL) return null
        return (Khatm.dailyGoal(p.khatmDays) - (LogDb.get(ctx).reading()[LocalDate.now()] ?: 0)).coerceAtLeast(0)
    }

    /** Daily nudge to read today's part of the khatm, or to start one; quiet once today's part is done. */
    fun remindQuran(context: Context) {
        val ctx = context.localized()
        val left = quranLeft(ctx)
        if (left == 0) return
        channels(ctx)
        val n = NotificationCompat.Builder(ctx, CH_REMIND)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(ctx.getString(R.string.n_read_title))
            .setContentText(if (left == null) ctx.getString(R.string.n_read_start) else ctx.resources.getQuantityString(R.plurals.n_read_text, left, left))
            .setContentIntent(openApp(ctx, tab = 1))
            .setAutoCancel(true)
            .setCategory(NotificationCompat.CATEGORY_REMINDER)
            .build()
        try { NotificationManagerCompat.from(ctx).notify(READ_ID, n) } catch (_: SecurityException) { /* notifications not granted */ }
    }

    private const val READ_ID = 50
    private const val STATUS_ID = 60

    /** The always-on notification: next prayer with a countdown, today's tally, streak and Quran. */
    fun status(context: Context) {
        val ctx = context.localized()
        val p = Prefs(ctx)
        val nm = NotificationManagerCompat.from(ctx)
        val now = ZonedDateTime.now()
        val next = p.next(now)
        if (!p.statusBar || next == null) { nm.cancel(STATUS_ID); return }
        channels(ctx)
        val log = LogDb.get(ctx).all()
        val todayDate = now.toLocalDate()
        val today = log[todayDate] ?: IntArray(5)
        val streak = Stats.streaks(log, todayDate).first
        val lines = listOfNotNull(
            ctx.getString(R.string.st_today, today.count(Stats::prayed)),
            if (streak > 0) ctx.resources.getQuantityString(R.plurals.streak_days, streak, streak) else null,
            quranLeft(ctx)?.let { if (it == 0) ctx.getString(R.string.st_quran_done) else ctx.resources.getQuantityString(R.plurals.n_read_text, it, it) },
        )
        val b = NotificationCompat.Builder(ctx, CH_STATUS)
            .setSmallIcon(R.drawable.ic_notify)
            .setContentTitle(ctx.getString(R.string.st_title, ctx.prayerName(next.first), ctx.hm(next.second)))
            .setContentText(lines.joinToString(" · "))
            .setWhen(next.second.toInstant().toEpochMilli()).setShowWhen(true).setUsesChronometer(true).setChronometerCountDown(true)
            .setContentIntent(openApp(ctx))
            .setOngoing(true).setSilent(true).setOnlyAlertOnce(true)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setPriority(NotificationCompat.PRIORITY_LOW)
        // The most recently started prayer that isn't logged yet keeps its one-tap "I prayed" until the next prayer.
        val todayDay = p.day(todayDate)
        val yestDay = p.day(todayDate.minusDays(1))
        val active = todayDay?.let { Lock.activePrayer(it, yestDay, now) }
        if (active != null && (log[active.second]?.get(active.first) ?: St.NONE) == St.NONE) {
            b.addAction(0, ctx.getString(R.string.i_prayed_name, ctx.prayerName(active.first)), broadcast(ctx, AlarmReceiver.ACTION_MARK, active.first, active.second))
        }
        try { nm.notify(STATUS_ID, b.build()) } catch (_: SecurityException) { /* notifications not granted */ }
    }

    fun soundUri(ctx: Context, sound: String): Uri =
        if (sound == "default") Settings.System.DEFAULT_NOTIFICATION_URI else Uri.parse("android.resource://${ctx.packageName}/raw/$sound")

    private const val CH_ADHAN = "adhan"
    private const val CH_REMIND = "reminders"
    private const val CH_STATUS = "status"
}

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        val wl = runCatching {
            ctx.getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "salah:alarm_handoff")
                .apply { acquire(10_000L) }
        }.getOrNull()
        try {
            val p = Prefs(ctx)
            val prayer = intent.getIntExtra("prayer", -1)
            val date = intent.getStringExtra("date")?.let(LocalDate::parse) ?: LocalDate.now()
            when (intent.action) {
                ACTION_STOP -> { ctx.stopService(Intent(ctx, AdhanService::class.java)); return }
                ACTION_MARK -> {
                    LogDb.get(ctx).set(date, prayer, St.ON_TIME)
                    ctx.stopService(Intent(ctx, AdhanService::class.java))
                    NotificationManagerCompat.from(ctx).cancel(Alarms.id(prayer))
                    NotificationManagerCompat.from(ctx).cancel(Alarms.iqamahId(prayer))
                    PrayerWidget.update(ctx)
                    LockService.watch()
                    return
                }
            }
            Alarms.schedule(ctx)
            PrayerWidget.update(ctx)
            val kind = intent.getIntExtra("kind", Alarms.ADHAN)
            val at = intent.getLongExtra("at", 0)
            when {
                kind == Alarms.READ -> Alarms.remindQuran(ctx)
                kind == Alarms.IQAMAH && prayer in PRAYERS.indices -> alertIqamah(ctx, p, prayer, date, at)
                prayer in PRAYERS.indices && kind != Alarms.LOCK -> alert(ctx, p, prayer, kind == Alarms.PRE, date, at)
            }
            LockService.watch() // puts the block up if a prayer, adhkar or quran session is due
        } finally {
            wl?.takeIf { it.isHeld }?.release()
        }
    }

    private fun alert(ctx: Context, p: Prefs, prayer: Int, pre: Boolean, date: LocalDate, at: Long) {
        if (!pre && p.period) { LogDb.get(ctx).setIfEmpty(date, prayer, St.EXCUSED); return }
        // Skip stale alarms (e.g. delivered long after boot) instead of sounding an adhan at the wrong time.
        if (p.period || !p.notify(prayer) || System.currentTimeMillis() - at > 15 * 60_000) return
        if (pre && LogDb.get(ctx).day(date)[prayer] != St.NONE) return
        var loud = pre
        if (!pre && p.sound != "silent") try {
            ContextCompat.startForegroundService(ctx, Intent(ctx, AdhanService::class.java).putExtra("prayer", prayer).putExtra("date", date.toString()))
            return
        } catch (_: IllegalStateException) { loud = true } // background start refused (no exact-alarm grant): at least beep
        try { NotificationManagerCompat.from(ctx).notify(Alarms.id(prayer), Alarms.notification(ctx, prayer, date, pre, loud = loud)) } catch (_: SecurityException) { /* notifications not granted */ }
    }

    private fun alertIqamah(ctx: Context, p: Prefs, prayer: Int, date: LocalDate, at: Long) {
        if (!p.iqamahEnabled || p.iqamahLead <= 0 || p.period || !p.notify(prayer)) return
        if (System.currentTimeMillis() - at > 15 * 60_000) return
        if (LogDb.get(ctx).day(date)[prayer] != St.NONE) return
        val iqamahAt = p.day(date)?.iqamahTime(prayer, p.iqamahOffset(prayer)) ?: return
        try {
            NotificationManagerCompat.from(ctx).notify(
                Alarms.iqamahId(prayer),
                Alarms.iqamahNotification(ctx, prayer, date, iqamahAt, p.iqamahLead),
            )
        } catch (_: SecurityException) { /* notifications not granted */ }
    }

    companion object {
        const val ACTION_MARK = "com.jckfr.salah.MARK"
        const val ACTION_STOP = "com.jckfr.salah.STOP"
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Alarms.schedule(ctx)
        PrayerWidget.update(ctx)
    }
}

/**
 * Plays the whole adhan on the alarm stream at full volume.
 * Screen timeouts, stray system volume broadcasts, and incoming notifications never cut it short;
 * stop via hardware volume keys, the notification Stop button, or marking the prayer prayed.
 */
class AdhanService : Service() {
    private var player: MediaPlayer? = null
    private var session: MediaSession? = null
    private var focus: AudioFocusRequest? = null
    private var oldVolume = -1
    private var cpuLock: PowerManager.WakeLock? = null
    private var pausedForCall = false
    private var prayer = 0
    private var date = LocalDate.now()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        prayer = intent?.getIntExtra("prayer", 0)?.coerceIn(PRAYERS.indices) ?: 0
        date = intent?.getStringExtra("date")?.let(LocalDate::parse) ?: LocalDate.now()
        val n = Alarms.notification(this, prayer, date, pre = false, playing = true)
        if (Build.VERSION.SDK_INT >= 29) startForeground(Alarms.id(prayer), n, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        else startForeground(Alarms.id(prayer), n)

        if (cpuLock == null) {
            cpuLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "salah:adhan_cpu")
                .apply { acquire(10 * 60_000L) }
        }

        val am = getSystemService(AudioManager::class.java)
        val attrs = AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_ALARM)
            .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
            .build()
        if (oldVolume < 0) {
            oldVolume = am.getStreamVolume(AudioManager.STREAM_ALARM)
            runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, am.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0) }
        }
        if (focus == null) {
            focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE)
                .setAudioAttributes(attrs)
                .setOnAudioFocusChangeListener { change ->
                    // Notifications or other apps requesting audio focus must never stop the adhan.
                    // Only pause when an actual phone call rings or connects, then resume after it ends.
                    when (change) {
                        AudioManager.AUDIOFOCUS_LOSS, AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                            if (Lock.inCall(this@AdhanService)) {
                                pausedForCall = true
                                runCatching { if (player?.isPlaying == true) player?.pause() }
                            }
                        }
                        AudioManager.AUDIOFOCUS_GAIN -> {
                            if (pausedForCall) {
                                pausedForCall = false
                                runCatching { player?.start() }
                            }
                        }
                    }
                }
                .build()
                .also(am::requestAudioFocus)
        }

        pausedForCall = false
        player?.release()
        player = runCatching {
            MediaPlayer().apply {
                setAudioAttributes(attrs)
                setWakeMode(this@AdhanService, PowerManager.PARTIAL_WAKE_LOCK) // CPU never sleeps mid-adhan
                setVolume(1f, 1f)
                setDataSource(this@AdhanService, Alarms.soundUri(this@AdhanService, Prefs(this@AdhanService).sound))
                setOnCompletionListener { stopSelf() }
                setOnErrorListener { _, _, _ -> stopSelf(); true }
                prepare()
                start()
            }
        }.getOrElse { stopSelf(); return START_NOT_STICKY }

        if (session == null) {
            session = MediaSession(this, "adhan").apply {
                // Hardware volume keys come straight here without listening to noisy system VOLUME_CHANGED broadcasts.
                setPlaybackToRemote(object : VolumeProvider(VOLUME_CONTROL_RELATIVE, 1, 0) {
                    override fun onAdjustVolume(direction: Int) {
                        if (direction != 0) stopSelf()
                    }
                })
                setPlaybackState(PlaybackState.Builder().setState(PlaybackState.STATE_PLAYING, 0, 1f).build())
                isActive = true
            }
        }
        playing = true
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        playing = false
        player?.release()
        cpuLock?.takeIf { it.isHeld }?.release()
        session?.release()
        val am = getSystemService(AudioManager::class.java)
        focus?.let(am::abandonAudioFocusRequest)
        if (oldVolume >= 0) runCatching { am.setStreamVolume(AudioManager.STREAM_ALARM, oldVolume, 0) }
        stopForeground(STOP_FOREGROUND_REMOVE)
        // Keep the reminder, minus the stop button, until the prayer is logged.
        if (LogDb.get(this).day(date)[prayer] == St.NONE) try {
            NotificationManagerCompat.from(this).notify(Alarms.id(prayer), Alarms.notification(this, prayer, date, pre = false))
        } catch (_: SecurityException) { /* notifications not granted */ }
        super.onDestroy()
    }

    companion object {
        @Volatile var playing = false
    }
}
