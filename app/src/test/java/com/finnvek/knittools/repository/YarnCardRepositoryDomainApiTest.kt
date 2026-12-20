package com.finnvek.knittools.repository

import android.content.Context
import com.finnvek.knittools.data.local.CounterProjectEntity
import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.ImmediateDatabaseTransactionRunner
import com.finnvek.knittools.data.local.YarnCardEntity
import com.finnvek.knittools.domain.model.YARN_CARD_IDS_MAX_TOKENS
import com.finnvek.knittools.domain.model.YarnCard
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class YarnCardRepositoryDomainApiTest {
    private val context: Context = mockk(relaxed = true)

    @Test
    fun `yarn card repository exposes domain models and writes entities`() =
        runTest {
            val dao =
                FakeYarnCardDao(
                    yarnCards =
                        listOf(
                            YarnCardEntity(
                                id = 2L,
                                brand = "Finn Wool",
                                yarnName = "Soft DK",
                                quantityInStash = 3,
                                status = "IN_USE",
                            ),
                        ),
                )
            val repository =
                YarnCardRepository(
                    dao,
                    RepositoryDomainFakeCounterProjectDao(),
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            val cards: List<YarnCard> = repository.getAllCards().first()
            val card: YarnCard? = repository.getCard(2L)
            val savedId =
                repository.saveCard(
                    YarnCard(
                        brand = "Novita",
                        yarnName = "Nalle",
                        createdAt = 123L,
                        quantityInStash = 5,
                        status = "IN_STASH",
                    ),
                )

            assertEquals("Soft DK", cards.single().yarnName)
            assertEquals("Finn Wool", card?.brand)
            assertEquals(88L, savedId)
            assertEquals(
                YarnCardEntity(
                    brand = "Novita",
                    yarnName = "Nalle",
                    createdAt = 123L,
                    quantityInStash = 5,
                    status = "IN_STASH",
                ),
                dao.lastUpserted,
            )
        }

    @Test
    fun `yarn card repository removes deleted card ids from projects`() =
        runTest {
            val yarnDao =
                FakeYarnCardDao(
                    yarnCards =
                        listOf(
                            YarnCardEntity(id = 2L, yarnName = "Deleted"),
                        ),
                )
            val projectDao =
                RepositoryDomainFakeCounterProjectDao(
                    projects =
                        listOf(
                            CounterProjectEntity(id = 10L, yarnCardIds = "1,2,3"),
                            CounterProjectEntity(id = 11L, yarnCardIds = "2"),
                        ),
                )
            val repository =
                YarnCardRepository(
                    yarnDao,
                    projectDao,
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            repository.deleteCards(listOf(2L))

            assertEquals(mapOf(10L to "1,3", 11L to ""), projectDao.updatedYarnCardIds)
            assertEquals(listOf(2L), yarnDao.deletedIds)
        }

    @Test
    fun `yarn card repository reports rejected detail updates`() =
        runTest {
            val yarnDao = FakeYarnCardDao()
            val repository =
                YarnCardRepository(
                    yarnDao,
                    RepositoryDomainFakeCounterProjectDao(),
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            assertEquals(false, repository.updateQuantity(99L, 4))
            assertEquals(false, repository.updateStatus(99L, "USED_UP"))
            assertEquals(false, repository.updateLinkedProjectId(99L, null))
        }

    @Test
    fun `new cards require entitlement while existing cards remain editable`() =
        runTest {
            val existing = YarnCardEntity(id = 5L, yarnName = "Old")
            val yarnDao = FakeYarnCardDao(yarnCards = listOf(existing))
            val proManager = mockk<ProManager>()
            coEvery { proManager.hasFeatureAfterInitialLoad(ProFeature.UNLIMITED_YARN) } returns false
            every { proManager.hasCurrentFeature(ProFeature.UNLIMITED_YARN) } returns false
            val repository =
                YarnCardRepository(
                    yarnDao,
                    RepositoryDomainFakeCounterProjectDao(),
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                    proManager = proManager,
                )

            assertNull(repository.saveCard(YarnCard(yarnName = "New")))
            assertEquals(5L, repository.saveCard(YarnCard(id = 5L, yarnName = "Edited")))
            assertEquals("Edited", yarnDao.lastUpserted?.yarnName)
        }

    @Test
    fun `new card uses ownership confirmed while waiting for the transaction`() =
        runTest {
            val yarnDao = FakeYarnCardDao()
            val proManager = mockk<ProManager>()
            var entitled = false
            coEvery { proManager.hasFeatureAfterInitialLoad(ProFeature.UNLIMITED_YARN) } answers { entitled }
            every { proManager.hasCurrentFeature(ProFeature.UNLIMITED_YARN) } answers { entitled }
            val repository =
                YarnCardRepository(
                    yarnDao,
                    RepositoryDomainFakeCounterProjectDao(),
                    context,
                    object : DatabaseTransactionRunner {
                        override suspend fun <T> run(block: suspend () -> T): T {
                            entitled = true
                            return block()
                        }
                    },
                    UnconfinedTestDispatcher(testScheduler),
                    proManager = proManager,
                )

            assertEquals(88L, repository.saveCard(YarnCard(yarnName = "New")))
            assertEquals("New", yarnDao.lastUpserted?.yarnName)
        }

    @Test
    fun `stale and invalid quantity writes cannot recreate or corrupt cards`() =
        runTest {
            val yarnDao = FakeYarnCardDao()
            val repository =
                YarnCardRepository(
                    yarnDao,
                    RepositoryDomainFakeCounterProjectDao(),
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            assertNull(repository.saveCard(YarnCard(id = 5L, yarnName = "Deleted")))
            assertNull(repository.saveCard(YarnCard(yarnName = "Invalid", quantityInStash = -1)))
            assertNull(yarnDao.lastUpserted)
        }

    @Test
    fun `direct yarn updates preserve quantity and status invariants`() =
        runTest {
            val yarnDao = mockk<com.finnvek.knittools.data.local.YarnCardDao>(relaxed = true)
            coEvery { yarnDao.updateStatus(5L, any()) } returns 1
            val repository =
                YarnCardRepository(
                    yarnDao,
                    RepositoryDomainFakeCounterProjectDao(),
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            assertEquals(false, repository.updateQuantity(5L, -1))
            assertEquals(true, repository.updateStatus(5L, "legacy-status"))

            coVerify(exactly = 0) { yarnDao.updateQuantity(any(), any()) }
            coVerify(exactly = 1) { yarnDao.updateStatus(5L, "IN_STASH") }
        }

    @Test
    fun `quantity deltas are read and written atomically with bounds`() =
        runTest {
            val yarnDao = mockk<com.finnvek.knittools.data.local.YarnCardDao>(relaxed = true)
            var stored = YarnCardEntity(id = 5L, yarnName = "Sock", quantityInStash = 3)
            var transactionActive = false
            val runner =
                object : DatabaseTransactionRunner {
                    override suspend fun <T> run(block: suspend () -> T): T {
                        transactionActive = true
                        try {
                            return block()
                        } finally {
                            transactionActive = false
                        }
                    }
                }
            coEvery { yarnDao.getCard(5L) } answers {
                check(transactionActive)
                stored
            }
            coEvery { yarnDao.updateQuantity(5L, any()) } answers {
                check(transactionActive)
                stored = stored.copy(quantityInStash = secondArg())
                1
            }
            val repository =
                YarnCardRepository(
                    yarnDao,
                    RepositoryDomainFakeCounterProjectDao(),
                    context,
                    runner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            assertEquals(true, repository.changeQuantity(5L, 1))
            assertEquals(true, repository.changeQuantity(5L, 1))
            assertEquals(5, stored.quantityInStash)
            stored = stored.copy(quantityInStash = Int.MAX_VALUE)
            assertEquals(false, repository.changeQuantity(5L, 1))
            assertEquals(Int.MAX_VALUE, stored.quantityInStash)
        }

    @Test
    fun `yarn card save keeps linked project ids consistent`() =
        runTest {
            val yarnDao = FakeYarnCardDao()
            val projectDao =
                RepositoryDomainFakeCounterProjectDao(
                    projects =
                        listOf(
                            CounterProjectEntity(id = 10L, yarnCardIds = "1,2"),
                            CounterProjectEntity(id = 11L, yarnCardIds = "3"),
                        ),
                )
            val repository =
                YarnCardRepository(
                    yarnDao,
                    projectDao,
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            val savedId =
                repository.saveCard(
                    YarnCard(
                        brand = "Novita",
                        yarnName = "Nalle",
                        linkedProjectId = 10L,
                    ),
                )

            assertEquals(88L, savedId)
            assertEquals(10L, yarnDao.lastUpserted?.linkedProjectId)
            assertEquals(mapOf(10L to "1,2,88"), projectDao.updatedYarnCardIds)
        }

    // CPD-OFF: Testin skenaariokohtainen asetelma pidetaan paikallisena ja luettavana.
    @Test
    fun `yarn card relink removes stale project link when explicitly unlinked`() =
        runTest {
            val yarnDao =
                FakeYarnCardDao(
                    yarnCards =
                        listOf(
                            YarnCardEntity(id = 5L, yarnName = "Sock", linkedProjectId = 10L),
                        ),
                )
            val projectDao =
                RepositoryDomainFakeCounterProjectDao(
                    projects =
                        listOf(
                            CounterProjectEntity(id = 10L, yarnCardIds = "1,5"),
                            // CPD-ON
                        ),
                )
            val repository =
                YarnCardRepository(
                    yarnDao,
                    projectDao,
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            val updated = repository.updateLinkedProjectId(5L, null, expectedLinkedProjectId = 10L)

            assertEquals(true, updated)
            assertEquals(5L to null, yarnDao.lastLinkedProjectUpdate)
            assertEquals(mapOf(10L to "1"), projectDao.updatedYarnCardIds)
        }

    @Test
    fun `yarn card relink moves card id between projects`() =
        runTest {
            val yarnDao =
                FakeYarnCardDao(
                    yarnCards =
                        listOf(
                            YarnCardEntity(id = 5L, yarnName = "Sock", linkedProjectId = 10L),
                        ),
                )
            val projectDao =
                RepositoryDomainFakeCounterProjectDao(
                    projects =
                        listOf(
                            CounterProjectEntity(id = 10L, yarnCardIds = "1,5"),
                            CounterProjectEntity(id = 11L, yarnCardIds = "2"),
                        ),
                )
            val repository =
                YarnCardRepository(
                    yarnDao,
                    projectDao,
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            val updated = repository.updateLinkedProjectId(5L, 11L)

            assertEquals(true, updated)
            assertEquals(5L to 11L, yarnDao.lastLinkedProjectUpdate)
            assertEquals(mapOf(10L to "1", 11L to "2,5"), projectDao.updatedYarnCardIds)
        }

    @Test
    fun `yarn card relink rejects a target at the link budget`() =
        runTest {
            val cardId = YARN_CARD_IDS_MAX_TOKENS.toLong() + 1L
            val yarnDao =
                FakeYarnCardDao(
                    yarnCards = listOf(YarnCardEntity(id = cardId, yarnName = "Overflow")),
                )
            val projectDao =
                RepositoryDomainFakeCounterProjectDao(
                    projects =
                        listOf(
                            CounterProjectEntity(
                                id = 10L,
                                yarnCardIds = (1..YARN_CARD_IDS_MAX_TOKENS).joinToString(","),
                            ),
                        ),
                )
            val repository =
                YarnCardRepository(
                    yarnDao,
                    projectDao,
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            val updated = repository.updateLinkedProjectId(cardId, 10L)

            assertEquals(false, updated)
            assertNull(yarnDao.lastLinkedProjectUpdate)
            assertEquals(emptyMap<Long, String>(), projectDao.updatedYarnCardIds)
        }

    @Test
    fun `over limit legacy project blocks relink and deletion without partial writes`() =
        runTest {
            val legacyIds = (1..YARN_CARD_IDS_MAX_TOKENS + 1).joinToString(",")
            val yarnDao = FakeYarnCardDao(yarnCards = listOf(YarnCardEntity(id = 5L, linkedProjectId = 10L)))
            val projectDao =
                RepositoryDomainFakeCounterProjectDao(
                    projects =
                        listOf(
                            CounterProjectEntity(id = 10L, yarnCardIds = legacyIds),
                            CounterProjectEntity(id = 11L, yarnCardIds = ""),
                        ),
                )
            val repository =
                YarnCardRepository(
                    yarnDao,
                    projectDao,
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            assertEquals(false, repository.updateLinkedProjectId(5L, 11L))
            assertEquals(false, repository.deleteCard(5L))
            assertNull(yarnDao.lastLinkedProjectUpdate)
            assertEquals(emptyList<Long>(), yarnDao.deletedIds)
            assertEquals(emptyMap<Long, String>(), projectDao.updatedYarnCardIds)
        }

    @Test
    fun `detail edit preserves an over limit legacy project link`() =
        runTest {
            val yarnDao =
                FakeYarnCardDao(yarnCards = listOf(YarnCardEntity(id = 5L, yarnName = "Old", linkedProjectId = 10L)))
            val projectDao =
                RepositoryDomainFakeCounterProjectDao(
                    projects =
                        listOf(
                            CounterProjectEntity(
                                id = 10L,
                                yarnCardIds = (1..YARN_CARD_IDS_MAX_TOKENS + 1).joinToString(","),
                            ),
                        ),
                )
            val repository =
                YarnCardRepository(
                    yarnDao,
                    projectDao,
                    context,
                    ImmediateDatabaseTransactionRunner,
                    UnconfinedTestDispatcher(testScheduler),
                )

            assertEquals(5L, repository.saveCard(YarnCard(id = 5L, yarnName = "New")))
            assertEquals("New", yarnDao.lastUpserted?.yarnName)
            assertEquals(10L, yarnDao.lastUpserted?.linkedProjectId)
            assertEquals(emptyMap<Long, String>(), projectDao.updatedYarnCardIds)
        }

    @Test
    fun `yarn card save preserves existing detail-only fields when editing same card`() =
        runTest {
            for (quantity in listOf(0, 3)) {
                val existingYarnCard = detailedYarnCardEntity().copy(quantityInStash = quantity)
                val yarnDao =
                    FakeYarnCardDao(
                        yarnCards = listOf(existingYarnCard),
                    )
                val projectDao =
                    RepositoryDomainFakeCounterProjectDao(
                        projects =
                            listOf(
                                CounterProjectEntity(id = 10L, yarnCardIds = "5"),
                            ),
                    )
                val repository =
                    YarnCardRepository(
                        yarnDao,
                        projectDao,
                        context,
                        ImmediateDatabaseTransactionRunner,
                        UnconfinedTestDispatcher(testScheduler),
                    )

                val savedId = repository.saveCard(editedYarnCard())

                assertEquals(5L, savedId)
                assertEquals(
                    existingYarnCard.copy(
                        brand = "New brand",
                        yarnName = "New yarn",
                        colorName = "New color",
                        colorNumber = "34",
                        dyeLot = "B",
                        weightCategory = "Fingering",
                    ),
                    yarnDao.lastUpserted,
                )
                assertEquals(emptyMap<Long, String>(), projectDao.updatedYarnCardIds)
            }
        }
}
