package com.garulf.overwatch.ui.footer

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusState
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.focus.FocusEventModifierNode
import androidx.compose.ui.node.CompositionLocalConsumerModifierNode
import androidx.compose.ui.node.ModifierNodeElement
import androidx.compose.ui.node.currentValueOf
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.interfaceStyle
import com.garulf.overwatch.ui.theme.SteamMenuEasing

val FOOTER_HEIGHT = 30.dp
val MENU_TOP_INSET = 30.dp
const val FOOTER_TAG = "footer"
internal const val FOOTER_FADE_MS = 300

private val FooterFill = Color.Black.copy(alpha = 0.5f)
private val HairlineColor = Color.White.copy(alpha = 0.05f)
private val Hairline = 0.75.dp
private val SidePadding = 16.4.dp
private val ItemHorizontalPadding = 6.dp
private val ItemVerticalPadding = 3.75.dp
private val GlyphToLabel = 6.dp

/** The room a page leaves for the button hints. The Next interface has none. */
@Composable
internal fun footerInset(): Dp = if (interfaceStyle() == InterfaceStyle.NEXT) 0.dp else FOOTER_HEIGHT

val LocalFooterHost = staticCompositionLocalOf<FooterHintHost?> { null }
private val LocalFooterLayer = staticCompositionLocalOf<FooterLayer?> { null }

@Composable
fun ProvideFooterHost(content: @Composable () -> Unit) {
    val host = remember { FooterHintHost() }
    CompositionLocalProvider(LocalFooterHost provides host, content = content)
}

/**
 * Adds a layer of hints while this is in the composition; [Modifier.footerHints] inside [content] lands on it.
 * Pass a remembered or constant list: an equal list changes nothing.
 */
@Composable
fun FooterScreenHints(
    hints: List<FooterHint>,
    level: FooterLevel = FooterLevel.Screen,
    content: @Composable () -> Unit = {},
) {
    val host = LocalFooterHost.current
    val layer = remember(level) { FooterLayer(level, hints) }
    SideEffect { layer.hints = hints }
    DisposableEffect(host, layer) {
        host?.add(layer)
        onDispose { host?.remove(layer) }
    }
    CompositionLocalProvider(LocalFooterLayer provides layer, content = content)
}

/** Shows [hints] over the enclosing layer's while this element or a child has focus. */
fun Modifier.footerHints(vararg hints: FooterHint): Modifier = this then FooterHintsElement(hints.toList())

private data class FooterHintsElement(val hints: List<FooterHint>) : ModifierNodeElement<FooterHintsNode>() {
    override fun create() = FooterHintsNode(hints)
    override fun update(node: FooterHintsNode) = node.update(hints)
}

private class FooterHintsNode(private var hints: List<FooterHint>) :
    Modifier.Node(), FocusEventModifierNode, CompositionLocalConsumerModifierNode {
    private var focusedLayer: FooterLayer? = null

    override fun onFocusEvent(focusState: FocusState) {
        if (focusState.hasFocus) {
            focusedLayer = currentValueOf(LocalFooterLayer)?.also { it.focus(this, hints) }
        } else {
            focusedLayer?.blur(this)
            focusedLayer = null
        }
    }

    fun update(hints: List<FooterHint>) {
        this.hints = hints
        focusedLayer?.focus(this, hints)
    }

    override fun onDetach() {
        focusedLayer?.blur(this)
        focusedLayer = null
    }
}

/** The always-on control hint bar; hints swap instantly, the bar fades only when it shows or hides. */
@Composable
fun Footer(modifier: Modifier = Modifier) {
    FooterFor(owner = null, modifier)
}

/** The footer for a full-screen dialog window, which sits above the scrim and hides the shell's bar underneath. */
@Composable
fun DialogFooter(modifier: Modifier = Modifier) {
    val host = LocalFooterHost.current ?: return
    val owner = remember { Any() }
    DisposableEffect(host, owner) {
        host.claimBar(owner)
        onDispose { host.releaseBar(owner) }
    }
    FooterFor(owner, modifier)
}

@Composable
private fun FooterFor(owner: Any?, modifier: Modifier) {
    if (interfaceStyle() == InterfaceStyle.NEXT) return
    val host = LocalFooterHost.current ?: return
    val hints by host.resolved
    var shown by remember { mutableStateOf(hints) }
    if (hints.isNotEmpty()) shown = hints
    AnimatedVisibility(
        visible = hints.isNotEmpty() && host.drawsBar(owner),
        enter = fadeIn(tween(FOOTER_FADE_MS, easing = SteamMenuEasing)),
        exit = fadeOut(tween(FOOTER_FADE_MS, easing = SteamMenuEasing)),
        modifier = modifier,
    ) {
        FooterBar(shown)
    }
}

@Composable
internal fun FooterBar(hints: List<FooterHint>, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .testTag(FOOTER_TAG)
            .fillMaxWidth()
            .height(FOOTER_HEIGHT)
            .background(FooterFill)
            .drawBehind { drawHairline() }
            .padding(horizontal = SidePadding),
        horizontalArrangement = Arrangement.End,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        hints.forEach { hint -> key(hint.button) { Hint(hint) } }
    }
}

private fun DrawScope.drawHairline() {
    val brush = Brush.horizontalGradient(
        0f to Color.Transparent,
        0.25f to HairlineColor,
        0.75f to HairlineColor,
        1f to Color.Transparent,
    )
    drawRect(brush, size = Size(size.width, Hairline.toPx()))
}

@Composable
private fun Hint(hint: FooterHint) {
    Row(
        modifier = Modifier.padding(horizontal = ItemHorizontalPadding, vertical = ItemVerticalPadding),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(GlyphToLabel),
    ) {
        FooterGlyph(hint.button)
        Text(
            hint.label.orEmpty().uppercase(),
            color = Color.White,
            fontSize = 10.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.375.sp,
        )
    }
}
