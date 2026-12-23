package com.jckfr.salah

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.ListItem
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PrimaryTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.LocalDate

private data class PaperTheme(
    val bg: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val highlight: Color,
    val swatch: Color,
)

private val PAPER_THEMES = listOf(
    PaperTheme(
        bg = Color(0xFFF6EBD3),
        text = Color(0xFF2B2114),
        muted = Color(0xFF7A6848),
        accent = Color(0xFFB38B3F),
        highlight = Color(0xFFEAD9B3),
        swatch = Color(0xFFEAD39C),
    ),
    PaperTheme(
        bg = Color(0xFFFFFFFF),
        text = Color(0xFF1A1A1A),
        muted = Color(0xFF6B7280),
        accent = Color(0xFF9E7B2F),
        highlight = Color(0xFFF1F5F9),
        swatch = Color(0xFFFFFFFF),
    ),
    PaperTheme(
        bg = Color(0xFFEAF2F8),
        text = Color(0xFF102A43),
        muted = Color(0xFF486581),
        accent = Color(0xFF336699),
        highlight = Color(0xFFD6E6F2),
        swatch = Color(0xFF90BCE0),
    ),
    PaperTheme(
        bg = Color(0xFF07130F),
        text = Color(0xFFF3EFE6),
        muted = Color(0xFF9DB2AA),
        accent = Color(0xFFE6C15A),
        highlight = Color(0xFF122C23),
        swatch = Color(0xFF0B2E24),
    ),
)

@Composable
fun QuranScreen(p: Prefs, version: Int, bump: () -> Unit) {
    val ctx = LocalContext.current
    var openSurah by rememberSaveable { mutableIntStateOf(0) }
    var openAyah by rememberSaveable { mutableIntStateOf(1) }
    var khatmMode by rememberSaveable { mutableStateOf(false) }
    var autoPlayStart by rememberSaveable { mutableStateOf(false) }
    var paperIndex by rememberSaveable { mutableIntStateOf(0) }
    val chapters by produceState(emptyList<Chapter>()) { value = withContext(Dispatchers.IO) { Quran.chapters(ctx) } }
    val juz by produceState(emptyList<Juz>()) { value = withContext(Dispatchers.IO) { Quran.juz(ctx) } }
    val open = { s: Int, a: Int, khatm: Boolean, playNow: Boolean ->
        openSurah = s; openAyah = a; khatmMode = khatm; autoPlayStart = playNow
    }

    if (chapters.isEmpty()) { Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }; return }
    if (openSurah > 0) {
        key(openSurah) {
            Reader(
                p = p,
                chapters = chapters,
                surah = openSurah,
                startAyah = openAyah,
                khatm = khatmMode,
                autoPlayOnOpen = autoPlayStart,
                paperIndex = paperIndex,
                onPaperChange = { paperIndex = it },
                onOpen = { nextSurah, playNow -> open(nextSurah, 1, khatmMode, playNow) },
                onBack = { openSurah = 0; autoPlayStart = false; bump() },
            )
        }
        return
    }

    var tab by rememberSaveable { mutableIntStateOf(0) }
    LazyColumn(Modifier.fillMaxSize().statusBarsPadding(), contentPadding = PaddingValues(bottom = 16.dp)) {
        item { Text(stringResource(R.string.tab_quran), Modifier.padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 12.dp), style = MaterialTheme.typography.headlineMedium) }
        item { KhatmCard(p, version, chapters, juz, onRead = { s, a -> open(s, a, true, false) }, bump) }
        item {
            PrimaryTabRow(selectedTabIndex = tab, Modifier.padding(top = 16.dp), containerColor = MaterialTheme.colorScheme.surface) {
                Tab(tab == 0, { tab = 0 }, text = { Text(stringResource(R.string.surahs)) })
                Tab(tab == 1, { tab = 1 }, text = { Text(stringResource(R.string.juz)) })
            }
        }
        if (tab == 0) items(chapters, key = { it.id }) { c ->
            ListItem(
                leadingContent = { NumberBadge(c.id) },
                headlineContent = { Text(c.title()) },
                supportingContent = {
                    Text(stringResource(if (c.place == "Meccan") R.string.makki else R.string.madani) + " · " + pluralStringResource(R.plurals.ayahs, c.verses, c.verses))
                },
                trailingContent = { if (!ctx.isArabic()) Text(c.arabic, fontSize = 20.sp) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.clickable { open(c.id, 1, false, false) },
            )
        } else items(juz, key = { it.n }) { j ->
            ListItem(
                leadingContent = { NumberBadge(j.n) },
                headlineContent = { Text(stringResource(R.string.juz_n, j.n)) },
                supportingContent = { Text(stringResource(R.string.juz_starts, chapters[j.surah - 1].title(), j.surah, j.ayah)) },
                colors = ListItemDefaults.colors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.clickable { open(j.surah, j.ayah, false, false) },
            )
        }
    }
}

internal const val BISMILLAH = "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ"

@Composable
private fun Chapter.title() = if (LocalContext.current.isArabic()) arabic else name

@Composable
private fun NumberBadge(n: Int) = Box(
    Modifier.size(36.dp).background(MaterialTheme.colorScheme.surfaceVariant, CircleShape),
    contentAlignment = Alignment.Center,
) { Text("$n", style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant) }

@Composable
private fun KhatmCard(p: Prefs, version: Int, chapters: List<Chapter>, juz: List<Juz>, onRead: (Int, Int) -> Unit, bump: () -> Unit) {
    val ctx = LocalContext.current
    val verses = remember(chapters) { chapters.map { it.verses } }
    val starts = remember(juz, verses) { juz.map { Khatm.index(it.surah, it.ayah, verses) } }
    val reading = remember(version) { LogDb.get(ctx).reading() }
    val pos = p.khatmPos
    var days by remember { mutableIntStateOf(p.khatmDays) }

    Surface(Modifier.padding(horizontal = 16.dp).fillMaxWidth(), color = Hero, contentColor = OnHero, shape = RoundedCornerShape(28.dp)) {
        Column(Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                pos < 0 -> {
                    Text(stringResource(R.string.khatm_title), style = MaterialTheme.typography.headlineSmall)
                    Text(stringResource(R.string.khatm_intro), style = MaterialTheme.typography.bodyMedium, color = OnHeroMuted)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(30, 60, 90).forEach { d -> PaceChip(days == d, pluralStringResource(R.plurals.days, d, d)) { days = d } }
                    }
                    val goal = Khatm.dailyGoal(days)
                    Text(pluralStringResource(R.plurals.ayahs_a_day, goal, goal), style = MaterialTheme.typography.bodySmall, color = OnHeroMuted)
                    HeroButton(stringResource(R.string.khatm_start)) { p.khatmDays = days; p.khatmPos = 0; onRead(1, 1) }
                }
                pos >= Khatm.TOTAL -> {
                    Text(stringResource(R.string.khatm_done_title), style = MaterialTheme.typography.headlineSmall)
                    Text(pluralStringResource(R.plurals.khatm_done_body, p.khatmCount, p.khatmCount), style = MaterialTheme.typography.bodyMedium, color = OnHeroMuted)
                    JuzStrip(done = 30, current = -1)
                    HeroButton(stringResource(R.string.khatm_again)) { p.khatmPos = 0; bump() }
                }
                else -> {
                    val (s, a) = Khatm.locate(pos, verses)
                    val goal = Khatm.dailyGoal(p.khatmDays)
                    val today = reading[LocalDate.now()] ?: 0
                    val juzNow = Khatm.juz(pos, starts)
                    Row {
                        Text(percent(ctx, pos), Modifier.alignByBaseline(), style = MaterialTheme.typography.displayMedium.merge(Tabular))
                        Text(stringResource(R.string.khatm_juz, juzNow), Modifier.padding(start = 12.dp).alignByBaseline(),
                            style = MaterialTheme.typography.bodyLarge, color = OnHeroMuted)
                    }
                    JuzStrip(done = juzNow - 1, current = juzNow - 1)
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Row {
                            Text(stringResource(R.string.khatm_today), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge, color = OnHeroMuted)
                            Text(stringResource(R.string.of_n, today, goal), style = MaterialTheme.typography.labelLarge.merge(Tabular))
                        }
                        LinearProgressIndicator(
                            progress = { (today / goal.toFloat()).coerceAtMost(1f) }, Modifier.fillMaxWidth().height(6.dp),
                            color = NowGold, trackColor = OnHero.copy(alpha = 0.18f), strokeCap = StrokeCap.Round, gapSize = 0.dp, drawStopIndicator = {},
                        )
                    }
                    ReadingDays(reading, goal)
                    HeroButton(stringResource(R.string.khatm_continue, chapters[s - 1].title(), a)) { onRead(s, a) }
                    if (p.khatmCount > 0) Text(pluralStringResource(R.plurals.khatm_count, p.khatmCount, p.khatmCount),
                        style = MaterialTheme.typography.bodySmall, color = OnHeroMuted)
                }
            }
        }
    }
}

@Composable
private fun PaceChip(selected: Boolean, label: String, onClick: () -> Unit) = FilterChip(
    selected, onClick, label = { Text(label) },
    colors = FilterChipDefaults.filterChipColors(
        containerColor = Color.Transparent, labelColor = OnHero, selectedContainerColor = OnHero, selectedLabelColor = Hero,
    ),
    border = FilterChipDefaults.filterChipBorder(true, selected, borderColor = OnHero.copy(alpha = 0.4f), selectedBorderColor = Color.Transparent),
)

@Composable
private fun HeroButton(label: String, onClick: () -> Unit) = Button(
    onClick, Modifier.fillMaxWidth().height(52.dp),
    colors = ButtonDefaults.buttonColors(containerColor = OnHero, contentColor = Hero),
) { Text(label, style = MaterialTheme.typography.titleMedium) }

@Composable
private fun JuzStrip(done: Int, current: Int) {
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Canvas(Modifier.fillMaxWidth().height(8.dp)) {
        val gap = 3.dp.toPx()
        val w = (size.width - gap * 29) / 30
        for (i in 0 until 30) {
            val x = (if (rtl) 29 - i else i) * (w + gap)
            val c = when { i == current -> NowGold; i < done -> OnHero; else -> OnHero.copy(alpha = 0.18f) }
            drawRoundRect(c, Offset(x, 0f), Size(w, size.height), CornerRadius(2.dp.toPx()))
        }
    }
}

@Composable
private fun ReadingDays(reading: Map<LocalDate, Int>, goal: Int) {
    val today = LocalDate.now()
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(stringResource(R.string.khatm_last14), style = MaterialTheme.typography.labelLarge, color = OnHeroMuted)
        Canvas(Modifier.fillMaxWidth().height(40.dp)) {
            val gap = 6.dp.toPx()
            val w = (size.width - gap * 13) / 14
            for (i in 0 until 14) {
                val n = reading[today.minusDays((13 - i).toLong())] ?: 0
                val h = if (n == 0) 3.dp.toPx() else (n / goal.toFloat()).coerceIn(0.15f, 1f) * size.height
                val x = (if (rtl) 13 - i else i) * (w + gap)
                drawRoundRect(if (i == 13) NowGold else OnHero.copy(alpha = if (n == 0) 0.18f else 0.75f),
                    Offset(x, size.height - h), Size(w, h), CornerRadius(3.dp.toPx()))
            }
        }
    }
}

private fun percent(ctx: Context, pos: Int): String {
    val pct = pos * 100f / Khatm.TOTAL
    return if (pct < 10) "%.1f%%".format(ctx.appLocale(), pct) else "%d%%".format(ctx.appLocale(), pct.toInt())
}

@Composable
private fun Reader(
    p: Prefs,
    chapters: List<Chapter>,
    surah: Int,
    startAyah: Int,
    khatm: Boolean,
    autoPlayOnOpen: Boolean,
    paperIndex: Int,
    onPaperChange: (Int) -> Unit,
    onOpen: (Int, Boolean) -> Unit,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)
    val ctx = LocalContext.current
    val c = chapters[surah - 1]
    val verses = remember(chapters) { chapters.map { it.verses } }
    val arabicUi = ctx.isArabic()
    val paper = PAPER_THEMES[paperIndex.coerceIn(0, PAPER_THEMES.lastIndex)]
    val ayahs by produceState<List<Ayah>?>(null, c.id) { value = withContext(Dispatchers.IO) { Quran.ayahs(ctx, c.id) } }
    var playing by remember { mutableStateOf<Int?>(null) }
    var khatmPos by remember { mutableIntStateOf(p.khatmPos) }
    val list = rememberLazyListState()

    val audioAttrs = remember {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
    var activePlayer by remember { mutableStateOf(MediaPlayer()) }
    var nextPlayer by remember { mutableStateOf<MediaPlayer?>(null) }
    var nextReadyFor by remember { mutableIntStateOf(-1) }

    fun releaseNext() {
        runCatching { nextPlayer?.release() }
        nextPlayer = null
        nextReadyFor = -1
    }

    fun stopAll() {
        runCatching { activePlayer.reset() }
        releaseNext()
        playing = null
    }

    DisposableEffect(Unit) {
        onDispose {
            runCatching { activePlayer.release() }
            releaseNext()
        }
    }

    fun ayahUrl(s: Int, a: Int) = "https://everyayah.com/data/${p.reciter}/%03d%03d.mp3".format(s, a)

    lateinit var playAyah: (Int) -> Unit

    fun preloadNext(nextAyah: Int) {
        releaseNext()
        if (nextAyah > c.verses) return
        val mp = MediaPlayer()
        nextPlayer = mp
        runCatching {
            mp.setAudioAttributes(audioAttrs)
            mp.setDataSource(ayahUrl(c.id, nextAyah))
            mp.setOnPreparedListener {
                if (nextPlayer === mp) nextReadyFor = nextAyah
            }
            mp.setOnErrorListener { _, _, _ ->
                if (nextPlayer === mp) releaseNext()
                true
            }
            mp.prepareAsync()
        }
    }

    fun onAyahDone(finished: Int) {
        val next = finished + 1
        if (next > c.verses) {
            stopAll()
            if (c.id < chapters.size) {
                if (khatm) Khatm.markRead(ctx, p, Khatm.index(c.id, c.verses, verses) + 1)
                onOpen(c.id + 1, true)
            }
            return
        }
        val ready = nextPlayer
        if (ready != null && nextReadyFor == next) {
            val old = activePlayer
            activePlayer = ready
            nextPlayer = null
            nextReadyFor = -1
            runCatching { old.release() }
            playing = next
            ready.setOnCompletionListener { onAyahDone(next) }
            ready.start()
            preloadNext(next + 1)
        } else {
            playAyah(next)
        }
    }

    playAyah = { n ->
        releaseNext()
        runCatching { activePlayer.reset() }
        if (n > c.verses) {
            if (c.id < chapters.size) onOpen(c.id + 1, true) else playing = null
        } else {
            playing = n
            runCatching {
                activePlayer.setAudioAttributes(audioAttrs)
                activePlayer.setDataSource(ayahUrl(c.id, n))
                activePlayer.setOnPreparedListener {
                    it.start()
                    preloadNext(n + 1)
                }
                activePlayer.setOnCompletionListener { onAyahDone(n) }
                activePlayer.setOnErrorListener { _, _, _ ->
                    playing = null
                    Toast.makeText(ctx, ctx.getString(R.string.audio_error), Toast.LENGTH_SHORT).show()
                    true
                }
                activePlayer.prepareAsync()
            }
        }
    }

    LaunchedEffect(ayahs) {
        if (ayahs != null && startAyah > 1) list.scrollToItem(startAyah)
        if (ayahs != null && autoPlayOnOpen && playing == null) playAyah(1)
    }
    LaunchedEffect(playing) { playing?.let { list.animateScrollToItem(it) } }
    if (khatm) LaunchedEffect(ayahs) {
        if (ayahs != null) snapshotFlow { list.firstVisibleItemIndex }.collect {
            khatmPos = Khatm.markRead(ctx, p, Khatm.index(c.id, it.coerceAtLeast(1), verses))
        }
    }

    Column(Modifier.fillMaxSize().background(paper.bg).statusBarsPadding()) {
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = onBack) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = paper.text)
            }
            Column(Modifier.weight(1f)) {
                Text(c.title(), style = MaterialTheme.typography.titleLarge, color = paper.text)
                Text(
                    if (khatm) stringResource(R.string.khatm_reading, percent(ctx, khatmPos.coerceAtLeast(0)))
                    else pluralStringResource(R.plurals.ayahs,
