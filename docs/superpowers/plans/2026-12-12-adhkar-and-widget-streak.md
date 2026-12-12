# Morning & Evening Adhkar, Adhkar Phone Block, and Widget 7-Day Fix — Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Fix the home-screen widget's 7-day strip to exclude today, add complete bilingual Morning & Evening Adhkar with tap counters and upfront time/benefits, and add an optional Option-A Adhkar phone block in Onboarding, Settings, and `LockService`.

**Architecture:** Extend the existing single-package Kotlin/Compose Android app (`com.jckfr.salah`) with offline JSON content (`assets/adhkar.json`), a new `Adhkar.kt` module for pure window/progress logic and shared Compose UI, `LogDb` v3 + `Prefs` persistence, generalized `LockTarget` routing in `Lock.kt` and `Alarms.kt`, and UI integration in `Ui.kt`, `Onboarding.kt`, and `Settings.kt`.

**Tech Stack:** Kotlin, Jetpack Compose (Material 3), Android SQLiteOpenHelper, SharedPreferences, Android AccessibilityService overlay, JUnit 4 (`./gradlew testDebugUnitTest`).

**Spec:** [docs/superpowers/specs/2026-12-12-adhkar-and-widget-streak-design.md](../specs/2026-12-12-adhkar-and-widget-streak-design.md)

## Global Constraints
- Offline-first, zero new Gradle dependencies; keep all Kotlin code in package `com.jckfr.salah`.
- `LogDb` upgrades cleanly from version `2` to `3` with `CREATE TABLE IF NOT EXISTS` (no SQLite 3.24+ `UPSERT`).
- Exact key parity between `app/src/main/res/values/strings.xml` and `app/src/main/res/values-ar/strings.xml` (`ResourceArraysTest` enforces this).
- Never cover phone calls, keyguard/lockscreen, or emergency dialer; Prayer always takes priority over Adhkar.
- All pure logic (`PrayerWidget.lastSevenDays`, `Adhkar.activePeriod`, `Adhkar.forPeriod`, `Lock.activeTarget`, `Alarms.nextEvent`) must be JVM-testable without Android Context.

## Review Focus
1. **Morning/Evening wording leak or malformed `adhkar.json`:** Morning entries must never include evening Arabic wording (`أَمْسَيْنَا`/`أَمْسَيْتُ`/`أَمْسَى`), evening entries must never include morning wording (`أَصْبَحْنَا`/`أَصْبَحْتُ`/`أَصْبَحَ`), and every item must have `count >= 1`, unique `id`, and non-blank Arabic, transliteration, translation, virtue (`en`/`ar`), and source (`en`/`ar`). *(Pinned in Task 2)*
2. **Evening Adhkar preempting Maghrib/Isha `lockDelay` or snooze:** When `lockEnabled = true` and Maghrib or Isha is running and unlogged, `Lock.activeTarget` must return `null` (not `LockTarget.Adhkar`) during `lockDelay` or prayer snooze. *(Pinned in Task 3)*
3. **Midnight rollover & pre-Fajr silence:** `Adhkar.activePeriod` returns `-1` at `00:00` before Fajr and between Dhuhr and Asr; `Alarms.nextEvent` still schedules midnight so an active Evening Adhkar overlay dismisses at midnight. *(Pinned in Tasks 2 & 3)*
4. **Resetting a completed session inside an active window:** Resetting tap counts clears `Prefs` progress for voluntary re-reading without un-marking `LogDb.adhkarDone`, preventing `LockService` from re-locking on top of the app; tapping "I already said them" marks `LogDb` done and fills all item counts to target. *(Pinned in Task 2 & Task 4)*
5. **Adhkar-only lock (`lockEnabled = false`, `adhkarLockEnabled = true`):** `Lock.activeTarget` must activate Adhkar even when prayer lock is off; HomeScreen and Settings must show the Accessibility setup prompt and Settings must show "Remind me later" whenever `lockEnabled || adhkarLockEnabled`. *(Pinned in Task 3 & Task 5)*

---

### Task 1: Fix Widget 7-Day Streak Window

**Files:**
- Modify: `app/src/main/java/com/jckfr/salah/Widget.kt:81-88`
- Test: `app/src/test/java/com/jckfr/salah/StatsTest.kt`

**Interfaces:**
- Produces: `PrayerWidget.lastSevenDays(today: LocalDate): List<LocalDate>` (returns 7 dates `[today-7, ..., today-1]`, oldest first).

- [ ] **Step 1: Write the failing unit test in `StatsTest.kt`**

```kotlin
@Test fun widgetLastSevenDaysExcludesToday() {
    val days = PrayerWidget.lastSevenDays(today)
    assertEquals(7, days.size)
    assertEquals(today.minusDays(7), days.first())
    assertEquals(today.minusDays(1), days.last())
    assertEquals(false, today in days)
}
```

- [ ] **Step 2: Run unit tests to verify it fails**

Run: `cd salah && ./gradlew testDebugUnitTest --tests "com.jckfr.salah.StatsTest"`
Expected: FAIL (unresolved reference `lastSevenDays`).

- [ ] **Step 3: Implement `lastSevenDays` and update `PrayerWidget.views()` in `Widget.kt`**

Add `fun lastSevenDays(today: LocalDate): List<LocalDate> = (7 downTo 1).map { today.minusDays(it.toLong()) }` to `PrayerWidget.companion object`, and replace `today.minusDays((6 - d).toLong())` with `lastSevenDays(today)[d]` (updating the comment above the loop to note "Last seven completed days before today, oldest first").

- [ ] **Step 4: Run unit tests to verify pass**

Run: `cd salah && ./gradlew testDebugUnitTest --tests "com.jckfr.salah.StatsTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/jckfr/salah/Widget.kt app/src/test/java/com/jckfr/salah/StatsTest.kt
git commit -m "fix: show last 7 completed days before today on widget"
```

---

### Task 2: Bundle `adhkar.json`, Pure Adhkar Model, and `Data.kt` Persistence

**Files:**
- Create: `app/src/main/assets/adhkar.json`
- Create: `app/src/main/java/com/jckfr/salah/Adhkar.kt` (data model, JSON parser, period window rule, progress state helpers; Compose UI added in Task 4)
- Modify: `app/src/main/java/com/jckfr/salah/Data.kt` (`Prefs` adhkar fields + progress JSON map with stale-day pruning; `LogDb` v2 → v3 `adhkar` table)
- Create: `app/src/test/java/com/jckfr/salah/AdhkarTest.kt`

**Interfaces:**
- Produces in `Adhkar.kt`:
  - `object AdhkarPeriod { const val MORNING = 0; const val EVENING = 1 }`
  - `data class Dhikr(val id: String, val period: String, val count: Int, val arabic: String, val translit: String, val translation: String, val virtue: String, val source: String)`
  - `Adhkar.parseJson(raw: String, arabicUi: Boolean): List<Dhikr>`
  - `Adhkar.forPeriod(all: List<Dhikr>, period: Int): List<Dhikr>`
  - `Adhkar.load(ctx: Context, period: Int): List<Dhikr>`
  - `Adhkar.activePeriod(day: DayTimes, now: ZonedDateTime): Int` (Morning: `Fajr <= now < Dhuhr` → `0`; Evening: `Asr <= now` → `1`; else `-1`)
  - `Adhkar.completedItems(items: List<Dhikr>, counts: Map<String, Int>): Int`
  - `Adhkar.allComplete(items: List<Dhikr>, counts: Map<String, Int>): Boolean`
  - `Adhkar.filledCounts(items: List<Dhikr>): Map<String, Int>` (for "I already said them")
  - `Adhkar.parseCounts(raw: String): Map<String, Int>` / `Adhkar.encodeCounts(counts: Map<String, Int>): String`
  - `Adhkar.tap(ctx: Context, date: LocalDate, period: Int, items: List<Dhikr>, id: String): Map<String, Int>` (increments item up to `count`, persists to `Prefs`, marks `LogDb.setAdhkarDone(date, period, true)` if `allComplete`)
  - `Adhkar.markAllDone(ctx: Context, date: LocalDate, period: Int, items: List<Dhikr>): Map<String, Int>` (fills all item counts in `Prefs` and sets `LogDb.setAdhkarDone(date, period, true)`)
  - `Adhkar.resetAll(ctx: Context, date: LocalDate, period: Int): Map<String, Int>` (clears `Prefs` counts for voluntary re-reading; does NOT clear `LogDb.adhkarDone`)
  - `Adhkar.resetItem(ctx: Context, date: LocalDate, period: Int, id: String): Map<String, Int>` (removes/zeroes one item in `Prefs`; does NOT clear `LogDb.adhkarDone`)
- Produces in `Data.kt`:
  - `Prefs.adhkarLockEnabled: Boolean` (default `false`, key `"adhkar_lock"`)
  - `Prefs.adhkarSnoozeUntil: Long` (default `0L`, key `"adhkar_snooze_until"`)
  - `Prefs.adhkarProgress(date: LocalDate, period: Int): String` / `Prefs.setAdhkarProgress(date: LocalDate, period: Int, json: String)` (stores under `"adhkar_prog_${date}_$period"` and prunes any `"adhkar_prog_*"` keys whose date prefix != `date.toString()`)
  - `LogDb` version `3`: `CREATE TABLE IF NOT EXISTS adhkar(date TEXT NOT NULL, period INTEGER NOT NULL, PRIMARY KEY(date, period))`, `fun adhkarDone(date: LocalDate, period: Int): Boolean`, `fun setAdhkarDone(date: LocalDate, period: Int, done: Boolean)`

- [ ] **Step 1: Create `app/src/main/assets/adhkar.json`**

Write the complete authentic Morning & Evening Adhkar set (all 22 entries listed in the spec, with exact vocalized Arabic text, accurate morning vs evening variants for items 5, 6, 8, 9, 16, morning-only items 17–18, evening-only item 19, and authentic repeat counts including 3×, 4×, 10×, 100×, plus English transliteration, English translation, and bilingual `virtue` and `source`).

- [ ] **Step 2: Write failing unit tests in `app/src/test/java/com/jckfr/salah/AdhkarTest.kt`**

Test:
- `jsonAssetIsCompleteAndValid`: parses `File("src/main/assets/adhkar.json")` for both `arabicUi = false` and `arabicUi = true`; checks unique IDs, `period in setOf("both", "morning", "evening")`, `count >= 1`, non-blank `arabic`, `translit`, `translation`, `virtue`, `source`; checks both Morning and Evening lists have `>= 18` items and contain a `100`-count dhikr (`SubhanAllahi wa bihamdihi`).
- `morningAndEveningWordingsDoNotLeak`: asserts no item in `forPeriod(all, MORNING)` contains `"أَمْسَيْنَا"` or `"أَمْسَيْتُ"` or `"أَمْسَى"` in `arabic`, and no item in `forPeriod(all, EVENING)` contains `"أَصْبَحْنَا"` or `"أَصْبَحْتُ"` or `"أَصْبَحَ"` in `arabic`.
- `activePeriodMatchesWindows`: using a `DayTimes` (Fajr 05:00, Sunrise 06:30, Dhuhr 12:00, Asr 15:00, Maghrib 17:00, Isha 18:30), asserts `-1` at `00:00` and `04:59`, `MORNING` at `05:00`, `06:30`, `11:59`, `-1` at `12:00` and `14:59`, `EVENING` at `15:00`, `17:00`, `23:59`.
- `progressHelpersAndCountCodec`: tests `encodeCounts`/`parseCounts` round-trip, `completedItems`, `allComplete`, and `filledCounts`.

- [ ] **Step 3: Run unit tests to verify failure**

Run: `cd salah && ./gradlew testDebugUnitTest --tests "com.jckfr.salah.AdhkarTest"`
Expected: FAIL (unresolved `Adhkar` / `AdhkarPeriod`).

- [ ] **Step 4: Implement `Data.kt` persistence and `Adhkar.kt` pure model + state helpers**

Update `Data.kt` (`Prefs` + `LogDb` v3) and create `Adhkar.kt` with all signatures in the Interfaces block. Implement `Adhkar.parseJson` using a small pure-Kotlin JSON parser (no `org.json`, since `android.jar` stubs `org.json` in local JVM unit tests) and `parseCounts`/`encodeCounts` using simple `id=n` entries joined by `;` so both Android runtime and JVM `AdhkarTest` exercise the exact production code with zero new dependencies.
Also verify in `AdhkarTest` that `resetAll` / `resetItem` operate only on the counts map and never clear completion status, whereas `filledCounts` populates every item to its target `count`.

- [ ] **Step 5: Run unit tests to verify pass**

Run: `cd salah && ./gradlew testDebugUnitTest --tests "com.jckfr.salah.AdhkarTest"`
Expected: PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/assets/adhkar.json app/src/main/java/com/jckfr/salah/Adhkar.kt app/src/main/java/com/jckfr/salah/Data.kt app/src/test/java/com/jckfr/salah/AdhkarTest.kt
git commit -m "feat: add authentic morning/evening adhkar data, rules, and persistence"
```

---

### Task 3: Generalize Lock Priority Rules & Alarms for Adhkar Block

**Files:**
- Modify: `app/src/main/java/com/jckfr/salah/Lock.kt` (`LockTarget`, pure `Lock.activeTarget(...)`, `Lock.activeTarget(ctx)`)
- Modify: `app/src/main/java/com/jckfr/salah/Alarms.kt` (`Alarms.nextEvent` sunrise & adhkar snooze scheduling; `Alarms.schedule` passing `adhkarLockEnabled` & `adhkarSnoozeUntil`; `AlarmReceiver` calling `LockService.watch()` after `ACTION_MARK`)
- Modify: `app/src/test/java/com/jckfr/salah/LockRuleTest.kt`

**Interfaces:**
- Consumes: `AdhkarPeriod`, `Adhkar.activePeriod(day, now)`, `Prefs.adhkarLockEnabled`, `Prefs.adhkarSnoozeUntil`, `LogDb.adhkarDone(date, period)`.
- Produces:
  - `sealed interface LockTarget { data class Prayer(val index: Int) : LockTarget; data class Adhkar(val period: Int) : LockTarget }`
  - `Lock.activeTarget(day: DayTimes, now: ZonedDateTime, logged: IntArray, lockEnabled: Boolean, period: Boolean, lockDelay: Int, prayerSnoozed: Boolean, adhkarLockEnabled: Boolean, adhkarSnoozed: Boolean, morningDone: Boolean, eveningDone: Boolean): LockTarget?`
  - `Lock.activeTarget(ctx: Context): LockTarget?`
  - `Alarms.nextEvent(days: List<DayTimes>, now: ZonedDateTime, preMin: Int, lockDelayMin: Int, snoozeUntil: Long, readAt: Int = -1, adhkarLock: Boolean = false, adhkarSnoozeUntil: Long = 0L): Ev?`

- [ ] **Step 1: Add failing unit tests in `LockRuleTest.kt`**

Add tests pinning every rule and Review Focus item:
- `prayerTakesPriorityOverAdhkar`: at Fajr (`05:00`) with both enabled and unlogged, returns `LockTarget.Prayer(0)`; once Fajr is logged, returns `LockTarget.Adhkar(AdhkarPeriod.MORNING)`.
- `adhkarWaitsDuringActivePrayerDelayAndSnooze`: at `17:05` (Maghrib running, unlogged) with `lockDelay = 15`, returns `null` (not Evening Adhkar); at `17:20` with `prayerSnoozed = true` and Maghrib unlogged, returns `null` (not Evening Adhkar); same for Isha (`18:35` unlogged). Once Maghrib is logged (`17:20`), returns `LockTarget.Adhkar(AdhkarPeriod.EVENING)`.
- `morningAdhkarActivatesAfterSunriseEvenIfFajrUnlogged`: at `07:00` (after sunrise `06:30`, before Dhuhr `12:00`) with Fajr unlogged, returns `LockTarget.Adhkar(AdhkarPeriod.MORNING)`.
- `adhkarOnlyWorksWhenPrayerLockIsOff`: with `lockEnabled = false`, `adhkarLockEnabled = true`, at `05:05` with Fajr unlogged, returns `LockTarget.Adhkar(AdhkarPeriod.MORNING)`.
- `excusedModePausesPrayerButKeepsAdhkar`: with `period = true`, `lockEnabled = true`, `adhkarLockEnabled = true`, at `05:05`, returns `LockTarget.Adhkar(AdhkarPeriod.MORNING)`.
- `doneOrSnoozedAdhkarDoesNotLock`: when `morningDone = true` or `adhkarSnoozed = true`, returns `null`.
- `alarmsScheduleSunriseAndAdhkarSnooze`: `Alarms.nextEvent` with `adhkarLock = true` at `06:00` returns `Ev(at(6, 30), -1, Alarms.LOCK, date)`; with `adhkarSnoozeUntil = at(8, 10)` at `08:00` returns `Ev(at(8, 10), -1, Alarms.LOCK, date)`.

- [ ] **Step 2: Run unit tests to verify failure**

Run: `cd salah && ./gradlew testDebugUnitTest --tests "com.jckfr.salah.LockRuleTest"`
Expected: FAIL (unresolved `LockTarget` / `activeTarget`).

- [ ] **Step 3: Implement `Lock.activeTarget` in `Lock.kt` and update `Alarms.kt`**

Implement the exact 4-step resolution order from the spec in `Lock.activeTarget`, update `Alarms.nextEvent` and `Alarms.schedule`, and add `LockService.watch()` after `PrayerWidget.update(ctx)` in `AlarmReceiver.ACTION_MARK`. (Leave `LockService`'s UI overlay swap for Task 4 alongside `AdhkarLockScreen`, or update `LockService` to hold `shown: LockTarget?` once `AdhkarLockScreen` exists in Task 4 — keep Task 3 compiling cleanly by keeping `Lock.activePrayer(ctx)` delegating or intact.)

- [ ] **Step 4: Run unit tests to verify pass**

Run: `cd salah && ./gradlew testDebugUnitTest --tests "com.jckfr.salah.LockRuleTest"`
Expected: PASS.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/jckfr/salah/Lock.kt app/src/main/java/com/jckfr/salah/Alarms.kt app/src/test/java/com/jckfr/salah/LockRuleTest.kt
git commit -m "feat: add adhkar lock priority rules and alarm scheduling"
```

---

### Task 4: Bilingual Strings, Adhkar Reader UI, and Option-A `AdhkarLockScreen` Overlay

**Files:**
- Modify: `app/src/main/res/values/strings.xml`
- Modify: `app/src/main/res/values-ar/strings.xml`
- Modify: `app/src/main/java/com/jckfr/salah/Adhkar.kt` (add `AdhkarCard`, `AdhkarReader`, and shared `AdhkarList` composables)
- Modify: `app/src/main/java/com/jckfr/salah/Lock.kt` (upgrade `LockService` to track `shown: LockTarget?`, add `AdhkarLockScreen` composable)

**Interfaces:**
- Consumes: Task 2 (`Dhikr`, `AdhkarPeriod`, `Adhkar.load`, `Adhkar.tap`, `Adhkar.markAllDone`, `Adhkar.resetAll`, `Adhkar.resetItem`, `Adhkar.activePeriod`) and Task 3 (`LockTarget`, `Lock.activeTarget(ctx)`).
- Produces:
  - `@Composable fun AdhkarCard(day: DayTimes?, now: ZonedDateTime, version: Int, onOpen: (Int) -> Unit)`
  - `@Composable fun AdhkarReader(period: Int, onBack: () -> Unit, onChanged: () -> Unit)`
  - `@Composable fun AdhkarList(items: List<Dhikr>, counts: Map<String, Int>, onTap: (Dhikr) -> Unit, onResetItem: (Dhikr) -> Unit, modifier: Modifier = Modifier, header: (@Composable () -> Unit)? = null, footer: (@Composable () -> Unit)? = null)`

- [ ] **Step 1: Add all English and Arabic string keys to `values/strings.xml` and `values-ar/strings.xml`**

Add matching keys in both files for:
- Today card & reader: `adhkar_title`, `adhkar_duration_badge` (`~5 min` / `٥ دقائق فقط`), `adhkar_benefits` (short inspiring summary stating it only takes ~5 minutes and brings protection, peace of heart, and reward — better to do daily), `adhkar_morning`, `adhkar_evening`, `adhkar_morning_window` (`Fajr – Dhuhr · Best before sunrise`), `adhkar_evening_window` (`Asr – End of day · Best before Maghrib`), `adhkar_done`, `adhkar_progress` (`%1$d / %2$d`), `adhkar_tap_left` (`%1$d left` / plurals or formatted), `adhkar_mark_read`, `adhkar_complete_title`, `adhkar_complete_body`, `adhkar_reset`, `adhkar_times` (`%1$d×`).
- Lock overlay: `adhkar_lock_title_morning`, `adhkar_lock_title_evening`, `adhkar_lock_body`, `adhkar_already_said`.
- Onboarding & Settings: `ob_adhkar_title`, `ob_adhkar_body`, `ob_adhkar_on`, `ob_adhkar_enable`, `adhkar_block_toggle`, `adhkar_block_toggle_sub`, `block_setup_body_both` (or update `block_setup_body` cleanly so it covers prayer & adhkar when either is enabled).

- [ ] **Step 2: Run `ResourceArraysTest` to verify exact English/Arabic key parity**

Run: `cd salah && ./gradlew testDebugUnitTest --tests "com.jckfr.salah.ResourceArraysTest"`
Expected: PASS.

- [ ] **Step 3: Implement `AdhkarList`, `AdhkarReader`, and `AdhkarCard` in `Adhkar.kt`**

- `AdhkarCard`: Material 3 rounded `Card` (24.dp) matching Today's prayers card. Displays title + `~5 min` badge, the concise benefits/virtue copy outside, and two clickable rows (Morning & Evening) with active-window `NowGold` dot highlight, window subtitle, and `X / N` or green checkmark status.
- `AdhkarList`: `LazyColumn` rendering each `Dhikr` card with sequence index, repeat badge, `QuranFont` RTL Arabic text, English transliteration + translation (when `!ctx.isArabic()`), virtue + source, and a full-width tactile tap button showing `current / target` (or `Mark read` for `1×`) with progress bar fill, haptic feedback (`HapticFeedbackType.TextHandleMove` on tap, `HapticFeedbackType.LongPress` on completing an item), completed checkmark styling, and subtle per-item reset button.
- `AdhkarReader`: Full-screen scaffold with `BackHandler`, top bar (Back, title, `X / N`, linear progress bar, Reset icon), `AdhkarList`, and completion banner when all done. Uses `Adhkar.tap`, `Adhkar.resetAll`, `Adhkar.resetItem`.

- [ ] **Step 4: Wire `LockService` and `AdhkarLockScreen` in `Lock.kt`**

- Replace `shown: Int` with `shown: LockTarget?`, `refresh(): LockTarget?` calling `Lock.activeTarget(this)`, and `add(target: LockTarget)` branching to `LockScreen` or `AdhkarLockScreen`.
- `AdhkarLockScreen`: wrapped in `MaterialTheme(colorScheme = LockColors)` + `Surface`, top header (gold dot + Morning/Evening title + `~5 min` + linear progress bar), `Modifier.weight(1f)` `AdhkarList` calling `Adhkar.tap` (auto-dismissing via `onDone()` as soon as `Adhkar.allComplete` becomes true!), and bottom action column with *"I already said them"* (`Adhkar.markAllDone` + `onDone()`), *"Remind me in X minutes"* (`p.adhkarSnoozeUntil = now + p.snoozeMin * 60_000L`, `Alarms.schedule(ctx)`, `onLater()`), and *"Emergency call"*.

- [ ] **Step 5: Compile and run all unit tests**

Run: `cd salah && ./gradlew testDebugUnitTest assembleDebug`
Expected: BUILD SUCCESSFUL, all tests PASS.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/res/values/strings.xml app/src/main/res/values-ar/strings.xml app/src/main/java/com/jckfr/salah/Adhkar.kt app/src/main/java/com/jckfr/salah/Lock.kt
git commit -m "feat: add bilingual adhkar reader, today card, and adhkar lock overlay"
```

---

### Task 5: Wire Today Tab, Onboarding Step, and Settings Toggles

**Files:**
- Modify: `app/src/main/java/com/jckfr/salah/Ui.kt` (`HomeScreen`: `openAdhkar` state, `AdhkarCard`, Accessibility banner condition, `LockService.watch()` on prayer log)
- Modify: `app/src/main/java/com/jckfr/salah/Onboarding.kt` (7 steps; Step 4 Adhkar habit & block toggle with ~5 min time, benefits, toggle card, and inline `BlockSteps` if needed; Quran = Step 5, Widget = Step 6)
- Modify: `app/src/main/java/com/jckfr/salah/Settings.kt` (add `adhkarLockEnabled` toggle in `s_block`, update `blockReady` alert & `snoozeMin` visibility to `p.lockEnabled || p.adhkarLockEnabled`, call `LockService.watch()` on toggle)

**Interfaces:**
- Consumes: Task 4 (`AdhkarCard`, `AdhkarReader`) and Task 2 (`Prefs.adhkarLockEnabled`).

- [ ] **Step 1: Update `HomeScreen` in `Ui.kt`**

- Add `var openAdhkar by rememberSaveable { mutableIntStateOf(-1) }`. When `openAdhkar >= 0`, render `AdhkarReader(openAdhkar, onBack = { openAdhkar = -1; bump() }, onChanged = bump)` and return.
- Update Accessibility setup banner condition from `p.lockEnabled && !blockReady` to `(p.lockEnabled || p.adhkarLockEnabled) && !blockReady`.
- Place `if (date == today) AdhkarCard(todayTimes, now, version) { openAdhkar = it }` below the Today's prayers `Card`.
- In `LogSheet` callback, call `LockService.watch()` after `db.set(...)` + `bump()` so logging Fajr/Asr/Maghrib/Isha immediately updates the lock state.

- [ ] **Step 2: Add Onboarding Step 4 in `Onboarding.kt`**

- Change step count from `6` to `7` (progress bars `repeat(7)`):
  - Step 0: Welcome
  - Step 1: Location
  - Step 2: Adhan permission
  - Step 3: Prayer block
  - **Step 4: Morning & Evening Adhkar** — Badge (`Icons.Outlined.AutoAwesome` or `Icons.Outlined.WbTwilight`), Heading (`ob_adhkar_title`, `ob_adhkar_body` stating ~5 min, Fajr–Dhuhr & Asr–end of day, and benefits), interactive `Pace`-style toggle card for enabling/disabling `p.adhkarLockEnabled`, and when enabled: show `Done(ob_adhkar_on)` if `blockOn` else show `BlockSteps(ctx)`.
  - Step 5: Quran challenge (shifted from 4)
  - Step 6: Home screen widget (shifted from 5)
- Update `step` indices in the primary button and "Not now" button cleanly (including setting `p.adhkarLockEnabled = true` when tapping the primary button on Step 4 if not already enabled, or advancing if toggled).

- [ ] **Step 3: Update Settings in `Settings.kt`**

- Inside `Group(R.string.s_block)`:
  - Keep `Toggle(..., p.lockEnabled)` and call `LockService.watch()` on change.
  - Add `Toggle(Icons.Outlined.WbTwilight, stringResource(R.string.adhkar_block_toggle), stringResource(R.string.adhkar_block_toggle_sub), p.adhkarLockEnabled) { p.adhkarLockEnabled = it; bump(); LockService.watch() }`.
  - Show Accessibility setup alert when `(p.lockEnabled || p.adhkarLockEnabled) && !blockReady`.
  - Show "Block starts" (`delay`) when `p.lockEnabled`.
  - Show "Remind me later" (`snooze`) when `p.lockEnabled || p.adhkarLockEnabled`.

- [ ] **Step 4: Run full test suite and debug + release build verification**

Run: `cd salah && ./gradlew testDebugUnitTest assembleDebug`
Expected: All unit tests PASS (`KhatmTest`, `LockRuleTest`, `PrayerCalcTest`, `ResourceArraysTest`, `StatsTest`, `AdhkarTest`) and `assembleDebug` succeeds with zero warnings/errors in our changed files.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/jckfr/salah/Ui.kt app/src/main/java/com/jckfr/salah/Onboarding.kt app/src/main/java/com/jckfr/salah/Settings.kt
git commit -m "feat: integrate adhkar card, onboarding step, and settings toggle"
```
