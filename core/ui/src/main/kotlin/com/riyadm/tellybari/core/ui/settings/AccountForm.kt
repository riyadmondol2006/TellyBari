package com.riyadm.tellybari.core.ui.settings

import androidx.annotation.StringRes
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.setValue
import com.riyadm.tellybari.core.model.AddSourceError
import com.riyadm.tellybari.core.model.SourceAccount
import com.riyadm.tellybari.core.model.SourceType
import com.riyadm.tellybari.core.ui.R

/** The fields of the "add account" form, one set for both account types: choosing the other type keeps what was typed. */
@Stable
class AccountFormState {
    var address by mutableStateOf("")
    var username by mutableStateOf("")

    /** In memory only: never put it into a saved instance state, which Android writes to disk. */
    var password by mutableStateOf("")
    var passwordVisible by mutableStateOf(false)
    var macAddress by mutableStateOf("")
    var name by mutableStateOf("")

    /** Stalker: "My portal also asks for a user name and password". */
    var portalLogin by mutableStateOf(false)

    /** Null for playlist links, which have their own form. */
    fun toAccount(type: SourceType): SourceAccount? = when (type) {
        SourceType.M3U -> null
        SourceType.XTREAM -> SourceAccount.Xtream(name.trim(), address.trim(), username.trim(), password)
        SourceType.STALKER -> SourceAccount.Stalker(
            name = name.trim(),
            address = address.trim(),
            macAddress = macAddress.trim(),
            username = username.trim().takeIf { portalLogin && it.isNotEmpty() },
            password = password.takeIf { portalLogin && it.isNotEmpty() },
        )
    }

    companion object {
        const val MAX_ADDRESS = 2048
        const val MAX_FIELD = 512
        const val MAX_NAME = 60

        /** A server, a port and at most a folder and "c": a pasted link with more in it may contain the login. */
        private fun isPlainAddress(address: String): Boolean =
            address.none { it == '?' || it == '@' } && address.substringAfter("://").trimEnd('/').count { it == '/' } <= 2

        /** Everything but the password, also not one inside a pasted link: Android writes this to disk. */
        val Saver: Saver<AccountFormState, Any> = listSaver(
            save = { listOf(if (isPlainAddress(it.address)) it.address else "", it.username, it.macAddress, it.name, it.portalLogin.toString()) },
            restore = { saved ->
                AccountFormState().apply {
                    address = saved[0]
                    username = saved[1]
                    macAddress = saved[2]
                    name = saved[3]
                    portalLogin = saved[4].toBoolean()
                }
            },
        )
    }
}

/**
 * A portal that turned out to need a user name and password: shows those two fields, which are otherwise behind a switch.
 * Without them there would be nowhere to correct the mistake.
 */
fun AccountFormState.openFieldsFor(error: AddSourceError, type: SourceType) {
    if (type == SourceType.STALKER && error == AddSourceError.MISSING_LOGIN) portalLogin = true
}

/** The field an error is about: the form shows the error there and takes the viewer back to it. */
enum class AccountField { ADDRESS, USERNAME, PASSWORD, MAC }

/** Null = no single field is to blame (no internet, expired…): the error belongs to the whole form. */
fun AccountFormState.fieldOf(error: AddSourceError, type: SourceType): AccountField? = when (error) {
    AddSourceError.INVALID_ADDRESS, AddSourceError.WRONG_SERVER_TYPE -> AccountField.ADDRESS
    AddSourceError.MISSING_LOGIN -> if (username.isBlank()) AccountField.USERNAME else AccountField.PASSWORD
    AddSourceError.INVALID_MAC -> AccountField.MAC
    AddSourceError.LOGIN_REJECTED -> if (type == SourceType.STALKER) AccountField.MAC else AccountField.PASSWORD
    AddSourceError.ALREADY_ADDED,
    AddSourceError.ACCOUNT_EXPIRED,
    AddSourceError.NO_NETWORK,
    AddSourceError.SERVER_UNREACHABLE,
    -> null
}

/** What went wrong, and what to correct. */
@StringRes
fun AccountFormState.messageOf(error: AddSourceError, type: SourceType): Int {
    val portal = type == SourceType.STALKER
    return when (error) {
        AddSourceError.INVALID_ADDRESS -> R.string.add_account_error_address
        AddSourceError.MISSING_LOGIN ->
            if (portal && username.isBlank() && password.isBlank()) R.string.add_account_error_portal_needs_login else R.string.add_account_error_missing_login
        AddSourceError.INVALID_MAC -> R.string.add_account_error_mac
        AddSourceError.ALREADY_ADDED -> R.string.add_account_error_already_added
        AddSourceError.LOGIN_REJECTED -> when {
            !portal -> R.string.add_account_error_login_rejected
            portalLogin -> R.string.add_account_error_portal_login_rejected
            else -> R.string.add_account_error_mac_rejected
        }
        AddSourceError.ACCOUNT_EXPIRED -> R.string.source_error_expired
        AddSourceError.WRONG_SERVER_TYPE -> if (portal) R.string.add_account_error_not_stalker else R.string.add_account_error_not_xtream
        AddSourceError.NO_NETWORK -> R.string.add_account_error_no_network
        AddSourceError.SERVER_UNREACHABLE -> R.string.add_account_error_unreachable
    }
}
