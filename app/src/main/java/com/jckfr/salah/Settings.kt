package com.jckfr.salah

import android.Manifest
import android.annotation.SuppressLint
import android.app.Activity
import android.app.AlarmManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.location.Location
import android.location.LocationManager
import android.media.MediaPlayer
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.provider.Settings
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.material3.OutlinedButton
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.outlined.AccessibilityNew
import androidx.compose.material.icons.outlined.Alarm
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.IosShare
import androidx.compose.material.icons.outlined.LocationOn
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material.icons.outlined.NotificationsOff
import androidx.compose.material.icons.outlined.Public
import androidx.compose.material.icons.outlined.RecordVoiceOver
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Shuffle
import androidx.compose.material.icons.outlined.Snooze
import androidx.compose.material.icons.outlined.Spa
import androidx.compose.material.icons.outlined.Timer
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimePicker
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringArrayResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.location.LocationManagerCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.time.LocalDate
import java.time.ZoneId

// ---------- Location ----------

@SuppressLint("MissingPermission") // callers check the permission first
private fun currentLocation(ctx: Context, cb: (Location?) -> Unit) {
    val lm = ctx.getSystemService(LocationManager::class.java)
    val provider = listOf(LocationManager.NETWORK_PROVIDER, LocationManager.GPS_PROVIDER).firstOrNull { lm.isProviderEnabled(it) }
        ?: return cb(null)
    LocationManagerCompat.getCurrentLocation(lm, provider, CancellationSignal(), ContextCompat.getMainExecutor(ctx)) {
        cb(it ?: lm.getLastKnownLocation(provider))
    }
}

private fun label(a: Address) = listOfNotNull(a.locality ?: a.subAdminArea ?: a.featureName, a.adminArea, a.countryName).distinct().joinToString(", ")

private suspend fun geocode(ctx: Context, block: Geocoder.() -> List<Address>?): List<Address> = withContext(Dispatchers.IO) {
    if (!Geocoder.isPresent()) emptyList() else runCatching { Geocoder(ctx, ctx.appLocale()).block().orEmpty() }.getOrDefault(emptyList())
}

private val LATLNG = Regex("""^\s*(-?\d{1,2}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?)\s*$""")

@Suppress("DEPRECATION") // sync Geocoder calls work on every API level; geocode() runs them off the main thread
@Composable
fun LocationPicker(p: Prefs, onSet: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var results by remember { mutableStateOf<List<Address>>(emptyList()) }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }

    fun save(lat: Double, lng: Double, name: String) { p.lat = lat; p.lng = lng; p.place = name; p.zone = ""; results = emptyList(); onSet() }

    fun locate() {
        busy = true; error = null
        currentLocation(ctx) { loc ->
            if (loc == null) { busy = false; error = R.string.err_no_location; return@currentLocation }
            scope.launch {
                val name = geocode(ctx) { getFromLocation(loc.latitude, loc.longitude, 1) }.firstOrNull()?.let(::label).orEmpty()
                busy = false
                save(loc.latitude, loc.longitude, name)
            }
        }
    }

    val perm = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { r ->
        if (r.values.any { it }) locate() else error = R.string.err_location_perm
    }

    fun search() {
        LATLNG.matchEntire(query)?.let { m ->
            val (la, ln) = m.destructured
            if (la.toDouble() in -90.0..90.0 && ln.toDouble() in -180.0..180.0) return save(la.toDouble(), ln.toDouble(), "")
        }
        busy = true; error = null
        scope.launch {
            results = geocode(ctx) { getFromLocationName(query, 6) }
            busy = false
            if (results.isEmpty()) error = if (Geocoder.isPresent()) R.string.err_no_places else R.string.err_no_geocoder
        }
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(onClick = {
            if (ContextCompat.checkSelfPermission(ctx, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) locate()
            else perm.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }, Modifier.fillMaxWidth().heightIn(min = 52.dp), enabled = !busy) {
            Icon(Icons.Filled.MyLocation, null); Text(stringResource(R.string.use_my_location), Modifier.padding(start = 8.dp))
        }
        OutlinedTextField(
            query, { query = it }, Modifier.fillMaxWidth(),
            label = { Text(stringResource(R.string.search_city)) }, singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
            keyboardActions = KeyboardActions(onSearch = { search() }),
            trailingIcon = { IconButton(onClick = ::search, enabled = query.isNotBlank()) { Icon(Icons.Filled.Search, stringResource(R.string.search)) } },
        )
        if (busy) CircularProgressIndicator(Modifier.align(Alignment.CenterHorizontally))
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        results.forEach { a ->
            ListItem(headlineContent = { Text(label(a)) }, supportingContent = { Text("%.3f, %.3f".format(a.latitude, a.longitude)) },
                modifier = Modifier.clickable { save(a.latitude, a.longitude, label(a)) })
        }
    }
}

// ---------- Settings screen ----------

@Composable
private fun Group(title: Int, content: @Composable ColumnScope.() -> Unit) {
    Text(stringResource(title), Modifier.padding(start = 32.dp, end = 32.dp, top = 24.dp, bottom = 8.dp),
        style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Card(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), shape = RoundedCornerShape(24.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Column(Modifier.padding(vertical = 8.dp), content = content)
    }
}

/** One settings row: an icon tile, a title with its current value, and a chevron or a trailing control. */
@Composable
private fun Item(icon: ImageVector, title: String, value: String? = null, alert: Boolean = false, trailing: (@Composable () -> Unit)? = null, onClick: () -> Unit) {
    val tileBg = if (alert) MaterialTheme.colorScheme.error.copy(alpha = 0.12f) else MaterialTheme.colorScheme.secondaryContainer
    val tileFg = if (alert) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSecondaryContainer
    Row(
        Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(40.dp).background(tileBg, RoundedCornerShape(12.dp)), contentAlignment = Alignment.Center) {
            Icon(icon, null, Modifier.size(20.dp), tint = tileFg)
        }
        Column(Modifier.weight(1f).padding(horizontal = 16.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = if (alert) MaterialTheme.colorScheme.error else Color.Unspecified)
            value?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }
        }
        trailing?.invoke() ?: Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
    }
}

@Composable
private fun Toggle(icon: ImageVector, title: String, sub: String?, on: Boolean, onChange: (Boolean) -> Unit) =
    Item(icon, title, sub, trailing = { Switch(on, onChange) }) { onChange(!on) }

/** Minutes added to each prayer, -30..30, saved as they change. */
@Composable
private fun AdjustDialog(p: Prefs, onChange: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var v by remember { mutableStateOf(IntArray(5, p::adjust).toList()) }
    val today = remember(v) { p.day(java.time.LocalDate.now())?.prayers }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.adjust_times)) }, text = {
            Column {
                Text(stringResource(R.string.adjust_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                v.forEachIndexed { i, n ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ctx.prayerName(i), style = MaterialTheme.typography.titleMedium)
                            today?.let { Text(ctx.hm(it[i]), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        val set = { d: Int -> val m = (n + d).coerceIn(-30, 30); p.setAdjust(i, m); v = v.toMutableList().also { it[i] = m }; onChange() }
                        OutlinedButton(onClick = { set(-1) }, Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("−") }
                        Text("%+d".format(n), Modifier.width(52.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { set(1) }, Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("+") }
                    }
                }
            }
        })
}

/** Minutes after adhan for each prayer's Iqamah (0..90), saved as they change. */
@Composable
internal fun IqamahAdjustDialog(p: Prefs, onChange: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var v by remember { mutableStateOf(IntArray(5, p::iqamahOffset).toList()) }
    val today = remember(v) { p.day(LocalDate.now()) }
    AlertDialog(
        onDismissRequest = onClose,
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.iqamah_adjust)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.iqamah_adjust_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                v.forEachIndexed { i, n ->
                    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(ctx.prayerName(i), style = MaterialTheme.typography.titleMedium)
                            today?.let { Text(ctx.hm(it.iqamahTime(i, n)), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant) }
                        }
                        val set = { d: Int -> val m = (n + d).coerceIn(0, 90); p.setIqamahOffset(i, m); v = v.toMutableList().also { it[i] = m }; onChange() }
                        OutlinedButton(onClick = { set(-1) }, Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("−") }
                        Text("+%d".format(n), Modifier.width(52.dp), textAlign = TextAlign.Center, style = MaterialTheme.typography.titleMedium)
                        OutlinedButton(onClick = { set(1) }, Modifier.size(44.dp), contentPadding = PaddingValues(0.dp)) { Text("+") }
                    }
                }
            }
        },
    )
}

/** Single-choice dialog; [extra] draws a trailing widget per option (e.g. a preview button). */
@Composable
private fun <T> Choose(title: String, options: List<Pair<T, String>>, selected: T, onPick: (T) -> Unit, onClose: () -> Unit, extra: (@Composable (T) -> Unit)? = null) {
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } }, title = { Text(title) }, text = {
        LazyColumn(Modifier.heightIn(max = 420.dp)) {
            items(options) { (v, label) ->
                Row(Modifier.fillMaxWidth().clickable { onPick(v); onClose() }, verticalAlignment = Alignment.CenterVertically) {
                    RadioButton(v == selected, { onPick(v); onClose() })
                    Text(label, Modifier.weight(1f))
                    extra?.invoke(v)
                }
            }
        }
    })
}

@Composable
fun SettingsScreen(p: Prefs, version: Int, bump: () -> Unit) {
    val ctx = LocalContext.current
    var dialog by remember { mutableStateOf("") }
    val close = { dialog = "" }
    @Suppress("UNUSED_EXPRESSION") version // re-read prefs and permission states on every bump/resume

    val am = ctx.getSystemService(AlarmManager::class.java)
    val exactOk = Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()
    val notifOk = Build.VERSION.SDK_INT < 33 || ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    val blockReady = remember(version) { Lock.serviceOn(ctx) }
    val lockEnabled = remember(version) { p.lockEnabled }
    val adhkarLockEnabled = remember(version) { p.adhkarLockEnabled }
    val quranLockEnabled = remember(version) { p.quranLockEnabled }
    val quranLockMode = remember(version) { p.quranLockMode }
    val quranLockTime = remember(version) { p.quranLockTime }
    val iqamahEnabled = remember(version) { p.iqamahEnabled }
    val iqamahLead = remember(version) { p.iqamahLead }
    val lockDelay = remember(version) { p.lockDelay }
    val snoozeMin = remember(version) { p.snoozeMin }
    val anyBlockOn = lockEnabled || adhkarLockEnabled || quranLockEnabled
    val methods = stringArrayResource(R.array.methods)
    val asr = stringArrayResource(R.array.asr)
    val soundNames = stringArrayResource(R.array.sound_names)
    val reciterNames = stringArrayResource(R.array.reciter_names)
    val themes = listOf("system" to stringResource(R.string.theme_system), "light" to stringResource(R.string.theme_light), "dark" to stringResource(R.string.theme_dark))
    val langs = listOf("" to stringResource(R.string.lang_system), "en" to "English", "ar" to "العربية")
    val minutes = @Composable { n: Int -> pluralStringResource(R.plurals.minutes, n, n) }

    Column(Modifier.statusBarsPadding().verticalScroll(rememberScrollState()).padding(bottom = 24.dp)) {
        Text(stringResource(R.string.tab_settings), Modifier.padding(horizontal = 20.dp, vertical = 16.dp), style = MaterialTheme.typography.headlineMedium)

        Group(R.string.s_location) {
            Item(Icons.Outlined.LocationOn, stringResource(R.string.location), p.place.ifBlank { "%.3f, %.3f".format(p.lat, p.lng) }) { dialog = "location" }
            Item(Icons.Outlined.Public, stringResource(R.string.time_zone),
                if (p.zone.isBlank()) stringResource(R.string.same_as_phone_zone, p.zoneId().id) else p.zone, alert = p.zoneLooksWrong()) { dialog = "zone" }
            if (p.zoneLooksWrong()) Text(stringResource(R.string.zone_warning), Modifier.padding(start = 72.dp, end = 16.dp, bottom = 8.dp),
                color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
        }

        Group(R.string.s_times) {
            Item(Icons.Outlined.Calculate, stringResource(R.string.method),
                if (p.methodChoice == null) stringResource(R.string.method_auto, methods[p.method.ordinal]) else methods[p.method.ordinal]) { dialog = "method" }
            Item(Icons.Outlined.Tune, stringResource(R.string.adjust_times),
                (0..4).filter { p.adjust(it) != 0 }.joinToString(" · ") { "${ctx.prayerName(it)} %+d".format(p.adjust(it)) }
                    .ifEmpty { stringResource(R.string.adjust_none) }) { dialog = "adjust" }
            Item(
                Icons.Outlined.Schedule,
                if (ctx.isArabic()) "تعديل الساعة (الصيفية / الشتوية)" else "Hour offset (DST / +1h)",
                when {
                    p.hourOffset > 0 -> "+${p.hourOffset} h"
                    p.hourOffset < 0 -> "${p.hourOffset} h"
                    else -> "0"
                },
            ) { dialog = "hour_offset" }
            Item(Icons.Outlined.WbSunny, stringResource(R.string.asr_time), asr[if (p.hanafi) 1 else 0]) { dialog = "asr" }
            Toggle(Icons.Outlined.Mosque, stringResource(R.string.iqamah_toggle), stringResource(R.string.iqamah_toggle_sub), iqamahEnabled) {
                p.iqamahEnabled = it; bump()
            }
            if (iqamahEnabled) {
                Item(
                    Icons.Outlined.Schedule,
                    stringResource(R.string.iqamah_reminder),
                    if (iqamahLead == 0) stringResource(R.string.off) else stringResource(R.string.iqamah_before, minutes(iqamahLead)),
                ) { dialog = "iqamah_lead" }
                Item(
                    Icons.Outlined.Tune,
                    stringResource(R.string.iqamah_adjust),
                    (0..4).joinToString(" · ") { "${ctx.prayerName(it)} +${p.iqamahOffset(it)}" },
                ) { dialog = "iqamah_adjust" }
            }
        }

        Group(R.string.s_adhan) {
            if (!notifOk) Item(Icons.Outlined.NotificationsOff, stringResource(R.string.notif_off), stringResource(R.string.notif_off_sub), alert = true) {
                ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
            }
            if (!exactOk) Item(Icons.Outlined.Alarm, stringResource(R.string.exact_title), stringResource(R.string.exact_sub), alert = true) {
                ctx.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${ctx.packageName}")))
            }
            Toggle(Icons.Outlined.Notifications, stringResource(R.string.status_toggle), stringResource(R.string.status_toggle_sub), p.statusBar) { p.statusBar = it; bump() }
            Item(Icons.Outlined.MusicNote, stringResource(R.string.adhan_sound), soundNames[SOUNDS.indexOf(p.sound).coerceAtLeast(0)]) { dialog = "sound" }
            Item(Icons.Outlined.Notifications, stringResource(R.string.pre_reminder),
                if (p.preReminder == 0) stringResource(R.string.off) else stringResource(R.string.minutes_before, minutes(p.preReminder))) { dialog = "pre" }
        }

        Group(R.string.s_block) {
            Toggle(Icons.Outlined.Lock, stringResource(R.string.block_toggle), stringResource(R.string.block_toggle_sub), lockEnabled) { p.lockEnabled = it; bump() }
            Toggle(Icons.Outlined.WbTwilight, stringResource(R.string.adhkar_block_toggle), stringResource(R.string.adhkar_block_toggle_sub), adhkarLockEnabled) { p.adhkarLockEnabled = it; bump() }
            Toggle(Icons.AutoMirrored.Outlined.MenuBook, stringResource(R.string.quran_block_toggle), stringResource(R.string.quran_block_toggle_sub), quranLockEnabled) {
                p.quranLockEnabled = it
                if (it) p.ensureKhatmStarted()
                bump()
            }
            if (quranLockEnabled) {
                val timeStr = ctx.hm(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).plusMinutes(quranLockTime.toLong()))
                Item(
                    if (quranLockMode == Khatm.MODE_RANDOM) Icons.Outlined.Shuffle else Icons.Outlined.Schedule,
                    stringResource(R.string.quran_block_when),
                    if (quranLockMode == Khatm.MODE_RANDOM) stringResource(R.string.quran_block_random) else stringResource(R.string.quran_block_specific_at, timeStr),
                ) { dialog = "quran_block_mode" }
                if (quranLockMode == Khatm.MODE_TIME) {
                    Item(Icons.Outlined.Alarm, stringResource(R.string.quran_block_time), timeStr) { dialog = "quran_block_time" }
                }
            }
            if (anyBlockOn && !blockReady) {
                Item(
                    Icons.Outlined.AccessibilityNew,
                    stringResource(R.string.block_setup_title),
                    stringResource(if (adhkarLockEnabled || quranLockEnabled) R.string.block_setup_body_both else R.string.block_setup_body),
                    alert = true,
                ) {
                    Lock.openSettings(ctx)
                }
            }
            if (lockEnabled) {
                Item(Icons.Outlined.Timer, stringResource(R.string.block_starts),
                    if (lockDelay == 0) stringResource(R.string.with_adhan) else stringResource(R.string.after_adhan, minutes(lockDelay))) { dialog = "delay" }
            }
            if (anyBlockOn) {
                Item(Icons.Outlined.Snooze, stringResource(R.string.remind_later), stringResource(R.string.comes_back_after, minutes(snoozeMin))) { dialog = "snooze" }
            }
        }

        Group(R.string.s_quran) {
            Item(Icons.Outlined.Alarm, stringResource(R.string.read_reminder),
                if (p.readAt < 0) stringResource(R.string.off) else ctx.hm(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).plusMinutes(p.readAt.toLong()))) { dialog = "read" }
            Item(Icons.Outlined.CalendarMonth, stringResource(R.string.khatm_pace), pluralStringResource(R.plurals.days, p.khatmDays, p.khatmDays)) { dialog = "pace" }
            Item(Icons.Outlined.RecordVoiceOver, stringResource(R.string.reciter), reciterNames[RECITERS.indexOf(p.reciter).coerceAtLeast(0)]) { dialog = "reciter" }
        }

        Group(R.string.s_app) {
            Item(Icons.Outlined.Translate, stringResource(R.string.language), langs.first { it.first == p.lang }.second) { dialog = "lang" }
            Item(Icons.Outlined.DarkMode, stringResource(R.string.theme), themes.first { it.first == p.theme }.second) { dialog = "theme" }
            Toggle(Icons.Outlined.Spa, stringResource(R.string.excused_show), stringResource(R.string.excused_show_sub), p.showPeriod) {
                p.showPeriod = it; if (!it) p.period = false; bump()
            }
        }

        Group(R.string.s_data) {
            Item(Icons.Outlined.IosShare, stringResource(R.string.export), stringResource(R.string.export_sub)) { exportCsv(ctx) }
            Item(Icons.Outlined.Info, stringResource(R.string.credits), stringResource(R.string.credits_sub)) { dialog = "credits" }
        }
        Text(stringResource(R.string.privacy), Modifier.padding(start = 32.dp, end = 32.dp, top = 16.dp),
            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }

   when (dialog) {
        "location" -> AlertDialog(onDismissRequest = close, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
            title = { Text(stringResource(R.string.location)) }, text = { Column(Modifier.verticalScroll(rememberScrollState())) { LocationPicker(p) { close(); bump() } } })
        "zone" -> ZoneDialog({ p.zone = it; bump() }, close)
        "method" -> Choose(stringResource(R.string.method),
            listOf(null to stringResource(R.string.method_auto, methods[p.autoMethod.ordinal])) +
                Method.entries.map { it to methods[it.ordinal] },
            p.methodChoice, { p.methodChoice = it; Alarms.schedule(ctx); PrayerWidget.update(ctx); bump() }, close)
        "adjust" -> AdjustDialog(p, { Alarms.schedule(ctx); PrayerWidget.update(ctx); bump() }, close)
        "hour_offset" -> Choose(
            if (ctx.isArabic()) "تعديل الساعة يدوياً" else "Manual hour offset",
            listOf(-2 to "-2 h", -1 to "-1 h", 0 to "0", 1 to "+1 h", 2 to "+2 h"),
            p.hourOffset,
            { p.hourOffset = it; Alarms.schedule(ctx); PrayerWidget.update(ctx); bump() },
            close,
        )
        "iqamah_adjust" -> IqamahAdjustDialog(p, { Alarms.schedule(ctx); bump() }, close)
        "iqamah_lead" -> Choose(
            stringResource(R.string.iqamah_reminder),
            listOf(0, 5, 10, 15, 20, 30).map { it to if (it == 0) stringResource(R.string.off) else stringResource(R.string.iqamah_before, minutes(it)) },
            p.iqamahLead,
            { p.iqamahLead = it; bump() },
            close,
        )
        "quran_block_mode" -> Choose(
            stringResource(R.string.quran_block_when),
            listOf(
                Khatm.MODE_TIME to stringResource(R.string.quran_block_specific),
                Khatm.MODE_RANDOM to stringResource(R.string.quran_block_random),
            ),
            p.quranLockMode,
            { p.quranLockMode = it; bump() },
            close,
        )
        "quran_block_time" -> QuranBlockTimeDialog(p) { close(); bump() }
        "asr" -> Choose(stringResource(R.string.asr_time), listOf(false to asr[0], true to asr[1]), p.hanafi, { p.hanafi = it; bump() }, close)
        "sound" -> SoundDialog(p.sound, soundNames, { p.sound = it; bump() }, close)
        "pre" -> Choose(stringResource(R.string.pre_reminder), listOf(0, 5, 10, 15, 20, 30).map { it to if (it == 0) stringResource(R.string.off) else minutes(it) },
            p.preReminder, { p.preReminder = it; bump() }, close)
        "delay" -> Choose(stringResource(R.string.block_starts),
            listOf(0, 5, 10, 15, 20, 30).map { it to if (it == 0) stringResource(R.string.with_adhan) else stringResource(R.string.after_adhan, minutes(it)) },
            p.lockDelay, { p.lockDelay = it; bump() }, close)
        "snooze" -> Choose(stringResource(R.string.remind_later), listOf(5, 10, 15, 20, 30).map { it to minutes(it) }, p.snoozeMin, { p.snoozeMin = it; bump() }, close)
        "read" -> ReadReminderDialog(p) { close(); bump() }
        "pace" -> Choose(stringResource(R.string.khatm_pace), listOf(15, 30, 60, 90, 120).map { it to pluralStringResource(R.plurals.days, it, it) },
            p.khatmDays, { p.khatmDays = it; bump() }, close)
        "reciter" -> Choose(stringResource(R.string.reciter), RECITERS.mapIndexed { i, r -> r to reciterNames[i] }, p.reciter, { p.reciter = it; bump() }, close)
        "lang" -> Choose(stringResource(R.string.language), langs, p.lang, { p.lang = it; PrayerWidget.update(ctx); (ctx as? Activity)?.recreate() }, close)
        "credits" -> AlertDialog(onDismissRequest = close, confirmButton = { TextButton(onClick = close) { Text(stringResource(R.string.close)) } },
            title = { Text(stringResource(R.string.credits)) },
            text = { Text(stringResource(R.string.credits_body), Modifier.verticalScroll(rememberScrollState()), style = MaterialTheme.typography.bodyMedium) })
        "theme" -> Choose(stringResource(R.string.theme), themes, p.theme, { p.theme = it; bump() }, close)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuranBlockTimeDialog(p: Prefs, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val start = p.quranLockTime.coerceIn(0, 23 * 60 + 59)
    val state = rememberTimePickerState(start / 60, start % 60, DateFormat.is24HourFormat(ctx))
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = { TextButton(onClick = { p.quranLockTime = state.hour * 60 + state.minute; onDone() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = onDone) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.quran_block_time)) },
        text = { TimePicker(state) },
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ReadReminderDialog(p: Prefs, onDone: () -> Unit) {
    val ctx = LocalContext.current
    val start = if (p.readAt >= 0) p.readAt else 21 * 60
    val state = rememberTimePickerState(start / 60, start % 60, DateFormat.is24HourFormat(ctx))
    AlertDialog(
        onDismissRequest = onDone,
        confirmButton = { TextButton(onClick = { p.readAt = state.hour * 60 + state.minute; onDone() }) { Text(stringResource(R.string.save)) } },
        dismissButton = { TextButton(onClick = { p.readAt = -1; onDone() }) { Text(stringResource(R.string.turn_off)) } },
        title = { Text(stringResource(R.string.read_reminder)) },
        text = { TimePicker(state) },
    )
}

@Composable
private fun ZoneDialog(onPick: (String) -> Unit, onClose: () -> Unit) {
    var q by remember { mutableStateOf("") }
    val all = remember { ZoneId.getAvailableZoneIds().filter { '/' in it && !it.startsWith("Etc/") }.sorted() }
    AlertDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.close)) } },
        title = { Text(stringResource(R.string.time_zone)) }, text = {
        Column {
            OutlinedTextField(q, { q = it }, Modifier.fillMaxWidth(), label = { Text(stringResource(R.string.search_zone)) }, singleLine = true)
            LazyColumn(Modifier.heightIn(max = 380.dp)) {
                item { ListItem(headlineContent = { Text(stringResource(R.string.same_as_phone)) }, modifier = Modifier.clickable { onPick(""); onClose() }) }
                items(all.filter { it.replace('_', ' ').contains(q.trim(), ignoreCase = true) }) { z ->
                    ListItem(headlineContent = { Text(z.replace('_', ' ')) }, modifier = Modifier.clickable { onPick(z); onClose() })
                }
            }
        }
    })
}

@Composable
private fun SoundDialog(selected: String, names: Array<String>, onPick: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var player by remember { mutableStateOf<MediaPlayer?>(null) }
    DisposableEffect(Unit) { onDispose { player?.release() } }
    Choose(stringResource(R.string.adhan_sound), SOUNDS.mapIndexed { i, s -> s to names[i] }, selected, onPick, onClose) { s ->
        if (s.startsWith("adhan_")) IconButton(onClick = {
            player?.release()
            player = MediaPlayer.create(ctx, ctx.resources.getIdentifier(s, "raw", ctx.packageName))?.apply { start() }
        }) { Icon(Icons.Filled.PlayArrow, stringResource(R.string.preview)) }
    }
}

private fun exportCsv(ctx: Context) {
    val csv = buildString {
        appendLine("date," + PRAYERS.joinToString(","))
        LogDb.get(ctx).all().toSortedMap().forEach { (d, s) ->
            appendLine("$d," + s.joinToString(",") { STATUS_LABEL[it].orEmpty() })
        }
    }
    ctx.startActivity(Intent.createChooser(Intent(Intent.ACTION_SEND).setType("text/csv")
        .putExtra(Intent.EXTRA_SUBJECT, "Prayer history ${LocalDate.now()}").putExtra(Intent.EXTRA_TEXT, csv), ctx.getString(R.string.export)))
}
