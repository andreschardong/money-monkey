package com.andreschardong.moneymonkey.ui.portfolio

import com.andreschardong.moneymonkey.data.PortfolioDetail
import com.andreschardong.moneymonkey.data.PortfolioRepository
import com.andreschardong.moneymonkey.ui.LoadingViewModel
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import java.time.LocalDate

/** [today] is the market's date, to label the day change "Today" or with its date. */
data class PortfolioData(val detail: PortfolioDetail, val today: LocalDate?)

/** Loads one portfolio: its summary, holdings and cash. */
class PortfolioViewModel(
    private val repository: PortfolioRepository,
    private val id: String,
    now: () -> Long = System::currentTimeMillis,
) : LoadingViewModel<PortfolioData>(now) {

    init {
        load()
    }

    override suspend fun fetch(): PortfolioData = coroutineScope {
        val detail = async { repository.portfolio(id) }
        val status = async { runCatching { repository.marketStatus() }.getOrNull() }
        PortfolioData(detail.await(), status.await()?.today)
    }
}
