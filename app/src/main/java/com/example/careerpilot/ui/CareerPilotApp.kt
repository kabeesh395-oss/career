package com.example.careerpilot.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import kotlinx.coroutines.launch
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowCompat
import android.app.Activity
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTagsAsResourceId
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.careerpilot.ui.animation.MotionGlassAuroraBackdrop
import com.example.careerpilot.ui.components.*
import com.example.careerpilot.ui.screens.*
import com.example.careerpilot.ui.theme.*
import com.example.careerpilot.ui.viewmodel.CareerViewModel

sealed class Screen(val route: String, val title: String, val icon: ImageVector) {
    object Dashboard : Screen("dashboard", "Home", Icons.Default.Dashboard)
    object Audit : Screen("audit", "Audit", Icons.Default.Shield)
    object Resume : Screen("resume", "Resume", Icons.Default.Description)
    object Interview : Screen("interview", "Interviews", Icons.Default.RecordVoiceOver)
    object Market : Screen("market", "Market", Icons.Default.TravelExplore)
    object Hub : Screen("hub", "More", Icons.Default.GridView)
    object Career : Screen("career", "Skills", Icons.Default.Assessment)
    object Roadmap : Screen("roadmap", "Roadmap", Icons.Default.Timeline)
    object Projects : Screen("projects", "Projects", Icons.Default.Code)
    object Learning : Screen("learning", "Learning", Icons.Default.MenuBook)
    object Integrations : Screen("integrations", "Sync", Icons.Default.Sync)
    object Profile : Screen("profile", "Profile", Icons.Default.Person)
    object Applications : Screen("applications", "Applications", Icons.Default.WorkOutline)
    object Sandbox : Screen("sandbox", "Sandbox", Icons.Default.Terminal)
    object Sprints : Screen("sprints", "Sprints", Icons.Default.EmojiEvents)
    object Peers : Screen("peers", "Peer Mocks", Icons.Default.People)
    object Negotiator : Screen("negotiator", "Negotiator", Icons.Default.MonetizationOn)
    object Opportunities : Screen("opportunities", "Opportunities", Icons.Default.Stars)
    object Export : Screen("export", "Export", Icons.Default.FileDownload)
}

val primaryNavItems = listOf(
    Screen.Dashboard,
    Screen.Resume,
    Screen.Interview,
    Screen.Hub
)

/** Routes that are primary (shown in bottom nav) - no back arrow needed. */
private val primaryRoutes = primaryNavItems.map { it.route }.toSet()

/** Routes that belong to the "More" section. */
private val hubChildRoutes = setOf(
    "career", "roadmap", "projects", "learning", "integrations",
    "profile", "hub", "applications", "sandbox", "sprints",
    "peers", "negotiator", "export", "market", "audit", "opportunities"
)

/** Get a readable title for any route. */
private fun screenTitleFor(route: String?): String = when (route) {
    "dashboard" -> "Home"
    "resume" -> "Resume"
    "interview" -> "Interviews"
    "hub" -> "More"
    "audit" -> "Audit Center"
    "career" -> "Skill Matrix"
    "roadmap" -> "Roadmap"
    "projects" -> "Projects"
    "learning" -> "Learning"
    "integrations" -> "Integrations"
    "profile" -> "Profile"
    "applications" -> "Applications"
    "sandbox" -> "Code Sandbox"
    "sprints" -> "Skill Sprints"
    "peers" -> "Peer Mocks"
    "negotiator" -> "Salary Negotiator"
    "opportunities" -> "Opportunities & Credentials"
    "export" -> "Export Center"
    "market" -> "Market Intel"
    else -> "CareerPilot"
}

@OptIn(ExperimentalMaterial3Api::class, ExperimentalComposeUiApi::class)
@Composable
fun CareerPilotApp(
    viewModel: CareerViewModel = viewModel()
) {
    var showSplashScreen by remember { mutableStateOf(true) }

    val navController = rememberNavController()
    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = navBackStackEntry?.destination?.route ?: Screen.Dashboard.route

    val snackbarHostState = remember { SnackbarHostState() }
    val userMessage by viewModel.userMessage.collectAsState()

    LaunchedEffect(userMessage) {
        userMessage?.let { msg ->
            snackbarHostState.showSnackbar(msg)
            viewModel.clearMessage()
        }
    }

    val drawerState = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    var showToolSearch by rememberSaveable { mutableStateOf(false) }
    fun selectPrimary(route: String) {
        // Gesture/long-lived callbacks must consult the live controller, not the route
        // captured during the composition that created the callback.
        if (navController.currentDestination?.route == route) return
        if (route == Screen.Dashboard.route) {
            // Home is already the graph's root. Pop to it instead of restoring the
            // most recently saved non-home stack onto the root destination.
            if (!navController.popBackStack(Screen.Dashboard.route, inclusive = false, saveState = true)) {
                navController.navigate(route) { launchSingleTop = true }
            }
            return
        }
        navController.navigate(route) {
            popUpTo(Screen.Dashboard.route) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    fun openTool(route: String) {
        if (primaryRoutes.contains(route)) selectPrimary(route)
        else if (navController.currentDestination?.route != route) navController.navigate(route) { launchSingleTop = true }
    }
    // Only respond to genuine vertical movement consumed by the child scrollable.
    // A route change resets the chrome; search/drawer have separate scroll state.
    val compact = remember(currentRoute) { mutableStateOf(false) }
    val threshold = with(LocalDensity.current) { 24.dp.toPx() }
    val chromeConnection = remember(currentRoute, threshold) {
        val accumulator = CareerChromeScroll(threshold)
        object : NestedScrollConnection {
            override fun onPostScroll(consumed: Offset, available: Offset, source: NestedScrollSource): Offset {
                compact.value = accumulator.update(consumed.y)
                return Offset.Zero
            }
        }
    }
    val compactTitleSize by animateFloatAsState(if (compact.value) 18f else 22f, tween(160), label = "screenTitleSize")

    val isDashboard = currentRoute == Screen.Dashboard.route
    val isSubScreen = !primaryRoutes.contains(currentRoute)
    val authUser by viewModel.authUserState.collectAsState()
    val authLoading by viewModel.isAnalyzing.collectAsState()
    var localProfileOpen by rememberSaveable { mutableStateOf(false) }
    val isLoginPage = currentRoute == Screen.Profile.route && !authUser.isAuthenticated && !localProfileOpen
    LaunchedEffect(currentRoute, authUser.isAuthenticated) {
        if (currentRoute != Screen.Profile.route || authUser.isAuthenticated) localProfileOpen = false
    }
    // The sign-in image is always dark; keep system glyphs readable and restore the app theme on exit.
    val darkTheme = isSystemInDarkTheme()
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            (view.context as? Activity)?.window?.let { window ->
                val barColor = if (isLoginPage) Color.Transparent else if (darkTheme) DarkBgBase else LightBgBase
                window.statusBarColor = barColor.toArgb()
                window.navigationBarColor = barColor.toArgb()
                val controller = WindowCompat.getInsetsController(window, view)
                controller.isAppearanceLightStatusBars = !darkTheme && !isLoginPage
                controller.isAppearanceLightNavigationBars = !darkTheme && !isLoginPage
            }
        }
    }

    if (showSplashScreen) {
        CareerHubSplashScreen(
            onSplashFinished = { showSplashScreen = false }
        )
    } else {
        MotionGlassAuroraBackdrop {
            ModalNavigationDrawer(
                drawerState = drawerState,
                // Open explicitly from the menu button: reserve edges for system Back.
                gesturesEnabled = false,
                drawerContent = {
                    CareerDrawerContent(currentRoute, onClose = { scope.launch { drawerState.close() } }) { route ->
                        scope.launch { drawerState.close(); openTool(route) }
                    }
                }
            ) {
            Scaffold(
                containerColor = Color.Transparent,
                contentWindowInsets = if (isLoginPage) WindowInsets(0, 0, 0, 0) else ScaffoldDefaults.contentWindowInsets,
                topBar = {
                    if (!isLoginPage) {
                        val topDividerColor = BorderSubtle
                        TopAppBar(
                            title = {
                                if (isDashboard) {
                                    EditorialBrandTitle(compact.value)
                                } else {
                                    Text(
                                        text = screenTitleFor(currentRoute),
                                        style = MaterialTheme.typography.titleLarge,
                                        fontSize = compactTitleSize.sp,
                                        maxLines = 1,
                                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                                        fontWeight = FontWeight.Bold,
                                        color = TextPrimary
                                    )
                                }
                            },
                            navigationIcon = {
                                if (isSubScreen) {
                                    IconButton(
                                        onClick = { navController.popBackStack() }
                                    ) {
                                        Icon(
                                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                                            contentDescription = "Back",
                                            tint = TextPrimary
                                        )
                                    }
                                } else {
                                    IconButton(onClick = { scope.launch { drawerState.open() } },
                                        modifier = Modifier.testTag("career_drawer_button")) {
                                        Icon(Icons.Default.Menu, contentDescription = "Open navigation drawer", tint = TextPrimary)
                                    }
                                }
                            },
                            colors = TopAppBarDefaults.topAppBarColors(
                                containerColor = if (isDashboard) editorialPaper() else BgSurface,
                                titleContentColor = if (isDashboard) editorialInk() else TextPrimary
                            ),
                            modifier = Modifier.drawBehind {
                                drawLine(
                                    color = topDividerColor,
                                    start = Offset(0f, size.height),
                                    end = Offset(size.width, size.height),
                                    strokeWidth = 1.dp.toPx()
                                )
                            },
                            actions = {
                                if (isDashboard) {
                                    IconButton(
                                        onClick = { viewModel.triggerCloudSync() },
                                        modifier = Modifier.testTag("topbar_sync_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.CloudSync,
                                            contentDescription = "Cloud Sync",
                                            tint = SuccessGreen,
                                            modifier = Modifier.size(Dimens.IconLg)
                                        )
                                    }
                                    IconButton(
                                        onClick = {
                                            navController.navigate(Screen.Profile.route) {
                                                launchSingleTop = true
                                            }
                                        },
                                        modifier = Modifier.semantics { testTagsAsResourceId = true }
                                            .testTag("topbar_profile_btn")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AccountCircle,
                                            contentDescription = "Profile",
                                            tint = TextSecondary,
                                            modifier = Modifier.size(Dimens.IconLg)
                                        )
                                    }
                                }
                            }
                        )
                    }
                },
                bottomBar = {
                    if (!isLoginPage) EditorialNavigationBar(
                        selectedRoute = if (hubChildRoutes.contains(currentRoute)) Screen.Hub.route else currentRoute,
                        onSelect = ::selectPrimary,
                        compact = compact.value,
                        onSearch = { showToolSearch = true },
                        onShortcut = ::openTool
                    )
                },
            snackbarHost = { SnackbarHost(snackbarHostState) }
        ) { innerPadding ->
            NavHost(
                navController = navController,
                startDestination = Screen.Dashboard.route,
                modifier = Modifier.padding(innerPadding).nestedScroll(chromeConnection),
                enterTransition = {
                    androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween(250)) +
                    androidx.compose.animation.slideInHorizontally(
                        animationSpec = androidx.compose.animation.core.tween(250),
                        initialOffsetX = { 40 }
                    )
                },
                exitTransition = {
                    androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(200))
                },
                popEnterTransition = {
                    androidx.compose.animation.fadeIn(animationSpec = androidx.compose.animation.core.tween(250)) +
                    androidx.compose.animation.slideInHorizontally(
                        animationSpec = androidx.compose.animation.core.tween(250),
                        initialOffsetX = { -40 }
                    )
                },
                popExitTransition = {
                    androidx.compose.animation.fadeOut(animationSpec = androidx.compose.animation.core.tween(200))
                }
            ) {
                composable(Screen.Dashboard.route) {
                    DashboardScreen(
                        viewModel = viewModel,
                        onNavigate = { route ->
                            navController.navigate(route) { launchSingleTop = true }
                        }
                    )
                }
                composable(Screen.Audit.route) {
                    AuditCenterScreen(
                        viewModel = viewModel,
                        onNavigate = { route ->
                            navController.navigate(route) { launchSingleTop = true }
                        }
                    )
                }
                composable(Screen.Resume.route) {
                    ResumeAuditScreen(viewModel = viewModel)
                }
                composable(Screen.Interview.route) {
                    InterviewScreen(viewModel = viewModel)
                }
                composable(Screen.Market.route) {
                    MarketIntelligenceScreen(
                        viewModel = viewModel,
                        onNavigate = { route ->
                            navController.navigate(route) { launchSingleTop = true }
                        }
                    )
                }
                composable(Screen.Hub.route) {
                    HubScreen(
                        onNavigate = { route ->
                            navController.navigate(route) { launchSingleTop = true }
                        }
                    )
                }
                composable(Screen.Career.route) {
                    CareerAnalysisScreen(viewModel = viewModel)
                }
                composable(Screen.Roadmap.route) {
                    RoadmapScreen(viewModel = viewModel)
                }
                composable(Screen.Projects.route) {
                    ProjectsScreen(viewModel = viewModel)
                }
                composable(Screen.Learning.route) {
                    LearningScreen(viewModel = viewModel)
                }
                composable(Screen.Integrations.route) {
                    IntegrationsScreen(viewModel = viewModel)
                }
                composable(Screen.Profile.route) {
                    if (!authUser.isAuthenticated && !localProfileOpen) {
                        CareerLoginScreen(
                            loading = authLoading,
                            onEmailSignIn = viewModel::signInWithEmail,
                            onEmailSignUp = viewModel::signUpWithEmail,
                            onGoogleSignIn = { viewModel.signInWithGoogle(presentationContext = view.context) },
                            onRequestReset = viewModel.authManager::requestPasswordReset,
                            onContinueLocal = { localProfileOpen = true },
                            onBack = { navController.popBackStack() }
                        )
                    } else {
                        ProfileScreen(viewModel = viewModel, onOpenAuth = { localProfileOpen = false })
                    }
                }
                composable(Screen.Applications.route) {
                    ApplicationTrackerScreen(viewModel = viewModel)
                }
                composable(Screen.Sandbox.route) {
                    CodingSandboxScreen(viewModel = viewModel)
                }
                composable(Screen.Sprints.route) {
                    SkillSprintsScreen(viewModel = viewModel)
                }
                composable(Screen.Peers.route) {
                    PeerMockScreen(viewModel = viewModel)
                }
                composable(Screen.Negotiator.route) {
                    SalaryNegotiatorScreen(viewModel = viewModel)
                }
                composable(Screen.Opportunities.route) {
                    OpportunitiesScreen(viewModel = viewModel)
                }
                composable(Screen.Export.route) {
                    ExportCenterScreen(viewModel = viewModel)
                }
            }
        }
            // Keep the system Back callback registered while a workspace destination
            // is visible. NavHost had returned to the launcher on the actual edge gesture
            // after a saved-tab restore; use the same live route pop as the toolbar.
            // Login has its own mode-specific BackHandler and remains untouched.
            BackHandler(enabled = drawerState.isOpen || (!isLoginPage && !isDashboard)) {
                when {
                    drawerState.isOpen -> scope.launch { drawerState.close() }
                    primaryRoutes.contains(navController.currentDestination?.route.orEmpty()) ->
                        selectPrimary(Screen.Dashboard.route)
                    !navController.popBackStack() -> selectPrimary(Screen.Dashboard.route)
                    else -> Unit
                }
            }
            if (showToolSearch && !isLoginPage) {
                CareerToolSearchSheet(onDismiss = { showToolSearch = false }, onNavigate = ::openTool)
            }
            }
    }
}
}
