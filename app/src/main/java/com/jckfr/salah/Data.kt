package com.jckfr.salah

import android.content.ContentValues
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.database.sqlite.SQLiteOpenHelper
import org.json.JSONObject
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

// ---------- Settings ----------

class Prefs(ctx: Context) {
    val sp = ctx.applicationContext.getSharedPreferences("salah", Context.MODE_PRIVATE)

    private fun dbl(k: String) = if (sp.contains(k)) Double.fromBits(sp.getLong(k, 0)) else null
    var lat: Double? get() = dbl("lat"); set(v) = sp.edit().putLong("lat", v!!.toBits()).apply()
    var lng: Double? get() = dbl("lng"); set(v) = sp.edit().putLong("lng", v!!.toBits()).apply()
    var place: String get() = sp.getString("place", "") ?: ""; set(v) = sp.edit().putString("place", v).apply()
    /** The method picked in Settings; null = automatic, from the country of the location's time zone. */
    var methodChoice: Method?
        get() = runCatching { Method.valueOf(sp.getString("method", "")!!) }.getOrNull()
        set(v) = sp.edit().putString("method", v?.name ?: "").apply()
    val autoMethod: Method get() = Method.forRegion(runCatching { android.icu.util.TimeZone.getRegion(zoneId().id) }.getOrNull())
    val method: Method get() = methodChoice ?: autoMethod
    /** Minutes added to each of the five prayers, to match the local mosque's timetable. */
    fun adjust(i: Int) = sp.getInt("adjust_$i", 0)
    fun setAdjust(i: Int, min: Int) = sp.edit().putInt("adjust_$i", min).apply()
    var hanafi: Boolean get() = sp.getBoolean("hanafi", false); set(v) = sp.edit().putBoolean("hanafi", v).apply()
    /** "system" | "light" | "dark" */
    var theme: String get() = sp.getString("theme", "system")!!; set(v) = sp.edit().putString("theme", v).apply()
    /** Adhan sound: a res/raw name, "default" or "silent". */
    var sound: String
        get() = sp.getString("sound", null)?.takeIf { it in SOUNDS } ?: SOUNDS[0] // older builds shipped other recordings
        set(v) = sp.edit().putString("sound", v).apply()
    fun notify(i: Int) = sp.getBoolean("notify_$i", true)
    fun setNotify(i: Int, on: Boolean) = sp.edit().putBoolean("notify_$i", on).apply()
    /** Minutes before each prayer for a heads-up reminder; 0 = off. */
    var preReminder: Int get() = sp.getInt("pre_reminder", 0); set(v) = sp.edit().putInt("pre_reminder", v).apply()
    /** Menstruation / excused mode: prayers are logged as excused and nothing nags. */
    var period: Boolean get() = sp.getBoolean("period", false); set(v) = sp.edit().putBoolean("period", v).apply()
    var showPeriod: Boolean get() = sp.getBoolean("show_period", false); set(v) = sp.edit().putBoolean("show_period", v).apply()

    /** Block the phone at prayer time until the prayer is logged. */
    var lockEnabled: Boolean get() = sp.getBoolean("lock", true); set(v) = sp.edit().putBoolean("lock", v).apply()
    /** Minutes after the adhan before the block starts. */
    var lockDelay: Int get() = sp.getInt("lock_delay", 0); set(v) = sp.edit().putInt("lock_delay", v).apply()
    /** "Remind me later": the block stays away until this epoch millis. */
    var snoozeUntil: Long get() = sp.getLong("skip_until", 0); set(v) = sp.edit().putLong("skip_until", v).apply()
    var snoozeMin: Int get() = sp.getInt("snooze_min", 10); set(v) = sp.edit().putInt("snooze_min", v).apply()

    /** Block the phone during Morning/Evening Adhkar windows until completed or snoozed. */
    var adhkarLockEnabled: Boolean get() = sp.getBoolean("adhkar_lock", false); set(v) = sp.edit().putBoolean("adhkar_lock", v).apply()
    var adhkarSnoozeUntil: Long get() = sp.getLong("adhkar_snooze_until", 0); set(v) = sp.edit().putLong("adhkar_snooze_until", v).apply()

    /** Encoded tap counts for [date] and [period]; writing prunes stale dates. */
    fun adhkarProgress(date: LocalDate, period: Int): String = sp.getString("adhkar_prog_${date}_$period", "") ?: ""
    fun setAdhkarProgress(date: LocalDate, period: Int, json: String) {
        val todayPrefix = "adhkar_prog_${date}_"
        sp.edit().apply {
            for (k in sp.all.keys) {
                if (k.startsWith("adhkar_prog_") && !k.startsWith(todayPrefix)) remove(k)
            }
            if (json.isEmpty()) remove("adhkar_prog_${date}_$period") else putString("adhkar_prog_${date}_$period", json)
        }.apply()
    }

    /** "" follows the phone; "en" or "ar" overrides it. */
    var lang: String get() = sp.getString("lang", "")!!; set(v) = sp.edit().putString("lang", v).apply()
    /** Always-on notification with the next prayer. */
    var statusBar: Boolean get() = sp.getBoolean("status_bar", true); set(v) = sp.edit().putBoolean("status_bar", v).apply()
    var onboarded: Boolean get() = sp.getBoolean("onboarded", false); set(v) = sp.edit().putBoolean("onboarded", v).apply()

    /** Khatm (reading the whole Quran): ayahs read so far, 0..[Khatm.TOTAL]; -1 = none started. */
    var khatmPos: Int get() = sp.getInt("khatm_pos", -1); set(v) = sp.edit().putInt("khatm_pos", v).apply()
    var khatmDays: Int get() = sp.getInt("khatm_days", 30); set(v) = sp.edit().putInt("khatm_days", v).apply()
    var khatmCount: Int get() = sp.getInt("khatm_count", 0); set(v) = sp.edit().putInt("khatm_count", v).apply()
    /** Daily Quran reminder in minutes after midnight; -1 = off. */
    var readAt: Int get() = sp.getInt("read_at", 21 * 60); set(v) = sp.edit().putInt("read_at", v).apply()

    var reciter: String get() = sp.getString("reciter", RECITERS[0])!!; set(v) = sp.edit().putString("reciter", v).apply()

    /** Time zone id for the chosen location; blank = follow the device. */
    var zone: String get() = sp.getString("zone", "")!!; set(v) = sp.edit().putString("zone", v).apply()
    fun zoneId(): ZoneId = zone.takeIf { it.isNotBlank() }?.let { runCatching { ZoneId.of(it) }.getOrNull() } ?: ZoneId.systemDefault()

    /** True when the zone's UTC offset is far from what the longitude implies (e.g. a city searched abroad). */
    fun zoneLooksWrong(): Boolean {
        val offsetH = zoneId().rules.getOffset(java.time.Instant.now()).totalSeconds / 3600.0
        return kotlin.math.abs(offsetH - (lng ?: return false) / 15) > 3
    }

    fun day(date: LocalDate): DayTimes? {
        return PrayerCalc.compute(date, lat ?: return null, lng ?: return null, zoneId(), method, hanafi)?.shifted(IntArray(5, ::adjust))
    }

    /** Next prayer strictly after [now], looking into tomorrow. */
    fun next(now: ZonedDateTime): Pair<Int, ZonedDateTime>? {
        for (d in -1L..1L) { // yesterday: a high-latitude Isha can fall after midnight
            val times = day(now.toLocalDate().plusDays(d))?.prayers ?: continue
            times.withIndex().firstOrNull { it.value.isAfter(now) }?.let { return it.index to it.value }
        }
        return null
    }
}

/** everyayah.com folder names; display names are R.array.reciter_names, same order. */
val RECITERS = listOf(
    "Alafasy_128kbps", "Abdul_Basit_Murattal_192kbps", "Husary_128kbps",
    "Minshawy_Murattal_128kbps", "Saood_ash-Shuraym_128kbps", "Abdurrahmaan_As-Sudais_192kbps",
)

/** res/raw adhan names (Wikimedia Commons, CC BY-SA 4.0; see CREDITS.md), then "default" and "silent".
 *  Display names are R.array.sound_names, same order. */
val SOUNDS = listOf("adhan_azeez", "adhan_ramadan", "adhan_casablanca", "default", "silent")

// ---------- Prayer log ----------

object St { const val NONE = 0; const val ON_TIME = 1; const val LATE = 2; const val MISSED = 3; const val EXCUSED = 4 }
/** Late reasons are stored by index; their labels are R.array.late_reasons. */
const val LATE_REASON_COUNT = 6

class LogDb private constructor(ctx: Context) : SQLiteOpenHelper(ctx, "log.db", null, 3) {
    override fun onCreate(db: SQLiteDatabase) {
        db.execSQL("CREATE TABLE log(date TEXT NOT NULL, prayer INTEGER NOT NULL, status INTEGER NOT NULL, reason INTEGER, PRIMARY KEY(date, prayer))")
        onUpgrade(db, 1, 3)
    }
    override fun onUpgrade(db: SQLiteDatabase, old: Int, new: Int) {
        if (old < 2) db.execSQL("CREATE TABLE IF NOT EXISTS reading(date TEXT PRIMARY KEY, ayahs INTEGER NOT NULL)")
        if (old < 3) db.execSQL("CREATE TABLE IF NOT EXISTS adhkar(date TEXT NOT NULL, period INTEGER NOT NULL, PRIMARY KEY(date, period))")
    }

    fun adhkarDone(date: LocalDate, period: Int): Boolean =
        readableDatabase.rawQuery("SELECT 1 FROM adhkar WHERE date=? AND period=?", arrayOf(date.toString(), period.toString()))
            .use { it.moveToFirst() }

    fun setAdhkarDone(date: LocalDate, period: Int, done: Boolean) {
        if (done) {
            writableDatabase.insertWithOnConflict("adhkar", null, ContentValues().apply {
                put("date", date.toString()); put("period", period)
            }, SQLiteDatabase.CONFLICT_IGNORE)
        } else {
            writableDatabase.delete("adhkar", "date=? AND period=?", arrayOf(date.toString(), period.toString()))
        }
    }

    /** Ayahs read in the khatm per day. Insert-then-update because UPSERT needs SQLite 3.24 (Android 11). */
    fun addReading(date: LocalDate, n: Int) = writableDatabase.run {
        execSQL("INSERT OR IGNORE INTO reading(date, ayahs) VALUES(?, 0)", arrayOf(date.toString()))
        execSQL("UPDATE reading SET ayahs = ayahs + ? WHERE date = ?", arrayOf<Any>(n, date.toString()))
    }

    fun reading(): Map<LocalDate, Int> =
        readableDatabase.rawQuery("SELECT date, ayahs FROM reading", null).use {
            buildMap { while (it.moveToNext()) put(LocalDate.parse(it.getString(0)), it.getInt(1)) }
        }

    fun day(date: LocalDate): IntArray {
        val out = IntArray(5)
        readableDatabase.rawQuery("SELECT prayer, status FROM log WHERE date=?", arrayOf(date.toString())).use {
            while (it.moveToNext()) out[it.getInt(0)] = it.getInt(1)
        }
        return out
    }

    fun set(date: LocalDate, prayer: Int, status: Int, reason: Int? = null) {
        if (status == St.NONE) {
            writableDatabase.delete("log", "date=? AND prayer=?", arrayOf(date.toString(), prayer.toString()))
            return
        }
        writableDatabase.insertWithOnConflict("log", null, ContentValues().apply {
            put("date", date.toString()); put("prayer", prayer); put("status", status); put("reason", reason)
        }, SQLiteDatabase.CONFLICT_REPLACE)
    }

    /** Only fills a slot that is still empty (used by automatic excused logging). */
    fun setIfEmpty(date: LocalDate, prayer: Int, status: Int) {
        writableDatabase.insertWithOnConflict("log", null, ContentValues().apply {
            put("date", date.toString()); put("prayer", prayer); put("status", status)
        }, SQLiteDatabase.CONFLICT_IGNORE)
    }

    fun all(): Map<LocalDate, IntArray> {
        val out = HashMap<LocalDate, IntArray>()
        readableDatabase.rawQuery("SELECT date, prayer, status FROM log", null).use {
            while (it.moveToNext()) out.getOrPut(LocalDate.parse(it.getString(0))) { IntArray(5) }[it.getInt(1)] = it.getInt(2)
        }
        return out
    }

    /** Count per late-reason index. */
    fun reasons(): IntArray {
        val out = IntArray(LATE_REASON_COUNT)
        readableDatabase.rawQuery("SELECT reason, COUNT(*) FROM log WHERE reason IS NOT NULL GROUP BY reason", null).use {
            while (it.moveToNext()) it.getInt(0).takeIf { r -> r in out.indices }?.let { r -> out[r] = it.getInt(1) }
        }
        return out
    }

    companion object {
        @Volatile private var inst: LogDb? = null
        fun get(ctx: Context) = inst ?: synchronized(this) { inst ?: LogDb(ctx.applicationContext).also { inst = it } }
    }
}

object Stats {
    fun prayed(s: Int) = s == St.ON_TIME || s == St.LATE || s == St.EXCUSED
    fun done(s: IntArray) = s.all(::prayed)

    /** (current, best) streak of fully prayed days. An unfinished today doesn't break the streak. */
    fun streaks(log: Map<LocalDate, IntArray>, today: LocalDate): Pair<Int, Int> {
        var d = if (log[today]?.let(::done) == true) today else today.minusDays(1)
        var cur = 0
        while (log[d]?.let(::done) == true) { cur++; d = d.minusDays(1) }
        var best = 0; var run = 0; var prev: LocalDate? = null
        for ((day, s) in log.toSortedMap()) {
            if (!done(s)) { prev = null; continue }
            run = if (prev?.plusDays(1) == day) run + 1 else 1
            prev = day
            best = maxOf(best, run)
        }
        return cur to maxOf(best, cur)
    }
}

// ---------- Quran (bundled database, built by tools/build_data.py from Tanzil) ----------

data class Chapter(val id: Int, val name: String, val arabic: String, val place: String, val verses: Int, val bismillah: Boolean)
data class Ayah(val n: Int, val arabic: String, val translation: String)
data class Juz(val n: Int, val surah: Int, val ayah: Int)

object Quran {
    private var db: SQLiteDatabase? = null

    @Synchronized private fun db(ctx: Context): SQLiteDatabase = db ?: run {
        // Version in the file name so an app update with new data re-copies it; older copies are deleted.
        val f = File(ctx.noBackupFilesDir, "q2_quran.db")
        if (!f.exists()) {
            ctx.noBackupFilesDir.listFiles { x -> x.name.startsWith("q1_") }?.forEach { it.delete() }
            val tmp = File(f.path + ".tmp")
            ctx.assets.open("quran.db").use { i -> tmp.outputStream().use { i.copyTo(it) } }
            tmp.renameTo(f)
        }
        SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READONLY).also { db = it }
    }

    /** At-Tawbah has no Bismillah, and Al-Fatihah's is its first ayah. */
    fun chapters(ctx: Context): List<Chapter> =
        db(ctx).rawQuery("SELECT id, name_en, name_ar, revelation, verses FROM chapters ORDER BY id", null).use {
            buildList { while (it.moveToNext()) { val id = it.getInt(0); add(Chapter(id, it.getString(1), it.getString(2), it.getString(3), it.getInt(4), id != 1 && id != 9)) } }
        }

    fun juz(ctx: Context): List<Juz> =
        db(ctx).rawQuery("SELECT n, surah, ayah FROM juz ORDER BY n", null).use {
            buildList { while (it.moveToNext()) add(Juz(it.getInt(0), it.getInt(1), it.getInt(2))) }
        }

    fun ayahs(ctx: Context, surah: Int): List<Ayah> =
        db(ctx).rawQuery("SELECT ayah, text, translation FROM ayahs WHERE surah=? ORDER BY ayah", arrayOf(surah.toString())).use {
            buildList { while (it.moveToNext()) add(Ayah(it.getInt(0), it.getString(1), it.getString(2))) }
        }
}

/** Reading the whole Quran in order. Positions count ayahs from the start of Al-Fatihah. */
object Khatm {
    const val TOTAL = 6236

    fun dailyGoal(days: Int) = (TOTAL + days - 1) / days

    /** Ayahs gained moving from [old] to [new]; nothing when no khatm is running or when going back. */
    fun gain(old: Int, new: Int) = if (old < 0) 0 else (new.coerceAtMost(TOTAL) - old).coerceAtLeast(0)

    /** Ayahs before (surah, ayah), given each surah's ayah count. */
    fun index(surah: Int, ayah: Int, verses: List<Int>) = verses.take(surah - 1).sum() + ayah - 1

    /** The next ayah to read after [pos] ayahs, as (surah, ayah). */
    fun locate(pos: Int, verses: List<Int>): Pair<Int, Int> {
        var left = pos.coerceIn(0, TOTAL - 1)
        verses.forEachIndexed { i, n -> if (left < n) return (i + 1) to (left + 1); left -= n }
        return verses.size to verses.last()
    }

    /** Juz 1..30 that [pos] falls in, from each juz's starting position. */
    fun juz(pos: Int, starts: List<Int>) = starts.indexOfLast { it <= pos }.coerceAtLeast(0) + 1
}

// ---------- Language ----------

/** This context with the language chosen in Settings, or untouched when it follows the phone. */
fun Context.localized(): Context {
    val lang = getSharedPreferences("salah", Context.MODE_PRIVATE).getString("lang", "").orEmpty()
    if (lang.isEmpty()) return this
    val cfg = android.content.res.Configuration(resources.configuration).apply { setLocale(java.util.Locale(lang)) }
    return createConfigurationContext(cfg)
}

fun Context.appLocale(): java.util.Locale = resources.configuration.locales[0]

fun Context.isArabic() = appLocale().language == "ar"

fun Context.prayerName(i: Int): String = resources.getStringArray(R.array.prayers)[i]

// ---------- Lock screen content ----------

data class Dua(val arabic: String, val translit: String, val meaning: String, val source: String)
data class Quiz(val question: String, val options: List<String>, val answer: Int)

object LockContent {
    private fun json(ctx: Context, name: String) = JSONObject(ctx.assets.open(name).bufferedReader().use { it.readText() })
    private fun lang(ctx: Context) = if (ctx.isArabic()) "ar" else "en"

    fun duas(ctx: Context): List<Dua> = json(ctx, "lock_duas.json").getJSONArray("duas").let { a ->
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            Dua(o.getString("arabic"), o.getString("transliteration"),
                o.getJSONObject("translation").getString(lang(ctx)), o.getJSONObject("source").getString(lang(ctx)))
        }
    }

    fun quiz(ctx: Context): List<Quiz> = json(ctx, "lock_quiz.json").getJSONArray("questions").let { a ->
        List(a.length()) { i ->
            val o = a.getJSONObject(i)
            val opts = o.getJSONObject("options").getJSONArray(lang(ctx))
            Quiz(o.getJSONObject("question").getString(lang(ctx)), List(opts.length()) { opts.getString(it) }, o.getInt("answer"))
        }
    }
}
