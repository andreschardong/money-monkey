package com.andreschardong.moneymonkey.ui.monthly

import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.DisplayCurrency
import com.andreschardong.moneymonkey.data.MonthPerformance
import com.andreschardong.moneymonkey.data.MonthlyPerformance
import com.andreschardong.moneymonkey.data.RealEstateFilter
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import com.andreschardong.moneymonkey.ui.formatPercent
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.math.BigDecimal

/** What the switches at the top of the screen are set to; the overview and the assets screen share them. */
data class MonthlyChoices(val currency: String, val includeRealEstate: Boolean)

/** The best and the worst finished month. */
data class MonthlyExtremes(val best: MonthPerformance, val worst: MonthPerformance)

/** Loads what the investments did in each calendar month, in the currency chosen, with or without real estate. */
class MonthlyViewModel(
    private val api: ApiClient,
    private val displayCurrency: DisplayCurrency,
    private val realEstate: RealEstateFilter,
    now: () -> Long = System::currentTimeMillis,
) : LoadingViewModel<MonthlyPerformance>(api.writes, now) {

    private val _choices = MutableStateFlow(MonthlyChoices(displayCurrency.code, realEstate.include))

    /** What is picked on the switches; the numbers follow once they have loaded. */
    val choices: StateFlow<MonthlyChoices> = _choices.asStateFlow()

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

    private fun choose(choices: MonthlyChoices) {
        if (choices == _choices.value) return
        _choices.value = choices
        load()
    }

    override suspend fun fetch(): MonthlyPerformance {
        val (currency, includeRealEstate) = _choices.value
        return api.monthlyPerformance(currency, excludeRealEstate = !includeRealEstate)
    }
}

/** The months run up to today, so the last one is always still going; these are the ones that are over. */
internal fun finishedMonths(months: List<MonthPerformance>): List<MonthPerformance> = months.dropLast(1)

/** The best and the worst of the [finished] months; null until there are two to tell apart. */
internal fun monthlyExtremes(finished: List<MonthPerformance>): MonthlyExtremes? {
    val ranked = finished.filter { it.gainPercent != null }.sortedByDescending { it.gainPercent }
    return if (ranked.size > 1) MonthlyExtremes(ranked.first(), ranked.last()) else null
}

/**
 * The advice's first sentence, from the reader's own [finished] months: how many ended down, and the return over
 * the whole stretch ([total]) when that came out ahead anyway. Null while there is no finished month to count.
 */
internal fun monthlyRecord(finished: List<MonthPerformance>, total: BigDecimal?): String? {
    val returns = finished.mapNotNull { it.gainPercent }
    if (returns.isEmpty()) return null
    val down = returns.count { it.signum() < 0 }
    val count = "$down of your ${returns.size} finished ${if (returns.size == 1) "month" else "months"} ended down"
    return if (down > 0 && total != null && total.signum() > 0) {
        "$count, yet your investments returned ${formatPercent(total)} over the whole stretch."
    } else {
        "$count. That says very little about the next one."
    }
}
