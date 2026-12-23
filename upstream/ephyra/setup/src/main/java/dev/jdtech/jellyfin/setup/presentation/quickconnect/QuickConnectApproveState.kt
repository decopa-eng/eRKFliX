package dev.jdtech.jellyfin.setup.presentation.quickconnect

import dev.jdtech.jellyfin.models.UiText

/**
 * CE (#855): approving the Quick Connect code another device shows, from the profile sheet.
 *
 * [available] says whether the sheet offers it: the server type has Quick Connect and the server
 * did not say it is turned off.
 */
data class QuickConnectApproveState(
    val available: Boolean = false,
    /** The digits typed so far, at most [CODE_LENGTH]. */
    val code: String = "",
    val status: QuickConnectApproveStatus = QuickConnectApproveStatus.Idle,
) {
    /** A whole code, and nothing sent or approved yet. */
    val canSubmit: Boolean
        get() =
            code.length == CODE_LENGTH &&
                status !is QuickConnectApproveStatus.Busy &&
                status !is QuickConnectApproveStatus.Approved

    companion object {
        /** Jellyfin's codes are six digits. */
        const val CODE_LENGTH = 6
    }
}

sealed interface QuickConnectApproveStatus {
    data object Idle : QuickConnectApproveStatus

    /** The code was sent and the server has not answered yet. */
    data object Busy : QuickConnectApproveStatus

    /** The other device is signed in. */
    data object Approved : QuickConnectApproveStatus

    data class Failed(val message: UiText) : QuickConnectApproveStatus
}
