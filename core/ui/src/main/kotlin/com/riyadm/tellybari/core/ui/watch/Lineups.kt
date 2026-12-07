package com.riyadm.tellybari.core.ui.watch

import com.riyadm.tellybari.core.model.Channel

/** Pure lineup navigation, kept free of Android/coroutines so it is trivially unit-testable. */
object Lineups {

    /**
     * The channel [direction] steps away (+1 next, -1 previous) from [currentId] in [lineup], wrapping around.
     * When the current channel is not in the lineup (tuned from search or by number), moves to the nearest
     * channel by number in that direction, so zapping stays predictable.
     */
    fun neighbor(lineup: List<Channel>, currentId: Long?, currentNumber: Int?, direction: Int): Channel? {
        if (lineup.isEmpty()) return null
        val step = if (direction >= 0) 1 else -1
        val index = if (currentId == null) -1 else lineup.indexOfFirst { it.id == currentId }
        if (index >= 0) {
            if (lineup.size == 1) return lineup[0]
            return lineup[(index + step).mod(lineup.size)]
        }
        if (currentNumber == null) return if (step > 0) lineup.first() else lineup.last()
        return if (step > 0) {
            lineup.filter { it.number > currentNumber }.minByOrNull { it.number } ?: lineup.minBy { it.number }
        } else {
            lineup.filter { it.number < currentNumber }.maxByOrNull { it.number } ?: lineup.maxBy { it.number }
        }
    }

    /**
     * Whether Up/Down and the automatic skip should go through all channels instead of the filtered list [lineup]:
     * it has fewer than two channels, or none of its channels is known to work right now. [failingId] is the channel
     * that is failing at this moment (the database may not have marked it yet).
     */
    fun needsAllChannels(lineup: List<Channel>, failingId: Long?): Boolean =
        lineup.size < 2 || lineup.all { it.isTemporarilyUnavailable || it.id == failingId }

    /** Why [needsAllChannels] said yes, for the one-time message. */
    fun allChannelsReason(lineup: List<Channel>): AllChannelsReason =
        if (lineup.size < 2) AllChannelsReason.TOO_FEW else AllChannelsReason.NONE_WORKING

    /** Maximum digits accepted in numeric channel entry. */
    const val MAX_NUMBER_DIGITS = 5

    /** Appends [digit] to [current] entry, keeping at most [MAX_NUMBER_DIGITS]; a leading 0 is dropped. */
    fun appendDigit(current: String?, digit: Int): String {
        require(digit in 0..9)
        val next = (current.orEmpty() + digit).trimStart('0')
        return next.takeLast(MAX_NUMBER_DIGITS).ifEmpty { "0" }
    }
}

/** Why Up/Down left a filtered list for all channels. */
enum class AllChannelsReason {
    /** The list has fewer than two channels. */
    TOO_FEW,
    /** No channel in the list is working right now. */
    NONE_WORKING,
}
