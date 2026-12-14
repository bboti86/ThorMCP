package com.thormcp.app.ui.components

import android.graphics.BitmapFactory
import android.util.LruCache
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.thormcp.app.ui.theme.ThorCyan
import com.thormcp.app.ui.theme.ThorSurfaceElevated
import com.thormcp.app.ui.theme.ThorTextSecondary
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale

private object CoverArtCache {
    private val cache = LruCache<String, ImageBitmap>(64)

    fun get(path: String): ImageBitmap? = cache.get(path)

    fun put(path: String, bmp: ImageBitmap) {
        cache.put(path, bmp)
    }
}

fun platformAccentColor(platform: String): Color = when (platform.lowercase()) {
    "snes" -> Color(0xFFA78BFA)
    "nes" -> Color(0xFFEF4444)
    "gb", "gbc" -> Color(0xFF84CC16)
    "gba" -> Color(0xFF818CF8)
    "nds" -> Color(0xFF38BDF8)
    "3ds" -> Color(0xFFFB7185)
    "n64" -> Color(0xFF22C55E)
    "gc" -> Color(0xFF8B5CF6)
    "wii", "wiiu" -> Color(0xFF06B6D4)
    "switch" -> Color(0xFFF43F5E)
    "psx" -> Color(0xFF94A3B8)
    "ps2" -> Color(0xFF3B82F6)
    "psp" -> Color(0xFF0EA5E9)
    "vita" -> Color(0xFF60A5FA)
    "genesis", "sms", "gamegear", "segacd", "saturn" -> Color(0xFF2563EB)
    "dreamcast" -> Color(0xFFF97316)
    "arcade", "neogeo" -> Color(0xFFF59E0B)
    "pcengine" -> Color(0xFFEC4899)
    "scummvm", "dos", "openmw" -> Color(0xFF10B981)
    "pico8" -> Color(0xFFE879F9)
    "ps3" -> Color(0xFF6366F1)
    "xbox" -> Color(0xFF22C55E)
    "xbox360" -> Color(0xFF84CC16)
    "windows" -> Color(0xFF38BDF8)
    "ports" -> Color(0xFF14B8A6)
    "flash" -> Color(0xFFEF4444)
    else -> ThorCyan
}

@Composable
fun PlatformBadge(platform: String) {
    val accent = platformAccentColor(platform)
    Surface(
        color = accent.copy(alpha = 0.16f),
        shape = RoundedCornerShape(6.dp),
        border = BorderStroke(1.dp, accent.copy(alpha = 0.45f)),
    ) {
        Text(
            text = platform.uppercase(Locale.US),
            style = MaterialTheme.typography.labelSmall.copy(fontWeight = FontWeight.SemiBold),
            color = accent,
            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
        )
    }
}

@Composable
fun PulsingStatusDot(
    color: Color,
    active: Boolean,
    size: Dp = 7.dp,
) {
    if (!active) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
        return
    }

    val transition = rememberInfiniteTransition(label = "status_pulse")
    val ringAlpha by transition.animateFloat(
        initialValue = 0.65f,
        targetValue = 0.12f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 1200, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "ring_alpha",
    )

    Box(
        contentAlignment = Alignment.Center,
        modifier = Modifier.size(size + 6.dp),
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .alpha(ringAlpha)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.35f)),
        )
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(color),
        )
    }
}

@Composable
fun SectionHeader(
    icon: ImageVector,
    title: String,
    trailing: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = ThorCyan,
                modifier = Modifier.size(15.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = ThorTextSecondary,
            )
        }
        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun LocalCoverArtThumbnail(
    coverArtPath: String?,
    platform: String,
    width: Dp,
    height: Dp,
) {
    val accent = platformAccentColor(platform)
    val imageBitmap by produceState<ImageBitmap?>(
        initialValue = coverArtPath?.let { CoverArtCache.get(it) },
        key1 = coverArtPath,
    ) {
        val path = coverArtPath ?: return@produceState
        CoverArtCache.get(path)?.let {
            value = it
            return@produceState
        }
        value = withContext(Dispatchers.IO) {
            decodeSampledCover(path, targetPx = 256)?.also { decoded ->
                CoverArtCache.put(path, decoded)
            }
        }
    }

    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier = Modifier
            .size(width = width, height = height)
            .clip(shape)
            .background(
                Brush.verticalGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.22f),
                        ThorSurfaceElevated,
                    ),
                ),
            )
            .border(1.dp, accent.copy(alpha = if (imageBitmap != null) 0.45f else 0.3f), shape),
        contentAlignment = Alignment.Center,
    ) {
        val bmp = imageBitmap
        if (bmp != null) {
            Image(
                bitmap = bmp,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(3.dp),
                modifier = Modifier.padding(4.dp),
            ) {
                Icon(
                    imageVector = Icons.Rounded.SportsEsports,
                    contentDescription = null,
                    tint = accent.copy(alpha = 0.85f),
                    modifier = Modifier.size(18.dp),
                )
                Text(
                    text = platform.uppercase(Locale.US).take(5),
                    style = MaterialTheme.typography.labelSmall,
                    color = accent.copy(alpha = 0.9f),
                )
            }
        }
    }
}

private fun decodeSampledCover(path: String, targetPx: Int): ImageBitmap? {
    val file = File(path)
    if (!file.exists() || !file.isFile) return null
    return runCatching {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(file.absolutePath, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null

        var sampleSize = 1
        while (bounds.outWidth / sampleSize > targetPx * 2 || bounds.outHeight / sampleSize > targetPx * 2) {
            sampleSize *= 2
        }
        val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
        BitmapFactory.decodeFile(file.absolutePath, opts)?.asImageBitmap()
    }.getOrNull()
}

fun formatByteSize(bytes: Long): String {
    if (bytes <= 0L) return "0 B"
    val kb = 1024.0
    val mb = kb * 1024.0
    val gb = mb * 1024.0
    return when {
        bytes >= gb -> String.format(Locale.US, "%.2f GB", bytes / gb)
        bytes >= mb -> String.format(Locale.US, "%.1f MB", bytes / mb)
        bytes >= kb -> String.format(Locale.US, "%.0f KB", bytes / kb)
        else -> "$bytes B"
    }
}

fun formatUptime(elapsedMs: Long): String {
    val totalSec = (elapsedMs / 1000L).coerceAtLeast(0L)
    val hrs = totalSec / 3600L
    val mins = (totalSec % 3600L) / 60L
    val secs = totalSec % 60L
    return String.format(Locale.US, "%02d:%02d:%02d", hrs, mins, secs)
}

@Composable
fun InfoBadgeSpacer() {
    Spacer(modifier = Modifier.width(6.dp))
}
