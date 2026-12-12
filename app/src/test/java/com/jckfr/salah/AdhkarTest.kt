package com.jckfr.salah

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.ZonedDateTime

class AdhkarTest {
    private val date = LocalDate.of(2026, 12, 12)
    private fun at(h: Int, m: Int = 0) = ZonedDateTime.of(date.atTime(h, m), ZoneOffset.UTC)
    private val day = DayTimes(date, listOf(at(5), at(6, 30), at(12), at(15), at(17), at(18, 30)))

    private fun assetRaw(): String = File("src/main/assets/adhkar.json").readText()

    @Test fun jsonAssetIsCompleteAndValid() {
        val en = Adhkar.parseJson(assetRaw(), arabicUi = false)
        val ar = Adhkar.parseJson(assetRaw(), arabicUi = true)
        assertEquals(en.size, ar.size)
        assertEquals(27, en.size)
        assertEquals(en.size, en.map { it.id }.toSet().size)

        for (i in en.indices) {
            val e = en[i]
            val a = ar[i]
            assertEquals(e.id, a.id)
            assertFalse("id must not contain codec delimiters", '=' in e.id || ';' in e.id)
            assertTrue("unexpected period ${e.period}", e.period in setOf("both", "morning", "evening"))
            assertTrue("count >= 1 for ${e.id}", e.count >= 1)
            assertTrue(e.arabic.isNotBlank())
            assertTrue(e.translit.isNotBlank())
            assertTrue(e.translation.isNotBlank())
            assertTrue(e.virtue.isNotBlank())
            assertTrue(e.source.isNotBlank())
            assertTrue(a.virtue.isNotBlank())
            assertTrue(a.source.isNotBlank())
            assertFalse("bilingual virtue expected for ${e.id}", e.virtue == a.virtue)
            assertFalse("bilingual source expected for ${e.id}", e.source == a.source)
        }

        val morning = Adhkar.forPeriod(en, AdhkarPeriod.MORNING)
        val evening = Adhkar.forPeriod(en, AdhkarPeriod.EVENING)
        assertTrue("morning count ${morning.size}", morning.size >= 18)
        assertTrue("evening count ${evening.size}", evening.size >= 18)
        assertTrue(morning.any { it.count == 100 && it.id == "subhan_bihamdihi" })
        assertTrue(evening.any { it.count == 100 && it.id == "subhan_bihamdihi" })
        assertEquals(listOf("both", "morning").let { p -> en.filter { it.period in p }.map { it.id } }, morning.map { it.id })
        assertEquals(listOf("both", "evening").let { p -> en.filter { it.period in p }.map { it.id } }, evening.map { it.id })
    }

    @Test fun morningAndEveningWordingsDoNotLeak() {
        val all = Adhkar.parseJson(assetRaw(), arabicUi = false)
        val morning = Adhkar.forPeriod(all, AdhkarPeriod.MORNING)
        val evening = Adhkar.forPeriod(all, AdhkarPeriod.EVENING)

        val morningBika = morning.single { it.id == "bika_asbahna" }
        assertTrue(morningBika.arabic.startsWith("اللَّهُمَّ بِكَ أَصْبَحْنَا"))
        assertTrue(morningBika.arabic.endsWith("النُّشُورُ"))
        assertFalse(evening.any { it.id == "bika_asbahna" })

        val eveningBika = evening.single { it.id == "bika_amsayna" }
        assertTrue(eveningBika.arabic.startsWith("اللَّهُمَّ بِكَ أَمْسَيْنَا"))
        assertTrue(eveningBika.arabic.endsWith("الْمَصِيرُ"))
        assertFalse(morning.any { it.id == "bika_amsayna" })

        val eveningWords = listOf("أَمْسَيْنَا", "أَمْسَيْتُ", "أَمْسَى")
        for (item in morning) {
            if (item.id == "bika_asbahna") continue
            for (w in eveningWords) {
                assertFalse("Morning item ${item.id} leaked $w", w in item.arabic)
            }
        }

        val morningWords = listOf("أَصْبَحْنَا", "أَصْبَحْتُ", "أَصْبَحَ")
        for (item in evening) {
            if (item.id == "bika_amsayna") continue
            for (w in morningWords) {
                assertFalse("Evening item ${item.id} leaked $w", w in item.arabic)
            }
        }
    }

    @Test fun activePeriodMatchesWindows() {
        assertEquals(-1, Adhkar.activePeriod(day, at(0, 0)))
        assertEquals(-1, Adhkar.activePeriod(day, at(4, 59)))
        assertEquals(AdhkarPeriod.MORNING, Adhkar.activePeriod(day, at(5, 0)))
        assertEquals(AdhkarPeriod.MORNING, Adhkar.activePeriod(day, at(6, 30)))
        assertEquals(AdhkarPeriod.MORNING, Adhkar.activePeriod(day, at(11, 59)))
        assertEquals(-1, Adhkar.activePeriod(day, at(12, 0)))
        assertEquals(-1, Adhkar.activePeriod(day, at(14, 59)))
        assertEquals(AdhkarPeriod.EVENING, Adhkar.activePeriod(day, at(15, 0)))
        assertEquals(AdhkarPeriod.EVENING, Adhkar.activePeriod(day, at(17, 0)))
        assertEquals(AdhkarPeriod.EVENING, Adhkar.activePeriod(day, at(23, 59)))
    }

    @Test fun progressHelpersAndCountCodec() {
        val sample = listOf(
            Dhikr("a", "both", 1, "ar", "tr", "en", "v", "s"),
            Dhikr("b", "both", 3, "ar", "tr", "en", "v", "s"),
            Dhikr("c", "both", 10, "ar", "tr", "en", "v", "s"),
        )
        assertEquals(emptyMap<String, Int>(), Adhkar.parseCounts(""))
        assertEquals(mapOf("a" to 2), Adhkar.parseCounts("a=2;;bad;=1;z=0;x=-3;y=abc;"))
        assertEquals(emptyList<Dhikr>(), Adhkar.forPeriod(sample, -1))
        val counts = mapOf("a" to 1, "b" to 2, "c" to 10)
        val encoded = Adhkar.encodeCounts(counts)
        assertEquals(counts, Adhkar.parseCounts(encoded))
        assertEquals(2, Adhkar.completedItems(sample, counts))
        assertFalse(Adhkar.allComplete(sample, counts))

        val filled = Adhkar.filledCounts(sample)
        assertEquals(mapOf("a" to 1, "b" to 3, "c" to 10), filled)
        assertEquals(3, Adhkar.completedItems(sample, filled))
        assertTrue(Adhkar.allComplete(sample, filled))
    }

    @Test fun tapMarkAllDoneAndResetNeverClearsDoneStatus() {
        val items = listOf(
            Dhikr("one", "both", 1, "ar", "tr", "en", "v", "s"),
            Dhikr("two", "both", 2, "ar", "tr", "en", "v", "s"),
        )
        val progress = mutableMapOf<Pair<LocalDate, Int>, String>()
        val doneMap = mutableMapOf<Pair<LocalDate, Int>, Boolean>()
        val store = object : AdhkarStore {
            override fun progress(date: LocalDate, period: Int) = progress[date to period].orEmpty()
            override fun setProgress(date: LocalDate, period: Int, encoded: String) {
                progress[date to period] = encoded
            }
            override fun setDone(date: LocalDate, period: Int, done: Boolean) {
                doneMap[date to period] = done
            }
        }

        // Partial taps do not mark done yet
        var c = Adhkar.tap(store, date, AdhkarPeriod.MORNING, items, "two")
        assertEquals(mapOf("two" to 1), c)
        assertFalse(doneMap[date to AdhkarPeriod.MORNING] ?: false)

        // Tapping beyond target clamps at count
        c = Adhkar.tap(store, date, AdhkarPeriod.MORNING, items, "two")
        c = Adhkar.tap(store, date, AdhkarPeriod.MORNING, items, "two")
        assertEquals(mapOf("two" to 2), c)
        assertFalse(doneMap[date to AdhkarPeriod.MORNING] ?: false)

        // Completing final item marks done = true
        c = Adhkar.tap(store, date, AdhkarPeriod.MORNING, items, "one")
        assertEquals(mapOf("one" to 1, "two" to 2), c)
        assertTrue(doneMap[date to AdhkarPeriod.MORNING] == true)

        // Resetting one item clears only that item's count and preserves done = true
        c = Adhkar.resetItem(store, date, AdhkarPeriod.MORNING, "two")
        assertEquals(mapOf("one" to 1), c)
        assertTrue(doneMap[date to AdhkarPeriod.MORNING] == true)

        // Resetting all clears all counts and preserves done = true
        c = Adhkar.resetAll(store, date, AdhkarPeriod.MORNING)
        assertEquals(emptyMap<String, Int>(), c)
        assertEquals(emptyMap<String, Int>(), Adhkar.parseCounts(store.progress(date, AdhkarPeriod.MORNING)))
        assertTrue(doneMap[date to AdhkarPeriod.MORNING] == true)

        // markAllDone fills counts to target and sets done = true
        doneMap.clear()
        c = Adhkar.markAllDone(store, date, AdhkarPeriod.EVENING, items)
        assertEquals(Adhkar.filledCounts(items), c)
        assertTrue(doneMap[date to AdhkarPeriod.EVENING] == true)
    }
}
