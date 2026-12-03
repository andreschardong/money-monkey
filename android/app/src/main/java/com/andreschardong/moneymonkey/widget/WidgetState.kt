package com.andreschardong.moneymonkey.widget

import android.content.Context
import com.andreschardong.moneymonkey.auth.AuthRepository
import com.andreschardong.moneymonkey.auth.Session
import com.andreschardong.moneymonkey.data.ApiJson
import com.andreschardong.moneymonkey.data.Decimal
import com.andreschardong.moneymonkey.data.Overview
import com.andreschardong.moneymonkey.data.PortfolioRepository
import com.andreschardong.moneymonkey.ui.dayLabel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** What the home-screen widget has to show. */
@Serializable
sealed interface WidgetState {
    /** Nothing has loaded yet: the widget was just added. */
    @Serializable
    data object Waiting : WidgetState

    @Serializable
    data object SignedOut : WidgetState

    /**
     * [dayChange] and its label are missing when the account hides gains and losses. [updatedAt] is when the
     * numbers were read, in milliseconds since 1970.
     */
    @Serializable
    data class Numbers(
        val currency: String,
        val netWorth: Decimal,
        val dayLabel: String? = null,
        val dayChange: Decimal? = null,
        val dayChangePercent: Decimal? = null,
        val updatedAt: Long,
    ) : WidgetState
}

/**
 * The widget's last state, kept on the device so the widget can be drawn without the network (after a restart,
 * say). The widget follows [state] and redraws when it changes.
 */
class WidgetStore(context: Context) {
    private val prefs = context.getSharedPreferences("widget", Context.MODE_PRIVATE)

    private val _state = MutableStateFlow(read())
    val state: StateFlow<WidgetState> = _state.asStateFlow()

    fun save(state: WidgetState) {
        prefs.edit().putString(KEY, ApiJson.encodeToString(WidgetState.serializer(), state)).apply()
        _state.value = state
    }

    private fun read(): WidgetState =
        prefs.getString(KEY, null)
            ?.let { runCatching { ApiJson.decodeFromString(WidgetState.serializer(), it) }.getOrNull() }
            ?: WidgetState.Waiting

    private companion object {
        const val KEY = "state"
    }
}

/**
 * Asks the server who is signed in and, when someone is, for their overview in [currency]. Throws what the API
 * client throws when the server can't be reached.
 */
suspend fun loadWidgetState(auth: AuthRepository, portfolios: PortfolioRepository, currency: String, now: Long): WidgetState {
    auth.refresh()
    val session = auth.session.value as? Session.SignedIn ?: return WidgetState.SignedOut
    val overview = portfolios.overview(currency)
    // The date is only for the "Today" label, so the numbers still show when this request fails.
    val today = runCatching { portfolios.marketStatus().today }.getOrNull()
    return numbersOf(overview, today, showGains = !session.hideGains, now = now)
}

internal fun numbersOf(overview: Overview, today: LocalDate?, showGains: Boolean, now: Long) = WidgetState.Numbers(
    currency = overview.currency,
    netWorth = overview.totalValue,
    dayLabel = if (showGains) dayLabel(overview.dayChangeDate, today) else null,
    dayChange = if (showGains) overview.dayChange else null,
    dayChangePercent = if (showGains) overview.dayChangePercent else null,
    updatedAt = now,
)
