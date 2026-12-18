package com.jckfr.salah

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.PixelFormat
import android.media.AudioManager
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.telecom.TelecomManager
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZonedDateTime

/** Amiri Quran (OFL-1.1), drawn for the Uthmani Quran text from Tanzil. */
val QuranFont = FontFamily(Font(R.font.amiri_quran))

sealed interface LockTarget {
    data class Prayer(val index: Int, val date: LocalDate) : LockTarget
    data class Adhkar(val period: Int, val date: LocalDate) : LockTarget
    data class Quran(val date: LocalDate) : LockTarget
}

object Lock {
    /** Most recently started prayer at [now], persisting Fajr past sunrise and yesterday's Isha past midnight until Fajr. */
    fun activePrayer(day: DayTimes, yesterday: DayTimes?, now: ZonedDateTime): Pair<Int, LocalDate>? {
        val i = day.lastStarted(now)
        if (i >= 0) return i to day.date
        if (yesterday != null && !yesterday.prayers[4].isAfter(now)) return 4 to yesterday.date
        return null
    }

    /** True if the active prayer ([date], [prayer]) is currently snoozed; snoozing a previous prayer never suppresses the next one. */
    fun isPrayerSnoozed(nowMs: Long, snoozeUntil: Long, snoozeKey: String, date: LocalDate, prayer: Int): Boolean =
        nowMs < snoozeUntil && (snoozeKey.isEmpty() || snoozeKey == "$date:$prayer")

    /** The prayer, adhkar, or Quran Khatm session that should block the phone right now, or null. */
    fun activeTarget(ctx: Context): LockTarget? {
        val p = Prefs(ctx)
        if (!p.anyLockEnabled) return null
        val now = ZonedDateTime.now()
        val today = now.toLocalDate()
        val day = p.day(today) ?: return null
        val yesterday = p.day(today.minusDays(1))
        val nowMs = now.toInstant().toEpochMilli()
        val db = LogDb.get(ctx)
        val logged = if (p.lockEnabled && !p.period) db.day(day.date) else IntArray(5)
        val yesterdayLogged = if (p.lockEnabled && !p.period && yesterday != null) db.day(yesterday.date) else IntArray(5)
        val adhkarPeriod = if (p.adhkarLockEnabled && nowMs >= p.adhkarSnoozeUntil) Adhkar.activePeriod(day, now) else -1
        val khatmActive = p.khatmPos in 0 until Khatm.TOTAL
        val quranDoneToday = if (p.quranLockEnabled && khatmActive) {
            p.quranDismissedDate == today.toString() ||
                (db.reading()[today] ?: 0) >= Khatm.dailyGoal(p.khatmDays)
        } else false
        val quranTrigger = if (p.quranLockEnabled && khatmActive) {
            Khatm.blockTriggerTime(day, p.quranLockMode, p.quranLockTime, p.quranRandomSeed)
        } else null

        return activeTarget(
            day = day,
            yesterday = yesterday,
            now = now,
            logged = logged,
            yesterdayLogged = yesterdayLogged,
            lockEnabled = p.lockEnabled,
            period = p.period,
            lockDelay = p.lockDelay,
            snoozeUntil = p.snoozeUntil,
            snoozeKey = p.snoozeKey,
            adhkarLockEnabled = p.adhkarLockEnabled,
            adhkarSnoozed = nowMs < p.adhkarSnoozeUntil,
            morningDone = adhkarPeriod == AdhkarPeriod.MORNING && db.adhkarDone(day.date, AdhkarPeriod.MORNING),
            eveningDone = adhkarPeriod == AdhkarPeriod.EVENING && db.adhkarDone(day.date, AdhkarPeriod.EVENING),
            quranLockEnabled = p.quranLockEnabled,
            khatmActive = khatmActive,
            quranSnoozed = nowMs < p.quranSnoozeUntil,
            quranDoneToday = quranDoneToday,
            quranTrigger = quranTrigger,
        )
    }

    /**
     * Pure block target rule:
     * 1. Prayer takes priority when enabled and not excused; persists all the way until the next prayer starts.
     * 2. While prayer lock is active and the current prayer is unlogged, hold off on Adhkar & Quran (even during delay or snooze).
     * 3. Adhkar activates when enabled, not snoozed, inside Morning/Evening window, and today's session isn't done.
     * 4. Quran Khatm activates when enabled, a Khatm is running, not snoozed, today's portion isn't done, and trigger time has passed.
     */
    fun activeTarget(
        day: DayTimes,
        yesterday: DayTimes? = null,
        now: ZonedDateTime,
        logged: IntArray,
        yesterdayLogged: IntArray = IntArray(5),
        lockEnabled: Boolean,
        period: Boolean,
        lockDelay: Int,
        snoozeUntil: Long = 0L,
        snoozeKey: String = "",
        adhkarLockEnabled: Boolean,
        adhkarSnoozed: Boolean,
        morningDone: Boolean,
        eveningDone: Boolean,
        quranLockEnabled: Boolean = false,
        khatmActive: Boolean = false,
        quranSnoozed: Boolean = false,
        quranDoneToday: Boolean = false,
        quranTrigger: ZonedDateTime? = null,
    ): LockTarget? {
        if (lockEnabled && !period) {
            val active = activePrayer(day, yesterday, now)
            if (active != null) {
                val (idx, pDate) = active
                val pLogged = if (pDate == day.date) logged else yesterdayLogged
                val pStart = if (pDate == day.date) day.prayers[idx] else yesterday!!.prayers[idx]
                if (pLogged[idx] == St.NONE) {
                    val nowMs = now.toInstant().toEpochMilli()
                    val snoozed = isPrayerSnoozed(nowMs, snoozeUntil, snoozeKey, pDate, idx)
                    if (!snoozed && !now.isBefore(pStart.plusMinutes(lockDelay.toLong()))) {
                        return LockTarget.Prayer(idx, pDate)
                    }
                    return null // hold off Adhkar & Quran while this prayer is still unlogged
                }
            }
        }
        if (adhkarLockEnabled && !adhkarSnoozed) {
            val p = Adhkar.activePeriod(day, now)
            val done = when (p) {
                AdhkarPeriod.MORNING -> morningDone
                AdhkarPeriod.EVENING -> eveningDone
                else -> true
            }
            if (p >= 0 && !done) return LockTarget.Adhkar(p, day.date)
        }
        if (quranLockEnabled && khatmActive && !quranSnoozed && !quranDoneToday && quranTrigger != null && !now.isBefore(quranTrigger)) {
            return LockTarget.Quran(day.date)
        }
        return null
    }

    /** Pure lock rule for a single day: most recently started prayer (persisting Fajr past sunrise until Dhuhr), once [delayMin] has passed, if unlogged; else -1. */
    fun activeIndex(day: DayTimes, now: ZonedDateTime, logged: IntArray, delayMin: Int): Int {
        val i = day.lastStarted(now)
        if (i < 0 || now.isBefore(day.prayers[i].plusMinutes(delayMin.toLong()))) return -1
        return if (logged[i] == St.NONE) i else -1
    }

    /** Running, not just switched on: after a force-stop Android leaves it enabled but unbound until toggled again. */
    fun serviceOn(ctx: Context): Boolean =
        ctx.getSystemService(AccessibilityManager::class.java)
            .getEnabledAccessibilityServiceList(AccessibilityServiceInfo.FEEDBACK_ALL_MASK)
            .any { it.resolveInfo.serviceInfo.packageName == ctx.packageName }

    /** Straight to this service's own switch where Android allows it, else the accessibility list. */
    fun openSettings(ctx: Context) {
        val detail = Intent("android.settings.ACCESSIBILITY_DETAILS_SETTINGS")
            .putExtra(Intent.EXTRA_COMPONENT_NAME, android.content.ComponentName(ctx, LockService::class.java).flattenToString())
        try { ctx.startActivity(detail) } catch (_: Exception) { ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }
    }

    /** Never cover a call, ringing included: some phones ring from a package that isn't the default dialer. */
    fun inCall(ctx: Context): Boolean {
        val mode = ctx.getSystemService(AudioManager::class.java).mode
        return mode == AudioManager.MODE_RINGTONE || mode == AudioManager.MODE_IN_CALL || mode == AudioManager.MODE_IN_COMMUNICATION
    }
}

/**
 * Draws the block as an accessibility overlay: a window above every app, the launcher and recents, so Home, Back and
 * app switching can't leave it. It only goes when the prayer/adhkar/khatm is logged, snoozed or replaced by the next prayer,
 * and steps aside for calls, the phone's own lock screen and the dialer. Which app is in front is the only thing read.
 */
class LockService : AccessibilityService() {
    private val handler = Handler(Looper.getMainLooper())
    /** The app underneath; the shade, keyboards, system dialogs and Salah's own windows float over it and don't count. */
    private var app: String? = null
    private var watching = false
    private var overlay: View? = null
    private var owner: OverlayOwner? = null
    private var shown: LockTarget? = null
    private var unlockRegistered = false

    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            // Waking up or unlocking the phone straight to the home screen immediately re-evaluates any due block.
            handler.post { refresh(); start() }
        }
    }

    private val tick = object : Runnable {
        override fun run() {
            if (refresh() == null) { watching = false; return }
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onServiceConnected() {
        instance = this
        if (!unlockRegistered) {
            ContextCompat.registerReceiver(
                this,
                unlockReceiver,
                IntentFilter().apply {
                    addAction(Intent.ACTION_USER_PRESENT)
                    addAction(Intent.ACTION_SCREEN_ON)
                },
                ContextCompat.RECEIVER_NOT_EXPORTED,
            )
            unlockRegistered = true
        }
        start()
    }

    override fun onDestroy() {
        instance = null
        if (unlockRegistered) {
            runCatching { unregisterReceiver(unlockReceiver) }
            unlockRegistered = false
        }
        handler.removeCallbacks(tick)
        hide()
        super.onDestroy()
    }

    private fun start() { if (!watching) { watching = true; handler.post(tick) } }

    override fun onAccessibilityEvent(e: AccessibilityEvent) {
        if (e.eventType != AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED) return
        val pkg = e.packageName?.toString() ?: return
        if (pkg in OVERLAYS || pkg == packageName || pkg == keyboard()) return
        app = pkg
        if (refresh() != null) start() // catches a due prayer, adhkar or quran window even if its alarm came late or not at all
    }

    /** Shows or hides the block to match the rules; returns the active lock target, or null. */
    private fun refresh(): LockTarget? {
        val target = Lock.activeTarget(this)
        val stepAside = Lock.inCall(this) || getSystemService(KeyguardManager::class.java).isKeyguardLocked || app?.let(::allowed) == true
        if (target != shown || stepAside) hide()
        if (target != null && !stepAside && overlay == null) add(target)
        return target
    }

    private fun add(target: LockTarget) {
        val ctx = localized()
        val root = object : FrameLayout(ctx) {
            override fun dispatchKeyEvent(e: KeyEvent): Boolean = when (e.keyCode) {
                KeyEvent.KEYCODE_BACK -> true // the block stays until they choose
                KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_VOLUME_DOWN -> if (AdhanService.playing) { stopAdhan(); true } else super.dispatchKeyEvent(e)
                else -> super.dispatchKeyEvent(e)
            }
        }
        val o = OverlayOwner().also { owner = it }
        root.setViewTreeLifecycleOwner(o)
        root.setViewTreeSavedStateRegistryOwner(o)
        val onEmergency: () -> Unit = {
            startActivity(Intent(Intent.ACTION_DIAL).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            // A dialer brought back from the background sends no event, so note it here; leaving it brings the block back.
            app = getSystemService(TelecomManager::class.java)?.defaultDialerPackage
            handler.post(::refresh)
        }
        root.addView(ComposeView(ctx).apply {
            setContent {
                // Posted: the window can't be removed in the middle of its own click.
                when (target) {
                    is LockTarget.Prayer -> LockScreen(
                        prayer = target.index,
                        prayerDate = target.date,
                        onPrayed = { stopAdhan(); handler.post(::refresh) },
                        onLater = { handler.post(::refresh) },
                        onEmergency = onEmergency,
                    )
                    is LockTarget.Adhkar -> AdhkarLockScreen(
                        period = target.period,
                        onDone = { handler.post(::refresh) },
                        onLater = { handler.post(::refresh) },
                        onEmergency = onEmergency,
                    )
                    is LockTarget.Quran -> QuranLockScreen(
                        today = target.date,
                        onDone = { handler.post(::refresh) },
                        onLater = { handler.post(::refresh) },
                        onEmergency = onEmergency,
                    )
                }
            }
        })
        val lp = WindowManager.LayoutParams(
            WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.OPAQUE,
        )
        getSystemService(WindowManager::class.java).addView(root, lp)
        overlay = root; shown = target
    }

    private fun hide() {
        overlay?.let { runCatching { getSystemService(WindowManager::class.java).removeView(it) } }
        owner?.destroy()
        overlay = null; owner = null; shown = null
    }

    private fun stopAdhan() = stopService(Intent(this, AdhanService::class.java))

    private fun keyboard() = Settings.Secure.getString(contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD)?.substringBefore('/')

    private fun allowed(pkg: String) = pkg in ALLOWED || pkg == getSystemService(TelecomManager::class.java)?.defaultDialerPackage

    override fun onInterrupt() = Unit

    companion object {
        private const val TICK_MS = 1500L
        private var instance: LockService? = null
        /** Called on the main thread whenever a block may be due. */
        fun watch() { instance?.run { refresh(); start() } }

        private val OVERLAYS = setOf("android", "com.android.systemui")
        private val ALLOWED = setOf(
            "com.android.phone", "com.android.server.telecom", "com.android.emergency",
            "com.android.permissioncontroller", "com.google.android.permissioncontroller",
        )
    }
}

/** What Compose needs to run in a window that has no activity. */
private class OverlayOwner : SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val saved = SavedStateRegistryController.create(this)
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry: SavedStateRegistry get() = saved.savedStateRegistry
    init { saved.performRestore(null); registry.currentState = Lifecycle.State.RESUMED }
    fun destroy() { registry.currentState = Lifecycle.State.DESTROYED }
}

// The block screen is the icon itself: its deep green field and cream type, the same in light and dark mode.
private val LockColors = darkColorScheme(
    background = Color(0xFF0F3D33), surface = Color(0xFF0F3D33), onSurface = Color(0xFFF2ECE0), onSurfaceVariant = Color(0xFFB9CDC5),
    surfaceContainerHighest = Color(0xFF15493D), outline = Color(0xFF7FA397), outlineVariant = Color(0xFF2B5D51),
    primary = Color(0xFFF2ECE0), onPrimary = Color(0xFF0F3D33), secondaryContainer = Color(0xFF235A4D), onSecondaryContainer = Color(0xFFF2ECE0),
)

@Composable
private fun LockScreen(prayer: Int, prayerDate: LocalDate, onPrayed: () -> Unit, onLater: () -> Unit, onEmergency: () -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    val dua = remember { LockContent.duas(ctx).random() }
    val quiz = remember { LockContent.quiz(ctx).random() }
    val time = remember(prayer, prayerDate) { p.day(prayerDate)?.prayers?.get(prayer)?.let(ctx::hm).orEmpty() }
    var showQuiz by remember { mutableStateOf(false) }
    var picked by remember { mutableStateOf<Int?>(null) }

    MaterialTheme(colorScheme = LockColors) { Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp)) {
            Column(
                Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 48.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(NowGold, RoundedCornerShape(4.dp)))
                    Text("${prayerName(prayer)} · $time", Modifier.padding(start = 8.dp), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Text(stringResource(R.string.lock_title, prayerName(prayer)), style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Medium)
                Text(stringResource(R.string.lock_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Row(Modifier.padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(selected = !showQuiz, onClick = { showQuiz = false }, label = { Text(stringResource(R.string.dua)) })
                    FilterChip(selected = showQuiz, onClick = { showQuiz = true }, label = { Text(stringResource(R.string.quiz)) })
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        if (!showQuiz) {
                            Text(dua.arabic, Modifier.fillMaxWidth(), fontFamily = QuranFont, fontSize = 24.sp, lineHeight = 44.sp,
                                style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl))
                            if (!ctx.isArabic() && dua.translit.isNotBlank()) Text(dua.translit, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                            if (dua.meaning.isNotBlank()) Text(dua.meaning, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(dua.source, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.outline)
                        } else {
                            Text(quiz.question, style = MaterialTheme.typography.titleMedium)
                            quiz.options.forEachIndexed { i, o ->
                                val mark = when { picked == null -> ""; i == quiz.answer -> "  ✓"; i == picked -> "  ✗"; else -> "" }
                                val pick = { if (picked == null) picked = i }
                                if (picked != null && i == quiz.answer) Button(onClick = pick, Modifier.fillMaxWidth()) { Text(o + mark) }
                                else OutlinedButton(onClick = pick, Modifier.fillMaxWidth()) { Text(o + mark) }
                            }
                            picked?.let { Text(if (it == quiz.answer) stringResource(R.string.quiz_right) else stringResource(R.string.quiz_wrong, quiz.options[quiz.answer])) }
                        }
                    }
                }
            }
            Column(Modifier.padding(bottom = 24.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = {
                    LogDb.get(ctx).set(prayerDate, prayer, St.ON_TIME)
                    androidx.core.app.NotificationManagerCompat.from(ctx).cancel(Alarms.id(prayer))
                    androidx.core.app.NotificationManagerCompat.from(ctx).cancel(Alarms.iqamahId(prayer))
                    PrayerWidget.update(ctx)
                    onPrayed()
                }, Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.i_prayed_wallahi), style = MaterialTheme.typography.titleMedium) }
                TextButton(onClick = {
                    p.snoozeUntil = System.currentTimeMillis() + p.snoozeMin * 60_000L
                    p.snoozeKey = "$prayerDate:$prayer"
                    Alarms.schedule(ctx) // comes back when the snooze ends, even if they never switch apps
                    onLater() // the adhan plays on
                }, Modifier.fillMaxWidth().height(48.dp)) { Text(stringResource(R.string.remind_in, p.snoozeMin)) }
                TextButton(onClick = onEmergency, Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.block_emergency), color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    } }
}

@Composable
private fun AdhkarLockScreen(period: Int, onDone: () -> Unit, onLater: () -> Unit, onEmergency: () -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    val today = remember { LocalDate.now() }
    val ar = ctx.isArabic()
    val items = remember(period, ar) { Adhkar.load(ctx, period) }
    var counts by remember(period, today) { mutableStateOf(Adhkar.counts(ctx, today, period)) }
    val doneItems = Adhkar.completedItems(items, counts)
    val progress = if (items.isEmpty()) 0f else doneItems.toFloat() / items.size
    val titleRes = if (period == AdhkarPeriod.MORNING) R.string.adhkar_lock_title_morning else R.string.adhkar_lock_title_evening

    MaterialTheme(colorScheme = LockColors) { Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(NowGold, RoundedCornerShape(4.dp)))
                    Text(
                        stringResource(R.string.adhkar_duration_badge),
                        Modifier.padding(start = 8.dp).weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.adhkar_progress, doneItems, items.size),
                        style = MaterialTheme.typography.labelLarge.merge(Tabular),
                        color = NowGold,
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = NowGold,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }

            AdhkarList(
                items = items,
                counts = counts,
                onTap = { dhikr ->
                    val next = Adhkar.tap(ctx, today, period, items, dhikr.id)
                    counts = next
                    if (Adhkar.allComplete(items, next)) onDone()
                },
                onResetItem = { dhikr ->
                    counts = Adhkar.resetItem(ctx, today, period, dhikr.id)
                },
                modifier = Modifier.weight(1f).fillMaxWidth(),
                header = {
                    Column(
                        Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Text(
                            stringResource(titleRes),
                            style = MaterialTheme.typography.headlineMedium,
                            fontWeight = FontWeight.Medium,
                        )
                        Text(
                            stringResource(R.string.adhkar_lock_body),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
            )

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Button(
                    onClick = {
                        counts = Adhkar.markAllDone(ctx, today, period, items)
                        onDone()
                    },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.adhkar_already_said),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                TextButton(
                    onClick = {
                        p.adhkarSnoozeUntil = System.currentTimeMillis() + p.snoozeMin * 60_000L
                        Alarms.schedule(ctx)
                        onLater()
                    },
                    Modifier.fillMaxWidth().heightIn(min = 44.dp),
                ) {
                    Text(stringResource(R.string.remind_in, p.snoozeMin), textAlign = TextAlign.Center)
                }
                TextButton(
                    onClick = onEmergency,
                    Modifier.fillMaxWidth().heightIn(min = 44.dp),
                ) {
                    Text(
                        stringResource(R.string.block_emergency),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    } }
}

@Composable
private fun QuranLockScreen(today: LocalDate, onDone: () -> Unit, onLater: () -> Unit, onEmergency: () -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    val ar = ctx.isArabic()
    val goal = remember { Khatm.dailyGoal(p.khatmDays) }
    val chapters by produceState(emptyList<Chapter>()) { value = withContext(Dispatchers.IO) { Quran.chapters(ctx) } }
    val verses = remember(chapters) { chapters.map { it.verses } }
    val initial = remember(verses) { if (verses.isEmpty()) 1 to 1 else Khatm.locate(p.khatmPos.coerceAtLeast(0), verses) }
    var curSurah by remember(verses) { mutableIntStateOf(initial.first) }
    var startAyah by remember(verses) { mutableIntStateOf(initial.second) }
    var readToday by remember { mutableIntStateOf(LogDb.get(ctx).reading()[today] ?: 0) }
    val progress = (readToday.toFloat() / goal.coerceAtLeast(1)).coerceIn(0f, 1f)

    fun syncProgress() {
        val nowRead = LogDb.get(ctx).reading()[today] ?: 0
        readToday = nowRead
        if (nowRead >= goal || p.khatmPos >= Khatm.TOTAL) {
            PrayerWidget.update(ctx)
            onDone()
        }
    }

    MaterialTheme(colorScheme = LockColors) { Surface(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().systemBarsPadding()) {
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).background(NowGold, RoundedCornerShape(4.dp)))
                    Text(
                        stringResource(R.string.quran_lock_badge),
                        Modifier.padding(start = 8.dp).weight(1f),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        stringResource(R.string.of_n, readToday.coerceAtMost(goal), goal),
                        style = MaterialTheme.typography.labelLarge.merge(Tabular),
                        color = NowGold,
                    )
                }
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth().height(5.dp),
                    color = NowGold,
                    trackColor = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.18f),
                    strokeCap = StrokeCap.Round,
                    gapSize = 0.dp,
                    drawStopIndicator = {},
                )
            }

            if (chapters.isEmpty()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                val chapter = chapters[(curSurah - 1).coerceIn(chapters.indices)]
                key(chapter.id) {
                    val ayahs by produceState<List<Ayah>?>(null, chapter.id) { value = withContext(Dispatchers.IO) { Quran.ayahs(ctx, chapter.id) } }
                    val list = rememberLazyListState()
                    LaunchedEffect(ayahs) { if (ayahs != null && startAyah > 1) list.scrollToItem(startAyah) }
                    LaunchedEffect(ayahs) {
                        if (ayahs != null) snapshotFlow { list.firstVisibleItemIndex }.collect { idx ->
                            if (idx > 0) {
                                Khatm.markRead(ctx, p, Khatm.index(chapter.id, idx.coerceAtLeast(1), verses))
                                syncProgress()
                            }
                        }
                    }
                    val items = ayahs
                    if (items == null) {
                        Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
                    } else {
                        LazyColumn(Modifier.weight(1f).fillMaxWidth(), state = list) {
                            item {
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp),
                                ) {
                                    Text(
                                        stringResource(R.string.quran_lock_title),
                                        style = MaterialTheme.typography.headlineMedium,
                                        fontWeight = FontWeight.Medium,
                                    )
                                    Text(
                                        stringResource(R.string.quran_lock_body),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    )
                                    Column(
                                        Modifier.fillMaxWidth().padding(top = 12.dp),
                                        horizontalAlignment = Alignment.CenterHorizontally,
                                    ) {
                                        Text(chapter.arabic, fontSize = 30.sp, fontFamily = QuranFont)
                                        if (!ar) Text(chapter.name, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                        if (chapter.bismillah) Text(BISMILLAH, fontFamily = QuranFont, fontSize = 22.sp, modifier = Modifier.padding(top = 8.dp))
                                    }
                                }
                            }
                            items(items, key = { it.n }) { a ->
                                Column(
                                    Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
                                    verticalArrangement = Arrangement.spacedBy(10.dp),
                                ) {
                                    Text("${chapter.id}:${a.n}", style = MaterialTheme.typography.labelMedium.merge(Tabular), color = NowGold)
                                    Text(
                                        a.arabic,
                                        Modifier.fillMaxWidth(),
                                        fontFamily = QuranFont,
                                        fontSize = 24.sp,
                                        lineHeight = 48.sp,
                                        style = MaterialTheme.typography.bodyLarge.copy(textDirection = TextDirection.Rtl, textAlign = TextAlign.Start),
                                    )
                                    if (!ar) Text(a.translation, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                                HorizontalDivider(Modifier.padding(horizontal = 20.dp), color = MaterialTheme.colorScheme.outlineVariant)
                            }
                            item {
                                val last = chapter.id == chapters.size
                                Box(Modifier.fillMaxWidth().padding(20.dp), contentAlignment = Alignment.Center) {
                                    Button(
                                        onClick = {
                                            Khatm.markRead(ctx, p, Khatm.index(chapter.id, chapter.verses, verses) + 1)
                                            syncProgress()
                                            if (!last) { curSurah = chapter.id + 1; startAyah = 1 }
                                        },
                                        Modifier.fillMaxWidth().height(48.dp),
                                    ) {
                                        Text(if (last) stringResource(R.string.khatm_finish) else stringResource(R.string.next_surah, if (ar) chapters[chapter.id].arabic else chapters[chapter.id].name))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            Column(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(2.dp),
            ) {
                Button(
                    onClick = {
                        p.quranDismissedDate = today.toString()
                        onDone()
                    },
                    Modifier.fillMaxWidth().heightIn(min = 48.dp),
                ) {
                    Text(
                        stringResource(R.string.quran_already_read),
                        style = MaterialTheme.typography.titleMedium,
                        textAlign = TextAlign.Center,
                    )
                }
                TextButton(
                    onClick = {
                        p.quranSnoozeUntil = System.currentTimeMillis() + p.snoozeMin * 60_000L
                        Alarms.schedule(ctx)
                        onLater()
                    },
                    Modifier.fillMaxWidth().heightIn(min = 44.dp),
                ) {
                    Text(stringResource(R.string.remind_in, p.snoozeMin), textAlign = TextAlign.Center)
                }
                TextButton(
                    onClick = onEmergency,
                    Modifier.fillMaxWidth().heightIn(min = 44.dp),
                ) {
                    Text(
                        stringResource(R.string.block_emergency),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
            }
        }
    } }
}
