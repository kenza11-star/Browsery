package dev.browsery.app.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import dev.browsery.app.engine.FaviconStore

/** Ikon pintasan: favicon situs bila berhasil diambil, kalau tidak huruf awal judul. */
@Composable
fun ShortcutIcon(url: String, title: String, ink: Color) {
    val ctx = LocalContext.current.applicationContext
    val icon by produceState<ImageBitmap?>(null, url) {
        value = FaviconStore.load(ctx, url)?.asImageBitmap()
    }
    val bmp = icon
    if (bmp != null) {
        Image(
            bitmap = bmp,
            contentDescription = null,
            contentScale = ContentScale.Fit,
            modifier = Modifier.size(34.dp).clip(RoundedCornerShape(8.dp)),
        )
    } else {
        Text(title.trim().take(1).uppercase(), style = MaterialTheme.typography.titleLarge, color = ink)
    }
}
