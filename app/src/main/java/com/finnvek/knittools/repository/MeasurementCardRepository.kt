package com.finnvek.knittools.repository

import com.finnvek.knittools.data.local.DatabaseTransactionRunner
import com.finnvek.knittools.data.local.KnitToolsDatabase
import com.finnvek.knittools.data.local.MeasurementCardEntity
import com.finnvek.knittools.di.IoDispatcher
import com.finnvek.knittools.domain.model.CardMeasurements
import com.finnvek.knittools.domain.model.MeasurementCard
import com.finnvek.knittools.pro.ProFeature
import com.finnvek.knittools.pro.ProManager
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import javax.inject.Inject

class MeasurementCardRepository
    @Inject
    constructor(
        database: KnitToolsDatabase,
        private val transactions: DatabaseTransactionRunner,
        private val pro: ProManager,
        @param:IoDispatcher private val io: CoroutineDispatcher,
    ) {
        private val dao = database.measurementCardDao()

        fun count(): Flow<Int> = dao.observeCount().retryOnRepositoryReadFailure()

        fun cards(): Flow<List<MeasurementCard>> =
            dao
                .observeAll()
                .map { rows -> rows.map { MeasurementCard(it.id, Json.decodeFromString(it.cardJson)) } }
                .retryOnRepositoryReadFailure()
                .flowOn(io)

        // Existing cards remain editable after a trial ends. Only new cards count against the free limit.
        suspend fun create(data: CardMeasurements): Long? =
            withContext(io) {
                transactions.run {
                    if (dao.hasCards() && !pro.hasCurrentFeature(ProFeature.UNLIMITED_MEASUREMENT_CARDS)) {
                        return@run null
                    }
                    dao.insert(MeasurementCardEntity(cardJson = Json.encodeToString(data)))
                }
            }

        suspend fun update(
            original: MeasurementCard,
            data: CardMeasurements,
        ): Boolean =
            withContext(io) {
                dao.update(original.id, Json.encodeToString(original.data), Json.encodeToString(data)) == 1
            }

        suspend fun delete(card: MeasurementCard): Boolean =
            withContext(io) {
                dao.delete(card.id, Json.encodeToString(card.data)) == 1
            }
    }
