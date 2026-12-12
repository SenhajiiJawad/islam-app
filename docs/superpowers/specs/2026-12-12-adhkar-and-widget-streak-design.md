# Morning & Evening Adhkar, Adhkar Phone Block, and Widget 7-Day Fix

## Intent & Why

Two improvements to help users build a consistent daily worship routine:

1. **Widget 7-day history fix:** The home-screen widget already displays today's five prayers in the middle row, so the bottom "Last 7 days" row should show the 7 completed days *before* today (`today - 7` through `yesterday`), not `today - 6` through `today`.
2. **Morning & Evening Adhkar (أذكار الصباح والمساء) as a daily habit:** Make the complete authentic Morning and Evening Adhkar effortless to recite every day in both Arabic and English, remove hesitation by showing upfront how brief they really are (~5 minutes) and their authentic virtues/benefits, and offer an optional phone block during their windows — just like the prayer block — so reciting them becomes automatic.

## Goals, Non-Goals, and Anti-Goals

### Goals
- Fix the widget's 7-day dot strip to cover `today - 7` through `today - 1` (oldest first).
- Bundle the complete, authentic Morning & Evening Adhkar offline in `app/src/main/assets/adhkar.json`, with full vocalized Arabic, English transliteration, English translation, concise virtue/benefit, and Hadith/Quran source in both Arabic and English.
- Place an inviting Adhkar card on the **Today** tab stating upfront that the full set takes ~5 minutes and summarizing why it is better to do them and their benefits, with Morning and Evening progress indicators that open the full reader.
- Provide an interactive Adhkar reader with a large, comfortable tap-counter button for repeatable sayings (3×, 4×, 7×, 10×, 100×) with haptic feedback and persisted daily progress.
- Support an optional **Adhkar phone block** inside `LockService` (Option A): renders the interactive Adhkar reader directly inside the accessibility overlay so finishing unlocks the phone, alongside *I already said them*, *Remind me in X min*, and *Emergency call*.
- Enforce accurate time windows: **Morning = Fajr → Dhuhr** (noting before sunrise is best) and **Evening = Asr → end of day / midnight** (noting before Maghrib is best).
- Expose the Adhkar block toggle on both **Onboarding** and **Settings**, sharing the existing Accessibility service and snooze duration.
- Maintain complete Arabic and English parity (`values/strings.xml` and `values-ar/strings.xml`), passing `ResourceArraysTest` and new JVM unit tests.

### Non-Goals
- Audio playback/streaming for Adhkar (offline text + tap counter only).
- User-customizable adhkar lists or custom adhkar start/end clocks outside the prayer-anchored windows.
- Adding a 6th bottom navigation tab (the bottom bar remains 5 tabs).
- Adding Adhkar charts/streaks to the Progress tab (completion is stored per date in `LogDb` so Progress charts can be added later without schema migration).

### Anti-Goals
- Never block over phone calls, the system lock screen, or the emergency dialer.
- Never preempt or interrupt an active Prayer block at Fajr or Asr — Salah always goes first.
- Never lose partial tap progress when switching between the Adhkar block overlay and the Today tab.
- Never display Morning Arabic wording (e.g. أصبحنا) in Evening Adhkar or Evening wording (أمسينا) in Morning Adhkar.

## Constraints

- **Offline-first, zero new dependencies:** Follow the existing compact single-package Kotlin/Compose architecture (`com.jckfr.salah`).
- **SQLite compatibility:** `LogDb` bumps from version `2` to `3` using standard `CREATE TABLE IF NOT EXISTS` (no SQLite 3.24+ UPSERT).
- **Resource parity:** Every new string/plural key must exist in both `values/strings.xml` and `values-ar/strings.xml`.
- **Testable pure rules:** Widget date window, Adhkar active period, Lock target selection, and Alarm event scheduling must be pure JVM-testable functions.

## Approaches Considered

### Approach 1 — Interactive Adhkar directly inside the block overlay (Chosen: Option A)
`LockService` renders `AdhkarLockScreen` in its existing `TYPE_ACCESSIBILITY_OVERLAY` `ComposeView`, reusing the exact same Adhkar reader list and persisted daily progress as the Today tab. Finishing the final dhikr marks the session done and removes the overlay immediately.
- **Pros:** Zero app-switching friction; impossible to wander into other tabs inside Salah; matches how `LockScreen` already works for prayers.
- **Cons:** Overlay handles full scrollable list + tap buttons (already proven viable by `LockScreen`'s scrollable Compose card).

### Approach 2 — Gatekeeper overlay that opens Salah (Option B)
The overlay shows a prompt ("Time for Morning Adhkar") with a button that opens the Salah app and temporarily whitelists Salah while blocking other apps.
- **Pros:** Reuses the main Activity window.
- **Cons:** Complex foreground-package whitelisting edge cases; users can switch tabs inside Salah to bypass; extra tap friction.

**Decision:** The user selected **Option A**.

## Detailed Design

### 1. Widget 7-Day Streak Fix ([Widget.kt](file:///home/jckfr/Projects/prayerapp/salah/app/src/main/java/com/jckfr/salah/Widget.kt))
- Add a pure helper `PrayerWidget.lastSevenDays(today: LocalDate): List<LocalDate> = (7 downTo 1).map { today.minusDays(it.toLong()) }` (returns `[today-7, today-6, ..., today-1]`).
- Replace `today.minusDays((6 - d).toLong())` with `lastSevenDays(today)[d]`.
- Keep the existing gold (`n == 5`) and cream alpha scaling untouched.
- Add unit test in `StatsTest.kt` (or `WidgetTest.kt`) verifying `lastSevenDays` returns 7 dates in oldest-first order ending at `today.minusDays(1)` and excluding `today`.

### 2. Adhkar Data Model & Content ([assets/adhkar.json](file:///home/jckfr/Projects/prayerapp/salah/app/src/main/assets/adhkar.json), `Adhkar.kt`, [Data.kt](file:///home/jckfr/Projects/prayerapp/salah/app/src/main/java/com/jckfr/salah/Data.kt))

#### Content (`assets/adhkar.json`)
A curated, complete authentic Morning & Evening Adhkar set from Hisn al-Muslim / authentic Sunnah in traditional order:
1. Ayat al-Kursi (2:255) — 1× (both)
2. Surah Al-Ikhlas — 3× (both)
3. Surah Al-Falaq — 3× (both)
4. Surah An-Nas — 3× (both)
5. *Asbahna wa asbahal-mulku lillah...* (morning) / *Amsayna wa amsal-mulku lillah...* (evening) — 1×
6. *Allahumma bika asbahna...* (morning) / *Allahumma bika amsayna...* (evening) — 1×
7. Sayyid al-Istighfar (*Allahumma anta Rabbi la ilaha illa anta...*) — 1× (both)
8. *Allahumma inni asbahtu/amsaytu ushhiduka...* — 4× (morning / evening variants)
9. *Allahumma ma asbaha/amsa bi min ni'mah...* — 1× (morning / evening variants)
10. *Allahumma 'afini fi badani...* — 3× (both)
11. *Allahumma inni as'alukal-'afwa wal-'afiyah...* — 1× (both)
12. *Allahumma 'alimal-ghaybi wash-shahadah...* — 1× (both)
13. *Bismillahilladhi la yadurru ma'asmihi shay'un...* — 3× (both)
14. *Raditu billahi Rabban...* — 3× (both)
15. *Ya Hayyu ya Qayyum birahmatika astaghith...* — 1× (both)
16. *Asbahna/Amsayna 'ala fitratil-Islam...* — 1× (morning / evening variants)
17. *SubhanAllahi wa bihamdihi: 'adada khalqihi...* — 3× (morning only)
18. *Allahumma inni as'aluka 'ilman nafi'an...* — 1× (morning only)
19. *A'udhu bikalimatillahit-tammati min sharri ma khalaq* — 3× (evening only)
20. *SubhanAllahi wa bihamdihi* — 100× (both)
21. *La ilaha illallahu wahdahu la sharika lah...* — 10× (both)
22. Salawat (*Allahumma salli wa sallim 'ala nabiyyina Muhammad*) — 10× (both)

JSON schema per item:
```json
{
  "id": "kursi",
  "period": "both",
  "count": 1,
  "arabic": "...",
  "transliteration": "...",
  "translation": "...",
  "virtue": { "en": "...", "ar": "..." },
  "source": { "en": "...", "ar": "..." }
}
```
(`period` is `"both"`, `"morning"`, or `"evening"`. Morning returns `"both"` + `"morning"` in order; Evening returns `"both"` + `"evening"` in order.)

#### Persistence (`Data.kt`)
- **Daily completion history (`LogDb` v3):**
  ```sql
  CREATE TABLE IF NOT EXISTS adhkar(date TEXT NOT NULL, period INTEGER NOT NULL, PRIMARY KEY(date, period))
  ```
  where `period`: `AdhkarPeriod.MORNING = 0`, `AdhkarPeriod.EVENING = 1`.
  Methods: `adhkarDone(date: LocalDate, period: Int): Boolean`, `setAdhkarDone(date: LocalDate, period: Int, done: Boolean)`.
- **In-progress tap counts for today (`Prefs`):**
  Stored in `SharedPreferences` keyed by `adhkar_prog_<yyyy-MM-dd>_<period>` as a compact JSON map `{"id": count}` (automatically pruned for dates other than today). Tapping 100× is instant without SQLite churn, and the overlay and Today tab stay 100% in sync.
- **New `Prefs` fields:**
  - `adhkarLockEnabled: Boolean` (default `false` so existing upgraders aren't surprised by a new lock; Onboarding invites new users to enable it).
  - `adhkarSnoozeUntil: Long` (default `0L`, separate from prayer `snoozeUntil`).

### 3. Time Windows, Lock Priority, and Alarms (`Adhkar.kt`, `Lock.kt`, `Alarms.kt`)

#### Time windows (pure function `Adhkar.activePeriod(day: DayTimes, now: ZonedDateTime): Int`)
- **Morning (`0`):** `!now.isBefore(day.prayers[0]) && now.isBefore(day.prayers[1])` (Fajr ≤ now < Dhuhr).
- **Evening (`1`):** `!now.isBefore(day.prayers[2])` (Asr ≤ now until end of day, i.e., midnight when `date` rolls over).
- Otherwise `-1` (before Fajr, and between Dhuhr and Asr).

#### Block target resolution (pure function `Lock.activeTarget(...)`)
Introduce:
```kotlin
sealed interface LockTarget {
    data class Prayer(val index: Int) : LockTarget
    data class Adhkar(val period: Int) : LockTarget
}
```
Resolution order:
1. **Prayer first:** If `lockEnabled && !period && nowMs >= snoozeUntil`, check `Lock.activeIndex(day, now, logged, lockDelay)`. If `>= 0` → `LockTarget.Prayer(i)`.
2. **Wait for any active unlogged prayer before Adhkar (Builder's call):** If `lockEnabled && !period`, and *any* prayer is currently running and unlogged (`val cur = day.current(now); cur >= 0 && logged[cur] == St.NONE`), return `null`. This guarantees Evening Adhkar never interrupts Maghrib or Isha during `lockDelay` or right after snoozing a prayer block (and likewise for Fajr/Asr). Once the active prayer is logged (or Fajr ends at sunrise), Adhkar activates cleanly.
3. **Adhkar block:** If `adhkarLockEnabled && nowMs >= adhkarSnoozeUntil`, check `Adhkar.activePeriod(day, now)`. If `p >= 0 && !adhkarDone(day.date, p)` → `LockTarget.Adhkar(p)`.
4. Otherwise `null`.

> **Builder's call — Excused / menstruation mode:** Unlike Salah, reciting Morning & Evening Adhkar is still encouraged during menstruation, so `p.period` pauses the *Prayer* block as before while leaving the *Adhkar* block active if the user enabled it. (Easy to toggle if the user prefers excused mode to pause Adhkar too.)

#### State contract for "I already said them" and Reset (Builder's call)
- **"I already said them"** sets `LogDb.setAdhkarDone(today, period, true)` **and** fills all item counts for that period to their target in `Prefs`, so opening that session from the Today tab consistently shows `N / N` completed rather than partial counts beside a done banner.
- **Reset (full session or single item)** resets tap counts in `Prefs` for voluntary re-reading, **without** clearing `LogDb.adhkarDone` once today's session is already complete — so re-reading from the Today tab never unexpectedly re-triggers the phone block overlay on top of the app.

#### `LockService` & `Alarms` integration
- `LockService` tracks `shown: LockTarget?` instead of `Int`, showing `LockScreen` for `LockTarget.Prayer` and `AdhkarLockScreen` for `LockTarget.Adhkar`.
- `Alarms.nextEvent` gains optional `adhkarLock: Boolean` and `adhkarSnoozeUntil: Long`:
  - Schedules `Alarms.LOCK` at `day.sunrise` (so if Fajr wasn't logged and sunrise passes, Morning Adhkar block triggers), `day.prayers[3]` (already scheduled as `ADHAN`, triggers `LockService.watch()`), and `adhkarSnoozeUntil`.
- Logging a prayer via `HomeScreen` or `AlarmReceiver.ACTION_MARK` calls `LockService.watch()` so logging Fajr or Asr transitions cleanly to Morning/Evening Adhkar when enabled.

### 4. UI Design

#### Today Tab Card ([Ui.kt](file:///home/jckfr/Projects/prayerapp/salah/app/src/main/java/com/jckfr/salah/Ui.kt))
Shown below Today's prayers card (when viewing today):
- **Header:** "Morning & Evening Adhkar" (أذكار الصباح والمساء) + pill badge **"~5 min"** ("٥ دقائق").
- **Benefits summary (visible outside):** Concise 2-line motivator noting that the full set only takes ~5 minutes and brings daily protection, peace of heart, and immense reward — better to keep every day than skip.
- **Two rows/cards inside:**
  - **Morning (Fajr – Dhuhr)** · subtitle "Best before sunrise" · progress `X / N` or green checkmark when done; subtle highlight + `NowGold` dot during the Morning window.
  - **Evening (Asr – End of day)** · subtitle "Best before Maghrib" · progress `X / N` or green checkmark when done; subtle highlight + `NowGold` dot during the Evening window.
- Tapping either opens full-screen `AdhkarReader` (with `BackHandler`, same pattern as `Quran.kt`'s `Reader`).

#### Adhkar Reader (`Adhkar.kt`)
Shared between the Today screen (light/dark app theme) and `AdhkarLockScreen` (`LockColors` carpet-green overlay):
- Top bar: title (Morning / Evening Adhkar), overall count `X / N`, linear progress bar, and optional Reset button.
- List of dhikr items in order:
  - Item number + repeat badge (`3×`, `100×`, etc.) + virtue/source.
  - Arabic text in `QuranFont` (`22.sp`, `lineHeight = 40.sp`, RTL).
  - In English UI: transliteration + English translation.
  - **Tactile tap button** at the bottom of each card:
    - Shows remaining count or `current / target` with a progress bar fill inside/above it (e.g., `"Tap · 0 / 33"` or `"Mark read"` for `1×`).
    - Performs haptic feedback on every tap (`TextHandleMove`) and a stronger confirm haptic when an item finishes (`LongPress`).
    - Completed cards dim gently and show a `✓ Done` badge (with a small reset button on the card if needed).
- When the last item completes: marks `(today, period)` done in `LogDb`, shows a completion banner in the app, or immediately dismisses the overlay in `AdhkarLockScreen`.

#### Adhkar Block Overlay (`AdhkarLockScreen` in [Lock.kt](file:///home/jckfr/Projects/prayerapp/salah/app/src/main/java/com/jckfr/salah/Lock.kt))
- Uses `LockColors` (carpet green `#0F3D33`, cream `#F2ECE0`, gold `#C9A24A`).
- Header: gold dot + `"Morning Adhkar · ~5 min"` (or Evening) + virtue note + overall progress bar.
- Main scrollable area (`Modifier.weight(1f)`): the interactive Adhkar list with tap counters.
- Fixed bottom bar:
  - Primary/tonal button: **"I already said them"** (marks done and unlocks).
  - Text button: **"Remind me in X minutes"** (sets `adhkarSnoozeUntil`, reschedules alarm, unlocks).
  - Text button: **"Emergency call"** (opens dialer).

#### Onboarding ([Onboarding.kt](file:///home/jckfr/Projects/prayerapp/salah/app/src/main/java/com/jckfr/salah/Onboarding.kt))
- 7 steps (adding Step 4 right after Step 3 Prayer block; Quran shifts to 5, Widget to 6):
  - Step 4: Adhkar icon badge, heading ("Make Adhkar a daily habit"), body highlighting that Morning (Fajr–Dhuhr) & Evening (Asr–end of day) Adhkar only take ~5 minutes and bring daily protection and peace.
  - Interactive toggle card ("Block my phone for Adhkar") so the user can turn it on/off right in onboarding.
  - If toggled ON and Accessibility service isn't enabled yet, displays `BlockSteps(ctx)` inline; if already enabled from Step 3, displays `Done(...)`.

#### Settings ([Settings.kt](file:///home/jckfr/Projects/prayerapp/salah/app/src/main/java/com/jckfr/salah/Settings.kt))
- In the **Block** section (`s_block`):
  - Existing toggle: "Block my phone at prayer time".
  - New toggle: **"Block my phone for Adhkar"** with subtitle `"Morning (Fajr–Dhuhr) & Evening (Asr–end of day) · ~5 min"`.
  - Accessibility setup alert appears whenever `(p.lockEnabled || p.adhkarLockEnabled) && !blockReady` (both in Settings and on HomeScreen).
  - "Block starts" (prayer delay) shows when `p.lockEnabled`; "Remind me later" (`snoozeMin`) shows when `p.lockEnabled || p.adhkarLockEnabled`.

## Left to the Builder
- Exact wording polish of English and Arabic UI strings and Hadith virtue summaries.
- Exact visual spacing, card elevation, and button fill animation details inside the tap counter.
- Unit test case structure across `LockRuleTest.kt`, `StatsTest.kt`, and a new `AdhkarTest.kt`.
