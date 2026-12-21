package com.garulf.overwatch.profile.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.itemsIndexed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.focusRestorer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.tv.material3.Text
import coil3.ImageLoader
import com.garulf.overwatch.apps.AppArtFetcher
import com.garulf.overwatch.apps.AppArtKeyer
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppTile
import com.garulf.overwatch.home.APP_NOT_INSTALLED_MESSAGE
import com.garulf.overwatch.home.MessageBar
import com.garulf.overwatch.quick.SettingsIntents
import com.garulf.overwatch.shelf.IntentStarter
import com.garulf.overwatch.ui.LIBRARY_CAPSULE_WIDTH
import com.garulf.overwatch.ui.LIBRARY_EDGE
import com.garulf.overwatch.ui.LIBRARY_GRID_BOTTOM
import com.garulf.overwatch.ui.LIBRARY_GRID_TOP
import com.garulf.overwatch.ui.LibraryNote
import com.garulf.overwatch.ui.LibraryGridFocus
import com.garulf.overwatch.ui.LibraryTabs
import com.garulf.overwatch.ui.TabPill
import com.garulf.overwatch.ui.TransientMessage
import com.garulf.overwatch.ui.footer.FOOTER_HEIGHT
import com.garulf.overwatch.ui.footer.Footer
import com.garulf.overwatch.ui.footer.FooterHint
import com.garulf.overwatch.ui.footer.FooterScreenHints
import com.garulf.overwatch.ui.footer.ProvideFooterHost
import com.garulf.overwatch.ui.footer.footerHints
import com.garulf.overwatch.ui.gridMetrics
import com.garulf.overwatch.ui.libraryBackground
import com.garulf.overwatch.ui.requestFocusIfAttached
import com.garulf.overwatch.ui.theme.OverwatchColors

private enum class GuestTab(val label: String) { APPS("All apps"), RECENT("Recent") }

internal class GuestApps(private val starter: IntentStarter) {
    private val packages = mutableStateListOf<String>()

    fun launch(app: LaunchableApp): Boolean {
        if (!starter.start(app.packageName)) return false
        packages.remove(app.packageName)
        packages.add(0, app.packageName)
        return true
    }

    fun recent(installed: List<LaunchableApp>): List<LaunchableApp> {
        val byPackage = installed.associateBy { it.packageName }
        return packages.mapNotNull(byPackage::get)
    }
}

@Composable
internal fun GuestScreen(
    installed: List<LaunchableApp>?, starter: IntentStarter, onEnd: () -> Unit,
    child: String? = null, time: String? = null, extend: (() -> Unit)? = null,
) {
    val endLabel = if (child == null) "End guest" else "Exit kids"
    BackHandler(onBack = onEnd)
    val guest = remember { GuestApps(starter) }
    val context = LocalContext.current.applicationContext
    val settingsPackages = remember(context) {
        context.packageManager.queryIntentActivities(SettingsIntents.all(), 0).map { it.activityInfo.packageName }.toSet()
    }
    val launchable = remember(installed, settingsPackages) { installed?.filterNot { it.packageName in settingsPackages } }
    val images = remember(context) {
        ImageLoader.Builder(context)
            .components {
                add(AppArtKeyer())
                add(AppArtFetcher.Factory(context))
            }
            .diskCache(null)
            .build()
    }
    DisposableEffect(images) { onDispose { images.shutdown() } }
    val scope = rememberCoroutineScope()
    val messages = remember { TransientMessage(scope) }
    val message by messages.text.collectAsStateWithLifecycle()
    val tabFocus = remember { FocusRequester() }
    var tab by remember { mutableStateOf(GuestTab.APPS) }
    val gridFocus = remember(tab) { LibraryGridFocus() }
    LaunchedEffect(Unit) {
        withFrameNanos {}
        tabFocus.requestFocusIfAttached()
    }
    ProvideFooterHost {
        FooterScreenHints(listOf(FooterHint.back(endLabel))) {
            Box(Modifier.fillMaxSize().libraryBackground()) {
                Column(Modifier.fillMaxSize().padding(bottom = FOOTER_HEIGHT)) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = LIBRARY_EDGE).padding(top = 18.dp),
                        horizontalArrangement = Arrangement.spacedBy(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(child ?: "Guest", color = OverwatchColors.Text, fontWeight = FontWeight.Bold, fontSize = 21.sp)
                        Text(
                            time ?: "Overwatch forgets your activity when you leave. Other apps still use the current Android sign-ins.",
                            color = OverwatchColors.MenuIdle,
                            fontSize = 11.sp,
                            modifier = Modifier.weight(1f),
                        )
                        if (extend != null) TabPill("+15 min", selected = false, onClick = extend)
                        TabPill(endLabel, selected = false, onClick = onEnd)
                    }
                    val apps = if (tab == GuestTab.RECENT && launchable != null) guest.recent(launchable) else launchable
                    LibraryTabs(
                        tabs = GuestTab.entries,
                        selected = tab,
                        label = { it.label },
                        onSelect = { tab = it },
                        onOpenMenu = null,
                        contentFocus = gridFocus.entry.takeUnless { apps.isNullOrEmpty() },
                        pillModifier = { if (it == tab) Modifier.focusRequester(tabFocus) else Modifier },
                    )
                    when {
                        apps == null -> LibraryNote("Loading apps…")
                        launchable.isNullOrEmpty() -> LibraryNote("No apps available.")
                        apps.isEmpty() -> LibraryNote(if (child == null) "Apps you open as Guest appear here." else "Your recent apps appear here.")
                        else -> GuestGrid(apps, images, tabFocus, gridFocus) {
                            if (!guest.launch(it)) messages.show(APP_NOT_INSTALLED_MESSAGE)
                        }
                    }
                }
                MessageBar(message, Modifier.align(Alignment.BottomEnd).padding(bottom = FOOTER_HEIGHT))
                Footer(Modifier.align(Alignment.BottomCenter))
            }
        }
    }
}

@Composable
private fun GuestGrid(
    apps: List<LaunchableApp>,
    images: ImageLoader,
    tabFocus: FocusRequester,
    gridFocus: LibraryGridFocus,
    onLaunch: (LaunchableApp) -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val grid = remember(maxWidth) { gridMetrics(maxWidth - LIBRARY_EDGE * 2, LIBRARY_CAPSULE_WIDTH) }
        LazyVerticalGrid(
            columns = GridCells.Fixed(grid.columns),
            contentPadding = PaddingValues(
                start = LIBRARY_EDGE, end = LIBRARY_EDGE, top = LIBRARY_GRID_TOP, bottom = LIBRARY_GRID_BOTTOM,
            ),
            horizontalArrangement = Arrangement.spacedBy(grid.horizontalGap),
            verticalArrangement = Arrangement.spacedBy(grid.verticalGap),
            modifier = Modifier.fillMaxSize().focusRequester(gridFocus.group).focusRestorer().focusGroup(),
        ) {
            itemsIndexed(apps, key = { _, app -> app.packageName }) { index, app ->
                AppTile(
                    app, images, onClick = { onLaunch(app) }, allowOptions = false,
                    modifier = Modifier.footerHints(FooterHint.ok("Launch"))
                        .then(if (index < grid.columns) gridFocus.firstRow(tabFocus) else Modifier),
                )
            }
        }
    }
}
