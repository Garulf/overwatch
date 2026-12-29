package com.garulf.overwatch.next.theme

import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.sp
import com.garulf.overwatch.R

private val Atkinson = FontFamily(
    Font(R.font.atkinson_next_regular, FontWeight.Normal),
    Font(R.font.atkinson_next_medium, FontWeight.Medium),
    Font(R.font.atkinson_next_bold, FontWeight.Bold),
)

private val Bricolage = FontFamily(
    Font(R.font.bricolage_semibold, FontWeight.SemiBold),
    Font(R.font.bricolage_extrabold, FontWeight.ExtraBold),
)

private fun style(family: FontFamily, weight: FontWeight, size: TextUnit, lineHeight: TextUnit) = TextStyle(
    fontFamily = family,
    fontWeight = weight,
    fontSize = size,
    lineHeight = lineHeight,
    platformStyle = PlatformTextStyle(includeFontPadding = false),
    lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
)

internal object NextType {
    val hero = style(Bricolage, FontWeight.ExtraBold, 44.sp, 44.sp)
    val page = style(Bricolage, FontWeight.SemiBold, 28.sp, 34.sp)
    val title = style(Bricolage, FontWeight.ExtraBold, 28.sp, 32.sp)
    val row = style(Bricolage, FontWeight.SemiBold, 20.sp, 26.sp)
    val wordmark = style(Bricolage, FontWeight.SemiBold, 19.sp, 26.sp)
    val item = style(Atkinson, FontWeight.Medium, 16.sp, 20.sp)
    val action = style(Atkinson, FontWeight.Medium, 13.sp, 17.sp)
    val body = style(Atkinson, FontWeight.Normal, 13.sp, 17.sp)
    val meta = style(Atkinson, FontWeight.Medium, 11.sp, 15.sp)
    val badge = style(Atkinson, FontWeight.Bold, 8.sp, 10.sp)
    /** Lets text written for the other interface take this one's typeface at its own size. */
    val typeface = TextStyle(fontFamily = Atkinson)
    val clock = item.copy(fontFeatureSettings = "tnum")
}
