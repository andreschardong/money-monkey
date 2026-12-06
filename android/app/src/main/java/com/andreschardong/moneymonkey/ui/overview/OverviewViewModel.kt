package com.andreschardong.moneymonkey.ui.overview

import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.DisplayCurrency
import com.andreschardong.moneymonkey.data.History
import com.andreschardong.moneymonkey.data.Overview
import com.andreschardong.moneymonkey.data.RealEstateFilter
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/**
 * [today] is the market's date, to label the day change "Today" or with its date. [history] is the value over
 * time for the chart; null when that request failed, which leaves the rest of the screen standing.
 */
data class OverviewData(val overview: Overview, val today: LocalDate?, val history: History? = null)

/** What the switches at the top of the overview are set to. */
data class OverviewChoices(val currency: String, val includeRealEstate: Boolean, val range: String = "1Y")

/** Loads everything you hold, in the currency chosen on the screen, with or without real estate. */
class OverviewViewModel(
    private val api: ApiClient,
    private val displayCurrency: DisplayCurrency,
    private val realEstate: RealEstateFilter,
    now: () -> Long = System::currentTimeMillis,
) : LoadingViewModel<OverviewData>(api.writes, now) {

    private val _choices = MutableStateFlow(OverviewChoices(displayCurrency.code, realEstate.include))

    /** What is picked on the switches; the numbers follow once they have loaded. */
    val choices: StateFlow<OverviewChoices> = _choices.asStateFlow()

    init {
        load()
    }

    fun setCurrency(code: String) {
        displayCurrency.code = code
        choose(_choices.value.copy(currency = code))
    }

    fun setIncludeRealEstate(include: Boolean) {
        realEstate.include = include
        choose(_choices.value.copy(includeRealEstate = include))
    }

    fun setRange(range: String) {
        choose(_choices.value.copy(range = range))
    }

    /** The screen is back in view: follow a switch flipped on the assets screen, and bring old numbers up to date. */
    fun onShown() {
        if (!choose(_choices.value.copy(currency = displayCurrency.code, includeRealEstate = realEstate.include))) refreshIfStale()
    }

    private fun choose(choices: OverviewChoices): Boolean {
        if (choices == _choices.value) return false
        _choices.value = choices
        load()
        return true
    }

    override suspend fun fetch(): OverviewData {
        val (currency, includeRealEstate, range) = _choices.value
        // All three requests at once: async starts each, await waits for its answer. The date is only for a
        // label and the history only for the chart, so the overview still shows when either fails.
        return coroutineScope {
            val overview = async { api.overview(currency, excludeRealEstate = !includeRealEstate) }
            val status = async { runCatching { api.marketStatus() }.getOrNull() }
            val history = async { runCatching { api.overviewHistory(currency, range, excludeRealEstate = !includeRealEstate) }.getOrNull() }
            OverviewData(overview.await(), status.await()?.today, history.await())
        }
    }
}
