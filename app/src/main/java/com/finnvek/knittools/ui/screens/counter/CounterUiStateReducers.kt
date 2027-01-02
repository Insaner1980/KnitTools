package com.finnvek.knittools.ui.screens.counter

import com.finnvek.knittools.domain.calculator.CounterState
import com.finnvek.knittools.domain.calculator.ReminderLogic
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.DEFAULT_READING_GUIDE_FRACTION
import com.finnvek.knittools.domain.model.DEFAULT_READING_LINE_Y_FRACTION
import com.finnvek.knittools.domain.model.RowReminder

internal val CounterUiState.shouldLeaveCounter: Boolean
    get() = !isRestoringProject && projectsLoaded && projects.isEmpty() && projectId == null

internal fun CounterUiState.withStartedProject(project: CounterProject): CounterUiState =
    copy(
        projectId = project.id,
        pendingProjectDeletionSession = null,
        remindersLoadedProjectId = null,
        countersLoadedProjectId = null,
        patternLoadedProjectId = null,
        documentsLoadedProjectId = null,
        sessionsLoadedProjectId = null,
        hasSessions = false,
        isRestoringProject = false,
        isCompleted = project.isCompleted,
        completedAt = project.completedAt,
        projectName = project.name,
        mainCounterName = project.mainCounterName,
        // CPD-OFF: Ruudun paikallinen Compose-rakenne pidetaan vastuun yhteydessa.
        counter = CounterState(count = project.count, stepSize = project.stepSize),
        canUndo = false,
        craftType = project.craftType,
        mainCounterLabelType = project.mainCounterLabelType,
        mainCounterCustomLabel = project.mainCounterCustomLabel,
        secondaryCount = project.secondaryCount,
        secondaryCounterUsed = project.secondaryCounterUsed,
        notes = project.notes,
        nextStep = project.nextStep,
        notesCreated = project.notesCreated,
        notesSaveFailed = false,
        canUseNotes = canCreateNotes || project.notesCreated,
        canUseSecondaryCounter = canCreateSecondaryCounter || project.secondaryCounterUsed,
        sectionName = project.sectionName,
        stitchCount = project.stitchCount,
        stitchTrackingEnabled = project.stitchTrackingEnabled,
        currentStitch = project.currentStitch,
        linkedPattern = null,
        projectDocuments = emptyList(),
        projectDocumentAvailability = emptyMap(),
        // CPD-ON
        patternUri = null,
        patternName = null,
        currentPatternPage = 0,
        readingLineEnabled = false,
        readingLineYFraction = DEFAULT_READING_LINE_Y_FRACTION,
        readingLineFollowCurrentRow = true,
        verticalReadingGuideEnabled = false,
        verticalReadingGuideXFraction = DEFAULT_READING_GUIDE_FRACTION,
        patternRowMapping = null,
        totalRows = project.totalRows,
        targetRows = project.targetRows,
        linkedYarns = emptyList(),
        projectYarnNotes = emptyList(),
        reminders = emptyList(),
        projectCounters = emptyList(),
        latestPhotos = emptyList(),
        showCountRecoveryHint = false,
        activeAlert = null,
        reminderStartRow = null,
        dismissedReminderTrigger = null,
        sessionSeconds = 0,
        sessionStartConflict = sessionStartConflict?.takeIf { it.requestedProjectId == project.id },
        totalSessionMinutes = 0,
    )

internal fun CounterUiState.withObservedProject(
    project: CounterProject,
    confirmedCount: Int? = project.count,
    countWritePending: Boolean = false,
): CounterUiState {
    val observedCounter = CounterState(count = project.count, stepSize = project.stepSize)
    val projectReminders = reminders.filter { it.projectId == project.id }
    val start = if (project.id == projectId) reminderStart(project.count) else null
    val dismissal =
        dismissedReminderTrigger?.takeIf {
            confirmedCount == null || it.row == confirmedCount ||
                (countWritePending && it.pendingActionAtDismissal != null)
        }
    return copy(
        projectName = project.name,
        mainCounterName = project.mainCounterName,
        isCompleted = project.isCompleted,
        completedAt = project.completedAt,
        counter = observedCounter,
        craftType = project.craftType,
        mainCounterLabelType = project.mainCounterLabelType,
        mainCounterCustomLabel = project.mainCounterCustomLabel,
        secondaryCount = project.secondaryCount,
        secondaryCounterUsed = project.secondaryCounterUsed,
        notes = project.notes,
        nextStep = project.nextStep,
        notesCreated = project.notesCreated,
        canUseNotes = canCreateNotes || project.notesCreated,
        canUseSecondaryCounter = canCreateSecondaryCounter || project.secondaryCounterUsed,
        sectionName = project.sectionName,
        stitchCount = project.stitchCount,
        stitchTrackingEnabled = project.stitchTrackingEnabled,
        currentStitch = project.currentStitch,
        linkedPattern = linkedPattern?.takeIf { it.id == project.linkedPatternId },
        totalRows = project.totalRows,
        targetRows = project.targetRows,
        dismissedReminderTrigger = dismissal,
        reminderStartRow = start,
        activeAlert = activeReminder(projectReminders, project.count, dismissal, start),
    )
}

private fun CounterUiState.reminderStart(next: Int): Int? =
    when {
        next > counter.count -> counter.count
        next == counter.count -> reminderStartRow
        else -> null
    }

internal fun CounterUiState.withCounterChange(
    updatedCounter: CounterState,
    resetStitch: Boolean,
    confirmedCount: Int? = updatedCounter.count,
): CounterUiState {
    val dismissal = dismissedReminderTrigger?.takeIf { confirmedCount == null || it.row == confirmedCount }
    val start = reminderStart(updatedCounter.count)
    return copy(
        counter = updatedCounter,
        currentStitch = if (resetStitch) 0 else currentStitch,
        dismissedReminderTrigger = dismissal,
        reminderStartRow = start,
        activeAlert = activeReminder(selectedProjectReminders(reminders), updatedCounter.count, dismissal, start),
    )
}

internal fun CounterUiState.withReminderList(reminders: List<RowReminder>): CounterUiState {
    val projectReminders = selectedProjectReminders(reminders)
    return copy(
        reminders = reminders,
        activeAlert = activeReminder(projectReminders, counter.count, dismissedReminderTrigger, reminderStartRow),
    )
}

internal fun CounterUiState.withDismissedReminder(
    reminderId: Long,
    pendingAction: Long? = null,
): CounterUiState {
    val dismissedIds = dismissedReminderTrigger?.takeIf { it.row == counter.count }?.reminderIds.orEmpty()
    val dismissal = DismissedReminderTrigger(dismissedIds + reminderId, counter.count, pendingAction)
    return copy(
        activeAlert = activeReminder(selectedProjectReminders(reminders), counter.count, dismissal, reminderStartRow),
        dismissedReminderTrigger = dismissal,
    )
}

internal fun CounterUiState.withCommittedCounterAction(actionVersion: Long): CounterUiState {
    val pendingAtDismissal = dismissedReminderTrigger?.pendingActionAtDismissal ?: return this
    if (actionVersion <= pendingAtDismissal) return this
    return copy(
        activeAlert = activeReminder(selectedProjectReminders(reminders), counter.count, null, reminderStartRow),
        dismissedReminderTrigger = null,
    )
}

private fun CounterUiState.selectedProjectReminders(source: List<RowReminder>): List<RowReminder> =
    source.filter { reminder -> projectId == null || reminder.projectId == projectId }

private fun activeReminder(
    reminders: List<RowReminder>,
    currentRow: Int,
    dismissedReminderTrigger: DismissedReminderTrigger?,
    previousRow: Int?,
): RowReminder? =
    reminders.firstOrNull { reminder ->
        ReminderLogic.reached(reminder, previousRow, currentRow) &&
            (
                dismissedReminderTrigger == null ||
                    reminder.id !in dismissedReminderTrigger.reminderIds ||
                    dismissedReminderTrigger.row != currentRow
            )
    }
