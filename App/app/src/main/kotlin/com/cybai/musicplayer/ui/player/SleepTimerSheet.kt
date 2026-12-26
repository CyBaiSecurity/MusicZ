package com.cybai.musicplayer.ui.player

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.cybai.musicplayer.playback.MusicController
import com.cybai.musicplayer.ui.components.formatDuration
import kotlinx.coroutines.delay

/** Time left such as "14:32", updated every second, or null when the timer is off. */
@Composable
internal fun sleepTimeLeft(controller: MusicController): String? {
    val endsAt by controller.sleepTimerEndsAt.collectAsState()
    val left by produceState(endsAt?.minus(System.currentTimeMillis()), endsAt) {
        while (true) {
            value = endsAt?.minus(System.currentTimeMillis())
            if (value == null) break
            delay(1000)
        }
    }
    return left?.takeIf { endsAt != null && it > 0 }?.let(::formatDuration)
}

@Composable
internal fun SleepTimerSheet(visible: Boolean, controller: MusicController, onDismiss: () -> Unit, showMessage: (String) -> Unit) {
    val left = if (visible) sleepTimeLeft(controller) else null
    PlayerSheet(
        visible, "Sleep timer", onDismiss,
        subtitle = if (left != null) "Music stops in $left" else "Stop the music after"
    ) {
        Column(Modifier.verticalScroll(rememberScrollState()).navigationBarsPadding().padding(bottom = 12.dp)) {
            listOf(15, 30, 45, 60).forEach { minutes ->
                TimerOption("$minutes minutes") {
                    controller.setSleepTimer(minutes * 60_000L)
                    showMessage("Music stops in $minutes minutes")
                    onDismiss()
                }
            }
            if (left != null) {
                TimerOption("Turn off timer", MaterialTheme.colorScheme.primary) {
                    controller.setSleepTimer(null)
                    showMessage("Sleep timer off")
                    onDismiss()
                }
            }
        }
    }
}

@Composable
private fun TimerOption(text: String, color: Color = Color.Unspecified, onClick: () -> Unit) {
    Text(
        text,
        Modifier.fillMaxWidth().clickable(role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp).wrapContentHeight().padding(horizontal = 20.dp, vertical = 8.dp),
        color = color, style = MaterialTheme.typography.bodyLarge
    )
}
