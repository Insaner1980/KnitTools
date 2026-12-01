package com.finnvek.knittools.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.retain.retain
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.rememberSaveable

private val TextSaver =
    Saver<String, Any>(
        save = { text -> text.takeIf { it.length <= 4_096 } },
        restore = { it as? String },
    )

@Composable
internal fun rememberSaveableText(
    initial: String = "",
    vararg inputs: Any?,
): MutableState<String> = rememberBoundedEditorState(initial, TextSaver, *inputs)

@Composable
internal fun <T> rememberBoundedEditorState(
    initial: T,
    saver: Saver<T, Any>,
    vararg inputs: Any?,
): MutableState<T> {
    // Keep large values through configuration changes without putting them in the activity Bundle.
    val live = retain(*inputs) { mutableStateOf(initial) }
    return rememberSaveable(
        *inputs,
        saver =
            Saver(
                save = { state -> with(saver) { save(state.value) } },
                restore = { saved ->
                    val payload = if (saved is MutableState<*>) saved.value else saved
                    payload?.let(saver::restore)?.let { live.apply { value = it } }
                },
            ),
    ) { live }
}
