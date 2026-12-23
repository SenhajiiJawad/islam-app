package com.jckfr.salah

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import androidx.activity.compose.BackHandler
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
import androidx.compose.foundation.lazy.itemsIndexed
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
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.time.LocalDate
import java.time.temporal.ChronoUnit

private data class PaperTheme(
    val id: Int,
    val labelAr: String,
    val labelEn: String,
    val bg: Color,
    val surface: Color,
    val text: Color,
    val muted: Color,
    val accent: Color,
    val divider: Color,
)

private val PAPER_THEMES = listOf(
    PaperTheme(
        id = 0,
        labelAr = "ذهبي",
        labelEn = "Cream",
        bg = Color(0xFFF6EBD3),
        surface = Color(0xFFEEE0C0),
        text = Color(0xFF2B2112),
        muted = Color(0xFF6B5838),
        accent = Color(0xFF8C621D),
        divider = Color(0xFFD8C59A),
    ),
    PaperTheme(
        id = 1,
        labelAr = "أبيض",
        labelEn = "White",
        bg = Color(0xFFFFFFFF),
        surface = Color(0xFFF4F6F5),
        text = Color(0xFF141816),
        muted = Color(0xFF5A6560),
        accent = Color(0xFF0E6B4F),
        divider = Color(0xFFE0E5E2),
    ),
    PaperTheme(
        id = 2,
        labelAr = "أزرق هادئ",
        labelEn = "Soft Blue",
        bg = Color(0xFFEAF2F8),
        surface = Color(0xFFDCE8F2),
        text = Color(0xFF132230),
        muted = Color(0xFF4C6478),
        accent = Color(0xFF1F5D8C),
        divider = Color(0xFFC5D8E8),
    ),
    PaperTheme(
        id = 3,
        labelAr = "زمردي ليلي",
        labelEn = "Dark Emerald",
        bg = Color(0xFF07130F),
        surface = Color(0xFF0D211A),
        text = Color(0xFFF3EFE2),
        muted = Color(0xFF9CB0A6),
        accent = Color(0xFFE6C15A),
        divider = Color(0xFF1A382D),
    ),
)

private fun loadPaperThemeIndex(ctx: Context): Int =
    ctx.getSharedPreferences("quran_paper", Context.MODE_PRIVATE).getInt("theme_idx", 0)
        .coerceIn(0, PAPER_THEMES.lastIndex)

private fun savePaperThemeIndex(ctx: Context, idx: Int) {
    ctx.getSharedPreferences("quran_paper", Context.MODE_PRIVATE).edit()
        .putInt("theme_idx", idx.coerceIn(0, PAPER_THEMES.lastIndex))
        .apply()
}

data class Chapter(
    val id: Int,
    val nameAr: String,
    val nameEn: String,
    val verses: Int,
    val revelation: String = "",
) {
    fun title(): String = nameAr
}

object QuranData {
    @Volatile
    private var cachedChapters: List<Chapter>? = null

    fun chapters(ctx: Context): List<Chapter> {
        cachedChapters?.let { return it }
        val loaded = runCatching {
            val raw = ctx.assets.open("quran/chapters.json").bufferedReader().use { it.readText() }
            val arr = JSONArray(raw)
            List(arr.length()) { i ->
                val o = arr.getJSONObject(i)
                Chapter(
                    id = o.optInt("id", i + 1),
                    nameAr = o.optString("name", o.optString("nameAr", "")),
                    nameEn = o.optString("transliteration", o.optString("nameEn", "")),
                    verses = o.optInt("total_verses", o.optInt("verses", 0)),
                    revelation = o.optString("type", ""),
                )
            }
        }.getOrDefault(emptyList())
        cachedChapters = loaded
        return loaded
    }

    fun surahAyahs(ctx: Context, surahId: Int): List<String> = runCatching {
        val raw = ctx.assets.open("quran/%03d.json".format(surahId)).bufferedReader().use { it.readText() }
        val arr = JSONArray(raw)
        List(arr.length()) { i -> arr.getString(i) }
    }.getOrDefault(emptyList())
}

object Khatm {
    const val MODE_TIME = 0
    const val MODE_RANDOM = 1
    const val TOTAL_VERSES = 6236

    fun index(surahId: Int, ayah: Int, versesPerSurah: IntArray): Int {
        var total = 0
        for (i in 0 until (surahId - 1).coerceIn(0, versesPerSurah.size)) {
            total += versesPerSurah[i]
        }
        return (total + (ayah - 1).coerceAtLeast(0)).coerceIn(0, TOTAL_VERSES - 1)
    }

    fun locate(globalIndex: Int, versesPerSurah: IntArray): Pair<Int, Int> {
        var rem = globalIndex.coerceIn(0, TOTAL_VERSES - 1)
        for (i in versesPerSurah.indices) {
            val count = versesPerSurah[i]
            if (rem < count) return (i + 1) to (rem + 1)
            rem -= count
        }
        return versesPerSurah.size to 1
    }

    fun readCount(ctx: Context): Int =
        ctx.getSharedPreferences("khatm", Context.MODE_PRIVATE).getInt("pos", 0)

    fun markRead(ctx: Context, p: Prefs, pos: Int): Int {
        val sp = ctx.getSharedPreferences("khatm", Context.MODE_PRIVATE)
        val next = maxOf(sp.getInt("pos", 0), pos.coerceIn(0, TOTAL_VERSES))
        sp.edit().putInt("pos", next).apply()
        return next
    }

    fun reset(ctx: Context) {
        ctx.getSharedPreferences("khatm", Context.MODE_PRIVATE).edit()
            .putInt("pos", 0)
            .putString("start", LocalDate.now().toString())
            .apply()
    }

    fun dailyTarget(ctx: Context, days: Int = 30): Int {
        val sp = ctx.getSharedPreferences("khatm", Context.MODE_PRIVATE)
        val start = runCatching { LocalDate.parse(sp.getString("start", "")) }.getOrElse {
            val now = LocalDate.now()
            sp.edit().putString("start", now.toString()).apply()
            now
        }
        val elapsed = ChronoUnit.DAYS.between(start, LocalDate.now()).toInt().coerceAtLeast(0)
        val remainingDays = (days - elapsed).coerceAtLeast(1)
        val remaining = (TOTAL_VERSES - readCount(ctx)).coerceAtLeast(0)
        return (remaining + remainingDays - 1) / remainingDays
    }
}

private fun percent(ctx: Context, pos: Int): String {
    val pct = ((pos.coerceIn(0, Khatm.TOTAL_VERSES) * 100f) / Khatm.TOTAL_VERSES).toInt()
    return "$pct%"
}

private fun ayahUrl(reciter: String, surahId: Int, ayah: Int): String =
    "https://everyayah.com/data/$reciter/%03d%03d.mp3".format(surahId, ayah)

@Composable
fun QuranScreen(p: Prefs) {
    val ctx = LocalContext.current
    val chapters = remember(ctx) { QuranData.chapters(ctx) }
    val verses = remember(chapters) { chapters.map { it.verses }.toIntArray() }
    var tab by remember { mutableIntStateOf(0) }
    var openChapter by remember { mutableStateOf<Int?>(null) }
    var openStartAyah by remember { mutableIntStateOf(1) }
    var openAutoPlay by remember { mutableStateOf(false) }
    var openKhatm by remember { mutableStateOf(false) }
    var khatmPos by remember { mutableIntStateOf(Khatm.readCount(ctx)) }
    var themeIdx by remember { mutableIntStateOf(loadPaperThemeIndex(ctx)) }

    val activeId = openChapter
    if (activeId != null && chapters.isNotEmpty()) {
        val chapter = chapters.firstOrNull { it.id == activeId } ?: chapters.first()
        QuranReader(
            p = p,
            c = chapter,
            chapters = chapters,
            verses = verses,
            startAyah = openStartAyah,
            autoPlayOnOpen = openAutoPlay,
            khatm = openKhatm,
            themeIdx = themeIdx,
            onThemeChange = { idx ->
                themeIdx = idx
                savePaperThemeIndex(ctx, idx)
            },
            onBack = {
                openChapter = null
                openAutoPlay = false
                khatmPos = Khatm.readCount(ctx)
            },
            onOpen = { nextId, autoPlay ->
                openChapter = nextId
                openStartAyah = 1
                openAutoPlay = autoPlay
            },
        )
        return
    }

    val isAr = ctx.isArabic()
    Column(Modifier.fillMaxSize().statusBarsPadding()) {
        PrimaryTabRow(selectedTabIndex = tab) {
            Tab(
                selected = tab == 0,
                onClick = { tab = 0 },
                text = { Text(if (isAr) "السور" else "Surahs") },
            )
            Tab(
                selected = tab == 1,
                onClick = {
                    tab = 1
                    khatmPos = Khatm.readCount(ctx)
                },
                text = { Text(if (isAr) "الختمة" else "Khatm") },
            )
        }

        if (tab == 0) {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(vertical = 8.dp),
            ) {
                items(chapters, key = { it.id }) { ch ->
                    ListItem(
                        headlineContent = {
                            Text(
                                text = "${ch.id}. ${ch.title()}",
                                style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onSurface,
                            )
                        },
                        supportingContent = {
                            Text(
                                text = buildString {
                                    if (ch.nameEn.isNotBlank()) append("${ch.nameEn} · ")
                                    append(pluralStringResource(R.plurals.ayahs, ch.verses, ch.verses))
                                },
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        },
                        colors = ListItemDefaults.colors(containerColor = Color.Transparent),
                        modifier = Modifier.clickable {
                            openChapter = ch.id
                            openStartAyah = 1
                            openAutoPlay = false
                            openKhatm = false
                        },
                    )
                    HorizontalDivider(modifier = Modifier.padding(horizontal = 16.dp))
                }
            }
        } else {
            val (nextSurah, nextAyah) = remember(khatmPos, verses) {
                if (verses.isNotEmpty()) Khatm.locate(khatmPos, verses) else 1 to 1
            }
            val progress = (khatmPos.toFloat() / Khatm.TOTAL_VERSES).coerceIn(0f, 1f)
            val daily = remember(khatmPos) { Khatm.dailyTarget(ctx, 30) }

            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(20.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(16.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(
                        modifier = Modifier.padding(20.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp),
                    ) {
                        Text(
                            text = if (isAr) "تقدم الختمة" else "Khatm Progress",
                            style = MaterialTheme.typography.titleLarge,
                        )
                        LinearProgressIndicator(
                            progress = { progress },
                            modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)),
                        )
                        Text(
                            text = "${percent(ctx, khatmPos)} (${khatmPos} / ${Khatm.TOTAL_VERSES})",
                            style = MaterialTheme.typography.bodyMedium,
                        )
                        Text(
                            text = if (isAr) "الورد اليومي المقترح: $daily آية" else "Daily target: $daily ayahs",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        Button(
                            onClick = {
                                openChapter = nextSurah
                                openStartAyah = nextAyah
                                openAutoPlay = false
                                openKhatm = true
                            },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = MaterialTheme.colorScheme.primary,
                                contentColor = MaterialTheme.colorScheme.onPrimary,
                            ),
                        ) {
                            Text(if (isAr) "متابعة القراءة" else "Continue Reading")
                        }
                        TextButton(
                            onClick = {
                                Khatm.reset(ctx)
                                khatmPos = 0
                            },
                            modifier = Modifier.align(Alignment.End),
                        ) {
                            Text(if (isAr) "إعادة البداية" else "Reset")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun QuranReader(
    p: Prefs,
    c: Chapter,
    chapters: List<Chapter>,
    verses: IntArray,
    startAyah: Int,
    autoPlayOnOpen: Boolean,
    khatm: Boolean,
    themeIdx: Int,
    onThemeChange: (Int) -> Unit,
    onBack: () -> Unit,
    onOpen: (Int, Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val isAr = ctx.isArabic()
    val paper = PAPER_THEMES[themeIdx.coerceIn(0, PAPER_THEMES.lastIndex)]
    val list = rememberLazyListState()
    var ayahs by remember(c.id) { mutableStateOf<List<String>?>(null) }
    var playing by remember(c.id) { mutableStateOf<Int?>(null) }
    var khatmPos by remember { mutableIntStateOf(Khatm.readCount(ctx)) }

    val audioAttrs = remember {
        AudioAttributes.Builder()
            .setUsage(AudioAttributes.USAGE_MEDIA)
            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
            .build()
    }
    var activePlayer by remember(c.id) { mutableStateOf(MediaPlayer()) }
    var nextPlayer by remember(c.id) { mutableStateOf<MediaPlayer?>(null) }
    var nextReadyFor by remember(c.id) { mutableIntStateOf(-1) }

    fun releaseNext() {
        runCatching { nextPlayer?.release() }
        nextPlayer = null
        nextReadyFor = -1
    }

    fun stopAll() {
        playing = null
        releaseNext()
        runCatching {
            if (activePlayer.isPlaying) activePlayer.stop()
            activePlayer.reset()
        }
    }

    fun preloadNext(nextAyah: Int) {
        if (nextAyah > c.verses) return
        releaseNext()
        val mp = MediaPlayer()
        nextPlayer = mp
        runCatching {
            mp.setAudioAttributes(audioAttrs)
            mp.setDataSource(ayahUrl(p.reciter, c.id, nextAyah))
            mp.setOnPreparedListener {
                if (nextPlayer === mp) nextReadyFor = nextAyah
            }
            mp.setOnErrorListener { _, _, _ ->
                if (nextPlayer === mp) releaseNext()
                true
            }
            mp.prepareAsync()
        }.onFailure {
            if (nextPlayer === mp) releaseNext()
        }
    }

    lateinit var playAyah: (Int) -> Unit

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
                activePlayer.setDataSource(ayahUrl(p.reciter, c.id, n))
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
            }.onFailure {
                playing = null
                Toast.makeText(ctx, ctx.getString(R.string.audio_error), Toast.LENGTH_SHORT).show()
            }
        }
    }

    BackHandler {
        stopAll()
        onBack()
    }

    DisposableEffect(c.id) {
        onDispose {
            releaseNext()
            runCatching { activePlayer.release() }
        }
    }

    LaunchedEffect(c.id) {
        ayahs = withContext(Dispatchers.IO) { QuranData.surahAyahs(ctx, c.id) }
    }

    LaunchedEffect(ayahs) {
        if (ayahs != null && startAyah > 1) list.scrollToItem(startAyah)
        if (ayahs != null && autoPlayOnOpen && playing == null) playAyah(1)
    }

    LaunchedEffect(playing) {
        playing?.let { list.animateScrollToItem(it) }
    }

    if (khatm) {
        LaunchedEffect(ayahs) {
            if (ayahs != null) {
                snapshotFlow { list.firstVisibleItemIndex }.collect {
                    khatmPos = Khatm.markRead(ctx, p, Khatm.index(c.id, it.coerceAtLeast(1), verses))
                }
            }
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(paper.bg)
            .statusBarsPadding(),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(onClick = {
                stopAll()
                onBack()
            }) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, stringResource(R.string.back), tint = paper.text)
            }
            Column(Modifier.weight(1f)) {
                Text(c.title(), style = MaterialTheme.typography.titleLarge, color = paper.text)
                Text(
                    text = if (khatm) {
                        stringResource(R.string.khatm_reading, percent(ctx, khatmPos.coerceAtLeast(0)))
                    } else {
                        pluralStringResource(R.plurals.ayahs, c.verses, c.verses)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = paper.muted,
                )
            }
            IconButton(onClick = {
                if (playing != null) stopAll() else playAyah(1)
            }) {
                Icon(
                    imageVector = if (playing != null) Icons.Filled.Stop else Icons.Filled.PlayArrow,
                    contentDescription = if (isAr) "تشغيل / إيقاف" else "Play / Stop",
                    tint = paper.accent,
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PAPER_THEMES.forEachIndexed { idx, theme ->
                val selected = idx == themeIdx
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier
                        .clip(RoundedCornerShape(20.dp))
                        .background(if (selected) paper.surface else Color.Transparent)
                        .border(
                            width = if (selected) 1.5.dp else 1.dp,
                            color = if (selected) paper.accent else paper.divider,
                            shape = RoundedCornerShape(20.dp),
                        )
                        .clickable { onThemeChange(idx) }
                        .padding(horizontal = 10.dp, vertical = 5.dp),
                ) {
                    Box(
                        modifier = Modifier
                            .size(14.dp)
                            .clip(CircleShape)
                            .background(theme.bg)
                            .border(1.dp, theme.accent, CircleShape),
                    )
                    Text(
                        text = if (isAr) theme.labelAr else theme.labelEn,
                        fontSize = 11.sp,
                        color = paper.text,
                    )
                }
            }
        }

        val loaded = ayahs
        if (loaded == null) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator(color = paper.accent)
            }
        } else {
            LazyColumn(
                state = list,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                item(key = "banner") {
                    MushafBanner(c = c, paper = paper)
                }

                itemsIndexed(loaded, key = { index, _ -> index + 1 }) { index, text ->
                    val ayahNum = index + 1
                    val isPlaying = playing == ayahNum
                    Surface(
                        color = if (isPlaying) paper.surface else Color.Transparent,
                        shape = RoundedCornerShape(14.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                if (isPlaying) stopAll() else playAyah(ayahNum)
                            },
                    ) {
                        Column(
                            modifier = Modifier.padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp),
                        ) {
                            Text(
                                text = "$text ﴿$ayahNum﴾",
                                fontFamily = QuranFont,
                                fontSize = 24.sp,
                                lineHeight = 46.sp,
                                color = paper.text,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth(),
                            )
                        }
                    }
                    HorizontalDivider(color = paper.divider.copy(alpha = 0.55f))
                }

                item(key = "nav") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 16.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        if (c.id > 1) {
                            TextButton(onClick = {
                                stopAll()
                                onOpen(c.id - 1, false)
                            }) {
                                Text(if (isAr) "السورة السابقة" else "Previous", color = paper.accent)
                            }
                        } else {
                            Box(Modifier.size(1.dp))
                        }
                        if (c.id < chapters.size) {
                            TextButton(onClick = {
                                stopAll()
                                onOpen(c.id + 1, false)
                            }) {
                                Text(if (isAr) "السورة التالية" else "Next", color = paper.accent)
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MushafBanner(c: Chapter, paper: PaperTheme) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(64.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(paper.surface),
            contentAlignment = Alignment.Center,
        ) {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val stroke = Stroke(width = 2.dp.toPx())
                drawRect(
                    color = paper.accent.copy(alpha = 0.7f),
                    topLeft = Offset(6.dp.toPx(), 6.dp.toPx()),
                    size = androidx.compose.ui.geometry.Size(
                        size.width - 12.dp.toPx(),
                        size.height - 12.dp.toPx(),
                    ),
                    style = stroke,
                )
            }
            Text(
                text = "سُورَةُ ${c.title()}",
                fontFamily = QuranFont,
                fontSize = 22.sp,
                fontWeight = FontWeight.Bold,
                color = paper.text,
            )
        }
        if (c.id != 1 && c.id != 9) {
            Text(
                text = "بِسْمِ ٱللَّهِ ٱلرَّحْمَـٰنِ ٱلرَّحِيمِ",
                fontFamily = QuranFont,
                fontSize = 22.sp,
                color = paper.accent,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}
