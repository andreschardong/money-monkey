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

/**
 * The pattern every data screen follows. The state lives in a [MutableStateFlow] only this class changes; the
 * screen reads the [StateFlow] and redraws when it changes. Work runs in [viewModelScope], so it stops when the
 * screen goes away for good and survives rotating the phone.
 *
 * A subclass says what to [fetch] and calls [load] from its own `init`, once its properties are set.
 */
abstract class LoadingViewModel<T>(private val now: () -> Long) : ViewModel() {
    private val _state = MutableStateFlow<LoadState<T>>(LoadState.Loading)
    val state: StateFlow<LoadState<T>> = _state.asStateFlow()

    private var job: Job? = null
    private var loadedAt = 0L

    protected abstract suspend fun fetch(): T

    /** Loads again, keeping the current numbers on screen while it does. A load still under way is dropped. */
    fun load() {
        val shown = _state.value as? LoadState.Loaded
        _state.value = shown?.copy(refreshing = true, refreshError = null) ?: LoadState.Loading
        job?.cancel()
        job = viewModelScope.launch {
            _state.value = try {
                LoadState.Loaded(fetch()).also { loadedAt = now() }
            } catch (e: ApiException) {
                failed(shown, e.message ?: "The server refused the request.")
            } catch (e: IOException) {
                failed(shown, "Money Monkey can't reach its server. Check the connection and try again.")
            }
        }
    }

    /** Called when the screen comes back into view: numbers older than a few minutes are loaded again. */
    fun refreshIfStale() {
        val shown = _state.value as? LoadState.Loaded ?: return
        if (!shown.refreshing && now() - loadedAt >= STALE_AFTER_MS) load()
    }

    private fun failed(shown: LoadState.Loaded<T>?, message: String): LoadState<T> =
        shown?.copy(refreshing = false, refreshError = message) ?: LoadState.Failed(message)

    private companion object {
        const val STALE_AFTER_MS = 5 * 60 * 1000L
    }
}
