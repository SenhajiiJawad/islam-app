package com.jckfr.salah

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Spa
import androidx.compose.material.icons.filled.WatchLater
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.Explore
import androidx.compose.material.icons.outlined.Insights
import androidx.compose.material.icons.outlined.LocalFireDepartment
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Today
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import java.time.Duration
import java.time.LocalDate
import java.time.ZonedDateTime
import java.time.chrono.HijrahDate
import java.time.format.DateTimeFormatter
import java.util.Locale

class MainActivity : ComponentActivity() {
    private val version = mutableIntStateOf(0)

    override fun attachBaseContext(base: Context) = super.attachBaseContext(base.localized())

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val tab = intent.getIntExtra("tab", 0)
        setContent { App(version.intValue, tab) { version.intValue++ } }
    }

    // Times move on and notification actions write to the log while we're away.
    override fun onResume() {
        super.onResume()
        version.intValue++
    }
}

@Composable
fun SalahTheme(theme: String, content: @Composable () -> Unit) {
    val dark = when (theme) { "light" -> false; "dark" -> true; else -> isSystemInDarkTheme() }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = AppType) {
        Surface(Modifier.fillMaxSize(), content = content)
    }
}

// Limestone neutrals with the icon's mosque green as the one accent; fixed so the app looks the same on every wallpaper.
private val LightColors = lightColorScheme(
    primary = Color(0xFF0F6B57), onPrimary = Color.White, primaryContainer = Color(0xFFDCEBE4), onPrimaryContainer = Color(0xFF0B3D32),
    secondary = Color(0xFF4D6359), secondaryContainer = Color(0xFFE4EDE8), onSecondaryContainer = Color(0xFF0B3D32),
    tertiary = Color(0xFF8A6A1F), tertiaryContainer = Color(0xFFF3E9CF), onTertiaryContainer = Color(0xFF4A3810),
    background = Color(0xFFF7F4EE), surface = Color(0xFFF7F4EE), onBackground = Color(0xFF1F1B16), onSurface = Color(0xFF1F1B16),
    onSurfaceVariant = Color(0xFF5E554A), outline = Color(0xFF7B7266), outlineVariant = Color(0xFFE3DDD2),
    surfaceContainerLowest = Color.White, surfaceContainerLow = Color(0xFFFBF9F5), surfaceContainer = Color(0xFFF1EDE6),
    surfaceContainerHigh = Color(0xFFECE7DF), surfaceContainerHighest = Color.White, surfaceVariant = Color(0xFFEFE9DF),
    error = Color(0xFFDC2626),
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFE6C15A), onPrimary = Color(0xFF081F18), primaryContainer = Color(0xFF123328), onPrimaryContainer = Color(0xFFF6E7B8),
    secondary = Color(0xFF9AD1BE), secondaryContainer = Color(0xFF122B22), onSecondaryContainer = Color(0xFFD7F2E8),
    tertiary = Color(0xFFE6C15A), tertiaryContainer = Color(0xFF2E2612), onTertiaryContainer = Color(0xFFF7E7B5),
    background = Color(0xFF07130F), surface = Color(0xFF07130F), onBackground = Color(0xFFF3EFE6), onSurface = Color(0xFFF3EFE6),
    onSurfaceVariant = Color(0xFF9DB2AA), outline = Color(0xFF4B665D), outlineVariant = Color(0xFF1A352C),
    surfaceContainerLowest = Color(0xFF050E0B), surfaceContainerLow = Color(0xFF0A1B15), surfaceContainer = Color(0xFF0D211A),
    surfaceContainerHigh = Color(0xFF112920), surfaceContainerHighest = Color(0xFF122C23), surfaceVariant = Color(0xFF143026),
    error = Color(0xFFE5484D),
)

/** Headings in a book serif, like the titles of a printed mushaf; everything else stays in the system sans. */
private val AppType = Typography().run {
    copy(
        displayLarge = displayLarge.copy(fontFamily = FontFamily.Serif), displayMedium = displayMedium.copy(fontFamily = FontFamily.Serif),
        displaySmall = displaySmall.copy(fontFamily = FontFamily.Serif), headlineLarge = headlineLarge.copy(fontFamily = FontFamily.Serif),
        headlineMedium = headlineMedium.copy(fontFamily = FontFamily.Serif), headlineSmall = headlineSmall.copy(fontFamily = FontFamily.Serif),
    )
}

/** The signature: the icon's gold star, used only to mark "now". */
val NowGold = Color(0xFFE6C15A)
/** The prayer-carpet green of the icon, for the one hero panel on a screen. */
val NowGold = Color(0xFFE6C15A)
val Hero = Color(0xFF0B2E24)
val OnHero = Color(0xFFF2ECE0)
val OnHeroMuted = Color(0xFFB9CDC5)
val Tabular = TextStyle(fontFeatureSettings = "tnum")

private val TABS = listOf(
    R.string.tab_today to Icons.Outlined.Today, R.string.tab_quran to Icons.AutoMirrored.Outlined.MenuBook,
    R.string.tab_qibla to Icons.Outlined.Explore, R.string.tab_progress to Icons.Outlined.Insights, R.string.tab_settings to Icons.Outlined.Settings,
)

@Composable
fun App(version: Int, startTab: Int, onVersion: () -> Unit) {
    val ctx = LocalContext.current
    val p = remember { Prefs(ctx) }
    // Every settings change or log write goes through here so alarms and the widget never go stale.
    LaunchedEffect(version) { Alarms.schedule(ctx); PrayerWidget.update(ctx) }

    SalahTheme(p.theme) {
        if (!p.onboarded || p.lat == null) { Onboarding(p, version, onVersion); return@SalahTheme }
        var tab by rememberSaveable { mutableIntStateOf(startTab) }
        Scaffold(bottomBar = {
            NavigationBar(containerColor = MaterialTheme.colorScheme.surfaceContainer) {
                TABS.forEachIndexed { i, (label, icon) ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i }, icon = { Icon(icon, null) }, label = { Text(stringResource(label)) })
                }
            }
        }) { pad ->
            Box(Modifier.padding(pad).fillMaxSize()) {
                when (tab) {
                    0 -> HomeScreen(p, version, onVersion)
                    1 -> QuranScreen(p, version, onVersion)
                    2 -> QiblaScreen(p)
                    3 -> ProgressScreen(version)
                    else -> SettingsScreen(p, version, onVersion)
                }
            }
        }
    }
}

@Composable
fun prayerName(i: Int) = stringArrayResource(R.array.prayers)[i]

@Composable
fun statusLabel(s: Int) = stringArrayResource(R.array.status)[s]

fun statusIcon(s: Int) = when (s) {
    St.ON_TIME -> Icons.Filled.CheckCircle
    St.LATE -> Icons.Filled.WatchLater
    St.MISSED -> Icons.Filled.Cancel
    St.EXCUSED -> Icons.Filled.Spa
    else -> Icons.Outlined.Circle
}

@Composable
fun statusColor(s: Int) = when (s) {
    St.ON_TIME -> MaterialTheme.colorScheme.primary
    St.LATE -> MaterialTheme.colorScheme.tertiary
    St.MISSED -> MaterialTheme.colorScheme.error
    St.EXCUSED -> Color(0xFFD9779B)
    else -> MaterialTheme.colorScheme.outline
}

/** English labels for the CSV export, so files read the same whatever the app language. */
val STATUS_LABEL = mapOf(St.NONE to "Not logged", St.ON_TIME to "Prayed on time", St.LATE to "Prayed late", St.MISSED to "Missed", St.EXCUSED to "Excused")

/** The signature: five arcs, one per prayer, each in the color it was logged with. */
@Composable
fun FiveRing(statuses: IntArray, modifier: Modifier = Modifier, stroke: Dp = 5.dp) {
    val colors = statuses.map { if (it == St.NONE) MaterialTheme.colorScheme.outlineVariant else statusColor(it) }
    val done = statuses.count { it == St.ON_TIME || it == St.LATE || it == St.EXCUSED }
    val label = stringResource(R.string.prayed_of_five, done)
    Canvas(modifier.semantics { contentDescription = label }) {
        val w = stroke.toPx()
        colors.forEachIndexed { i, c ->
            drawArc(c, -90f + i * 72f + 10f, 52f, false, Offset(w / 2, w / 2), Size(size.width - w, size.height - w), style = Stroke(w, cap = StrokeCap.Round))
        }
    }
}

@Composable
private fun countdown(d: Duration): String {
    val h = d.toHours(); val m = d.toMinutes() % 60; val s = d.seconds % 60
    return when {
        h > 0 -> stringResource(R.string.dur_hm, h, m)
        m > 0 -> stringResource(R.string.dur_ms, m, s)
        else -> stringResource(R.string.dur_s, s)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun HomeScreen(p: Prefs, version: Int, bump: () -> Unit) {
    val ctx = LocalContext.current
    var openAdhkar by rememberSaveable { mutableIntStateOf(-1) }
    var date by rememberSaveable { mutableStateOf(LocalDate.now()) }
    val scroll = rememberScrollState()
    val now by produceState(ZonedDateTime.now()) { while (true) { delay(1000); value = ZonedDateTime.now() } }
    val today = now.toLocalDate()
    if (openAdhkar >= 0) {
        AdhkarReader(openAdhkar, today, version, onBack = { openAdhkar = -1; bump() }, onChanged = bump)
        return
    }

    val db = LogDb.get(ctx)
    val day = remember(date, version) { p.day(date) }
    val todayTimes = remember(today, version) { p.day(today) }
    val log = remember(date, version) { db.day(date) }
    val streak = remember(version) { Stats.streaks(db.all(), LocalDate.now()).first }
    val blockReady = remember(version) { Lock.serviceOn(ctx) } // a system call; not on every countdown tick
    var sheetFor by remember { mutableStateOf<Int?>(null) }
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Column(
        Modifier.fillMaxSize().statusBarsPadding().verticalScroll(scroll).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        NextPrayer(p, now, todayTimes, streak)

        if (p.anyLockEnabled && !blockReady) Card(
            onClick = { Lock.openSettings(ctx) }, shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer),
        ) {
            Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Outlined.Lock, null, tint = MaterialTheme.colorScheme.onTertiaryContainer)
                Column(Modifier.weight(1f).padding(start = 16.dp)) {
                    Text(stringResource(R.string.block_setup_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(if (p.adhkarLockEnabled || p.quranLockEnabled) R.string.block_setup_body_both else R.string.block_setup_body),
                        style = MaterialTheme.typography.bodyMedium,
                    )
                }
            }
        }

        Card(shape = RoundedCornerShape(24.dp)) {
            Column(Modifier.padding(vertical = 8.dp)) {
                Row(Modifier.padding(horizontal = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { date = date.minusDays(1) }) { Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, stringResource(R.string.prev_day)) }
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(if (date == today) stringResource(R.string.today) else date.format(DateTimeFormatter.ofPattern("EEE d MMM", ctx.appLocale())),
                            style = MaterialTheme.typography.titleMedium)
                        Text(hijri(date, ctx.appLocale()), style = MaterialTheme.typography.bodySmall, color = muted)
                    }
                    IconButton(onClick = { date = date.plusDays(1) }, enabled = date < today) {
                        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, stringResource(R.string.next_day))
                    }
                }
                val done = log.count { it == St.ON_TIME || it == St.LATE || it == St.EXCUSED }
                Row(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    FiveRing(log, Modifier.size(48.dp))
                    Column(Modifier.padding(start = 16.dp)) {
                        Text(stringResource(R.string.prayed_of_five, done), style = MaterialTheme.typography.titleMedium)
                        Text(stringResource(if (done == 5) R.string.day_complete else R.string.tap_to_log), style = MaterialTheme.typography.bodyMedium, color = muted)
                    }
                }
                HorizontalDivider(Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp), color = MaterialTheme.colorScheme.outlineVariant)
                if (day != null) {
                    val current = if (date == today) day.current(now) else -1
                    day.prayers.forEachIndexed { i, t ->
                        val iqamah = if (p.iqamahEnabled) ctx.hm(day.iqamahTime(i, p.iqamahOffset(i))) else null
                        PrayerRow(i, ctx.hm(t), iqamah, log[i], current == i, !t.isAfter(now), p.notify(i),
                            onStatus = { sheetFor = i }, onBell = { p.setNotify(i, !p.notify(i)); bump() })
                        if (i == 0) SunriseRow(ctx.hm(day.sunrise))
                    }
                }
            }
        }

        if (date == today) AdhkarCard(todayTimes, now, version) { openAdhkar = it }

        if (p.showPeriod && date == today) {
            FilterChip(selected = p.period, onClick = {
                p.period = !p.period
                if (p.period) day?.prayers?.forEachIndexed { i, t -> if (!t.isAfter(now)) db.setIfEmpty(today, i, St.EXCUSED) }
                bump()
            }, label = { Text(stringResource(R.string.excused_mode)) }, leadingIcon = { Icon(Icons.Filled.Spa, null) })
        }
    }

    sheetFor?.let { i ->
        ModalBottomSheet(onDismissRequest = { sheetFor = null }) {
            LogSheet(prayerName(i), log[i]) { status, reason ->
                db.set(date, i, status, reason)
                sheetFor = null
                bump()
                if (date == today) LockService.watch()
            }
        }
    }
}

/** The one rich panel on Today: carpet green, the next prayer in the mushaf serif, and the shape of the day. */
@Composable
private fun NextPrayer(p: Prefs, now: ZonedDateTime, day: DayTimes?, streak: Int) {
    val ctx = LocalContext.current
    val next = p.next(now)
    Surface(color = Hero, contentColor = OnHero, shape = RoundedCornerShape(28.dp)) {
        Box {
            Icon(painterResource(R.drawable.ic_launcher_fg), null,
                Modifier.align(Alignment.BottomEnd).size(220.dp).offset(x = 56.dp, y = 64.dp), tint = OnHero.copy(alpha = 0.07f))
            Column(Modifier.fillMaxWidth().padding(24.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Outlined.LocationOn, null, Modifier.size(16.dp), tint = OnHeroMuted)
                    Text(p.place.ifBlank { "%.3f, %.3f".format(Locale.ROOT, p.lat, p.lng) }, Modifier.padding(start = 8.dp).weight(1f),
                        style = MaterialTheme.typography.bodyMedium, color = OnHeroMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    if (streak > 0) {
                        Icon(Icons.Outlined.LocalFireDepartment, null, Modifier.size(16.dp), tint = OnHeroMuted)
                        Text(pluralStringResource(R.plurals.streak_days, streak, streak), Modifier.padding(start = 4.dp),
                            style = MaterialTheme.typography.bodyMedium, color = OnHeroMuted)
                    }
                }
                if (next == null) Text(stringResource(R.string.polar), Modifier.padding(top = 24.dp))
                else {
                    Text(stringResource(R.string.next_prayer), Modifier.padding(top = 24.dp), style = MaterialTheme.typography.labelLarge, color = OnHeroMuted)
                    Text(prayerName(next.first), style = MaterialTheme.typography.displayMedium)
                    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                        val tomorrow = next.second.toLocalDate() != now.toLocalDate()
                        Text(stringResource(if (tomorrow) R.string.at_time_tomorrow else R.string.at_time, ctx.hm(next.second)), Modifier.weight(1f),
                            style = MaterialTheme.typography.bodyLarge, color = OnHeroMuted)
                        Text(countdown(Duration.between(now, next.second)), style = MaterialTheme.typography.titleLarge.merge(Tabular), color = NowGold)
                    }
                    day?.let { DayLine(it, now, Modifier.padding(top = 24.dp)) }
                }
            }
        }
    }
}

/** The shape of today: the five prayers on one line from Fajr to Isha, the part already lived in cream, now in gold. */
@Composable
private fun DayLine(day: DayTimes, now: ZonedDateTime, modifier: Modifier = Modifier) {
    val names = stringArrayResource(R.array.prayers)
    val label = MaterialTheme.typography.labelMedium.copy(color = OnHeroMuted)
    val measurer = rememberTextMeasurer()
    val start = day.prayers.first().toEpochSecond()
    val span = (day.prayers.last().toEpochSecond() - start).toFloat()
    val desc = stringResource(R.string.day_line_desc)
    Canvas(modifier.fillMaxWidth().height(56.dp).semantics { contentDescription = desc }) {
        val inset = 20.dp.toPx()
        val w = size.width - 2 * inset
        val y = size.height / 2
        val rtl = layoutDirection == LayoutDirection.Rtl
        fun x(t: ZonedDateTime) = ((t.toEpochSecond() - start) / span).coerceIn(0f, 1f).let { inset + (if (rtl) 1 - it else it) * w }
        val nx = x(now)
        drawLine(OnHero.copy(alpha = 0.25f), Offset(inset, y), Offset(inset + w, y), 2.dp.toPx(), StrokeCap.Round)
        drawLine(OnHero, Offset(x(day.prayers.first()), y), Offset(nx, y), 2.dp.toPx(), StrokeCap.Round)
        day.prayers.forEachIndexed { i, t ->
            val px = x(t)
            drawCircle(if (t.isAfter(now)) OnHero.copy(alpha = 0.35f) else OnHero, 4.dp.toPx(), Offset(px, y))
            // Maghrib and Isha sit close together, so names alternate below and above the line.
            val m = measurer.measure(names[i], label)
            val ty = if (i % 2 == 0) y + 8.dp.toPx() else y - 8.dp.toPx() - m.size.height
            drawText(m, topLeft = Offset((px - m.size.width / 2f).coerceIn(0f, size.width - m.size.width), ty))
        }
        drawCircle(Hero, 8.dp.toPx(), Offset(nx, y))
        drawCircle(NowGold, 6.dp.toPx(), Offset(nx, y))
    }
}

fun hijri(d: LocalDate, locale: Locale): String = runCatching {
    HijrahDate.from(d).format(DateTimeFormatter.ofPattern("d MMMM y G", locale))
}.getOrDefault("")

@Composable
private fun PrayerRow(i: Int, time: String, iqamah: String?, status: Int, current: Boolean, started: Boolean, bell: Boolean, onStatus: () -> Unit, onBell: () -> Unit) {
    val name = prayerName(i)
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier.fillMaxWidth().padding(horizontal = 8.dp).clip(RoundedCornerShape(16.dp))
            .background(if (current) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .heightIn(min = 64.dp).padding(horizontal = 12.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier.size(48.dp).clip(CircleShape)
                .clickable(enabled = started, role = Role.Button, onClickLabel = stringResource(R.string.log_prayer, name), onClick = onStatus),
            contentAlignment = Alignment.Center,
        ) {
            Icon(statusIcon(status), statusLabel(status), Modifier.size(28.dp),
                tint = if (started) statusColor(status) else MaterialTheme.colorScheme.outlineVariant)
        }
        Column(Modifier.weight(1f).padding(start = 8.dp)) {
            Text(name, style = MaterialTheme.typography.titleMedium, fontWeight = if (current) FontWeight.Medium else null)
            if (current) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(6.dp).background(NowGold, CircleShape))
                Text(stringResource(R.string.now), Modifier.padding(start = 6.dp), style = MaterialTheme.typography.labelMedium, color = muted)
            }
        }
        Column(horizontalAlignment = Alignment.End) {
            Text(time, style = MaterialTheme.typography.titleMedium.merge(Tabular))
            if (iqamah != null) {
                Text(
                    stringResource(R.string.iqamah_at, iqamah),
                    style = MaterialTheme.typography.labelSmall.merge(Tabular),
                    color = muted,
                )
            }
        }
        IconButton(onClick = onBell) {
            Icon(if (bell) Icons.Outlined.NotificationsActive else Icons.Outlined.NotificationsOff,
                stringResource(if (bell) R.string.adhan_on_for else R.string.adhan_off_for, name), Modifier.size(20.dp),
                tint = if (bell) muted else MaterialTheme.colorScheme.outline.copy(alpha = 0.5f))
        }
    }
}

@Composable
private fun SunriseRow(time: String) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(Modifier.fillMaxWidth().padding(start = 76.dp, end = 68.dp, top = 2.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(R.string.sunrise), Modifier.weight(1f), style = MaterialTheme.typography.bodyMedium, color = muted)
        Text(time, style = MaterialTheme.typography.bodyMedium.merge(Tabular), color = muted)
    }
}

@Composable
private fun LogSheet(name: String, current: Int, onPick: (Int, Int?) -> Unit) {
    var late by remember { mutableStateOf(false) }
    Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.did_you_pray, name), Modifier.padding(bottom = 8.dp), style = MaterialTheme.typography.headlineSmall)
        if (!late) {
            Button(onClick = { onPick(St.ON_TIME, null) }, Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Filled.CheckCircle, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.yes_on_time))
            }
            OutlinedButton(onClick = { late = true }, Modifier.fillMaxWidth().height(52.dp)) {
                Icon(Icons.Outlined.Schedule, null); Spacer(Modifier.width(8.dp)); Text(stringResource(R.string.yes_late))
            }
            OutlinedButton(onClick = { onPick(St.MISSED, null) }, Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.no_missed)) }
            OutlinedButton(onClick = { onPick(St.EXCUSED, null) }, Modifier.fillMaxWidth().height(52.dp)) { Text(stringResource(R.string.excused)) }
            if (current != St.NONE) TextButton(onClick = { onPick(St.NONE, null) }, Modifier.fillMaxWidth()) { Text(stringResource(R.string.clear)) }
        } else {
            Text(stringResource(R.string.what_delayed), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            stringArrayResource(R.array.late_reasons).forEachIndexed { r, label ->
                OutlinedButton(onClick = { onPick(St.LATE, r) }, Modifier.fillMaxWidth().height(48.dp)) { Text(label) }
            }
        }
    }
}
