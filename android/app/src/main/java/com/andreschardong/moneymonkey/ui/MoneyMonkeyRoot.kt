@file:OptIn(ExperimentalMaterial3Api::class)

package com.andreschardong.moneymonkey.ui

import android.util.Log
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.toRoute
import com.andreschardong.moneymonkey.AppContainer
import com.andreschardong.moneymonkey.R
import com.andreschardong.moneymonkey.auth.Session
import com.andreschardong.moneymonkey.data.ApiJson
import com.andreschardong.moneymonkey.data.Security
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.data.TransactionType
import com.andreschardong.moneymonkey.ui.account.AccountScreen
import com.andreschardong.moneymonkey.ui.account.AccountViewModel
import com.andreschardong.moneymonkey.ui.assets.AssetsScreen
import com.andreschardong.moneymonkey.ui.assets.AssetsViewModel
import com.andreschardong.moneymonkey.ui.holding.HoldingActions
import com.andreschardong.moneymonkey.ui.holding.HoldingScreen
import com.andreschardong.moneymonkey.ui.holding.HoldingViewModel
import com.andreschardong.moneymonkey.ui.market.MarketScreen
import com.andreschardong.moneymonkey.ui.market.MarketViewModel
import com.andreschardong.moneymonkey.ui.market.PriceFormScreen
import com.andreschardong.moneymonkey.ui.market.PriceFormViewModel
import com.andreschardong.moneymonkey.ui.market.priceFormTitle
import com.andreschardong.moneymonkey.ui.monthly.MonthlyScreen
import com.andreschardong.moneymonkey.ui.monthly.MonthlyViewModel
import com.andreschardong.moneymonkey.ui.overview.OverviewScreen
import com.andreschardong.moneymonkey.ui.overview.OverviewViewModel
import com.andreschardong.moneymonkey.ui.portfolio.CashScreen
import com.andreschardong.moneymonkey.ui.portfolio.CashViewModel
import com.andreschardong.moneymonkey.ui.portfolio.PortfolioActions
import com.andreschardong.moneymonkey.ui.portfolio.PortfolioEvent
import com.andreschardong.moneymonkey.ui.portfolio.PortfolioFormScreen
import com.andreschardong.moneymonkey.ui.portfolio.PortfolioFormViewModel
import com.andreschardong.moneymonkey.ui.portfolio.PortfolioScreen
import com.andreschardong.moneymonkey.ui.portfolio.PortfolioViewModel
import com.andreschardong.moneymonkey.ui.portfolio.PropertyScreen
import com.andreschardong.moneymonkey.ui.portfolio.PropertyViewModel
import com.andreschardong.moneymonkey.ui.portfolio.ShareScreen
import com.andreschardong.moneymonkey.ui.portfolio.ShareViewModel
import com.andreschardong.moneymonkey.ui.quotes.QuotesScreen
import com.andreschardong.moneymonkey.ui.quotes.QuotesViewModel
import com.andreschardong.moneymonkey.ui.signin.SignInScreen
import com.andreschardong.moneymonkey.ui.signin.SignInViewModel
import com.andreschardong.moneymonkey.ui.transaction.PickedSecurity
import com.andreschardong.moneymonkey.ui.transaction.TransactionFormScreen
import com.andreschardong.moneymonkey.ui.transaction.TransactionFormViewModel
import com.andreschardong.moneymonkey.ui.transaction.TransactionPreset
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import kotlinx.serialization.Serializable

// ---- the screens you can navigate to once signed in ----------------------------------------------------------

// The five at the bottom of the screen.
@Serializable
data object OverviewRoute

@Serializable
data object AssetsRoute

/** With a [symbol], the quote of a security opened from its holding or from the list of securities. */
@Serializable
data class QuotesRoute(val symbol: String? = null)

@Serializable
data object MarketRoute

@Serializable
data object AccountRoute

/** What the investments did in each month, opened from the overview. */
@Serializable
data object MonthlyRoute

/** One portfolio. [name] travels with the id so the title shows before the portfolio has loaded. */
@Serializable
data class PortfolioRoute(val id: String, val name: String)

/** One security in one portfolio. [canEdit] is off for a portfolio shared only to view. */
@Serializable
data class HoldingRoute(val portfolioId: String, val securityId: String, val symbol: String, val canEdit: Boolean)

/**
 * The transaction form. [transaction] is the one to change and [preset] the values a new one opens with, each as
 * JSON, since a route carries only simple values.
 */
@Serializable
data class TransactionFormRoute(
    val portfolioId: String,
    val baseCurrency: String,
    val transaction: String? = null,
    val preset: String? = null,
)

@Serializable
data class CashRoute(val portfolioId: String, val baseCurrency: String, val currency: String? = null)

/** A new portfolio, or the one to change. */
@Serializable
data class PortfolioFormRoute(val portfolioId: String? = null)

@Serializable
data class PropertyRoute(val portfolioId: String, val baseCurrency: String)

@Serializable
data class ShareRoute(val portfolioId: String, val name: String)

/** A new manually priced security, or a new price for [security] (as JSON). */
@Serializable
data class PriceRoute(val security: String? = null)

private class Tab(val route: Any, val label: String, val icon: Int, val isShown: (NavBackStackEntry) -> Boolean)

private val tabs = listOf(
    Tab(OverviewRoute, "Overview", R.drawable.ic_home) { it.destination.hasRoute<OverviewRoute>() },
    Tab(AssetsRoute, "Assets", R.drawable.ic_list) { it.destination.hasRoute<AssetsRoute>() },
    Tab(QuotesRoute(), "Quotes", R.drawable.ic_show_chart) { it.destination.hasRoute<QuotesRoute>() && it.toRoute<QuotesRoute>().symbol == null },
    Tab(MarketRoute, "Prices", R.drawable.ic_sync) { it.destination.hasRoute<MarketRoute>() },
    Tab(AccountRoute, "Account", R.drawable.ic_person) { it.destination.hasRoute<AccountRoute>() },
)

/** What the bar at the top says for the screen on show. */
private fun titleOf(entry: NavBackStackEntry?): String {
    val destination = entry?.destination ?: return "Money Monkey"
    return when {
        destination.hasRoute<AssetsRoute>() -> "All assets"
        destination.hasRoute<QuotesRoute>() -> "Quotes"
        destination.hasRoute<MarketRoute>() -> "Prices and rates"
        destination.hasRoute<AccountRoute>() -> "Account"
        destination.hasRoute<MonthlyRoute>() -> "Monthly performance"
        destination.hasRoute<PortfolioRoute>() -> entry.toRoute<PortfolioRoute>().name
        destination.hasRoute<HoldingRoute>() -> entry.toRoute<HoldingRoute>().symbol
        destination.hasRoute<TransactionFormRoute>() ->
            if (entry.toRoute<TransactionFormRoute>().transaction != null) "Edit transaction" else "Add transaction"
        destination.hasRoute<CashRoute>() -> "Cash balance"
        destination.hasRoute<PortfolioFormRoute>() ->
            if (entry.toRoute<PortfolioFormRoute>().portfolioId != null) "Edit portfolio" else "New portfolio"
        destination.hasRoute<PropertyRoute>() -> "Add property"
        destination.hasRoute<ShareRoute>() -> "Share ${entry.toRoute<ShareRoute>().name}"
        destination.hasRoute<PriceRoute>() -> priceFormTitle(entry.toRoute<PriceRoute>().security?.let(::securityOf))
        else -> "Money Monkey"
    }
}

private fun securityOf(json: String): Security = ApiJson.decodeFromString(Security.serializer(), json)

private fun priceRoute(security: Security?) = PriceRoute(security?.let { ApiJson.encodeToString(Security.serializer(), it) })

private fun transactionRoute(portfolioId: String, baseCurrency: String, transaction: Transaction? = null, preset: TransactionPreset? = null) =
    TransactionFormRoute(
        portfolioId,
        baseCurrency,
        transaction?.let { ApiJson.encodeToString(Transaction.serializer(), it) },
        preset?.let { ApiJson.encodeToString(TransactionPreset.serializer(), it) },
    )

/** Decides what to show: a check with the server at start, the sign-in screen, or the app itself. */
@Composable
fun MoneyMonkeyRoot(container: AppContainer, pendingLinkToken: StateFlow<String?>, onLinkTokenUsed: () -> Unit) {
    val session by container.auth.session.collectAsStateWithLifecycle()
    val signIn: SignInViewModel = viewModel { SignInViewModel(container.auth) }
    val signInState by signIn.state.collectAsStateWithLifecycle()
    val linkToken by pendingLinkToken.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var startError by remember { mutableStateOf<String?>(null) }

    fun checkSession() {
        scope.launch {
            startError = null
            try {
                container.auth.refresh()
            } catch (e: Exception) {
                Log.w("MoneyMonkey", "Checking the session failed", e)
                startError = "Money Monkey can't reach its server (${container.serverUrl.host}). Check the connection."
            }
        }
    }

    // At start, ask who is signed in, unless a sign-in link opened the app: that answers the question itself.
    LaunchedEffect(Unit) {
        if (pendingLinkToken.value == null) checkSession()
    }
    LaunchedEffect(linkToken) {
        val token = linkToken ?: return@LaunchedEffect
        onLinkTokenUsed()
        signIn.openLink(token) {
            if (container.auth.session.value == Session.Unknown) checkSession()
        }
    }

    when (val current = session) {
        Session.Unknown -> Surface(Modifier.fillMaxSize()) {
            val error = startError
            if (error == null) {
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }
            } else {
                Column(Modifier.safeDrawingPadding().padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(error)
                    Button(onClick = ::checkSession) { Text("Try again") }
                }
            }
        }

        Session.SignedOut -> SignInScreen(signIn)

        is Session.SignedIn -> SignedInApp(container, current)
    }

    signInState.switchPrompt?.let { prompt ->
        AlertDialog(
            onDismissRequest = signIn::cancelSwitch,
            title = { Text("Switch accounts?") },
            text = { Text(prompt) },
            confirmButton = { TextButton(onClick = signIn::confirmSwitch) { Text("Switch") } },
            dismissButton = { TextButton(onClick = signIn::cancelSwitch) { Text("Stay") } },
        )
    }
}

/** Moves to one of the five main screens, keeping what each of them had open. */
private fun NavHostController.openTab(route: Any) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@Composable
private fun SignedInApp(container: AppContainer, session: Session.SignedIn) {
    val navController = rememberNavController()
    val backStack by navController.currentBackStackEntryAsState()
    val currentTab = backStack?.let { entry -> tabs.firstOrNull { it.isShown(entry) } }
    val showGains = !session.hideGains
    val api = container.api

    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    fun say(message: String) {
        scope.launch { snackbar.showSnackbar(message) }
    }

    /** A form has saved: back to where it was opened from, saying what it did. */
    fun done(message: String) {
        say(message)
        navController.popBackStack()
    }

    fun open(route: Any) = navController.navigate(route) { launchSingleTop = true }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(titleOf(backStack), maxLines = 1, overflow = TextOverflow.Ellipsis) },
                navigationIcon = {
                    if (backStack != null && currentTab == null) {
                        IconButton(onClick = { navController.popBackStack() }) {
                            Icon(painterResource(R.drawable.ic_arrow_back), contentDescription = "Back")
                        }
                    }
                },
            )
        },
        bottomBar = {
            // Only the five main screens show the bar; a portfolio or a form has the back arrow instead.
            if (currentTab != null) {
                NavigationBar {
                    for (tab in tabs) {
                        NavigationBarItem(
                            selected = tab === currentTab,
                            onClick = { navController.openTab(tab.route) },
                            icon = { Icon(painterResource(tab.icon), contentDescription = null) },
                            label = { Text(tab.label, maxLines = 1) },
                        )
                    }
                }
            }
        },
        snackbarHost = { SnackbarHost(snackbar) },
    ) { padding ->
        NavHost(navController, startDestination = OverviewRoute, modifier = Modifier.padding(padding).consumeWindowInsets(padding)) {
            composable<OverviewRoute> {
                val overview: OverviewViewModel = viewModel { OverviewViewModel(api, container.displayCurrency, container.realEstate) }
                val state by overview.state.collectAsStateWithLifecycle()
                val choices by overview.choices.collectAsStateWithLifecycle()
                // Back from another app or another screen: numbers a few minutes old, or older than the last
                // change, are loaded again.
                LifecycleEventEffect(Lifecycle.Event.ON_START) { overview.onShown() }
                OverviewScreen(
                    state = state,
                    choices = choices,
                    showGains = showGains,
                    onReload = overview::load,
                    onCurrencyChange = overview::setCurrency,
                    onIncludeRealEstateChange = overview::setIncludeRealEstate,
                    onRangeChange = overview::setRange,
                    onOpen = { open(PortfolioRoute(it.id, it.name)) },
                    onCreatePortfolio = { open(PortfolioFormRoute()) },
                    onOpenMonthly = { open(MonthlyRoute) },
                )
            }

            composable<MonthlyRoute> {
                val monthly: MonthlyViewModel = viewModel { MonthlyViewModel(api, container.displayCurrency, container.realEstate) }
                val state by monthly.state.collectAsStateWithLifecycle()
                val choices by monthly.choices.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_START) { monthly.refreshIfStale() }
                MonthlyScreen(
                    state = state,
                    choices = choices,
                    showGains = showGains,
                    onReload = monthly::load,
                    onCurrencyChange = monthly::setCurrency,
                    onIncludeRealEstateChange = monthly::setIncludeRealEstate,
                )
            }

            composable<AssetsRoute> {
                val assets: AssetsViewModel = viewModel { AssetsViewModel(api, container.displayCurrency, container.realEstate) }
                val state by assets.state.collectAsStateWithLifecycle()
                val choices by assets.choices.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_START) { assets.onShown() }
                AssetsScreen(
                    state = state,
                    choices = choices,
                    showGains = showGains,
                    onReload = assets::load,
                    onCurrencyChange = assets::setCurrency,
                    onIncludeRealEstateChange = assets::setIncludeRealEstate,
                    onOpenPortfolio = { id, name -> open(PortfolioRoute(id, name)) },
                )
            }

            composable<QuotesRoute> { entry ->
                val route = entry.toRoute<QuotesRoute>()
                val quotes: QuotesViewModel = viewModel { QuotesViewModel(api, route.symbol) }
                QuotesScreen(quotes, showGains)
            }

            composable<MarketRoute> {
                val market: MarketViewModel = viewModel { MarketViewModel(api) }
                val state by market.state.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_START) { market.refreshIfStale() }
                LaunchedEffect(market) { market.messages.collect(::say) }
                MarketScreen(
                    state = state,
                    showGains = showGains,
                    onReload = market::load,
                    onRefresh = market::refresh,
                    onAddManual = { open(priceRoute(null)) },
                    onUpdatePrice = { open(priceRoute(it)) },
                    onOpenQuote = { open(QuotesRoute(it.symbol)) },
                )
            }

            composable<AccountRoute> {
                val account: AccountViewModel = viewModel { AccountViewModel(container.auth, api) }
                LaunchedEffect(account) { account.messages.collect(::say) }
                AccountScreen(session = session, viewModel = account)
            }

            composable<PortfolioRoute> { entry ->
                val route = entry.toRoute<PortfolioRoute>()
                val portfolio: PortfolioViewModel = viewModel { PortfolioViewModel(api, route.id) }
                val state by portfolio.state.collectAsStateWithLifecycle()
                val range by portfolio.range.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_START) { portfolio.refreshIfStale() }
                LaunchedEffect(portfolio) {
                    portfolio.events.collect { event ->
                        when (event) {
                            is PortfolioEvent.Message -> say(event.text)
                            PortfolioEvent.Deleted -> done("Portfolio deleted.")
                        }
                    }
                }
                // The buttons need the portfolio's currency, which is known once it has loaded; they only show then.
                val summary = (state as? LoadState.Loaded)?.value?.detail?.summary
                val base = summary?.baseCurrency ?: ""
                PortfolioScreen(
                    state = state,
                    range = range,
                    showGains = showGains,
                    onReload = portfolio::load,
                    onRangeChange = portfolio::setRange,
                    actions = PortfolioActions(
                        onAddTransaction = { preset -> open(transactionRoute(route.id, base, preset = preset)) },
                        onEditTransaction = { open(transactionRoute(route.id, base, transaction = it)) },
                        onDeleteTransaction = portfolio::deleteTransaction,
                        onCash = { currency -> open(CashRoute(route.id, base, currency)) },
                        onAddProperty = { open(PropertyRoute(route.id, base)) },
                        onShare = { open(ShareRoute(route.id, summary?.name ?: route.name)) },
                        onEditPortfolio = { open(PortfolioFormRoute(route.id)) },
                        onDeletePortfolio = portfolio::deletePortfolio,
                        onOpenHolding = { open(HoldingRoute(route.id, it.securityId, it.symbol, summary?.canEdit == true)) },
                        onDismissSuggestion = portfolio::dismiss,
                    ),
                )
            }

            composable<HoldingRoute> { entry ->
                val route = entry.toRoute<HoldingRoute>()
                val holding: HoldingViewModel = viewModel { HoldingViewModel(api, route.portfolioId, route.securityId) }
                val state by holding.state.collectAsStateWithLifecycle()
                val range by holding.range.collectAsStateWithLifecycle()
                LifecycleEventEffect(Lifecycle.Event.ON_START) { holding.refreshIfStale() }
                LaunchedEffect(holding) { holding.messages.collect(::say) }
                HoldingScreen(
                    state = state,
                    range = range,
                    showGains = showGains,
                    canEdit = route.canEdit,
                    onReload = holding::load,
                    onRangeChange = holding::setRange,
                    actions = HoldingActions(
                        onAddTransaction = { detail ->
                            val security = detail.security
                            val picked = PickedSecurity(security.id, security.symbol, security.name, security.currency, security.exchange)
                            open(transactionRoute(route.portfolioId, detail.baseCurrency, preset = TransactionPreset(TransactionType.BUY, picked)))
                        },
                        onEditTransaction = { detail, transaction ->
                            open(transactionRoute(route.portfolioId, detail.baseCurrency, transaction = transaction))
                        },
                        onDeleteTransaction = holding::deleteTransaction,
                        onUpdatePrice = { open(priceRoute(it)) },
                        onOpenQuote = { open(QuotesRoute(it.symbol)) },
                    ),
                )
            }

            composable<TransactionFormRoute> { entry ->
                val route = entry.toRoute<TransactionFormRoute>()
                val form: TransactionFormViewModel = viewModel {
                    TransactionFormViewModel(
                        api,
                        route.portfolioId,
                        route.baseCurrency,
                        editing = route.transaction?.let { ApiJson.decodeFromString(Transaction.serializer(), it) },
                        preset = route.preset?.let { ApiJson.decodeFromString(TransactionPreset.serializer(), it) },
                    )
                }
                TransactionFormScreen(form, onDone = ::done)
            }

            composable<CashRoute> { entry ->
                val route = entry.toRoute<CashRoute>()
                val cash: CashViewModel = viewModel { CashViewModel(api, route.portfolioId, route.baseCurrency, route.currency) }
                CashScreen(cash, onDone = ::done)
            }

            composable<PortfolioFormRoute> { entry ->
                val route = entry.toRoute<PortfolioFormRoute>()
                val form: PortfolioFormViewModel = viewModel { PortfolioFormViewModel(api, route.portfolioId) }
                PortfolioFormScreen(
                    form,
                    onSaved = { saved ->
                        done(if (route.portfolioId == null) "Portfolio created." else "Portfolio saved.")
                        // Open the new portfolio; a renamed one is opened again so its title is the new name.
                        val shown = navController.currentBackStackEntry
                            ?.takeIf { it.destination.hasRoute<PortfolioRoute>() }
                            ?.toRoute<PortfolioRoute>()
                        if (shown?.id != saved.id || shown.name != saved.name) {
                            if (shown != null) navController.popBackStack()
                            open(PortfolioRoute(saved.id, saved.name))
                        }
                    },
                )
            }

            composable<PropertyRoute> { entry ->
                val route = entry.toRoute<PropertyRoute>()
                val property: PropertyViewModel = viewModel { PropertyViewModel(api, route.portfolioId, route.baseCurrency) }
                PropertyScreen(property, onDone = ::done)
            }

            composable<ShareRoute> { entry ->
                val route = entry.toRoute<ShareRoute>()
                val share: ShareViewModel = viewModel { ShareViewModel(api, route.portfolioId) }
                ShareScreen(share)
            }

            composable<PriceRoute> { entry ->
                val route = entry.toRoute<PriceRoute>()
                val price: PriceFormViewModel = viewModel { PriceFormViewModel(api, route.security?.let(::securityOf)) }
                PriceFormScreen(price, onDone = ::done)
            }
        }
    }
}
