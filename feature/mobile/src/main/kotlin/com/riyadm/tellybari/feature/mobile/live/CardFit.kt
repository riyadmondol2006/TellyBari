package com.riyadm.tellybari.feature.mobile.live

import kotlin.math.max

/**
 * Pure maths for the Live TV current-channel card: does it fit above the lineup ("pinned": information and Previous /
 * Next together under the video), or must it be **stacked** (the information scrolls as the first item of the list and
 * Previous / Next are pinned at the bottom of the screen)?
 *
 * Decided from the text size, the language and the window, never from the channel on screen, so the layout does not
 * switch while the viewer zaps (that would move the Next button under their finger).
 */
object CardFit {
    /** Portrait: the pinned card never takes more than this share of the space under the player (the lineup is below). */
    const val MAX_FRACTION = 0.55f

    /** Wide windows: only the quick actions share the left pane with the card (the lineup has its own pane). */
    const val SIDE_MAX_FRACTION = 0.7f

    /**
     * Heights in dp of the card's pieces as drawn at the current text size and in the current language: the badge
     * row, one line of the channel name, the "Now · time – time · N min left" line wrapped at the card's width, one
     * line of the programme title, one "Next · …" line, the "Showing: …" line and one large button. [buttonRows] is 2
     * when Previous / Next are stacked; [gap] is the space between the card's blocks and [edge] its outer padding.
     * [logo] is the logo's height, 0 when the card leaves it out (very large text on a small phone).
     */
    data class Metrics(
        val badgeRow: Float,
        val name: Float,
        val nowLine: Float,
        val title: Float,
        val nextLine: Float,
        val filterLine: Float,
        val button: Float,
        val buttonRows: Int,
        val gap: Float,
        val edge: Float,
        val logo: Float = LOGO,
    )

    /** The logo next to the name. */
    const val LOGO = 56f

    /** The program progress bar. */
    const val PROGRESS = 4f

    /**
     * Height of a card with typical content: badges and a one-line name (next to the logo), the time line, a one-line
     * title, the progress bar, a one-line "Next", the "Showing: …" line and the buttons. Longer content (a three-line
     * name, notes) still fits a pinned card by scrolling inside it.
     */
    fun typicalHeight(m: Metrics): Float {
        val header = max(m.logo, m.badgeRow + NAME_GAP + m.name)
        val program = m.nowLine + m.gap + m.title + m.gap + PROGRESS + m.gap + m.nextLine
        val info = m.edge + header + m.gap + program + m.gap
        val buttons = m.filterLine + m.gap + m.buttonRows * m.button + (m.buttonRows - 1) * m.edge + m.edge
        return info + buttons
    }

    /** True when the typical card is taller than [fraction] of [availableHeight] (dp under the player). */
    fun stacked(m: Metrics, availableHeight: Float, fraction: Float = MAX_FRACTION): Boolean =
        typicalHeight(m) > availableHeight * fraction

    /** Between the badge row and the name. */
    private const val NAME_GAP = 2f
}
