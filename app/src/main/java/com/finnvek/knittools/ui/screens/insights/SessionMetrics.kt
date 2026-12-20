package com.finnvek.knittools.ui.screens.insights

import com.finnvek.knittools.domain.model.KnitSession
import java.time.DayOfWeek
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import kotlin.math.roundToInt
import kotlin.math.roundToLong

internal data class SessionMetricSummary(
    val totalSeconds: Long,
    val totalRows: Long,
    val sessionCount: Int,
) {
    val totalMinutes: Int
        get() = secondsToDisplayMinutes(totalSeconds)

    val rowsPerHour: Float
        get() =
            if (totalSeconds <= 0L) {
                0f
            } else {
                totalRows / (totalSeconds / 3600f)
            }
}

internal data class PaceBucketMetric(
    val totalSeconds: Long,
    val totalRows: Long,
    val rowsPerHour: Float,
)

internal object SessionMetrics {
    fun summarize(
        sessions: List<KnitSession>,
        rangeStartMillis: Long?,
        zone: ZoneId,
    ): SessionMetricSummary {
        var totalSeconds = 0L
        var totalRows = 0L
        var sessionCount = 0

        sessions.forEach { session ->
            val contribution = session.contributionFrom(rangeStartMillis, zone) ?: return@forEach
            totalSeconds = addSessionSeconds(totalSeconds, contribution.totalSeconds)
            totalRows += contribution.totalRows
            sessionCount++
        }

        return SessionMetricSummary(
            totalSeconds = totalSeconds,
            totalRows = totalRows,
            sessionCount = sessionCount,
        )
    }

    fun activityDates(
        sessions: List<KnitSession>,
        earliestDate: LocalDate,
        zone: ZoneId,
    ): Set<LocalDate> =
        dailyActivitySeconds(
            sessions = sessions,
            earliestDate = earliestDate,
            zone = zone,
        ).keys

    fun paceBuckets(
        sessions: List<KnitSession>,
        rangeStartMillis: Long?,
        interval: PaceGroupingInterval,
        zone: ZoneId,
        firstDayOfWeek: DayOfWeek = DayOfWeek.MONDAY,
    ): Map<LocalDate, PaceBucketMetric> {
        val buckets = mutableMapOf<LocalDate, MutablePaceBucket>()
        sessions.forEach { session ->
            session
                .paceBucketContributions(rangeStartMillis, interval, zone, firstDayOfWeek)
                .forEach { (bucketStart, contribution) ->
                    val bucket = buckets.getOrPut(bucketStart) { MutablePaceBucket() }
                    bucket.seconds += contribution.seconds
                    bucket.rows += contribution.rows
                    bucket.totalSeconds = addSessionSeconds(bucket.totalSeconds, contribution.totalSeconds)
                    bucket.totalRows += contribution.totalRows
                }
        }
        return buckets.filterValues { it.hasActivity }.mapValues { (_, bucket) ->
            val rowsPerHour =
                if (bucket.totalSeconds <= 0L || bucket.totalRows <= 0) {
                    0f
                } else {
                    (bucket.rows / (bucket.seconds / 3600.0)).toFloat().takeIf { it.isFinite() } ?: 0f
                }
            PaceBucketMetric(
                totalSeconds = bucket.totalSeconds,
                totalRows = bucket.totalRows,
                rowsPerHour = rowsPerHour,
            )
        }
    }

    /**
     * Päiväkohtaiset sekunnit ilman pyöristystä. Kutsuja pyöristää minuuteiksi vasta
     * kun se on summannut haluamansa ikkunan, jolloin jokainen aktiivinen päivä ei
     * kasvata summaa omalla ylöspäin pyöristyksellään.
     */
    fun dailyActivitySeconds(
        sessions: List<KnitSession>,
        earliestDate: LocalDate,
        zone: ZoneId,
    ): Map<LocalDate, Long> {
        val secondsByDate = mutableMapOf<LocalDate, Long>()
        sessions.forEach { session ->
            session
                .dailySecondContributions(earliestDate, zone)
                .forEach { (date, seconds) ->
                    secondsByDate[date] = addSessionSeconds(secondsByDate[date] ?: 0L, seconds)
                }
        }
        return secondsByDate
    }

    fun KnitSession.contributionFrom(
        rangeStartMillis: Long?,
        zone: ZoneId,
    ): SessionMetricSummary? {
        val activeSeconds = activeDurationSeconds()
        if (activeSeconds <= 0L) return null

        val started = startedAt
        val ended = effectiveEndedAt()
        val range = calendarRange(rangeStartMillis, zone)
        val overlapStart = maxOf(started, range?.start ?: started)
        if (ended <= overlapStart) return null

        val duration = sessionMillisBetween(started, ended).coerceAtLeast(1.0)

        fun fraction(at: Long) = sessionMillisBetween(started, at) / duration
        val rows = workedRows()
        var includedRows = rows - scaledRows(rows, fraction(overlapStart))
        var seconds = activeSeconds - scaledSeconds(activeSeconds, fraction(overlapStart))
        range?.excluded?.let { excluded ->
            val from = maxOf(overlapStart, excluded.first)
            val to = minOf(ended, excluded.last + 1)
            if (from < to) {
                seconds -= scaledSeconds(activeSeconds, fraction(to)) - scaledSeconds(activeSeconds, fraction(from))
                includedRows -= scaledRows(rows, fraction(to)) - scaledRows(rows, fraction(from))
            }
        }
        if (seconds <= 0L) return null
        return SessionMetricSummary(
            totalSeconds = seconds,
            totalRows = includedRows.toLong(),
            sessionCount = 1,
        )
    }

    fun KnitSession.dailySecondContributions(
        earliestDate: LocalDate,
        zone: ZoneId,
    ): Map<LocalDate, Long> {
        val activeSeconds = activeDurationSeconds()
        if (activeSeconds <= 0L) return emptyMap()

        val sessionZone = analyticsZoneOr(zone)
        val started = startedAt
        val ended = effectiveEndedAt()
        if (ended <= started) return emptyMap()
        val sessionMillis = sessionMillisBetween(started, ended).coerceAtLeast(1.0)
        val boundedEarliestDate =
            maxOf(
                earliestDate,
                Instant
                    .ofEpochMilli(ended - 1L)
                    .atZone(sessionZone)
                    .toLocalDate()
                    .minusDays(MAX_SESSION_ANALYSIS_DAYS - 1L),
            )
        var cursor =
            maxOf(
                started,
                boundedEarliestDate.atStartOfDay(sessionZone).toInstant().boundedEpochMillis(),
            )
        val initialFraction = sessionMillisBetween(started, cursor) / sessionMillis
        var allocatedSeconds = scaledSeconds(activeSeconds, initialFraction)
        val contributions = mutableMapOf<LocalDate, Long>()

        while (cursor < ended) {
            val date = Instant.ofEpochMilli(cursor).atZone(sessionZone).toLocalDate()
            val nextDayStart =
                nextSessionBucketBoundary(cursor, date, PaceGroupingInterval.DAY, sessionZone, DayOfWeek.MONDAY)
            val segmentEnd = minOf(ended, nextDayStart)
            if (segmentEnd <= cursor) break
            val cumulativeFraction = sessionMillisBetween(started, segmentEnd) / sessionMillis
            val cumulativeSeconds = scaledSeconds(activeSeconds, cumulativeFraction)
            val seconds = (cumulativeSeconds - allocatedSeconds).coerceAtLeast(0L)
            allocatedSeconds = cumulativeSeconds
            if (!date.isBefore(earliestDate) && seconds > 0L) {
                contributions[date] = (contributions[date] ?: 0L) + seconds
            }
            cursor = segmentEnd
        }

        return contributions
    }

    fun KnitSession.paceBucketContributions(
        rangeStartMillis: Long?,
        interval: PaceGroupingInterval,
        zone: ZoneId,
        firstDayOfWeek: DayOfWeek,
    ): Map<LocalDate, MutablePaceBucket> {
        val activeSeconds = activeDurationSeconds()
        val rows = workedRows()
        if (activeSeconds <= 0L) return emptyMap()

        val sessionZone = analyticsZoneOr(zone)
        val started = startedAt
        val ended = effectiveEndedAt()
        if (ended <= started) return emptyMap()
        val boundedStartMillis = earliestPaceBucketStart(ended, sessionZone)
        val range = calendarRange(rangeStartMillis, zone)
        val excluded = range?.excluded
        var cursor = maxOf(started, range?.start ?: started, boundedStartMillis)
        val sessionMillis = sessionMillisBetween(started, ended).coerceAtLeast(1.0)
        val initialFraction = sessionMillisBetween(started, cursor) / sessionMillis
        var allocatedSeconds = scaledSeconds(activeSeconds, initialFraction)
        var allocatedRows = scaledRows(rows, initialFraction)
        val contributions = mutableMapOf<LocalDate, MutablePaceBucket>()

        while (cursor < ended) {
            val bucketStart =
                Instant
                    .ofEpochMilli(cursor)
                    .atZone(sessionZone)
                    .toLocalDate()
                    .bucketStart(interval, firstDayOfWeek)
            val nextBucketStartMillis =
                nextSessionBucketBoundary(cursor, bucketStart, interval, sessionZone, firstDayOfWeek)
            val segmentEnd =
                when {
                    excluded == null -> minOf(ended, nextBucketStartMillis)
                    cursor < excluded.first -> minOf(ended, nextBucketStartMillis, excluded.first)
                    cursor in excluded -> minOf(ended, excluded.last + 1)
                    else -> minOf(ended, nextBucketStartMillis)
                }
            if (segmentEnd <= cursor) break

            val fraction = sessionMillisBetween(cursor, segmentEnd) / sessionMillis
            val seconds = activeSeconds * fraction
            val bucketRows = rows * fraction
            val cumulativeFraction = sessionMillisBetween(started, segmentEnd) / sessionMillis
            val cumulativeSeconds = scaledSeconds(activeSeconds, cumulativeFraction)
            val cumulativeRows = scaledRows(rows, cumulativeFraction)
            val segmentSeconds = (cumulativeSeconds - allocatedSeconds).coerceAtLeast(0L)
            val segmentRows = cumulativeRows - allocatedRows
            allocatedSeconds = cumulativeSeconds
            allocatedRows = cumulativeRows
            if (seconds > 0.0 && (excluded == null || cursor !in excluded)) {
                val contribution = contributions.getOrPut(bucketStart) { MutablePaceBucket() }
                contribution.seconds += seconds
                contribution.rows += bucketRows
                contribution.totalSeconds += segmentSeconds
                contribution.totalRows += segmentRows
            }
            cursor = segmentEnd
        }

        return contributions
    }

    private fun earliestPaceBucketStart(
        ended: Long,
        sessionZone: ZoneId,
    ): Long =
        Instant
            .ofEpochMilli(ended - 1L)
            .atZone(sessionZone)
            .toLocalDate()
            .minusDays(MAX_SESSION_ANALYSIS_DAYS - 1L)
            .atStartOfDay(sessionZone)
            .toInstant()
            .boundedEpochMillis()

    private fun KnitSession.calendarRange(
        rangeStartMillis: Long?,
        zone: ZoneId,
    ): CalendarRange? {
        val start = rangeStartMillis ?: return null
        val date = Instant.ofEpochMilli(start).atZone(zone).toLocalDate()
        val sessionZone = analyticsZoneOr(zone)
        val midnight = date.atStartOfDay(sessionZone)
        val transition = sessionZone.rules.getTransition(date.atStartOfDay())
        // A rollback just after midnight can briefly return to the preceding date.
        val excluded =
            if (transition?.isOverlap == true && transition.dateTimeAfter.toLocalDate() < date) {
                transition.instant.boundedEpochMillis() until
                    midnight.withLaterOffsetAtOverlap().toInstant().boundedEpochMillis()
            } else {
                null
            }
        return CalendarRange(midnight.toInstant().boundedEpochMillis(), excluded)
    }

    private data class CalendarRange(
        val start: Long,
        val excluded: LongRange?,
    )
}

private const val MAX_SESSION_ANALYSIS_DAYS = 366L

internal class MutablePaceBucket(
    var seconds: Double = 0.0,
    var rows: Double = 0.0,
    var totalSeconds: Long = 0L,
    var totalRows: Long = 0L,
) {
    val hasActivity: Boolean get() = totalSeconds > 0L || totalRows != 0L
}

private fun KnitSession.activeDurationSeconds(): Long =
    when {
        durationSeconds > 0L -> durationSeconds
        durationMinutes > 0 -> durationMinutes.toLong() * 60L
        workedRows() != 0 -> 1L
        else -> 0L
    }

private fun KnitSession.effectiveEndedAt(): Long {
    if (endedAt > startedAt) return endedAt
    val start = Instant.ofEpochMilli(startedAt)
    val seconds = activeDurationSeconds().coerceAtLeast(1L)
    val remainingSeconds = Duration.between(start, Instant.ofEpochMilli(Long.MAX_VALUE)).seconds
    return if (seconds > remainingSeconds) Long.MAX_VALUE else start.plusSeconds(seconds).toEpochMilli()
}

private fun Instant.boundedEpochMillis(): Long =
    coerceIn(Instant.ofEpochMilli(Long.MIN_VALUE), Instant.ofEpochMilli(Long.MAX_VALUE)).toEpochMilli()

private fun sessionMillisBetween(
    start: Long,
    end: Long,
): Double =
    if (start < 0L && end > Long.MAX_VALUE + start) end.toDouble() - start.toDouble() else (end - start).toDouble()

internal fun addSessionSeconds(
    total: Long,
    seconds: Long,
): Long = total + seconds.coerceIn(0L, Long.MAX_VALUE - total)

// Sessions that record a start zone already store the exact counter progress.
private fun KnitSession.workedRows(): Int =
    when {
        zoneId != null || rowsWorked != 0 -> rowsWorked
        endRow > startRow -> (endRow.toLong() - startRow.toLong()).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
        else -> 0
    }

internal fun KnitSession.analyticsZoneOr(fallback: ZoneId): ZoneId =
    zoneId
        ?.let { persistedZoneId -> runCatching { ZoneId.of(persistedZoneId) }.getOrNull() }
        ?: fallback

private fun scaledSeconds(
    activeSeconds: Long,
    fraction: Double,
): Long {
    if (activeSeconds <= 0L || fraction <= 0.0) return 0L
    return (activeSeconds * fraction).roundToLong().coerceAtLeast(0L)
}

private fun scaledRows(
    rows: Int,
    fraction: Double,
): Int {
    if (fraction <= 0.0) return 0
    return (rows * fraction).roundToInt()
}

internal fun secondsToDisplayMinutes(seconds: Long): Int =
    when {
        seconds <= 0L -> 0
        else -> ((seconds - 1L) / 60L + 1L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt()
    }

private fun nextSessionBucketBoundary(
    cursorMillis: Long,
    bucketStart: LocalDate,
    interval: PaceGroupingInterval,
    zone: ZoneId,
    firstDayOfWeek: DayOfWeek,
): Long {
    val cursor = Instant.ofEpochMilli(cursorMillis)
    val midnight = bucketStart.nextBucketStart(interval).atStartOfDay(zone)
    val firstMidnight = midnight.toInstant()
    val calendarBoundary =
        if (firstMidnight > cursor) firstMidnight else midnight.withLaterOffsetAtOverlap().toInstant()
    var transition = zone.rules.nextTransition(cursor)
    while (transition != null && transition.instant < calendarBoundary) {
        val dateAfterTransition = transition.instant.atZone(zone).toLocalDate()
        if (dateAfterTransition.bucketStart(interval, firstDayOfWeek) != bucketStart) {
            return transition.instant.boundedEpochMillis()
        }
        transition = zone.rules.nextTransition(transition.instant)
    }
    return calendarBoundary.boundedEpochMillis()
}

/**
 * Jakaa osien sekunnit näyttöminuuteiksi niin, että osien summa on sama kuin
 * kokonaisuudesta laskettu minuuttiluku. Ilman tätä jokainen erikseen ylöspäin
 * pyöristetty osuus kasvattaisi listan summaa hero-lukemaan verrattuna.
 *
 * Jokainen mitattu osuus näkyy vähintään minuuttina, jottei listalla ole rivejä
 * lukemalla "0 min". Jos osuuksia on enemmän kuin kokonaisuudessa on minuutteja,
 * minimi voittaa ja summa jää tarkoituksella hieman kokonaisuutta suuremmaksi.
 */
internal fun apportionDisplayMinutes(secondsParts: List<Long>): List<Int> {
    if (secondsParts.isEmpty()) return emptyList()
    val totalSeconds = secondsParts.fold(0L, ::addSessionSeconds)
    val target = secondsToDisplayMinutes(totalSeconds)
    val minutes =
        IntArray(secondsParts.size) { index ->
            val seconds = secondsParts[index]
            if (seconds <= 0L) 0 else maxOf(1, (seconds / 60L).coerceAtMost(Int.MAX_VALUE.toLong()).toInt())
        }
    var remaining = target.toLong() - minutes.sumOf { it.toLong() }
    if (remaining < 0L && target < Int.MAX_VALUE) {
        for (index in minutes.indices.sortedByDescending { minutes[it] }) {
            if (remaining == 0L || minutes[index] <= 1) break
            val reduction = minOf(-remaining, minutes[index] - 1L).toInt()
            minutes[index] -= reduction
            remaining += reduction
        }
    }
    if (remaining <= 0) return minutes.toList()

    // Loput minuutit suurimman jäännöksen mukaan, jotta pyöristys osuu sinne missä
    // sekunteja jäi eniten yli.
    secondsParts.indices
        .filter { secondsParts[it] >= 60L }
        .sortedByDescending { secondsParts[it] % 60L }
        .forEach { index ->
            if (remaining > 0) {
                minutes[index]++
                remaining--
            }
        }
    return minutes.toList()
}
