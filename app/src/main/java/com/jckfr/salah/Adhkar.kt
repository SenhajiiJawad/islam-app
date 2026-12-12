package com.jckfr.salah

import android.content.Context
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
