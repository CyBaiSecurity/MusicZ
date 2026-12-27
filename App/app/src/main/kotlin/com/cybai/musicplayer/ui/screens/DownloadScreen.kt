package com.cybai.musicplayer.ui.screens

import com.cybai.musicplayer.ui.components.songCountLabel
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material.icons.filled.LibraryMusic
import androidx.activity.compose.rememberLauncherForActivityResult
import android.content.ActivityNotFoundException
import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ContentPaste
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Error
import androidx.compose.material3.Button
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.work.WorkInfo
import com.cybai.musicplayer.ui.AppActions
import com.cybai.musicplayer.ui.MainViewModel
import com.cybai.musicplayer.worker.DownloadWorker
import com.cybai.musicplayer.worker.SongLink
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DownloadScreen(viewModel: MainViewModel, actions: AppActions) {
    val status by viewModel.downloadStatus.collectAsState()
    var text by rememberSaveable { mutableStateOf("") }
    var requestedUrl by rememberSaveable { mutableStateOf<String?>(null) }
    var problem by rememberSaveable { mutableStateOf<String?>(null) }
    var savedTitle by rememberSaveable { mutableStateOf<String?>(null) }
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current
    val focusManager = LocalFocusManager.current
    // Covers the gap between the tap and the first status, so a double tap cannot start twice.
    var starting by remember { mutableStateOf(false) }
    val busy = starting || status?.state?.isFinished == false
    LaunchedEffect(status?.id) { starting = false }
    LaunchedEffect(starting) {
        if (starting) {
            delay(5_000)
            starting = false
        }
    }

    fun edit(value: String) {
        text = value
        problem = null
        savedTitle = null
    }

    fun add(input: String, whileBusy: Boolean = false) {
        if ((busy && !whileBusy) || input.isBlank()) return
        problem = null
        savedTitle = null
        val url = SongLink.find(input)
        when {
            url == null -> problem = "That is not a link. Copy a song link and paste it here."
            !SongLink.isSingleSong(url) -> problem = "That link is not a single song. Open one song and copy its link."
            else -> {
                val saved = SongLink.findSaved(url, viewModel.allSongs.value)
                when {
                    saved != null -> savedTitle = saved.title
                    !checkConnectivity(context) -> problem = "You are offline. Connect to the internet and try again."
                    else -> {
                        requestedUrl = url
                        starting = true
                        focusManager.clearFocus()
                        viewModel.downloadSong(url)
                    }
                }
            }
        }
    }

    // Sharing a song to MusicZ is asking for it, so it starts at once, or after the one that is being added.
    val sharedText by viewModel.sharedText.collectAsState()
    LaunchedEffect(sharedText) {
        sharedText?.let {
            edit(SongLink.find(it) ?: it)
            add(it, whileBusy = true)
            viewModel.share(null)
        }
    }

    // Ready for the next link, unless the user already started on one.
    LaunchedEffect(status?.id, status?.state) {
        if (status?.state == WorkInfo.State.SUCCEEDED && requestedUrl != null && SongLink.find(text) == requestedUrl) text = ""
    }

    Scaffold(
        contentWindowInsets = WindowInsets(0),
        topBar = {
            TopAppBar(
                title = { Text("Add music") },
                navigationIcon = {
                    IconButton(onClick = actions::back) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).imePadding().verticalScroll(rememberScrollState()).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                "Paste a link to save a song on this phone, or share a song to MusicZ from another app.",
                style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            OutlinedTextField(
                value = text,
                onValueChange = ::edit,
                label = { Text("Song link") },
                singleLine = true,
                isError = problem != null,
                shape = MaterialTheme.shapes.medium,
                trailingIcon = if (text.isNotEmpty()) {
                    { IconButton(onClick = { edit("") }) { Icon(Icons.Default.Close, contentDescription = "Clear link") } }
                } else null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, autoCorrect = false, imeAction = ImeAction.Go),
                keyboardActions = KeyboardActions(onGo = { add(text) }),
                modifier = Modifier.fillMaxWidth()
            )

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                FilledTonalButton(
                    onClick = {
                        val copied = clipboard.getText()?.text?.trim().orEmpty()
                        if (copied.isEmpty()) problem = "Nothing to paste. Copy a song link first."
                        else edit(SongLink.find(copied) ?: copied)
                    },
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.ContentPaste, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Paste")
                }
                Button(
                    onClick = { add(text) },
                    enabled = text.isNotBlank() && !busy,
                    modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                ) {
                    Icon(Icons.Default.Download, contentDescription = null, modifier = Modifier.size(20.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Add")
                }
            }

            val saved = savedTitle
            val currentProblem = problem
            when {
                currentProblem != null -> ErrorMessage(currentProblem)
                saved != null -> StatusMessage("Already in your songs: $saved", MaterialTheme.colorScheme.primary)
                starting -> DownloadProgress("Starting", null)
                else -> status?.let { info -> DownloadStatus(info, onRetry = requestedUrl?.let { url -> { add(url) } }) }
            }

            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            ImportSongs(viewModel)
        }
    }
}

/** Copies songs that are already on the phone, so nothing has to be downloaded again. */
@Composable
private fun ImportSongs(viewModel: MainViewModel) {
    val status by viewModel.importStatus.collectAsState()
    var noPicker by remember { mutableStateOf(false) }
    val picker = rememberLauncherForActivityResult(PickSongs()) { viewModel.importSongs(it) }
    val running = status?.isRunning == true
    Text(
        "Already have songs on this phone? Choose the files, and MusicZ keeps its own copy.",
        style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    FilledTonalButton(
        onClick = {
            try {
                picker.launch(arrayOf("audio/*", "application/ogg"))
            } catch (e: ActivityNotFoundException) {
                noPicker = true
            }
        },
        enabled = !running, modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp)
    ) {
        Icon(Icons.Default.LibraryMusic, contentDescription = null, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(8.dp))
        Text("Add songs from this phone")
    }
    val shown = status
    when {
        noPicker -> ErrorMessage("This phone has no app for choosing files.")
        shown == null -> Unit
        shown.isRunning -> DownloadProgress("Adding ${shown.done + 1} of ${shown.total}", shown.done.toFloat() / shown.total)
        else -> {
            val text = listOfNotNull(
                "Added ${songCountLabel(shown.added)}",
                shown.alreadyThere.takeIf { it > 0 }?.let { "$it already here" }
            ).joinToString(", ")
            if (shown.added + shown.alreadyThere > 0) StatusMessage(text, MaterialTheme.colorScheme.primary)
            if (shown.failed > 0) ErrorMessage("${songCountLabel(shown.failed)} could not be copied. Check the free space and try again.")
        }
    }
}

@Composable
private fun DownloadStatus(info: WorkInfo, onRetry: (() -> Unit)?) {
    when (info.state) {
        WorkInfo.State.ENQUEUED, WorkInfo.State.BLOCKED -> DownloadProgress("Starting", null)

        WorkInfo.State.RUNNING -> {
            val percent = info.progress.getInt(DownloadWorker.KEY_PROGRESS, 0)
            when {
                percent <= 0 -> DownloadProgress("Finding the song", null)
                percent >= 100 -> DownloadProgress("Almost done", null)
                else -> DownloadProgress("Downloading $percent%", percent / 100f)
            }
        }

        WorkInfo.State.SUCCEEDED -> {
            val title = info.outputData.getString(DownloadWorker.KEY_TITLE).orEmpty()
            val alreadySaved = info.outputData.getBoolean(DownloadWorker.KEY_ALREADY_SAVED, false)
            StatusMessage(if (alreadySaved) "Already in your songs: $title" else "Added $title", MaterialTheme.colorScheme.primary)
        }

        WorkInfo.State.FAILED -> Column {
            ErrorMessage(info.outputData.getString(DownloadWorker.KEY_ERROR) ?: "The song could not be added.")
            if (onRetry != null) {
                TextButton(onClick = onRetry, modifier = Modifier.heightIn(min = 48.dp)) { Text("Try again") }
            }
        }

        WorkInfo.State.CANCELLED -> Unit
    }
}

@Composable
private fun DownloadProgress(label: String, fraction: Float?) {
    Column(Modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium)
        if (fraction == null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
        } else {
            val animated by animateFloatAsState(fraction, label = "downloadProgress")
            LinearProgressIndicator(progress = { animated }, modifier = Modifier.fillMaxWidth())
        }
    }
}

@Composable
fun ErrorMessage(message: String) {
    IconMessage(message, MaterialTheme.colorScheme.error) {
        Icon(Icons.Default.Error, contentDescription = null, tint = MaterialTheme.colorScheme.error)
    }
}

@Composable
fun StatusMessage(message: String, color: Color) {
    IconMessage(message, color) { Icon(Icons.Default.CheckCircle, contentDescription = null, tint = color) }
}

@Composable
private fun IconMessage(message: String, color: Color, icon: @Composable () -> Unit) {
    Row(
        Modifier.fillMaxWidth().semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
        verticalAlignment = Alignment.CenterVertically
    ) {
        icon()
        Spacer(Modifier.width(12.dp))
        Text(message, color = color, style = MaterialTheme.typography.bodyMedium)
    }
}

fun checkConnectivity(context: Context): Boolean {
    val cm = context.getSystemService(ConnectivityManager::class.java)
    val network = cm.activeNetwork ?: return false
    val capabilities = cm.getNetworkCapabilities(network) ?: return false
    return capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}
