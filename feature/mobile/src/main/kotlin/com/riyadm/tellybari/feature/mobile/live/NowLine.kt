package com.riyadm.tellybari.feature.mobile.live

/**
 * The channel card's time line: "Now · 5:30 PM – 6:30 PM · 58 min left" on one line when it fits; otherwise the
 * minutes left go on a line of their own ("Now · 5:30 PM – 6:30 PM" / "58 min left"). The minutes-left phrase is never
 * split: before, large text broke it after the number ("· 57" / "min left") or left half of it under the edge of a
 * short list (review 5: "58 min left" cut at system font size 2.0 on a small phone).
 */
object NowLine {
    /** Non-breaking space: keeps "58 min left" (and "আর 58 মিনিট") together. */
    const val NBSP = ' '

    /** [lead] = "Now · 5:30 PM – 6:30 PM"; [fitsOneLine] says whether a text fits the card's width on one line. */
    fun text(lead: String, minutesLeft: String, fitsOneLine: (String) -> Boolean): String {
        val left = minutesLeft.trim().replace(' ', NBSP)
        val oneLine = "$lead · $left"
        return if (fitsOneLine(oneLine)) oneLine else "$lead\n$left"
    }
}
