@file:OptIn(ExperimentalMaterial3Api::class)

package com.andreschardong.moneymonkey.ui.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.andreschardong.moneymonkey.ui.LoadState

/**
 * The frame of a data screen: a spinner while the first load runs, the reason with a way to try again when it
 * fails, and otherwise [content], which can be pulled down to load again. A reload that fails leaves the old
 * numbers in place and says so above them.
 */
@Composable
fun <T> LoadedBox(
    state: LoadState<T>,
    onReload: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable (T) -> Unit,
) {
    when (state) {
        LoadState.Loading ->
            Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) { CircularProgressIndicator() }

        is LoadState.Failed ->
            Column(modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Text(state.message)
                Button(onClick = onReload) { Text("Try again") }
            }

        is LoadState.Loaded ->
            PullToRefreshBox(isRefreshing = state.refreshing, onRefresh = onReload, modifier = modifier.fillMaxSize()) {
                Column(Modifier.fillMaxSize()) {
                    state.refreshError?.let { Notice("Not updated. $it", Modifier.padding(horizontal = 20.dp, vertical = 8.dp)) }
                    content(state.value)
                }
            }
    }
}

/** Something to know about the numbers below, such as a missing price. Screen readers announce it when it appears. */
@Composable
fun Notice(text: String, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.fillMaxWidth().semantics { liveRegion = LiveRegionMode.Polite },
        color = MaterialTheme.colorScheme.secondaryContainer,
        contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
        shape = MaterialTheme.shapes.small,
    ) {
        Text(text, Modifier.padding(horizontal = 12.dp, vertical = 10.dp), style = MaterialTheme.typography.bodyMedium)
    }
}

/** The title of a section of a list. */
@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier) {
    Text(
        text,
        modifier = modifier.semantics { heading() },
        style = MaterialTheme.typography.titleSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
    )
}
