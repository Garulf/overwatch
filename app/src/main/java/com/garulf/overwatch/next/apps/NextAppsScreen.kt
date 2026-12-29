package com.garulf.overwatch.next.apps

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import coil3.ImageLoader
import com.garulf.overwatch.apps.LaunchableApp
import com.garulf.overwatch.apps.ui.AppsViewModel
import com.garulf.overwatch.apps.ui.NO_APPS_MESSAGE
import com.garulf.overwatch.apps.ui.orderLabel
import com.garulf.overwatch.games.ui.TileItem
import com.garulf.overwatch.games.ui.tileClick
import com.garulf.overwatch.home.AppBackdrop
import com.garulf.overwatch.next.home.AppArt
import com.garulf.overwatch.next.section.CardLook
import com.garulf.overwatch.next.section.CardPlaces
import com.garulf.overwatch.next.section.CardSection
import com.garulf.overwatch.next.section.SectionLayout
import com.garulf.overwatch.next.section.SectionNav
import com.garulf.overwatch.next.section.SectionShell
import com.garulf.overwatch.next.section.SectionView
import com.garulf.overwatch.next.section.moreRow
import com.garulf.overwatch.next.section.rememberViewChoice
import com.garulf.overwatch.next.section.searchRow
import com.garulf.overwatch.next.stage.NextSceneLoader
import com.garulf.overwatch.next.theme.NextGlyph
import com.garulf.overwatch.next.ui.CardEntry
import com.garulf.overwatch.next.ui.NextCard
import com.garulf.overwatch.next.ui.NextScreen
import com.garulf.overwatch.next.ui.NextShape
import com.garulf.overwatch.next.ui.RailOption
import com.garulf.overwatch.next.ui.RailRow
import com.garulf.overwatch.shelf.AppOrder
import com.garulf.overwatch.shell.MenuItem
import com.garulf.overwatch.shell.ShellEvent

private data class AppCard(val app: LaunchableApp) : CardEntry {
    override val key get() = app.packageName
}

@Composable
fun NextAppsScreen(
    viewModel: AppsViewModel,
    imageLoader: ImageLoader,
    sceneLoader: NextSceneLoader,
    overlayOpen: Boolean,
    onShellEvent: (ShellEvent) -> Unit,
) {
    val apps by viewModel.apps.collectAsStateWithLifecycle()
    val order by viewModel.order.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val nav = remember { SectionNav(MenuItem.APPS) }
    val places = rememberSaveable(saver = CardPlaces.Saver) { CardPlaces() }
    val view = remember(apps, order) { appsView(apps, order) }
    val choice = rememberViewChoice(order)
    val sort = { chosen: AppOrder ->
        if (chosen == order) {
            choice.forget()
            nav.focusContent()
        } else {
            choice.expect { it == chosen }
            places.at(chosen.name).startOver()
            viewModel.setOrder(chosen)
            nav.hold()
        }
    }
    val links = nav.links(onShellEvent)
    NextScreen {
        CardSection(
            section = MenuItem.APPS,
            view = view,
            isCurrent = { it.id == order && choice.hasArrived(order) },
            nav = nav,
            places = places,
            shell = SectionShell(overlayOpen, onShellEvent, sceneLoader),
            setup = null,
            note = message,
            rows = listOf(
                searchRow(links),
                RailRow(
                    "sort", NextGlyph.SORT, "Sort by",
                    value = orderLabel(order),
                    options = AppOrder.entries.map { RailOption(orderLabel(it), checked = it == order) { sort(it) } },
                ),
                moreRow(emptyList(), links),
            ),
            look = CardLook<AppCard>(
                layout = { SectionLayout.BANNERS },
                letters = { shown -> if (shown.id == AppOrder.A_TO_Z) shown.entries.orEmpty().map { it.app.label } else emptyList() },
                art = { AppBackdrop(it.app) },
                click = { card -> Modifier.tileClick(TileItem(card.app), onClick = { viewModel.launch(card.app) }, okLabel = "Launch") },
                card = { card, layout, focused, modifier ->
                    NextCard(layout.shape ?: NextShape.BANNER, card.app.label, null, focused, modifier) { AppArt(card.app, imageLoader) }
                },
            ),
        )
    }
}

private fun appsView(apps: List<LaunchableApp>?, order: AppOrder) = SectionView(
    id = order,
    place = order.name,
    title = orderLabel(order),
    entries = apps?.map(::AppCard),
    message = if (apps == null) "" else NO_APPS_MESSAGE,
    count = apps?.let { if (it.size == 1) "1 app" else "${it.size} apps" },
)
