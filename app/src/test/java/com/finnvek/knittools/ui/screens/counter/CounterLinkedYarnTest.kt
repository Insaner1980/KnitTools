package com.finnvek.knittools.ui.screens.counter

import android.content.Context
import android.content.res.Resources
import com.finnvek.knittools.R
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.repository.YarnCardRepository
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class CounterLinkedYarnTest : CounterViewModelFixture() {
    @Test
    fun `editing a linked yarn refreshes its project summary without changing the project`() =
        runTest {
            val project = observedProject.value.copy(yarnCardIds = "31")
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            val yarn = YarnCard(id = 31L, yarnName = "Original", colorName = "Red", linkedProjectId = 7L)
            val cards = MutableStateFlow(listOf(yarn))
            val yarnRepository = mockk<YarnCardRepository>()
            coEvery { yarnRepository.getCards(listOf(31L)) } answers { cards.value }
            val viewModel = viewModel(yarnRepositoryOverride = yarnRepository, savedYarnCardRows = cards)
            advanceUntilIdle()
            assertEquals(listOf(LinkedYarnSummary(31L, "Original", "Red")), viewModel.uiState.value.linkedYarns)

            cards.value = listOf(yarn.copy(yarnName = "Renamed", colorName = "Blue"))
            advanceUntilIdle()

            assertEquals(listOf(LinkedYarnSummary(31L, "Renamed", "Blue")), viewModel.uiState.value.linkedYarns)
        }

    @Test
    fun `linked yarn follows lot only edits and preserves leading zeroes`() =
        runTest {
            val project = observedProject.value.copy(yarnCardIds = "31")
            observedProject.value = project
            every { repository.getActiveProjects() } returns flowOf(listOf(project))
            val yarn = YarnCard(id = 31L, yarnName = "Willow DK", colorName = "Forest", colorNumber = "044")
            val cases =
                listOf(
                    yarn.copy(dyeLot = " 068421 ") to "Forest #044, Lot 068421",
                    yarn.copy(dyeLot = "068537") to "Forest #044, Lot 068537",
                    yarn.copy(dyeLot = " ") to "Forest #044",
                    yarn.copy(colorName = "", colorNumber = "", dyeLot = "D24-07") to "Lot D24-07",
                    yarn.copy(colorName = "", colorNumber = "") to null,
                )
            val cards = MutableStateFlow(listOf(cases.first().first))
            val yarnRepository = mockk<YarnCardRepository>()
            coEvery { yarnRepository.getCards(listOf(31L)) } answers { cards.value }
            val resources = mockk<Resources>()
            every { resources.getString(R.string.yarn_color_number_short, "044") } returns "#044"
            every { resources.getString(R.string.yarn_dye_lot_short, "068421") } returns "Lot 068421"
            every { resources.getString(R.string.yarn_dye_lot_short, "068537") } returns "Lot 068537"
            every { resources.getString(R.string.yarn_dye_lot_short, "D24-07") } returns "Lot D24-07"
            val context = mockk<Context>(relaxed = true)
            every { context.resources } returns resources
            val viewModel =
                viewModel(contextOverride = context, yarnRepositoryOverride = yarnRepository, savedYarnCardRows = cards)

            for ((card, line) in cases) {
                cards.value = listOf(card)
                advanceUntilIdle()
                assertEquals(listOf(LinkedYarnSummary(31L, "Willow DK", line)), viewModel.uiState.value.linkedYarns)
            }
        }
}
