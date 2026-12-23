package com.example.careerpilot.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.compositeOver
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.BorderStroke
import com.example.R

@Composable
internal fun EditorialBrandTitle() {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(
            Modifier.size(36.dp).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1647DB)).testTag("editorial_brand_mark"),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(R.drawable.ic_editorial_growth), contentDescription = null,
                tint = Color.White, modifier = Modifier.size(24.dp))
        }
        Text(
            "Career Hub", style = MaterialTheme.typography.titleLarge,
            fontFamily = FontFamily.SansSerif, fontSize = 20.sp, letterSpacing = (-.4).sp,
            fontWeight = FontWeight.SemiBold, color = editorialInk(),
            maxLines = 1, overflow = TextOverflow.Ellipsis
        )
    }
}

private data class EditorialDestination(val route: String, val title: String, val icon: Int, val selectedIcon: Int)
private val destinations = listOf(
    EditorialDestination("dashboard", "Home", R.drawable.ic_editorial_nav_home, R.drawable.ic_editorial_nav_home_selected),
    EditorialDestination("resume", "Resume", R.drawable.ic_editorial_nav_resume, R.drawable.ic_editorial_nav_resume_selected),
    EditorialDestination("interview", "Interviews", R.drawable.ic_editorial_nav_interviews, R.drawable.ic_editorial_nav_interviews_selected),
    EditorialDestination("hub", "More", R.drawable.ic_editorial_nav_more, R.drawable.ic_editorial_nav_more_selected)
)

@Composable
internal fun EditorialNavigationBar(
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = editorialAccent()
    val base = editorialPaper()
    val neutral = editorialSecondary()
    // A softly tinted opaque composite avoids GPU blur and stays legible above all routes.
    val dock = accent.copy(alpha = .045f).compositeOver(base)
    val shape = RoundedCornerShape(27.dp)
    Column(
        modifier.fillMaxWidth().background(base)
            .windowInsetsPadding(WindowInsets.navigationBars)
            .padding(horizontal = 12.dp, vertical = 6.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = shape,
            color = dock,
            border = BorderStroke(1.dp, editorialDivider().copy(alpha = .75f)),
            tonalElevation = 0.dp
        ) {
            Row(
                Modifier.fillMaxWidth().selectableGroup().padding(horizontal = 3.dp, vertical = 3.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                destinations.forEach { destination ->
                    val selected = selectedRoute == destination.route
                    val iconColor by animateColorAsState(
                        targetValue = if (selected) accent else neutral,
                        animationSpec = tween(180), label = "dockIconColor"
                    )
                    val indicator by animateColorAsState(
                        targetValue = if (selected) accent.copy(alpha = .15f) else Color.Transparent,
                        animationSpec = tween(180), label = "dockIndicatorColor"
                    )
                    Column(
                        Modifier.weight(1f).heightIn(min = 54.dp).clip(RoundedCornerShape(21.dp))
                            .testTag("nav_${destination.route}")
                            .selectable(selected = selected, role = Role.Tab, onClick = { onSelect(destination.route) })
                            .padding(horizontal = 3.dp, vertical = 3.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(3.dp, Alignment.CenterVertically)
                    ) {
                        Box(
                            Modifier.width(46.dp).height(28.dp)
                                .clip(RoundedCornerShape(14.dp)).background(indicator),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(
                                painterResource(if (selected) destination.selectedIcon else destination.icon),
                                contentDescription = null, // The text below is the single accessible label.
                                tint = iconColor, modifier = Modifier.size(23.dp)
                            )
                        }
                        Text(
                            destination.title, color = iconColor, style = MaterialTheme.typography.labelMedium,
                            fontSize = 11.sp, lineHeight = 14.sp, letterSpacing = .05.sp,
                            fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                            textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
    }
}
