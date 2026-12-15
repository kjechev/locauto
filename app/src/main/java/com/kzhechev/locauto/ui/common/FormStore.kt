package com.kzhechev.locauto.ui.common

import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.lifecycle.SavedStateHandle
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.serialization.KSerializer
import kotlinx.serialization.json.Json

/**
 * Form contents that survive the system killing the app, which often happens while the user is in
 * the camera app.
 *
 * The form is Compose state, not a flow: a flow reaches the text fields a moment late, and fast typing
 * would then lose characters.
 */
class FormStore<T : Any>(
    private val saved: SavedStateHandle,
    private val serializer: KSerializer<T>,
    empty: T,
) {
    private val state = mutableStateOf(restore(CURRENT) ?: empty)
    val form: State<T> = state

    private val changedState = MutableStateFlow(false)
    /** True when leaving would lose something the user typed. */
    val changed: StateFlow<Boolean> = changedState

    private var initial: T? = restore(INITIAL)?.also { changedState.value = it != state.value }

    /** Fills the form once; does nothing when a saved form was restored. */
    fun start(value: T) {
        if (initial != null) return
        initial = value
        saved[INITIAL] = Json.encodeToString(serializer, value)
        set(value)
    }

    fun update(change: (T) -> T) = set(change(state.value))

    private fun set(value: T) {
        state.value = value
        changedState.value = initial != null && value != initial
        saved[CURRENT] = Json.encodeToString(serializer, value)
    }

    private fun restore(key: String): T? =
        saved.get<String>(key)?.let { runCatching { Json.decodeFromString(serializer, it) }.getOrNull() }

    private companion object {
        const val CURRENT = "form"
        const val INITIAL = "form_initial"
    }
}
