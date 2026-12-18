package com.jckfr.salah

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.FrameLayout
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.Mosque
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.outlined.WbTwilight
import androidx.compose.material.icons.outlined.Widgets
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import java.time.LocalDate
import java.time.ZoneId

/** Eight steps: welcome and language, location, adhan permission, iqamah reminders, prayer block, morning & evening adhkar, Quran khatm + block, and home screen widget. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun Onboarding(p: Prefs, version: Int, onChange: () -> Unit) {
    val ctx = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(0) }
    val notif = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { step = 3 }
    val finish = { p.onboarded = true; onChange() }
    val blockOn = remember(version) { Lock.serviceOn(ctx) }
    val widgetOn = remember(version) { PrayerWidget.added(ctx) }
    var pinFailed by rememberSaveable { mutableStateOf(false) }

    var iqamahOn by rememberSaveable { mutableStateOf(p.iqamahEnabled) }
    var iqamahLead by rememberSaveable { mutableIntStateOf(p.iqamahLead) }
    var showIqamahDialog by remember { mutableStateOf(false) }

    var adhkarBlock by rememberSaveable { mutableStateOf(p.adhkarLockEnabled) }
    val setAdhkarBlock = { on: Boolean -> adhkarBlock = on; p.adhkarLockEnabled = on; onChange() }

    var days by rememberSaveable { mutableIntStateOf(30) }
    var quranBlock by rememberSaveable { mutableStateOf(p.quranLockEnabled) }
    var quranMode by rememberSaveable { mutableStateOf(p.quranLockMode) }
    var showQuranTimeDialog by remember { mutableStateOf(false) }
    val reading = p.khatmPos >= 0

    Column(Modifier.fillMaxSize().systemBarsPadding().padding(horizontal = 24.dp)) {
        Row(Modifier.fillMaxWidth().padding(top = 16.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            repeat(8) {
                Box(Modifier.weight(1f).height(4.dp).clip(RoundedCornerShape(2.dp))
                    .background(if (it <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant))
            }
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(top = 24.dp, bottom = 16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {
            when (step) {
                0 -> Welcome(p)
                1 -> {
                    Heading(R.string.ob_where, R.string.ob_where_body)
                    LocationPicker(p, onChange)
                    if (p.lat != null) Done(stringResource(R.string.ob_using, p.place.ifBlank { "%.3f, %.3f".format(p.lat, p.lng) }))
                }
                2 -> {
                    Badge(Icons.Outlined.NotificationsActive)
                    Heading(R.string.ob_adhan, R.string.ob_adhan_body)
                }
                3 -> {
                    Badge(Icons.Outlined.Mosque)
                    Heading(R.string.ob_iqamah_title, R.string.ob_iqamah_body)
                    ToggleCard(
                        checked = iqamahOn,
                        title = stringResource(R.string.iqamah_toggle),
                        sub = stringResource(R.string.iqamah_toggle_sub),
                        onCheckedChange = { iqamahOn = it; p.iqamahEnabled = it; onChange() },
                    )
                    if (iqamahOn) {
                        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                stringResource(R.string.iqamah_reminder),
                                style = MaterialTheme.typography.labelLarge,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                listOf(0, 5, 10, 15, 20).forEach { m ->
                                    val label = if (m == 0) stringResource(R.string.off)
                                    else stringResource(R.string.iqamah_before, pluralStringResource(R.plurals.minutes, m, m))
                                    FilterChip(
                                        selected = iqamahLead == m,
                                        onClick = { iqamahLead = m; p.iqamahLead = m; onChange() },
                                        label = { Text(label) },
                                    )
                                }
                            }
                        }
                        Card(
                            shape = RoundedCornerShape(20.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
                        ) {
                            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                                Text(
                                    (0..4).joinToString(" · ") { "${ctx.prayerName(it)} +${p.iqamahOffset(it)}" },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                )
                                OutlinedButton(onClick = { showIqamahDialog = true }, Modifier.fillMaxWidth()) {
                                    Icon(Icons.Outlined.Tune, null, Modifier.size(18.dp))
                                    Text(stringResource(R.string.iqamah_adjust), Modifier.padding(start = 8.dp))
                                }
                            }
                        }
                    }
                }
                4 -> {
                    Badge(Icons.Outlined.Lock)
                    Heading(R.string.ob_block, R.string.ob_block_body)
                    if (blockOn) Done(stringResource(R.string.ob_block_on)) else BlockSteps(ctx)
                }
                5 -> {
                    Badge(Icons.Outlined.WbTwilight)
                    Heading(R.string.ob_adhkar_title, R.string.ob_adhkar_body)
                    ToggleCard(
                        checked = adhkarBlock,
                        title = stringResource(R.string.adhkar_block_toggle),
                        sub = stringResource(R.string.adhkar_block_toggle_sub),
                        onCheckedChange = setAdhkarBlock,
                    )
                    if (adhkarBlock) {
                        if (blockOn) Done(stringResource(R.string.ob_adhkar_on)) else BlockSteps(ctx)
                    }
                }
                6 -> {
                    Badge(Icons.AutoMirrored.Outlined.MenuBook)
                    Heading(R.string.ob_quran, R.string.ob_quran_body)
                    if (reading) Done(stringResource(R.string.ob_quran_on, p.khatmDays))
                    else listOf(Triple(30, R.string.ob_quran_30, R.string.ob_quran_30_sub), Triple(90, R.string.ob_quran_90, R.string.ob_quran_90_sub))
                        .forEach { (d, title, sub) -> Pace(days == d, stringResource(title), stringResource(sub)) { days = d } }
                    ToggleCard(
                        checked = quranBlock,
                        title = stringResource(R.string.quran_block_toggle),
                        sub = stringResource(R.string.quran_block_toggle_sub),
                        onCheckedChange = { on ->
                            quranBlock = on
                            p.quranLockEnabled = on
                            if (on) { p.khatmDays = days; p.ensureKhatmStarted() }
                            onChange()
                        },
                    )
                    if (quranBlock) {
                        val modes = listOf(
                            Khatm.MODE_TIME to stringResource(R.string.quran_block_specific),
                            Khatm.MODE_RANDOM to stringResource(R.string.quran_block_random),
                        )
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            modes.forEachIndexed { idx, (mode, label) ->
                                SegmentedButton(
                                    selected = quranMode == mode,
                                    onClick = { quranMode = mode; p.quranLockMode = mode; onChange() },
                                    shape = SegmentedButtonDefaults.itemShape(idx, modes.size),
                                ) { Text(label, maxLines = 1) }
                            }
                        }
                        if (quranMode == Khatm.MODE_TIME) {
                            val timeStr = ctx.hm(LocalDate.now().atStartOfDay(ZoneId.systemDefault()).plusMinutes(p.quranLockTime.toLong()))
                            OutlinedButton(onClick = { showQuranTimeDialog = true }, Modifier.fillMaxWidth()) {
                                Icon(Icons.Outlined.Schedule, null, Modifier.size(18.dp))
                                Text(stringResource(R.string.quran_block_specific_at, timeStr), Modifier.padding(start = 8.dp))
                            }
                        }
                        if (blockOn) Done(stringResource(R.string.ob_quran_block_on)) else BlockSteps(ctx)
                    }
                }
                else -> {
                    Badge(Icons.Outlined.Widgets)
                    Heading(R.string.ob_widget, R.string.ob_widget_body)
                    // The real widget, drawn from the same RemoteViews the launcher gets.
                    AndroidView({ PrayerWidget.views(it).apply(it, FrameLayout(it)) }, Modifier.fillMaxWidth().height(170.dp))
                    when {
                        widgetOn -> Done(stringResource(R.string.ob_widget_on))
                        pinFailed -> Text(stringResource(R.string.ob_widget_manual), style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }
        Column(Modifier.padding(bottom = 16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Button(
                onClick = {
                    when (step) {
                        2 -> if (Build.VERSION.SDK_INT >= 33 &&
                            ctx.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                        ) notif.launch(Manifest.permission.POST_NOTIFICATIONS) else step = 3
                        5 -> if (!adhkarBlock) {
                            setAdhkarBlock(true)
                            if (blockOn) step = 6
                        } else step = 6
                        6 -> {
                            if (!reading) { p.khatmDays = days; p.khatmPos = 0; Alarms.schedule(ctx) }
                            step = 7
                        }
                        7 -> if (widgetOn || pinFailed) finish() else pinFailed = !PrayerWidget.requestPin(ctx)
                        else -> step++
                    }
                },
                Modifier.fillMaxWidth().height(52.dp), enabled = step != 1 || p.lat != null,
            ) {
                Text(stringResource(when {
                    step == 0 -> R.string.ob_start
                    step == 2 -> R.string.ob_allow
                    step == 5 && !adhkarBlock -> R.string.ob_adhkar_enable
                    step == 6 && !reading -> R.string.khatm_start
                    step == 7 && !widgetOn && !pinFailed -> R.string.ob_add_widget
                    step == 7 -> R.string.ob_finish
                    else -> R.string.ob_continue
                }))
            }
            if (step >= 2 && !(step == 4 && blockOn) && !(step == 5 && adhkarBlock && blockOn) && !(step == 6 && reading) && !(step == 7 && (widgetOn || pinFailed))) TextButton(onClick = { if (step == 7) finish() else step++ }, Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.not_now))
            }
        }
    }

    if (showIqamahDialog) IqamahAdjustDialog(p, onChange) { showIqamahDialog = false }
    if (showQuranTimeDialog) QuranBlockTimeDialog(p) { showQuranTimeDialog = false; onChange() }
}

@Composable
private fun Welcome(p: Prefs) {
    val ctx = LocalContext.current
    Surface(color = Hero, shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth().height(240.dp)) {
        Box(contentAlignment = Alignment.Center) {
            Icon(painterResource(R.drawable.ic_launcher_fg), null, Modifier.size(260.dp), tint = OnHero)
        }
    }
    Text(stringResource(R.string.app_name), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.displayMedium)
    Text(stringResource(R.string.ob_welcome_body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
    Text(stringResource(R.string.language), Modifier.padding(top = 8.dp), style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant)
    LanguagePicker(p) { (ctx as? Activity)?.recreate() }
}

/** Phone language, English or Arabic; recreating the activity applies it. */
@Composable
fun LanguagePicker(p: Prefs, onChange: () -> Unit) {
    val options = listOf("" to stringResource(R.string.lang_system), "en" to "English", "ar" to "العربية")
    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
        options.forEachIndexed { i, (v, label) ->
            SegmentedButton(p.lang == v, { if (p.lang != v) { p.lang = v; onChange() } }, SegmentedButtonDefaults.itemShape(i, options.size)) {
                Text(label, maxLines = 1)
            }
        }
    }
}

/** One reading pace to pick, highlighted when chosen. */
@Composable
private fun Pace(selected: Boolean, title: String, sub: String, onClick: () -> Unit) {
    Card(onClick, Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = if (selected) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest),
        border = if (selected) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null) {
        Row(Modifier.padding(20.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            if (selected) Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
        }
    }
}

/** Interactive switch card for enabling or disabling a habit/block option during onboarding. */
@Composable
private fun ToggleCard(checked: Boolean, title: String, sub: String, onCheckedChange: (Boolean) -> Unit) {
    Card(
        onClick = { onCheckedChange(!checked) },
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (checked) MaterialTheme.colorScheme.secondaryContainer else MaterialTheme.colorScheme.surfaceContainerHighest,
        ),
        border = if (checked) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Row(
            Modifier.padding(horizontal = 20.dp, vertical = 16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium)
                Text(sub, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = checked, onCheckedChange = onCheckedChange)
        }
    }
}

@Composable
private fun Badge(icon: ImageVector) = Box(Modifier.size(64.dp).background(Hero, RoundedCornerShape(20.dp)), contentAlignment = Alignment.Center) {
    Icon(icon, null, Modifier.size(28.dp), tint = OnHero)
}

@Composable
private fun Heading(title: Int, body: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.headlineMedium)
    Text(stringResource(body), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurfaceVariant)
}

@Composable
private fun Done(text: String) = Row(verticalAlignment = Alignment.CenterVertically) {
    Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
    Text(text, Modifier.padding(start = 12.dp), style = MaterialTheme.typography.titleMedium)
}

/**
 * Sideloaded apps on Android 13+ can't switch on an accessibility service until "Allow restricted settings"
 * is ticked in App info, so the steps go there and back.
 */
@Composable
private fun BlockSteps(ctx: Context) {
    val steps = buildList<Pair<Int, () -> Unit>> {
        add(R.string.ob_block_step1 to { Lock.openSettings(ctx) })
        if (Build.VERSION.SDK_INT >= 33) add(R.string.ob_block_step2 to {
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", ctx.packageName, null)))
        })
        add(R.string.ob_block_step3 to { Lock.openSettings(ctx) })
    }
    Card(shape = RoundedCornerShape(20.dp), colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            steps.forEachIndexed { i, (text, open) ->
                Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(28.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape), contentAlignment = Alignment.Center) {
                        Text("${i + 1}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                    Text(stringResource(text), Modifier.weight(1f).padding(horizontal = 12.dp), style = MaterialTheme.typography.bodyMedium)
                    FilledTonalButton(onClick = open) { Text(stringResource(R.string.open)) }
                }
            }
        }
    }
}
