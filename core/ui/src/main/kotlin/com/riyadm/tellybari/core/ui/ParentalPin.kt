package com.riyadm.tellybari.core.ui

import com.riyadm.tellybari.core.model.AppSettings
import com.riyadm.tellybari.core.model.Channel
import java.security.MessageDigest
import java.security.SecureRandom

/**
 * Local parental PIN. Stored as "salt:sha256(salt+pin)" in [AppSettings.parentalPinHash]; the raw PIN is never
 * stored. This is a household convenience lock, not strong security (a 4-digit PIN can be brute-forced offline).
 */
object ParentalPin {
    fun hash(pin: String, salt: String = newSalt()): String = "$salt:${sha256(salt + pin)}"

    fun verify(pin: String, stored: String?): Boolean {
        if (stored == null) return true
        val salt = stored.substringBefore(':', missingDelimiterValue = "")
        val expected = stored.substringAfter(':', missingDelimiterValue = "")
        if (salt.isEmpty() || expected.isEmpty()) return false
        return MessageDigest.isEqual(sha256(salt + pin).toByteArray(), expected.toByteArray())
    }

    fun isValidPin(pin: String): Boolean = pin.length == 4 && pin.all { it in '0'..'9' }

    /** True when watching [channel] needs the PIN under [settings]. */
    fun isRestricted(channel: Channel, settings: AppSettings): Boolean =
        settings.parentalPinHash != null &&
            settings.restrictedCategories.isNotEmpty() &&
            channel.categories.any { it in settings.restrictedCategories }

    private fun newSalt(): String {
        val bytes = ByteArray(16)
        SecureRandom().nextBytes(bytes)
        return bytes.joinToString("") { "%02x".format(it) }
    }

    private fun sha256(s: String): String =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }
}
