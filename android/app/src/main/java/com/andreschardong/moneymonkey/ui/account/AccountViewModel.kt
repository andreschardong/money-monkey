package com.andreschardong.moneymonkey.ui.account

import android.app.Activity
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.auth.AuthException
import com.andreschardong.moneymonkey.auth.AuthRepository
import com.andreschardong.moneymonkey.data.ApiClient
import com.andreschardong.moneymonkey.data.ApiJson
import com.andreschardong.moneymonkey.data.ImportResult
import com.andreschardong.moneymonkey.data.Passkey
import com.andreschardong.moneymonkey.data.Version
import com.andreschardong.moneymonkey.ui.attempt
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.receiveAsFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import java.io.IOException

/** The files the account can be exported to. [fileName] is what the file picker suggests. */
enum class ExportFile(val label: String, val fileName: String, val mimeType: String) {
    Transactions("Transactions (CSV)", "money-monkey-transactions.csv", "text/csv"),
    Cash("Cash balances (CSV)", "money-monkey-cash.csv", "text/csv"),
    Holdings("Holdings today (CSV)", "money-monkey-holdings.csv", "text/csv"),
    Everything("Everything (JSON)", "money-monkey-export.json", "application/json"),
}

/** Whether [text] is a Money Monkey export: a JSON object with a list of portfolios. */
internal fun isExport(text: String): Boolean =
    (runCatching { ApiJson.parseToJsonElement(text) }.getOrNull() as? JsonObject)?.get("portfolios") is JsonArray

/** "Added 2 portfolios with 37 transactions and 1 cash balance." */
internal fun describeImport(r: ImportResult): String =
    "Added ${r.portfolios} ${if (r.portfolios == 1) "portfolio" else "portfolios"} with ${r.transactions} " +
        "${if (r.transactions == 1) "transaction" else "transactions"} and ${r.cashBalances} cash " +
        "${if (r.cashBalances == 1) "balance" else "balances"}."

/** The account page: how numbers are shown, passkeys, taking the data out and bringing it in, signing out. */
class AccountViewModel(private val auth: AuthRepository, private val api: ApiClient) : ViewModel() {

    data class UiState(
        /** Null until the list has loaded. */
        val passkeys: List<Passkey>? = null,
        val passkeyName: String = "",
        /** A passkey is being added or removed. */
        val busy: Boolean = false,
        val error: String? = null,
        val savingDisplay: Boolean = false,
        val exporting: ExportFile? = null,
        val importing: Boolean = false,
        val importResult: ImportResult? = null,
        val importError: String? = null,
        val version: Version? = null,
    )

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private val _messages = Channel<String>(Channel.BUFFERED)

    /** Sentences to say once, such as "Passkey added." */
    val messages: Flow<String> = _messages.receiveAsFlow()

    init {
        viewModelScope.launch {
            runCatching { api.version() }.onSuccess { version -> _state.update { it.copy(version = version) } }
        }
        viewModelScope.launch {
            val passkeys = attempt(::fail) { auth.passkeys() }
            _state.update { it.copy(passkeys = passkeys ?: emptyList()) }
        }
    }

    fun setShowGains(show: Boolean) {
        if (_state.value.savingDisplay) return
        viewModelScope.launch {
            _state.update { it.copy(savingDisplay = true) }
            val saved = attempt(::say) { auth.setHideGains(!show) }
            if (saved != null) say(if (show) "Gains and losses are shown again." else "Gains and losses are hidden on every page.")
            _state.update { it.copy(savingDisplay = false) }
        }
    }

    fun onPasskeyNameChange(name: String) = _state.update { it.copy(passkeyName = name.take(60)) }

    fun addPasskey(activity: Activity) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            try {
                val passkeys = attempt(::fail) { auth.addPasskey(activity, _state.value.passkeyName) }
                if (passkeys != null) {
                    _state.update { it.copy(passkeys = passkeys, passkeyName = "") }
                    say("Passkey added.")
                }
            } catch (e: AuthException) {
                fail(e.message ?: "The passkey was not created.")
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun removePasskey(passkey: Passkey) {
        if (_state.value.busy) return
        viewModelScope.launch {
            _state.update { it.copy(busy = true, error = null) }
            val passkeys = attempt(::say) { auth.removePasskey(passkey.id) }
            if (passkeys != null) say("Passkey removed.")
            _state.update { it.copy(busy = false, passkeys = passkeys ?: it.passkeys) }
        }
    }

    /** Reads [file] from the server and hands its text to [write], which puts it where the person chose. */
    fun export(file: ExportFile, write: suspend (String) -> Unit) {
        if (_state.value.exporting != null) return
        viewModelScope.launch {
            _state.update { it.copy(exporting = file) }
            val saved = attempt(::say) {
                val text = if (file == ExportFile.Everything) api.export() else api.exportCsv(file.name.lowercase())
                try {
                    write(text)
                    true
                } catch (e: IOException) {
                    // Not the server this time: the place that was picked would not take the file.
                    say("The file could not be saved there.")
                    false
                }
            }
            if (saved == true) say("Saved ${file.fileName}.")
            _state.update { it.copy(exporting = null) }
        }
    }

    /** Loads an "Everything (JSON)" export into the account; [read] gets the text of the file that was picked. */
    fun import(read: suspend () -> String) {
        if (_state.value.importing) return
        viewModelScope.launch {
            _state.update { it.copy(importing = true, importResult = null, importError = null) }
            val failed = { message: String -> _state.update { it.copy(importError = message) } }
            val result = attempt(failed) {
                val text = try {
                    read()
                } catch (e: IOException) {
                    null
                }
                if (text == null || !isExport(text)) {
                    failed("That is not a Money Monkey export. Save \"Everything (JSON)\" from this page and import that file.")
                    null
                } else {
                    api.import(text)
                }
            }
            if (result != null) say("Imported ${result.portfolios} ${if (result.portfolios == 1) "portfolio" else "portfolios"}.")
            _state.update { it.copy(importing = false, importResult = result) }
        }
    }

    fun signOut() {
        viewModelScope.launch { auth.signOut() }
    }

    fun signOutEverywhere() {
        viewModelScope.launch { attempt(::say) { auth.signOutEverywhere() } }
    }

    private fun say(message: String) {
        _messages.trySend(message)
    }

    private fun fail(message: String) = _state.update { it.copy(error = message) }
}
