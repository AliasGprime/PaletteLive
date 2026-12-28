package io.github.aliasgprime.palettelive.ui.screens

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import io.github.aliasgprime.palettelive.R
import io.github.aliasgprime.palettelive.live.SIMULATION_SPEEDS
import io.github.aliasgprime.palettelive.live.Simulator
import io.github.aliasgprime.palettelive.model.GamePhase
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
    val focus = LocalFocusManager.current
    var typed by rememberSaveable { mutableStateOf("${settings.simulatorSpeed}") }
    val speed = typed.toIntOrNull()?.takeIf { it in SIMULATION_SPEEDS }
    var refused by rememberSaveable { mutableStateOf(true) }
    // L'état vient de la simulation elle-même : quitter cette page ne le fait pas oublier.
    val running by container.repository.simulation.collectAsStateWithLifecycle()
    val over = simulatedGame()?.phase == GamePhase.FINAL
    var message by rememberSaveable { mutableStateOf<Int?>(null) }
    var loading by remember { mutableStateOf(false) }

    Column {
        SectionTitle(stringResource(R.string.simulator))
        Panel {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.simulator_detail))
                OutlinedTextField(
                    typed,
                    { text -> typed = text.filter(Char::isDigit).take(3) },
                    Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.simulator_speed)) },
                    prefix = { Text("×") },
                    supportingText = {
                        Text(
                            if (speed == null) {
                                stringResource(R.string.simulator_speed_range, SIMULATION_SPEEDS.first, SIMULATION_SPEEDS.last)
                            } else {
                                duration(TYPICAL_SECONDS / speed)
                            },
                        )
                    },
                    isError = speed == null,
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number, imeAction = ImeAction.Done),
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
                running?.let { Text(if (over) stringResource(R.string.simulator_over) else stringResource(R.string.simulator_running, it.speed), style = MaterialTheme.typography.titleMedium) }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(enabled = !loading && speed != null, onClick = {
                        val chosen = speed ?: return@Button
                        focus.clearFocus()
                        loading = true
                        message = null
                        scope.launch {
                            when (Simulator.start(context.applicationContext, chosen, refused)) {
                                is Simulator.Result.Started -> {}
                                Simulator.Result.Unavailable -> message = R.string.simulator_unavailable
                                Simulator.Result.LiveGame -> message = R.string.simulator_live_game
                            }
                            loading = false
                        }
                    }) { Text(stringResource(if (running == null) R.string.simulator_start else R.string.simulator_restart)) }
                    running?.let { run ->
                        OutlinedButton(onClick = { navigator.game(run.gameId) }) { Text(stringResource(R.string.simulator_watch)) }
                        OutlinedButton(onClick = { Simulator.stop(context.applicationContext) }) { Text(stringResource(if (over) R.string.simulator_remove else R.string.simulator_stop)) }
                    }
                }
            }
        }
    }
}

/** Trois périodes et deux entractes simulés. */
private const val TYPICAL_SECONDS = 4_260

@Composable
private fun duration(seconds: Int): String =
    if (seconds < 100) stringResource(R.string.simulator_lasts_seconds, seconds)
    else stringResource(R.string.simulator_lasts_minutes, (seconds + 30) / 60)
