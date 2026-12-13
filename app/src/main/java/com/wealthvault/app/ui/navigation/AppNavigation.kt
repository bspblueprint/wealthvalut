package com.wealthvault.app.ui.navigation

import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AccountBalance
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Flag
import androidx.compose.material.icons.filled.SwapVert
import androidx.compose.material.icons.automirrored.filled.ShowChart
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.PieChart
import androidx.compose.material3.Icon
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DrawerValue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalDrawerSheet
import androidx.compose.material3.ModalNavigationDrawer
import androidx.compose.material3.rememberDrawerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.wealthvault.app.ui.dashboard.DashboardScreen
import com.wealthvault.app.ui.editor.EditorKind
import com.wealthvault.app.ui.editor.EditorScreen
import com.wealthvault.app.ui.goals.GoalsScreen
import com.wealthvault.app.ui.kite.KiteScreen
import com.wealthvault.app.ui.insurance.InsuranceScreen
import com.wealthvault.app.ui.liabilities.LiabilitiesScreen
import com.wealthvault.app.ui.liabilities.LiabilityDetailScreen
import com.wealthvault.app.ui.liabilities.LoanScheduleScreen
import com.wealthvault.app.ui.portfolio.AddAssetScreen
import com.wealthvault.app.ui.portfolio.AssetDetailScreen
import com.wealthvault.app.ui.portfolio.PortfolioScreen
import com.wealthvault.app.ui.settings.SettingsScreen

object Routes {
    const val HOME = "home"
    const val PORTFOLIO = "portfolio?cls={cls}&tab={tab}"
    const val LOANS = "loans"
    const val GOALS = "goals"
    const val SETTINGS = "settings?page={page}"
    fun settings(page: String? = null) = if (page == null) "settings" else "settings?page=$page"
    const val TAX = "tax"
    const val INSURANCE = "insurance"
    const val ADD_ASSET = "add-asset"
    const val ASSET = "asset/{id}"
    const val LOAN = "loan/{id}"
    const val LOAN_SCHEDULE = "loan/{id}/schedule"
    const val LOAN_PREPAY = "loan/{id}/prepay"
    const val GOAL = "goal/{id}"
    const val GOLD = "gold"
    const val EDITOR = "editor/{kind}/{type}/{id}"
    const val KITE = "kite"
    const val MONEY = "money"
    const val MORE = "more"
    const val FOREIGN = "foreign"

    fun portfolio(cls: String? = null, tab: Int? = null) =
        "portfolio" + listOfNotNull(cls?.let { "cls=$it" }, tab?.let { "tab=$it" }).joinToString("&").let { if (it.isEmpty()) "" else "?$it" }
    const val WEALTH_INSIGHTS = 2
    fun asset(id: Long) = "asset/$id"
    fun loan(id: Long) = "loan/$id"
    fun loanSchedule(id: Long) = "loan/$id/schedule"
    fun loanPrepay(id: Long) = "loan/$id/prepay"
    fun goal(id: Long) = "goal/$id"
    fun editor(kind: EditorKind, type: String, id: Long = 0) = "editor/${kind.name}/$type/$id"
}

private data class Tab(val route: String, val label: String, val icon: ImageVector, val navigateTo: String = route)

private val tabs = listOf(
    Tab(Routes.HOME, "Home", Icons.Filled.Home),
    Tab(Routes.PORTFOLIO, "Wealth", Icons.AutoMirrored.Filled.TrendingUp, navigateTo = Routes.portfolio()),
    // Goals in the centre
    Tab(Routes.GOALS, "Goals", Icons.Filled.Flag),
    Tab(Routes.MONEY, "Money", Icons.Filled.SwapVert),
    // was "More": now opens Settings straight away (Insurance and Foreign investments moved to the Wealth tab)
    Tab(Routes.MORE, "Settings", Icons.Filled.Settings),
)

@OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)
@Composable
fun AppNavigation(nav: NavHostController = rememberNavController()) {
    val entry by nav.currentBackStackEntryAsState()
    val current = entry?.destination?.route
    val showBar = tabs.any { it.route == current }
    fun goTab(route: String) {
        if (route == Routes.HOME) {
            // Home is the start destination and always at the bottom of the stack: go straight back to it.
            // (Navigating to it with restoreState could bring back the tab you were on, e.g. Wealth.)
            if (!nav.popBackStack(Routes.HOME, inclusive = false)) {
                nav.navigate(Routes.HOME) { popUpTo(0) { inclusive = true }; launchSingleTop = true }
            }
            return
        }
        nav.navigate(route) {
            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }
    /** Bills now live inside Money (Transactions · Bills · Insights). */
    fun goMoney(t: com.wealthvault.app.ui.money.MoneyNav.Target) {
        com.wealthvault.app.ui.money.MoneyNav.open(t)
        goTab(Routes.MONEY)
    }
    // from a widget (bill tapped): straight to Money › Bills
    val widgetTarget by com.wealthvault.app.ui.money.MoneyNav.fromWidget.collectAsState()
    androidx.compose.runtime.LaunchedEffect(widgetTarget) {
        widgetTarget?.let { com.wealthvault.app.ui.money.MoneyNav.fromWidget.value = null; goMoney(it) }
    }
    // while typing, the tab bar steps aside so the text box has the room above the keyboard
    val typing = WindowInsets.isImeVisible
    // Settings › App updates: a quiet check for a newer build when the app opens (only with a saved token)
    val updates = androidx.hilt.navigation.compose.hiltViewModel<com.wealthvault.app.ui.settings.UpdateViewModel>()
    val updateUi by updates.ui.collectAsState()
    androidx.compose.runtime.LaunchedEffect(Unit) { updates.checkOnOpen() }
    Scaffold(
        contentWindowInsets = WindowInsets(0, 0, 0, 0),
        bottomBar = {
            if (showBar && !typing) NavigationBar {
                tabs.forEach { tab ->
                    NavigationBarItem(
                        selected = current == tab.route,
                        onClick = { goTab(tab.navigateTo) },
                        icon = {
                            if (tab.route == Routes.MORE && updateUi.available) {
                                // a newer build is waiting on GitHub
                                androidx.compose.material3.BadgedBox(badge = { androidx.compose.material3.Badge() }) {
                                    Icon(tab.icon, contentDescription = tab.label + ", update ready")
                                }
                            } else {
                                Icon(tab.icon, contentDescription = tab.label)
                            }
                        },
                        label = { Text(tab.label) },
                    )
                }
            }
        },
    ) { padding ->
        NavHost(
            navController = nav,
            startDestination = Routes.HOME,
            modifier = Modifier.padding(bottom = padding.calculateBottomPadding()),
            enterTransition = { fadeIn() },
            exitTransition = { fadeOut() },
        ) {
            composable(Routes.HOME) {
                DashboardScreen(
                    onOpenClass = { nav.navigate(Routes.portfolio(it.name)) },
                    onOpenAsset = { nav.navigate(Routes.asset(it)) },
                    onOpenLoans = { nav.navigate(Routes.LOANS) },
                    onOpenInsurance = { nav.navigate(Routes.INSURANCE) },
                    onOpenGoals = { goTab(Routes.GOALS) },
                    onAddAsset = { nav.navigate(Routes.ADD_ASSET) },
                    onOpenExpenses = { goMoney(com.wealthvault.app.ui.money.MoneyNav.Target.BILLS) },
                    onOpenMoney = { goMoney(com.wealthvault.app.ui.money.MoneyNav.Target.TRANSACTIONS) },
                    onReview = { goMoney(com.wealthvault.app.ui.money.MoneyNav.Target.REVIEW) },
                    onOpenSettings = { page -> nav.navigate(Routes.settings(page)) },
                    onOpenGold = { nav.navigate(Routes.GOLD) },
                    onOpenHealth = {
                        nav.navigate(Routes.portfolio(tab = Routes.WEALTH_INSIGHTS)) {
                            popUpTo(nav.graph.findStartDestination().id) { saveState = true }
                            launchSingleTop = true
                        }
                    },
                )
            }
            composable(Routes.MONEY) {
                com.wealthvault.app.ui.money.MoneyHost(
                    onAddBill = { category -> nav.navigate(Routes.editor(EditorKind.EXPENSE, category.name)) },
                    onEditBill = { id -> nav.navigate(Routes.editor(EditorKind.EXPENSE, "_", id)) },
                )
            }
            composable(Routes.MORE) {
                SettingsScreen(onBack = {}, asTab = true, onOpenKite = { nav.navigate(Routes.KITE) })
            }
            composable(Routes.GOLD) {
                com.wealthvault.app.ui.gold.GoldRatesScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.TAX) {
                com.wealthvault.app.ui.tax.TaxScreen(onBack = { nav.popBackStack() }, onOpenLoans = { nav.navigate(Routes.LOANS) })
            }
            composable(Routes.FOREIGN) {
                com.wealthvault.app.ui.foreign.ForeignScreen(onBack = { nav.popBackStack() }, onOpenAsset = { nav.navigate(Routes.asset(it)) })
            }
            composable(
                Routes.PORTFOLIO,
                arguments = listOf(
                    navArgument("cls") { type = NavType.StringType; nullable = true; defaultValue = null },
                    navArgument("tab") { type = NavType.StringType; nullable = true; defaultValue = null },
                ),
            ) { e ->
                com.wealthvault.app.ui.portfolio.WealthScreen(
                    initialClass = e.arguments?.getString("cls"),
                    initialTab = e.arguments?.getString("tab")?.toIntOrNull(),
                    onOpenAsset = { nav.navigate(Routes.asset(it)) },
                    onAdd = { nav.navigate(Routes.ADD_ASSET) },
                    onOpenLoan = { nav.navigate(Routes.loan(it)) },
                    onOpenLoans = { nav.navigate(Routes.LOANS) },
                    onOpenKite = { nav.navigate(Routes.KITE) },
                    onOpenInsurance = { nav.navigate(Routes.INSURANCE) },
                    onOpenGoals = { goTab(Routes.GOALS) },
                    onOpenSettings = { nav.navigate(Routes.settings()) },
                    onOpenForeign = { nav.navigate(Routes.FOREIGN) },
                    onOpenTax = { nav.navigate(Routes.TAX) },
                )
            }
            composable(Routes.ADD_ASSET) {
                AddAssetScreen(
                    onBack = { nav.popBackStack() },
                    onPick = { type -> nav.navigate(Routes.editor(EditorKind.ASSET, type.name)) { popUpTo(Routes.ADD_ASSET) { inclusive = true } } },
                )
            }
            composable(Routes.ASSET, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                AssetDetailScreen(
                    onBack = { nav.popBackStack() },
                    onEdit = { type, id -> nav.navigate(Routes.editor(EditorKind.ASSET, type, id)) },
                )
            }
            composable(Routes.LOANS) {
                LiabilitiesScreen(
                    onBack = { nav.popBackStack() },
                    onOpen = { nav.navigate(Routes.loan(it)) },
                    onAdd = { type -> nav.navigate(Routes.editor(EditorKind.LIABILITY, type.name)) },
                )
            }
            composable(Routes.LOAN, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                LiabilityDetailScreen(
                    onBack = { nav.popBackStack() },
                    onEdit = { type, id -> nav.navigate(Routes.editor(EditorKind.LIABILITY, type, id)) },
                    onOpenSchedule = { id -> nav.navigate(Routes.loanSchedule(id)) },
                    onOpenPrepay = { id -> nav.navigate(Routes.loanPrepay(id)) },
                )
            }
            composable(Routes.LOAN_PREPAY, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                com.wealthvault.app.ui.liabilities.LoanPrepayScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.LOAN_SCHEDULE, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                LoanScheduleScreen(onBack = { nav.popBackStack() })
            }
            composable(Routes.GOALS) {
                GoalsScreen(
                    onEdit = { id -> nav.navigate(Routes.editor(EditorKind.GOAL, "_", id)) },
                    onOpen = { id -> nav.navigate(Routes.goal(id)) },
                    onBack = null,
                )
            }
            composable(Routes.GOAL, arguments = listOf(navArgument("id") { type = NavType.LongType })) {
                com.wealthvault.app.ui.goals.GoalDetailScreen(
                    onBack = { nav.popBackStack() },
                    onEdit = { id -> nav.navigate(Routes.editor(EditorKind.GOAL, "_", id)) },
                )
            }
            composable(Routes.INSURANCE) {
                InsuranceScreen(
                    onBack = { nav.popBackStack() },
                    onEdit = { type, id -> nav.navigate(Routes.editor(EditorKind.INSURANCE, type, id)) },
                )
            }
            composable(
                Routes.SETTINGS,
                arguments = listOf(navArgument("page") { type = NavType.StringType; nullable = true; defaultValue = null }),
            ) { e ->
                SettingsScreen(onBack = { nav.popBackStack() }, initialPage = e.arguments?.getString("page"), onOpenKite = { nav.navigate(Routes.KITE) })
            }
            composable(Routes.KITE) {
                KiteScreen(onBack = { nav.popBackStack() }, onOpenSettings = { nav.navigate(Routes.settings("KITE")) })
            }
            composable(
                Routes.EDITOR,
                arguments = listOf(
                    navArgument("kind") { type = NavType.StringType },
                    navArgument("type") { type = NavType.StringType },
                    navArgument("id") { type = NavType.LongType },
                ),
            ) {
                EditorScreen(onDone = { nav.popBackStack() })
            }
        }
    }
}
