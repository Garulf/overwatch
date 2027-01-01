package com.garulf.overwatch.settings.ui

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.R
import com.garulf.overwatch.next.settings.NextCategoryHeading
import com.garulf.overwatch.next.settings.NextCategoryItem
import com.garulf.overwatch.next.settings.NextSettingsFrame
import com.garulf.overwatch.next.settings.nextCategoryListHeight
import com.garulf.overwatch.profile.AccentColor
import com.garulf.overwatch.profile.OWNER_SEED
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.isOwner
import com.garulf.overwatch.profile.ui.AvatarTile
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.settings.GeoLocation
import com.garulf.overwatch.settings.ColorMode
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.settings.LauncherSettings
import com.garulf.overwatch.settings.SettingsAccess
import com.garulf.overwatch.settings.TemperatureUnit
import com.garulf.overwatch.settings.displayLabel
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.LocalInk
import com.garulf.overwatch.update.ui.SystemPane
import com.garulf.overwatch.update.ui.UpdateActions
import com.garulf.overwatch.ui.LocalLowEffects
import com.garulf.overwatch.ui.SettingsListFill
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.LocalAccent
import com.garulf.overwatch.ui.theme.SteamFocusEasing
import com.garulf.overwatch.ui.theme.color
import com.garulf.overwatch.ui.sound.LocalUiSounds
import com.garulf.overwatch.ui.sound.UiSound
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

private val CategoryColumnWidth = 192.dp
private val CategoryListPadding = 12.dp
private val CategoryItemPadding = 22.4.dp
private val CategoryIconSize = 15.dp
private val CategoryIconGap = 12.dp
private val CategoryBar = 3.dp
private val CategoryScaleOrigin = TransformOrigin(0.12f, 0.5f)
private const val CATEGORY_SCALE = 1.1f
private const val CATEGORY_SCALE_MS = 320
private val PaneSidePadding = 27.dp
private val NextRowsGutter = 16.dp
private val PaneBottomPadding = 15.dp
private val AccentDotSize = 9.dp
private val categoryHeadings = mapOf(
    SettingsCategory.SEARCH to "Overview",
    SettingsCategory.HOME_ROWS to "Launcher",
    SettingsCategory.BACKUP to "This TV",
)

/** The space beside a pane's rows. Next's rows bring their own, so their pane only leaves room for the scroll bar. */
@Composable
internal fun paneSidePadding(): Dp = if (interfaceStyle() == InterfaceStyle.NEXT) 0.dp else PaneSidePadding

@Composable
private fun noteInset(): Dp = if (interfaceStyle() == InterfaceStyle.NEXT) 16.dp else 0.dp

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
    val grid: GridActions = GridActions(),
    val moonlight: MoonlightActions = MoonlightActions.Unavailable,
    val youtube: YouTubeActions = YouTubeActions.Unavailable,
    val profiles: ProfilesActions = ProfilesActions.Unavailable,
    val setAutoUiScale: (Boolean) -> Unit = {},
    val setAutoScreenSize: (Boolean) -> Unit = {},
    val setUiScale: (Int) -> Unit = {},
    val setInterfaceStyle: (InterfaceStyle) -> Unit = {},
    val setColorMode: (ColorMode) -> Unit = {},
    val setFeaturedRow: (Boolean) -> Unit = {},
    val setScreenSize: (Int) -> Unit = {},
    val setUiSounds: (Boolean) -> Unit = {},
    val setRecentPortraits: (Boolean) -> Unit = {},
    val setNavigationSounds: (Boolean) -> Unit = {},
    val notifications: NotificationActions = NotificationActions.Unavailable,
    val setAppsOrder: (AppOrder) -> Unit = {},
    val updates: UpdateActions = UpdateActions.Unavailable,
    val homeKeyConnected: StateFlow<Boolean> = MutableStateFlow(false),
    val homeAssistant: HomeAssistantActions = HomeAssistantActions(),
    val frigate: FrigateActions = FrigateActions(),
    val music: MusicActions = MusicActions(),
    val health: HealthActions = HealthActions(),
    val homeRows: HomeRowsActions = HomeRowsActions(),
)

@Composable
fun SettingsScreen(
    settings: LauncherSettings,
    hiddenApps: List<HiddenApp>,
    imageLoader: ImageLoader,
    actions: SettingsActions,
    initialCategory: SettingsCategory = SettingsCategory.PROFILES,
    ownerLockGeneration: Int = 0,
    ownerUnlock: MutableState<String?> = remember { mutableStateOf<String?>(null) },
) {
    val activeId = actions.profiles.active
    val navigation = remember(activeId) { SettingsNavigation(initialCategory) }
    val visit = navigation.visit
    val selected = visit.category
    val page = rememberPageChange(selected)
    val selectedItem = remember { FocusRequester() }
    var query by remember(activeId) { mutableStateOf("") }
    var inRows by remember { mutableStateOf(false) }
    val rowsFocus = remember { FocusRequester() }
    val loadedProfiles by actions.profiles.profiles.collectAsState(initial = null as List<Profile>?)
    val profiles = loadedProfiles.orEmpty()
    val active = profiles.firstOrNull { it.id == activeId } ?: OWNER_SEED
    val owner = profiles.firstOrNull { it.id.isOwner } ?: OWNER_SEED
    DisposableEffect(activeId, ownerLockGeneration, owner.pinHash, ownerUnlock) {
        onDispose { ownerUnlock.value = null }
    }
    val ownerUnlocked = owner.hasPin && ownerUnlock.value == owner.pinHash
    var refocusRows by remember { mutableStateOf(false) }
    val ownerPresent = ownerUnlocked || activeId.isOwner || profiles.any { it.id.isOwner && !it.hasPin }
    val access = SettingsAccess(settings.locks, ownerPresent, personAllowed = settings.locks.isAllowed(activeId))
    fun paneUnlocked(category: SettingsCategory): Boolean = when (val area = category.area) {
        null -> loadedProfiles != null && ownerPresent
        !in settings.locks.locked -> true
        else -> loadedProfiles != null && access.canChange(area)
    }
    LaunchedEffect(refocusRows) {
        if (!refocusRows) return@LaunchedEffect
        withFrameNanos {}
        rowsFocus.requestFocusIfAttached()
        refocusRows = false
    }
    fun enterRows() {
        if (page.shown == selected) {
            rowsFocus.requestFocusIfAttached()
        } else {
            page.finish(selected)
            refocusRows = true
        }
    }

    val shown = page.shown
    val remote = if (shown == SettingsCategory.SEARCH || visit.destination == Setting.REMOTE) {
        LocalRemoteControls.current?.editor?.collectAsStateWithLifecycle()?.value
    } else null
    fun requiresUnlock(setting: Setting): Boolean {
        if (setting == Setting.REMOTE && remote != null && remote.profile == activeId && !remote.owner &&
            (remote.canEdit || !remote.layout.enabled)
        ) return false
        return setting.requiresUnlock(::paneUnlocked)
    }
    val locked = visit.destination?.let(::requiresUnlock) == true
    val style = interfaceStyle()
    var drawnStyle by remember { mutableStateOf(style) }
    LaunchedEffect(style) {
        if (style != drawnStyle) navigation.returnTo(INTERFACE_STYLE_TITLE)
        drawnStyle = style
    }
    val focus = remember(visit, locked, style) { visit.focus(locked) }
    val ready = loadedProfiles != null
    LaunchedEffect(focus, shown, ready) {
        if (focus == null || shown != selected || !ready) return@LaunchedEffect
        withFrameNanos {}
        if (!focus.request() && !rowsFocus.requestFocusIfAttached()) selectedItem.requestFocusIfAttached()
    }
    fun open(setting: Setting, from: String) {
        navigation.open(setting, from)
        page.finish(setting.category)
    }
    BackHandler(enabled = inRows) {
        if (navigation.canGoBack) {
            navigation.back()
            page.finish(navigation.visit.category)
        } else {
            selectedItem.requestFocusIfAttached()
        }
    }

    val categories = @Composable {
        CategoryColumn(
            selected = selected,
            selectedItem = selectedItem,
            onSelect = navigation::select,
            onEnterRows = ::enterRows,
            onOpenMenu = actions.openMenu,
        )
    }
    val rows: @Composable (Modifier) -> Unit = { modifier ->
        val scroll = key(shown) { rememberScrollState() }
        val sidePadding = if (shown == SettingsCategory.DISPLAY) 0.dp else paneSidePadding()
        val gutter = if (style == InterfaceStyle.NEXT) NextRowsGutter else 0.dp
        Column(
            modifier
                .fillMaxWidth()
                .focusRequester(rowsFocus)
                .onFocusChanged { inRows = it.hasFocus }
                .focusRestorer()
                .focusGroup()
                .scrollIndicator(scroll, endInset = if (style == InterfaceStyle.NEXT) 2.dp else 12.dp)
                .verticalScroll(scroll)
                .padding(start = sidePadding, end = sidePadding + gutter, top = 8.dp, bottom = PaneBottomPadding),
        ) {
            val ownerGate: @Composable () -> Unit = {
                OwnerGatePane(
                    ownerName = owner.name,
                    check = { pin -> actions.profiles.checkPin(owner.id, pin) },
                    onUnlocked = {
                        ownerUnlock.value = owner.pinHash
                        refocusRows = focus?.title != UNLOCK_ROW
                    },
                )
            }
            CompositionLocalProvider(LocalSettingFocus provides focus, LocalOpenSetting provides ::open) {
                val unlocked = paneUnlocked(shown)
                val deviceUnlocked = paneUnlocked(SettingsCategory.DEVICE)
                val wholePaneLocked = shown.area != null && shown != SettingsCategory.SYSTEM
                if (shown == SettingsCategory.SEARCH) {
                    SettingsSearch(query, { query = it }, actions, deviceUnlocked, ::requiresUnlock, ::open)
                } else if (shown == SettingsCategory.SETUP || shown == SettingsCategory.HEALTH) {
                    if (ready) key(activeId) {
                        val checks = setupChecks(settings, actions, ::paneUnlocked)
                        if (shown == SettingsCategory.SETUP) SetupChecklist(checks, ::open)
                        else IntegrationHealth(checks, ::open)
                    }
                } else if (wholePaneLocked && !unlocked) {
                    if (ready) {
                        val gatePadding = if (shown == SettingsCategory.DISPLAY) paneSidePadding() else 0.dp
                        Column(Modifier.padding(horizontal = gatePadding)) {
                            LockedPaneRows(shown, actions, active, paneUnlocked(SettingsCategory.INTEGRATIONS))
                            ownerGate()
                        }
                    }
                } else {
                    CategoryPane(
                        shown, settings, hiddenApps, imageLoader, actions, active, unlocked,
                        canChooseScenes = paneUnlocked(SettingsCategory.INTEGRATIONS),
                        deviceUnlocked = deviceUnlocked,
                    ) {
                        if (ready) ownerGate()
                    }
                    if (shown == SettingsCategory.PROFILES && ready && !unlocked) ownerGate()
                }
            }
        }
    }

    if (style == InterfaceStyle.NEXT) {
        NextSettingsFrame(
            category = shown.label,
            person = if (ready) settingsHeader(active, owner.hasPin, access.personAllowed) else null,
            inRows = inRows,
            categories = categories,
            rows = { rows(Modifier.fillMaxHeight().pageChange(page)) },
        )
    } else {
        Row(Modifier.fillMaxSize().focusRestorer().focusGroup()) {
            categories()
            Column(Modifier.weight(1f).fillMaxHeight().background(LocalInk.current.pane).pageChange(page)) {
                PaneHeading(shown.label, if (ready) active else null, owner.hasPin, access.personAllowed)
                rows(Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun LockedPaneRows(category: SettingsCategory, actions: SettingsActions, active: Profile, canChooseScenes: Boolean) {
    when (category) {
        SettingsCategory.DEVICE -> {
            val connected by actions.homeKeyConnected.collectAsStateWithLifecycle()
            RemoteButtonsRow(connected, canChooseScenes)
        }
        SettingsCategory.APPEARANCE -> AccentRow(active.accent) { actions.profiles.setAccent(active.id, it) }
        else -> Unit
    }
}

@Composable
private fun PaneHeading(category: String, active: Profile?, ownerHasPin: Boolean, allowed: Boolean) {
    Row(
        Modifier.fillMaxWidth().padding(horizontal = PaneSidePadding).padding(top = 17.dp, bottom = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            category,
            color = LocalInk.current.text,
            fontSize = 21.sp,
            lineHeight = 26.sp,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.semantics { heading() },
        )
        if (active != null) {
            Text(
                settingsHeader(active, ownerHasPin, allowed),
                color = LocalInk.current.idle,
                fontSize = 12.sp,
                lineHeight = 15.sp,
                textAlign = TextAlign.End,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f),
            )
            AvatarTile(active, 21.dp)
        }
    }
    Box(Modifier.fillMaxWidth().height(1.dp).background(LocalInk.current.line))
}

@OptIn(androidx.compose.ui.ExperimentalComposeUiApi::class)
@Composable
private fun CategoryColumn(
    selected: SettingsCategory,
    selectedItem: FocusRequester,
    onSelect: (SettingsCategory) -> Unit,
    onEnterRows: () -> Unit,
    onOpenMenu: () -> Unit,
) {
    val sounds = LocalUiSounds.current
    val next = interfaceStyle() == InterfaceStyle.NEXT
    val surface = if (next) {
        Modifier.fillMaxSize()
    } else {
        Modifier.width(CategoryColumnWidth).fillMaxHeight().background(SettingsListFill).padding(vertical = CategoryListPadding)
    }
    BoxWithConstraints(
        surface
            .onPreviewKeyEvent { event ->
                val handled = event.key == Key.DirectionLeft || event.key == Key.DirectionRight
                if (handled && event.type == KeyEventType.KeyDown) {
                    if (event.key == Key.DirectionLeft) {
                        if (!next) onOpenMenu()
                    } else {
                        sounds.play(UiSound.BASIC_NAV)
                        onEnterRows()
                    }
                }
                handled
            }
            .focusProperties { onEnter = { selectedItem.requestFocusIfAttached() } }
            .focusGroup(),
    ) {
        LaunchedEffect(selectedItem) { selectedItem.requestFocusIfAttached() }
        val scroll = rememberScrollState()
        val list = Modifier.scrollIndicator(scroll, endInset = 2.dp).verticalScroll(scroll)
        val categories = SettingsCategory.entries
        val bounds = if (next) {
            list.height(nextCategoryListHeight(maxHeight, categories.size, categoryHeadings.size))
        } else list
        val itemHeight = if (maxHeight >= 480.dp) 31.dp else 27.dp
        Column(bounds) {
            val item = if (next) Modifier.weight(1f) else Modifier.height(itemHeight)
            categories.forEach { category ->
                categoryHeadings[category]?.let { CategoryHeading(it, first = category == categories.first()) }
                val requester = if (selected == category) Modifier.focusRequester(selectedItem) else Modifier
                CategoryItem(
                    category, selected == category, onSelect = { onSelect(category) },
                    onClick = onEnterRows, modifier = requester.then(item),
                )
            }
        }
    }
}

@Composable
private fun CategoryHeading(label: String, first: Boolean = false) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextCategoryHeading(label, first)
    Text(
        label.uppercase(),
        color = LocalInk.current.idle,
        fontSize = 10.sp,
        lineHeight = 14.sp,
        fontWeight = FontWeight.Bold,
        letterSpacing = 1.sp,
        modifier = Modifier.padding(start = CategoryItemPadding, top = if (first) 0.dp else 6.dp, bottom = 6.dp)
            .semantics { heading() },
    )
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
    val sounds = LocalUiSounds.current
    val press = modifier
        .semantics { this.selected = selected }
        .onFocusChanged {
            focused = it.isFocused
            // Removing the focused row can return focus to the current category mid-link.
            if (it.isFocused && !selected) {
                sounds.play(UiSound.CHANGE_TABS)
                onSelect()
            }
        }
        .clickable(interactionSource = null, indication = null, onClick = onClick)
    if (interfaceStyle() == InterfaceStyle.NEXT) return NextCategoryItem(category, focused, selected, press)
    val instant = LocalLowEffects.current
    val scale by animateFloatAsState(
        targetValue = if (focused || selected) CATEGORY_SCALE else 1f,
        animationSpec = if (instant) snap() else tween(CATEGORY_SCALE_MS, easing = SteamFocusEasing),
        label = "categoryScale",
    )
    val textColor = if (focused || selected) LocalInk.current.text else LocalInk.current.idle
    val accent = LocalAccent.current
    val fill = remember(accent, focused, selected) {
        if (focused || selected) {
            Brush.horizontalGradient(listOf(accent.copy(alpha = if (focused) 0.5f else 0.25f), Color.Transparent))
        } else null
    }
    Box(
        press
            .fillMaxWidth()
            .then(if (fill != null) Modifier.background(fill) else Modifier)
            .then(if (focused || selected) Modifier.drawBehind { drawRect(accent, size = Size(CategoryBar.toPx(), size.height)) } else Modifier)
            .padding(horizontal = CategoryItemPadding),
        contentAlignment = Alignment.CenterStart,
    ) {
        Row(
            Modifier.fillMaxWidth().graphicsLayer {
                scaleX = scale
                scaleY = scale
                transformOrigin = CategoryScaleOrigin
            },
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(CategoryIconGap),
        ) {
            Image(category.icon, contentDescription = null, colorFilter = ColorFilter.tint(textColor), modifier = Modifier.size(CategoryIconSize))
            Text(category.label, color = textColor, fontSize = 12.sp, lineHeight = 16.5.sp)
        }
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
    canChooseScenes: Boolean,
    deviceUnlocked: Boolean,
    ownerGate: @Composable () -> Unit,
) {
    when (category) {
        SettingsCategory.SEARCH, SettingsCategory.SETUP, SettingsCategory.HEALTH -> Unit
        SettingsCategory.PROFILES -> ProfilesPane(actions.profiles, unlocked)
        SettingsCategory.HOME_ROWS -> {
            HomeRowsPane(actions.homeRows, hiddenApps, imageLoader, actions.unhide)
            RecentSettings(active.id)
        }
        SettingsCategory.INTEGRATIONS -> IntegrationsPane(settings, actions, active)
        SettingsCategory.DISPLAY -> DisplayPane(settings.display, actions, settings.lowEffects, deviceUnlocked)
        SettingsCategory.APPEARANCE -> AppearancePane(settings, actions, active)
        SettingsCategory.NOTIFICATIONS -> NotificationsPane(settings, actions.notifications)
        SettingsCategory.BACKUP -> {
            BackupPane(actions.backup)
            if (actions.profiles.active.isOwner && actions.updates.mainUser) {
                StorageManager()
            }
        }
        SettingsCategory.DEVICE -> DevicePane(actions, canChooseScenes)
        SettingsCategory.SYSTEM -> SystemPane(actions.updates, unlocked, ownerGate)
        SettingsCategory.ABOUT -> AboutPane()
    }
}

internal val LocalMainUserLock = staticCompositionLocalOf { false }
internal const val SET_ON_MAIN_USER = "Set on the main user"

@Composable
internal fun MainUserRow(
    title: String,
    content: @Composable () -> Unit,
) {
    if (LocalMainUserLock.current) InfoRow(title, SET_ON_MAIN_USER) else content()
}

internal const val RECENT_PORTRAITS_TITLE = "Portrait art on Recent"
internal const val RECENT_PORTRAITS_SUBTITLE = "Shows cover art after the first tile on Home's Recent row instead of wide art"

@Composable
private fun AppearancePane(settings: LauncherSettings, actions: SettingsActions, active: Profile) {
    SectionHeader("Visuals", first = true)
    MainUserRow("Low effects") {
        ToggleRow(
            title = "Low effects",
            subtitle = "Swaps the app art backdrop on Home for a plain gradient, which is smoother on slower hardware",
            on = settings.lowEffects,
            onToggle = actions.setLowEffects,
        )
    }
    MainUserRow(RECENT_PORTRAITS_TITLE) {
        ToggleRow(
            title = RECENT_PORTRAITS_TITLE,
            subtitle = RECENT_PORTRAITS_SUBTITLE,
            on = settings.recentPortraits,
            onToggle = actions.setRecentPortraits,
        )
    }
    SectionHeader("Sounds")
    MainUserRow("UI sounds") {
        ToggleRow(title = "UI sounds", on = settings.uiSounds, onToggle = actions.setUiSounds)
    }
    MainUserRow("Navigation sounds") {
        ToggleRow(
            title = "Navigation sounds",
            on = settings.navigationSounds,
            enabled = settings.uiSounds,
            onToggle = actions.setNavigationSounds,
        )
    }
    SectionHeader("Profile")
    AccentRow(active.accent) { actions.profiles.setAccent(active.id, it) }
}

@Composable
internal fun AccentRow(accent: AccentColor, onPick: (AccentColor) -> Unit) {
    ValueRow(
        title = "Accent color",
        options = AccentColor.entries,
        current = accent,
        label = { it.label },
        onPick = onPick,
        buttonLeading = { Box(Modifier.size(AccentDotSize).background(accent.color, CircleShape)) },
    )
}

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
    val mainUserLock = LocalMainUserLock.current
    SectionHeader("Weather", first = true)
    MainUserRow("Location") {
        SettingRow(
            title = "Location",
            subtitle = settings.location?.displayLabel() ?: "Not set",
            onClick = { pickerOpen = !pickerOpen },
            modifier = Modifier.focusRequester(locationRow),
        )
    }
    if (pickerOpen && !mainUserLock) {
        WeatherLocationPicker(
            search = actions.searchPlaces,
            onPick = {
                actions.setLocation(it)
                closePicker()
            },
            onClose = closePicker,
        )
    }
    MainUserRow("Temperature unit") {
        ValueRow(
            title = "Temperature unit",
            options = TemperatureUnit.entries,
            current = settings.unit,
            label = { if (it == TemperatureUnit.FAHRENHEIT) "Fahrenheit" else "Celsius" },
            onPick = actions.setUnit,
        )
    }
    if (settings.location != null && !mainUserLock) {
        SettingRow(
            title = "Clear location",
            onClick = {
                refocusLocation = true
                actions.setLocation(null)
            },
        )
    }
    SectionHeader("Services")
    Text(
        "Steam ID, YouTube channels and Google sign-in belong to ${active.name}.",
        color = LocalInk.current.idle,
        fontSize = 11.sp,
        modifier = Modifier.padding(start = noteInset(), bottom = 4.dp),
    )
    SteamIntegration(actions.steam)
    PlexIntegration(
        actions.plex, settings.builtInPlexPlayer,
        LiveSwitches(settings.liveTv, settings.liveFree, settings.liveTuner, settings.liveChangeOnRest).takeIf { active.id.isOwner },
    )
    YouTubeIntegration(actions.youtube)
    SectionHeader("PC gaming")
    MoonlightIntegration(actions.moonlight)
    StreamingIntegration(actions.moonlight)
    SteamGridIntegration(actions.grid)
    SectionHeader("Home Assistant")
    HomeAssistantIntegration(actions.homeAssistant)
    StatusIntegration()
    SectionHeader("Music")
    MusicIntegration(actions.music)
    SectionHeader("Cameras")
    FrigateIntegration(actions.frigate, active)
}

@Composable
private fun DevicePane(actions: SettingsActions, canChooseScenes: Boolean) {
    val launch = actions.launchSettings
    val connected by actions.homeKeyConnected.collectAsStateWithLifecycle()
    SectionHeader("TV shortcuts", first = true)
    SettingRow("Wi-Fi", onClick = { launch(SettingsIntents.wifi()) })
    SettingRow("Display", onClick = { launch(SettingsIntents.display()) })
    SettingRow("Sound", onClick = { launch(SettingsIntents.sound()) })
    SectionHeader("Remotes and accessories")
    RemoteButtonsRow(connected, canChooseScenes) { launch(SettingsIntents.accessibility()) }
    SettingRow(
        title = "Hold Home for quick settings",
        subtitle = if (connected) "Hold Home in any app to open the sidebar."
            else "In Android Accessibility, turn on ${stringResource(R.string.home_key_service_label)} under Services.",
        value = if (connected) "Active" else "Inactive",
    ) { launch(SettingsIntents.accessibility()) }
    ControllerDashboard(launch)
    RemoteBatteryRow(launch)
    SectionHeader("Connections and settings")
    PhoneAccessRow()
    PairedTvsRow()
    SettingRow("All settings", onClick = { launch(SettingsIntents.all()) })
}
