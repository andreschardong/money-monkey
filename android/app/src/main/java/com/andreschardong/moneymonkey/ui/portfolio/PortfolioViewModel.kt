package com.andreschardong.moneymonkey.ui.portfolio

import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.DismissSuggestionRequest
import com.andreschardong.moneymonkey.data.History
import com.andreschardong.moneymonkey.data.PortfolioDetail
import com.andreschardong.moneymonkey.data.RealizedReport
import com.andreschardong.moneymonkey.data.Suggestion
import com.andreschardong.moneymonkey.data.Transaction
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import com.andreschardong.moneymonkey.ui.attempt
import kotlinx.coroutines.async
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.launch
import java.time.LocalDate

/**
 * A portfolio and what hangs off it. Only [detail] is needed for the screen to show; the rest is empty or null
 * when its request failed. [today] is the market's date, to label the day change "Today" or with its date.
 */
data class PortfolioData(
    val detail: PortfolioDetail,
    val today: LocalDate?,
    val history: History? = null,
    val transactions: List<Transaction> = emptyList(),
    val suggestions: List<Suggestion> = emptyList(),
    val realized: RealizedReport? = null,
)

/** Something for the screen to do once: say a sentence, or leave because the portfolio is gone. */
sealed interface PortfolioEvent {
    data class Message(val text: String) : PortfolioEvent
    data object Deleted : PortfolioEvent
}

/** Loads one portfolio with its history, transactions, suggestions and income, and makes the changes its page offers. */
class PortfolioViewModel(
    private val api: ApiClient,
    private val id: String,
    now: () -> Long = System::currentTimeMillis,
) : LoadingViewModel<PortfolioData>(api.writes, now) {

    private val _range = MutableStateFlow("1Y")

    /** The stretch of time the chart covers. */
    val range: StateFlow<String> = _range.asStateFlow()

    private val _events = Channel<PortfolioEvent>(Channel.BUFFERED)
    val events: Flow<PortfolioEvent> = _events.receiveAsFlow()

    init {
        load()
    }

    fun setRange(range: String) {
        if (range == _range.value) return
        _range.value = range
        load()
    }

    fun deleteTransaction(transaction: Transaction) = change("Transaction deleted.") {
        api.deleteTransaction(id, transaction.id)
    }

    /** Stops offering a split or dividend the market reported, without recording it. */
    fun dismiss(suggestion: Suggestion) = change(null) {
        api.dismissSuggestion(id, DismissSuggestionRequest(suggestion.securityId, suggestion.date, suggestion.kind))
    }

    fun deletePortfolio() {
        viewModelScope.launch {
            val deleted = attempt({ _events.trySend(PortfolioEvent.Message(it)) }) { api.deletePortfolio(id) }
            if (deleted != null) _events.trySend(PortfolioEvent.Deleted)
        }
    }

    private fun change(done: String?, request: suspend () -> Unit) {
        viewModelScope.launch {
            if (attempt({ _events.trySend(PortfolioEvent.Message(it)) }) { request() } != null) {
                done?.let { _events.trySend(PortfolioEvent.Message(it)) }
                load()
            }
        }
    }

    override suspend fun fetch(): PortfolioData = coroutineScope {
        val range = _range.value
        val detail = async { api.portfolio(id) }
        val status = async { runCatching { api.marketStatus() }.getOrNull() }
        val history = async { runCatching { api.portfolioHistory(id, range) }.getOrNull() }
        val transactions = async { runCatching { api.transactions(id) }.getOrDefault(emptyList()) }
        val suggestions = async { runCatching { api.suggestions(id) }.getOrDefault(emptyList()) }
        val realized = async { runCatching { api.realized(id) }.getOrNull() }
        PortfolioData(detail.await(), status.await()?.today, history.await(), transactions.await(), suggestions.await(), realized.await())
    }
}
