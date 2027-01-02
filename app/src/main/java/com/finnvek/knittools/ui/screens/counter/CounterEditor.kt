package com.finnvek.knittools.ui.screens.counter

import androidx.compose.runtime.Immutable
import com.finnvek.knittools.domain.model.CounterSettings
import com.finnvek.knittools.domain.model.ProjectCounter
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.util.UUID

/** Yksilöi yhden avatun lomakkeen, jotta luonnos tai myöhäinen tulos ei osu toiseen lomakkeeseen. */
internal fun newFormToken(): String = UUID.randomUUID().toString()

/**
 * Avoin laskurin muokkaus. Tallentuu tilaan alkuperäisine arvoineen, joten prosessin palautuksen jälkeen
 * luonnos kuuluu yhä samaan laskuriin ja väliin tulleet muutokset huomataan tallennettaessa.
 */
@Immutable
@Serializable
internal sealed interface CounterEditor {
    val projectId: Long
    val token: String
    val currentCount: Int

    /** Laskuri muuttui lomakkeen avaamisen jälkeen, ja seuraava tallennus korvaa uudet arvot. */
    val changedElsewhere: Boolean

    @Serializable
    @SerialName("main")
    data class Main(
        override val projectId: Long,
        val original: CounterSettings,
        override val token: String = newFormToken(),
        override val changedElsewhere: Boolean = false,
    ) : CounterEditor {
        override val currentCount get() = original.count
    }

    @Serializable
    @SerialName("extra")
    data class Extra(
        val original: ProjectCounter,
        override val token: String = newFormToken(),
        override val changedElsewhere: Boolean = false,
    ) : CounterEditor {
        override val projectId get() = original.projectId
        override val currentCount get() = original.count
    }

    fun encode(): String = json.encodeToString(serializer(), this)

    companion object {
        // Oletusarvot kirjoitetaan mukaan, koska luontiaika ja tunniste saisivat palautuksessa uudet arvot.
        private val json = Json { encodeDefaults = true }

        fun decode(value: String): CounterEditor? =
            runCatching { json.decodeFromString(serializer(), value) }.getOrNull()
    }
}
