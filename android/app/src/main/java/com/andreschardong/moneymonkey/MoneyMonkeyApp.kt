package com.andreschardong.moneymonkey

import android.app.Application
import com.andreschardong.moneymonkey.auth.Session
import com.andreschardong.moneymonkey.widget.WidgetRefresh
import com.andreschardong.moneymonkey.widget.WidgetState
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class MoneyMonkeyApp : Application() {
    lateinit var container: AppContainer
        private set

    /** Work that belongs to the app rather than to a screen. */
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    override fun onCreate() {
        super.onCreate()
        container = AppContainer(this)

        // The home-screen widget follows the session: signing out empties it at once, signing in fills it.
        scope.launch {
            container.auth.session.collect { session ->
                when (session) {
                    Session.Unknown -> Unit
                    Session.SignedOut -> {
                        container.widget.save(WidgetState.SignedOut)
                        WidgetRefresh.redraw(this@MoneyMonkeyApp)
                    }
                    is Session.SignedIn -> WidgetRefresh.now(this@MoneyMonkeyApp)
                }
            }
        }
    }
}
