package com.finnvek.knittools.repository

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.finnvek.knittools.App
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.RoomDatabaseTransactionRunner
import com.finnvek.knittools.domain.model.CardMeasurements
import com.finnvek.knittools.pro.ProPolicyTestControl
import com.finnvek.knittools.pro.TrialState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class MeasurementCardRepositoryTest {
    @Test
    fun freeLimitIsAtomicAndTrialCardsStayUsable() =
        runBlocking {
            assumeTrue(ProPolicyTestControl.isActive)
            val app = ApplicationProvider.getApplicationContext<App>()
            val db = Room.inMemoryDatabaseBuilder(app, KnitToolsDatabase::class.java).build()
            try {
                val repo =
                    MeasurementCardRepository(
                        db,
                        RoomDatabaseTransactionRunner(db),
                        app.proManager.get(),
                        Dispatchers.IO,
                    )
                ProPolicyTestControl.setPurchased(false)
                ProPolicyTestControl.setTrialState(TrialState())
                val data = CardMeasurements("Kaisa", shoe = "38")
                val attempts = List(2) { async(Dispatchers.IO) { repo.create(data) } }.awaitAll()
                assertEquals(1, attempts.filterNotNull().size)
                assertEquals(1, repo.count().first())
                val trial = TrialState(isActive = true, daysRemaining = 7, hasStarted = true)
                ProPolicyTestControl.setTrialState(trial)
                val id = repo.create(CardMeasurements("Lumi"))
                assertNotNull(id)
                ProPolicyTestControl.setTrialState(TrialState(hasStarted = true))
                assertNull(repo.create(CardMeasurements("Sade")))
                val card = repo.cards().first().single { it.id == id }
                val edited = card.data.copy(clothing = "M")
                assertTrue(repo.update(card, edited))
                assertFalse(repo.update(card, card.data))
                assertFalse(repo.delete(card))
                assertTrue(repo.delete(repo.cards().first().single { it.data == edited }))
                val remaining = repo.cards().first()
                assertEquals(data, remaining.single().data)
                ProPolicyTestControl.setPurchased(true)
                assertNotNull(repo.create(CardMeasurements("Sade")))
            } finally {
                db.close()
                ProPolicyTestControl.reset()
            }
        }
}
