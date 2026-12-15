package com.kzhechev.locauto.ui.common

import androidx.compose.foundation.interaction.Interaction
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.PressInteraction

/** Lets a read-only text field act as a button: it swallows normal clicks otherwise. */
class PressInteractionSource(private val onPress: () -> Unit) : MutableInteractionSource {
    private val delegate = MutableInteractionSource()
    override val interactions = delegate.interactions

    private fun check(interaction: Interaction) {
        if (interaction is PressInteraction.Release) onPress()
    }

    override suspend fun emit(interaction: Interaction) {
        check(interaction)
        delegate.emit(interaction)
    }

    override fun tryEmit(interaction: Interaction): Boolean {
        check(interaction)
        return delegate.tryEmit(interaction)
    }
}
