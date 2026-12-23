package com.example.careerpilot.ui.screens

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal const val BAUHAUS_DASHBOARD_HEADING_TAG = "career_hub_dashboard_heading"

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

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun BauhausDashboardHero(
    name: String,
    role: String?,
    modifier: Modifier = Modifier,
    animate: Boolean = true
) {
    val outline = bauhausInk()
    val shape = RoundedCornerShape(8.dp)
    BoxWithConstraints(modifier.fillMaxWidth().clip(shape).background(bauhausPaper()).border(1.5.dp, outline, shape)) {
        val compact = maxWidth < 380.dp
        Column(verticalArrangement = Arrangement.spacedBy(if (compact) 12.dp else 18.dp)) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 18.dp),
                verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                Column(Modifier.weight(1f)) {
                    Text(
                        "CAREER HUB  /  YOUR NEXT MOVE",
                        // Keep CI screenshot and recorder checks independent of copy changes.
                        modifier = Modifier.semantics { testTagsAsResourceId = true }
                            .testTag(BAUHAUS_DASHBOARD_HEADING_TAG),
                        style = MaterialTheme.typography.labelSmall,
                        fontWeight = FontWeight.Bold,
                        letterSpacing = 1.2.sp,
                        color = outline
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(name, style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Black,
                        color = outline, maxLines = 2, overflow = TextOverflow.Ellipsis)
                    role?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = outline, maxLines = 1, overflow = TextOverflow.Ellipsis) }
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Box(Modifier.size(if (compact) 48.dp else 58.dp).clip(CircleShape).background(BauhausOchre),
                        contentAlignment = Alignment.Center) {
                        Text("01", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Black, color = BauhausInk)
                    }
                    Text("YOUR PATH", style = MaterialTheme.typography.labelSmall, color = outline, letterSpacing = .8.sp)
                }
            }
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(BauhausOchre))
                BauhausInkSweep(animate, Modifier.weight(1f).height(5.dp))
                Box(Modifier.weight(1f).height(5.dp).clip(CircleShape).background(BauhausVermilion))
            }
            Text("Build evidence. Find your next step.", modifier = Modifier.padding(start = 18.dp, end = 18.dp, bottom = 14.dp),
                style = MaterialTheme.typography.bodySmall, color = outline)
        }
    }
}

@Composable
private fun BauhausInkSweep(animate: Boolean, modifier: Modifier) {
    val sweep = if (animate) {
        val progress = remember { Animatable(0f) }
        LaunchedEffect(progress) {
            progress.animateTo(1f, tween(durationMillis = 1400, easing = LinearEasing))
        }
        progress
    } else null

    Canvas(modifier.clip(CircleShape).background(BauhausTeal)) {
        // Read only in draw. The text, touch targets and layout don't move with the ink.
        // Both endpoints are clear so Android's zero-duration setting keeps the same design.
        val progress = sweep?.value ?: 1f
        if (progress > 0f && progress < 1f) {
            val width = 18.dp.toPx().coerceAtMost(size.width / 3f)
            val x = (size.width + width * 4f) * progress - width * 2f
            drawRect(BauhausInk.copy(alpha = .5f), Offset(x, 0f), Size(width, size.height))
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
