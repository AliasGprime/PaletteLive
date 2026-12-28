package io.github.aliasgprime.palettelive.data.other

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import java.io.IOException
import java.security.MessageDigest
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient
import okhttp3.Request

sealed interface InstallState {
    data object Idle : InstallState
    data class Downloading(val percent: Int) : InstallState
    data object Failed : InstallState
}

/**
 * Télécharge l'APK publié sur GitHub, vérifie son empreinte, puis ouvre l'écran d'installation d'Android.
 * Android refuse de lui-même tout APK qui n'est pas signé avec la même clé.
 */
class UpdateInstaller(private val context: Context, client: OkHttpClient, private val scope: CoroutineScope) {
    private val client = client.newBuilder().callTimeout(10, TimeUnit.MINUTES).build()
    private val folder = File(context.cacheDir, FOLDER)
    private val _state = MutableStateFlow<InstallState>(InstallState.Idle)
    val state: StateFlow<InstallState> = _state

    fun install(update: AppUpdate) {
        val current = _state.value
        if (current is InstallState.Downloading || !_state.compareAndSet(current, InstallState.Downloading(0))) return
        scope.launch(Dispatchers.IO) {
            _state.value = try {
                open(download(update))
                InstallState.Idle
            } catch (_: IOException) {
                InstallState.Failed
            } catch (_: ActivityNotFoundException) {
                InstallState.Failed
            }
        }
    }

    /** L'APK ne sert plus une fois la version installée. */
    fun clean() {
        if (_state.value !is InstallState.Downloading) folder.deleteRecursively()
    }

    private fun download(update: AppUpdate): File {
        val target = File(folder, "PaletteLive-${update.version}.apk")
        if (update.sha256 != null && target.exists() && sha256(target) == update.sha256) return target
        folder.deleteRecursively()
        if (!folder.mkdirs()) throw IOException("Dossier de mise à jour")
        val partial = File(folder, "partiel")
        client.newCall(Request.Builder().url(update.url).build()).execute().use { response ->
            if (!response.isSuccessful) throw IOException("HTTP ${response.code}")
            val total = response.body.contentLength()
            response.body.byteStream().use { input ->
                partial.outputStream().use { output ->
                    val buffer = ByteArray(64 * 1024)
                    var done = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        output.write(buffer, 0, read)
                        done += read
                        if (total > 0) _state.value = InstallState.Downloading((done * 100 / total).toInt())
                    }
                }
            }
        }
        if (update.sha256 != null && sha256(partial) != update.sha256) throw IOException("Empreinte différente")
        if (!partial.renameTo(target)) throw IOException("Fichier de mise à jour")
        return target
    }

    private fun open(apk: File) {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fichiers", apk)
        context.startActivity(
            Intent(Intent.ACTION_VIEW)
                .setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_GRANT_READ_URI_PERMISSION),
        )
    }

    companion object {
        /** Aussi déclaré dans `res/xml/fichiers.xml`. */
        private const val FOLDER = "maj"

        fun sha256(file: File): String {
            val digest = MessageDigest.getInstance("SHA-256")
            file.inputStream().use { input ->
                val buffer = ByteArray(64 * 1024)
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    digest.update(buffer, 0, read)
                }
            }
            return digest.digest().joinToString("") { "%02x".format(it) }
        }
    }
}
