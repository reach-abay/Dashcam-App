package dev.cabbage.cabcam

import java.util.Calendar

/**
 * A continuous recording session: clips that follow each other with no real gap.
 * The cam splits a drive into 1–3 minute files; this stitches them back together.
 */
data class Trip(val clips: List<Clip>, val clipSec: Int) {
    // clips are oldest-first inside a trip
    val start: Long get() = clips.first().time
    val end: Long get() = clips.last().time + clipSec
    val durationSec: Long get() = end - start
    val totalKb: Long get() = clips.sumOf { it.totalKb }
    val hasRear: Boolean get() = clips.any { it.rear != null }
    val key: String get() = "trip-$start"
}

data class Day(val dayStart: Long, val trips: List<Trip>) {
    val totalSec: Long get() = trips.sumOf { it.durationSec }
}

/** Group clips (any order) into trips, then trips into days. Newest day / trip first. */
fun buildTimeline(clips: List<Clip>, clipSec: Int): List<Day> {
    if (clips.isEmpty()) return emptyList()
    val sorted = clips.sortedBy { it.time }
    val gapLimit = clipSec + 90 // a missing minute or a slow file rollover still counts as the same drive
    val trips = mutableListOf<MutableList<Clip>>()
    for (c in sorted) {
        val cur = trips.lastOrNull()
        if (cur != null && c.time - cur.last().time <= gapLimit && sameDay(cur.last().time, c.time)) cur += c
        else trips += mutableListOf(c)
    }
    return trips.map { Trip(it, clipSec) }
        .groupBy { dayStart(it.start) }
        .map { (d, t) -> Day(d, t.sortedByDescending { it.start }) }
        .sortedByDescending { it.dayStart }
}

fun dayStart(unixSec: Long): Long = Calendar.getInstance().run {
    timeInMillis = unixSec * 1000
    set(Calendar.HOUR_OF_DAY, 0); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0); set(Calendar.MILLISECOND, 0)
    timeInMillis / 1000
}

private fun sameDay(a: Long, b: Long) = dayStart(a) == dayStart(b)

fun fmtDuration(sec: Long): String {
    val h = sec / 3600; val m = (sec % 3600) / 60
    return when {
        h > 0 -> "${h}h ${m}m"
        m > 0 -> "${m} min"
        else -> "${sec}s"
    }
}

fun fmtSize(kb: Long): String = if (kb >= 1024 * 1024) "%.1f GB".format(kb / 1024f / 1024f) else "%.0f MB".format(kb / 1024f)
