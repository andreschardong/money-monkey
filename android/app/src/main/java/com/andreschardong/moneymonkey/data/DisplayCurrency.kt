package com.andreschardong.moneymonkey.data

import android.content.Context

/** The currencies the overview can be shown in, as on the website. */
val DISPLAY_CURRENCIES = listOf("CAD", "USD", "EUR")

/** The currency the overview is shown in, remembered between app starts. */
interface DisplayCurrency {
    var code: String
}

class PreferencesDisplayCurrency(context: Context) : DisplayCurrency {
    private val prefs = context.getSharedPreferences("display", Context.MODE_PRIVATE)

    override var code: String
        get() = prefs.getString(KEY, null)?.takeIf { it in DISPLAY_CURRENCIES } ?: DISPLAY_CURRENCIES.first()
        set(value) {
            prefs.edit().putString(KEY, value).apply()
        }

    private companion object {
        const val KEY = "currency"
    }
}
