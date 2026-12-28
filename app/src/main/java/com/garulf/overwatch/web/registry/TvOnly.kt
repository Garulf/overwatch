package com.garulf.overwatch.web.registry

private const val TV_NAVIGATION = "TV navigation"
private const val SHARE_SCREEN = "Share over network is a TV screen"
private const val PAGE_SHOWS_RESULTS = "the page shows its own results"
private const val SETTINGS_LOCKS = "the owner sets who can change what at the TV"
private const val HOME_ROW_EDITOR = "each profile's row order, visibility and sources are edited with the TV remote"

val TV_ONLY_ACTIONS: Map<String, String> = mapOf(
    "openMenu" to TV_NAVIGATION,
    "frigate" to "the owner connects cameras and picks streams at the TV",
    "health" to "the TV checks and refreshes integrations for its active profile",
    "moonlight.savedHosts" to "paired PCs are local to this TV",
    "moonlight.tenBitCodecs" to "the decoders belong to this TV",
    "profiles.kidsSession" to "the owner approves kids controls with a PIN on the TV",
    "profiles.installed" to "the app allowlist is edited with the owner on the TV",
    "homeKeyConnected" to "the current TV user enables the Home button service in Android Accessibility",
    "homeRows.rows" to HOME_ROW_EDITOR,
    "homeRows.update" to HOME_ROW_EDITOR,
    "profiles.openAddOnStart" to TV_NAVIGATION,
    "profiles.returnToPicker" to TV_NAVIGATION,
    "profiles.active" to "the page uses Editing for",
    "profiles.activity" to "only the active viewer can review or clear activity on this TV",
    "profiles.checkPin" to "owner unlock uses PinGate directly",
    "profiles.androidUsers" to "creates Android users and restarts the UI on the TV",
    "profiles.locks" to SETTINGS_LOCKS,
    "profiles.setAreaLocked" to SETTINGS_LOCKS,
    "profiles.setCanChangeSettings" to SETTINGS_LOCKS,
    "profiles.setCanViewCameras" to SETTINGS_LOCKS,
    "profiles.pairedTvs" to "the TV's delete confirmation names the paired TVs",
    "backup.showMessage" to PAGE_SHOWS_RESULTS,
    "backup.copy.showMessage" to PAGE_SHOWS_RESULTS,
    "youtube.share" to SHARE_SCREEN,
    "youtube.tv" to "Local playback and TV listings require consent on the TV",
    "youtube.account.peerSignOut" to "Revoking shared access requires confirmation on the TV",
    "backup.share" to SHARE_SCREEN,
    "updates.apply" to "the TV install is a person action on the TV; the phone uses applyFromPhone",
    "updates.restartNow" to "restarting the launcher is a decision made at the TV",
    "updates.setAutoRestart" to "only the TV's own update page offers it",
    "updates.autoRestart" to "only the TV's own update page offers it",
    "updates.dismissError" to "the TV's error modal is dismissed on the TV; the page shows the state itself",
    "updates.openInstallAccess" to "opens Android settings on the TV",
    "updates.installAccess" to "only the TV's own update page needs it",
    "updates.mainUser" to "only the TV's own update page needs it",
)

val TV_ONLY_ROWS: Map<String, String> = mapOf(
    "device.remoteButtons" to "learns physical button presses on this TV",
    "device.remoteBattery" to "runtime permission prompt on the TV",
    "statusReceiver.connectionDetails" to "shows the receiver token",
)

val TV_ONLY: Map<String, String> = TV_ONLY_ACTIONS + TV_ONLY_ROWS
