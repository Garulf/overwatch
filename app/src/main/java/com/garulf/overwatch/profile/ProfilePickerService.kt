package com.garulf.overwatch.profile

import android.app.Service
import android.app.admin.DevicePolicyManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.ServiceConnection
import android.os.Binder
import android.os.IBinder
import android.os.UserHandle
import com.garulf.overwatch.OverwatchApp
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class PickerDirectory(val current: String, val people: List<PickerPerson>)

@Serializable
data class PickerPerson(
    val id: String,
    val name: String,
    val avatar: AvatarArt,
    val accent: AccentColor,
    val locked: Boolean,
) {
    constructor(profile: Profile) : this(profile.id.value, profile.name, profile.avatar, profile.accent, profile.hasPin)

    fun displayProfile() = Profile(ProfileId(id), name, avatar, accent, null, null)
}

interface ManagedPicker {
    suspend fun directory(): PickerDirectory
    suspend fun select(id: ProfileId, pin: String): PinCheck
}

private const val ACCEPTED = 0L
private const val WRONG = -1L

class ProfilePickerService : Service() {
    private val app get() = (application as OverwatchApp).container
    private val binder = object : IProfilePicker.Stub() {
        override fun prepareHome(previousRemotes: IntArray?): Boolean {
            val caller = Binder.getCallingUserHandle()
            return runBlocking(Dispatchers.IO) { app.managedUsers.prepareHomeForOwner(caller, previousRemotes) }
        }

        override fun directory(): String {
            val caller = Binder.getCallingUserHandle()
            return runBlocking(Dispatchers.IO) {
                val current = app.managedUsers.profileFor(caller)
                val people = app.settingsStore.profiles.first().map(::PickerPerson)
                check(people.any { it.id == current.value })
                Json.encodeToString(PickerDirectory(current.value, people))
            }
        }

        override fun exchange(request: String): String {
            val profile = app.managedUsers.profileFor(Binder.getCallingUserHandle())
            return app.pairedTvs.exchange(profile, request)
        }

        override fun select(profileId: String, pin: String, callback: IUserSwitchCallback): Long {
            val caller = Binder.getCallingUserHandle()
            return runBlocking(Dispatchers.IO) {
                val target = ProfileId(profileId)
                val current = app.managedUsers.profileFor(caller)
                val person = app.settingsStore.profiles.first().single { it.id == target }
                val result = authorizeSelection(current, person, pin, app.pinGate) {
                    val previousRemotes = callback.onSwitching()
                    app.managedUsers.switchFrom(caller, target, app.profileSession, previousRemotes)
                }
                when (result) {
                    PinCheck.Ok -> ACCEPTED
                    PinCheck.Wrong -> WRONG
                    is PinCheck.Locked -> result.untilMs
                }
            }
        }
    }

    override fun onBind(intent: Intent): IBinder = binder
}

internal suspend fun authorizeSelection(
    current: ProfileId,
    target: Profile,
    pin: String,
    gate: PinChecker,
    switch: suspend () -> Unit,
): PinCheck {
    if (current == target.id) return PinCheck.Ok
    if (target.hasPin) {
        if (pin.length != 4 || !pin.all(Char::isDigit)) return PinCheck.Wrong
        val result = gate.check(target.id, pin)
        if (result != PinCheck.Ok) return result
    }
    switch()
    return PinCheck.Ok
}

class ManagedPickerClient(private val context: Context) : ManagedPicker {
    private val policy = requireNotNull(context.getSystemService(DevicePolicyManager::class.java))
    private val admin = ComponentName(context, ProfileAdmin::class.java)

    internal suspend fun exchange(payload: String): String = request { it.exchange(payload) }

    override suspend fun directory(): PickerDirectory = request { Json.decodeFromString<PickerDirectory>(it.directory()) }

    override suspend fun select(id: ProfileId, pin: String): PinCheck {
        val transition = (context.applicationContext as OverwatchApp).container.managedUsers.transition
        val callback = object : IUserSwitchCallback.Stub() {
            override fun onSwitching() = transition.depart()
        }
        try {
            return request {
                when (val result = it.select(id.value, pin, callback)) {
                    ACCEPTED -> PinCheck.Ok
                    WRONG -> PinCheck.Wrong
                    else -> PinCheck.Locked(result)
                }
            }
        } catch (failure: Exception) {
            transition.cancelDeparture()
            throw failure
        }
    }

    internal suspend fun prepareHome(user: UserHandle, previousRemotes: IntArray?): Boolean =
        request(user) { it.prepareHome(previousRemotes) }

    private suspend fun <T> request(user: UserHandle? = null, call: (IProfilePicker) -> T): T = withContext(Dispatchers.IO) {
        val target = user ?: policy.getBindDeviceAdminTargetUsers(admin).single()
        val ready = CompletableDeferred<IProfilePicker>()
        val connection = object : ServiceConnection {
            override fun onServiceConnected(name: ComponentName, binder: IBinder) {
                ready.complete(IProfilePicker.Stub.asInterface(binder))
            }

            override fun onServiceDisconnected(name: ComponentName) {
                ready.completeExceptionally(IllegalStateException("Picker disconnected"))
            }
        }
        val intent = Intent(context, ProfilePickerService::class.java)
        check(policy.bindDeviceAdminServiceAsUser(admin, intent, connection, Context.BIND_AUTO_CREATE, target))
        try {
            call(checkNotNull(withTimeoutOrNull(8_000) { ready.await() }))
        } finally {
            context.unbindService(connection)
        }
    }
}
