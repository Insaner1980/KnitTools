package com.finnvek.knittools.ui.screens.library

import androidx.lifecycle.SavedStateHandle
import com.finnvek.knittools.domain.model.CounterProject
import com.finnvek.knittools.domain.model.ProgressPhoto
import com.finnvek.knittools.domain.model.SavedPattern
import com.finnvek.knittools.domain.model.SavedPatternSource
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.domain.model.YarnCardStatus
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import com.finnvek.knittools.pro.ProState
import com.finnvek.knittools.repository.CounterRepository
import com.finnvek.knittools.repository.ProgressPhotoRepository
import com.finnvek.knittools.repository.SavedPatternDeleteResult
import com.finnvek.knittools.repository.SavedPatternRepository
import com.finnvek.knittools.repository.YarnCardRepository
import com.finnvek.knittools.ui.screens.yarncard.ManualYarnCardInput
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.collect
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.io.IOException

@OptIn(ExperimentalCoroutinesApi::class)
abstract class LibraryViewModelTestFixture {
    private val testDispatcher = StandardTestDispatcher()

    protected lateinit var savedPatternRepository: SavedPatternRepository
    protected lateinit var yarnCardRepository: YarnCardRepository
    protected lateinit var progressPhotoRepository: ProgressPhotoRepository
    private lateinit var counterRepository: CounterRepository
    private lateinit var proManager: ProManager

    protected lateinit var savedPatterns: MutableStateFlow<List<SavedPattern>>
    protected lateinit var yarnCards: MutableStateFlow<List<YarnCard>>
    protected lateinit var photos: MutableStateFlow<List<ProgressPhoto>>
    private lateinit var projects: MutableStateFlow<List<CounterProject>>
    private lateinit var progressPhotosFeature: MutableStateFlow<Boolean>
    protected lateinit var yarnCardsFeature: MutableStateFlow<Boolean>

    @Before
    fun setup() {
        Dispatchers.setMain(testDispatcher)
        savedPatternRepository = mockk(relaxed = true)
        yarnCardRepository = mockk(relaxed = true)
        progressPhotoRepository = mockk(relaxed = true)
        counterRepository = mockk(relaxed = true)
        proManager = mockk()

        savedPatterns = MutableStateFlow(emptyList())
        yarnCards = MutableStateFlow(emptyList())
        photos = MutableStateFlow(emptyList())
        projects = MutableStateFlow(emptyList())
        progressPhotosFeature = MutableStateFlow(true)
        yarnCardsFeature = MutableStateFlow(true)

        every { savedPatternRepository.getCount() } returns flowOf(0)
        every { yarnCardRepository.getCardCount() } returns flowOf(0)
        every { progressPhotoRepository.getAllPhotoCount() } returns flowOf(0)
        every { savedPatternRepository.getAll() } returns savedPatterns
        every { yarnCardRepository.getAllCards() } returns yarnCards
        every { progressPhotoRepository.getAllPhotos() } returns photos
        every { counterRepository.getAllProjects() } returns projects
        every { proManager.proState } returns MutableStateFlow(ProState())
        every { proManager.hasFeature(ProFeature.PROGRESS_PHOTOS) } answers { progressPhotosFeature.value }
        every { proManager.hasFeatureFlow(ProFeature.PROGRESS_PHOTOS) } returns progressPhotosFeature
        every { proManager.hasFeature(ProFeature.UNLIMITED_YARN) } answers { yarnCardsFeature.value }
        every { proManager.hasFeatureFlow(ProFeature.UNLIMITED_YARN) } returns yarnCardsFeature
    }

    @After
    fun tearDown() {
        Dispatchers.resetMain()
    }

    protected fun createViewModel(savedStateHandle: SavedStateHandle = SavedStateHandle()) =
        LibraryViewModel(
            savedPatternRepository = savedPatternRepository,
            yarnCardRepository = yarnCardRepository,
            progressPhotoRepository = progressPhotoRepository,
            proManager = proManager,
            counterRepository = counterRepository,
            measurementCards = mockk(relaxed = true),
            savedStateHandle = savedStateHandle,
        )
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelTest : LibraryViewModelTestFixture() {
    @Test
    fun `photo count refreshes provider availability and continues observing database changes`() =
        runTest {
            val beforeResume = MutableStateFlow(1)
            val afterResume = MutableStateFlow(3)
            every { progressPhotoRepository.getAllPhotoCount() } returnsMany listOf(beforeResume, afterResume)
            val vm = createViewModel()
            val counts = mutableListOf<Int>()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) { vm.photoCount.collect { counts += it } }
            runCurrent()
            beforeResume.value = 2
            runCurrent()
            vm.refreshPhotoAvailability()
            runCurrent()
            afterResume.value = 4
            runCurrent()
            assertEquals(listOf(1, 2, 3, 4), counts)
        }

    @Test
    fun restoredLibraryDeliversUnseenErrorsOnceAndContinuesYarnSuccessIds() =
        runTest {
            val photo = progressPhoto(4L)
            coEvery { progressPhotoRepository.deletePhoto(photo) } throws IOException()
            coEvery { yarnCardRepository.deleteCards(listOf(3L)) } returns false
            coEvery { yarnCardRepository.saveCard(any()) } returnsMany listOf(null, 19L, 20L)
            val input = ManualYarnCardInput(yarnName = "Wool")
            val handle = SavedStateHandle()
            val original = createViewModel(handle)
            original.deletePhoto(photo)
            original.enterYarnSelectMode(3L)
            original.deleteSelectedYarn()
            assertTrue(original.createManualYarnCard(input))
            runCurrent()
            assertTrue(original.yarnDeleteError.showImmediately(original.yarnDeleteError.id.value))
            assertTrue(original.retryCreateManualYarnCard())
            runCurrent()
            assertEquals(1L, original.yarnSaveSuccessId.value)

            val restored = createViewModel(SavedStateHandle(handle.keys().associateWith { handle.get<Long>(it) }))
            assertTrue(restored.photoDeleteError.showImmediately(restored.photoDeleteError.id.value))
            assertFalse(restored.photoDeleteError.showImmediately(restored.photoDeleteError.id.value))
            assertTrue(restored.yarnSaveError.showImmediately(restored.yarnSaveError.id.value))
            assertFalse(restored.yarnDeleteError.showImmediately(restored.yarnDeleteError.id.value))
            assertEquals(1L, restored.yarnSaveSuccessId.value)
            restored.deletePhoto(photo)
            assertTrue(restored.createManualYarnCard(input))
            runCurrent()
            assertTrue(restored.photoDeleteError.showImmediately(restored.photoDeleteError.id.value))
            assertEquals(2L, restored.yarnSaveSuccessId.value)
        }

    @Test
    fun failedManualCreationRetainsDraftAndRetryWaitsForCommittedSuccess() =
        runTest {
            val model = createViewModel()
            runCurrent()
            val pending = CompletableDeferred<Long?>()
            coEvery { yarnCardRepository.saveCard(any()) } coAnswers { pending.await() }
            val input = ManualYarnCardInput(yarnName = "Wool")
            assertTrue(model.createManualYarnCard(input))
            runCurrent()
            assertTrue(model.isSavingYarnCard.value)
            assertTrue(model.createManualYarnCard(input.copy(yarnName = "Ignored")))
            pending.complete(null)
            runCurrent()
            assertEquals(1L, model.yarnSaveError.id.value)
            assertEquals(0L, model.yarnSaveSuccessId.value)
            assertFalse(model.isSavingYarnCard.value)
            coEvery { yarnCardRepository.saveCard(any()) } returns 19L
            assertTrue(model.retryCreateManualYarnCard())
            runCurrent()
            assertEquals(1L, model.yarnSaveSuccessId.value)
            coVerify(exactly = 2) { yarnCardRepository.saveCard(match { it.yarnName == "Wool" }) }
            coVerify(exactly = 0) { yarnCardRepository.saveCard(match { it.yarnName == "Ignored" }) }
        }

    @Test
    fun `leaving a pattern route cancels its load without affecting the next route`() =
        runTest {
            val pending = CompletableDeferred<SavedPattern?>()
            coEvery { savedPatternRepository.getById(7L) } coAnswers { pending.await() }
            val readable = savedPattern(8L).copy(localPdfUri = "content://fixture/readable.pdf")
            coEvery { savedPatternRepository.getById(8L) } returns readable
            coEvery { savedPatternRepository.isLocalPdfAvailable(readable) } returns true
            val viewModel = createViewModel()
            var previousRouteCalled = false

            val previousRoute =
                launch {
                    viewModel.loadReadablePattern(7L).first()
                    previousRouteCalled = true
                }
            advanceUntilIdle()
            previousRoute.cancel()
            pending.complete(null)
            advanceUntilIdle()

            assertFalse(previousRouteCalled)
            val currentPatternId = viewModel.loadReadablePattern(8L).first()?.id
            advanceUntilIdle()
            assertEquals(8L, currentPatternId)
        }

    @Test
    fun `transient pattern route read failure retries before delivering the row`() =
        runTest {
            var attempts = 0
            val pattern = savedPattern(7L).copy(localPdfUri = "content://fixture/readable.pdf")
            coEvery { savedPatternRepository.isLocalPdfAvailable(pattern) } returns true
            coEvery { savedPatternRepository.getById(7L) } coAnswers {
                if (++attempts == 1) throw IOException("transient read failure")
                pattern
            }
            val results = mutableListOf<SavedPattern?>()
            val viewModel = createViewModel()

            launch { results += viewModel.loadReadablePattern(7L).first() }
            advanceUntilIdle()

            assertEquals(listOf(pattern), results)
            assertEquals(2, attempts)
        }

    @Test
    fun `reader rejects a saved URI whose PDF can no longer be opened`() =
        runTest {
            val missing =
                savedPattern(7L).copy(localPdfUri = "content://fixture/removed.pdf", isAvailableOffline = true)
            coEvery { savedPatternRepository.getById(7L) } returns missing
            coEvery { savedPatternRepository.isLocalPdfAvailable(missing) } returns false
            assertEquals(null, createViewModel().loadReadablePattern(7L).first())
        }

    @Test
    fun `leaving a pattern route during read backoff prevents retry and callback`() =
        runTest {
            coEvery { savedPatternRepository.getById(7L) } throws IOException("transient read failure")
            val results = mutableListOf<SavedPattern?>()
            val viewModel = createViewModel()
            val loading = launch { results += viewModel.loadReadablePattern(7L).first() }
            runCurrent()

            loading.cancel()
            advanceUntilIdle()

            assertTrue(results.isEmpty())
            coVerify(exactly = 1) { savedPatternRepository.getById(7L) }
        }

    @Test
    fun `observed deletion cancels an in-flight file check without emitting stale details`() =
        runTest {
            val pattern = savedPattern(7L)
            val observed = MutableStateFlow<SavedPattern?>(pattern)
            val availability = CompletableDeferred<Boolean>()
            every { savedPatternRepository.observeById(pattern.id) } returns observed
            coEvery { savedPatternRepository.isLocalPdfAvailable(pattern) } coAnswers { availability.await() }
            val results = mutableListOf<SavedPatternDetail?>()
            val viewModel = createViewModel()

            val collector = launch { viewModel.observeSavedPatternDetail(pattern.id).collect { results += it } }
            runCurrent()
            observed.value = null
            advanceUntilIdle()
            availability.complete(true)
            advanceUntilIdle()

            assertEquals(listOf<SavedPatternDetail?>(null), results)
            collector.cancel()
        }

    @Test
    fun `failed pattern delete keeps selection for retry and delivers its error once after recreation`() =
        runTest {
            coEvery { savedPatternRepository.deleteByIds(listOf(1L)) } throws RuntimeException("delete failed")
            val handle = SavedStateHandle()
            val viewModel = createViewModel(handle)

            viewModel.enterPatternSelectMode(1L)
            viewModel.deleteSelectedPatterns()
            advanceUntilIdle()

            assertTrue(viewModel.isPatternSelectMode.value)
            assertEquals(setOf(1L), viewModel.selectedPatternIds.value)
            coEvery { savedPatternRepository.deleteByIds(listOf(1L)) } returns Unit
            viewModel.deleteSelectedPatterns()
            advanceUntilIdle()
            assertFalse(viewModel.isPatternSelectMode.value)
            assertTrue(viewModel.selectedPatternIds.value.isEmpty())
            coVerify(exactly = 2) { savedPatternRepository.deleteByIds(listOf(1L)) }
            assertEquals(1L, viewModel.patternDeleteErrorId.value)
            val restoredHandle = SavedStateHandle(handle.keys().associateWith { handle.get<Long>(it) })
            val restored = createViewModel(restoredHandle)
            assertTrue(restored.patternDeleteError.showImmediately(restored.patternDeleteErrorId.value))
            val reopenedHandle = SavedStateHandle(restoredHandle.keys().associateWith { restoredHandle.get<Long>(it) })
            val reopened = createViewModel(reopenedHandle)
            assertFalse(reopened.patternDeleteError.showImmediately(reopened.patternDeleteErrorId.value))
        }

    @Test
    fun `single web pattern delete navigates only after typed deletion success`() =
        runTest {
            coEvery { savedPatternRepository.getById(7L) } returns webPattern(7L)
            coEvery { savedPatternRepository.deleteWebPattern(7L) } returns SavedPatternDeleteResult.Deleted
            val viewModel = createViewModel()
            var deleted = false

            viewModel.deleteSavedPattern(7L) { deleted = true }
            advanceUntilIdle()

            assertTrue(deleted)
            assertEquals(0L, viewModel.patternDeleteErrorId.value)
            coVerify(exactly = 1) { savedPatternRepository.deleteWebPattern(7L) }
            coVerify(exactly = 0) { savedPatternRepository.deleteById(7L) }
        }

    @Test
    fun `single pattern delete stops when the initial lookup finds no row`() =
        runTest {
            coEvery { savedPatternRepository.getById(7L) } returns null
            val viewModel = createViewModel()
            var deleted = false

            viewModel.deleteSavedPattern(7L) { deleted = true }
            advanceUntilIdle()

            assertFalse(deleted)
            assertEquals(0L, viewModel.patternDeleteErrorId.value)
            coVerify(exactly = 0) { savedPatternRepository.deleteWebPattern(any()) }
            coVerify(exactly = 0) { savedPatternRepository.deleteById(any()) }
        }

    @Test
    fun `single pattern delete does not report a missing row as success or failure`() =
        runTest {
            coEvery { savedPatternRepository.getById(7L) } returns webPattern(7L)
            coEvery { savedPatternRepository.deleteWebPattern(7L) } returns SavedPatternDeleteResult.PatternMissing
            val viewModel = createViewModel()
            var deleted = false

            viewModel.deleteSavedPattern(7L) { deleted = true }
            advanceUntilIdle()

            assertFalse(deleted)
            assertEquals(0L, viewModel.patternDeleteErrorId.value)
            coVerify(exactly = 1) { savedPatternRepository.deleteWebPattern(7L) }
            coVerify(exactly = 0) { savedPatternRepository.deleteById(any()) }
        }

    @Test
    fun `single web pattern delete emits an error only for persistence failure`() =
        runTest {
            coEvery { savedPatternRepository.getById(7L) } returns webPattern(7L)
            coEvery { savedPatternRepository.deleteWebPattern(7L) } returns
                SavedPatternDeleteResult.PersistenceFailure
            val viewModel = createViewModel()
            var deleted = false

            viewModel.deleteSavedPattern(7L) { deleted = true }
            advanceUntilIdle()

            assertFalse(deleted)
            assertEquals(1L, viewModel.patternDeleteErrorId.value)
        }

    @Test
    fun `single web pattern delete does not treat a changed record type as success or failure`() =
        runTest {
            coEvery { savedPatternRepository.getById(7L) } returns webPattern(7L)
            coEvery { savedPatternRepository.deleteWebPattern(7L) } returns SavedPatternDeleteResult.NotWebPattern
            val viewModel = createViewModel()
            var deleted = false

            viewModel.deleteSavedPattern(7L) { deleted = true }
            advanceUntilIdle()

            assertFalse(deleted)
            assertEquals(0L, viewModel.patternDeleteErrorId.value)
        }

    @Test
    fun `single non-web pattern delete preserves the existing generic path`() =
        runTest {
            coEvery { savedPatternRepository.getById(8L) } returns savedPattern(8L)
            val viewModel = createViewModel()
            var deleted = false

            viewModel.deleteSavedPattern(8L) { deleted = true }
            advanceUntilIdle()

            assertTrue(deleted)
            assertEquals(0L, viewModel.patternDeleteErrorId.value)
            coVerify(exactly = 1) { savedPatternRepository.deleteById(8L) }
            coVerify(exactly = 0) { savedPatternRepository.deleteWebPattern(8L) }
        }

    @Test
    fun `failed yarn delete keeps the selection available for retry`() =
        runTest {
            coEvery { yarnCardRepository.deleteCards(listOf(2L)) } throws RuntimeException("delete failed")
            val viewModel = createViewModel()

            viewModel.enterYarnSelectMode(2L)
            viewModel.deleteSelectedYarn()
            advanceUntilIdle()

            assertTrue(viewModel.isYarnSelectMode.value)
            assertEquals(setOf(2L), viewModel.selectedYarnIds.value)
            assertEquals(1L, viewModel.yarnDeleteError.id.value)

            coEvery { yarnCardRepository.deleteCards(listOf(2L)) } returns true
            viewModel.deleteSelectedYarn()
            advanceUntilIdle()

            assertFalse(viewModel.isYarnSelectMode.value)
            assertTrue(viewModel.selectedYarnIds.value.isEmpty())
            coVerify(exactly = 2) { yarnCardRepository.deleteCards(listOf(2L)) }
        }

    @Test
    fun `manual yarn creation saves partial card with trimmed optional details`() =
        runTest {
            val savedCard = slot<YarnCard>()
            coEvery { yarnCardRepository.saveCard(any()) } returns 9L
            val viewModel = createViewModel()

            viewModel.createManualYarnCard(
                ManualYarnCardInput(
                    yarnName = "  Blue sock yarn  ",
                    brand = "  Regia  ",
                    quantity = 2,
                    weightCategory = "  Fingering  ",
                    colorName = "  Blue  ",
                    colorNumber = "  123  ",
                    dyeLot = "  A7  ",
                ),
            )
            advanceUntilIdle()

            coVerify { yarnCardRepository.saveCard(capture(savedCard)) }
            assertEquals("Blue sock yarn", savedCard.captured.yarnName)
            assertEquals("Regia", savedCard.captured.brand)
            assertEquals(2, savedCard.captured.quantityInStash)
            assertEquals("Fingering", savedCard.captured.weightCategory)
            assertEquals("Blue", savedCard.captured.colorName)
            assertEquals("123", savedCard.captured.colorNumber)
            assertEquals("A7", savedCard.captured.dyeLot)
            assertEquals(YarnCardStatus.IN_STASH, savedCard.captured.status)
        }

    @Test
    fun `manual yarn creation reports a rejected repository write`() =
        runTest {
            coEvery { yarnCardRepository.saveCard(any()) } returns null
            val viewModel = createViewModel()

            assertTrue(viewModel.createManualYarnCard(ManualYarnCardInput(yarnName = "Blue")))
            advanceUntilIdle()

            assertEquals(1L, viewModel.yarnSaveError.id.value)
        }

    @Test
    fun `manual yarn creation rejects zero quantity`() =
        runTest {
            val viewModel = createViewModel()

            viewModel.createManualYarnCard(ManualYarnCardInput(yarnName = "Blue", quantity = 0))
            advanceUntilIdle()

            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }
        }

    @Test
    fun `manual yarn creation ignores blank yarn names`() =
        runTest {
            val viewModel = createViewModel()

            viewModel.createManualYarnCard(ManualYarnCardInput(yarnName = " "))
            advanceUntilIdle()

            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }
        }

    @Test
    fun `manual yarn creation is ignored without yarn feature`() =
        runTest {
            yarnCardsFeature.value = false
            val viewModel = createViewModel()

            viewModel.createManualYarnCard(ManualYarnCardInput(yarnName = "Blue"))
            advanceUntilIdle()

            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }
        }

    @Test
    fun `rejected yarn deletion reports an error and permits retry`() =
        runTest {
            coEvery { yarnCardRepository.deleteCards(listOf(3L)) } returns false
            val viewModel = createViewModel()

            viewModel.enterYarnSelectMode(3L)
            viewModel.deleteSelectedYarn()
            advanceUntilIdle()

            assertEquals(1L, viewModel.yarnDeleteError.id.value)
            assertTrue(viewModel.isYarnSelectMode.value)
            assertEquals(setOf(3L), viewModel.selectedYarnIds.value)

            coEvery { yarnCardRepository.deleteCards(listOf(3L)) } returns true
            viewModel.deleteSelectedYarn()
            advanceUntilIdle()

            coVerify(exactly = 2) { yarnCardRepository.deleteCards(listOf(3L)) }
            assertEquals(1L, viewModel.yarnDeleteError.id.value)
        }

    @Test
    fun `failed photo delete retains the selection for retry`() =
        runTest {
            coEvery { progressPhotoRepository.deletePhotos(listOf(3L)) } throws RuntimeException("delete failed")
            val viewModel = createViewModel()

            viewModel.enterPhotoSelectMode(3L)
            viewModel.deleteSelectedPhotos()
            advanceUntilIdle()

            assertTrue(viewModel.isPhotoSelectMode.value)
            assertEquals(setOf(3L), viewModel.selectedPhotoIds.value)
            assertEquals(1L, viewModel.photoDeleteError.id.value)
        }

    @Test
    fun `failed single photo delete emits error state`() =
        runTest {
            val photo = progressPhoto(4L)
            coEvery { progressPhotoRepository.deletePhoto(photo) } throws RuntimeException("delete failed")
            val viewModel = createViewModel()

            viewModel.deletePhoto(photo)
            advanceUntilIdle()

            assertEquals(1L, viewModel.photoDeleteError.id.value)
        }

    @Test
    fun `pattern refresh removes missing selected ids and exits when none remain`() =
        runTest {
            savedPatterns.value = listOf(savedPattern(1L), savedPattern(2L))
            val viewModel = createViewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.savedPatterns.collect()
            }

            viewModel.enterPatternSelectMode(1L)
            viewModel.togglePatternSelection(2L)
            savedPatterns.value = listOf(savedPattern(2L))
            advanceUntilIdle()

            assertEquals(setOf(2L), viewModel.selectedPatternIds.value)

            savedPatterns.value = emptyList()
            advanceUntilIdle()

            assertFalse(viewModel.isPatternSelectMode.value)
            assertTrue(viewModel.selectedPatternIds.value.isEmpty())
        }

    @Test
    fun `yarn refresh removes missing selected ids and exits when none remain`() =
        runTest {
            yarnCards.value = listOf(YarnCard(id = 1L), YarnCard(id = 2L))
            val viewModel = createViewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.yarnCards.collect()
            }

            viewModel.enterYarnSelectMode(1L)
            viewModel.toggleYarnSelection(2L)
            yarnCards.value = listOf(YarnCard(id = 2L))
            advanceUntilIdle()

            assertEquals(setOf(2L), viewModel.selectedYarnIds.value)

            yarnCards.value = emptyList()
            advanceUntilIdle()

            assertFalse(viewModel.isYarnSelectMode.value)
            assertTrue(viewModel.selectedYarnIds.value.isEmpty())
        }

    @Test
    fun `photo refresh removes missing selected ids and exits when none remain`() =
        runTest {
            photos.value = listOf(progressPhoto(1L), progressPhoto(2L))
            val viewModel = createViewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.allPhotos.collect()
            }

            viewModel.enterPhotoSelectMode(1L)
            viewModel.togglePhotoSelection(2L)
            photos.value = listOf(progressPhoto(2L))
            advanceUntilIdle()

            assertEquals(setOf(2L), viewModel.selectedPhotoIds.value)

            photos.value = emptyList()
            advanceUntilIdle()

            assertFalse(viewModel.isPhotoSelectMode.value)
            assertTrue(viewModel.selectedPhotoIds.value.isEmpty())
        }

    private fun savedPattern(id: Long) =
        SavedPattern(
            id = id,
            source = SavedPatternSource.Ravelry,
            ravelryPatternId = id.toInt(),
            name = "Pattern $id",
            designerName = "Designer",
        )

    private fun webPattern(id: Long) =
        SavedPattern(
            id = id,
            source = SavedPatternSource.WebLink,
            name = "Web pattern $id",
            designerName = "",
            originalUrl = "https://example.com/pattern-$id",
            canonicalUrl = "https://example.com/pattern-$id",
        )

    private fun progressPhoto(id: Long) =
        ProgressPhoto(
            id = id,
            projectId = 1L,
            photoUri = "file://photo-$id.jpg",
            rowNumber = id.toInt(),
        )
}

@OptIn(ExperimentalCoroutinesApi::class)
class LibraryViewModelYarnRetryTest : LibraryViewModelTestFixture() {
    @Test
    fun `manual yarn retry without input reports no submission from a fresh owner`() =
        runTest {
            val viewModel = createViewModel()

            val submitted = viewModel.retryCreateManualYarnCard()
            advanceUntilIdle()

            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }
            assertEquals(0L, viewModel.yarnSaveError.id.value)
            assertFalse(submitted)
        }

    @Test
    fun `manual yarn retry submits the exact retained denied draft after entitlement arrives`() =
        runTest {
            yarnCardsFeature.value = false
            coEvery { yarnCardRepository.saveCard(any()) } returns 9L
            val viewModel = createViewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.canUseYarnCards.collect()
            }
            val input =
                ManualYarnCardInput(
                    yarnName = "  Blue sock yarn  ",
                    brand = "  Regia  ",
                    quantity = 3,
                    weightCategory = "  Fingering  ",
                    colorName = "  Blue  ",
                    colorNumber = "  123  ",
                    dyeLot = "  A7  ",
                )

            assertFalse(viewModel.createManualYarnCard(input))
            assertFalse(viewModel.retryCreateManualYarnCard())
            runCurrent()
            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }

            yarnCardsFeature.value = true
            runCurrent()
            assertTrue(viewModel.canUseYarnCards.value)
            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }

            assertTrue(viewModel.retryCreateManualYarnCard())
            runCurrent()

            val savedCard = slot<YarnCard>()
            coVerify(exactly = 1) { yarnCardRepository.saveCard(capture(savedCard)) }
            assertEquals(
                YarnCard(
                    yarnName = "Blue sock yarn",
                    brand = "Regia",
                    quantityInStash = 3,
                    weightCategory = "Fingering",
                    colorName = "Blue",
                    colorNumber = "123",
                    dyeLot = "A7",
                    status = YarnCardStatus.IN_STASH,
                    createdAt = savedCard.captured.createdAt,
                ),
                savedCard.captured,
            )
        }

    @Test
    fun `manual yarn retry consumes input before persistence and cannot submit it twice`() =
        runTest {
            yarnCardsFeature.value = false
            val persistence = CompletableDeferred<Long?>()
            coEvery { yarnCardRepository.saveCard(any()) } coAnswers { persistence.await() }
            val viewModel = createViewModel()
            backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                viewModel.canUseYarnCards.collect()
            }
            assertFalse(viewModel.createManualYarnCard(ManualYarnCardInput(yarnName = "Blue")))
            yarnCardsFeature.value = true
            runCurrent()

            assertTrue(viewModel.retryCreateManualYarnCard())
            assertFalse(viewModel.retryCreateManualYarnCard())
            runCurrent()
            assertFalse(persistence.isCompleted)
            assertFalse(viewModel.retryCreateManualYarnCard())
            coVerify(exactly = 1) { yarnCardRepository.saveCard(any()) }

            persistence.complete(9L)
            runCurrent()

            assertFalse(viewModel.retryCreateManualYarnCard())
            runCurrent()
            coVerify(exactly = 1) { yarnCardRepository.saveCard(any()) }
            assertEquals(0L, viewModel.yarnSaveError.id.value)
        }

    @Test
    fun `manual yarn retry without input permits deliberate resubmission of the recovered draft`() =
        runTest {
            coEvery { yarnCardRepository.saveCard(any()) } returns 9L
            val viewModel = createViewModel()
            val recoveredInput = ManualYarnCardInput(yarnName = "Recovered yarn", quantity = 4, dyeLot = "B2")

            assertFalse(viewModel.retryCreateManualYarnCard())
            runCurrent()
            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }

            assertTrue(viewModel.createManualYarnCard(recoveredInput))
            runCurrent()

            val savedCard = slot<YarnCard>()
            coVerify(exactly = 1) { yarnCardRepository.saveCard(capture(savedCard)) }
            assertEquals("Recovered yarn", savedCard.captured.yarnName)
            assertEquals(4, savedCard.captured.quantityInStash)
            assertEquals("B2", savedCard.captured.dyeLot)
            assertFalse(viewModel.retryCreateManualYarnCard())
            runCurrent()
            coVerify(exactly = 1) { yarnCardRepository.saveCard(any()) }
        }

    @Test
    fun `manual yarn retry rejects and consumes invalid retained input`() =
        runTest {
            val invalidInputs =
                listOf(
                    ManualYarnCardInput(yarnName = " "),
                    ManualYarnCardInput(yarnName = "Blue", quantity = 0),
                )
            for (input in invalidInputs) {
                yarnCardsFeature.value = false
                val viewModel = createViewModel()
                backgroundScope.launch(UnconfinedTestDispatcher(testScheduler)) {
                    viewModel.canUseYarnCards.collect()
                }
                assertFalse(viewModel.createManualYarnCard(input))
                yarnCardsFeature.value = true
                runCurrent()

                assertFalse(viewModel.retryCreateManualYarnCard())
                assertFalse(viewModel.retryCreateManualYarnCard())
                runCurrent()
                assertEquals(0L, viewModel.yarnSaveError.id.value)
            }
            coVerify(exactly = 0) { yarnCardRepository.saveCard(any()) }
        }
}
