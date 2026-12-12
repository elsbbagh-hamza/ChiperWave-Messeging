package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.ui.theme.VerifiedMint
import com.example.ui.theme.WallpaperPattern
import kotlin.math.PI
import kotlin.math.sin

@Composable
fun ChatWallpaperBackground(
    pattern: WallpaperPattern,
    modifier: Modifier = Modifier
) {
    val bgColor = MaterialTheme.colorScheme.background
    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary

    Canvas(modifier = modifier.fillMaxSize()) {
        drawRect(
            brush = Brush.verticalGradient(
                colors = listOf(
                    bgColor,
                    bgColor.copy(alpha = 0.94f),
                    primary.copy(alpha = 0.06f)
                )
            )
        )

        when (pattern) {
            WallpaperPattern.ACOUSTIC_WAVES -> {
                val waveCount = 5
                for (w in 0 until waveCount) {
                    val path = Path()
                    val yBase = size.height * (0.22f + w * 0.14f)
                    val amp = 26f + w * 10f
                    path.moveTo(0f, yBase)
                    var x = 0f
                    while (x <= size.width) {
                        val y = yBase + sin((x / size.width) * 2.5 * PI + w * 0.9).toFloat() * amp
                        path.lineTo(x, y)
                        x += 18f
                    }
                    drawPath(
                        path = path,
                        color = if (w % 2 == 0) primary.copy(alpha = 0.10f) else tertiary.copy(alpha = 0.09f),
                        style = Stroke(width = 2.5f)
                    )
                }
            }

            WallpaperPattern.CRYPTO_GRID -> {
                val step = 72f
                var x = 0f
                while (x <= size.width) {
                    drawLine(
                        color = primary.copy(alpha = 0.06f),
                        start = Offset(x, 0f),
                        end = Offset(x, size.height),
                        strokeWidth = 1f
                    )
                    x += step
                }
                var y = 0f
                while (y <= size.height) {
                    drawLine(
                        color = primary.copy(alpha = 0.06f),
                        start = Offset(0f, y),
                        end = Offset(size.width, y),
                        strokeWidth = 1f
                    )
                    y += step
                }
            }

            WallpaperPattern.STARFIELD -> {
                for (i in 0 until 45) {
                    val px = ((i * 197 + 43) % 1000) / 1000f * size.width
                    val py = ((i * 313 + 79) % 1000) / 1000f * size.height
                    val radius = if (i % 5 == 0) 3.2f else 1.6f
                    val color = if (i % 3 == 0) tertiary.copy(alpha = 0.24f) else primary.copy(alpha = 0.18f)
                    drawCircle(color = color, radius = radius, center = Offset(px, py))
                }
            }

            WallpaperPattern.PURE_GRADIENT -> {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(primary.copy(alpha = 0.10f), Color.Transparent),
                        center = Offset(size.width * 0.85f, size.height * 0.15f),
                        radius = size.width * 0.8f
                    )
                )
            }
        }
    }
}

@Composable
fun EncryptedBadgeChip(
    label: String = "AES-256-GCM",
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(50),
        color = VerifiedMint.copy(alpha = 0.13f),
        border = androidx.compose.foundation.BorderStroke(1.dp, VerifiedMint.copy(alpha = 0.35f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = Icons.Rounded.Lock,
                contentDescription = "End-to-end encrypted",
                tint = VerifiedMint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(modifier = Modifier.width(5.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.labelSmall,
                color = VerifiedMint,
                fontWeight = FontWeight.SemiBold
            )
        }
    }
}

@Composable
fun ContactAvatar(
    name: String,
    hueSeed: Int = name.hashCode(),
    size: Dp = 46.dp,
    modifier: Modifier = Modifier
) {
    val initials = name.trim()
        .split(" ")
        .filter { it.isNotBlank() }
        .take(2)
        .joinToString("") { it.first().uppercaseChar().toString() }
        .ifEmpty { "CW" }

    val primary = MaterialTheme.colorScheme.primary
    val tertiary = MaterialTheme.colorScheme.tertiary
    val accent = if (hueSeed % 2 == 0) primary else tertiary

    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(
                Brush.linearGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.32f),
                        MaterialTheme.colorScheme.surfaceVariant
                    )
                )
            )
            .border(1.5.dp, accent.copy(alpha = 0.55f), CircleShape),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = initials,
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}
