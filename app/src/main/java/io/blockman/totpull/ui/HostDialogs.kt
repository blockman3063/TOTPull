package io.blockman.totpull.ui

/**
 * Java-facing requests that open prism_ui Compose dialogs from [MainActivity].
 * Callbacks are Java interfaces so lambdas can return void.
 */
fun interface PasswordSubmit {
    fun onPassword(password: String)
}

fun interface FolderRenameSubmit {
    fun onRename(name: String)
}

fun interface HostAction {
    fun run()
}

fun interface DeeplinkPick {
    fun onPick(index: Int)
}

class PasswordPromptRequest(
    val title: String,
    val hint: String,
    val requireNonEmpty: Boolean,
    val confirm: Boolean,
    val onSubmit: PasswordSubmit,
    val onCancel: HostAction
)

class AppLockReauthRequest(
    val title: String,
    val subtitle: String,
    val onAuthenticated: HostAction,
    val onCancel: HostAction
)

class FolderRenameRequest(
    val current: String,
    val ungrouped: Boolean,
    val onSubmit: FolderRenameSubmit,
    val onCancel: HostAction
)

class TotpullRestoreRequest(
    val onRestoreLayout: HostAction,
    val onEntriesOnly: HostAction
)

class DeeplinkBatchItem(
    val label: String,
    val sent: Boolean
)

class DeeplinkBatchRequest(
    val items: List<DeeplinkBatchItem>,
    val onPick: DeeplinkPick,
    val onCancel: HostAction
)

class HostAlertRequest(
    val title: String,
    val message: String,
    val confirmText: String
)
