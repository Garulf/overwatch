package com.garulf.overwatch.ui

import android.content.Context
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.garulf.overwatch.home.bellIcon
import com.garulf.overwatch.home.fill
import com.garulf.overwatch.home.stroke
import com.garulf.overwatch.next.ui.NextNoticeIcon
import com.garulf.overwatch.notify.Notice
import com.garulf.overwatch.notify.NoticeFamily
import com.garulf.overwatch.settings.InterfaceStyle
import com.garulf.overwatch.ui.theme.OverwatchColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private const val ICON_PX = 96

/** The row and toast logo: the source app's icon, else a glyph for the notice's family. */
@Composable
fun NoticeIcon(notice: Notice, modifier: Modifier = Modifier) {
    val icon = rememberAppIcon(notice.packageName)
    if (interfaceStyle() == InterfaceStyle.NEXT) {
        NextNoticeIcon(icon, notice.family, modifier)
        return
    }
    if (icon != null) {
        Image(icon, contentDescription = null, modifier = modifier)
        return
    }
    Box(modifier.background(OverwatchColors.Segment), contentAlignment = Alignment.Center) {
        Image(familyGlyph(notice.family), contentDescription = null, modifier = Modifier.fillMaxSize().padding(6.dp))
    }
}

@Composable
fun rememberAppIcon(packageName: String?): ImageBitmap? {
    val context = LocalContext.current
    val icon by produceState<ImageBitmap?>(null, packageName) {
        value = packageName?.let { withContext(Dispatchers.IO) { loadAppIcon(context, it) } }
    }
    return icon
}

fun loadAppIcon(context: Context, packageName: String): ImageBitmap? {
    val drawable = try {
        context.packageManager.getApplicationIcon(packageName)
    } catch (e: PackageManager.NameNotFoundException) {
        return null
    }
    val bitmap = Bitmap.createBitmap(ICON_PX, ICON_PX, Bitmap.Config.ARGB_8888)
    drawable.setBounds(0, 0, ICON_PX, ICON_PX)
    drawable.draw(Canvas(bitmap))
    return bitmap.asImageBitmap()
}

private fun familyGlyph(family: NoticeFamily): ImageVector = when (family) {
    NoticeFamily.SYSTEM, NoticeFamily.DOORBELL -> bellIcon
    NoticeFamily.APPS -> downloadGlyph
    NoticeFamily.GAME_HOST -> monitorGlyph
    NoticeFamily.BACKUP -> archiveGlyph
    NoticeFamily.UPDATES -> downloadGlyph
}

private fun glyph(build: ImageVector.Builder.() -> Unit): ImageVector =
    ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f)
        .apply(build)
        .build()

private val downloadGlyph = glyph {
    stroke("M12 3v11M7 9.5l5 5 5-5M4 19.5h16", Color.White, width = 2.2f)
}

private val monitorGlyph = glyph {
    stroke("M3 4.5h18v11.5H3z", Color.White, width = 2f)
    fill("M9 18.5h6v2H9z", Color.White)
}

private val archiveGlyph = glyph {
    stroke("M3.5 4h17v4.5h-17zM5 8.5V20h14V8.5M10 12h4", Color.White, width = 2f)
}
