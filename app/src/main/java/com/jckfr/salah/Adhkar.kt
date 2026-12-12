package com.jckfr.salah

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.outlined.NightsStay
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Schedule
import androidx.compose.material.icons.outlined.WbSunny
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.time.LocalDate
import java.time.ZonedDateTime

object AdhkarPeriod {
    const val MORNING = 0
    const val EVENING = 1
}

data class Dhikr(
    val id: String,
    val period: String,
    val count: Int,
    val arabic: String,
    val translit: String,
    val translation: String,
    val virtue: String,
    val source: String,
)

internal interface AdhkarStore {
    fun progress(date: LocalDate, period: Int): String
    fun setProgress(date: LocalDate, period: Int, encoded: String)
    fun setDone(date: LocalDate, period: Int, done: Boolean)
}

private class AndroidAdhkarStore(ctx: Context) : AdhkarStore {
    private val prefs = Prefs(ctx)
    private val db = LogDb.get(ctx)
    override fun progress(date: LocalDate, period: Int) = prefs.adhkarProgress(date, period)
    override fun setProgress(date: LocalDate, period: Int, encoded: String) = prefs.setAdhkarProgress(date, period, encoded)
    override fun setDone(date: LocalDate, period: Int, done: Boolean) = db.setAdhkarDone(date, period, done)
}

object Adhkar {
    /** Parses `adhkar.json` without `org.json`, since `android.jar` stubs `org.json` in JVM unit tests. */
    fun parseJson(raw: String, arabicUi: Boolean): List<Dhikr> {
        val root = JsonParser(raw).parse()
        val arr = when (root) {
            is List<*> -> root
            is Map<*, *> -> root["adhkar"] as? List<*> ?: error("Missing 'adhkar' array")
            else -> error("Unexpected JSON root")
        }
        return arr.map { entry ->
            val m = entry as Map<*, *>
            Dhikr(
                id = m["id"] as String,
                period = m["period"] as String,
                count = (m["count"] as Number).toInt(),
                arabic = m["arabic"] as String,
                translit = m["transliteration"] as String,
                translation = m["translation"] as String,
                virtue = localizedText(m["virtue"], arabicUi),
                source = localizedText(m["source"], arabicUi),
            )
        }
    }

    private fun localizedText(value: Any?, arabicUi: Boolean): String = when (value) {
        is Map<*, *> -> (value[if (arabicUi) "ar" else "en"] as? String).orEmpty()
        is String -> value
        else -> ""
    }

    fun forPeriod(all: List<Dhikr>, period: Int): List<Dhikr> {
        val want = when (period) {
            AdhkarPeriod.MORNING -> "morning"
            AdhkarPeriod.EVENING -> "evening"
            else -> return emptyList()
        }
        return all.filter { it.period == "both" || it.period == want }
    }

    @Volatile private var cached: Pair<Boolean, List<Dhikr>>? = null

    fun load(ctx: Context, period: Int): List<Dhikr> {
        val ar = ctx.isArabic()
        val all = cached?.takeIf { it.first == ar }?.second ?: run {
            val raw = ctx.assets.open("adhkar.json").bufferedReader().use { it.readText() }
            parseJson(raw, ar).also { cached = ar to it }
        }
        return forPeriod(all, period)
    }

    /** Morning: Fajr <= now < Dhuhr -> 0; Evening: Asr <= now -> 1; else -1. */
    fun activePeriod(day: DayTimes, now: ZonedDateTime): Int = when {
        !now.isBefore(day.prayers[0]) && now.isBefore(day.prayers[1]) -> AdhkarPeriod.MORNING
        !now.isBefore(day.prayers[2]) -> AdhkarPeriod.EVENING
        else -> -1
    }

    fun completedItems(items: List<Dhikr>, counts: Map<String, Int>): Int =
        items.count { (counts[it.id] ?: 0) >= it.count }

    fun allComplete(items: List<Dhikr>, counts: Map<String, Int>): Boolean =
        items.isNotEmpty() && items.all { (counts[it.id] ?: 0) >= it.count }

    fun filledCounts(items: List<Dhikr>): Map<String, Int> =
        items.associate { it.id to it.count }

    fun parseCounts(raw: String): Map<String, Int> {
        if (raw.isBlank()) return emptyMap()
        return buildMap {
            for (part in raw.split(';')) {
                val eq = part.indexOf('=')
                if (eq <= 0) continue
                val n = part.substring(eq + 1).toIntOrNull() ?: continue
                if (n > 0) put(part.substring(0, eq), n)
            }
        }
    }

    fun encodeCounts(counts: Map<String, Int>): String =
        counts.entries.filter { it.value > 0 }.joinToString(";") { "${it.key}=${it.value}" }

    fun counts(ctx: Context, date: LocalDate, period: Int): Map<String, Int> =
        parseCounts(Prefs(ctx).adhkarProgress(date, period))

    fun tap(ctx: Context, date: LocalDate, period: Int, items: List<Dhikr>, id: String): Map<String, Int> =
        tap(AndroidAdhkarStore(ctx), date, period, items, id)

    fun markAllDone(ctx: Context, date: LocalDate, period: Int, items: List<Dhikr>): Map<String, Int> =
        markAllDone(AndroidAdhkarStore(ctx), date, period, items)

    fun resetAll(ctx: Context, date: LocalDate, period: Int): Map<String, Int> =
        resetAll(AndroidAdhkarStore(ctx), date, period)

    fun resetItem(ctx: Context, date: LocalDate, period: Int, id: String): Map<String, Int> =
        resetItem(AndroidAdhkarStore(ctx), date, period, id)

    internal fun tap(store: AdhkarStore, date: LocalDate, period: Int, items: List<Dhikr>, id: String): Map<String, Int> {
        val cur = parseCounts(store.progress(date, period))
        val target = items.firstOrNull { it.id == id }?.count ?: return cur
        val next = cur + (id to ((cur[id] ?: 0) + 1).coerceAtMost(target))
        store.setProgress(date, period, encodeCounts(next))
        if (allComplete(items, next)) store.setDone(date, period, true)
        return next
    }

    internal fun markAllDone(store: AdhkarStore, date: LocalDate, period: Int, items: List<Dhikr>): Map<String, Int> {
        val full = filledCounts(items)
        store.setProgress(date, period, encodeCounts(full))
        store.setDone(date, period, true)
        return full
    }

    internal fun resetAll(store: AdhkarStore, date: LocalDate, period: Int): Map<String, Int> {
        store.setProgress(date, period, "")
        return emptyMap()
    }

    internal fun resetItem(store: AdhkarStore, date: LocalDate, period: Int, id: String): Map<String, Int> {
        val next = parseCounts(store.progress(date, period)) - id
        store.setProgress(date, period, encodeCounts(next))
        return next
    }
}

private class JsonParser(private val s: String) {
    private var i = 0

    fun parse(): Any? {
        val v = value()
        ws()
        if (i != s.length) error("Trailing characters at $i")
        return v
    }

    private fun ws() { while (i < s.length && s[i].isWhitespace()) i++ }

    private fun expect(c: Char) {
        ws()
        if (i >= s.length || s[i] != c) error("Expected '$c' at $i")
        i++
    }

    private fun value(): Any? {
        ws()
        if (i >= s.length) error("Unexpected EOF")
        return when (s[i]) {
            '{' -> obj()
            '[' -> arr()
            '"' -> str()
            't' -> literal("true", true)
            'f' -> literal("false", false)
            'n' -> literal("null", null)
            '-', in '0'..'9' -> num()
            else -> error("Unexpected '${s[i]}' at $i")
        }
    }

    private fun obj(): Map<String, Any?> {
        expect('{'); ws()
        if (i < s.length && s[i] == '}') { i++; return emptyMap() }
        val out = LinkedHashMap<String, Any?>()
        while (true) {
            ws()
            val k = str()
            expect(':')
            out[k] = value()
            ws()
            if (i < s.length && s[i] == ',') { i++; continue }
            expect('}'); return out
        }
    }

    private fun arr(): List<Any?> {
        expect('['); ws()
        if (i < s.length && s[i] == ']') { i++; return emptyList() }
        val out = ArrayList<Any?>()
        while (true) {
            out += value()
            ws()
            if (i < s.length && s[i] == ',') { i++; continue }
            expect(']'); return out
        }
    }

    private fun str(): String {
        expect('"')
        val sb = StringBuilder()
        while (i < s.length) {
            when (val c = s[i++]) {
                '"' -> return sb.toString()
                '\\' -> {
                    if (i >= s.length) error("Unterminated escape")
                    when (val e = s[i++]) {
                        '"', '\\', '/' -> sb.append(e)
                        'b' -> sb.append('\b')
                        'f' -> sb.append('\u000C')
                        'n' -> sb.append('\n')
                        'r' -> sb.append('\r')
                        't' -> sb.append('\t')
                        'u' -> {
                            sb.append(s.substring(i, i + 4).toInt(16).toChar())
                            i += 4
                        }
                        else -> error("Unknown escape \\$e")
                    }
                }
                else -> sb.append(c)
            }
        }
        error("Unterminated string")
    }

    private fun literal(word: String, v: Any?): Any? {
        if (!s.startsWith(word, i)) error("Expected $word at $i")
        i += word.length
        return v
    }

    private fun num(): Number {
        val start = i
        if (s[i] == '-') i++
        while (i < s.length && s[i] in '0'..'9') i++
        val isFloat = i < s.length && (s[i] == '.' || s[i] == 'e' || s[i] == 'E')
        if (isFloat) {
            if (i < s.length && s[i] == '.') { i++; while (i < s.length && s[i] in '0'..'9') i++ }
            if (i < s.length && (s[i] == 'e' || s[i] == 'E')) {
                i++; if (i < s.length && (s[i] == '+' || s[i] == '-')) i++
                while (i < s.length && s[i] in '0'..'9') i++
            }
        }
        val raw = s.substring(start, i)
        return if (isFloat) raw.toDouble() else raw.toLong()
    }
}

// ---------- UI ----------

@Composable
fun AdhkarCard(day: DayTimes?, now: ZonedDateTime, version: Int, onOpen: (Int) -> Unit) {
    val ctx = LocalContext.current
    val db = remember { LogDb.get(ctx) }
    val today = now.toLocalDate()
    val ar = ctx.isArabic()
    val active = remember(day, now) { day?.let { Adhkar.activePeriod(it, now) } ?: -1 }
    val morningItems = remember(ar) { Adhkar.load(ctx, AdhkarPeriod.MORNING) }
    val eveningItems = remember(ar) { Adhkar.load(ctx, AdhkarPeriod.EVENING) }
    val morningCounts = remember(today, version) { Adhkar.counts(ctx, today, AdhkarPeriod.MORNING) }
    val eveningCounts = remember(today, version) { Adhkar.counts(ctx, today, AdhkarPeriod.EVENING) }
    val morningDone = remember(today, version) { db.adhkarDone(today, AdhkarPeriod.MORNING) || Adhkar.allComplete(morningItems, morningCounts) }
    val eveningDone = remember(today, version) { db.adhkarDone(today, AdhkarPeriod.EVENING) || Adhkar.allComplete(eveningItems, eveningCounts) }

    Card(shape = RoundedCornerShape(24.dp)) {
        Column(Modifier.padding(vertical = 8.dp)) {
            Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.adhkar_title), Modifier.weight(1f), style = MaterialTheme.typography.titleMedium)
                    Surface(
                        color = MaterialTheme.colorScheme.secondaryContainer,
                        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                        shape = RoundedCornerShape(50),
                    ) {
                        Row(
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(4.dp),
                        ) {
                            Icon(Icons.Outlined.Schedule, null, Modifier.size(14.dp))
                            Text(stringResource(R.string.adhkar_duration_badge), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
                Text(
                    stringResource(R.string.adhkar_benefits),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            HorizontalDivider(Modifier.padding(horizontal = 20.dp, vertical = 4.dp), color = MaterialTheme.colorScheme.outlineVariant)
            AdhkarPeriodRow(
                icon = Icons.Outlined.WbSunny,
                title = stringResource(R.string.adhkar_morning),
                window = stringResource(R.string.adhkar_morning_window),
                active = active == AdhkarPeriod.MORNING,
                done = morningDone,
                completed = Adhkar.completedItems(morningItems, morningCounts),
                total = morningItems.size,
                onClick = { onOpen(AdhkarPeriod.MORNING) },
            )
            AdhkarPeriodRow(
                icon = Icons.Outlined.NightsStay,
                title = stringResource(R.string.adhkar_evening),
                window = stringResource(R.string.adhkar_evening_window),
                active = active == AdhkarPeriod.EVENING,
                done = eveningDone,
                completed = Adhkar.completedItems(eveningItems, eveningCounts),
                total = eveningItems.size,
                onClick = { onOpen(AdhkarPeriod.EVENING) },
            )
        }
    }
}

@Composable
private fun AdhkarPeriodRow(
    icon: ImageVector,
    title: String,
    window: String,
    active: Boolean,
    done: Boolean,
    completed: Int,
    total: Int,
    onClick: () -> Unit,
) {
    val muted = MaterialTheme.colorScheme.onSurfaceVariant
    Row(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 8.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(if (active) MaterialTheme.colorScheme.secondaryContainer else Color.Transparent)
            .clickable(onClick = onClick)
            .heightIn(min = 64.dp)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .size(40.dp)
                .background(
                    if (done) MaterialTheme.colorScheme.primary.copy(alpha = 0.12f)
                    else MaterialTheme.colorScheme.surfaceVariant,
                    CircleShape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            Icon(icon, null, Modifier.size(20.dp), tint = if (done) MaterialTheme.colorScheme.primary else muted)
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = if (active) FontWeight.Medium else null)
                if (active) Box(Modifier.size(7.dp).background(NowGold, CircleShape))
            }
            Text(window, style = MaterialTheme.typography.bodySmall, color = muted)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            if (done) {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = stringResource(R.string.adhkar_done),
                    modifier = Modifier.size(22.dp),
                    tint = MaterialTheme.colorScheme.primary,
                )
            } else {
                Text(
                    stringResource(R.string.adhkar_progress, completed, total),
                    style = MaterialTheme.typography.labelLarge.merge(Tabular),
                    color = muted,
                )
            }
            Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null, tint = MaterialTheme.colorScheme.outline)
        }
    }
}

@Composable
fun AdhkarReader(period: Int, onBack: () -> Unit, onChanged: () -> Unit) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val today = remember { LocalDate.now() }
    val ar = ctx.isArabic()
    val items = remember(period, ar) { Adhkar.load(ctx, period) }
    var counts by remember(period, today) { mutableStateOf(Adhkar.counts(ctx, today, period)) }
    val doneItems = Adhkar.completedItems(items, counts)
    val allDone = Adhkar.allComplete(items, counts)
    val progress = if (items.isEmpty()) 0f else doneItems.toFloat() / items.size
    val titleRes = if (period == AdhkarPeriod.MORNING) R.string.adhkar_morning else R.string.adhkar_evening
    val windowRes = if (period == AdhkarPeriod.MORNING) R.string.adhkar_morning_window else R.string.adhkar_evening_window

    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        Row(Modifier.fillMaxWidth().padding(4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back)) }
            Column(Modifier.weight(1f)) {
                Text(stringResource(titleRes), style = MaterialTheme.typography.titleLarge)
                Text(
                    "${stringResource(windowRes)} · ${stringResource(R.string.adhkar_progress, doneItems, items.size)}",
                    style = MaterialTheme.typography.bodySmall.merge(Tabular),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (counts.isNotEmpty()) {
                IconButton(onClick = {
                    counts = Adhkar.resetAll(ctx, today, period)
                    onChanged()
                }) {
                    Icon(Icons.Outlined.Refresh, stringResource(R.string.adhkar_reset))
                }
            }
        }
        LinearProgressIndicator(
            progress = { progress },
            modifier = Modifier.fillMaxWidth().height(4.dp),
            trackColor = MaterialTheme.colorScheme.outlineVariant,
            strokeCap = StrokeCap.Round,
            gapSize = 0.dp,
            drawStopIndicator = {},
        )
        AnimatedVisibility(visible = allDone) {
            CompletionBanner(onReset = {
                counts = Adhkar.resetAll(ctx, today, period)
                onChanged()
            })
        }
        AdhkarList(
            items = items,
            counts = counts,
            onTap = { dhikr ->
                val prevCompleted = Adhkar.completedItems(items, counts)
                val next = Adhkar.tap(ctx, today, period, items, dhikr.id)
                counts = next
                if (Adhkar.completedItems(items, next) != prevCompleted) onChanged()
            },
            onResetItem = { dhikr ->
                counts = Adhkar.resetItem(ctx, today, period, dhikr.id)
                onChanged()
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
        )
    }
}

@Composable
private fun CompletionBanner(onReset: () -> Unit) {
    Card(
        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer),
    ) {
        Row(
            Modifier.padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(
                    stringResource(R.string.adhkar_complete_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
                Text(
                    stringResource(R.string.adhkar_complete_body),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                )
            }
            TextButton(onClick = onReset) { Text(stringResource(R.string.adhkar_reset)) }
        }
    }
}

@Composable
fun AdhkarList(
    items: List<Dhikr>,
    counts: Map<String, Int>,
    onTap: (Dhikr) -> Unit,
    onResetItem: (Dhikr) -> Unit,
    modifier: Modifier = Modifier,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
) {
    LazyColumn(
        modifier = modifier,
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        if (header != null) item(key = "header") { header() }
        itemsIndexed(items, key = { _, item -> item.id }) { index, item ->
            DhikrCard(
                index = index + 1,
                item = item,
                current = counts[item.id] ?: 0,
                onTap = { onTap(item) },
                onReset = { onResetItem(item) },
            )
        }
        if (footer != null) item(key = "footer") { footer() }
    }
}

@Composable
private fun DhikrCard(
    index: Int,
    item: Dhikr,
    current: Int,
    onTap: () -> Unit,
    onReset: () -> Unit,
) {
    val ctx = LocalContext.current
    val haptic = LocalHapticFeedback.current
    val ar = ctx.isArabic()
    val done = current >= item.count
    val fraction by animateFloatAsState(
        targetValue = (current.toFloat() / item.count.coerceAtLeast(1)).coerceIn(0f, 1f),
        label = "dhikr_progress",
    )

    Card(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest),
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(
                    Modifier.size(28.dp).background(MaterialTheme.colorScheme.secondaryContainer, CircleShape),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(
                        "$index",
                        style = MaterialTheme.typography.labelMedium.merge(Tabular),
                        color = MaterialTheme.colorScheme.onSecondaryContainer,
                    )
                }
                Surface(
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    shape = RoundedCornerShape(50),
                ) {
                    Text(
                        stringResource(R.string.adhkar_times, item.count),
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium.merge(Tabular),
                    )
                }
                Spacer(Modifier.weight(1f))
                if (done) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                        Icon(
                            Icons.Filled.CheckCircle,
                            contentDescription = stringResource(R.string.adhkar_done),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            stringResource(R.string.adhkar_done),
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
                if (current > 0) {
                    IconButton(onClick = onReset, modifier = Modifier.size(36.dp)) {
                        Icon(
                            Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.adhkar_reset),
                            modifier = Modifier.size(18.dp),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            Column(Modifier.alpha(if (done) 0.7f else 1f), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    item.arabic,
                    Modifier.fillMaxWidth(),
                    fontFamily = QuranFont,
                    fontSize = 22.sp,
                    lineHeight = 40.sp,
                    color = MaterialTheme.colorScheme.onSurface,
                    style = MaterialTheme.typography.bodyLarge.copy(
                        textDirection = TextDirection.Rtl,
                        textAlign = TextAlign.Start,
                    ),
                )
                if (!ar) {
                    if (item.translit.isNotBlank()) {
                        Text(
                            item.translit,
                            style = MaterialTheme.typography.bodyMedium,
                            fontWeight = FontWeight.Medium,
                            color = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                    if (item.translation.isNotBlank()) {
                        Text(
                            item.translation,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
                if (item.virtue.isNotBlank() || item.source.isNotBlank()) {
                    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                        if (item.virtue.isNotBlank()) {
                            Text(
                                item.virtue,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (item.source.isNotBlank()) {
                            Text(
                                item.source,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.outline,
                            )
                        }
                    }
                }
            }

            val btnBg = if (done) MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
            else MaterialTheme.colorScheme.secondaryContainer
            val btnFg = if (done) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSecondaryContainer
            val fillColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(14.dp))
                    .background(btnBg)
                    .clickable(enabled = !done, role = Role.Button) {
                        haptic.performHapticFeedback(
                            if (current + 1 >= item.count) HapticFeedbackType.LongPress
                            else HapticFeedbackType.TextHandleMove
                        )
                        onTap()
                    },
            ) {
                Canvas(Modifier.matchParentSize()) {
                    if (fraction > 0f && !done) {
                        val w = size.width * fraction
                        val x = if (layoutDirection == LayoutDirection.Rtl) size.width - w else 0f
                        drawRect(fillColor, topLeft = Offset(x, 0f), size = Size(w, size.height))
                    }
                }
                Row(
                    Modifier
                        .fillMaxWidth()
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    if (done) {
                        Icon(Icons.Filled.CheckCircle, null, Modifier.size(18.dp), tint = btnFg)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (item.count == 1) stringResource(R.string.adhkar_done)
                            else "${stringResource(R.string.adhkar_done)} · ${stringResource(R.string.adhkar_progress, item.count, item.count)}",
                            style = MaterialTheme.typography.titleSmall.merge(Tabular),
                            color = btnFg,
                        )
                    } else if (item.count == 1) {
                        Text(
                            stringResource(R.string.adhkar_mark_read),
                            style = MaterialTheme.typography.titleSmall,
                            color = btnFg,
                        )
                    } else {
                        val remaining = (item.count - current).coerceAtLeast(0)
                        Text(
                            "${stringResource(R.string.adhkar_progress, current, item.count)} · ${stringResource(R.string.adhkar_tap_left, remaining)}",
                            style = MaterialTheme.typography.titleSmall.merge(Tabular),
                            color = btnFg,
                        )
                    }
                }
            }
        }
    }
}
