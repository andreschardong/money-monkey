package com.andreschardong.moneymonkey.data

import kotlinx.serialization.Serializable

// The server's requests and responses, field for field (src/Folio.Api/Endpoints/Contracts.cs on the server
// side). A field with a default may be missing or null in the JSON. Enumerations travel as their names, so they
// are strings here; the values the app offers are listed beside the type that uses them.

// ---- signing in and the account ----------------------------------------------------------------------------

@Serializable
data class Me(
    val signedIn: Boolean,
    val email: String? = null,
    val passkeys: Int = 0,
    val inboxUrl: String? = null,
    val publicUrl: String = "",
    val hideGains: Boolean = false,
)

@Serializable
data class EmailLinkSent(val email: String, val inboxUrl: String? = null)

/** An error the API explains: a short title and a sentence to show. */
@Serializable
data class Problem(val title: String? = null, val status: Int? = null, val detail: String? = null)

@Serializable
data class Version(val version: String, val commit: String? = null, val builtAt: String? = null)

@Serializable
data class Passkey(val id: String, val name: String, val createdAt: String, val backedUp: Boolean = false)

@Serializable
data class Preferences(val hideGains: Boolean)

// ---- the overview and all assets ---------------------------------------------------------------------------

/** Everything you hold, added up in one currency (GET /api/overview). */
@Serializable
data class Overview(
    val currency: String,
    val totalValue: Decimal,
    val dayChange: Decimal,
    val dayChangePercent: Decimal? = null,
    val totalReturn: Decimal? = null,
    val totalReturnPercent: Decimal? = null,
    val netContributions: Decimal,
    val cashValue: Decimal,
    val pricesAsOf: Day? = null,
    val portfolios: List<OverviewPortfolio> = emptyList(),
    val byCurrency: List<Allocation> = emptyList(),
    val byAssetType: List<Allocation> = emptyList(),
    val byCountry: List<Allocation> = emptyList(),
    val movers: List<Mover> = emptyList(),
    val warnings: List<String> = emptyList(),
    /** The trading session "Today" refers to; another date before the open or at a weekend. */
    val dayChangeDate: Day? = null,
)

@Serializable
data class OverviewPortfolio(
    val id: String,
    val name: String,
    val baseCurrency: String,
    val value: Decimal,
    val valueInDisplay: Decimal,
    val dayChangeInDisplay: Decimal,
    val dayChangePercent: Decimal? = null,
    val totalReturnInDisplay: Decimal? = null,
    val totalReturnPercent: Decimal? = null,
    val holdingsCount: Int,
    val access: String,
    val ownerEmail: String? = null,
    val country: String? = null,
    val kind: String = "Investment",
)

/** One slice of a split: [weight] is its share of the whole, 0 to 1. */
@Serializable
data class Allocation(val key: String, val label: String, val value: Decimal, val weight: Decimal)

@Serializable
data class Mover(
    val securityId: String,
    val symbol: String,
    val name: String,
    val currency: String,
    val price: Decimal,
    val dayChangePercent: Decimal,
)

/** A value over time, for the chart: what it was worth and what had been put in, day by day. */
@Serializable
data class History(val currency: String, val range: String, val points: List<HistoryPoint> = emptyList())

@Serializable
data class HistoryPoint(val date: Day, val value: Decimal, val netContributions: Decimal)

/**
 * What investments and cash did in one calendar month. [from] and [asOf] are the first and last days counted: the
 * first month may start partway through, and the running one ends today. A server before 1.8 sends no [from].
 * [netInvested] is money put in less money taken out. [gainPercent] is the time-weighted return as a ratio; null when
 * nothing was held to measure.
 */
@Serializable
data class MonthPerformance(
    val month: Day,
    val asOf: Day,
    val startValue: Decimal,
    val netInvested: Decimal,
    val income: Decimal,
    val endValue: Decimal,
    val gain: Decimal,
    val gainPercent: Decimal? = null,
    val from: Day? = null,
)

/** The months from the first purchase or cash balance to today, oldest first, and their returns compounded (GET /api/overview/monthly). */
@Serializable
data class MonthlyPerformance(val currency: String, val totalPercent: Decimal? = null, val months: List<MonthPerformance> = emptyList())

/** The ranges a chart can show, as the server names them. */
val HISTORY_RANGES = listOf("1M", "3M", "6M", "YTD", "1Y", "3Y", "ALL")

/** Everything held across all portfolios, one line per security and per cash currency (GET /api/assets). */
@Serializable
data class Assets(
    val currency: String,
    val portfolioCount: Int,
    val totalValue: Decimal,
    val holdingsValue: Decimal,
    val cashValue: Decimal,
    val dayChange: Decimal,
    val dayChangePercent: Decimal? = null,
    val costBasis: Decimal,
    val unrealizedGain: Decimal,
    val unrealizedGainPercent: Decimal? = null,
    val pricesAsOf: Day? = null,
    val holdings: List<AssetHolding> = emptyList(),
    val cash: List<AssetCash> = emptyList(),
    val warnings: List<String> = emptyList(),
    val dayChangeDate: Day? = null,
)

/** One portfolio's part of a consolidated holding (shares) or cash balance (amount). */
@Serializable
data class AssetSlice(val portfolioId: String, val portfolioName: String, val quantity: Decimal, val value: Decimal)

@Serializable
data class AssetHolding(
    val securityId: String,
    val symbol: String,
    val name: String,
    val exchange: String? = null,
    val assetType: String,
    val currency: String,
    val quantity: Decimal,
    val averageCost: Decimal,
    val costBasis: Decimal,
    val price: Decimal? = null,
    val priceDate: Day? = null,
    val dayChangePercent: Decimal? = null,
    val marketValue: Decimal,
    val marketValueLocal: Decimal,
    val dayChange: Decimal,
    val unrealizedGain: Decimal,
    val unrealizedGainPercent: Decimal? = null,
    val weight: Decimal,
    val priceMissing: Boolean = false,
    val portfolios: List<AssetSlice> = emptyList(),
)

@Serializable
data class AssetCash(
    val currency: String,
    val balance: Decimal,
    val value: Decimal,
    val weight: Decimal,
    val portfolios: List<AssetSlice> = emptyList(),
)

// ---- portfolios --------------------------------------------------------------------------------------------

/** The currencies a portfolio can report in. */
val PORTFOLIO_CURRENCIES = listOf("CAD", "USD", "EUR")

/** An investment account (the default) or real estate, which the overview can leave out. */
object PortfolioKind {
    const val INVESTMENT = "Investment"
    const val REAL_ESTATE = "RealEstate"
}

/** What the signed-in person may do in a portfolio: the owner everything, an editor transactions and cash. */
object Access {
    const val OWNER = "Owner"
    const val EDIT = "Edit"
    const val VIEW = "View"
}

@Serializable
data class PortfolioSummary(
    val id: String,
    val name: String,
    val baseCurrency: String,
    val description: String? = null,
    val country: String? = null,
    val kind: String = PortfolioKind.INVESTMENT,
    val totalValue: Decimal,
    val holdingsValue: Decimal,
    val cashValue: Decimal,
    val dayChange: Decimal,
    val dayChangePercent: Decimal? = null,
    val totalReturn: Decimal? = null,
    val totalReturnPercent: Decimal? = null,
    val annualizedReturn: Decimal? = null,
    val netContributions: Decimal,
    val holdingsCount: Int,
    val transactionsCount: Int,
    val pricesAsOf: Day? = null,
    val firstTransactionDate: Day? = null,
    val access: String,
    val ownerEmail: String? = null,
    val sharedWith: Int = 0,
    val dayChangeDate: Day? = null,
) {
    val canEdit: Boolean get() = access == Access.OWNER || access == Access.EDIT
    val isOwner: Boolean get() = access == Access.OWNER
    val isRealEstate: Boolean get() = kind == PortfolioKind.REAL_ESTATE
}

/** What creating or editing a portfolio sends. [country] is ISO 3166-1 alpha-2 (CA, US) or null. */
@Serializable
data class PortfolioRequest(
    val name: String,
    val baseCurrency: String,
    val description: String? = null,
    val country: String? = null,
    val kind: String = PortfolioKind.INVESTMENT,
)

@Serializable
data class PortfolioDetail(
    val summary: PortfolioSummary,
    val costBasis: Decimal,
    val unrealizedGain: Decimal,
    val unrealizedGainPercent: Decimal? = null,
    val realizedGain: Decimal,
    val dividends: Decimal,
    val interest: Decimal,
    val fees: Decimal,
    val taxWithheld: Decimal,
    val holdings: List<Holding> = emptyList(),
    val cash: List<CashBalance> = emptyList(),
    val warnings: List<String> = emptyList(),
)

@Serializable
data class Holding(
    val securityId: String,
    val symbol: String,
    val name: String,
    val exchange: String? = null,
    val assetType: String,
    val currency: String,
    val quantity: Decimal,
    val averageCost: Decimal,
    val costBasis: Decimal,
    val price: Decimal? = null,
    val priceDate: Day? = null,
    val previousClose: Decimal? = null,
    val dayChangePercent: Decimal? = null,
    val marketValue: Decimal,
    val marketValueLocal: Decimal,
    val dayChange: Decimal,
    val unrealizedGain: Decimal,
    val unrealizedGainPercent: Decimal? = null,
    val realizedGain: Decimal,
    val dividends: Decimal,
    val weight: Decimal,
    val fxRate: Decimal,
    val priceMissing: Boolean = false,
)

/** The latest cash balance in one currency, with its value in the portfolio's currency. */
@Serializable
data class CashBalance(val currency: String, val balance: Decimal, val asOf: Day, val fxRate: Decimal, val value: Decimal)

/** One entered cash balance, as kept for history. */
@Serializable
data class CashEntry(val currency: String, val date: Day, val balance: Decimal, val note: String? = null)

/** A cash balance to record; without a [date] it is as of today. */
@Serializable
data class SetCashRequest(val currency: String, val balance: Decimal, val date: Day? = null, val note: String? = null)

/** A property bought on [purchaseDate]; [currentValue] is what it is worth today. */
@Serializable
data class PropertyRequest(
    val name: String,
    val description: String? = null,
    val purchaseDate: Day,
    val purchasePrice: Decimal,
    val closingCosts: Decimal? = null,
    val currentValue: Decimal? = null,
)

/** Someone a portfolio is shared with. */
@Serializable
data class Share(val email: String, val canEdit: Boolean, val createdAt: String)

@Serializable
data class ShareRequest(val email: String, val canEdit: Boolean)

/** One holding in one portfolio, with every transaction in it. [holding] is null once it is all sold. */
@Serializable
data class HoldingDetail(
    val baseCurrency: String,
    val security: Security,
    val holding: Holding? = null,
    val realizedGain: Decimal,
    val dividends: Decimal,
    val transactions: List<Transaction> = emptyList(),
)

/** A split or a dividend the market reports for something held, which has not been recorded yet. */
@Serializable
data class Suggestion(
    val kind: String,
    val securityId: String,
    val symbol: String,
    val name: String,
    val date: Day,
    val currency: String,
    val splitFrom: Decimal? = null,
    val splitTo: Decimal? = null,
    val perShare: Decimal? = null,
    val quantity: Decimal? = null,
    val amount: Decimal? = null,
)

@Serializable
data class DismissSuggestionRequest(val securityId: String, val date: Day, val kind: String)

/** What was sold and earned, by year and sale by sale, in the portfolio's currency. */
@Serializable
data class RealizedReport(val currency: String, val years: List<IncomeYear> = emptyList(), val sales: List<RealizedGain> = emptyList())

@Serializable
data class IncomeYear(
    val year: Int,
    val proceeds: Decimal,
    val costBasis: Decimal,
    val gain: Decimal,
    val dividends: Decimal,
    val interest: Decimal,
    val taxWithheld: Decimal,
)

@Serializable
data class RealizedGain(
    val transactionId: String,
    val date: Day,
    val securityId: String,
    val symbol: String,
    val name: String,
    val quantity: Decimal,
    val currency: String,
    val proceedsLocal: Decimal,
    val costLocal: Decimal,
    val gainLocal: Decimal,
    val proceeds: Decimal,
    val costBasis: Decimal,
    val gain: Decimal,
)

// ---- transactions ------------------------------------------------------------------------------------------

object TransactionType {
    const val BUY = "Buy"
    const val SELL = "Sell"
    const val SPLIT = "Split"
    const val DEPOSIT = "Deposit"
    const val WITHDRAWAL = "Withdrawal"
    const val DIVIDEND = "Dividend"
    const val INTEREST = "Interest"
    const val FEE = "Fee"
    const val TRANSFER_IN = "TransferIn"

    /** In the order the website offers them. */
    val all = listOf(BUY, SELL, DIVIDEND, DEPOSIT, WITHDRAWAL, INTEREST, FEE, SPLIT, TRANSFER_IN)

    fun label(type: String): String = if (type == TRANSFER_IN) "Transfer in" else type
}

@Serializable
data class Transaction(
    val id: String,
    val type: String,
    val date: Day,
    val securityId: String? = null,
    val symbol: String? = null,
    val securityName: String? = null,
    val currency: String,
    val quantity: Decimal,
    val price: Decimal,
    val amount: Decimal,
    val fee: Decimal,
    val fxRate: Decimal,
    val splitFrom: Decimal,
    val splitTo: Decimal,
    val note: String? = null,
    val total: Decimal,
    val createdAt: String,
)

/**
 * A transaction to record. A security is given by [securityId] or by a quote [symbol]; [fxRate] is looked up for
 * the trade date when left out.
 */
@Serializable
data class TransactionRequest(
    val type: String,
    val date: Day,
    val securityId: String? = null,
    val symbol: String? = null,
    val currency: String? = null,
    val quantity: Decimal? = null,
    val price: Decimal? = null,
    val amount: Decimal? = null,
    val fee: Decimal? = null,
    val fxRate: Decimal? = null,
    val splitFrom: Decimal? = null,
    val splitTo: Decimal? = null,
    val note: String? = null,
)

// ---- securities, prices and rates --------------------------------------------------------------------------

object AssetType {
    const val REAL_ESTATE = "RealEstate"

    /** What a security typed in by hand can be. */
    val manual = listOf("Stock", "Etf", "Fund", "Crypto", "Other")

    fun label(type: String): String = when (type) {
        "Etf" -> "ETF"
        REAL_ESTATE -> "Real estate"
        else -> type
    }
}

@Serializable
data class Security(
    val id: String,
    val symbol: String,
    val name: String,
    val currency: String,
    val exchange: String? = null,
    val assetType: String,
    val priceSource: String,
    val lastPrice: Decimal? = null,
    val lastPriceDate: Day? = null,
    val previousClose: Decimal? = null,
    val dayChangePercent: Decimal? = null,
    val lastRefreshAt: String? = null,
    val lastRefreshError: String? = null,
    val inUse: Boolean = false,
) {
    val isManual: Boolean get() = priceSource == "Manual"
}

/** A quote symbol the market knows; [securityId] is set when it is already tracked here. */
@Serializable
data class SymbolMatch(
    val symbol: String,
    val name: String,
    val exchange: String? = null,
    val assetType: String,
    val securityId: String? = null,
)

@Serializable
data class ResolveSecurityRequest(val symbol: String, val historyFrom: Day? = null)

@Serializable
data class ManualSecurityRequest(
    val symbol: String,
    val name: String,
    val currency: String,
    val assetType: String,
    val price: Decimal? = null,
    val date: Day? = null,
)

@Serializable
data class ManualPriceRequest(val date: Day, val close: Decimal)

@Serializable
data class PricePoint(val date: Day, val close: Decimal)

/** A split ([denominator] old shares became [numerator]) or a dividend of [amount] a share. */
@Serializable
data class CorporateAction(val date: Day, val kind: String, val numerator: Decimal, val denominator: Decimal, val amount: Decimal)

/** The closing price on or before a date; [date] and [close] are null when there is none that far back. */
@Serializable
data class PriceOn(val securityId: String, val requestedDate: Day, val date: Day? = null, val close: Decimal? = null)

@Serializable
data class FxRate(val from: String, val to: String, val rate: Decimal)

@Serializable
data class FxRates(val date: Day, val ratesDate: Day? = null, val rates: List<FxRate> = emptyList())

@Serializable
data class RefreshRun(
    val id: Long,
    val startedAt: String,
    val finishedAt: String? = null,
    val trigger: String,
    val status: String,
    val securitiesUpdated: Int = 0,
    val securitiesFailed: Int = 0,
    val fxRatesStored: Int = 0,
    val log: String? = null,
)

@Serializable
data class MarketStatus(
    val today: Day,
    val pricesAsOf: Day? = null,
    val fxAsOf: Day? = null,
    val running: Boolean = false,
    val lastRun: RefreshRun? = null,
    val nextScheduledRun: String? = null,
    val schedulerEnabled: Boolean = false,
    val securitiesTracked: Int = 0,
    val securitiesWithErrors: Int = 0,
    val fallbackConfigured: Boolean = false,
)

// ---- import ------------------------------------------------------------------------------------------------

@Serializable
data class ImportResult(val portfolios: Int, val transactions: Int, val cashBalances: Int, val warnings: List<String> = emptyList())
