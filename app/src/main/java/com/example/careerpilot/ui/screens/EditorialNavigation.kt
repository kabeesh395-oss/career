package com.example.careerpilot.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import kotlin.math.abs
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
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
internal fun EditorialBrandTitle(compact: Boolean = false) {
    val markSize by animateDpAsState(if (compact) 28.dp else 36.dp, tween(160), label = "brandSize")
    val titleSize by animateFloatAsState(if (compact) 17f else 20f, tween(160), label = "brandTitleSize")
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
        Box(
            Modifier.size(markSize).clip(RoundedCornerShape(12.dp))
                .background(Color(0xFF1647DB)).testTag("editorial_brand_mark"),
            contentAlignment = Alignment.Center
        ) {
            Icon(painterResource(R.drawable.ic_editorial_growth), contentDescription = null,
                tint = Color.White, modifier = Modifier.size(markSize * .67f))
        }
        Text(
            "Career Hub", style = MaterialTheme.typography.titleLarge,
            fontFamily = FontFamily.SansSerif, fontSize = titleSize.sp, letterSpacing = (-.4).sp,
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


// All entries are real existing app routes. No remote data or search provider is required.
internal data class CareerTool(val route: String, val title: String, val aliases: String = "")
internal val careerTools = listOf(
    CareerTool("dashboard", "Home", "dashboard readiness"),
    CareerTool("resume", "Resume", "cv audit resume"),
    CareerTool("interview", "Interviews", "practice mock questions"),
    CareerTool("hub", "More", "all tools"),
    CareerTool("audit", "Audit Center", "evidence skills"),
    CareerTool("career", "Skill Matrix", "assessment skills"),
    CareerTool("roadmap", "Roadmap", "career plan"),
    CareerTool("projects", "Projects", "portfolio evidence"),
    CareerTool("learning", "Learning", "courses study"),
    CareerTool("integrations", "Integrations", "sync cloud"),
    CareerTool("profile", "Profile", "account settings sign in"),
    CareerTool("applications", "Applications", "job tracker"),
    CareerTool("sandbox", "Code Sandbox", "coding"),
    CareerTool("sprints", "Skill Sprints", "practice"),
    CareerTool("peers", "Peer Mocks", "interview practice"),
    CareerTool("negotiator", "Salary Negotiator", "offer"),
    CareerTool("opportunities", "Opportunities & Credentials", "certificates jobs"),
    CareerTool("export", "Export Center", "download backup"),
    CareerTool("market", "Market Intel", "jobs salary")
)

internal fun careerToolSearch(query: String): List<CareerTool> {
    val terms = query.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    return careerTools.filter { tool ->
        terms.all { term -> "${tool.title} ${tool.aliases}".contains(term, ignoreCase = true) }
    }
}

internal fun careerAdjacentTab(route: String, direction: Int): String? {
    if (direction != -1 && direction != 1) return null
    val index = destinations.indexOfFirst { it.route == route }
    if (index < 0) return null
    return destinations.getOrNull(index + direction)?.route
}

internal fun careerTabShortcuts(route: String): List<CareerTool> {
    val routes = when (route) {
        "dashboard" -> listOf("career", "roadmap", "applications")
        "resume" -> listOf("audit", "projects", "export")
        "interview" -> listOf("peers", "sprints", "negotiator")
        else -> listOf("applications", "opportunities", "profile", "integrations")
    }
    return routes.mapNotNull { routeId -> careerTools.find { it.route == routeId } }
}

/** The dock uses horizontal gesture slop only inside its own tab strip.
 * Content lists/editors and Android's system edge-back gesture remain untouched. */
@OptIn(ExperimentalFoundationApi::class)
@Composable
internal fun EditorialNavigationBar(
    selectedRoute: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    compact: Boolean = false,
    onSearch: () -> Unit = {},
    onShortcut: (String) -> Unit = onSelect
) {
    val accent = editorialAccent()
    val base = editorialPaper()
    val neutral = editorialSecondary()
    val dock = accent.copy(alpha = .045f).compositeOver(base)
    val shape = RoundedCornerShape(27.dp)
    val latestSelect by rememberUpdatedState(onSelect)
    val latestRoute by rememberUpdatedState(selectedRoute)
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    val threshold = with(LocalDensity.current) { 40.dp.toPx() }
    val iconSize by animateDpAsState(if (compact) 20.dp else 23.dp, tween(160), label = "dockIconSize")
    val iconHeight by animateDpAsState(if (compact) 23.dp else 28.dp, tween(160), label = "dockIconHeight")
    val gap by animateDpAsState(if (compact) 1.dp else 3.dp, tween(160), label = "dockGap")
    var shortcutAnchor by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(selectedRoute) { shortcutAnchor = null }

    Column(
        modifier.fillMaxWidth().windowInsetsPadding(WindowInsets.navigationBars)
            // Preserve the Android edge-back hit region; dock swipes start beyond it.
            .windowInsetsPadding(WindowInsets.systemGestures.only(WindowInsetsSides.Horizontal))
            .padding(horizontal = 10.dp, vertical = 6.dp)
    ) {
        Surface(
            modifier = Modifier.fillMaxWidth().testTag("editorial_dock"),
            shape = shape,
            color = dock,
            border = BorderStroke(1.dp, editorialDivider().copy(alpha = .75f)),
            shadowElevation = 5.dp
        ) {
            BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 3.dp, vertical = 3.dp)) {
                // At narrow sizes/large font scale keep every control at least 48dp wide.
                val split = maxWidth < 292.dp || LocalDensity.current.fontScale > 1.4f
                val tabStrip: @Composable () -> Unit = {
                    Row(
                        Modifier.fillMaxWidth().selectableGroup().testTag("editorial_tab_strip")
                            .pointerInput(threshold, rtl) {
                                var displacement = 0f
                                detectHorizontalDragGestures(
                                    onDragStart = { displacement = 0f },
                                    onDragCancel = { displacement = 0f },
                                    onDragEnd = {
                                        if (abs(displacement) >= threshold) {
                                            val direction = (if (displacement < 0) 1 else -1) * (if (rtl) -1 else 1)
                                            careerAdjacentTab(latestRoute, direction)?.let(latestSelect)
                                        }
                                        displacement = 0f
                                    }
                                ) { change, amount ->
                                    change.consume()
                                    displacement += amount
                                }
                            },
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
                            val scale by animateFloatAsState(if (selected) 1.08f else 1f, tween(180), label = "dockIconScale")
                            Box(Modifier.weight(1f)) {
                                Column(
                                    Modifier.fillMaxWidth().heightIn(min = if (compact) 48.dp else 54.dp)
                                        .clip(RoundedCornerShape(21.dp)).testTag("nav_${destination.route}")
                                        .combinedClickable(
                                            role = Role.Tab,
                                            onLongClickLabel = "Open ${destination.title} shortcuts",
                                            onClick = { latestSelect(destination.route) },
                                            onLongClick = { shortcutAnchor = destination.route }
                                        )
                                        .semantics { this.selected = selected }
                                        .padding(vertical = 3.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(gap, Alignment.CenterVertically)
                                ) {
                                    Box(
                                        Modifier.width(42.dp).height(iconHeight)
                                            .clip(RoundedCornerShape(14.dp)).background(indicator),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            painterResource(if (selected) destination.selectedIcon else destination.icon),
                                            contentDescription = null,
                                            tint = iconColor, modifier = Modifier.size(iconSize).graphicsLayer {
                                                scaleX = scale
                                                scaleY = scale
                                            }
                                        )
                                    }
                                    Text(
                                        destination.title, color = iconColor, style = MaterialTheme.typography.labelMedium,
                                        fontSize = 11.sp, lineHeight = 13.sp, letterSpacing = .05.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis
                                    )
                                }
                                CareerShortcutMenu(shortcutAnchor == destination.route,
                                    careerTabShortcuts(destination.route), { shortcutAnchor = null }, onShortcut)
                            }
                        }
                    }
                }
                val extraActions: @Composable () -> Unit = {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
                        IconButton(onClick = onSearch, modifier = Modifier.testTag("nav_search").size(48.dp)) {
                            Icon(Icons.Default.Search, contentDescription = "Search career tools", tint = accent)
                        }
                        Box {
                            IconButton(onClick = { shortcutAnchor = "quick" }, modifier = Modifier.testTag("nav_shortcuts").size(48.dp)) {
                                Icon(Icons.Default.ExpandLess, contentDescription = "Expand quick actions", tint = accent)
                            }
                            CareerShortcutMenu(shortcutAnchor == "quick", careerTabShortcuts(selectedRoute),
                                { shortcutAnchor = null }, onShortcut)
                        }
                    }
                }
                if (split) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        tabStrip()
                        extraActions()
                    }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.weight(1f)) { tabStrip() }
                        extraActions()
                    }
                }
            }
        }
    }
}

@Composable
private fun CareerShortcutMenu(
    expanded: Boolean,
    tools: List<CareerTool>,
    onDismiss: () -> Unit,
    onNavigate: (String) -> Unit
) {
    DropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        Text("Quick actions", modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
            color = MaterialTheme.colorScheme.onSurfaceVariant, style = MaterialTheme.typography.labelMedium)
        tools.forEach { tool ->
            DropdownMenuItem(
                text = { Text(tool.title) },
                onClick = { onDismiss(); onNavigate(tool.route) },
                modifier = Modifier.testTag("shortcut_${tool.route}")
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CareerToolSearchSheet(onDismiss: () -> Unit, onNavigate: (String) -> Unit) {
    var query by remember { mutableStateOf("") }
    val results = careerToolSearch(query)
    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = editorialPaper()
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 20.dp).imePadding(),
            verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Find a career tool", style = MaterialTheme.typography.titleLarge, color = editorialInk())
            OutlinedTextField(
                value = query, onValueChange = { query = it }, singleLine = true,
                modifier = Modifier.fillMaxWidth().testTag("career_tool_query"),
                label = { Text("Search tools") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) }
            )
            if (results.isEmpty()) {
                Text("No matching tools", color = editorialSecondary(),
                    modifier = Modifier.padding(vertical = 16.dp))
            } else {
                LazyColumn(Modifier.heightIn(max = 360.dp).testTag("career_search_results")) {
                    items(results, key = { it.route }) { tool ->
                        TextButton(
                            onClick = { onDismiss(); onNavigate(tool.route) },
                            modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
                                .testTag("search_${tool.route}"),
                            contentPadding = PaddingValues(horizontal = 8.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                Text(tool.title, modifier = Modifier.weight(1f), color = editorialInk())
                                Icon(Icons.Default.ArrowForward, contentDescription = null, tint = editorialAccent())
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CareerDrawerContent(selectedRoute: String, onClose: () -> Unit, onNavigate: (String) -> Unit) {
    ModalDrawerSheet(drawerContainerColor = editorialPaper()) {
        Column(Modifier.fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp)
            .testTag("career_side_drawer")) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Career Hub", modifier = Modifier.weight(1f), style = MaterialTheme.typography.titleLarge,
                    color = editorialInk(), fontWeight = FontWeight.SemiBold)
                IconButton(onClick = onClose, modifier = Modifier.testTag("career_close_drawer")) {
                    Icon(Icons.Default.Close, contentDescription = "Close navigation drawer", tint = editorialInk())
                }
            }
            Text("Your workspace", modifier = Modifier.padding(vertical = 16.dp),
                color = editorialSecondary(), style = MaterialTheme.typography.labelLarge)
            careerTools.forEach { tool ->
                NavigationDrawerItem(
                    label = { Text(tool.title) },
                    selected = selectedRoute == tool.route,
                    onClick = { onNavigate(tool.route) },
                    modifier = Modifier.testTag("drawer_${tool.route}"),
                    colors = NavigationDrawerItemDefaults.colors(
                        selectedContainerColor = editorialAccent().copy(alpha = .15f),
                        selectedTextColor = editorialAccent(),
                        unselectedTextColor = editorialInk()
                    )
                )
            }
        }
    }
}
