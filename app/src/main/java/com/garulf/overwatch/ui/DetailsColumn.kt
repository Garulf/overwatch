package com.garulf.overwatch.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text

val PAGE_SUMMARY_WIDTH = 520.dp
val DETAILS_COLUMN_GAP = 36.dp
val PageSummaryColor = Color(0xFFDCDEDF)
private val LABEL_WIDTH = 78.dp
private val ROW_GAP = 3.dp
private const val FADE_MS = 200
private val LabelColor = Color.White.copy(alpha = 0.7f)
private val ValueColor = Color(0xFFD3D3D3)

fun detailRowTag(label: String) = "detail-row-$label"

/** One line of the details column: an uppercase label and a one-line value. */
data class DetailRow(val label: String, val value: String)

/** Builds rows in order, leaving out any without a value. */
fun detailRows(vararg rows: Pair<String, String?>): List<DetailRow> =
    rows.mapNotNull { (label, value) -> value?.takeIf { it.isNotBlank() }?.let { DetailRow(label, it) } }

/** The column beside a page's summary, after Steam's GAME INFO stat rows; it fades in when its data lands. */
@Composable
fun DetailsColumn(rows: List<DetailRow>, modifier: Modifier = Modifier) {
    val enter = if (LocalLowEffects.current) EnterTransition.None else fadeIn(tween(FADE_MS, easing = FastOutSlowInEasing))
    AnimatedVisibility(rows.isNotEmpty(), modifier, enter = enter, exit = fadeOut(tween(0))) {
        Column(verticalArrangement = Arrangement.spacedBy(ROW_GAP)) {
            rows.forEach { row -> DetailLine(row) }
        }
    }
}

@Composable
private fun DetailLine(row: DetailRow) {
    Row(Modifier.testTag(detailRowTag(row.label)), verticalAlignment = Alignment.CenterVertically) {
        Text(
            row.label.uppercase(),
            color = LabelColor,
            fontSize = 9.sp,
            lineHeight = 15.sp,
            fontWeight = FontWeight.Bold,
            letterSpacing = 0.375.sp,
            maxLines = 1,
            modifier = Modifier.width(LABEL_WIDTH),
        )
        Text(
            row.value,
            color = ValueColor,
            fontSize = 10.5.sp,
            lineHeight = 15.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

/** A page's summary block: an optional tagline over up to six lines of text, 520 dp wide. */
@Composable
fun PageSummary(text: String?, tagline: String?, modifier: Modifier = Modifier) {
    if (text == null && tagline == null) return
    Column(modifier.width(PAGE_SUMMARY_WIDTH)) {
        tagline?.let {
            Text(
                it,
                color = Color.White,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(bottom = 6.dp),
            )
        }
        text?.let {
            Text(it, color = PageSummaryColor, fontSize = 12.sp, lineHeight = 16.8.sp, maxLines = 6, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** The first screen's text: the summary at the page edge and the details column beside it. */
@Composable
fun SummaryAndDetails(text: String?, tagline: String?, rows: List<DetailRow>, modifier: Modifier = Modifier, top: Dp = 16.dp) {
    Row(modifier.padding(start = PAGE_EDGE, end = PAGE_EDGE, top = top)) {
        Column(Modifier.width(PAGE_SUMMARY_WIDTH)) { PageSummary(text, tagline) }
        DetailsColumn(rows, Modifier.padding(start = DETAILS_COLUMN_GAP).weight(1f))
    }
}
