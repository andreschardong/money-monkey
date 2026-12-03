package com.andreschardong.moneymonkey.ui.overview

import com.andreschardong.moneymonkey.data.DisplayCurrency
import com.andreschardong.moneymonkey.data.Overview
import com.andreschardong.moneymonkey.data.PortfolioRepository
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.time.LocalDate

/** [today] is the market's date, to label the day change "Today" or with its date. */
data class OverviewData(val overview: Overview, val today: LocalDate?)

/** Loads everything you hold, in the currency chosen on the screen. */
class OverviewViewModel(
    private val repository: PortfolioRepository,
    private val displayCurrency: DisplayCurrency,
    now: () -> Long = System::currentTimeMillis,
) : LoadingViewModel<OverviewData>(now) {

    private val _currency = MutableStateFlow(displayCurrency.code)

    /** The currency picked on the switch; the numbers follow once they have loaded. */
    val currency: StateFlow<String> = _currency.asStateFlow()

    init {
        load()
    }

    fun setCurrency(code: String) {
        if (code == _currency.value) return
        _currency.value = code
        displayCurrency.code = code
        load()
    }

    override suspend fun fetch(): OverviewData {
        val code = _currency.value
        // Both requests at once: async starts each, await waits for its answer. The date is only for a label,
        // so the overview still shows when that request fails.
        return coroutineScope {
            val overview = async { repository.overview(code) }
            val status = async { runCatching { repository.marketStatus() }.getOrNull() }
            OverviewData(overview.await(), status.await()?.today)
        }
    }
}
