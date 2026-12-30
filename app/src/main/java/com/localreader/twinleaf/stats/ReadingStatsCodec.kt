package com.localreader.twinleaf.stats

import org.json.JSONException
import org.json.JSONObject
import java.time.LocalDate
import java.time.format.DateTimeParseException

sealed interface ReadingStatsDecodeResult {
    data class Success(val stats: BookReadingStats) : ReadingStatsDecodeResult
    data class UnsupportedVersion(val version: Int) : ReadingStatsDecodeResult
    data object Corrupt : ReadingStatsDecodeResult
}

object ReadingStatsCodec {
    const val VERSION = 1

    fun encode(stats: BookReadingStats): String {
        val daysJson = JSONObject()
        stats.days.toSortedMap().forEach { (date, ms) -> daysJson.put(date.toString(), ms) }
        val totalMs = stats.days.values.fold(0L) { total, ms -> ReadingStatsMath.saturatingAdd(total, ms) }
        return JSONObject()
            .put("version", VERSION)
            .put("bookId", stats.bookId)
            .put("totalMs", totalMs)
            .put("days", daysJson)
            .put("lastReadAt", stats.lastReadAt)
            .put("finished", stats.finished)
            .put("finishedAt", stats.finishedAt ?: JSONObject.NULL)
            .put("finishOverride", stats.finishOverride ?: JSONObject.NULL)
            .toString()
    }

    fun decode(text: String, expectedBookId: String, today: LocalDate): ReadingStatsDecodeResult {
        return try {
            val root = JSONObject(text)
            val version = root.optInt("version", -1)
            if (version > VERSION) return ReadingStatsDecodeResult.UnsupportedVersion(version)
            if (version != VERSION) return ReadingStatsDecodeResult.Corrupt

            val days = mutableMapOf<LocalDate, Long>()
            val daysJson = root.optJSONObject("days") ?: JSONObject()
            val keys = daysJson.keys()
            while (keys.hasNext()) {
                val key = keys.next()
                val ms = daysJson.optLong(key, 0L)
                if (ms <= 0L) continue
                val date = try {
                    LocalDate.parse(key)
                } catch (_: DateTimeParseException) {
                    continue
                }
                if (date > today.plusDays(1)) continue
                days[date] = ReadingStatsMath.saturatingAdd(days[date] ?: 0L, ms)
            }
            val totalMs = days.values.fold(0L) { total, ms -> ReadingStatsMath.saturatingAdd(total, ms) }
            val finishedAt = if (root.has("finishedAt") && !root.isNull("finishedAt")) {
                root.optLong("finishedAt", 0L)
            } else {
                null
            }
            val finishOverride = if (root.has("finishOverride") && !root.isNull("finishOverride")) {
                root.getBoolean("finishOverride")
            } else {
                null
            }
            ReadingStatsDecodeResult.Success(
                BookReadingStats(
                    bookId = expectedBookId,
                    totalMs = totalMs,
                    days = days,
                    lastReadAt = root.optLong("lastReadAt", 0L),
                    finished = root.optBoolean("finished", false),
                    finishedAt = finishedAt,
                    finishOverride = finishOverride,
                )
            )
        } catch (_: JSONException) {
            ReadingStatsDecodeResult.Corrupt
        } catch (_: RuntimeException) {
            ReadingStatsDecodeResult.Corrupt
        }
    }
}
