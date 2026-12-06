package com.andreschardong.moneymonkey.ui.account

import android.content.Context
import android.net.Uri
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andreschardong.moneymonkey.BuildConfig
import com.andreschardong.moneymonkey.auth.Session
import com.andreschardong.moneymonkey.data.Passkey
import com.andreschardong.moneymonkey.ui.components.ConfirmDialog
import com.andreschardong.moneymonkey.ui.components.ErrorText
import com.andreschardong.moneymonkey.ui.components.Muted
import com.andreschardong.moneymonkey.ui.components.Panel
import com.andreschardong.moneymonkey.ui.components.Small
import com.andreschardong.moneymonkey.ui.components.TextInput
import com.andreschardong.moneymonkey.ui.formatWhen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import java.io.IOException

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AccountScreen(session: Session.SignedIn, viewModel: AccountViewModel, modifier: Modifier = Modifier) {
    val state by viewModel.state.collectAsStateWithLifecycle()
    val activity = LocalActivity.current
    val context = LocalContext.current.applicationContext
    var removing by remember { mutableStateOf<Passkey?>(null) }
    var confirmEverywhere by remember { mutableStateOf(false) }

    // The file picker answers later, so the file that was asked for is remembered until it does.
    var exportTarget by remember { mutableStateOf<ExportFile?>(null) }
    val saveFile = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("*/*")) { uri ->
        val file = exportTarget
        exportTarget = null
        if (uri != null && file != null) viewModel.export(file) { text -> writeText(context, uri, text) }
    }
    val openFile = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) viewModel.import { readText(context, uri) }
    }

    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 12.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(Modifier.padding(horizontal = 8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Signed in as ${session.email}", style = MaterialTheme.typography.bodyLarge)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = viewModel::signOut) { Text("Sign out") }
                TextButton(onClick = { confirmEverywhere = true }) { Text("Sign out everywhere") }
            }
        }

        Panel(title = "Display") {
            val showGains = !session.hideGains
            Row(
                Modifier
                    .fillMaxWidth()
                    .toggleable(showGains, enabled = !state.savingDisplay, role = Role.Switch, onValueChange = viewModel::setShowGains),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text("Show gains and losses", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Switch(checked = showGains, onCheckedChange = null, enabled = !state.savingDisplay)
            }
            Small(
                "Day changes, returns, and unrealized and realized gains, in green and red, on every screen. Turned off, " +
                    "Money Monkey shows values and prices only. The choice is saved on your account, so your phone and " +
                    "your PC agree.",
                maxLines = 6,
            )
        }

        Panel(title = "Passkeys") {
            Small(
                "A passkey signs you in with your fingerprint, face or screen lock. Add one on each device you use. If " +
                    "you lose them all, the sign-in screen can still email you a link.",
                maxLines = 5,
            )
            val passkeys = state.passkeys
            when {
                passkeys == null -> LinearProgressIndicator(Modifier.fillMaxWidth())
                passkeys.isEmpty() -> Muted("No passkeys yet. You're signing in by email link.")
                else -> for (passkey in passkeys) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(passkey.name, style = MaterialTheme.typography.bodyLarge)
                            Small(
                                "Added ${formatWhen(passkey.createdAt)}" +
                                    if (passkey.backedUp) ", synced by its provider" else ", this device only",
                                maxLines = 2,
                            )
                        }
                        TextButton(onClick = { removing = passkey }, enabled = !state.busy) { Text("Remove") }
                    }
                    HorizontalDivider()
                }
            }
            TextInput(
                state.passkeyName,
                viewModel::onPasskeyNameChange,
                label = "Name for the new passkey (optional)",
                maxLength = 60,
                placeholder = "Pixel phone",
            )
            if (state.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            Button(onClick = { activity?.let(viewModel::addPasskey) }, enabled = !state.busy && activity != null) {
                Text("Add a passkey")
            }
            state.error?.let { ErrorText(it) }
        }

        Panel(title = "Export my data") {
            Small(
                "Everything you entered, for a spreadsheet or for safekeeping. The holdings file is today's valuation of " +
                    "each portfolio; the JSON file is the complete record.",
                maxLines = 5,
            )
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                for (file in ExportFile.entries) {
                    OutlinedButton(
                        onClick = {
                            exportTarget = file
                            saveFile.launch(file.fileName)
                        },
                        enabled = state.exporting == null,
                    ) { Text(if (state.exporting == file) "Saving…" else file.label) }
                }
            }
        }

        Panel(title = "Import") {
            Small(
                "Load a Money Monkey export, the \"Everything (JSON)\" file, into this account. Each portfolio in the " +
                    "file is added as a new portfolio; nothing you already have is changed. Stocks are looked up again, " +
                    "so a large file takes a moment.",
                maxLines = 7,
            )
            if (state.importing) LinearProgressIndicator(Modifier.fillMaxWidth())
            OutlinedButton(onClick = { openFile.launch(arrayOf("application/json", "text/*", "application/octet-stream")) }, enabled = !state.importing) {
                Text(if (state.importing) "Importing…" else "Import a JSON file")
            }
            state.importResult?.let { result ->
                Text(describeImport(result), style = MaterialTheme.typography.bodyMedium)
                for (warning in result.warnings) Small(warning, maxLines = 4)
            }
            state.importError?.let { ErrorText(it) }
        }

        Panel(title = "About") {
            val version = state.version
            Small(
                "App ${BuildConfig.VERSION_NAME}" +
                    (version?.let { v ->
                        ", server ${v.version}" + (v.commit?.let { ", commit $it" } ?: "") +
                            (v.builtAt?.let { ", built ${formatWhen(it)}" } ?: "")
                    } ?: ""),
                maxLines = 3,
            )
            // The server this build talks to, which for a test build is not the live one.
            Small(remember { BuildConfig.SERVER_URL.toHttpUrl().host })
            Small("Source and licence: github.com/andreschardong/money-monkey", maxLines = 2)
        }
    }

    removing?.let { passkey ->
        ConfirmDialog(
            title = "Remove ${passkey.name}?",
            message = if ((state.passkeys?.size ?: 0) <= 1) {
                "This is your only passkey. You can still sign in with an email link, and add a passkey again afterwards."
            } else {
                "The device that holds this passkey will no longer sign you in."
            },
            confirm = "Remove passkey",
            onConfirm = {
                removing = null
                viewModel.removePasskey(passkey)
            },
            onDismiss = { removing = null },
        )
    }
    if (confirmEverywhere) {
        ConfirmDialog(
            title = "Sign out everywhere?",
            message = "Every device signed in to this account, including this one, will need to sign in again. Passkeys stay registered.",
            confirm = "Sign out everywhere",
            onConfirm = {
                confirmEverywhere = false
                viewModel.signOutEverywhere()
            },
            onDismiss = { confirmEverywhere = false },
            destructive = false,
        )
    }
}

private suspend fun writeText(context: Context, uri: Uri, text: String) = withContext(Dispatchers.IO) {
    val stream = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("The file could not be opened.")
    stream.use { it.write(text.toByteArray(Charsets.UTF_8)) }
}

private suspend fun readText(context: Context, uri: Uri): String = withContext(Dispatchers.IO) {
    val stream = context.contentResolver.openInputStream(uri) ?: throw IOException("The file could not be opened.")
    stream.use { it.readBytes().toString(Charsets.UTF_8) }
}
