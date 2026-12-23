package org.valkyrienskies.mod.compat

import org.embeddedt.embeddium.api.OptionGUIConstructionEvent

/**
 * Only touch this class when Embeddium is installed.
 */
object EmbeddiumCompat {
    /**
     * Embeddium replaces Sodium's options screen with its own, and offers an event to add pages to it.
     */
    fun registerOptionsPage() {
        OptionGUIConstructionEvent.BUS.addListener { event ->
            event.addPage(SodiumOptionsMenu.makeSodiumOptionPage())
        }
    }
}
