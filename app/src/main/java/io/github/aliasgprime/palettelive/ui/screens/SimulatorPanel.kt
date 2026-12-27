package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.live.Simulator
import io.github.aliasgprime.palettelive.ui.*
import io.github.aliasgprime.palettelive.ui.components.*
import kotlinx.coroutines.launch

@Composable
fun SimulatorPanel() {
    val container = LocalContainer.current
    val settings = LocalSettings.current
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var speed by rememberSaveable { mutableIntStateOf(60) }
    var refused by rememberSaveable { mutableStateOf(true) }
    var running by rememberSaveable { mutableStateOf<Long?>(null) }
    var message by rememberSaveable { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(false) }

    Column {
        SectionTitle(stringResource(R.string.simulator))
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.simulator_detail))
                Text(stringResource(R.string.simulator_speed), style = MaterialTheme.typography.titleMedium)
                ChoiceRow(
                    listOf(30, 60, 120).map { it to stringResource(R.string.simulator_speed_value, it) },
                    speed,
                    { speed = it },
                )
            }
            SwitchRow(
                stringResource(R.string.simulator_refused),
                refused,
                { refused = it },
                stringResource(R.string.simulator_refused_detail),
            )
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                if (!settings.alertsEnabled) Text(stringResource(R.string.simulator_alerts_off))
                message?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !loading, onClick = {
                        loading = true
                        message = null
                        scope.launch {
                            when (val result = Simulator.start(context.applicationContext, speed, refused)) {
                                is Simulator.Result.Started -> running = result.gameId
                                Simulator.Result.Unavailable -> message = R.string.simulator_unavailable
                                Simulator.Result.LiveGame -> message = R.string.simulator_live_game
                            }
                            loading = false
                        }
                    }) { Text(stringResource(R.string.simulator_start)) }
                    running?.let { id ->
                        OutlinedButton(onClick = { navigator.game(id) }) { Text(stringResource(R.string.simulator_watch)) }
                        TextButton(onClick = {
                            Simulator.stop(context.applicationContext)
                            running = null
                        }) { Text(stringResource(R.string.simulator_stop)) }
                    }
                }
            }
        }
    }
}
