# Reading Stats Implementation Plan

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Add local-only reading statistics (total time, finished books, reading days, daily average, streak, week/month charts, calendar heatmap, per-book time) with a new WeChat-Reading-style statistics screen reached from the shelf.

**Architecture:** A pure-Kotlin time tracker accumulates active reading into per-day buckets; a per-book JSON store persists time and finished state under `filesDir/stats/v1/`; `ReaderController` owns the tracker/store and wires lifecycle, pointer, navigation, and deletion; a standalone `ReadingStatsScreen` renders the dashboard from an aggregated snapshot.

**Tech Stack:** Kotlin 2.3.21, Jetpack Compose / Material 3 (BOM 2026.08.00), Android minSdk 26, `java.time`, `java.nio.file` atomic writes, `org.json` for files, JUnit 4 JVM tests, Compose UI tests on emulator.

**Spec:** `docs/superpowers/specs/2026-12-06-reading-stats-design.md`

## Global Constraints

- Only PDF / EPUB reading counts. `format == "NOTE"` must never create or receive reading stats (case-insensitive check).
- All `LocalDate`/week/month logic uses device local timezone; weeks start Monday; daily buckets use `yyyy-MM-dd`; reading-day threshold is `60_000 ms`.
- Timers: tick every `15_000 ms`, flush every `30_000 ms` of pending time or on pause/stop, idle timeout `300_000 ms`; duration uses monotonic elapsed time, wall clock is only for day attribution.
- Auto-finish: `progress >= 0.999f` **and** book total `>= 60_000 ms`, unless `finishOverride == false`. Manual actions set `finishOverride` to `true`/`false` and win.
- Statistics are local only: no OneDrive sync, no network, no social comparison, no notes count, no history-month navigation.
- Do not modify book JSON, progress, ink/note formats, or the OneDrive protocol. Deleting a book deletes its stats file.
- Do not add runtime libraries or new permissions. The only new Gradle dependency is the test-only `com.vaadin.external.google:android-json:0.0.20131108.vaadin1` (JVM `org.json` for unit tests; Android runtime continues to use the platform `org.json`).
- Exact UI copy is in the spec §10.14. Use MaterialTheme colors; dark mode follows `LocalReaderDark.current`; wide breakpoint is `840.dp`.
- Use `./gradlew.bat` (PowerShell) for builds/tests. Do not use `--offline` for a task that needs the new test dependency unless it is already in the active Gradle cache.
- Existing public APIs keep source compatibility by adding new parameters with defaults. Do not change behavior outside this feature.
- Version bump (`3.1.0` / `34`) happens only in the final task.

## Review Focus

Inputs/failure modes most likely to bite users; each has a test in the task that owns the code:

1. **Cold start: book opened before the stats store finishes loading** — time must merge into the existing file, never overwrite it with an empty record. Test: `ReadingStatsStoreTest.pendingTimeBeforeReadyMergesWithExistingFile`.
2. **App backgrounded / screen locked / idle mid-read** — background time and idle gaps must not count; pause/resume must not double count. Tests: `ReadingTimeTrackerTest.pauseAndResumeDoNotDoubleCount`, `idleStopsAtFiveMinutesAndInteractionRestartsWithoutBackfill`.
3. **Deleting a book while the stats store is still loading** — its stats file must be removed and not resurrected by orphan cleanup. Tests: `ReadingStatsStoreTest.removeBookBeforeReadyIsAppliedAfterLoad`, `ReadingStatsControllerTest.removeBookDeletesStatsFile`.
4. **Crossing local midnight or wall clock rollback** — buckets split correctly and total duration never decreases. Tests: `ReadingTimeTrackerTest.splitsDurationAcrossMidnight`, `wallClockRollbackKeepsDuration`.
5. **Corrupt or newer-version stats file** — quarantine it, keep the app running, and do not overwrite it on the next flush. Tests: `ReadingStatsStoreTest.corruptAndUnsupportedFilesAreQuarantined`, `ReadingStatsCodecTest.unsupportedVersionIsReported`.

---

## File Structure

**Create — pure Kotlin (`app/src/main/java/com/localreader/twinleaf/stats/`):**

| File | Responsibility |
| --- | --- |
| `ReadingStatsModels.kt` | `BookReadingStats`, `ReadingStatsSnapshot`, `DayReading`, `StatsPeriod`, `BookStatsFilter` |
| `ReadingStatsFormat.kt` | Duration/label/accessibility string formatting |
| `ReadingStatsMath.kt` | Reading days, average, streak, week/month ranges, period totals, bar/heat math |
| `ReadingStatsCodec.kt` | v1 JSON encode/decode + corrupt/unsupported result |
| `StatsFile.kt` | Per-book file layout, atomic write, `.bak`, quarantine, listing |
| `ReadingTimeTracker.kt` | Idle-aware session state machine and per-day splitting |
| `ReadingStatsStore.kt` | Load/merge/persist/aggregate/finish/backfill/delete |

**Create — UI:**

| File | Responsibility |
| --- | --- |
| `app/src/main/java/com/localreader/twinleaf/ui/components/ReadingBarChart.kt` | Week/month bar chart with selection + semantics |
| `app/src/main/java/com/localreader/twinleaf/ui/components/ReadingHeatmap.kt` | Current-month calendar heatmap |
| `app/src/main/java/com/localreader/twinleaf/ui/ReadingStatsScreen.kt` | Dashboard screen + `ReadingStatsUiState` + sections/empty/skeleton/banners |

**Modify:**

- `app/src/main/java/com/localreader/twinleaf/ui/ReaderController.kt` — `ReaderState.Stats`, stats store/tracker, lifecycle/nav/remove/finish hooks.
- `app/src/main/java/com/localreader/twinleaf/ui/TwinLeafApp.kt` — Stats branch, hoisted UI state/list state, activity lifecycle, reading pointer observer, shelf entry wiring.
- `app/src/main/java/com/localreader/twinleaf/ui/LibraryScreen.kt` — stats icon, more-menu item, pass finished state/callback to management dialog.
- `app/src/main/java/com/localreader/twinleaf/ui/BookManagementDialog.kt` — “标记为读完 / 取消读完”.
- `app/build.gradle.kts` — test-only `android-json` dependency (Task 2), version bump (Task 11).

**Tests — JVM (`app/src/test/java/com/localreader/twinleaf/stats/`):**

`ReadingStatsFormatTest.kt`, `ReadingStatsMathTest.kt`, `ReadingChartMathTest.kt`, `ReadingStatsCodecTest.kt`, `ReadingTimeTrackerTest.kt`, `ReadingStatsStoreTest.kt`, `FinishedBookTest.kt`.

**Tests — Android (`app/src/androidTest/java/com/localreader/twinleaf/`):**

`ReadingStatsComponentsTest.kt`, `ReadingStatsScreenTest.kt`, `ReadingStatsEntryTest.kt`, `ReadingStatsControllerTest.kt`, `ReadingStatsNavigationTest.kt`.

**Docs (Task 11):**

`README.md`, `verification/VERIFICATION-3.1.0.md`.

---

### Task 1: Pure formatting, aggregation, and chart math

**Files:**
- Create: `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsFormat.kt`
- Create: `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsMath.kt`
- Test: `app/src/test/java/com/localreader/twinleaf/stats/ReadingStatsFormatTest.kt`
- Test: `app/src/test/java/com/localreader/twinleaf/stats/ReadingStatsMathTest.kt`
- Test: `app/src/test/java/com/localreader/twinleaf/stats/ReadingChartMathTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  ```kotlin
  object ReadingStatsFormat {
      fun formatDuration(ms: Long): String
      fun formatBarValue(ms: Long): String
      fun formatSelectedDay(day: LocalDate, ms: Long): String
      fun formatCalendarSelection(day: LocalDate, ms: Long): String
      fun formatMonthLabel(month: YearMonth): String
      fun formatMonthDay(day: LocalDate): String
      fun weekdayLabel(day: LocalDate): String
      fun formatHeatDescription(day: LocalDate, ms: Long): String
  }

  object ReadingStatsMath {
      const val READING_DAY_THRESHOLD_MS: Long = 60_000L
      fun saturatingAdd(a: Long, b: Long): Long
      fun readingDays(byDay: Map<LocalDate, Long>, thresholdMs: Long = READING_DAY_THRESHOLD_MS): Int
      fun averagePerReadingDayMs(totalMs: Long, readingDays: Int): Long
      fun currentStreak(byDay: Map<LocalDate, Long>, today: LocalDate, thresholdMs: Long = READING_DAY_THRESHOLD_MS): Int
      fun weekDays(today: LocalDate): List<LocalDate>
      fun monthDays(today: LocalDate): List<LocalDate>
      fun periodTotal(byDay: Map<LocalDate, Long>, days: List<LocalDate>): Long
      fun weekReadingDays(byDay: Map<LocalDate, Long>, today: LocalDate): Int
      fun barFraction(dayMs: Long, maxMs: Long): Float
      fun heatLevel(dayMs: Long, maxMs: Long): Int
  }
  ```

- [ ] **Step 1: Write failing format tests**

```kotlin
class ReadingStatsFormatTest {
    @Test fun formatsDurationsAtMinuteAndHourBoundaries() {
        assertEquals("0 分钟", ReadingStatsFormat.formatDuration(0))
        assertEquals("不到 1 分钟", ReadingStatsFormat.formatDuration(59_999))
        assertEquals("1 分钟", ReadingStatsFormat.formatDuration(60_000))
        assertEquals("1 小时 0 分", ReadingStatsFormat.formatDuration(3_600_000))
        assertEquals("42 小时 18 分", ReadingStatsFormat.formatDuration(152_280_000))
    }

    @Test fun formatsCompactBarValuesAndEmptyState() {
        assertEquals("—", ReadingStatsFormat.formatBarValue(0))
        assertEquals("32m", ReadingStatsFormat.formatBarValue(1_920_000))
    }

    @Test fun formatsSelectedDayAndCalendarLabels() {
        val day = LocalDate.of(2026, 12, 5) // Saturday
        assertEquals("周六 · 48 分钟", ReadingStatsFormat.formatSelectedDay(day, 2_880_000))
        assertEquals("周六 · 无阅读", ReadingStatsFormat.formatSelectedDay(day, 0))
        assertEquals("12月5日 · 1 小时 12 分", ReadingStatsFormat.formatCalendarSelection(day, 4_320_000))
        assertEquals("2026 年 12 月", ReadingStatsFormat.formatMonthLabel(YearMonth.of(2026, 12)))
        assertEquals("12月5日", ReadingStatsFormat.formatMonthDay(day))
    }

    @Test fun formatsAccessibilityHeatText() {
        val day = LocalDate.of(2026, 12, 5)
        assertEquals("12月5日，阅读1小时12分", ReadingStatsFormat.formatHeatDescription(day, 4_320_000))
        assertEquals("12月5日，无阅读", ReadingStatsFormat.formatHeatDescription(day, 0))
    }
}
```

- [ ] **Step 2: Write failing math and chart tests**

```kotlin
class ReadingStatsMathTest {
    private val d = LocalDate.of(2026, 12, 6)

    @Test fun countsOnlyDaysWithAtLeastOneMinute() {
        val byDay = mapOf(d to 59_999L, d.minusDays(1) to 60_000L, d.minusDays(2) to 0L, d.minusDays(3) to 120_000L)
        assertEquals(2, ReadingStatsMath.readingDays(byDay))
    }

    @Test fun averagesOverReadingDaysAndHandlesZero() {
        assertEquals(300_000L, ReadingStatsMath.averagePerReadingDayMs(600_000L, 2))
        assertEquals(0L, ReadingStatsMath.averagePerReadingDayMs(0L, 0))
    }

    @Test fun streakAnchorsToTodayThenYesterday() {
        assertEquals(3, ReadingStatsMath.currentStreak(mapOf(d to 60_000L, d.minusDays(1) to 60_000L, d.minusDays(2) to 60_000L), d))
        assertEquals(2, ReadingStatsMath.currentStreak(mapOf(d to 59_999L, d.minusDays(1) to 60_000L, d.minusDays(2) to 60_000L), d))
        assertEquals(0, ReadingStatsMath.currentStreak(mapOf(d to 0L, d.minusDays(1) to 59_999L, d.minusDays(2) to 60_000L), d))
    }

    @Test fun weekStartsOnMondayAndHasSevenDays() {
        val week = ReadingStatsMath.weekDays(d) // 2026-12-06 is Sunday
        assertEquals(LocalDate.of(2026, 11, 30), week.first())
        assertEquals(LocalDate.of(2026, 12, 6), week.last())
        assertEquals(7, week.size)
        assertEquals(LocalDate.of(2026, 11, 30), ReadingStatsMath.weekDays(LocalDate.of(2026, 11, 30)).first())
    }

    @Test fun monthDaysMatchCalendarLength() {
        assertEquals(31, ReadingStatsMath.monthDays(LocalDate.of(2026, 12, 6)).size)
        assertEquals(28, ReadingStatsMath.monthDays(LocalDate.of(2026, 2, 10)).size)
        assertEquals(LocalDate.of(2026, 12, 1), ReadingStatsMath.monthDays(d).first())
        assertEquals(LocalDate.of(2026, 12, 31), ReadingStatsMath.monthDays(d).last())
    }

    @Test fun periodTotalAndWeekReadingDays() {
        val byDay = mapOf(d to 120_000L, d.minusDays(1) to 60_000L, d.minusDays(7) to 500_000L)
        assertEquals(180_000L, ReadingStatsMath.periodTotal(byDay, ReadingStatsMath.weekDays(d)))
        assertEquals(2, ReadingStatsMath.weekReadingDays(byDay, d))
        assertEquals(Long.MAX_VALUE, ReadingStatsMath.saturatingAdd(Long.MAX_VALUE - 1, 10))
    }
}

class ReadingChartMathTest {
    @Test fun barFractionIsRelativeWithNonZeroFloor() {
        assertEquals(0f, ReadingStatsMath.barFraction(0, 100), 0f)
        assertEquals(.5f, ReadingStatsMath.barFraction(50, 100), .0001f)
        assertEquals(.04f, ReadingStatsMath.barFraction(1, 1000), .0001f)
        assertEquals(0f, ReadingStatsMath.barFraction(10, 0), 0f)
    }

    @Test fun heatLevelUsesQuarterBands() {
        assertEquals(0, ReadingStatsMath.heatLevel(0, 100))
        assertEquals(1, ReadingStatsMath.heatLevel(25, 100))
        assertEquals(2, ReadingStatsMath.heatLevel(50, 100))
        assertEquals(3, ReadingStatsMath.heatLevel(75, 100))
        assertEquals(4, ReadingStatsMath.heatLevel(76, 100))
        assertEquals(4, ReadingStatsMath.heatLevel(100, 100))
        assertEquals(0, ReadingStatsMath.heatLevel(10, 0))
    }
}
```

- [ ] **Step 3: Run tests to verify they fail**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.*"`

Expected: compilation failure because `ReadingStatsFormat`, `ReadingStatsMath` do not exist.

- [ ] **Step 4: Implement the two objects**

Rules fixed by the tests/spec:

- `formatDuration(ms)`: `<= 0` → `"0 分钟"`; `< 60_000` → `"不到 1 分钟"`; whole minutes floor; hours `> 0` → `"$hours 小时 $minutes 分"` (including `0 分`); otherwise `"$totalMinutes 分钟"`.
- `formatBarValue(ms)`: `0` → `"—"`; otherwise `"${ms / 60_000}m"`.
- `formatSelectedDay(day, ms)`: `${weekdayLabel(day)} · ${if (ms <= 0) "无阅读" else formatDuration(ms)}`.
- `formatCalendarSelection(day, ms)`: `${formatMonthDay(day)} · ${if (ms <= 0) "无阅读" else formatDuration(ms)}`.
- `formatMonthLabel(month)`: `"${month.year} 年 ${month.monthValue} 月"`; `formatMonthDay(day)`: `"${day.monthValue}月${day.dayOfMonth}日"`.
- `weekdayLabel(day)`: `周一`…`周日` for `DayOfWeek.MONDAY`…`SUNDAY`.
- `formatHeatDescription(day, ms)`: `"${formatMonthDay(day)}，${if (ms <= 0) "无阅读" else "阅读" + formatDuration(ms).replace(" ", "")}"`.
- `saturatingAdd`: if `b > 0 && a > Long.MAX_VALUE - b` return `Long.MAX_VALUE`; if `b < 0 && a < Long.MIN_VALUE - b` return `Long.MIN_VALUE`; else `a + b`.
- `readingDays`: count entries `>= thresholdMs` (future dates not filtered here; callers pass aggregated map).
- `averagePerReadingDayMs`: `if (readingDays <= 0) 0 else totalMs / readingDays`.
- `currentStreak`: anchor = today if `byDay[today] >= threshold` else yesterday; count backwards while `>= threshold`; stop at first miss.
- `weekDays`: `today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))` plus 0..6 days.
- `monthDays`: 1..`today.lengthOfMonth()` for that year/month.
- `periodTotal`: sum over supplied days, using `saturatingAdd`.
- `weekReadingDays`: count `weekDays(today)` entries `>= thresholdMs`.
- `barFraction`: `dayMs <= 0 || maxMs <= 0` → `0f`; else `(dayMs.toDouble() / maxMs).toFloat().coerceIn(0.04f, 1f)`.
- `heatLevel`: `dayMs <= 0 || maxMs <= 0` → `0`; ratio `<= .25` → 1, `<= .5` → 2, `<= .75` → 3, else 4.

- [ ] **Step 5: Run tests to verify they pass**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.*"`

Expected: `BUILD SUCCESSFUL`; all tests in the three classes pass.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsFormat.kt app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsMath.kt app/src/test/java/com/localreader/twinleaf/stats/
git commit -m "feat: add reading stats math and formatting"
```

---

### Task 2: Stats models and v1 JSON codec

**Files:**
- Create: `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsModels.kt`
- Create: `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsCodec.kt`
- Modify: `app/build.gradle.kts` (add test-only `android-json`)
- Test: `app/src/test/java/com/localreader/twinleaf/stats/ReadingStatsCodecTest.kt`

**Interfaces:**
- Consumes: `ReadingStatsMath.saturatingAdd` from Task 1.
- Produces:
  ```kotlin
  enum class StatsPeriod { WEEK, MONTH }
  enum class BookStatsFilter { ALL, READING, FINISHED }

  data class BookReadingStats(
      val bookId: String,
      val totalMs: Long = 0L,
      val days: Map<LocalDate, Long> = emptyMap(),
      val lastReadAt: Long = 0L,
      val finished: Boolean = false,
      val finishedAt: Long? = null,
      val finishOverride: Boolean? = null,
  )

  data class DayReading(val date: LocalDate, val ms: Long)

  data class ReadingStatsSnapshot(
      val books: Map<String, BookReadingStats> = emptyMap(),
      val totalMs: Long = 0L,
      val byDay: Map<LocalDate, Long> = emptyMap(),
      val finishedCount: Int = 0,
      val readingDays: Int = 0,
      val averagePerReadingDayMs: Long = 0L,
      val currentStreak: Int = 0,
      val lastFinishedBookId: String? = null,
      val loaded: Boolean = false,
      val loadFailed: Boolean = false,
      val saveFailed: Boolean = false,
  )

  sealed interface ReadingStatsDecodeResult {
      data class Success(val stats: BookReadingStats) : ReadingStatsDecodeResult
      data class UnsupportedVersion(val version: Int) : ReadingStatsDecodeResult
      data object Corrupt : ReadingStatsDecodeResult
  }

  object ReadingStatsCodec {
      const val VERSION = 1
      fun encode(stats: BookReadingStats): String
      fun decode(text: String, expectedBookId: String, today: LocalDate): ReadingStatsDecodeResult
  }
  ```

- [ ] **Step 1: Add the test-only JSON dependency and write failing codec tests**

Add to `app/build.gradle.kts` under `dependencies`:

```kotlin
testImplementation("com.vaadin.external.google:android-json:0.0.20131108.vaadin1")
```

If that coordinate is unavailable offline, resolve it from the local Gradle cache into `app/libs/` and use `testImplementation(files("libs/android-json-0.0.20131108.vaadin1.jar"))`; never add it as a runtime dependency.

Write `ReadingStatsCodecTest.kt`:

```kotlin
class ReadingStatsCodecTest {
    private val today = LocalDate.of(2026, 12, 6)
    private val day = LocalDate.of(2026, 12, 5)
    private val stats = BookReadingStats(
        bookId = "book-1", totalMs = 180_000, days = mapOf(day to 180_000),
        lastReadAt = 1_000, finished = true, finishedAt = 2_000, finishOverride = null,
    )

    @Test fun roundTripsAllFields() {
        val result = ReadingStatsCodec.decode(ReadingStatsCodec.encode(stats), "book-1", today)
        assertEquals(ReadingStatsDecodeResult.Success(stats), result)
    }

    @Test fun recomputesTotalFromDays() {
        val json = """{"version":1,"bookId":"book-1","totalMs":999,"days":{"2026-12-05":60000,"2026-12-04":120000},"lastReadAt":0,"finished":false}"""
        val result = ReadingStatsCodec.decode(json, "book-1", today) as ReadingStatsDecodeResult.Success
        assertEquals(180_000L, result.stats.totalMs)
    }

    @Test fun damagedJsonReturnsCorrupt() {
        assertEquals(ReadingStatsDecodeResult.Corrupt, ReadingStatsCodec.decode("{", "book-1", today))
    }

    @Test fun ignoresInvalidAndFutureDays() {
        val json = """{"version":1,"bookId":"book-1","totalMs":0,"days":{"2026-12-01":60000,"bad":1000,"2026-12-02":-5,"2026-12-20":1000},"lastReadAt":0,"finished":false}"""
        val result = ReadingStatsCodec.decode(json, "book-1", today) as ReadingStatsDecodeResult.Success
        assertEquals(mapOf(LocalDate.of(2026, 12, 1) to 60_000L), result.stats.days)
        assertEquals(60_000L, result.stats.totalMs)
    }

    @Test fun unsupportedVersionIsReported() {
        val json = """{"version":2,"bookId":"book-1","totalMs":0,"days":{},"lastReadAt":0,"finished":false}"""
        assertEquals(ReadingStatsDecodeResult.UnsupportedVersion(2), ReadingStatsCodec.decode(json, "book-1", today))
    }

    @Test fun preservesFalseFinishOverride() {
        val result = ReadingStatsCodec.decode(
            ReadingStatsCodec.encode(stats.copy(finished = false, finishedAt = null, finishOverride = false)),
            "book-1", today,
        ) as ReadingStatsDecodeResult.Success
        assertEquals(false, result.stats.finishOverride)
    }
}
```

- [ ] **Step 2: Run the test to verify it fails**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.ReadingStatsCodecTest"`

Expected: compilation failure because models/codec do not exist.

- [ ] **Step 3: Implement models and codec**

`ReadingStatsModels.kt`: exact data classes/enums from Interfaces. `ReadingStatsSnapshot` uses map presence as `hasRecord`; do not add a separate field.

`ReadingStatsCodec.kt` using `org.json.JSONObject`:

- Encode fields exactly: `version=1`, `bookId`, `totalMs=sum(days)` (saturated), `days` (sorted keys, `yyyy-MM-dd`), `lastReadAt`, `finished`, `finishedAt` (`JSONObject.NULL` when null), `finishOverride` (`JSONObject.NULL` when null).
- Decode:
  - Parse `JSONObject`; any `JSONException`/runtime parse error → `Corrupt`.
  - Read `version`; `> VERSION` → `UnsupportedVersion(version)`; `!= VERSION` → `Corrupt`.
  - `expectedBookId` is authoritative; ignore stored id mismatch.
  - Parse `days` keys with `LocalDate.parse`; ignore parse errors, `<= 0` values, and dates `> today.plusDays(1)`; recompute `totalMs` with `saturatingAdd`.
  - `finishedAt`/`finishOverride`: absent or JSON null → `null`; otherwise `optLong` / `getBoolean`.
  - Unknown fields ignored.

- [ ] **Step 4: Run the codec test**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.ReadingStatsCodecTest"`

Expected: all 6 tests pass.

- [ ] **Step 5: Commit**

```bash
git add app/build.gradle.kts app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsModels.kt app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsCodec.kt app/src/test/java/com/localreader/twinleaf/stats/ReadingStatsCodecTest.kt
git commit -m "feat: add reading stats models and codec"
```

---

### Task 3: Reading time tracker

**Files:**
- Create: `app/src/main/java/com/localreader/twinleaf/stats/ReadingTimeTracker.kt`
- Test: `app/src/test/java/com/localreader/twinleaf/stats/ReadingTimeTrackerTest.kt`

**Interfaces:**
- Consumes: nothing.
- Produces:
  ```kotlin
  fun interface MonotonicClock { fun now(): Long }
  fun interface WallClock { fun now(): Long }

  class ReadingTimeTracker(
      private val monotonic: MonotonicClock,
      private val wall: WallClock,
      private val zone: ZoneId = ZoneId.systemDefault(),
      private val flushIntervalMs: Long = FLUSH_MS,
      private val idleTimeoutMs: Long = IDLE_TIMEOUT_MS,
      private val onFlush: (bookId: String, days: Map<LocalDate, Long>) -> Unit,
  ) {
      companion object {
          const val TICK_MS = 15_000L
          const val FLUSH_MS = 30_000L
          const val IDLE_TIMEOUT_MS = 300_000L
      }
      val activeBookId: String?
      val isCounting: Boolean
      fun start(bookId: String)
      fun pause()
      fun resume()
      fun stop()
      fun noteInteraction()
      fun tick()
  }
  ```

- [ ] **Step 1: Write failing tracker tests**

Use a fixed UTC start `2026-12-06T10:00:00Z`, fake `monotonic`/`wall` longs, and a `flushed` list:

```kotlin
class ReadingTimeTrackerTest {
    private var elapsed = 0L
    private var wall = LocalDateTime.of(2026, 12, 6, 10, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private val flushed = mutableListOf<Pair<String, Map<LocalDate, Long>>>()
    private fun tracker() = ReadingTimeTracker(
        monotonic = { elapsed }, wall = { wall }, zone = ZoneOffset.UTC,
        onFlush = { id, days -> flushed += id to days },
    )
    private fun advance(ms: Long) { elapsed += ms; wall += ms }
    private fun totalMs() = flushed.sumOf { (_, days) -> days.values.sum() }

    @Test fun accumulatesOnSameLocalDay() {
        val t = tracker(); t.start("b1"); advance(180_000); t.tick(); t.stop()
        assertEquals(180_000L, totalMs())
        assertEquals(mapOf(LocalDate.of(2026, 12, 6) to 180_000L), flushed.first().second)
    }

    @Test fun idleStopsAtFiveMinutesAndInteractionRestartsWithoutBackfill() {
        val t = tracker(); t.start("b1")
        advance(360_000); t.tick() // accounts 300_000, discards 60_000 idle
        advance(240_000); t.noteInteraction() // 10:10, still no backfill
        advance(60_000); t.stop()
        assertEquals(360_000L, totalMs())
    }

    @Test fun pauseAndResumeDoNotDoubleCount() {
        val t = tracker(); t.start("b1"); advance(60_000); t.pause()
        advance(120_000); t.resume(); advance(60_000); t.stop()
        assertEquals(120_000L, totalMs())
    }

    @Test fun splitsDurationAcrossMidnight() {
        wall = LocalDateTime.of(2026, 12, 6, 23, 59).toInstant(ZoneOffset.UTC).toEpochMilli()
        val t = tracker(); t.start("b1"); advance(120_000); t.stop()
        assertEquals(mapOf(LocalDate.of(2026, 12, 6) to 60_000L, LocalDate.of(2026, 12, 7) to 60_000L), flushed.first().second)
    }

    @Test fun wallClockRollbackKeepsDuration() {
        val t = tracker(); t.start("b1"); elapsed += 60_000; wall -= 300_000; t.stop()
        assertEquals(60_000L, totalMs())
    }

    @Test fun singleTickLongerThanIdleIsClamped() {
        val t = tracker(); t.start("b1"); advance(3_600_000); t.tick(); t.stop()
        assertEquals(300_000L, totalMs())
    }

    @Test fun flushFailureRetainsPendingTime() {
        var fail = true
        val t = ReadingTimeTracker({ elapsed }, { wall }, ZoneOffset.UTC, onFlush = { _, days ->
            if (fail) { fail = false; error("disk busy") }
            flushed += "b1" to days
        })
        t.start("b1"); advance(60_000); t.pause(); advance(60_000); t.resume(); advance(60_000); t.stop()
        assertEquals(120_000L, totalMs())
    }
}
```

- [ ] **Step 2: Run test to verify it fails**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.ReadingTimeTrackerTest"`

Expected: compilation failure because `ReadingTimeTracker` does not exist.

- [ ] **Step 3: Implement `ReadingTimeTracker`**

Implement the state machine from spec §6.3 with these exact behaviors:

- `start(id)`: if an active book exists, flush it first; set `bookId=id`, `lastAccountedElapsed=monotonic.now()`, `lastAccountedWall=wall.now()`, `activeUntil=now+idleTimeoutMs`, `counting=true`.
- `pause()`: if counting, account now, flush, `counting=false` (keep `bookId`).
- `resume()`: if `bookId != null && !counting`, reset `lastAccountedElapsed=now`, `lastAccountedWall=wall.now()`, `activeUntil=now+idleTimeoutMs`, `counting=true`.
- `stop()`: account now if counting, flush, `bookId=null`, `counting=false`, clear pending only after successful flush.
- `noteInteraction()`: no-op if not counting; account now; if `now > activeUntil`, set `lastAccountedElapsed=now` and `lastAccountedWall=wall.now()` (discard idle gap); set `activeUntil=now+idleTimeoutMs`.
- `tick()`: no-op if not counting; account now; if pending sum `>= flushIntervalMs`, flush.
- `account(now)`: `end = min(now, activeUntil)`; `delta = end - lastAccountedElapsed`; if `<= 0` return; clamp `delta` to `idleTimeoutMs`; add `delta` to pending day buckets using `wallStart=lastAccountedWall` and local-day splitting; advance `lastAccountedElapsed += delta` (or to `end`), `lastAccountedWall += delta`, `unflushed += delta`.
- Day split: walk `cursor = wallStart` with remaining `delta`; for each `LocalDate` of `Instant.ofEpochMilli(cursor).atZone(zone).toLocalDate()`, take until next local midnight (`date.plusDays(1).atStartOfDay(zone)`), add to that date; if next midnight is not after cursor, add all remaining to current date. This handles DST/midnight.
- `flush()`: if pending empty return; `bookId ?: return`; call `onFlush(bookId, pending.toMap())`; if it throws, keep pending and do not crash; only clear pending after success.

- [ ] **Step 4: Run the tracker tests**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.ReadingTimeTrackerTest"`

Expected: all 7 tests pass.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/stats/ReadingTimeTracker.kt app/src/test/java/com/localreader/twinleaf/stats/ReadingTimeTrackerTest.kt
git commit -m "feat: add idle-aware reading time tracker"
```

---

### Task 4: Per-book stats store (load, time, persist, delete, recovery)

**Files:**
- Create: `app/src/main/java/com/localreader/twinleaf/stats/StatsFile.kt`
- Create: `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsStore.kt`
- Test: `app/src/test/java/com/localreader/twinleaf/stats/ReadingStatsStoreTest.kt`

**Interfaces:**
- Consumes: `BookReadingStats`, `ReadingStatsSnapshot`, `ReadingStatsCodec`, `ReadingStatsMath`, `LibraryBook`.
- Produces (Task 5 adds the three finished/backfill methods, but declare the full public surface now):
  ```kotlin
  class ReadingStatsStore(
      directory: File,
      private val wallClock: () -> Long = System::currentTimeMillis,
      private val zone: ZoneId = ZoneId.systemDefault(),
      private val ioDispatcher: CoroutineDispatcher = Dispatchers.IO,
      private val onChanged: (ReadingStatsSnapshot) -> Unit = {},
  ) {
      fun start(books: List<LibraryBook>)
      suspend fun awaitReady()
      suspend fun flushNow()
      fun snapshot(): ReadingStatsSnapshot
      fun addTime(bookId: String, days: Map<LocalDate, Long>)
      fun removeBook(bookId: String)
      fun setFinished(bookId: String, finished: Boolean, manual: Boolean = true, at: Long = wallClock())
      fun observeProgress(bookId: String, progress: Float, format: String)
      fun backfill(books: List<LibraryBook>)
      fun retry()
      fun close()
  }
  ```
- File layout: `filesDir/stats/v1/<bookId>.json`, backup `<bookId>.json.bak`, quarantined `<bookId>.corrupt-<timestamp>.json` / `<bookId>.unsupported-v<version>-<timestamp>.json`.
- `StatsFile` (internal) methods:
  ```kotlin
  internal class StatsFile(private val directory: File) {
      fun file(bookId: String): File
      fun listBookIds(): List<String>
      fun read(bookId: String): String?
      fun readBackup(bookId: String): String?
      fun write(bookId: String, text: String)
      fun delete(bookId: String)
      fun quarantine(bookId: String, suffix: String, timestamp: Long): File
  }
  ```
  - `write`: create directory; if target exists copy to `.bak`; write `<bookId>.json.tmp`; `Files.move(tmp, target, ATOMIC_MOVE, REPLACE_EXISTING)` with fallback to `REPLACE_EXISTING`; UTF-8. Delete temp on failure.
  - `listBookIds`: names ending `.json` excluding `.corrupt-`/`.unsupported-` (and `.bak`/`.tmp`); derive id by removing `.json`.
  - `quarantine`: rename existing target to `$bookId.$suffix-$timestamp.json` (copy+delete fallback); return new file.

- [ ] **Step 1: Write failing store tests (core behavior)**

```kotlin
class ReadingStatsStoreTest {
    @get:Rule val temp = TemporaryFolder()
    private fun dir() = File(temp.root, "stats/v1")
    private fun wall(date: LocalDate = LocalDate.of(2026, 12, 6)) =
        date.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun newStore(directory: File, now: Long = wall()) =
        ReadingStatsStore(directory, wallClock = { now }, zone = ZoneOffset.UTC)
    private fun book(id: String, progress: Float = 0f, format: String = "PDF") =
        LibraryBook(id, "file:///$id.pdf", id, format, null, progress = progress, lastOpenedAt = 1234L)
    private fun ready(store: ReadingStatsStore, books: List<LibraryBook> = emptyList()) =
        runBlocking { store.start(books); store.awaitReady() }

    @Test fun persistsTimeAndReloadsSnapshot() {
        val d = dir(); val store = newStore(d); ready(store)
        val day = LocalDate.of(2026, 12, 6)
        runBlocking { store.addTime("b1", mapOf(day to 90_000)); store.flushNow() }
        assertEquals(90_000L, store.snapshot().totalMs)
        val reopened = newStore(d); ready(reopened)
        assertEquals(90_000L, reopened.snapshot().totalMs)
    }

    @Test fun pendingTimeBeforeReadyMergesWithExistingFile() {
        val d = dir().apply { mkdirs() }
        val day = LocalDate.of(2026, 12, 6)
        File(d, "b1.json").writeText(ReadingStatsCodec.encode(BookReadingStats("b1", days = mapOf(day to 60_000), totalMs = 60_000)))
        val store = newStore(d) // not started yet
        store.addTime("b1", mapOf(day to 30_000))
        ready(store, listOf(book("b1")))
        runBlocking { store.flushNow() }
        assertEquals(90_000L, store.snapshot().totalMs)
    }

    @Test fun removeBookBeforeReadyIsAppliedAfterLoad() {
        val d = dir().apply { mkdirs() }
        File(d, "b1.json").writeText(ReadingStatsCodec.encode(BookReadingStats("b1", days = mapOf(LocalDate.of(2026, 12, 6) to 60_000))))
        val store = newStore(d)
        store.removeBook("b1")
        ready(store, listOf(book("b1")))
        runBlocking { store.flushNow() }
        assertTrue(store.snapshot().books.isEmpty())
        assertFalse(File(d, "b1.json").exists())
    }

    @Test fun orphanFilesAreRemovedWhenLibraryLoaded() {
        val d = dir().apply { mkdirs() }
        val orphan = File(d, "orphan.json").apply { writeText(ReadingStatsCodec.encode(BookReadingStats("orphan"))) }
        val store = newStore(d); ready(store, listOf(book("b1")))
        runBlocking { store.flushNow() }
        assertFalse(orphan.exists())
    }

    @Test fun corruptAndUnsupportedFilesAreQuarantined() {
        val d = dir().apply { mkdirs() }
        File(d, "bad.json").writeText("not json")
        File(d, "future.json").writeText("""{"version":2,"bookId":"future","totalMs":0,"days":{}}""")
        val store = newStore(d); ready(store, listOf(book("bad"), book("future")))
        val snap = store.snapshot()
        assertTrue(snap.loadFailed)
        assertTrue(snap.books.isEmpty())
        val names = d.listFiles()!!.map { it.name }
        assertTrue(names.any { it.startsWith("bad.corrupt-") })
        assertTrue(names.any { it.startsWith("future.unsupported-v2-") })
    }

    @Test fun writeFailureKeepsDirtyDataUntilRetry() {
        val blocked = File(temp.root, "blocked").apply { writeText("x") }
        val store = newStore(blocked); ready(store)
        val day = LocalDate.of(2026, 12, 6)
        runBlocking { store.addTime("b1", mapOf(day to 60_000)); store.flushNow() }
        assertTrue(store.snapshot().saveFailed)
        assertEquals(60_000L, store.snapshot().totalMs)
        blocked.delete(); blocked.mkdirs()
        store.retry(); runBlocking { store.flushNow() }
        assertFalse(store.snapshot().saveFailed)
        assertTrue(File(blocked, "b1.json").exists())
    }

    @Test fun snapshotAggregatesReadingDaysStreakAndAverage() {
        val store = newStore(dir()); ready(store)
        runBlocking {
            store.addTime("b1", mapOf(LocalDate.of(2026, 12, 6) to 120_000, LocalDate.of(2026, 12, 5) to 60_000))
        }
        val snap = store.snapshot()
        assertEquals(180_000L, snap.totalMs)
        assertEquals(2, snap.readingDays)
        assertEquals(90_000L, snap.averagePerReadingDayMs)
        assertEquals(2, snap.currentStreak)
        assertEquals(0, snap.finishedCount)
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.ReadingStatsStoreTest"`

Expected: compilation failure (`ReadingStatsStore` missing).

- [ ] **Step 3: Implement `StatsFile` and `ReadingStatsStore` core**

Store requirements:

- Constructor stores `StatsFile(directory)`, `wallClock`, `zone`, `onChanged`, `CoroutineScope(SupervisorJob() + ioDispatcher)`, a state `lock`, a `Mutex` for writes, and a `CompletableDeferred<Unit>` ready signal.
- Pending mutations before ready: queue `addTime`, `removeBook`, and (Task 5) `setFinished`/`backfill` in memory; on load completion replay them in order. Never write an empty record over a file that existed before loading.
- `start(books)`: idempotent; launch load on `ioDispatcher`. Load sequence:
  1. `listBookIds()`; for each `read`/codec decode with `today = Instant.ofEpochMilli(wallClock()).atZone(zone).toLocalDate()`.
  2. `Success` → record; `UnsupportedVersion` → `quarantine(id, "unsupported-v${version}", wallClock())` and `loadFailed = true`; `Corrupt` → try `readBackup` decode; if still bad, `quarantine(id, "corrupt", wallClock())` and `loadFailed = true`.
  3. If `books.isNotEmpty()`, delete records/files whose id is not in `books` (orphan cleanup). If `books.isEmpty()`, skip pruning.
  4. Replay pending mutations; mark ready; complete `awaitReady`; notify `onChanged`; schedule a flush if dirty.
- `addTime`: merge days into a record using `saturatingAdd`; update `totalMs` to the recomputed sum; set `lastReadAt = wallClock()`; mark dirty; notify; schedule flush (on IO, serialized by the writer mutex).
- `removeBook`: remove record and mark for file deletion; if not ready queue the remove; notify; schedule flush/delete.
- `flushNow`: `withContext(ioDispatcher) { writer.withLock { flushDirtyInternal() } }`. `flushDirtyInternal` captures dirty records under the lock, encodes/writes files outside the lock, removes from dirty on success, sets `saveFailed = true` on any failure and keeps dirty; processes pending deletes; notifies. If a record changed during write, keep it dirty for the next pass.
- `snapshot`: under the lock, copy `records`; aggregate with `ReadingStatsMath`:
  - `totalMs = sum(totalMs)` (saturating); `byDay = merge all days` (saturating).
  - `finishedCount = count(finished)` (all stored records are non-NOTE).
  - `readingDays`, `averagePerReadingDayMs`, `currentStreak` from math using `today`.
  - `lastFinishedBookId = finished records maxBy finishedAt ?: null`.
  - `loaded`, `loadFailed`, `saveFailed`.
- `retry`: clear `loadFailed` and `saveFailed`, schedule flush, notify.
- `close`: schedule a final flush, then cancel the store scope after it completes; idempotent.
- `onChanged` is called after mutations/load/flush; `ReaderController` posts it to Main. `snapshot()` must be safe from any thread.

- [ ] **Step 4: Run the store tests**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.ReadingStatsStoreTest"`

Expected: all 7 tests pass.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/stats/StatsFile.kt app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsStore.kt app/src/test/java/com/localreader/twinleaf/stats/ReadingStatsStoreTest.kt
git commit -m "feat: add per-book reading stats store"
```

---

### Task 5: Finished detection, manual override, and idempotent backfill

**Files:**
- Modify: `app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsStore.kt`
- Test: `app/src/test/java/com/localreader/twinleaf/stats/FinishedBookTest.kt`

**Interfaces:**
- Consumes: Task 4 store.
- Produces:
  - `setFinished(bookId, finished, manual = true, at = wallClock())`
  - `observeProgress(bookId, progress, format)`
  - `backfill(books)`
  - Pending pre-ready mutations for all three.

- [ ] **Step 1: Write failing finished/backfill tests**

```kotlin
class FinishedBookTest {
    @get:Rule val temp = TemporaryFolder()
    private val today = LocalDate.of(2026, 12, 6)
    private fun wall() = today.atTime(12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun newStore() = ReadingStatsStore(File(temp.root, "stats/v1"), wallClock = { wall() }, zone = ZoneOffset.UTC)
    private fun book(id: String, progress: Float = 0f, format: String = "PDF") =
        LibraryBook(id, "file:///$id.pdf", id, format, null, progress = progress, lastOpenedAt = 1234L)
    private fun ready(store: ReadingStatsStore, books: List<LibraryBook> = emptyList()) =
        runBlocking { store.start(books); store.awaitReady() }

    @Test fun autoFinishesAt999ProgressWith60Seconds() {
        val s = newStore(); ready(s, listOf(book("b1")))
        runBlocking { s.addTime("b1", mapOf(today to 60_000)); s.flushNow() }
        s.observeProgress("b1", 0.999f, "PDF")
        assertTrue(s.snapshot().books["b1"]!!.finished)
        assertNull(s.snapshot().books["b1"]!!.finishOverride)
    }

    @Test fun doesNotAutoFinishWith59Seconds() {
        val s = newStore(); ready(s, listOf(book("b1")))
        runBlocking { s.addTime("b1", mapOf(today to 59_000)); s.flushNow() }
        s.observeProgress("b1", 1f, "PDF")
        assertFalse(s.snapshot().books["b1"]!!.finished)
    }

    @Test fun manualUnfinishBlocksAutoFinish() {
        val s = newStore(); ready(s, listOf(book("b1")))
        runBlocking { s.addTime("b1", mapOf(today to 60_000)); s.flushNow() }
        s.setFinished("b1", false, manual = true)
        s.observeProgress("b1", 1f, "PDF")
        assertFalse(s.snapshot().books["b1"]!!.finished)
        assertEquals(false, s.snapshot().books["b1"]!!.finishOverride)
    }

    @Test fun manualFinishCreatesRecordWithoutTime() {
        val s = newStore(); ready(s, listOf(book("b1")))
        s.setFinished("b1", true, manual = true, at = 999L)
        val record = s.snapshot().books["b1"]!!
        assertTrue(record.finished); assertEquals(999L, record.finishedAt); assertEquals(true, record.finishOverride)
        assertEquals(0L, record.totalMs)
    }

    @Test fun backfillMarksOnlyFullProgressNonNoteBooks() {
        val s = newStore()
        ready(s, listOf(book("pdf", 1f), book("note", 1f, "NOTE"), book("epub", .5f, "EPUB")))
        assertEquals(setOf("pdf"), s.snapshot().books.keys)
        assertTrue(s.snapshot().books["pdf"]!!.finished)
        assertEquals(1234L, s.snapshot().books["pdf"]!!.finishedAt)
        assertEquals(1, s.snapshot().finishedCount)
    }

    @Test fun zeroTimeFinishedRecordSurvivesUnfinish() {
        val s = newStore(); ready(s, listOf(book("pdf", 1f)))
        s.setFinished("pdf", false, manual = true)
        assertTrue(s.snapshot().books.containsKey("pdf"))
        assertFalse(s.snapshot().books["pdf"]!!.finished)
    }

    @Test fun backfillIsIdempotentAndKeepsExistingOverride() {
        val d = File(temp.root, "stats/v1").apply { mkdirs() }
        File(d, "pdf.json").writeText(ReadingStatsCodec.encode(
            BookReadingStats("pdf", finished = false, finishOverride = false)
        ))
        val s = ReadingStatsStore(d, wallClock = { wall() }, zone = ZoneOffset.UTC)
        ready(s, listOf(book("pdf", 1f)))
        assertFalse(s.snapshot().books["pdf"]!!.finished)
        assertEquals(false, s.snapshot().books["pdf"]!!.finishOverride)
    }

    @Test fun pendingSetFinishedBeforeReadyIsApplied() {
        val s = newStore()
        s.setFinished("pdf", true, manual = true)
        ready(s, listOf(book("pdf", 0f)))
        assertTrue(s.snapshot().books["pdf"]!!.finished)
        assertTrue(s.snapshot().books["pdf"]!!.finishOverride == true)
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.FinishedBookTest"`

Expected: assertions fail because `observeProgress`/`backfill` are no-ops or missing.

- [ ] **Step 3: Implement finished/backfill behavior**

- `setFinished(bookId, finished, manual, at)`:
  - If no record exists: if `finished == false` return (no record); if `finished == true` create `BookReadingStats(bookId)`.
  - If `manual`: `finishedAt = if (finished) at else null`; `finishOverride = finished`.
  - If `!manual`: return if `record.finishOverride == false` or `record.finished`; set `finished=true`, `finishedAt=at`, `finishOverride=null`.
  - Mark dirty, notify, schedule flush.
- `observeProgress(bookId, progress, format)`: return if `format.equals("NOTE", true)`; return if `progress < 0.999f`; record must exist; return if `record.finishOverride == false` or `record.finished` or `record.totalMs < 60_000L`; call auto `setFinished(bookId, true, manual = false, at = wallClock())`.
- `backfill(books)`:
  - If not ready, queue a Backfill mutation and replay on load.
  - For each book: skip `format == NOTE`; skip if `progress < 0.999f`; skip if `records` already contains `book.id`; create `BookReadingStats(bookId, lastReadAt=book.lastOpenedAt, finished=true, finishedAt=book.lastOpenedAt.takeIf { it > 0 } ?: wallClock(), finishOverride=null)`, mark dirty.
  - `start(books)` applies backfill during load after replay/orphan cleanup and before ready/notify; notify and flush dirty.
  - Later `backfill(books)` runs on the IO scope, notifies and flushes.

- [ ] **Step 4: Run both store test classes**

Run: `./gradlew.bat :app:testDebugUnitTest --tests "com.localreader.twinleaf.stats.ReadingStatsStoreTest" --tests "com.localreader.twinleaf.stats.FinishedBookTest"`

Expected: all tests pass.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/stats/ReadingStatsStore.kt app/src/test/java/com/localreader/twinleaf/stats/FinishedBookTest.kt
git commit -m "feat: detect finished books and backfill progress"
```

---

### Task 6: Integrate stats into `ReaderController`

**Files:**
- Modify: `app/src/main/java/com/localreader/twinleaf/ui/ReaderController.kt`
- Test: `app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsControllerTest.kt`

**Interfaces:**
- Consumes: Task 3 `ReadingTimeTracker`, Task 4/5 `ReadingStatsStore`.
- Produces:
  ```kotlin
  sealed interface ReaderState {
      data object Shelf : ReaderState
      data object Loading : ReaderState
      data class Ready(val book: BookSession, val record: LibraryBook) : ReaderState
      data class Note(val record: LibraryBook) : ReaderState
      data class Error(val message: String) : ReaderState
      data object Stats : ReaderState
  }
  // ReaderController additions:
  var stats: ReadingStatsSnapshot
  val statsLoading: Boolean
  val statsReadFailed: Boolean
  val statsSaveFailed: Boolean
  fun openStats()
  fun closeStats()
  suspend fun openFromStats(record: LibraryBook)
  fun onBack()
  fun onAppForeground()
  fun onAppBackground()
  fun noteInteraction()
  fun markFinished(bookId: String, finished: Boolean)
  fun refreshStats()
  fun retryStats()
  fun closeBook() // existing, now returns to returnState
  ```

- [ ] **Step 1: Write failing controller tests**

```kotlin
@RunWith(AndroidJUnit4::class)
class ReadingStatsControllerTest {
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun clear() {
        File(context.filesDir, "stats").deleteRecursively()
        context.getSharedPreferences("twinleaf_library", 0).edit().clear().commit()
    }

    @Test fun openStatsAndBackReturnToShelf() {
        val c = ReaderController(context)
        c.openStats(); assertEquals(ReaderState.Stats, c.state)
        c.onBack(); assertEquals(ReaderState.Shelf, c.state)
        c.dispose()
    }

    @Test fun noteOpenDoesNotCreateStatsFile() {
        val note = LibraryRepository(context).createNote("note", null)
        val c = ReaderController(context)
        runBlocking { c.open(note) }
        assertTrue(c.state is ReaderState.Note)
        assertFalse(File(context.filesDir, "stats/v1/${note.id}.json").exists())
        c.dispose()
    }

    @Test fun openFromStatsReturnsToStatsAfterClose() {
        val note = LibraryRepository(context).createNote("note", null)
        val c = ReaderController(context)
        runBlocking { c.openFromStats(note) }
        assertTrue(c.state is ReaderState.Note)
        c.closeBook()
        assertEquals(ReaderState.Stats, c.state)
        c.dispose()
    }

    @Test fun removeBookDeletesStatsFile() {
        val note = LibraryRepository(context).createNote("note", null)
        val file = File(context.filesDir, "stats/v1/${note.id}.json").apply {
            parentFile!!.mkdirs()
            writeText(ReadingStatsCodec.encode(BookReadingStats(note.id, days = mapOf(LocalDate.now() to 60_000))))
        }
        val c = ReaderController(context); c.refreshLibrary()
        c.removeBook(note)
        val end = SystemClock.uptimeMillis() + 5000
        while (file.exists() && SystemClock.uptimeMillis() < end) SystemClock.sleep(50)
        assertFalse(file.exists())
        c.dispose()
    }
}
```

- [ ] **Step 2: Run controller tests to verify they fail**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsControllerTest`

Expected: compilation failure (`ReaderState.Stats`, methods missing). If no emulator is attached, run `./gradlew.bat :app:assembleDebugAndroidTest` and record that device execution is pending.

- [ ] **Step 3: Implement controller integration**

- Construct `ReadingStatsStore` with `directory = File(appContext.filesDir, "stats/v1")`, `onChanged = { snapshot -> mainScope.launch { stats = snapshot } }`, and start it with the initial `library`.
- Construct `ReadingTimeTracker` with `monotonic = { SystemClock.elapsedRealtime() }`, `wall = { System.currentTimeMillis() }`, `onFlush = { id, days -> statsStore.addTime(id, days) }`.
- Add `mainScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)`, `tickJob`, and `returnState: ReaderState = ReaderState.Shelf`.
- `startTicker()` launches `while (isActive) { delay(ReadingTimeTracker.TICK_MS); tracker.tick() }`; `stopTicker()` cancels it. Never have more than one tick job.
- `endReadingSession()`: capture `Ready` record; `stopTicker()`; `tracker.stop()`; if ready, `statsStore.observeProgress(record.id, record.progress, record.format)` after stop so final time is included.
- Public `open(record)` sets `returnState = Shelf`, calls private `openInternal(record)`. Public `open(uri, ...)` sets `returnState = Shelf`, calls private `openUri(...)`. `openFromStats(record)` sets `returnState = Stats`, calls `openInternal(record)`. `openInternal` for NOTE: `endReadingSession()`, requestId++, close old book, update position, `state = Note`; for PDF/EPUB: private `openUri`.
- On successful `openUri`: after `state = Ready(book, record)`, call `tracker.start(record.id)`, `startTicker()`, `statsStore.observeProgress(record.id, record.progress, record.format)`, and `statsStore.backfill(library)` after library reload.
- `savePdfPosition`/`savePdfScroll`/`saveEpubPosition`: call `tracker.noteInteraction()`; after updating current record call `statsStore.observeProgress(updated.id, updated.progress, updated.format)`.
- `closeBook()`: `++requestId`; `endReadingSession()`; capture/close `Ready.book`; `state = returnState`; if returning to Shelf reset `returnState = Shelf`.
- `onBack()`: `Stats -> closeStats()`, `Shelf -> Unit`, else `closeBook()`.
- `returnToShelf()`: `returnState = Shelf`; `closeBook()`.
- `openStats()`: if already Stats return; end session/close any current book; `returnState = Shelf`; `state = Stats`; `refreshStats()`.
- `closeStats()`: `state = Shelf`; `returnState = Shelf`.
- `onAppForeground()`: if state is Ready, `tracker.resume()` and `startTicker()`; always `refreshStats()`. `onAppBackground()`: `tracker.pause()` and `stopTicker()`. `noteInteraction()` delegates to tracker.
- `markFinished(bookId, finished)`: `statsStore.setFinished(bookId, finished, manual = true)`.
- `removeBook(record)`: if state Shelf, `library = repository.remove(record.id)` then `statsStore.removeBook(record.id)`.
- `refreshLibrary()`: `library = repository.load()`; `statsStore.backfill(library)`; for each non-NOTE book call `statsStore.observeProgress(id, progress, format)`; `refreshStats()`.
- `createNote`: end session, `returnState = Shelf`, existing behavior.
- `refreshStats()`: `stats = statsStore.snapshot()`. `retryStats()`: `statsStore.retry()`. `statsLoading = !stats.loaded`; `statsReadFailed = stats.loadFailed`; `statsSaveFailed = stats.saveFailed` (derived properties).
- `dispose()`: `endReadingSession()`; `statsStore.close()`; `mainScope.cancel()`; `cleanup.cancel()`.
- Keep existing `requestId` cancellation and close-old-book behavior intact.

- [ ] **Step 4: Run controller tests and existing JVM tests**

Run: `./gradlew.bat :app:testDebugUnitTest`

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsControllerTest`

Expected: JVM suite green; controller tests pass on emulator.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/ui/ReaderController.kt app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsControllerTest.kt
git commit -m "feat: integrate reading stats into ReaderController"
```

---

### Task 7: Bar chart and calendar heatmap components

**Files:**
- Create: `app/src/main/java/com/localreader/twinleaf/ui/components/ReadingBarChart.kt`
- Create: `app/src/main/java/com/localreader/twinleaf/ui/components/ReadingHeatmap.kt`
- Test: `app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsComponentsTest.kt`

**Interfaces:**
- Consumes: `DayReading`, `StatsPeriod`, `ReadingStatsFormat`, `ReadingStatsMath`, `LocalReaderDark`.
- Produces:
  ```kotlin
  @Composable
  fun ReadingBarChart(
      days: List<DayReading>,
      period: StatsPeriod,
      today: LocalDate,
      selectedDate: LocalDate,
      onSelect: (LocalDate) -> Unit,
      modifier: Modifier = Modifier,
      barHeight: Dp = 120.dp,
  )

  @Composable
  fun ReadingHeatmap(
      days: List<DayReading>,
      today: LocalDate,
      selectedDate: LocalDate,
      onSelect: (LocalDate) -> Unit,
      modifier: Modifier = Modifier,
  )
  ```

- [ ] **Step 1: Write failing component tests**

```kotlin
@RunWith(AndroidJUnit4::class)
class ReadingStatsComponentsTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.of(2026, 12, 6)

    @Test fun weekBarChartExposesBarsAndSelectsDay() {
        val days = (0..6).map { i -> DayReading(LocalDate.of(2026, 11, 30).plusDays(i.toLong()),
            listOf(0L, 18_000L, 48_000L, 0L, 41_000L, 63_000L, 20_000L)[i] * 60_000L) }
        var selected: LocalDate? = null
        compose.setContent { MaterialTheme {
            ReadingBarChart(days, StatsPeriod.WEEK, today, today.minusDays(1), onSelect = { selected = it })
        } }
        compose.onNodeWithContentDescription("周三，阅读 48 分钟").performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 12, 2), selected) }
    }

    @Test fun emptyMonthBarChartShowsEmptyMessage() {
        val days = (1..31).map { DayReading(LocalDate.of(2026, 12, it), 0L) }
        compose.setContent { MaterialTheme {
            ReadingBarChart(days, StatsPeriod.MONTH, today, today, onSelect = {})
        } }
        compose.onNodeWithText("这段时间还没有阅读").assertIsDisplayed()
    }

    @Test fun heatmapSelectsPastDayAndDescribesIt() {
        val days = (1..31).map { DayReading(LocalDate.of(2026, 12, it), if (it == 5) 4_320_000L else 0L) }
        var selected: LocalDate? = null
        compose.setContent { MaterialTheme {
            ReadingHeatmap(days, today, today, onSelect = { selected = it })
        } }
        compose.onNodeWithContentDescription("12月5日，阅读1小时12分").performClick()
        compose.runOnIdle { assertEquals(LocalDate.of(2026, 12, 5), selected) }
        compose.onNodeWithContentDescription("12月8日，无阅读").assertExists() // future cell still present but not selectable
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsComponentsTest`

Expected: compilation failure (components missing). If no device: `assembleDebugAndroidTest` and record emulator run pending.

- [ ] **Step 3: Implement `ReadingBarChart`**

- Root `Box`/`Column` with fixed `barHeight`; `maxMs = days.maxOfOrNull { it.ms } ?: 0`; bars use `ReadingStatsMath.barFraction`; zero days have no bar; non-zero bars use `animateFloatAsState(targetValue = fraction, animationSpec = tween(250, easing = FastOutSlowInEasing))` (or `snap` when animator scale is 0).
- Colors: normal bar `primary`; today `Color(0xFFC59A4A)` light / `Color(0xFFD8B36A)` dark; selected bar 2dp `primary` outline; track/baseline `surfaceVariant`.
- Week: `Row` of 7 weighted columns with top value (`formatBarValue`) and bottom weekday label (`weekdayLabel` single char `一`..`日`); numeric label `—` for 0; day label.
- Month: bars weighted; labels only day 1, 5, 10, 15, 20, 25, last day; no per-bar value labels; thin bars (max 14dp).
- Empty (all zero): show centered text “这段时间还没有阅读” over the empty plot area; still render baseline.
- Selection: clickable bar column calls `onSelect(day.date)`; selected date has outline; `today` bar gold.
- Semantics: week bars `contentDescription = "${weekdayLabel(date)}，阅读 ${if (ms == 0) "0 分钟" else formatDuration(ms)}"`; month root `semantics { contentDescription = "本月阅读 ${formatDuration(totalMs)}" }` and individual month bars `clearAndSetSemantics {}` after clickable to avoid 31 focus targets; heatmap cells remain individually accessible.
- Test tag not required; component uses `Text` for week labels/values.

- [ ] **Step 4: Implement `ReadingHeatmap`**

- Weekday header row `一 二 三 四 五 六 日` (10sp `onSurfaceVariant`).
- Build leading nulls from `days.first().date.dayOfWeek.value - 1`; chunk into 7-column rows padded to 7.
- Each non-null cell: 20dp high, 5dp radius, 4dp gap; color level `ReadingStatsMath.heatLevel(ms, maxMs)`:
  - 0 → `surfaceVariant`; 1..4 → `primary.copy(alpha = 0.12f/0.30f/0.55f/0.80f)` on `surface`.
  - Future (`date > today`) → transparent with no click.
  - Selected → 2dp `primary` border.
  - Clickable when `date <= today`: `onSelect(date)`; semantics `contentDescription = formatHeatDescription(date, ms)`; future cells semantics `"${formatMonthDay(date)}，无阅读"` and no click.
- `Box`/`Column` weights fill available width; no horizontal scroll.

- [ ] **Step 5: Run component tests**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsComponentsTest`

Expected: 3 tests pass on emulator.

- [ ] **Step 6: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/ui/components/ReadingBarChart.kt app/src/main/java/com/localreader/twinleaf/ui/components/ReadingHeatmap.kt app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsComponentsTest.kt
git commit -m "feat: add reading stats chart components"
```

---

### Task 8: Reading statistics screen

**Files:**
- Create: `app/src/main/java/com/localreader/twinleaf/ui/ReadingStatsScreen.kt`
- Test: `app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsScreenTest.kt`

**Interfaces:**
- Consumes: `LibraryBook`, `ReadingStatsSnapshot`, `StatsPeriod`, `BookStatsFilter`, `ReadingStatsFormat`, `ReadingStatsMath`, `ReadingBarChart`, `ReadingHeatmap`, `displayTitle(book)` from `LibraryScreen.kt`, `LocalReaderDark`.
- Produces:
  ```kotlin
  data class ReadingStatsUiState(
      val period: StatsPeriod = StatsPeriod.WEEK,
      val filter: BookStatsFilter = BookStatsFilter.ALL,
      val selectedDayEpochDay: Long? = null, // null = default today, show period total
  )

  @Composable
  fun ReadingStatsScreen(
      books: List<LibraryBook>,
      stats: ReadingStatsSnapshot,
      loading: Boolean,
      readFailed: Boolean,
      saveFailed: Boolean,
      uiState: ReadingStatsUiState,
      onUiStateChange: (ReadingStatsUiState) -> Unit,
      listState: LazyListState,
      onBack: () -> Unit,
      onOpenBook: (LibraryBook) -> Unit,
      onMarkFinished: (String, Boolean) -> Unit,
      onRetry: () -> Unit,
      onRefresh: () -> Unit,
  )
  ```

- [ ] **Step 1: Write failing screen tests**

```kotlin
@RunWith(AndroidJUnit4::class)
class ReadingStatsScreenTest {
    @get:Rule val compose = createComposeRule()
    private val today = LocalDate.now()
    private val finishedBook = LibraryBook("b1", "file:///b1.pdf", "置身事内", "PDF", null, progress = 1f)
    private val readingBook = LibraryBook("b2", "file:///b2.epub", "人类简史", "EPUB", null, progress = .82f)

    private fun snapshot(total: Long = 152_280_000) = ReadingStatsSnapshot(
        books = mapOf(
            "b1" to BookReadingStats("b1", totalMs = 22_320_000, days = mapOf(today to 22_320_000), lastReadAt = 2, finished = true, finishedAt = 2),
            "b2" to BookReadingStats("b2", totalMs = 10_800_000, days = mapOf(today to 10_800_000), lastReadAt = 1),
        ),
        totalMs = total, byDay = mapOf(today to 3_600_000), finishedCount = 1,
        readingDays = 86, averagePerReadingDayMs = 1_770_000, currentStreak = 7,
        lastFinishedBookId = "b1", loaded = true,
    )

    private val ui = mutableStateOf(ReadingStatsUiState())
    private var back = false
    private var marked: Pair<String, Boolean>? = null
    private var retried = 0

    private fun show(
        snapshot: ReadingStatsSnapshot = snapshot(),
        loading: Boolean = false,
        readFailed: Boolean = false,
    ) {
        compose.setContent {
            MaterialTheme {
                ReadingStatsScreen(
                    books = listOf(finishedBook, readingBook), stats = snapshot, loading = loading,
                    readFailed = readFailed, saveFailed = false, uiState = ui.value,
                    onUiStateChange = { ui.value = it }, listState = rememberLazyListState(),
                    onBack = { back = true }, onOpenBook = {},
                    onMarkFinished = { id, value -> marked = id to value },
                    onRetry = { retried++ }, onRefresh = {},
                )
            }
        }
    }

    @Test fun emptyStateShowsCopyAndBackButton() {
        show(ReadingStatsSnapshot(loaded = true))
        compose.onNodeWithText("翻开一本书，阅读时长会记录在这里").assertIsDisplayed()
        compose.onNodeWithText("去书架挑一本").performClick()
        compose.runOnIdle { assertTrue(back) }
    }

    @Test fun rendersHeroMetricsAndBookList() {
        show()
        listOf("42 小时 18 分", "已读完", "最近：置身事内", "阅读天数", "29 分钟",
            "每本书阅读时长", "置身事内", "6 小时 12 分")
            .forEach { compose.onNodeWithText(it).assertExists() }
    }

    @Test fun periodSwitchResetsSelectedDay() {
        ui.value = ReadingStatsUiState(selectedDayEpochDay = today.minusDays(1).toEpochDay())
        show()
        compose.onNodeWithTag("stats-period-MONTH").performClick()
        compose.runOnIdle {
            assertEquals(StatsPeriod.MONTH, ui.value.period)
            assertNull(ui.value.selectedDayEpochDay)
        }
    }

    @Test fun filterChipsShowOnlyFinishedBooks() {
        show()
        compose.onNodeWithTag("stats-filter-FINISHED").performClick()
        compose.onNodeWithText("人类简史").assertDoesNotExist()
        compose.onNodeWithText("置身事内").assertExists()
    }

    @Test fun bookMenuCallsMarkFinished() {
        show()
        compose.onNodeWithContentDescription("管理《置身事内》").performClick()
        compose.onNodeWithText("取消读完").performClick()
        compose.runOnIdle { assertEquals("b1" to false, marked) }
    }

    @Test fun failureBannersInvokeRetry() {
        show(readFailed = true)
        compose.onNodeWithText("部分统计记录读取失败，已重新开始记录。").assertIsDisplayed()
        compose.onNodeWithText("重试").performClick()
        compose.runOnIdle { assertEquals(1, retried) }
    }

    @Test fun migrationNoteShowsWhenFinishedButNoTime() {
        show(snapshot(total = 0).copy(finishedCount = 1, readingDays = 0, averagePerReadingDayMs = 0, currentStreak = 0))
        compose.onNodeWithText("阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。").assertIsDisplayed()
    }

    @Test fun darkAndNarrowLayoutRenderContent() {
        compose.setContent {
            CompositionLocalProvider(LocalReaderDark provides true) {
                MaterialTheme(colorScheme = darkColorScheme()) {
                    Box(Modifier.width(600.dp)) {
                        ReadingStatsScreen(
                            books = listOf(finishedBook), stats = snapshot(), loading = false,
                            readFailed = false, saveFailed = false, uiState = ui.value,
                            onUiStateChange = { ui.value = it }, listState = rememberLazyListState(),
                            onBack = {}, onOpenBook = {}, onMarkFinished = { _, _ -> },
                            onRetry = {}, onRefresh = {},
                        )
                    }
                }
            }
        }
        compose.onNodeWithText("累计阅读").assertIsDisplayed()
        compose.onNodeWithText("每本书阅读时长").assertIsDisplayed()
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsScreenTest`

Expected: compilation failure (`ReadingStatsScreen` missing). If no device: `assembleDebugAndroidTest`.

- [ ] **Step 3: Implement `ReadingStatsScreen`**

Structure and behavior:

- `today`: local `var today by remember { mutableStateOf(LocalDate.now()) }` + `LaunchedEffect(Unit)` loop that delays until next local midnight and updates; `LaunchedEffect(today) { onRefresh() }`.
- `BoxWithConstraints` (fillMaxSize) → `wide = maxWidth >= 840.dp`; top bar fixed, then `LazyColumn(state = listState, contentPadding = PaddingValues(horizontal = if (wide) 24.dp else 16.dp, vertical = 16.dp), verticalArrangement = Arrangement.spacedBy(16.dp))`.
- Top bar: height 56dp, back `IconButton` with `Icons.AutoMirrored.Rounded.ArrowBack` contentDescription “返回书架” → `onBack`; title “阅读统计” 20sp SemiBold; right month pill `formatMonthLabel(YearMonth.from(today))` 12sp in `surfaceVariant` capsule.
- Loading: if `loading`, render skeleton items (hero/metrics/chart placeholders using `surfaceVariant`, optional 1.2s alpha pulse) instead of data content; keep top bar.
- Banners (above content or first lazy item): `readFailed` → “部分统计记录读取失败，已重新开始记录。” + “重试” → `onRetry`; `saveFailed` → “部分阅读时长尚未保存” + “重试” → `onRetry`.
- Hero card: gradient as spec (light/dark from `LocalReaderDark.current`), label “累计阅读”, `formatDuration(stats.totalMs)` (0 → “0 分钟”), subline:
  - total == 0 → “开始阅读后，这里会记录你的时间”
  - else `本周 ${formatDuration(weekTotal)} · 日均 ${if (avg==0L) "—" else formatDuration(avg)} · 阅读 ${stats.readingDays} 天`
  - ring progress `min(stats.currentStreak / 7f, 1f)`, center streak + “连续天数”, semantics “连续阅读 X 天”.
- Metrics (`wide`: 300dp right column; narrow: 3 equal cards in a row, no subtext):
  - finished value `${stats.finishedCount} 本`, label “已读完”, subtext `lastFinishedBookId` → “最近：${displayTitle(book)}” else “还没有读完的书”.
  - reading days value `${stats.readingDays} 天`, label “阅读天数”, subtext “本周 ${weekReadingDays} 天”.
  - average value `if (avg==0L) "—" else formatDuration(avg)`, label “日均时长”, subtext “本周 ${formatDuration(weekTotal)}”.
- Chart card:
  - `selectedExplicit = uiState.selectedDayEpochDay?.let(LocalDate::ofEpochDay)`; effective selected = explicit ?: today.
  - `periodDays = if (uiState.period == WEEK) weekDays(today) else monthDays(today)`; `dayReadings = periodDays.map { DayReading(it, stats.byDay[it] ?: 0) }`; total = periodTotal.
  - Header: “阅读”, segmented control “本周”/“本月” (period change → `uiState.copy(period = next, selectedDayEpochDay = null)`), subtitle: if explicit == null → `共 ${formatDuration(total)}` else `formatSelectedDay(explicit, stats.byDay[explicit] ?: 0)`. Add `Modifier.testTag("stats-period-${it.name}")` to each period segment for tests.
  - `ReadingBarChart(dayReadings, uiState.period, today, effectiveSelected, onSelect = { onUiStateChange(uiState.copy(selectedDayEpochDay = it.toEpochDay())) }, barHeight = if (wide) 120.dp else 104.dp)`.
- Calendar card:
  - Header “阅读日历”, `formatMonthLabel(YearMonth.from(today))`, right: if explicit == null → `已读 ${monthDays.count { (stats.byDay[it] ?: 0) >= 60_000 }} 天` else `formatCalendarSelection(explicit, stats.byDay[explicit] ?: 0)`.
  - `ReadingHeatmap(monthDayReadings, today, effectiveSelected, onSelect = same update)`; legend `少` + 4 swatches (primary alpha 12/30/55/80) + `多`.
- Book list:
  - Build items from `books` excluding `format.equals("NOTE", true)` and keeping only `stats.books[book.id] != null`; pair with stats. Apply filter: ALL all, READING `!finished`, FINISHED `finished`. Sort: totalMs desc, finished desc, lastReadAt desc, title lowercase asc. `count = filtered.size`.
  - Header: “每本书阅读时长”, “按累计时长排序”, filter chips “全部/在读/读完” (selected `primary`), “共 $count 本”. Add `Modifier.testTag("stats-filter-${filter.name}")` to each chip for tests.
  - If all items empty: copy “翻开一本书，阅读时长会记录在这里” + button “去书架挑一本” → `onBack`.
  - Filter empty: “没有符合条件的书”.
  - Rows: cover 40×56 using `customCoverPath ?: coverPath` with `produceState`/`BitmapFactory` (fallback gradient + icon/title); title 14sp SemiBold max 2 lines; meta: finished → gold badge “读完” (light `#FBF4E5/#8A6A25/#EAD7AE`, dark `#3A3222/#E3C98F/#5A4A2E`), else 3dp progress bar + percent; time `if (totalMs == 0L) "—" else formatDuration(totalMs)`; 32dp MoreVert contentDescription `管理《${displayTitle(book)}》`; click row → `onOpenBook(book)`; menu items “打开书籍” and `if (finished) "取消读完" else "标记为读完"` → `onMarkFinished(book.id, !finished)`.
  - Layout: wide rows chunked(2) with 16dp gap; narrow single column. Use `LazyColumn` items (header + row chunks) so lists stay lazy; style rows with surface background/border to read as one card.
- Footer: if `stats.totalMs == 0L && stats.finishedCount > 0`, info text “阅读时长从 3.1.0 开始记录；已读完状态按原有进度补全。”.
- Colors/typography/tokens: use spec §10.15; hero colors, gold, badges, radii, spacing, sp sizes. Use `LocalReaderDark.current` for dark palette.
- Accessibility: content descriptions as specified; filter chips text; chart/heatmap semantics from components; buttons 48dp; hero ring semantics.

- [ ] **Step 4: Run screen tests**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsScreenTest`

Expected: all 8 tests pass on emulator.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/ui/ReadingStatsScreen.kt app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsScreenTest.kt
git commit -m "feat: add reading statistics screen"
```

---

### Task 9: Shelf entry and book-management “finished” action

**Files:**
- Modify: `app/src/main/java/com/localreader/twinleaf/ui/LibraryScreen.kt`
- Modify: `app/src/main/java/com/localreader/twinleaf/ui/BookManagementDialog.kt`
- Test: `app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsEntryTest.kt`

**Interfaces:**
- Consumes: `ReadingStatsSnapshot`.
- Produces:
  - `LibraryScreen` adds trailing parameters with defaults:
    ```kotlin
    onOpenStats: () -> Unit = {},
    stats: ReadingStatsSnapshot = ReadingStatsSnapshot(),
    onMarkFinished: (String, Boolean) -> Unit = { _, _ -> },
    ```
  - `BookManagementDialog` adds:
    ```kotlin
    finished: Boolean = false,
    onMarkFinished: (Boolean) -> Unit = {},
    ```
  - Header stats icon: `Icons.Rounded.BarChart`, contentDescription “阅读统计”, placed between the `+` menu `Box` and the `MoreVert` `Box`, enabled when `!selecting`, `tint = Ocean`.
  - More menu first item “阅读统计” with same icon; then existing divider/OneDrive etc.
  - Management dialog for non-NOTE books shows `TextButton` “标记为读完” / “取消读完”, invokes `onMarkFinished(!finished)` then `onDismiss()`.

- [ ] **Step 1: Write failing entry tests**

```kotlin
@RunWith(AndroidJUnit4::class)
class ReadingStatsEntryTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun clear() { context.getSharedPreferences("twinleaf_library", 0).edit().clear().commit() }

    @Test fun statsIconCallsOnOpenStats() {
        var opened = false
        compose.setContent { MaterialTheme {
            LibraryScreen(books = emptyList(), onOpen = {}, onAdd = {}, onRemove = {}, onOpenStats = { opened = true })
        } }
        compose.onNodeWithContentDescription("阅读统计").performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun moreMenuContainsReadingStats() {
        var opened = false
        compose.setContent { MaterialTheme {
            LibraryScreen(books = emptyList(), onOpen = {}, onAdd = {}, onRemove = {}, onOpenStats = { opened = true })
        } }
        compose.onNodeWithContentDescription("书架更多").performClick()
        compose.onNodeWithText("阅读统计").performClick()
        compose.runOnIdle { assertTrue(opened) }
    }

    @Test fun managementDialogShowsFinishedAction() {
        var marked: Boolean? = null
        compose.setContent { MaterialTheme {
            BookManagementDialog(
                book = LibraryBook("b1", "file:///b1.pdf", "书", "PDF", null),
                finished = false, onChanged = {}, onDismiss = {}, onRemove = {},
                onMarkFinished = { marked = it },
            )
        } }
        compose.onNodeWithText("标记为读完").performClick()
        compose.runOnIdle { assertEquals(true, marked) }
    }
}
```

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsEntryTest`

Expected: compilation failure (new parameters/components missing).

- [ ] **Step 3: Implement entry and dialog changes**

- `LibraryScreen`: add imports `Icons.Rounded.BarChart`, `ReadingStatsSnapshot`; add params; insert icon button; add menu item; when constructing `BookManagementDialog`, pass `finished = stats.books[book.id]?.finished == true` and `onMarkFinished = { next -> onMarkFinished(book.id, next) }`.
- `BookManagementDialog`: add params; in the main dialog `Column`, for non-NOTE add the toggle button before the remove button; preserve existing Note rename/other rows.
- Do not change the remove confirmation copy in this task; the existing “阅读记录会清除” already matches the new behavior.
- Note: `LibraryScreen`’s `refresh()`/`onChanged` remains unchanged; stats updates flow through `ReaderController.stats`.

- [ ] **Step 4: Run entry tests**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsEntryTest`

Expected: 3 tests pass on emulator.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/ui/LibraryScreen.kt app/src/main/java/com/localreader/twinleaf/ui/BookManagementDialog.kt app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsEntryTest.kt
git commit -m "feat: add reading stats shelf entry and finished action"
```

---

### Task 10: Wire `TwinLeafApp`, lifecycle, pointer, and stats navigation

**Files:**
- Modify: `app/src/main/java/com/localreader/twinleaf/ui/TwinLeafApp.kt`
- Test: `app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsNavigationTest.kt`

**Interfaces:**
- Consumes: `ReaderController` additions from Task 6; `ReadingStatsScreen`, `ReadingStatsUiState` from Task 8; `LibraryScreen` additions from Task 9.
- Produces: navigation/back/lifecycle/pointer behavior; hoisted `ReadingStatsUiState` and `LazyListState` in `TwinLeafApp`.

- [ ] **Step 1: Write failing navigation tests**

Use `createComposeRule()` and `TwinLeafApp()` directly (the rule provides a host Activity); clear prefs/stats before `setContent`.

```kotlin
@RunWith(AndroidJUnit4::class)
class ReadingStatsNavigationTest {
    @get:Rule val compose = createComposeRule()
    private val context = InstrumentationRegistry.getInstrumentation().targetContext
    @Before fun clear() {
        File(context.filesDir, "stats").deleteRecursively()
        context.getSharedPreferences("twinleaf_library", 0).edit().clear().commit()
    }

    @Test fun statsIconOpensStatsAndBackReturnsToShelf() {
        compose.setContent { TwinLeafTheme { TwinLeafApp() } }
        compose.onNodeWithContentDescription("阅读统计").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("累计阅读").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("返回书架").performClick()
        compose.onNodeWithText("我的书架").assertIsDisplayed()
    }

    @Test fun openingBookFromStatsReturnsToStats() {
        val pdf = pdfFixture(context) // one-page PDF in cacheDir, same pattern as ReaderV2Test.fixture()
        val uri = Uri.fromFile(pdf)
        val repo = LibraryRepository(context)
        runBlocking { BookSessionFactory.open(context, uri).use { repo.addOrRefresh(it) } }
        compose.setContent { TwinLeafTheme { TwinLeafApp() } }
        compose.onNodeWithContentDescription("阅读统计").performClick()
        compose.onNodeWithText(pdf.nameWithoutExtension).performClick()
        compose.waitUntil(30_000) {
            compose.onAllNodesWithContentDescription("返回书架").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithContentDescription("返回书架").performClick()
        compose.waitUntil(5_000) {
            compose.onAllNodesWithText("累计阅读").fetchSemanticsNodes().isNotEmpty()
        }
        compose.onNodeWithText("累计阅读").assertIsDisplayed()
    }
}
```

Use a one-page PDF fixture with PDFBox like `ReaderV2Test.fixture()`; close the file/session after seeding. If the shelf card title uses the PDF file name with `.pdf` stripped, assert with `displayTitle`-equivalent.

- [ ] **Step 2: Run tests to verify they fail**

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsNavigationTest`

Expected: compilation failure/unresolved Stats state. If no emulator: `assembleDebugAndroidTest`.

- [ ] **Step 3: Implement `TwinLeafApp` wiring**

- Add hoisted state near the controller:
  ```kotlin
  var statsUi by remember { mutableStateOf(ReadingStatsUiState()) }
  val statsListState = rememberLazyListState()
  ```
- Add activity lifecycle observer using `val activity = context as? ComponentActivity` + `DisposableEffect(activity)`:
  - `ON_RESUME` → `controller.onAppForeground()`
  - `ON_PAUSE` → `controller.onAppBackground()`
  - remove observer in `onDispose`.
- Add reading pointer observer to the root `Box` only when `controller.state is ReaderState.Ready`:
  ```kotlin
  Modifier.pointerInput(Unit) {
      awaitPointerEventScope {
          while (true) { awaitPointerEvent(PointerEventPass.Initial); controller.noteInteraction() }
      }
  }
  ```
  Do not consume events.
- `shelfVisible = state is Shelf || state is Error || state is Stats`.
- `BackHandler(state !is Shelf) { controller.onBack() }`.
- `when` branch `ReaderState.Stats`:
  ```kotlin
  ReadingStatsScreen(
      books = controller.library,
      stats = controller.stats,
      loading = controller.statsLoading,
      readFailed = controller.statsReadFailed,
      saveFailed = controller.statsSaveFailed,
      uiState = statsUi,
      onUiStateChange = { statsUi = it },
      listState = statsListState,
      onBack = controller::closeStats,
      onOpenBook = { book -> scope.launch { controller.openFromStats(book) } },
      onMarkFinished = controller::markFinished,
      onRetry = controller::retryStats,
      onRefresh = controller::refreshStats,
  )
  ```
- `LibraryScreen` call pass `onOpenStats = controller::openStats`, `stats = controller.stats`, `onMarkFinished = controller::markFinished`.
- Keep existing Loading/Error/Note/Ready branches and `DisposableEffect(controller)`.
- Keep `statsUi`/`statsListState` across Stats → Ready → Stats; reset not required on leaving to shelf (spec allows keeping).

- [ ] **Step 4: Run navigation tests and full JVM tests**

Run: `./gradlew.bat :app:testDebugUnitTest`

Run: `./gradlew.bat :app:connectedDebugAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.localreader.twinleaf.ReadingStatsNavigationTest`

Expected: JVM suite green; both navigation tests pass on emulator.

- [ ] **Step 5: Commit**

```bash
git add app/src/main/java/com/localreader/twinleaf/ui/TwinLeafApp.kt app/src/androidTest/java/com/localreader/twinleaf/ReadingStatsNavigationTest.kt
git commit -m "feat: wire reading stats navigation and session lifecycle"
```

---

### Task 11: Version bump, README, verification record, and release checks

**Files:**
- Modify: `app/build.gradle.kts` (`versionName = "3.1.0"`, `versionCode = 34`)
- Modify: `README.md` (add 3.1.0 section at top)
- Create: `verification/VERIFICATION-3.1.0.md`

**Interfaces:**
- Consumes: all prior tasks.
- Produces: release metadata and verification evidence.

- [ ] **Step 1: Bump version and document the feature**

- `app/build.gradle.kts`: `versionName = "3.1.0"`, `versionCode = 34`.
- `README.md` top section `## 3.1.0 更新`, bullets:
  - 新增阅读统计页：累计阅读时长、已读完本数、阅读天数、日均时长、连续阅读天数、本周/本月每日柱状图、当月阅读日历、每本书阅读时长。
  - 阅读时长只统计 PDF / EPUB 前台有效阅读，退到后台、锁屏、离开阅读页和 5 分钟无操作不累计；无限笔记不计入。
  - 阅读时长从 3.1.0 开始记录；旧书按原有进度回填“已读完”。
  - 统计仅保存在本机，不参与 OneDrive 同步；删除书会清除该书统计。
  - 手动“标记为读完/取消读完”与自动判定规则。
- `verification/VERIFICATION-3.1.0.md`: record date, changes, exact commands and actual results; include the manual checklist from spec §12.3 with pass/fail/unchecked status. Do not fabricate test counts or device results.

- [ ] **Step 2: Run build, JVM tests, Android test compilation, and lint**

Run in order:

```powershell
./gradlew.bat :app:testDebugUnitTest
./gradlew.bat :app:assembleDebug
./gradlew.bat :app:assembleDebugAndroidTest
./gradlew.bat :app:lintDebug
```

Expected: `BUILD SUCCESSFUL` for each; record exact test counts in `verification/VERIFICATION-3.1.0.md`. If an emulator is attached, also run `./gradlew.bat :app:connectedDebugAndroidTest` and record results; otherwise note emulator/device verification is pending.

- [ ] **Step 3: Review diff and commit**

```bash
git status --short
git diff --stat
git add app/build.gradle.kts README.md verification/VERIFICATION-3.1.0.md
git commit -m "release: 3.1.0 reading statistics"
```

Expected: only intended files staged; no build outputs, `.superpowers/`, or APK/keystore files.

---

## Self-Review Notes

- Spec coverage checked: §5/§6 -> Tasks 1–6; §7 -> Task 5; §8 -> Tasks 2, 4, 5; §9 -> Tasks 6, 9, 10; §10/§11 -> Tasks 7–10; §12 -> tests in Tasks 1–10 plus manual checklist in Task 11; §13 -> Task 11.
- Deliberate file-layout refinement: `ReadingStatsCodec.kt`, `ReadingStatsFormat.kt`, `ReadingStatsMath.kt`, and `StatsFile.kt` are split out of the spec’s indicative `ReadingStatsModels.kt`/store index for focused tests; public names in the spec remain the source of truth.
- `ReadingStatsSnapshot` adds `loadFailed` and `saveFailed` flags (needed for the spec’s read/write failure banners). `hasRecord` is represented by presence in `snapshot.books`.
- No task adds a runtime library, permission, sync channel, notes counter, social comparison, or history-month navigation.
