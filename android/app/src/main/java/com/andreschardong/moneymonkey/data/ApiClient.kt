package com.andreschardong.moneymonkey.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import okhttp3.HttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate

/** A request the server refused, with the sentence it gave for people to read. */
class ApiException(val status: Int, val title: String?, message: String) : Exception(message)

/**
 * The Money Monkey API. Every call is a suspend function that runs on the IO dispatcher, returns the decoded
 * response, or throws [ApiException] (the server answered with an error) or an IOException (no connection).
 * The session lives in a cookie, kept by the [okhttp3.CookieJar] of [http].
 */
class ApiClient(private val http: OkHttpClient, private val baseUrl: HttpUrl) {

    /** Called when the server says the session is gone (401), so the app can show the sign-in screen. */
    var onUnauthorized: () -> Unit = {}

    private val _writes = MutableStateFlow(0)

    /**
     * Counts the requests that changed something on the server. A screen remembers the count its numbers were
     * read at, and reads them again when it has moved on (see LoadingViewModel).
     */
    val writes: StateFlow<Int> = _writes.asStateFlow()

    // ---- signing in and the account ---------------------------------------------------------------

    suspend fun me(): Me = get("api/auth/me")

    suspend fun sendEmailLink(email: String): EmailLinkSent =
        post("api/auth/email-link", buildJsonObject { put("email", email) })

    suspend fun verifyEmailLink(token: String, confirmSwitch: Boolean): Me =
        post("api/auth/email-link/verify", buildJsonObject { put("token", token); put("confirmSwitch", confirmSwitch) })

    /** WebAuthn request options as JSON, handed to Credential Manager as they are. */
    suspend fun passkeyRequestOptions(): String = send("POST", url("api/auth/passkey/options"), EMPTY)

    suspend fun passkeySignIn(credentialJson: String): Me =
        post("api/auth/passkey", buildJsonObject { put("credential", credentialJson) })

    /** WebAuthn creation options as JSON, for adding a passkey to the signed-in account. */
    suspend fun passkeyCreationOptions(): String = send("POST", url("api/account/passkeys/options"), EMPTY)

    suspend fun addPasskey(credentialJson: String, name: String?): List<Passkey> =
        post("api/account/passkeys", buildJsonObject { put("credential", credentialJson); put("name", name) })

    suspend fun passkeys(): List<Passkey> = get("api/account/passkeys")

    suspend fun removePasskey(id: String): List<Passkey> =
        ApiJson.decodeFromString(send("DELETE", url("api/account/passkeys", id), null))

    suspend fun setPreferences(hideGains: Boolean): Me = put("api/account/preferences", Preferences(hideGains))

    suspend fun signOut() {
        send("POST", url("api/auth/sign-out"), EMPTY)
    }

    /** Ends every session of the account, on every device and browser. */
    suspend fun signOutEverywhere() {
        send("POST", url("api/account/sign-out-everywhere"), EMPTY)
    }

    // ---- the overview and all assets --------------------------------------------------------------

    suspend fun overview(currency: String, excludeRealEstate: Boolean = false): Overview =
        get("api/overview", "currency" to currency, realEstate(excludeRealEstate))

    suspend fun overviewHistory(currency: String, range: String, excludeRealEstate: Boolean = false): History =
        get("api/overview/history", "currency" to currency, "range" to range, realEstate(excludeRealEstate))

    suspend fun monthlyPerformance(currency: String, excludeRealEstate: Boolean = false): MonthlyPerformance =
        get("api/overview/monthly", "currency" to currency, realEstate(excludeRealEstate))

    suspend fun assets(currency: String, excludeRealEstate: Boolean = false): Assets =
        get("api/assets", "currency" to currency, realEstate(excludeRealEstate))

    // ---- portfolios -------------------------------------------------------------------------------

    suspend fun portfolios(): List<PortfolioSummary> = get("api/portfolios")

    suspend fun portfolio(id: String): PortfolioDetail = get("api/portfolios/$id")

    suspend fun createPortfolio(request: PortfolioRequest): PortfolioSummary = post("api/portfolios", request)

    suspend fun updatePortfolio(id: String, request: PortfolioRequest): PortfolioSummary = put("api/portfolios/$id", request)

    suspend fun deletePortfolio(id: String) {
        send("DELETE", url("api/portfolios/$id"), null)
    }

    suspend fun portfolioHistory(id: String, range: String): History = get("api/portfolios/$id/history", "range" to range)

    suspend fun realized(id: String): RealizedReport = get("api/portfolios/$id/realized")

    suspend fun holding(portfolioId: String, securityId: String): HoldingDetail =
        get("api/portfolios/$portfolioId/holdings/$securityId")

    suspend fun suggestions(portfolioId: String): List<Suggestion> = get("api/portfolios/$portfolioId/suggestions")

    suspend fun dismissSuggestion(portfolioId: String, request: DismissSuggestionRequest) {
        send("POST", url("api/portfolios/$portfolioId/suggestions/dismiss"), json(request))
    }

    suspend fun addProperty(portfolioId: String, request: PropertyRequest): Transaction =
        post("api/portfolios/$portfolioId/properties", request)

    // ---- cash -------------------------------------------------------------------------------------

    /** Every balance entered, newest first: the history behind the latest balances a portfolio shows. */
    suspend fun cashEntries(portfolioId: String): List<CashEntry> = get("api/portfolios/$portfolioId/cash")

    suspend fun setCash(portfolioId: String, request: SetCashRequest): CashEntry = put("api/portfolios/$portfolioId/cash", request)

    suspend fun deleteCash(portfolioId: String, currency: String, date: LocalDate) {
        send("DELETE", url("api/portfolios/$portfolioId/cash", currency, date.toString()), null)
    }

    // ---- transactions -----------------------------------------------------------------------------

    suspend fun transactions(portfolioId: String): List<Transaction> = get("api/portfolios/$portfolioId/transactions")

    /** Records a transaction. The answer has more than one when the server added a companion, such as a deposit. */
    suspend fun createTransaction(portfolioId: String, request: TransactionRequest): List<Transaction> =
        post("api/portfolios/$portfolioId/transactions", request)

    suspend fun updateTransaction(portfolioId: String, transactionId: String, request: TransactionRequest): Transaction =
        put("api/portfolios/$portfolioId/transactions/$transactionId", request)

    suspend fun deleteTransaction(portfolioId: String, transactionId: String) {
        send("DELETE", url("api/portfolios/$portfolioId/transactions/$transactionId"), null)
    }

    // ---- sharing ----------------------------------------------------------------------------------

    suspend fun shares(portfolioId: String): List<Share> = get("api/portfolios/$portfolioId/shares")

    suspend fun share(portfolioId: String, email: String, canEdit: Boolean): List<Share> =
        put("api/portfolios/$portfolioId/shares", ShareRequest(email, canEdit))

    suspend fun unshare(portfolioId: String, email: String): List<Share> =
        ApiJson.decodeFromString(send("DELETE", url("api/portfolios/$portfolioId/shares", query = arrayOf("email" to email)), null))

    // ---- securities, prices and rates -------------------------------------------------------------

    /** Every security the account tracks, with its latest price. */
    suspend fun securities(): List<Security> = get("api/securities")

    suspend fun security(id: String): Security = get("api/securities/$id")

    /** Quote symbols matching what was typed, from the market's search. */
    suspend fun searchSecurities(query: String): List<SymbolMatch> = get("api/securities/search", "q" to query)

    /** Starts tracking a quote symbol, loading its prices back to [historyFrom]. */
    suspend fun resolveSecurity(symbol: String, historyFrom: LocalDate? = null): Security =
        post("api/securities", ResolveSecurityRequest(symbol, historyFrom))

    /** Something with no quote (a private fund, a GIC), priced by hand. */
    suspend fun createManualSecurity(request: ManualSecurityRequest): Security = post("api/securities/manual", request)

    suspend fun prices(securityId: String, range: String): List<PricePoint> =
        get("api/securities/$securityId/prices", "range" to range)

    suspend fun setPrice(securityId: String, date: LocalDate, close: java.math.BigDecimal) {
        send("POST", url("api/securities/$securityId/prices"), json(ManualPriceRequest(date, close)))
    }

    /** The splits and dividends the market reports for a security, within the price history loaded so far. */
    suspend fun corporateActions(securityId: String): List<CorporateAction> = get("api/securities/$securityId/actions")

    suspend fun priceOn(securityId: String, date: LocalDate): PriceOn =
        get("api/securities/$securityId/price-on", "date" to date.toString())

    suspend fun marketStatus(): MarketStatus = get("api/market/status")

    /** Asks for prices and rates to be fetched again; the work goes on after this returns. */
    suspend fun refreshMarket() {
        send("POST", url("api/market/refresh"), EMPTY)
    }

    suspend fun refreshRuns(take: Int = 10): List<RefreshRun> = get("api/market/runs", "take" to take.toString())

    /** Exchange rates between the portfolio currencies on [date], or the latest when null. */
    suspend fun fxRates(date: LocalDate? = null): FxRates = get("api/fx", "date" to date?.toString())

    // ---- export, import and the version -----------------------------------------------------------

    /** Everything the account entered, as the JSON file the website exports and imports. */
    suspend fun export(): String = send("GET", url("api/export"), null)

    /** One of the CSV exports: "transactions", "cash" or "holdings". */
    suspend fun exportCsv(name: String): String = send("GET", url("api/export/$name.csv"), null)

    /** Restores an exported JSON file into the account. */
    suspend fun import(exportJson: String): ImportResult =
        ApiJson.decodeFromString(send("POST", url("api/import"), exportJson.toRequestBody(JSON)))

    suspend fun version(): Version = get("api/version")

    // ---- plumbing ---------------------------------------------------------------------------------

    private fun realEstate(exclude: Boolean): Pair<String, String?> = "excludeRealEstate" to if (exclude) "true" else null

    private suspend inline fun <reified T> get(path: String, vararg query: Pair<String, String?>): T =
        ApiJson.decodeFromString(send("GET", url(path, query = query), null))

    private suspend inline fun <reified B, reified T> post(path: String, body: B): T =
        ApiJson.decodeFromString(send("POST", url(path), json(body)))

    private suspend inline fun <reified B, reified T> put(path: String, body: B): T =
        ApiJson.decodeFromString(send("PUT", url(path), json(body)))

    private inline fun <reified B> json(body: B): RequestBody = ApiJson.encodeToString(body).toRequestBody(JSON)

    /** [segments] are added to [path] one by one, escaped; a null [query] value is left out. */
    private fun url(path: String, vararg segments: String, query: Array<out Pair<String, String?>> = emptyArray()): HttpUrl {
        val builder = (baseUrl.resolve(path) ?: error("Bad API path: $path")).newBuilder()
        segments.forEach(builder::addPathSegment)
        for ((name, value) in query) if (value != null) builder.addQueryParameter(name, value)
        return builder.build()
    }

    private suspend fun send(method: String, url: HttpUrl, body: RequestBody?): String = withContext(Dispatchers.IO) {
        val request = Request.Builder().url(url).header("Accept", "application/json").method(method, body).build()
        http.newCall(request).execute().use { response ->
            val text = response.body.string()
            if (!response.isSuccessful) {
                if (response.code == 401) onUnauthorized()
                throw problemOf(response.code, text)
            }
            if (method != "GET") _writes.update { it + 1 }
            text
        }
    }

    private fun problemOf(status: Int, body: String): ApiException {
        val problem = runCatching { ApiJson.decodeFromString<Problem>(body) }.getOrNull()
        // A few refusals are a bare sentence rather than a problem object ("A refresh is already running.").
        val sentence = runCatching { ApiJson.decodeFromString<JsonPrimitive>(body) }.getOrNull()?.takeIf { it.isString }?.content
        val message = problem?.detail
            ?: problem?.title
            ?: sentence
            ?: when (status) {
                401 -> "Your session has ended. Sign in again."
                429 -> "Too many attempts. Wait a few minutes and try again."
                else -> "The server answered $status."
            }
        return ApiException(status, problem?.title, message)
    }

    private companion object {
        val JSON = "application/json; charset=utf-8".toMediaType()
        val EMPTY = ByteArray(0).toRequestBody(null)
    }
}
