package com.garulf.overwatch.settings.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.displayLabel
import com.garulf.overwatch.ui.FocusedFill
import com.garulf.overwatch.ui.SwitchThumb
import com.garulf.overwatch.ui.focusedRowStyle
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.OverwatchColors
import com.garulf.overwatch.ui.theme.color

private val SelectedFill = Color(0xFF24313F)
private val RowDivider = Color(0xFF26323F)
private val rowShape = RoundedCornerShape(2.dp)

data class SettingsActions(
    val setUnit: (TemperatureUnit) -> Unit,
    val setLocation: (GeoLocation?) -> Unit,
    val setLowEffects: (Boolean) -> Unit,
    val searchPlaces: suspend (String) -> List<GeoLocation>,
    val unhide: (HiddenApp) -> Unit,
    val launchSettings: (Intent) -> Unit,
    val openMenu: () -> Unit,
    val backup: BackupActions = BackupActions.Unavailable,
    val plex: PlexActions = PlexActions.Unavailable,
    val steam: SteamActions = SteamActions.Unavailable,
    val moonlight: MoonlightActions = MoonlightActions.Unavailable,
    val youtube: YouTubeActions = YouTubeActions.Unavailable,
    val profiles: ProfilesActions = ProfilesActions.Unavailable,
)

@Composable
fun SettingsScreen(
    settings: LauncherSettings,
    hiddenApps: List<HiddenApp>,
    imageLoader: ImageLoader,
    actions: SettingsActions,
    initialCategory: SettingsCategory = SettingsCategory.PROFILES,
    ownerLockGeneration: Int = 0,
) {
    var selected by remember { mutableStateOf(initialCategory) }
    val rowsFocus = remember { FocusRequester() }
    val loadedProfiles by actions.profiles.profiles.collectAsState(initial = null as List<Profile>?)
    val profiles = loadedProfiles.orEmpty()
    val activeId = actions.profiles.active
    val active = profiles.firstOrNull { it.id == activeId } ?: OWNER_SEED
    val owner = profiles.firstOrNull { it.id.isOwner } ?: OWNER_SEED
    var ownerUnlocked by remember(activeId, ownerLockGeneration) { mutableStateOf(false) }
    var refocusRows by remember { mutableStateOf(false) }
    val unlocked = loadedProfiles != null && (ownerUnlocked || active.id.isOwner || !owner.hasPin)
    LaunchedEffect(refocusRows) {
        if (!refocusRows) return@LaunchedEffect
        withFrameNanos {}
        rowsFocus.requestFocusIfAttached()
        refocusRows = false
    }

    Column(Modifier.fillMaxSize().padding(start = 20.dp, top = 24.dp)) {
        Text("Settings", color = OverwatchColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text(if (loadedProfiles == null) "" else settingsHeader(active, owner.hasPin), color = OverwatchColors.Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        Row(Modifier.fillMaxSize().padding(top = 14.dp)) {
            CategoryColumn(
                selected = selected,
                onSelect = { selected = it },
                onEnterRows = { rowsFocus.requestFocusIfAttached() },
                onOpenMenu = actions.openMenu,
            )
            Box(Modifier.width(1.dp).fillMaxHeight().background(Color(0xFF243140)))
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .focusRequester(rowsFocus)
                    .focusGroup()
                    .verticalScroll(rememberScrollState())
                    .padding(start = 24.dp, end = 48.dp, bottom = 60.dp),
            ) {
                val ownerGate: @Composable () -> Unit = {
                    OwnerGatePane(
                        ownerName = owner.name,
                        check = { pin -> actions.profiles.checkPin(owner.id, pin) },
                        onUnlocked = {
                            ownerUnlocked = true
                            refocusRows = true
                        },
                    )
                }
                if (loadedProfiles == null && selected.gated) {
                    Unit
                } else if (selected.gated && !unlocked) {
                    ownerGate()
                } else {
                    CategoryPane(selected, settings, hiddenApps, imageLoader, actions, active, unlocked)
                    if (selected == SettingsCategory.PROFILES && loadedProfiles != null && !unlocked) ownerGate()
                }
            }
        }
    }
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun CategoryColumn(
    selected: SettingsCategory,
    onSelect: (SettingsCategory) -> Unit,
    onEnterRows: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val selectedItem = remember { FocusRequester() }
    Column(
        Modifier
            .width(180.dp)
            .onPreviewKeyEvent { event ->
                val handled = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                if (handled && event.type == KeyEventType.KeyDown) {
                    if (event.key == Key.DirectionLeft) onOpenMenu() else onEnterRows()
                }
                handled
            }
            .focusRestorer { selectedItem }
            .focusGroup(),
    ) {
        SettingsCategory.entries.forEach { category ->
            val requester = if (selected == category) Modifier.focusRequester(selectedItem) else Modifier
            CategoryItem(category, selected == category, onSelect = { onSelect(category) }, onClick = onEnterRows, modifier = requester)
        }
    }
}

@Composable
private fun CategoryItem(
    category: SettingsCategory,
    selected: Boolean,
    onSelect: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    var focused by remember { mutableStateOf(false) }
    val fill = when {
        focused -> FocusedFill
        selected -> SelectedFill
        else -> Color.Transparent
    }
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 33.dp)
            .onFocusChanged {
                focused = it.isFocused
                if (it.isFocused) onSelect()
            }
            .background(fill, rowShape)
            .clickable(interactionSource = null, indication = null, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (selected) {
            Box(Modifier.align(Alignment.CenterStart).size(width = 2.5.dp, height = 16.dp).background(LocalAccent.current))
        }
        Text(
            category.label,
            color = if (focused || selected) OverwatchColors.Text else Color(0xFFC5CDD5),
            fontSize = 12.sp,
            modifier = Modifier.padding(start = 6.dp),
        )
    }
}

@Composable
private fun CategoryPane(
    category: SettingsCategory,
    settings: LauncherSettings,
    hiddenApps: List<HiddenApp>,
    imageLoader: ImageLoader,
    actions: SettingsActions,
    active: Profile,
    unlocked: Boolean,
) {
    when (category) {
        SettingsCategory.PROFILES -> ProfilesPane(actions.profiles, unlocked)
        SettingsCategory.HOME_ROWS -> HiddenAppsList(hiddenApps, imageLoader, actions.unhide)
        SettingsCategory.INTEGRATIONS -> IntegrationsPane(settings, actions, active)
        SettingsCategory.APPEARANCE -> AppearancePane(settings, actions, active)
        SettingsCategory.BACKUP -> BackupPane(actions.backup)
        SettingsCategory.DEVICE -> DevicePane(actions.launchSettings)
        SettingsCategory.ABOUT -> AboutPane()
    }
}

@Composable
private fun AppearancePane(settings: LauncherSettings, actions: SettingsActions, active: Profile) {
    SettingRow(
        title = "Low effects",
        subtitle = "Swaps the app art backdrop on Home for a plain gradient, which is smoother on slower hardware",
        trailing = { SwitchThumb(settings.lowEffects) },
        onClick = { actions.setLowEffects(!settings.lowEffects) },
    )
    SettingRow(
        title = "Accent color",
        value = active.accent.label,
        trailing = { Box(Modifier.size(12.dp).background(active.accent.color, CircleShape)) },
        onClick = { actions.profiles.setAccent(active.id, active.accent.next()) },
    )
}

internal fun AccentColor.next() = AccentColor.entries[(ordinal + 1) % AccentColor.entries.size]

@Composable
private fun IntegrationsPane(settings: LauncherSettings, actions: SettingsActions, active: Profile) {
    var pickerOpen by remember { mutableStateOf(false) }
    var refocusLocation by remember { mutableStateOf(false) }
    val locationRow = remember { FocusRequester() }
    LaunchedEffect(refocusLocation, settings.location) {
        if (!refocusLocation) return@LaunchedEffect
        withFrameNanos {}
        locationRow.requestFocusIfAttached()
        refocusLocation = false
    }
    val closePicker = {
        pickerOpen = false
        refocusLocation = true
    }
    SectionHeader("Weather")
    SettingRow(
        title = "Location",
        subtitle = settings.location?.displayLabel() ?: "Not set",
        onClick = { pickerOpen = !pickerOpen },
        modifier = Modifier.focusRequester(locationRow),
    )
    if (pickerOpen) {
        WeatherLocationPicker(
            search = actions.searchPlaces,
            onPick = {
                actions.setLocation(it)
                closePicker()
            },
            onClose = closePicker,
        )
    }
    SettingRow(
        title = "Temperature unit",
        value = if (settings.unit == TemperatureUnit.FAHRENHEIT) "Fahrenheit" else "Celsius",
        onClick = { actions.setUnit(settings.unit.other()) },
    )
    if (settings.location != null) {
        SettingRow(
            title = "Clear location",
            onClick = {
                refocusLocation = true
                actions.setLocation(null)
            },
        )
    }
    InfoRow("Steam ID and YouTube channels below belong to ${active.name}.")
    SectionHeader("Services")
    SteamIntegration(actions.steam)
    PlexIntegration(actions.plex)
    YouTubeIntegration(actions.youtube)
    MoonlightIntegration(actions.moonlight)
}

private fun TemperatureUnit.other() =
    if (this == TemperatureUnit.FAHRENHEIT) TemperatureUnit.CELSIUS else TemperatureUnit.FAHRENHEIT

@Composable
private fun DevicePane(launch: (Intent) -> Unit) {
    SettingRow("Wi-Fi", onClick = { launch(SettingsIntents.wifi()) })
    SettingRow("Display", onClick = { launch(SettingsIntents.display()) })
    SettingRow("Sound", onClick = { launch(SettingsIntents.sound()) })
    SettingRow("All settings", onClick = { launch(SettingsIntents.all()) })
}

@Composable
internal fun SectionHeader(text: String) {
    Text(
        text.uppercase(),
        color = OverwatchColors.Muted,
        fontSize = 8.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = 10.dp, top = 14.dp, bottom = 4.dp),
    )
}

@Composable
internal fun InfoRow(title: String, subtitle: String? = null, value: String? = null) {
    SettingRowLayout(Modifier, title, subtitle, value, leading = {}, trailing = {}, titleColor = Color(0xFFC5CDD5))
}

@Composable
internal fun SettingRow(
    title: String,
    subtitle: String? = null,
    value: String? = null,
    leading: @Composable () -> Unit = {},
    trailing: @Composable () -> Unit = {},
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    SettingRowLayout(
        modifier = modifier
            .onFocusChanged { focused = it.isFocused }
            .focusedRowStyle(focused)
            .clickable(interactionSource = null, indication = null, onClick = onClick),
        title = title,
        subtitle = subtitle,
        value = value,
        leading = leading,
        trailing = trailing,
        titleColor = OverwatchColors.Text,
    )
}

@Composable
private fun SettingRowLayout(
    modifier: Modifier,
    title: String,
    subtitle: String?,
    value: String?,
    leading: @Composable () -> Unit,
    trailing: @Composable () -> Unit,
    titleColor: Color,
) {
    Row(
        modifier = modifier.fillMaxWidth().heightIn(min = 42.dp).padding(horizontal = 10.dp, vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        leading()
        Column(Modifier.weight(1f)) {
            Text(title, color = titleColor, fontSize = 11.sp, fontWeight = FontWeight.Medium)
            if (subtitle != null) Text(subtitle, color = OverwatchColors.Muted, fontSize = 8.sp, modifier = Modifier.padding(top = 2.dp))
        }
        if (value != null) Text(value, color = OverwatchColors.Muted, fontSize = 9.5.sp)
        trailing()
    }
    Box(Modifier.fillMaxWidth().height(0.5.dp).background(RowDivider))
}
