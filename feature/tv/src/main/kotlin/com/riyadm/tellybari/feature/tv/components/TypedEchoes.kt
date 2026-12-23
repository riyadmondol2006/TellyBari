package com.riyadm.tellybari.feature.tv.components

/**
 * Tells a text field whether a value its owner hands back is only what was typed a moment ago (an echo) or something new.
 *
 * Every keystroke is reported to the owner and comes back as the field's value a frame or more later. On a busy device
 * fast typing (a keyboard, a phone used as a remote) is several keystrokes ahead by then; writing such an older value
 * into the field would swallow or repeat characters, in a password without anyone seeing it.
 */
internal class TypedEchoes {
    /** Reported and not come back yet, oldest first. */
    private val onTheWay = ArrayDeque<String>()

    fun typed(text: String) {
        if (onTheWay.lastOrNull() == text) return
        if (onTheWay.size == MAX) onTheWay.removeFirst()
        onTheWay.addLast(text)
    }

    /** True when [value] did not come from typing (cleared, trimmed or set by the owner) and belongs into the field. */
    fun isNew(value: String, shown: String): Boolean {
        val echo = onTheWay.indexOf(value)
        if (echo < 0) {
            onTheWay.clear()
            return value != shown
        }
        // The first match, not the last: after "a", "ab" and a deletion "a" is on the way twice, with "ab" in between.
        // Values come back in order, but some are skipped when the owner is several keystrokes behind.
        repeat(echo + 1) { onTheWay.removeFirst() }
        return false
    }

    /** Field and owner have agreed for a while: whatever has not come back by now was skipped. */
    fun settled() = onTheWay.clear()

    private companion object {
        /** More keystrokes than anyone types between two frames; bounds the memory when an owner never answers. */
        const val MAX = 256
    }
}
