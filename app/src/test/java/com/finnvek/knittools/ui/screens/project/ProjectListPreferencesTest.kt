package com.finnvek.knittools.ui.screens.project

import com.finnvek.knittools.data.datastore.AppPreferences
import com.finnvek.knittools.data.datastore.ThemeMode
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.CraftType
import com.finnvek.knittools.domain.model.ProjectSortOrder
import io.mockk.every
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.onStart
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class ProjectListPreferencesTest : ProjectListViewModelFixture() {
    @Test
    fun `preferences outside the project query update content without restarting observations`() =
        runTest {
            val preferences = MutableStateFlow(AppPreferences(showCompletedProjects = true))
            val active = MutableStateFlow(listOf(CounterProject(id = 1L, name = "Active")))
            val completed = CounterProject(id = 2L, name = "Completed", isCompleted = true)
            val starts = mutableListOf<String>()
            every { preferencesManager.preferences } returns preferences.onStart { starts += "preferences" }
            every { repository.getActiveProjects(any()) } returns active.onStart { starts += "active" }
            every { repository.getCompletedProjects(any()) } returns
                flowOf(listOf(completed)).onStart { starts += "completed" }
            every { repository.observeActiveSession() } returns flowOf(null).onStart { starts += "session" }
            every { repository.observeHasAnyProject() } returns flowOf(true).onStart { starts += "hasAny" }
            val vm = createViewModel()
            runCurrent()

            preferences.value = preferences.value.copy(themeMode = ThemeMode.DARK)
            runCurrent()
            preferences.value = preferences.value.copy(hapticFeedback = false)
            runCurrent()
            preferences.value = preferences.value.copy(useImperial = true)
            runCurrent()
            preferences.value = preferences.value.copy(lastProjectCraftType = CraftType.CROCHET)
            runCurrent()

            assertEquals(preferences.value, vm.content.value.preferences)
            assertEquals(listOf(completed), vm.content.value.completed)
            active.value = listOf(active.value.single().copy(name = "Updated"))
            runCurrent()
            assertEquals(active.value, vm.content.value.active)
            assertEquals(preferences.value, vm.content.value.preferences)
            assertEquals(
                mapOf("preferences" to 1, "active" to 1, "completed" to 1, "session" to 1, "hasAny" to 1),
                starts.groupingBy { it }.eachCount(),
            )
        }

    @Test
    fun `returning to the original sort cancels stale lists and clearing the model stops observations`() =
        runTest {
            val original = AppPreferences(showCompletedProjects = true)
            val preferences = MutableStateFlow(original)
            val active = MutableStateFlow(listOf(CounterProject(id = 1L, name = "Current")))
            val completed = MutableStateFlow(listOf(CounterProject(id = 2L, name = "Done", isCompleted = true)))
            val byName = MutableSharedFlow<List<CounterProject>>()
            val completedByName = MutableSharedFlow<List<CounterProject>>()
            every { preferencesManager.preferences } returns preferences
            every { repository.getActiveProjects(original.projectSortOrder) } returns active
            every { repository.getCompletedProjects(original.projectSortOrder) } returns completed
            every { repository.getActiveProjects(ProjectSortOrder.NAME) } returns byName
            every { repository.getCompletedProjects(ProjectSortOrder.NAME) } returns completedByName
            val vm = createViewModel()
            runCurrent()
            val initial = vm.content.value
            assertEquals(completed.value, initial.completed)

            preferences.value = original.copy(projectSortOrder = ProjectSortOrder.NAME)
            runCurrent()
            assertEquals(1, byName.subscriptionCount.value)
            assertEquals(1, completedByName.subscriptionCount.value)
            byName.emit(listOf(CounterProject(id = 3L, name = "Stale")))
            runCurrent()
            assertEquals(initial, vm.content.value)

            preferences.value = original
            runCurrent()
            assertEquals(0, byName.subscriptionCount.value)
            assertEquals(0, completedByName.subscriptionCount.value)
            completedByName.emit(emptyList())
            active.value = listOf(active.value.single().copy(name = "Latest"))
            runCurrent()
            assertEquals(initial.copy(active = active.value), vm.content.value)

            preferences.value = original.copy(showCompletedProjects = false)
            runCurrent()
            assertEquals(0, completed.subscriptionCount.value)
            assertEquals(emptyList<CounterProject>(), vm.content.value.completed)
            assertEquals(1, preferences.subscriptionCount.value)
            assertEquals(1, active.subscriptionCount.value)

            viewModels.clear()
            runCurrent()
            assertEquals(0, preferences.subscriptionCount.value)
            assertEquals(0, active.subscriptionCount.value)
        }

    @Test
    fun `new sort and craft preferences wait for both matching project lists`() =
        runTest {
            val preferences = MutableStateFlow(AppPreferences(showCompletedProjects = true))
            val active = CounterProject(id = 1L, name = "Active")
            val completed = CounterProject(id = 2L, name = "Completed", isCompleted = true)
            val sortedActive = MutableSharedFlow<List<CounterProject>>(replay = 1)
            val sortedCompleted = MutableSharedFlow<List<CounterProject>>(replay = 1)
            every { preferencesManager.preferences } returns preferences
            every { repository.getActiveProjects(ProjectSortOrder.NAME) } returns sortedActive
            every { repository.getCompletedProjects(ProjectSortOrder.NAME) } returns sortedCompleted
            val vm = createViewModel()
            runCurrent()
            val original = vm.content.value
            assertFalse(original.isLoading)

            preferences.value = preferences.value.copy(projectSortOrder = ProjectSortOrder.NAME)
            runCurrent()
            sortedActive.emit(listOf(active))
            runCurrent()
            preferences.value = preferences.value.copy(lastProjectCraftType = CraftType.CROCHET)
            runCurrent()
            assertEquals(original, vm.content.value)

            sortedCompleted.emit(listOf(completed))
            runCurrent()
            assertEquals(preferences.value, vm.content.value.preferences)
            assertEquals(listOf(active), vm.content.value.active)
            assertEquals(listOf(completed), vm.content.value.completed)
        }
}
