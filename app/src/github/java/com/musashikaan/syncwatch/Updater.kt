package com.musashikaan.syncwatch

import android.app.Activity
import android.app.AlertDialog
import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.Uri
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import androidx.core.content.ContextCompat
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit

// GitHub surumu: acilista GitHub Releases'a bakar, yeni surum varsa APK'yi kendiliginden indirir,
// inince "Kur" der. (Android guvenlik geregi kurulumu kullanicinin onaylamasi sart.)
object Updater {

    // Surumlerin yayinlandigi GitHub reposu (sahip/repo)
    const val REPO = "musashikaan/syncwatch"

    private const val CHECK_EVERY_MS = 6 * 60 * 60 * 1000L   // en fazla 6 saatte bir kontrol
    private val main = Handler(Looper.getMainLooper())
    private var receiver: BroadcastReceiver? = null

    private fun prefs(c: Context) = c.getSharedPreferences("syncwatch_update", Context.MODE_PRIVATE)

    fun check(activity: Activity) {
        val p = prefs(activity)
        listenForDownload(activity)

        // Daha once indirilmis bir guncelleme bekliyorsa direkt kurmayi teklif et
        val pendingId = p.getLong("downloadId", -1L)
        val pendingVersion = p.getString("downloadVersion", null)
        if (pendingId != -1L && pendingVersion != null) {
            if (isNewer(pendingVersion, BuildConfig.VERSION_NAME)) {
                when (downloadStatus(activity, pendingId)) {
                    DownloadManager.STATUS_SUCCESSFUL -> {
                        // "Sonra" denildiyse bir sure tekrar sorma
                        if (System.currentTimeMillis() > p.getLong("snoozeUntil", 0L)) offerInstall(activity, pendingId, pendingVersion)
                        return
                    }
                    DownloadManager.STATUS_RUNNING, DownloadManager.STATUS_PENDING, DownloadManager.STATUS_PAUSED -> return
                    else -> clearPending(activity)
                }
            } else clearPending(activity)   // zaten guncellenmis
        }

        val now = System.currentTimeMillis()
        if (now - p.getLong("lastCheck", 0L) < CHECK_EVERY_MS) return
        p.edit().putLong("lastCheck", now).apply()

        val app = activity.applicationContext
        Thread {
            try {
                val client = OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build()
                val req = Request.Builder()
                    .url("https://api.github.com/repos/$REPO/releases/latest")
                    .header("Accept", "application/vnd.github+json")
                    .header("User-Agent", "SyncWatch-Android")
                    .build()
                val body = client.newCall(req).execute().use { r -> if (r.isSuccessful) r.body?.string() else null }
                    ?: return@Thread
                val json = JSONObject(body)
                val version = json.optString("tag_name").removePrefix("v")
                if (version.isBlank() || !isNewer(version, BuildConfig.VERSION_NAME)) return@Thread
                val assets = json.optJSONArray("assets") ?: return@Thread
                var apkUrl: String? = null
                for (i in 0 until assets.length()) {
                    val a = assets.getJSONObject(i)
                    if (a.optString("name").endsWith(".apk")) { apkUrl = a.optString("browser_download_url"); break }
                }
                val url = apkUrl ?: return@Thread
                main.post { startDownload(app, url, version) }
            } catch (_: Exception) {
                // internet yok vs: bir dahaki acilista tekrar denenir
            }
        }.start()
    }

    fun stop(activity: Activity) {
        receiver?.let { try { activity.unregisterReceiver(it) } catch (_: Exception) {} }
        receiver = null
    }

    // "1.2.10" > "1.2.9"
    private fun isNewer(remote: String, local: String): Boolean {
        val r = remote.split(".", "-").map { it.toIntOrNull() ?: 0 }
        val l = local.split(".", "-").map { it.toIntOrNull() ?: 0 }
        for (i in 0 until maxOf(r.size, l.size)) {
            val a = r.getOrElse(i) { 0 }; val b = l.getOrElse(i) { 0 }
            if (a != b) return a > b
        }
        return false
    }

    private fun startDownload(c: Context, url: String, version: String) {
        val dm = c.getSystemService(DownloadManager::class.java) ?: return
        val req = DownloadManager.Request(Uri.parse(url))
            .setTitle("SyncWatch $version")
            .setDescription(L.t("Güncelleme indiriliyor", "Downloading update"))
            .setMimeType("application/vnd.android.package-archive")
            .setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            .setDestinationInExternalFilesDir(c, Environment.DIRECTORY_DOWNLOADS, "SyncWatch-$version.apk")
        val id = try { dm.enqueue(req) } catch (_: Exception) { return }
        prefs(c).edit().putLong("downloadId", id).putString("downloadVersion", version).apply()
    }

    private fun listenForDownload(activity: Activity) {
        if (receiver != null) return
        val r = object : BroadcastReceiver() {
            override fun onReceive(ctx: Context, intent: Intent) {
                val id = intent.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1L)
                val p = prefs(ctx)
                if (id == -1L || id != p.getLong("downloadId", -2L)) return
                val v = p.getString("downloadVersion", null) ?: return
                if (downloadStatus(ctx, id) == DownloadManager.STATUS_SUCCESSFUL && !activity.isFinishing) {
                    offerInstall(activity, id, v)
                } else if (downloadStatus(ctx, id) == DownloadManager.STATUS_FAILED) {
                    clearPending(ctx)
                }
            }
        }
        ContextCompat.registerReceiver(
            activity, r, IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE), ContextCompat.RECEIVER_EXPORTED
        )
        receiver = r
    }

    private fun downloadStatus(c: Context, id: Long): Int {
        val dm = c.getSystemService(DownloadManager::class.java) ?: return DownloadManager.STATUS_FAILED
        dm.query(DownloadManager.Query().setFilterById(id))?.use { cur ->
            if (cur.moveToFirst()) {
                val col = cur.getColumnIndex(DownloadManager.COLUMN_STATUS)
                if (col >= 0) return cur.getInt(col)
            }
        }
        return DownloadManager.STATUS_FAILED
    }

    private fun clearPending(c: Context) {
        prefs(c).edit().remove("downloadId").remove("downloadVersion").apply()
    }

    private fun offerInstall(activity: Activity, id: Long, version: String) {
        if (activity.isFinishing) return
        AlertDialog.Builder(activity)
            .setTitle(L.t("Güncelleme hazır", "Update ready"))
            .setMessage(L.t("SyncWatch $version indirildi. Şimdi kurulsun mu?", "SyncWatch $version has been downloaded. Install now?"))
            .setPositiveButton(L.t("Kur", "Install")) { _, _ ->
                prefs(activity).edit().remove("snoozeUntil").apply()
                install(activity, id)
            }
            .setNegativeButton(L.t("Sonra", "Later")) { _, _ ->
                prefs(activity).edit().putLong("snoozeUntil", System.currentTimeMillis() + 12 * 60 * 60 * 1000L).apply()
            }
            .show()
    }

    private fun install(activity: Activity, id: Long) {
        // Ilk seferde "bu kaynaktan uygulama yuklemeye izin ver" ayari acilir
        if (!activity.packageManager.canRequestPackageInstalls()) {
            activity.startActivity(
                Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES, Uri.parse("package:${activity.packageName}"))
            )
            android.widget.Toast.makeText(activity,
                L.t("İzni verip geri dön, güncelleme tekrar sorulacak", "Allow it and come back, you'll be asked again"),
                android.widget.Toast.LENGTH_LONG).show()
            return
        }
        val dm = activity.getSystemService(DownloadManager::class.java) ?: return
        val uri = dm.getUriForDownloadedFile(id) ?: run { clearPending(activity); return }
        val i = Intent(Intent.ACTION_VIEW)
            .setDataAndType(uri, "application/vnd.android.package-archive")
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        try { activity.startActivity(i) } catch (_: Exception) { clearPending(activity) }
    }
}
