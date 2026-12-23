package com.riyadm.tellybari.core.model

/**
 * Login details of the viewer's own account with an IPTV provider, as typed in. TellyBari never supplies, guesses or
 * generates any of them. `toString` hides the secrets, so an account can never end up in a log by accident.
 */
sealed interface SourceAccount {
    /** Name for the list of sources; blank = use the server's host. */
    val name: String

    /** Server or portal address as typed (the scheme may be missing). */
    val address: String

    val type: SourceType

    class Xtream(
        override val name: String,
        override val address: String,
        val username: String,
        val password: String,
    ) : SourceAccount {
        override val type: SourceType get() = SourceType.XTREAM

        override fun toString(): String = "Xtream(***)"
    }

    class Stalker(
        override val name: String,
        override val address: String,
        val macAddress: String,
        /** Only some portals ask for a user name and password on top of the MAC address. */
        val username: String? = null,
        val password: String? = null,
    ) : SourceAccount {
        override val type: SourceType get() = SourceType.STALKER

        override fun toString(): String = "Stalker(***)"
    }
}

/** Why an account could not be added, precise enough for the form to say what to correct. */
enum class AddSourceError {
    /** Not a usable http(s) address. */
    INVALID_ADDRESS,

    /** User name or password missing. */
    MISSING_LOGIN,

    /** Not of the form 00:1A:79:12:34:56. */
    INVALID_MAC,
    ALREADY_ADDED,

    /** The server answered and refused this login. */
    LOGIN_REJECTED,

    /** The login is right, but the account has expired or is switched off. */
    ACCOUNT_EXPIRED,

    /** The address answers, but not like a server of this type. */
    WRONG_SERVER_TYPE,
    NO_NETWORK,

    /** Unreachable, timed out or answered with an error. */
    SERVER_UNREACHABLE,
}

sealed interface AddSourceResult {
    data class Added(val source: PlaylistSource) : AddSourceResult

    /** Nothing was saved. */
    data class Failed(val error: AddSourceError) : AddSourceResult
}
