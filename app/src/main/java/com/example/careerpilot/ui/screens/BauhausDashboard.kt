package com.example.careerpilot.ui.screens

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.sin

internal val BauhausOchre = Color(0xFFF2BA27)
internal val BauhausVermilion = Color(0xFFED642E)
internal val BauhausTeal = Color(0xFF53A5A7)
internal val BauhausInk = Color(0xFF211C18)
private val Paper = Color(0xFFFFF9EC)
private val NightPaper = Color(0xFF201D1A)

@Composable
internal fun bauhausPaper(): Color = if (MaterialTheme.colorScheme.background.luminance() < .5f) NightPaper else Paper

@Composable
internal fun bauhausInk(): Color =
    if (MaterialTheme.colorScheme.background.luminance() < .5f) Color(0xFFFFF2DB) else BauhausInk

@Composable
internal fun BauhausDashboardHero(
    name: String,
    role: String?,
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val outline = bauhausInk()
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = modifier.fillMaxWidth().clip(shape).background(bauhausPaper())
            .border(1.5.dp, outline, shape)
    ) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(start = 18.dp, end = 18.dp, top = 15.dp, bottom = 15.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Text(
                "Your career workspace",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold,
                letterSpacing = 1.sp,
                color = outline
            )
            Text(
                name,
                style = MaterialTheme.typography.headlineLarge,
                fontWeight = FontWeight.Black,
                color = outline
            )
            role?.let {
                Text(it, style = MaterialTheme.typography.bodyMedium, color = outline)
            }
        }

        // The moving ink is decorative. Draw it separately so it cannot obscure text or receive input.
        val phase = if (animate) {
            rememberInfiniteTransition(label = "Bauhaus print")
                .animateFloat(
                    initialValue = 0f,
                    targetValue = 1f,
                    animationSpec = infiniteRepeatable(tween(12000, easing = LinearEasing)),
                    label = "Print motif drift"
                )
        } else null

        Canvas(Modifier.fillMaxWidth().height(102.dp)) {
            // Reading phase only inside draw keeps the text and rest of the list out of the frame loop.
            val wave = sin((phase?.value ?: 0f) * 2.0 * PI).toFloat()
            val h = size.height
            val w = size.width
            val first = w * .41f
            val second = w * .72f

            clipRect(right = first) {
                drawRect(Paper)
                val center = Offset(first * (.52f + wave * .14f), h * .53f)
                drawCircle(BauhausOchre, h * .36f, center)
                for (i in 1..16) {
                    val x = first * (i / 17f)
                    drawLine(BauhausInk, Offset(x, h * .14f), Offset(x, h * .88f), 1.6.dp.toPx())
                }
            }

            clipRect(left = first, right = second) {
                drawRect(BauhausVermilion)
                val cellW = (second - first) / 3f
                val cellH = h / 3f
                for (row in 0..2) {
                    for (col in 0..2) {
                        val x = first + col * cellW
                        val y = row * cellH
                        val arc = if ((row + col) % 2 == 0) 0f else 180f
                        drawArc(Paper, arc, 180f, true, Offset(x, y), Size(cellW, cellH))
                    }
                }
            }

            clipRect(left = second) {
                drawRect(BauhausInk)
                val center = Offset((second + w) / 2f, h * .55f)
                val radius = minOf(h * (.38f + wave * .025f), (w - second) * .40f)
                drawCircle(BauhausVermilion, radius, center)
                drawCircle(BauhausOchre, radius * .81f, center)
                drawCircle(BauhausTeal, radius * .61f, center)
                drawCircle(Paper, radius * .34f, center)
            }
            drawLine(BauhausInk, Offset.Zero, Offset(w, 0f), 2.dp.toPx())
        }
    }
}

@Composable
internal fun BauhausRoadmapTask(
    phase: Int,
    title: String,
    onComplete: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(6.dp)
    val ink = bauhausInk()
    Row(
        modifier = modifier.fillMaxWidth().clip(shape).background(bauhausPaper())
            .border(1.dp, ink, shape).padding(8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier.size(32.dp).clip(RoundedCornerShape(3.dp)).background(BauhausOchre),
            contentAlignment = Alignment.Center
        ) {
            // Decoration mirrors the striped hero panel. Phase is written in full beside it.
            Canvas(Modifier.size(18.dp)) {
                for (i in 1..4) {
                    val x = size.width * i / 5f
                    drawLine(BauhausInk, Offset(x, 0f), Offset(x, size.height), 1.5.dp.toPx())
                }
            }
        }
        Column(Modifier.weight(1f)) {
            Text(
                "UP NEXT / PHASE $phase",
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = ink
            )
            Text(title, style = MaterialTheme.typography.bodyMedium, color = ink)
        }
        IconButton(onClick = onComplete, modifier = Modifier.size(48.dp)) {
            Box(
                Modifier.size(30.dp).clip(RoundedCornerShape(4.dp)).background(BauhausTeal),
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Check, contentDescription = "Mark completed", tint = BauhausInk)
            }
        }
    }
}
