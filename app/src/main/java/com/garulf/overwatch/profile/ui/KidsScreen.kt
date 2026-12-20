package com.garulf.overwatch.profile.ui

import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.garulf.overwatch.AppContainer
import com.garulf.overwatch.profile.*
import com.garulf.overwatch.settings.ui.OwnerPinEntry
import com.garulf.overwatch.shelf.IntentStarter
import com.garulf.overwatch.shelf.PackageManagerIntentStarter
import java.time.LocalDateTime
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
internal fun KidsScreen(app: AppContainer, child: ChildSession) {
    val people by app.settingsStore.profiles.collectAsStateWithLifecycle(emptyList())
    val owner = people.firstOrNull { it.id == OWNER_PROFILE } ?: return
    val name = people.firstOrNull { it.id == child.profile }?.name ?: return
    val apps by app.appRepository.apps.collectAsStateWithLifecycle()
    val now by produceState(LocalDateTime.now()) {
        while (true) {
            delay(1000)
            value = LocalDateTime.now()
        }
    }
    val left = child.rules.left(now)
    var extension by remember { mutableStateOf<Boolean?>(null) }
    val context = LocalContext.current
    val session = app.profileSession
    val launcher = remember { PackageManagerIntentStarter(context) }
    val start = remember(child.profile) {
        IntentStarter { pkg ->
            val current = session.child.value
            current != null && current.profile == child.profile && pkg in current.rules.packages &&
                current.rules.left(LocalDateTime.now()) > 0 && launcher.start(pkg)
        }
    }
    GuestScreen(
        apps?.filter { left > 0 && it.packageName in child.rules.packages }, start, { extension = false },
        child = name, time = if (left > 0) "${(left + 59) / 60} min remaining" else "Time is up or outside the viewing schedule.",
        extend = { extension = true },
    )
    extension?.let { extra ->
        OwnerPinEntry(owner.name, { pin ->
            if (app.settingsStore.profiles.first().none { it.id == OWNER_PROFILE && it.hasPin }) PinCheck.Wrong
            else app.pinGate.check(OWNER_PROFILE, pin)
        }, {
            extension = null
            app.appScope.launch {
                if (session.child.value?.profile != child.profile) return@launch
                if (extra) session.editKids(child.profile) { rules ->
                    rules?.today(LocalDateTime.now())?.let { it.copy(bonus = it.bonus + 900) }
                } else session.acceptSelection(OWNER_PROFILE)
            }
        }, { extension = null }, if (extra) "Allow 15 more minutes" else "Exit kids profile")
    }
}
