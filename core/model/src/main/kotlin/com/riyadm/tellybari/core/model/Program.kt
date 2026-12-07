package com.riyadm.tellybari.core.model

/** One EPG entry, from XMLTV. Times are absolute epoch millis (UTC); the UI formats them in the chosen zone. */
data class Program(
    val id: Long,
    val channelId: Long,
    val title: String,
    val subtitle: String? = null,
    val description: String? = null,
    val startMillis: Long,
    val endMillis: Long,
    val category: String? = null,
    val iconUrl: String? = null,
) {
    fun isLiveAt(nowMillis: Long): Boolean = nowMillis in startMillis until endMillis

    /** 0f..1f progress at [nowMillis]; 0 before start, 1 after end. */
    fun progressAt(nowMillis: Long): Float {
        val span = (endMillis - startMillis).coerceAtLeast(1)
        return ((nowMillis - startMillis).toFloat() / span).coerceIn(0f, 1f)
    }
}

/** Current and next program for one channel. Both null means "program information unavailable". */
data class NowNext(val now: Program?, val next: Program?) {
    companion object {
        val EMPTY = NowNext(null, null)
    }
}

/** A user-set reminder for an upcoming program. */
data class ProgramReminder(
    val programId: Long,
    val channelId: Long,
    val title: String,
    val startMillis: Long,
)
