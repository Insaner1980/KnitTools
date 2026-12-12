package com.finnvek.knittools.ui.screens.insights

import com.finnvek.knittools.domain.calculator.MainCounterLabelSlot
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.KnitSession
import com.finnvek.knittools.domain.model.MainCounterLabelType
import com.finnvek.knittools.repository.SessionInsightsFacts
import com.finnvek.knittools.ui.screens.insights.SessionMetrics.contributionFrom
import com.finnvek.knittools.ui.screens.insights.SessionMetrics.dailySecondContributions
import com.finnvek.knittools.ui.screens.insights.SessionMetrics.paceBucketContributions
import java.time.DayOfWeek
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun insightsPreviousStart(params: InsightsQueryParams): LocalDate? {
    val start =
        InsightsViewModel.rangeStartDate(
            params.timeRange,
            params.currentDate,
            params.firstDayOfWeek,
        ) ?: return null
    return when (params.timeRange) {
        TimeRange.THIS_WEEK -> start.minusWeeks(1)
        TimeRange.THIS_MONTH -> start.minusMonths(1)
        TimeRange.ALL_TIME -> null
    }
}

/** Säilyttää vain koonnit, ei istuntorivejä eikä erälistaa. */
internal class InsightsSessionAccumulator(
    private val params: InsightsQueryParams,
    val facts: SessionInsightsFacts,
) {
    private val firstDay = params.firstDayOfWeek
    private val rangeDate = params.startMillis?.let { Instant.ofEpochMilli(it).atZone(params.zone).toLocalDate() }
    private val previousStart = insightsPreviousStart(params)
    private val previousSeconds = mutableMapOf<LocalDate, Long>()
    private val projects = mutableMapOf<Long, SessionMetricSummary>()
    private val projectUnits = mutableMapOf<Long, MainCounterLabelSlot?>()
    private val lastSessionStarts = facts.projects.associate { it.projectId to it.lastSessionAt }
    private val lastSessionDates = mutableMapOf<Long, LocalDate>()
    val allSessionsMeasureRows: Boolean
        get() = projectUnits.isNotEmpty() && projectUnits.values.all { it?.labelType == MainCounterLabelType.ROWS }
    val activeDates = InsightsActivityDates()

    /** Putki on aikavälistä riippumaton: peräkkäiset aktiiviset päivät koko historiasta tähän päivään. */
    val streakDates = InsightsActivityDates()
    val firstDate: LocalDate? = facts.firstSessionDate
    var summary = SessionMetricSummary(0, 0, 0)
        private set

    private fun millis(date: LocalDate) = date.atStartOfDay(params.zone).toInstant().toEpochMilli()

    private val axis =
        insightsChartAxis(params.timeRange, params.currentDate, firstDate?.coerceAtMost(params.currentDate), firstDay)
    private val chart =
        SessionPaceAccumulator(
            listOfNotNull(params.startMillis, axis.bucketStarts.firstOrNull()?.let(::millis)).maxOrNull(),
            axis.interval,
            params.zone,
            firstDay,
            axis.bucketStarts.lastOrNull(),
        )
    val fabric =
        SessionPaceAccumulator(
            millis(projectFabricWindowStart(params.currentDate, firstDay)),
            PaceGroupingInterval.DAY,
            params.zone,
            firstDay,
            params.currentDate,
        )

    fun add(session: KnitSession) {
        recordLastSessionDate(session)
        val contribution = session.contributionFrom(params.startMillis, params.zone)
        if (contribution != null) {
            summary += contribution
            if (session.projectId !in projectUnits) {
                projectUnits[session.projectId] = session.counterUnit
            } else if (projectUnits[session.projectId] != session.counterUnit) {
                projectUnits[session.projectId] = null
            }
            projects[session.projectId] = (projects[session.projectId] ?: SessionMetricSummary(0, 0, 0)) + contribution
        }
        val daily = session.dailySecondContributions(LocalDate.MIN, params.zone)
        daily.forEach { (date, seconds) ->
            if (!date.isAfter(params.currentDate)) streakDates.add(date)
            // Count dates in the displayed calendar range, even when a past instant has a later stored-zone date.
            if ((rangeDate == null || !date.isBefore(rangeDate)) &&
                !date.isAfter(params.currentDate)
            ) {
                activeDates.add(date)
            }
            if (previousStart != null && !date.isBefore(previousStart) && date.isBefore(requireNotNull(rangeDate))) {
                previousSeconds[date] = addSessionSeconds(previousSeconds[date] ?: 0L, seconds)
            }
        }
        chart.add(session)
        if (params.timeRange == TimeRange.ALL_TIME) fabric.add(session)
    }

    private fun recordLastSessionDate(session: KnitSession) {
        if (session.startedAt == lastSessionStarts[session.projectId]) {
            lastSessionDates[session.projectId] =
                Instant.ofEpochMilli(session.startedAt).atZone(session.analyticsZoneOr(params.zone)).toLocalDate()
        }
    }

    fun chart(interval: PaceGroupingInterval): SessionPaceAccumulator {
        require(interval == axis.interval)
        return chart
    }

    fun trend(): InsightsTrend? =
        previousStart?.let {
            insightsTrend(
                summary.totalSeconds,
                previousPeriodSeconds(previousSeconds, it, requireNotNull(rangeDate), params.currentDate),
            )
        }

    fun timePerProject(projectList: List<CounterProject>): List<ProjectTime> {
        val names = projectList.associate { it.id to it.name }
        val measured = facts.projects.mapNotNull { project -> projects[project.projectId]?.let { project to it } }
        val minutes = apportionDisplayMinutes(measured.map { it.second.totalSeconds })
        return measured
            .mapIndexed { index, (project, metric) ->
                ProjectTime(
                    project.projectId,
                    names[project.projectId],
                    minutes[index],
                    metric.totalRows,
                    project.lastSessionAt,
                    lastSessionDates[project.projectId]
                        ?: Instant.ofEpochMilli(project.lastSessionAt).atZone(params.zone).toLocalDate(),
                    metric.totalSeconds,
                    projectUnits[project.projectId],
                )
            }.sortedWith(compareByDescending<ProjectTime> { it.totalMinutes }.thenByDescending { it.lastSessionAt })
    }
}

private operator fun SessionMetricSummary.plus(other: SessionMetricSummary) =
    SessionMetricSummary(
        addSessionSeconds(totalSeconds, other.totalSeconds),
        totalRows + other.totalRows,
        sessionCount + other.sessionCount,
    )

internal class SessionPaceAccumulator(
    private val start: Long?,
    private val interval: PaceGroupingInterval,
    private val zone: ZoneId,
    private val firstDay: DayOfWeek,
    private val lastBucket: LocalDate? = null,
) {
    val values = mutableMapOf<Long, MutableMap<LocalDate, PaceBucketMetric>>()

    fun add(session: KnitSession) {
        val contributions = session.paceBucketContributions(start, interval, zone, firstDay)
        contributions.forEach { (date, metric) ->
            if (!metric.hasActivity) return@forEach
            if (lastBucket != null && date.isAfter(lastBucket)) return@forEach
            val project = values.getOrPut(session.projectId) { mutableMapOf() }
            val old = project[date]
            project[date] =
                PaceBucketMetric(
                    addSessionSeconds(old?.totalSeconds ?: 0L, metric.totalSeconds),
                    (old?.totalRows ?: 0L) + metric.totalRows,
                    0f,
                )
        }
    }
}

internal fun currentStreak(
    dates: Set<LocalDate>,
    today: LocalDate,
): Int {
    var date = if (today in dates) today else today.minusDays(1)
    var streak = 0
    while (date in dates) {
        streak++
        date = date.minusDays(1)
    }
    return streak
}
