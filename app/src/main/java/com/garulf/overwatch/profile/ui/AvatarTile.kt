package com.garulf.overwatch.profile.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.sp
import androidx.tv.material3.Text
import com.garulf.overwatch.profile.AvatarArt
import com.garulf.overwatch.profile.Profile
import com.garulf.overwatch.profile.initialOf
import com.garulf.overwatch.ui.ART_CORNER

private const val INITIAL_SCALE = 0.45f
private val roundedTile = RoundedCornerShape(ART_CORNER)

private val avatarBrushes: Map<AvatarArt, Brush> = AvatarArt.entries.associateWith { art ->
    Brush.verticalGradient(listOf(Color(art.top), Color(art.bottom)))
}

@Composable
fun AvatarTile(profile: Profile, size: Dp, modifier: Modifier = Modifier, shape: Shape = roundedTile) {
    val art = profile.avatar
    Box(
        modifier = modifier.size(size).background(avatarBrushes.getValue(art), shape),
        contentAlignment = Alignment.Center,
    ) {
        Text(
            text = initialOf(profile.name),
            color = Color(art.ink),
            fontSize = (size.value * INITIAL_SCALE).sp,
            fontWeight = FontWeight.Bold,
        )
    }
}
