package com.garulf.overwatch.settings.ui

import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.border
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
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.displayLabel
import com.garulf.overwatch.ui.theme.OverwatchColors

private val FocusedFill = Color(0xFF3A4654)
private val SelectedFill = Color(0xFF24313F)
private val RowDivider = Color(0xFF26323F)
private val SwitchOff = Color(0xFF9AA4AE)
private val rowShape = RoundedCornerShape(2.dp)

data class SettingsActions(
    val setUnit: (TemperatureUnit) -> Unit,
    val setLocation: (GeoLocation?) -> Unit,
    val setLowEffects: (Boolean) -> Unit,
    val searchPlaces: suspend (String) -> List<GeoLocation>,
    val unhide: (HiddenApp) -> Unit,
    val launchSettings: (Intent) -> Unit,
    val openMenu: () -> Unit,
)

@Composable
fun SettingsScreen(
    settings: LauncherSettings,
    hiddenApps: List<HiddenApp>,
    imageLoader: ImageLoader,
    actions: SettingsActions,
) {
    var selected by remember { mutableStateOf(SettingsCategory.PROFILES) }
    val rowsFocus = remember { FocusRequester() }

    Column(Modifier.fillMaxSize().padding(start = 20.dp, top = 24.dp)) {
        Text("Settings", color = OverwatchColors.Text, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        Text("Owner, all settings unlocked", color = OverwatchColors.Muted, fontSize = 10.sp, modifier = Modifier.padding(top = 2.dp))
        Row(Modifier.fillMaxSize().padding(top = 14.dp)) {
            CategoryColumn(
                selected = selected,
                onSelect = { selected = it },
                onEnterRows = { runCatching { rowsFocus.requestFocus() } },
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
                CategoryPane(selected, settings, hiddenApps, imageLoader, actions)
            }
        }
    }
}

@Composable
private fun CategoryColumn(
    selected: SettingsCategory,
    onSelect: (SettingsCategory) -> Unit,
    onEnterRows: () -> Unit,
    onOpenMenu: () -> Unit,
) {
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
            .focusRestorer()
            .focusGroup(),
    ) {
        SettingsCategory.entries.forEach { category ->
            CategoryItem(category, selected == category, onSelect = { onSelect(category) }, onClick = onEnterRows)
        }
    }
}

@Composable
private fun CategoryItem(category: SettingsCategory, selected: Boolean, onSelect: () -> Unit, onClick: () -> Unit) {
    var focused by remember { mutableStateOf(false) }
    val fill = when {
        focused -> FocusedFill
        selected -> SelectedFill
        else -> Color.Transparent
    }
    Box(
        Modifier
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
            Box(Modifier.align(Alignment.CenterStart).size(width = 2.5.dp, height = 16.dp).background(OverwatchColors.Accent))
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
) {
    when (category) {
        SettingsCategory.PROFILES -> {
            SettingRow("Owner", "Full access", onClick = {})
            InfoRow("More people arrive with profiles.")
        }
        SettingsCategory.HOME_ROWS -> HiddenAppsList(hiddenApps, imageLoader, actions.unhide)
        SettingsCategory.INTEGRATIONS -> IntegrationsPane(settings, actions)
        SettingsCategory.APPEARANCE ->
            SettingRow(
                title = "Low effects",
                subtitle = "Turns off blur and motion for a smoother feel on slower hardware",
                trailing = { SwitchThumb(settings.lowEffects) },
                onClick = { actions.setLowEffects(!settings.lowEffects) },
            )
        SettingsCategory.BACKUP -> ComingSoonRow("Backup and restore")
        SettingsCategory.DEVICE -> DevicePane(actions.launchSettings)
        SettingsCategory.ABOUT -> AboutPane()
    }
}

@Composable
private fun IntegrationsPane(settings: LauncherSettings, actions: SettingsActions) {
    var pickerOpen by remember { mutableStateOf(false) }
    SectionHeader("Weather")
    SettingRow(
        title = "Location",
        subtitle = settings.location?.displayLabel() ?: "Not set",
        onClick = { pickerOpen = !pickerOpen },
    )
    if (pickerOpen) {
        WeatherLocationPicker(
            search = actions.searchPlaces,
            onPick = {
                actions.setLocation(it)
                pickerOpen = false
            },
            onClose = { pickerOpen = false },
        )
    }
    SettingRow(
        title = "Temperature unit",
        value = if (settings.unit == TemperatureUnit.FAHRENHEIT) "Fahrenheit" else "Celsius",
        onClick = { actions.setUnit(settings.unit.other()) },
    )
    if (settings.location != null) {
        SettingRow(title = "Clear location", onClick = { actions.setLocation(null) })
    }
    SectionHeader("Services")
    listOf("Steam", "Plex", "YouTube", "Moonlight").forEach { ComingSoonRow(it) }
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
internal fun ComingSoonRow(title: String) = InfoRow(title, value = "Coming soon")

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
    onClick: () -> Unit,
) {
    var focused by remember { mutableStateOf(false) }
    SettingRowLayout(
        modifier = Modifier
            .onFocusChanged { focused = it.isFocused }
            .background(if (focused) FocusedFill else Color.Transparent, rowShape)
            .border(1.dp, if (focused) Color.White.copy(alpha = 0.35f) else Color.Transparent, rowShape)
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

@Composable
private fun SwitchThumb(on: Boolean) {
    Box(
        modifier = Modifier
            .size(width = 28.dp, height = 15.dp)
            .background(if (on) OverwatchColors.Accent else OverwatchColors.Deep, CircleShape)
            .padding(2.dp),
        contentAlignment = if (on) Alignment.CenterEnd else Alignment.CenterStart,
    ) {
        Box(Modifier.size(11.dp).background(if (on) Color.White else SwitchOff, CircleShape))
    }
}
