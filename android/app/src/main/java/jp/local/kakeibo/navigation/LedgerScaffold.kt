package jp.local.kakeibo.navigation

import android.app.Activity
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ListAlt
import androidx.compose.material.icons.automirrored.outlined.ShowChart
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CalendarMonth
import androidx.compose.material.icons.outlined.Delete
import androidx.compose.material.icons.outlined.EventRepeat
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.PieChart
import androidx.compose.material.icons.outlined.Savings
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import java.time.YearMonth
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

internal enum class LedgerPage(val label: String) {
    CALENDAR("カレンダー"),
    SUMMARY("サマリー"),
    REPORT("レポート"),
    TRASH("ゴミ箱"),
    GRAPH("グラフ"),
    CATEGORY_ANALYSIS("カテゴリ分析");

    val withBackButton: Boolean
        get() = this == SUMMARY || this == REPORT || this == CATEGORY_ANALYSIS
}

internal class HouseholdActions(
    val openFixedCosts: () -> Unit,
    val openBudgets: () -> Unit,
    val openCategories: () -> Unit,
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun LedgerScaffold(
    title: String,
    page: LedgerPage,
    onNavigate: (LedgerPage) -> Unit,
    month: YearMonth,
    onMonthChange: (YearMonth) -> Unit,
    onAdd: () -> Unit,
    scrolling: Boolean,
    backPage: LedgerPage = LedgerPage.CALENDAR,
    reminder: @Composable () -> Unit = {},
    household: HouseholdActions? = null,
    content: @Composable (Modifier) -> Unit,
) {
    val sync: LedgerSyncViewModel = viewModel()
    val syncing by sync.syncing.collectAsState()
    val snackbar = remember { SnackbarHostState() }
    LaunchedEffect(sync) {
        sync.messages.collectLatest { snackbar.showSnackbar(it, duration = SnackbarDuration.Long) }
    }

    val drawer = rememberDrawerState(DrawerValue.Closed)
    val scope = rememberCoroutineScope()
    val colors = MaterialTheme.colorScheme
    val summary = page.withBackButton
    val currentBackPage = if (page == LedgerPage.CATEGORY_ANALYSIS) LedgerPage.REPORT else backPage

    fun closeAndRun(action: () -> Unit) {
        scope.launch {
            drawer.close()
            action()
        }
    }

    val drawerVisible = drawer.isOpen || drawer.targetValue == DrawerValue.Open
    BackHandler(enabled = drawerVisible || page != LedgerPage.CALENDAR) {
        if (drawerVisible) scope.launch { drawer.close() } else onNavigate(currentBackPage)
    }

    ModalNavigationDrawer(
        drawerState = drawer,
        gesturesEnabled = drawer.isOpen,
        drawerContent = {
            ModalDrawerSheet(drawerContainerColor = colors.surface) {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(
                        title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 28.dp, vertical = 24.dp),
                    )
                    DrawerItem(LedgerPage.CALENDAR.label, Icons.Outlined.CalendarMonth, page == LedgerPage.CALENDAR) {
                        closeAndRun { onNavigate(LedgerPage.CALENDAR) }
                    }
                    DrawerItem(LedgerPage.SUMMARY.label, Icons.AutoMirrored.Outlined.ListAlt, page == LedgerPage.SUMMARY) {
                        closeAndRun { onNavigate(LedgerPage.SUMMARY) }
                    }
                    DrawerItem(LedgerPage.REPORT.label, Icons.Outlined.PieChart, page == LedgerPage.REPORT) {
                        closeAndRun { onNavigate(LedgerPage.REPORT) }
                    }
                    if (household != null) {
                        DrawerItem("予算管理", Icons.Outlined.Savings) { closeAndRun(household.openBudgets) }
                        DrawerItem("固定費", Icons.Outlined.EventRepeat) { closeAndRun(household.openFixedCosts) }
                        DrawerItem(LedgerPage.GRAPH.label, Icons.AutoMirrored.Outlined.ShowChart, page == LedgerPage.GRAPH) {
                            closeAndRun { onNavigate(LedgerPage.GRAPH) }
                        }
                        DrawerItem("カテゴリ", Icons.Outlined.Settings) { closeAndRun(household.openCategories) }
                    }
                    DrawerItem(LedgerPage.TRASH.label, Icons.Outlined.Delete, page == LedgerPage.TRASH) {
                        closeAndRun { onNavigate(LedgerPage.TRASH) }
                    }
                }
            }
        },
    ) {
        Scaffold(
            containerColor = colors.background,
            topBar = {
                Column {
                    TopAppBar(
                        title = {
                            if (page == LedgerPage.CALENDAR) {
                                MonthSelector(month, onMonthChange)
                            } else {
                                Text(page.label, fontWeight = FontWeight.Bold)
                            }
                        },
                        navigationIcon = {
                            if (summary) {
                                IconButton(onClick = { onNavigate(currentBackPage) }) {
                                    Icon(Icons.AutoMirrored.Outlined.ArrowBack, "${currentBackPage.label}に戻る")
                                }
                            } else {
                                IconButton(onClick = { scope.launch { drawer.open() } }) {
                                    Icon(Icons.Outlined.Menu, "メニューを開く")
                                }
                            }
                        },
                        actions = {
                            if (page == LedgerPage.CALENDAR) {
                                IconButton(enabled = !syncing, onClick = sync::syncAll) {
                                    if (syncing) {
                                        CircularProgressIndicator(
                                            modifier = Modifier.size(24.dp).semantics { contentDescription = "同期中" },
                                            strokeWidth = 2.dp,
                                        )
                                    } else {
                                        Icon(Icons.Outlined.Sync, "同期")
                                    }
                                }
                            } else if (page == LedgerPage.REPORT && household != null) {
                                TextButton(
                                    onClick = { onNavigate(LedgerPage.CATEGORY_ANALYSIS) },
                                    colors = ButtonDefaults.textButtonColors(contentColor = colors.onPrimary),
                                ) { Text("カテゴリ分析") }
                            }
                        },
                        colors = TopAppBarDefaults.topAppBarColors(
                            containerColor = if (summary) colors.primary else colors.surface,
                            titleContentColor = if (summary) colors.onPrimary else colors.onSurface,
                            navigationIconContentColor = if (summary) colors.onPrimary else colors.onSurface,
                        ),
                    )
                    HorizontalDivider(color = colors.outlineVariant)
                }
            },
            floatingActionButton = {
                if (page == LedgerPage.CALENDAR) {
                    ExtendedFloatingActionButton(
                        onClick = onAdd,
                        icon = { Icon(Icons.Outlined.Add, if (scrolling) "収支を追加" else null) },
                        text = { Text("収支を追加") },
                        expanded = !scrolling,
                        containerColor = colors.primary,
                        contentColor = colors.onPrimary,
                    )
                }
            },
            snackbarHost = {
                if (page == LedgerPage.CALENDAR && snackbar.currentSnackbarData == null) reminder()
                SnackbarHost(snackbar)
            },
        ) { padding -> content(Modifier.padding(padding)) }
    }
}

@Composable
private fun DrawerItem(label: String, icon: ImageVector, selected: Boolean = false, onClick: () -> Unit) {
    NavigationDrawerItem(
        label = { Text(label) },
        selected = selected,
        icon = { Icon(icon, null) },
        onClick = onClick,
    )
}

@Composable
internal fun LedgerStatusBar(page: LedgerPage, fullscreen: Boolean) {
    val view = LocalView.current
    val darkBackground = fullscreen || page.withBackButton
    DisposableEffect(view, darkBackground) {
        val window = (view.context as? Activity)?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        val previous = controller?.isAppearanceLightStatusBars ?: true
        controller?.isAppearanceLightStatusBars = !darkBackground
        onDispose { controller?.isAppearanceLightStatusBars = previous }
    }
}
