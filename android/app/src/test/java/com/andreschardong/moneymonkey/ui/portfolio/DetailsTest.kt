package com.andreschardong.moneymonkey.ui.portfolio

import com.andreschardong.moneymonkey.ui.overview.portfolioDetails
import com.andreschardong.moneymonkey.ui.overview.sampleOverview
import org.junit.Assert.assertEquals
import org.junit.Test
import java.math.BigDecimal

/** The small lines under names: what a portfolio is, and how much of a holding there is. */
class DetailsTest {
    private val portfolios = sampleOverview.portfolios.associateBy { it.name }
    private val holdings = samplePortfolio.holdings.associateBy { it.symbol }

    @Test
    fun `a portfolio's line says its currency and how many holdings`() {
        assertEquals("CAD · 5 holdings", portfolioDetails(portfolios.getValue("TFSA")))
        assertEquals("USD · 1 holding", portfolioDetails(portfolios.getValue("US margin")))
    }

    @Test
    fun `real estate and shared portfolios say so`() {
        assertEquals("CAD · Real estate · 1 holding", portfolioDetails(portfolios.getValue("Home")))
        assertEquals("CAD · 5 holdings · shared by sam@example.com", portfolioDetails(portfolios.getValue("Family")))
        assertEquals("CAD", summaryDetails(samplePortfolio.summary))
        assertEquals(
            "CAD · Real estate · Canada · shared by someone else, to view",
            summaryDetails(samplePortfolio.summary.copy(kind = "RealEstate", country = "CA", access = "View")),
        )
        assertEquals(
            "CAD · shared by sam@example.com, you can record transactions and cash",
            summaryDetails(samplePortfolio.summary.copy(access = "Edit", ownerEmail = "sam@example.com")),
        )
    }

    @Test
    fun `a holding's line gives the shares and their price`() {
        assertEquals("1,250 shares at $38.42", holdingDetails(holdings.getValue("XEQT.TO")))
        assertEquals("210.5 shares at $151.07", holdingDetails(holdings.getValue("VFV.TO")))
        assertEquals("1 share at US$112.30", holdingDetails(holdings.getValue("SHOP")))
    }

    @Test
    fun `a holding with no price yet says it is shown at cost, and a property is just a property`() {
        assertEquals("4,000 shares, no price yet: shown at cost", holdingDetails(holdings.getValue("PENNY.V")))
        val home = holdings.getValue("SHOP").copy(assetType = "RealEstate", quantity = BigDecimal("1.0"))
        assertEquals("Property", holdingDetails(home))
    }
}
