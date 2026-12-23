package app.tikr.ui

import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.Badge
import kotlinx.coroutines.withContext
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.Dispatchers
import androidx.lifecycle.repeatOnLifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.Lifecycle
import android.Manifest
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.DisposableEffect
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.List
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Timer
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.ui.platform.testTag
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.stringResource
import androidx.annotation.StringRes
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeOut
import androidx.compose.animation.fadeIn
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.EnterTransition
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import app.tikr.nextcloud.CalendarConnector
import app.tikr.TikrApp
import app.tikr.R

// Wie die Standard-Scrims von enableEdgeToEdge
private val LightScrim = android.graphics.Color.argb(0xe6, 0xFF, 0xFF, 0xFF)
private val DarkScrim = android.graphics.Color.argb(0x80, 0x1b, 0x1b, 0x1b)

val LocalSnackbar = compositionLocalOf { SnackbarHostState() }

class MainActivity : ComponentActivity() {
    override fun attachBaseContext(newBase: android.content.Context) {
        super.attachBaseContext(app.tikr.i18n.Lang.wrap(newBase))
    }

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) (application as TikrApp).container.refreshNotification()
        }

    private val openRequests = kotlinx.coroutines.flow.MutableSharedFlow<String>(replay = 1, extraBufferCapacity = 1)

    private fun handleOpen(intent: android.content.Intent?) {
        val target = intent?.getStringExtra(app.tikr.health.ProblemNotifier.EXTRA_OPEN) ?: return
        intent.removeExtra(app.tikr.health.ProblemNotifier.EXTRA_OPEN)
        openRequests.tryEmit(target)
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        handleOpen(intent)
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (savedInstanceState == null) handleOpen(intent)
        enableEdgeToEdge()
        if (Build.VERSION.SDK_INT >= 33) notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        val container = (application as TikrApp).container
        // Kalender für Terminvorschläge bei jedem Öffnen der App abrufen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.STARTED) { container.onAppOpened() }
        }
        // „Timer aus TMetric übernehmen“: solange die App sichtbar ist, jede Minute nachfragen.
        lifecycleScope.launch {
            repeatOnLifecycle(Lifecycle.State.RESUMED) {
                withContext(Dispatchers.Default) {
                    while (true) {
                        runCatching { container.tmetricPull.runOnce() }
                            .onFailure { android.util.Log.w("tikr", "TMetric-Abfrage fehlgeschlagen", it) }
                        delay(60_000)
                    }
                }
            }
        }
        setContent {
            CompositionLocalProvider(LocalContainer provides container) {
                TikrTheme {
                    // Statusleiste passend zum gewählten Design (nicht nur zum System) einfärben.
                    val dark = LocalDarkTheme.current
                    DisposableEffect(dark) {
                        enableEdgeToEdge(
                            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
                            navigationBarStyle = SystemBarStyle.auto(LightScrim, DarkScrim) { dark },
                        )
                        onDispose {}
                    }
                    AppRoot(openRequests)
                    val whatsNew by container.whatsNew.collectAsStateWithLifecycle()
                    if (whatsNew) WhatsNewDialog(app.tikr.BuildConfig.VERSION_NAME) { container.whatsNew.value = false }
                }
            }
        }
    }
}

private data class Tab(val route: String, @StringRes val label: Int, val icon: ImageVector)

private val tabs = listOf(
    Tab("timer", R.string.nav_today, Icons.Default.Timer),
    Tab("entries", R.string.nav_entries, Icons.AutoMirrored.Filled.List),
    Tab("reports", R.string.nav_reports, Icons.Default.BarChart),
    Tab("manage", R.string.nav_projects, Icons.Default.Folder),
    Tab("settings", R.string.nav_settings, Icons.Default.Settings),
)

@Composable
private fun AppRoot(openRequests: kotlinx.coroutines.flow.Flow<String> = kotlinx.coroutines.flow.emptyFlow()) {
    val nav = rememberNavController()
    val container = LocalContainer.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val problems by remember { app.tikr.health.Problems.observe(context, container) }.collectAsStateWithLifecycle(emptyList())
    val problemCount = problems.size
    // Tipp auf die Benachrichtigung „Probleme mit Verbindungen“ öffnet die Optionen.
    LaunchedEffect(nav) {
        openRequests.collect { target ->
            if (target == app.tikr.health.ProblemNotifier.OPEN_SETTINGS) {
                nav.navigate("settings") {
                    popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                    launchSingleTop = true
                }
            }
        }
    }
    val snackbar = remember { SnackbarHostState() }
    val backStack by nav.currentBackStackEntryAsState()
    val route = backStack?.destination?.route
    val showBar = tabs.any { it.route == route }
    val wide = isWideLayout()
    val openTab: (Tab) -> Unit = { tab ->
        nav.navigate(tab.route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    val tabIcon: @Composable (Tab) -> Unit = { tab ->
        if (tab.route == "settings" && problemCount > 0) {
            BadgedBox(badge = { Badge { Text(problemCount.toString()) } }) { Icon(tab.icon, null) }
        } else {
            Icon(tab.icon, null)
        }
    }
    // Navigation immer auf dem Main-Thread, auch wenn ein Aufrufer nach einer Datenbankoperation woanders weiterläuft.
    val back: () -> Unit = remember(nav) {
        {
            if (Looper.myLooper() == Looper.getMainLooper()) {
                nav.popBackStack()
            } else {
                Handler(Looper.getMainLooper()).post { nav.popBackStack() }
            }
        }
    }

    CompositionLocalProvider(LocalSnackbar provides snackbar) {
        Scaffold(
            snackbarHost = { SnackbarHost(snackbar) },
            // Die einzelnen Bildschirme haben eigene Scaffolds und kümmern sich selbst um die Ränder.
            contentWindowInsets = WindowInsets(0, 0, 0, 0),
            bottomBar = {
                if (showBar && !wide) {
                    NavigationBar {
                        tabs.forEach { tab ->
                            NavigationBarItem(
                                modifier = Modifier.testTag("nav_${tab.route}"),
                                selected = route == tab.route,
                                onClick = { openTab(tab) },
                                icon = { tabIcon(tab) },
                                label = { CappedFontScale(LargeFontScale) { FitText(stringResource(tab.label)) } },
                            )
                        }
                    }
                }
            },
        ) { padding ->
            val reduceMotion = LocalReduceMotion.current
            Row(Modifier.padding(padding).consumeWindowInsets(padding)) {
            // Querformat: Navigation an der Seite, damit oben und unten Platz für den Inhalt bleibt.
            if (showBar && wide) {
                NavigationRail(Modifier.fillMaxHeight()) {
                    Spacer(Modifier.weight(1f))
                    tabs.forEach { tab ->
                        NavigationRailItem(
                            modifier = Modifier.testTag("nav_${tab.route}"),
                            selected = route == tab.route,
                            onClick = { openTab(tab) },
                            icon = { tabIcon(tab) },
                            label = { CappedFontScale(LargeFontScale) { FitText(stringResource(tab.label)) } },
                        )
                    }
                    Spacer(Modifier.weight(1f))
                }
            }
            CenteredContent(Modifier.weight(1f)) {
            NavHost(
                nav, startDestination = "timer", modifier = Modifier.fillMaxSize(),
                enterTransition = { if (reduceMotion) EnterTransition.None else fadeIn(tween(700)) },
                exitTransition = { if (reduceMotion) ExitTransition.None else fadeOut(tween(700)) },
            ) {
                composable("timer") {
                    TimerScreen(onEdit = { nav.navigate("entry/$it") }, onOpenSuggestions = { nav.navigate("suggestions") })
                }
                composable("entries") { EntriesScreen(onEdit = { nav.navigate("entry/$it") }) }
                composable("reports") { ReportsScreen() }
                composable("manage") { ManageScreen() }
                composable("settings") {
                    SettingsScreen(
                        onOpenSection = { nav.navigate("settings/${it.route}") },
                        onOpenNextcloud = { nav.navigate("nextcloud") },
                        onEditConnector = { nav.navigate(connectorRoute(it)) },
                    )
                }
                composable("settings/{section}") { entry ->
                    val section = SettingsSection.of(entry.arguments?.getString("section")) ?: SettingsSection.INFO
                    SettingsSectionScreen(
                        section = section,
                        onBack = back,
                        onEditConnector = { nav.navigate(connectorRoute(it)) },
                        onOpenNextcloud = { nav.navigate("nextcloud") },
                        onOpenSection = { nav.navigate("settings/${it.route}") },
                    )
                }
                composable("nextcloud") {
                    NextcloudScreen(
                        onBack = back,
                        onOpenSuggestions = { nav.navigate("suggestions") },
                        onOpenRules = { nav.navigate("rules") },
                        onOpenCalendars = { nav.navigate("settings/${SettingsSection.CALENDARS.route}") },
                    )
                }
                composable("suggestions") {
                    SuggestionsScreen(
                        onBack = back,
                        onOpenRules = { nav.navigate("rules") },
                        onOpenSettings = { nav.navigate("settings/${SettingsSection.CALENDARS.route}") },
                    )
                }
                composable("rules") { AssignmentRulesScreen(onBack = back) }
                composable("entry/{id}") { entry ->
                    EntryEditScreen(
                        entryId = entry.arguments?.getString("id")?.takeIf { it != "new" },
                        onDone = back,
                    )
                }
                composable("connector/{id}") { entry ->
                    ConnectorRoute(
                        id = entry.arguments?.getString("id").orEmpty(), raw = false, onDone = back,
                        onEditAsWebhook = { nav.navigate("webhook/$it") },
                    )
                }
                composable("webhook/{id}") { entry ->
                    ConnectorRoute(id = entry.arguments?.getString("id").orEmpty(), raw = true, onDone = back, onEditAsWebhook = {})
                }
                composable("caldav/{id}") { entry ->
                    CalDavAccountScreen(accountId = entry.arguments?.getString("id")?.takeIf { it != "new" }, onDone = back)
                }
                composable("server/new") {
                    ServerEditScreen(serverId = null, onDone = back, onEditAsWebhook = {})
                }
            }
            }
            }
        }
    }
}

/** Ziel für „Verbindung bearbeiten“: Nextcloud und neue Server haben eigene Bildschirme. */
private fun connectorRoute(id: String) = when (id) {
    CalendarConnector.ID -> "nextcloud"
    SERVER_NEW -> "server/new"
    ROUTE_SUGGESTIONS, ROUTE_RULES -> id
    else -> if (id.startsWith("caldav/")) id else "connector/$id"
}
