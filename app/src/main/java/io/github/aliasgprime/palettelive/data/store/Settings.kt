package io.github.aliasgprime.palettelive.data.store

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import java.io.IOException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

enum class ThemeMode { SYSTEM, LIGHT, DARK }

data class Settings(
    /** Activé quand l'utilisateur accepte les alertes; aucun suivi en arrière-plan avant. */
    val alertsEnabled: Boolean = false,
    /** L'invitation de l'accueil a été écartée. */
    val alertsDismissed: Boolean = false,
    val reminder: Boolean = true,
    val reminderMinutes: Int = 30,
    val gameStart: Boolean = true,
    val myGoals: Boolean = true,
    val opponentGoals: Boolean = true,
    val finalResult: Boolean = true,
    val spoilerDelaySeconds: Int = 0,
    val hideScores: Boolean = false,
    /** Les matchs commencés avant ce moment ne sont pas masqués. */
    val revealedBefore: Long = 0,
    val revealedGames: Set<Long> = emptySet(),
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val images: Boolean = true,
    /** Dernier match rappelé, pour ne jamais rappeler deux fois le même. */
    val lastReminder: String? = null,
    /** Match dont l'utilisateur a arrêté le suivi. */
    val stoppedGame: Long = 0,
    val lastUpdateCheck: Long = 0,
    val updateVersion: String? = null,
    val updateUrl: String? = null,
) {
    /** Au moins une alerte exige de suivre le match en direct. */
    val wantsLiveTracking get() = alertsEnabled && (gameStart || myGoals || opponentGoals || finalResult)

    fun hides(gameId: Long, startMillis: Long): Boolean =
        hideScores && startMillis >= revealedBefore && gameId !in revealedGames
}

private val Context.dataStore: DataStore<Preferences> by preferencesDataStore("reglages")

class SettingsStore(context: Context) {
    private val store = context.applicationContext.dataStore

    val flow: Flow<Settings> = store.data
        .catch { if (it is IOException) emit(emptyPreferences()) else throw it }
        .map(::read)
        .distinctUntilChanged()

    suspend fun current(): Settings = flow.first()

    private fun read(p: Preferences): Settings {
        val d = Settings()
        return Settings(
            alertsEnabled = p[ALERTS] ?: d.alertsEnabled,
            alertsDismissed = p[ALERTS_DISMISSED] ?: d.alertsDismissed,
            reminder = p[REMINDER] ?: d.reminder,
            reminderMinutes = p[REMINDER_MINUTES] ?: d.reminderMinutes,
            gameStart = p[GAME_START] ?: d.gameStart,
            myGoals = p[MY_GOALS] ?: d.myGoals,
            opponentGoals = p[OPPONENT_GOALS] ?: d.opponentGoals,
            finalResult = p[FINAL_RESULT] ?: d.finalResult,
            spoilerDelaySeconds = p[SPOILER_DELAY] ?: d.spoilerDelaySeconds,
            hideScores = p[HIDE_SCORES] ?: d.hideScores,
            revealedBefore = p[REVEALED_BEFORE] ?: d.revealedBefore,
            revealedGames = p[REVEALED_GAMES].orEmpty().mapNotNull(String::toLongOrNull).toSet(),
            theme = p[THEME]?.let { t -> ThemeMode.entries.firstOrNull { it.name == t } } ?: d.theme,
            images = p[IMAGES] ?: d.images,
            lastReminder = p[LAST_REMINDER],
            stoppedGame = p[STOPPED_GAME] ?: d.stoppedGame,
            lastUpdateCheck = p[LAST_UPDATE_CHECK] ?: d.lastUpdateCheck,
            updateVersion = p[UPDATE_VERSION],
            updateUrl = p[UPDATE_URL],
        )
    }

    suspend fun setAlertsEnabled(v: Boolean) = store.edit { it[ALERTS] = v }.let {}
    suspend fun dismissAlerts() = store.edit { it[ALERTS_DISMISSED] = true }.let {}
    suspend fun setReminder(v: Boolean) = store.edit { it[REMINDER] = v }.let {}
    suspend fun setReminderMinutes(v: Int) = store.edit { it[REMINDER_MINUTES] = v }.let {}
    suspend fun setGameStart(v: Boolean) = store.edit { it[GAME_START] = v }.let {}
    suspend fun setMyGoals(v: Boolean) = store.edit { it[MY_GOALS] = v }.let {}
    suspend fun setOpponentGoals(v: Boolean) = store.edit { it[OPPONENT_GOALS] = v }.let {}
    suspend fun setFinalResult(v: Boolean) = store.edit { it[FINAL_RESULT] = v }.let {}
    suspend fun setSpoilerDelay(v: Int) = store.edit { it[SPOILER_DELAY] = v.coerceIn(0, 120) }.let {}
    suspend fun setTheme(v: ThemeMode) = store.edit { it[THEME] = v.name }.let {}
    suspend fun setImages(v: Boolean) = store.edit { it[IMAGES] = v }.let {}

    /** À l'activation, tout est masqué, y compris le match en cours et celui de la veille. */
    suspend fun setHideScores(v: Boolean) = store.edit {
        it[HIDE_SCORES] = v
        it.remove(REVEALED_BEFORE)
        it.remove(REVEALED_GAMES)
    }.let {}

    suspend fun reveal(gameId: Long) = store.edit {
        it[REVEALED_GAMES] = it[REVEALED_GAMES].orEmpty() + gameId.toString()
    }.let {}

    suspend fun revealAll(now: Long) = store.edit {
        it[REVEALED_BEFORE] = now
        it.remove(REVEALED_GAMES)
    }.let {}

    suspend fun setLastReminder(key: String) = store.edit { it[LAST_REMINDER] = key }.let {}
    suspend fun setStoppedGame(gameId: Long) = store.edit { it[STOPPED_GAME] = gameId }.let {}

    suspend fun setUpdate(checkedAt: Long, version: String?, url: String?) = store.edit {
        it[LAST_UPDATE_CHECK] = checkedAt
        if (version != null) it[UPDATE_VERSION] = version else it.remove(UPDATE_VERSION)
        if (url != null) it[UPDATE_URL] = url else it.remove(UPDATE_URL)
    }.let {}

    private companion object {
        val ALERTS = booleanPreferencesKey("alertes")
        val ALERTS_DISMISSED = booleanPreferencesKey("invitation_ecartee")
        val REMINDER = booleanPreferencesKey("rappel")
        val REMINDER_MINUTES = intPreferencesKey("rappel_minutes")
        val GAME_START = booleanPreferencesKey("debut")
        val MY_GOALS = booleanPreferencesKey("buts_canadiens")
        val OPPONENT_GOALS = booleanPreferencesKey("buts_adversaire")
        val FINAL_RESULT = booleanPreferencesKey("resultat")
        val SPOILER_DELAY = intPreferencesKey("delai_divulgacheur")
        val HIDE_SCORES = booleanPreferencesKey("sans_score")
        val REVEALED_BEFORE = longPreferencesKey("reveles_avant")
        val REVEALED_GAMES = stringSetPreferencesKey("matchs_reveles")
        val THEME = stringPreferencesKey("theme")
        val IMAGES = booleanPreferencesKey("images")
        val LAST_REMINDER = stringPreferencesKey("dernier_rappel")
        val STOPPED_GAME = longPreferencesKey("suivi_arrete")
        val LAST_UPDATE_CHECK = longPreferencesKey("derniere_verification")
        val UPDATE_VERSION = stringPreferencesKey("maj_version")
        val UPDATE_URL = stringPreferencesKey("maj_adresse")
    }
}
