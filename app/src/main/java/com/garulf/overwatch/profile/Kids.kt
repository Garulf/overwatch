package com.garulf.overwatch.profile

import android.content.Context
import android.os.PowerManager
import android.os.SystemClock
import android.os.UserManager
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.stringPreferencesKey
import java.time.LocalDateTime
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class KidsRules(
    val packages: Set<String> = emptySet(),
    val start: Int = 7,
    val end: Int = 20,
    val minutes: Int = 60,
    val day: Long = -1,
    val seconds: Long = 0,
    val bonus: Int = 0,
) {
    internal fun today(now: LocalDateTime): KidsRules {
        val date = now.toLocalDate().toEpochDay()
        return if (day == date) this else copy(day = date, seconds = 0, bonus = 0)
    }

    internal fun left(now: LocalDateTime): Long {
        val current = today(now)
        val inside = if (start < end) now.hour in start until end else now.hour >= start || now.hour < end
        return if (inside) (minutes * 60L - current.seconds).coerceAtLeast(0) + current.bonus else current.bonus.toLong()
    }

    internal fun tick(now: LocalDateTime, elapsed: Int): KidsRules {
        val current = today(now)
        val remaining = current.left(now)
        val normal = (remaining - current.bonus).coerceAtMost(elapsed.toLong())
        return current.copy(seconds = current.seconds + normal, bonus = (current.bonus - (elapsed - normal.toInt())).coerceAtLeast(0))
    }
}

internal fun kidsKey(id: ProfileId) = stringPreferencesKey("kids.${id.value}")

internal fun Preferences.rules(id: ProfileId): KidsRules? {
    if (id.isOwner) return null
    return this[kidsKey(id)]?.let { Json.decodeFromString<KidsRules>(it) }
}

internal data class ChildSession(val profile: ProfileId, val rules: KidsRules)

internal fun ProfileSession.trackKidsTime(context: Context, scope: CoroutineScope) {
    val power = context.getSystemService(PowerManager::class.java)
    val users = context.getSystemService(UserManager::class.java)
    scope.launch {
        child.map { it?.profile }.distinctUntilChanged().collectLatest { id ->
            if (id == null) return@collectLatest
            while (true) {
                val started = SystemClock.elapsedRealtime()
                val active = power?.isInteractive == true && users?.isUserForeground == true
                delay(5000)
                if (active && power?.isInteractive == true && users?.isUserForeground == true) {
                    val elapsed = ((SystemClock.elapsedRealtime() - started) / 1000).coerceIn(0, 5).toInt()
                    editKids(id) { it?.tick(LocalDateTime.now(), elapsed) }
                }
            }
        }
    }
}
