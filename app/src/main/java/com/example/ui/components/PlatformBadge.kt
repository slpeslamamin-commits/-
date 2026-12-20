package com.example.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AlternateEmail
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Brush
import androidx.compose.material.icons.rounded.ChatBubble
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.LiveTv
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Send
import androidx.compose.material.icons.rounded.SportsEsports
import androidx.compose.material.icons.rounded.Work
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.data.parseHexColor
import com.example.ui.theme.JakartaFontFamily

@Composable
fun PlatformBadge(
    platformKey: String,
    colorHex: String,
    size: Dp = 44.dp,
    modifier: Modifier = Modifier
) {
    val baseColor = parseHexColor(colorHex)
    val key = platformKey.lowercase()
    val corner = RoundedCornerShape(size * 0.30f)

    val backgroundBrush = when (key) {
        "instagram" -> Brush.linearGradient(
            colors = listOf(Color(0xFFF58529), Color(0xFFDD2A7B), Color(0xFF8134AF))
        )
        "tiktok" -> Brush.linearGradient(
            colors = listOf(Color(0xFF0F172A), Color(0xFF164E63))
        )
        "threads", "x" -> Brush.linearGradient(
            colors = listOf(Color(0xFF18181B), Color(0xFF334155))
        )
        else -> Brush.linearGradient(
            colors = listOf(
                baseColor,
                baseColor.copy(alpha = 0.80f)
            )
        )
    }

    val contentTint = if (key == "snapchat" || (key !in listOf("instagram", "tiktok", "threads", "x") && baseColor.luminance() > 0.65f)) {
        Color(0xFF111827)
    } else {
        Color.White
    }

    Box(
        modifier = modifier
            .size(size)
            .clip(corner)
            .background(backgroundBrush),
        contentAlignment = Alignment.Center
    ) {
        val innerSize = size * 0.54f
        when (key) {
            "youtube" -> Icon(
                imageVector = Icons.Rounded.PlayArrow,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(innerSize * 1.15f)
            )
            "facebook" -> Text(
                text = "f",
                fontFamily = JakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.56f).sp,
                color = Color.White
            )
            "threads" -> Icon(
                imageVector = Icons.Rounded.AlternateEmail,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(innerSize)
            )
            "x" -> Text(
                text = "𝕏",
                fontFamily = JakartaFontFamily,
                fontWeight = FontWeight.Bold,
                fontSize = (size.value * 0.46f).sp,
                color = Color.White
            )
            "instagram" -> Canvas(modifier = Modifier.size(innerSize)) {
                val stroke = Stroke(width = this.size.width * 0.11f)
                drawRoundRect(
                    color = Color.White,
                    cornerRadius = CornerRadius(this.size.width * 0.28f),
                    style = stroke
                )
                drawCircle(
                    color = Color.White,
                    radius = this.size.width * 0.22f,
                    style = stroke
                )
                drawCircle(
                    color = Color.White,
                    radius = this.size.width * 0.065f,
                    center = Offset(this.size.width * 0.74f, this.size.height * 0.26f)
                )
            }
            "tiktok" -> Canvas(modifier = Modifier.size(innerSize)) {
                val w = this.size.width
                val h = this.size.height
                val strokeW = w * 0.13f
                fun drawNote(offset: Offset, color: Color) {
                    drawLine(
                        color = color,
                        start = Offset(w * 0.56f + offset.x, h * 0.16f + offset.y),
                        end = Offset(w * 0.56f + offset.x, h * 0.68f + offset.y),
                        strokeWidth = strokeW,
                        cap = StrokeCap.Round
                    )
                    drawArc(
                        color = color,
                        startAngle = 0f,
                        sweepAngle = 220f,
                        useCenter = false,
                        topLeft = Offset(w * 0.18f + offset.x, h * 0.48f + offset.y),
                        size = Size(w * 0.38f, h * 0.38f),
                        style = Stroke(width = strokeW, cap = StrokeCap.Round)
                    )
                    val path = Path().apply {
                        moveTo(w * 0.56f + offset.x, h * 0.18f + offset.y)
                        quadraticTo(
                            w * 0.76f + offset.x, h * 0.28f + offset.y,
                            w * 0.85f + offset.x, h * 0.29f + offset.y
                        )
                    }
                    drawPath(path, color = color, style = Stroke(width = strokeW, cap = StrokeCap.Round))
                }
                drawNote(Offset(-w * 0.04f, -h * 0.03f), Color(0xFF25F4EE))
                drawNote(Offset(w * 0.04f, h * 0.03f), Color(0xFFFE2C55))
                drawNote(Offset.Zero, Color.White)
            }
            "snapchat" -> Icon(
                imageVector = Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "linkedin" -> Icon(
                imageVector = Icons.Rounded.Work,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "telegram" -> Icon(
                imageVector = Icons.Rounded.Send,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize * 0.92f)
            )
            "whatsapp" -> Icon(
                imageVector = Icons.Rounded.ChatBubble,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize * 0.92f)
            )
            "twitch" -> Icon(
                imageVector = Icons.Rounded.LiveTv,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "kick" -> Icon(
                imageVector = Icons.Rounded.SportsEsports,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "spotify" -> Icon(
                imageVector = Icons.Rounded.GraphicEq,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "github" -> Icon(
                imageVector = Icons.Rounded.Code,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "behance" -> Icon(
                imageVector = Icons.Rounded.Brush,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "website" -> Icon(
                imageVector = Icons.Rounded.Language,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            "music" -> Icon(
                imageVector = Icons.Rounded.MusicNote,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
            else -> Icon(
                imageVector = Icons.Rounded.Link,
                contentDescription = null,
                tint = contentTint,
                modifier = Modifier.size(innerSize)
            )
        }
    }
}
