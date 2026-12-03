package com.andreschardong.moneymonkey.widget

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.glance.GlanceId
import androidx.glance.GlanceModifier
import androidx.glance.GlanceTheme
import androidx.glance.action.clickable
import androidx.glance.appwidget.GlanceAppWidget
import androidx.glance.appwidget.GlanceAppWidgetReceiver
import androidx.glance.action.actionStartActivity
import androidx.glance.appwidget.appWidgetBackground
import androidx.glance.appwidget.cornerRadius
import androidx.glance.appwidget.provideContent
import androidx.glance.background
import androidx.glance.color.ColorProvider
import androidx.glance.layout.Alignment
import androidx.glance.layout.Column
import androidx.glance.layout.fillMaxSize
import androidx.glance.layout.padding
import androidx.glance.material3.ColorProviders
import androidx.glance.text.FontWeight
import androidx.glance.text.Text
import androidx.glance.text.TextStyle
import com.andreschardong.moneymonkey.MainActivity
import com.andreschardong.moneymonkey.MoneyMonkeyApp
import com.andreschardong.moneymonkey.ui.Tone
import com.andreschardong.moneymonkey.ui.formatMoney
import com.andreschardong.moneymonkey.ui.formatPercent
import com.andreschardong.moneymonkey.ui.formatUpdated
import com.andreschardong.moneymonkey.ui.theme.DarkColors
import com.andreschardong.moneymonkey.ui.theme.DarkMoney
import com.andreschardong.moneymonkey.ui.theme.LightColors
import com.andreschardong.moneymonkey.ui.theme.LightMoney
import com.andreschardong.moneymonkey.ui.toneOf

/** Net worth and today's move on the home screen. Tapping it opens the app. */
class NetWorthWidget : GlanceAppWidget() {

    override suspend fun provideGlance(context: Context, id: GlanceId) {
        val store = (context.applicationContext as MoneyMonkeyApp).container.widget
        provideContent {
            val state by store.state.collectAsState()
            GlanceTheme(colors = WidgetColors) { Content(state) }
        }
    }
}

/** Android's entry point for the widget: it starts the refreshes with the first widget and stops them with the last. */
class NetWorthWidgetReceiver : GlanceAppWidgetReceiver() {
    override val glanceAppWidget: GlanceAppWidget = NetWorthWidget()

    override fun onEnabled(context: Context) {
        super.onEnabled(context)
        // The first of the half-hourly refreshes runs straight away, so the new widget fills in at once.
        WidgetRefresh.schedule(context)
    }

    override fun onDisabled(context: Context) {
        super.onDisabled(context)
        WidgetRefresh.cancel(context)
    }
}

// The app's own palette, following the phone's light or dark theme.
private val WidgetColors = ColorProviders(light = LightColors, dark = DarkColors)
private val Gain = ColorProvider(day = LightMoney.gain, night = DarkMoney.gain)
private val Loss = ColorProvider(day = LightMoney.loss, night = DarkMoney.loss)

@Composable
private fun Content(state: WidgetState) {
    Column(
        modifier = GlanceModifier
            .fillMaxSize()
            .appWidgetBackground()
            .background(GlanceTheme.colors.widgetBackground)
            .cornerRadius(20.dp)
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .clickable(actionStartActivity<MainActivity>()),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when (state) {
            WidgetState.Waiting -> Label("Money Monkey is loading your net worth.")
            WidgetState.SignedOut -> Label("Open Money Monkey and sign in to see your net worth here.")
            is WidgetState.Numbers -> Numbers(state)
        }
    }
}

@Composable
private fun Numbers(numbers: WidgetState.Numbers) {
    Label("Net worth")
    Text(
        formatMoney(numbers.netWorth, numbers.currency),
        style = TextStyle(color = GlanceTheme.colors.onSurface, fontSize = 22.sp, fontWeight = FontWeight.Medium),
        maxLines = 1,
    )
    val change = numbers.dayChange
    if (change != null) {
        val percent = numbers.dayChangePercent?.let { " (${formatPercent(it)})" }.orEmpty()
        Text(
            "${numbers.dayLabel ?: "Today"} ${formatMoney(change, numbers.currency, signed = true)}$percent",
            style = TextStyle(
                color = when (toneOf(change)) {
                    Tone.Gain -> Gain
                    Tone.Loss -> Loss
                    Tone.Flat -> GlanceTheme.colors.onSurfaceVariant
                },
                fontSize = 13.sp,
            ),
            maxLines = 1,
        )
    }
    Text(
        "Updated ${formatUpdated(numbers.updatedAt)}",
        style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 11.sp),
        maxLines = 1,
    )
}

@Composable
private fun Label(text: String) {
    Text(text, style = TextStyle(color = GlanceTheme.colors.onSurfaceVariant, fontSize = 13.sp))
}
