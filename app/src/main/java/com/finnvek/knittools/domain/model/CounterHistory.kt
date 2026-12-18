package com.finnvek.knittools.domain.model

data class CounterHistory(
    val id: Long,
    val action: CounterHistoryAction,
    val previousValue: Int,
    val newValue: Int,
    val timestamp: Long,
)

internal const val COUNT_CORRECTION_ACTION = "correction"

enum class CounterHistoryAction {
    INCREASE,
    DECREASE,
    RESET,
    CORRECTION,
    CHANGED,
    ;

    companion object {
        fun fromPersistedValue(value: String): CounterHistoryAction =
            when (value) {
                "increment" -> INCREASE
                "decrement" -> DECREASE
                "reset" -> RESET
                COUNT_CORRECTION_ACTION -> CORRECTION
                else -> CHANGED
            }
    }
}
