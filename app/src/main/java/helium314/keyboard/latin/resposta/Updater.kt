// SPDX-License-Identifier: GPL-3.0-only
package helium314.keyboard.latin.resposta

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.os.Build
import android.widget.Toast
import androidx.core.content.IntentCompat
import helium314.keyboard.latin.BuildConfig
import helium314.keyboard.latin.R
import helium314.keyboard.latin.utils.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.long
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

class NewVersion(val code: Int, val name: String, val notes: String, val file: String, val size: Long, val sha256: String)

/**
 * Looks for a new version only when the user asks. Sends nothing but the request itself.
 * Android asks before it installs, and refuses a file that is not signed with the same key.
 */
object Updater {
    private const val TAG = "Updater"
    private const val INFO = "versao.json"
    private const val APK = "TecladoAmity.apk"
    private const val MAX_INFO = 20_000
    private const val MAX_APK = 200_000_000L

    /** null if the installed version is the newest one */
    suspend fun check(): NewVersion? = withContext(Dispatchers.IO) {
        val text = open(INFO) { stream ->
            val bytes = stream.readNBytesCompat(MAX_INFO + 1)
            if (bytes.size > MAX_INFO) throw IOException("too long")
            bytes.decodeToString()
        }
        parse(text).takeIf { it.code > BuildConfig.VERSION_CODE }
    }

    /** throws an [IOException] for whatever is not a description of a version */
    fun parse(text: String): NewVersion = try {
        val json = Json.parseToJsonElement(text).jsonObject
        fun field(name: String) = json.getValue(name).jsonPrimitive
        val version = NewVersion(field("code").int, field("name").content, field("notes").content,
            field("file").content, field("size").long, field("sha256").content.lowercase())
        require(version.file.matches(Regex("[A-Za-z0-9._-]+\\.apk")))
        require(version.size in 1..MAX_APK && version.sha256.matches(Regex("[0-9a-f]{64}")))
        version
    } catch (e: RuntimeException) {
        throw IOException(e)
    }

    /** [onProgress] gets the percentage */
    suspend fun download(context: Context, version: NewVersion, onProgress: (Int) -> Unit): File = withContext(Dispatchers.IO) {
        val file = File(context.cacheDir, APK)
        try {
            val digest = MessageDigest.getInstance("SHA-256")
            var total = 0L
            open(version.file) { stream ->
                file.outputStream().use { out ->
                    val buffer = ByteArray(64 * 1024)
                    var shown = -1
                    while (true) {
                        ensureActive()
                        val read = stream.read(buffer)
                        if (read < 0) break
                        total += read
                        if (total > version.size) throw IOException("longer than announced")
                        digest.update(buffer, 0, read)
                        out.write(buffer, 0, read)
                        val percent = (total * 100 / version.size).toInt()
                        if (percent != shown) onProgress(percent)
                        shown = percent
                    }
                }
            }
            if (digest.digest().joinToString("") { "%02x".format(it) } != version.sha256) throw IOException("damaged")
            if (context.packageManager.getPackageArchiveInfo(file.path, 0)?.packageName != context.packageName)
                throw IOException("another app")
            file
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    fun mayInstall(context: Context) = Build.VERSION.SDK_INT < 26 || context.packageManager.canRequestPackageInstalls()

    /** hands the file to Android, which then asks the user */
    suspend fun install(context: Context, file: File) = withContext(Dispatchers.IO) {
        val installer = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(context.packageName)
        params.setSize(file.length())
        val id = installer.createSession(params)
        try {
            installer.openSession(id).use { session ->
                session.openWrite(APK, 0, file.length()).use { out ->
                    file.inputStream().use { it.copyTo(out) }
                    session.fsync(out)
                }
                val intent = Intent(context, UpdateReceiver::class.java)
                // Android adds the result to the intent
                val flags = PendingIntent.FLAG_UPDATE_CURRENT or if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0
                session.commit(PendingIntent.getBroadcast(context, id, intent, flags).intentSender)
            }
        } catch (e: Exception) {
            runCatching { installer.abandonSession(id) }
            throw e
        } finally {
            file.delete()
        }
    }

    private inline fun <T> open(name: String, read: (InputStream) -> T): T {
        val connection = URL("${BuildConfig.UPDATE_URL}/$name").openConnection() as HttpURLConnection
        connection.connectTimeout = 10_000
        connection.readTimeout = 30_000
        connection.useCaches = false
        try {
            if (connection.responseCode != HttpURLConnection.HTTP_OK) throw IOException("status ${connection.responseCode}")
            return connection.inputStream.use(read)
        } catch (e: IOException) {
            Log.w(TAG, "$name failed: $e")
            throw e
        } finally {
            connection.disconnect()
        }
    }

    private fun InputStream.readNBytesCompat(limit: Int): ByteArray {
        val buffer = ByteArray(limit)
        var length = 0
        while (length < limit) {
            val read = read(buffer, length, limit - length)
            if (read < 0) break
            length += read
        }
        return buffer.copyOf(length)
    }
}

/** the answer of Android's installer */
class UpdateReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.getIntExtra(PackageInstaller.EXTRA_STATUS, PackageInstaller.STATUS_FAILURE)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                val confirm = IntentCompat.getParcelableExtra(intent, Intent.EXTRA_INTENT, Intent::class.java) ?: return
                context.startActivity(confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            PackageInstaller.STATUS_SUCCESS, PackageInstaller.STATUS_FAILURE_ABORTED -> Unit
            else -> {
                Log.w("Updater", "not installed: ${intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)}")
                Toast.makeText(context, R.string.update_not_installed, Toast.LENGTH_LONG).show()
            }
        }
    }
}
