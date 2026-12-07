package com.riyadm.tellybari.core.parsing

import java.util.Locale

/** Category ids from playlist group titles. */
object Categories {
    const val MAX_CATEGORIES = 8
    const val MAX_LENGTH = 64

    /** `"Animation;Kids"` -> ["animation", "kids"]; `"Undefined"` -> []. Order kept, duplicates dropped. */
    fun fromGroupTitle(groupTitle: String?): List<String> {
        if (groupTitle.isNullOrBlank()) return emptyList()
        val out = ArrayList<String>(2)
        for (part in groupTitle.split(';')) {
            val id = part.trim().lowercase(Locale.ROOT).take(MAX_LENGTH)
            if (id.isEmpty() || id == "undefined" || id in out) continue
            out += id
            if (out.size == MAX_CATEGORIES) break
        }
        return out
    }
}
