package dev.jdtech.jellyfin.setup.presentation.quickconnect

sealed interface QuickConnectApproveAction {
    /** The field's new text; anything but digits is dropped. */
    data class OnCodeChange(val code: String) : QuickConnectApproveAction

    data object OnSubmit : QuickConnectApproveAction

    /** The dialog opened or closed: it starts over with an empty code. */
    data object OnReset : QuickConnectApproveAction
}
