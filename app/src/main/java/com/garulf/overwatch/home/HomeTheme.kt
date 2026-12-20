package com.garulf.overwatch.home

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalContext
import com.garulf.overwatch.profile.ProfileId
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors

internal enum class HomeBackground(val label: String) {
    ART("Artwork"), DIM("Dimmed artwork"), GRADIENT("Accent gradient"), SOLID("Solid charcoal")
}

internal data class HomeTheme(val background: HomeBackground = HomeBackground.ART, val dynamic: Boolean = false)

@Composable
internal fun rememberHomeTheme(profile: ProfileId?): MutableState<HomeTheme> {
    val context = LocalContext.current
    val prefs = remember(context) { context.getSharedPreferences("home_theme", 0) }
    val key = profile?.value.orEmpty()
    fun read() = HomeTheme(
        HomeBackground.entries.find { it.name == prefs.getString(key, null) } ?: HomeBackground.ART,
        prefs.getBoolean("$key.dynamic", false),
    )
    val state = remember(key) { mutableStateOf(read()) }
    DisposableEffect(key) {
        val listener = android.content.SharedPreferences.OnSharedPreferenceChangeListener { _, changed ->
            if (changed == key || changed == "$key.dynamic") state.value = read()
        }
        prefs.registerOnSharedPreferenceChangeListener(listener)
        onDispose { prefs.unregisterOnSharedPreferenceChangeListener(listener) }
    }
    return remember(state) {
        object : MutableState<HomeTheme> by state {
            override var value: HomeTheme
                get() = state.value
                set(new) {
                    state.value = new
                    prefs.edit().putString(key, new.background.name).putBoolean("$key.dynamic", new.dynamic).apply()
                }
        }
    }
}

@Composable
internal fun HomeColors(theme: HomeTheme, glow: Color?, content: @Composable () -> Unit) {
    val accent = if (theme.dynamic && glow != null) lerp(glow, Color.White, .38f) else LocalAccent.current
    CompositionLocalProvider(LocalAccent provides accent, content = content)
}

@Composable
internal fun HomeBackdrop(theme: HomeTheme, art: BackdropArt?, lowEffects: Boolean) {
    val accent = LocalAccent.current
    when (theme.background) {
        HomeBackground.GRADIENT -> Spacer(Modifier.fillMaxSize().background(
            Brush.verticalGradient(listOf(lerp(OverwatchColors.Deep, accent, .35f), OverwatchColors.Background)),
        ))
        HomeBackground.SOLID -> Spacer(Modifier.fillMaxSize().background(OverwatchColors.Deep))
        else -> {
            Backdrop(art, lowEffects)
            if (theme.background == HomeBackground.DIM) Spacer(Modifier.fillMaxSize().background(Color.Black.copy(alpha = .45f)))
        }
    }
}
