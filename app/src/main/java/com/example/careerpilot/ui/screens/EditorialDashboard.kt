package com.example.careerpilot.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R

@Composable
private fun editorialDark() = MaterialTheme.colorScheme.background.luminance() < .5f

@Composable
internal fun editorialPaper() = if (editorialDark()) Color(0xFF141B2A) else Color(0xFFF7F6EF)

@Composable
internal fun editorialInk() = if (editorialDark()) Color(0xFFF5F3EB) else Color(0xFF111C35)

@Composable
internal fun editorialSecondary() = if (editorialDark()) Color(0xFFC0CDDF) else Color(0xFF46536A)

@Composable
internal fun editorialAccent() = if (editorialDark()) Color(0xFFAAC3FF) else Color(0xFF1647DB)

private val EditorialButton = Color(0xFF1647DB)
private val EditorialLime = Color(0xFFB8C731)

@Composable
internal fun editorialDivider() = if (editorialDark()) Color(0xFF46536A) else Color(0xFFD3D6DC)

@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun EditorialDashboardIntro(
    name: String?,
    role: String?,
    hasReadinessScore: Boolean,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier,
    animateCompass: Boolean = true
) {
    val ink = editorialInk()
    val secondary = editorialSecondary()
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
            Text(
                "Your next move.",
                modifier = Modifier.semantics { testTagsAsResourceId = true }.testTag(BAUHAUS_DASHBOARD_HEADING_TAG),
                fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                fontSize = 32.sp, lineHeight = 36.sp, color = ink
            )
            Text(
                if (name.isNullOrBlank()) "Build evidence for your career." else "$name, build evidence for your career.",
                style = MaterialTheme.typography.bodyMedium, color = secondary
            )
            role?.takeIf { it.isNotBlank() }?.let {
                Text("Target: $it", style = MaterialTheme.typography.bodySmall, color = secondary)
            }
            Spacer(Modifier.height(3.dp))
            Box(Modifier.width(48.dp).height(4.dp).clip(CircleShape).background(EditorialLime))
        }
        if (!hasReadinessScore) {
            BoxWithConstraints(Modifier.fillMaxWidth()) {
                val illustrationFits = maxWidth >= 300.dp && LocalDensity.current.fontScale <= 1.25f
                val illustrationSide = (maxWidth * .40f).coerceAtMost(136.dp)
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text("Find your starting point", fontFamily = FontFamily.Serif,
                            fontWeight = FontWeight.Bold, fontSize = 23.sp, lineHeight = 27.sp, color = ink)
                        Button(
                            onClick = { onNavigate("career") },
                            modifier = Modifier.heightIn(min = 48.dp).testTag("editorial_assessment_action"),
                            shape = RoundedCornerShape(12.dp),
                            contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = EditorialButton, contentColor = Color.White)
                        ) {
                            Text("Run assessment", fontWeight = FontWeight.SemiBold)
                        }
                    }
                    if (illustrationFits) {
                        EditorialCompass(Modifier.size(illustrationSide), animate = animateCompass)
                    }
                }
            }
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text("Not evaluated yet", fontFamily = FontFamily.Serif, fontWeight = FontWeight.Bold,
                    fontSize = 22.sp, lineHeight = 26.sp, color = ink)
                Text(
                    "Take an assessment to understand your readiness and get a personalized next step.",
                    style = MaterialTheme.typography.bodyMedium, color = secondary
                )
                Spacer(Modifier.height(5.dp))
                EditorialReadinessSteps(onNavigate)
            }
            Column {
                HorizontalDivider(color = editorialDivider())
                EditorialActionRow("Audit resume", "Check for resume and skill gaps.", R.drawable.ic_editorial_resume_scan,
                    modifier = Modifier.testTag("editorial_resume_action"), onClick = { onNavigate("resume") })
                HorizontalDivider(color = editorialDivider())
                EditorialActionRow("Practice interview", "Build confidence with realistic questions.", R.drawable.ic_editorial_interview_wave,
                    modifier = Modifier.testTag("editorial_interview_action"), onClick = { onNavigate("interview") })
            }
        }
    }
}

@Composable
private fun EditorialCompass(modifier: Modifier, animate: Boolean) {
    // One short decorative settle, never an infinite animation, and no accessibility/layout changes.
    // Compose Animatable honors MotionDurationScale (including the Android zero-animation setting).
    val rotation = remember { Animatable(0f) }
    LaunchedEffect(animate) {
        if (animate) {
            rotation.animateTo(-6f, animationSpec = tween(240, easing = FastOutSlowInEasing))
            rotation.animateTo(0f, animationSpec = tween(360, easing = FastOutSlowInEasing))
        } else {
            rotation.snapTo(0f)
        }
    }
    Image(
        painter = painterResource(R.drawable.ic_editorial_compass),
        contentDescription = null,
        modifier = modifier.testTag("editorial_compass").graphicsLayer { rotationZ = rotation.value }
    )
}

private data class EditorialStep(val label: String, val route: String, val icon: Int)

@Composable
private fun EditorialReadinessSteps(onNavigate: (String) -> Unit) {
    val divider = editorialDivider()
    val accent = editorialAccent()
    val secondary = editorialSecondary()
    val steps = listOf(
        EditorialStep("Assessment", "career", R.drawable.ic_editorial_assessment),
        EditorialStep("Evidence", "audit", R.drawable.ic_editorial_evidence),
        EditorialStep("Plan", "roadmap", R.drawable.ic_editorial_plan)
    )
    Box(Modifier.fillMaxWidth()) {
        Canvas(Modifier.fillMaxWidth().height(44.dp)) {
            drawLine(divider,
                androidx.compose.ui.geometry.Offset(size.width / 6f, size.height / 2f),
                androidx.compose.ui.geometry.Offset(size.width * 5f / 6f, size.height / 2f),
                strokeWidth = 1.dp.toPx())
        }
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
            steps.forEachIndexed { index, step ->
                val interaction = remember { MutableInteractionSource() }
                val pressed by interaction.collectIsPressedAsState()
                val hovered by interaction.collectIsHoveredAsState()
                val emphasized = index == 0
                val tint = if (emphasized || hovered || pressed) accent else secondary
                val tileColor by animateColorAsState(
                    targetValue = tint.copy(alpha = if (pressed) .23f else if (hovered) .17f else if (emphasized) .13f else .07f)
                        .compositeOver(editorialPaper()),
                    animationSpec = tween(140), label = "stepTint"
                )
                Column(
                    Modifier.weight(1f).heightIn(min = 62.dp)
                        .clip(RoundedCornerShape(13.dp)).testTag("editorial_step_${step.route}")
                        .hoverable(interaction)
                        .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button) {
                            onNavigate(step.route)
                        },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Box(
                        Modifier.size(44.dp).clip(RoundedCornerShape(13.dp))
                            .background(tileColor)
                            .border(1.dp, tint.copy(alpha = if (emphasized) .32f else .14f), RoundedCornerShape(13.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(painterResource(step.icon), contentDescription = null,
                            tint = tint, modifier = Modifier.size(27.dp))
                    }
                    Text(step.label, modifier = Modifier.padding(horizontal = 2.dp), textAlign = TextAlign.Center,
                        fontWeight = if (emphasized) FontWeight.SemiBold else FontWeight.Normal,
                        color = if (emphasized) accent else secondary, style = MaterialTheme.typography.labelMedium,
                        letterSpacing = .1.sp)
                }
            }
        }
    }
}

@Composable
internal fun EditorialActionRow(
    title: String,
    subtitle: String,
    icon: Int,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val hovered by interaction.collectIsHoveredAsState()
    val accent = editorialAccent()
    val tint by animateColorAsState(
        targetValue = accent.copy(alpha = if (pressed) .23f else if (hovered) .17f else .09f)
            .compositeOver(editorialPaper()),
        animationSpec = tween(140), label = "actionTint"
    )
    Row(modifier.fillMaxWidth().heightIn(min = 60.dp)
        .clip(RoundedCornerShape(10.dp))
        .hoverable(interaction)
        .clickable(interactionSource = interaction, indication = LocalIndication.current, role = Role.Button, onClick = onClick)
        .padding(vertical = 9.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint),
            contentAlignment = Alignment.Center) {
            Icon(painterResource(icon), contentDescription = null, tint = accent, modifier = Modifier.size(27.dp))
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = editorialInk())
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = editorialSecondary())
        }
        Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null,
            tint = editorialSecondary(), modifier = Modifier.size(18.dp))
    }
}
