package com.andreschardong.moneymonkey.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.andreschardong.moneymonkey.data.ApiException
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.io.IOException

/** A screen's whole situation as one value: a `when` over it must handle loading, failure and success. */
sealed interface LoadState<out T> {
    data object Loading : LoadState<Nothing>

    data class Failed(val message: String) : LoadState<Nothing>

    /**
     * [refreshing] while newer numbers are on their way; [refreshError] when that reload failed and [value] is
     * what was on screen before it.
     */
    data class Loaded<T>(val value: T, val refreshing: Boolean = false, val refreshError: String? = null) : LoadState<T>
}

/** The sentence to show when a request fails; anything that is not about the server is a bug and goes on up. */
fun failureMessage(e: Exception): String = when (e) {
    is ApiException -> e.message ?: "The server refused the request."
    is IOException -> "Money Monkey can't reach its server. Check the connection and try again."
    else -> throw e
}

/**
 * Runs a request and returns its answer, or null after handing [onError] the sentence to show. For the save and
 * delete buttons, where a failure is said on the screen rather than replacing it.
 */
suspend fun <T> attempt(onError: (String) -> Unit, request: suspend () -> T): T? =
    try {
        request()
    } catch (e: ApiException) {
        onError(failureMessage(e))
        null
    } catch (e: IOException) {
        onError(failureMessage(e))
        null
    }

/**
 * The pattern every data screen follows. The state lives in a [MutableStateFlow] only this class changes; the
 * screen reads the [StateFlow] and redraws when it changes. Work runs in [viewModelScope], so it stops when the
 * screen goes away for good and survives rotating the phone.
 *
 * A subclass says what to [fetch] and calls [load] from its own `init`, once its properties are set. [changes]
 * counts what has been saved to the server from anywhere in the app (ApiClient.writes): numbers read before the
 * latest change are read again when the screen comes back into view.
 */
abstract class LoadingViewModel<T>(
    private val changes: StateFlow<Int>? = null,
    private val now: () -> Long = System::currentTimeMillis,
) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<T>>(LoadState.Loading)
    val state: StateFlow<LoadState<T>> = _state.asStateFlow()

    private var job: Job? = null
    private var loadedAt = 0L
    private var loadedAtChange = 0

    protected abstract suspend fun fetch(): T

    /** Loads again, keeping the current numbers on screen while it does. A load still under way is dropped. */
    fun load() {
        val shown = _state.value as? LoadState.Loaded
        _state.value = shown?.copy(refreshing = true, refreshError = null) ?: LoadState.Loading
        job?.cancel()
        job = viewModelScope.launch {
            val change = changes?.value ?: 0
            _state.value = try {
                LoadState.Loaded(fetch()).also {
                    loadedAt = now()
                    loadedAtChange = change
                }
            } catch (e: ApiException) {
                failed(shown, failureMessage(e))
            } catch (e: IOException) {
                failed(shown, failureMessage(e))
            }
        }
    }

    /**
     * Called when the screen comes back into view: numbers older than a few minutes, or read before something
     * was saved, are loaded again.
     */
    fun refreshIfStale() {
        val shown = _state.value as? LoadState.Loaded ?: return
        if (shown.refreshing) return
        val changed = changes != null && changes.value != loadedAtChange
        if (changed || now() - loadedAt >= STALE_AFTER_MS) load()
    }

    /** Changes what is on screen without asking the server, for an answer that already holds the new value. */
    protected fun show(transform: (T) -> T) {
        val shown = _state.value as? LoadState.Loaded ?: return
        _state.value = shown.copy(value = transform(shown.value))
    }

    private fun failed(shown: LoadState.Loaded<T>?, message: String): LoadState<T> =
        shown?.copy(refreshing = false, refreshError = message) ?: LoadState.Failed(message)

    private companion object {
        const val STALE_AFTER_MS = 5 * 60 * 1000L
    }
}
