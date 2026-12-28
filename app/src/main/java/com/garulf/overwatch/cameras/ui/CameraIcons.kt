package com.garulf.overwatch.cameras.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.circle
import com.garulf.overwatch.home.stroke

private const val LINE = 2f
private val PEOPLE = setOf("person", "face")
private val VEHICLES = setOf("car", "truck", "bus", "motorcycle", "bicycle", "license_plate")
private val ANIMALS = setOf("dog", "cat", "bird", "horse", "deer", "bear", "fox", "raccoon", "rabbit", "squirrel")

private fun icon(vararg lines: String): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply { lines.forEach { stroke(it, Color.White, width = LINE) } }
        .build()

private val personIcon = icon(circle(12f, 7.5f, 3.5f), "M5 20.5a7 7 0 0 1 14 0")
private val vehicleIcon = icon("M3 16v-4l2.5-5h13L21 12v4zM3 12h18", circle(7f, 17.5f, 1.75f), circle(17f, 17.5f, 1.75f))
private val animalIcon = icon(
    "M8 17.5c0-2.5 2-4.5 4-4.5s4 2 4 4.5-2 2.5-4 2.5-4 0-4-2.5z",
    circle(6f, 11f, 1.25f), circle(10f, 6.5f, 1.25f), circle(14f, 6.5f, 1.25f), circle(18f, 11f, 1.25f),
)
private val packageIcon = icon("M4 7.5L12 3.5l8 4v9l-8 4-8-4zM4 7.5l8 4 8-4M12 11.5v9")
private val motionIcon = icon(circle(12f, 12f, 2.5f), "M6.5 6.5a8 8 0 0 0 0 11M17.5 6.5a8 8 0 0 1 0 11")

internal val notDetectingIcon = icon("M3 12c2.5-4 5.5-6 9-6s6.5 2 9 6c-2.5 4-5.5 6-9 6s-6.5-2-9-6z", "M4.5 4.5l15 15")

internal fun objectIcon(objects: List<String>): ImageVector = when {
    objects.any { it in PEOPLE } -> personIcon
    objects.any { it in VEHICLES } -> vehicleIcon
    objects.any { it in ANIMALS } -> animalIcon
    "package" in objects -> packageIcon
    else -> motionIcon
}
