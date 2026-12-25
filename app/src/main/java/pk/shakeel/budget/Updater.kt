package pk.shakeel.budget

import android.app.AlertDialog
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInstaller
import android.net.Uri
import android.os.Build
import android.provider.Settings
import android.widget.Toast
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest
import java.time.LocalDate

/**
 * In-app updates from the Hostinger download site.
 * The site holds version.json, e.g.
 *   {"versionCode":2,"versionName":"1.1","apk":"BudgetApp.apk","sha256":"…","notes":"…"}
 * and the signed APK next to it. The APK must be signed with the same key as the installed app.
 */
object Updater {
    const val BASE = "https://budget.learnfastacademy.site/"

    class Info(val code: Long, val name: String, val apk: String, val sha256: String, val notes: String)

    fun installedCode(ctx: Context): Long {
        val pi = ctx.packageManager.getPackageInfo(ctx.packageName, 0)
        return if (Build.VERSION.SDK_INT >= 28) pi.longVersionCode else @Suppress("DEPRECATION") pi.versionCode.toLong()
    }

    fun installedName(ctx: Context): String = ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""

    /** Silent check, at most once a day. */
    fun autoCheck(a: MainActivity) {
        val today = LocalDate.now().toString()
        if (a.db.setting("update_checked") == today) return
        a.db.setSetting("update_checked", today)
        check(a, manual = false)
    }

    fun check(a: MainActivity, manual: Boolean) {
        if (manual) toast(a, "Checking for updates…")
        Thread {
            try {
                val info = fetchInfo()
                val newer = info.code > installedCode(a)
                val ready = newer && apkAvailable(info)
                a.runOnUiThread {
                    when {
                        ready -> offer(a, info)
                        newer && manual -> AlertDialog.Builder(a).setTitle(tr("Update coming soon"))
                            .setMessage(tr("Version {0} is on its way, but its file isn't on the server yet. Please try again later.", info.name))
                            .setPositiveButton(tr("OK"), null).show()
                        !newer && manual -> toast(a, tr("You have the latest version ({0})", installedName(a)))
                    }
                }
            } catch (e: Exception) {
                if (manual) a.runOnUiThread { toast(a, "Couldn't check for updates. Are you online?") }
            }
        }.start()
    }

    private fun fetchInfo(): Info {
        val c = URL(BASE + "version.json?t=" + System.currentTimeMillis()).openConnection() as HttpURLConnection
        c.connectTimeout = 10000; c.readTimeout = 15000; c.useCaches = false
        val text = c.inputStream.use { it.readBytes().toString(Charsets.UTF_8) }
        val o = JSONObject(text)
        return Info(o.getLong("versionCode"), o.optString("versionName"), o.optString("apk", "BudgetApp.apk"),
            o.optString("sha256").lowercase(), o.optString("notes"))
    }

    /** True when the APK file is actually on the server. */
    private fun apkAvailable(info: Info): Boolean = try {
        val c = URL(BASE + info.apk + "?v=" + info.code).openConnection() as HttpURLConnection
        c.requestMethod = "HEAD"; c.connectTimeout = 10000; c.readTimeout = 10000; c.useCaches = false
        val ok = c.responseCode == 200
        c.disconnect(); ok
    } catch (e: Exception) { false }

    private fun friendly(e: Exception): String = when (e) {
        is java.io.FileNotFoundException -> tr("The update file isn't on the server yet. Please try again later.")
        is java.net.UnknownHostException -> tr("No internet connection. Please connect and try again.")
        is java.net.SocketTimeoutException -> tr("The connection timed out. Please try again.")
        is java.io.IOException -> tr("Download problem: {0}. Please try again.", e.message ?: tr("network error"))
        else -> e.message ?: tr("Something went wrong. Please try again.")
    }

    private fun offer(a: MainActivity, info: Info) {
        if (a.isFinishing) return
        AlertDialog.Builder(a).setTitle(tr("Update available: v{0}", info.name))
            .setMessage((if (info.notes.isNotEmpty()) tr("What's new:") + "\n" + info.notes + "\n\n" else "") + tr("Your data stays safe. It's a good idea to make a backup first (More → Backup)."))
            .setPositiveButton(tr("Update now")) { _, _ -> download(a, info) }
            .setNegativeButton(tr("Later"), null).show()
    }

    private fun download(a: MainActivity, info: Info) {
        if (Build.VERSION.SDK_INT >= 26 && !a.packageManager.canRequestPackageInstalls()) {
            AlertDialog.Builder(a).setTitle(tr("Allow updates"))
                .setMessage(tr("To install updates, allow Budget App to install apps on the next screen, then come back and tap Update again (More → Check for updates)."))
                .setPositiveButton(tr("Open settings")) { _, _ ->
                    a.startActivity(Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:" + a.packageName)))
                }.setNegativeButton(tr("Cancel"), null).show()
            return
        }
        val msg = a.tv("Downloading… 0%", 15f)
        msg.setPaddingRelative(a.dp(24), a.dp(20), a.dp(24), a.dp(8))
        val dlg = AlertDialog.Builder(a).setTitle(tr("Updating Budget App")).setView(msg).setCancelable(false).show()
        Thread {
            try {
                val file = File(a.cacheDir, "update.apk")
                val c = URL(BASE + info.apk + "?v=" + info.code).openConnection() as HttpURLConnection
                c.connectTimeout = 15000; c.readTimeout = 30000; c.useCaches = false
                if (c.responseCode != 200) throw Exception(tr("The update file isn't on the server yet (error {0}). Please try again later.", c.responseCode))
                val total = c.contentLength
                val md = MessageDigest.getInstance("SHA-256")
                c.inputStream.use { inp ->
                    file.outputStream().use { out ->
                        val buf = ByteArray(32 * 1024); var done = 0L; var n: Int
                        while (true) {
                            n = inp.read(buf); if (n < 0) break
                            out.write(buf, 0, n); md.update(buf, 0, n); done += n
                            if (total > 0) { val pct = (done * 100 / total).toInt(); a.runOnUiThread { msg.text = tr("Downloading… {0}%", pct) } }
                        }
                    }
                }
                val sha = md.digest().joinToString("") { String.format("%02x", it) }
                if (info.sha256.isNotEmpty() && sha != info.sha256) throw Exception(tr("The update file isn't ready on the server yet. Please try again later."))
                a.runOnUiThread { msg.text = tr("Installing…") }
                install(a, file)
                a.runOnUiThread { dlg.dismiss() }
            } catch (e: Exception) {
                a.runOnUiThread { dlg.dismiss(); AlertDialog.Builder(a).setTitle(tr("Update failed")).setMessage(friendly(e)).setPositiveButton(tr("OK"), null).show() }
            }
        }.start()
    }

    private fun install(a: MainActivity, file: File) {
        val pi = a.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        params.setAppPackageName(a.packageName)
        val id = pi.createSession(params)
        pi.openSession(id).use { s ->
            FileInputStream(file).use { inp ->
                s.openWrite("base.apk", 0, file.length()).use { out ->
                    inp.copyTo(out); s.fsync(out)
                }
            }
            var flags = PendingIntent.FLAG_UPDATE_CURRENT
            if (Build.VERSION.SDK_INT >= 31) flags = flags or PendingIntent.FLAG_MUTABLE
            val pending = PendingIntent.getBroadcast(a, id, Intent(a, InstallReceiver::class.java), flags)
            s.commit(pending.intentSender)
        }
    }
}

class InstallReceiver : BroadcastReceiver() {
    override fun onReceive(ctx: Context, intent: Intent) {
        Lang.load(ctx)
        when (val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -999)) {
            PackageInstaller.STATUS_PENDING_USER_ACTION -> {
                @Suppress("DEPRECATION")
                val confirm = intent.getParcelableExtra<Intent>(Intent.EXTRA_INTENT) ?: return
                confirm.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                ctx.startActivity(confirm)
            }
            PackageInstaller.STATUS_SUCCESS -> {}
            else -> {
                val m = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE) ?: "error $status"
                val hint = if (status == PackageInstaller.STATUS_FAILURE_CONFLICT || status == PackageInstaller.STATUS_FAILURE_INCOMPATIBLE)
                    tr(" (the update must be signed with the same key)") else ""
                Toast.makeText(ctx, tr("Update not installed: {0}{1}", m, hint), Toast.LENGTH_LONG).show()
            }
        }
    }
}
