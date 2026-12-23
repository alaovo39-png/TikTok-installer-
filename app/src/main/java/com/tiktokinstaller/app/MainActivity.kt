package com.tiktokinstaller.app

import android.app.Activity
import android.app.PendingIntent
import android.content.ActivityNotFoundException
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.widget.Button
import android.widget.EditText
import android.widget.ProgressBar
import android.widget.TextView
import android.widget.Toast
import java.io.File
import java.io.FileOutputStream
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.zip.ZipFile

/**
 * TikTok Installer.
 *
 * What this app does (and does not do):
 *  - Opens the official TikTok listing in Google Play (fallback: tiktok.com/download).
 *  - Checks whether TikTok / TikTok Lite is already installed and shows its real version.
 *  - Lets the user pick an APK file they already have, or download an APK from an
 *    HTTPS URL they paste in, and installs it through the system PackageInstaller,
 *    after an Android 8+ "unknown sources" check.
 *  - Helps with the account side: sign-up link and a search for new Roblox videos.
 *
 * It deliberately does NOT download modded TikTok builds, spoof the version
 * year, or bypass IP / ban restrictions. Such APKs are a common malware vector
 * and get accounts banned. The video feed (2023 vs 2026) is decided by TikTok's
 * servers and account activity, not by any installer app.
 */
class MainActivity : Activity() {

    private lateinit var statusTitle: TextView
    private lateinit var statusDetails: TextView
    private lateinit var progress: ProgressBar
    private lateinit var btnOpenTikTok: Button
    private lateinit var btnUninstall: Button
    private lateinit var etApkUrl: EditText
    private lateinit var tvDownloadStatus: TextView
    private lateinit var btnDownloadApk: Button

    private var installedPackage: String? = null

    companion object {
        private const val REQUEST_PICK_APK = 1001
        private const val INSTALL_ACTION = "com.tiktokinstaller.app.INSTALL_FINISHED"

        // Real package names of the official apps.
        private val TIKTOK_PACKAGES = listOf(
            "com.zhiliaoapp.musically",     // TikTok
            "com.zhiliaoapp.musically.go", // TikTok Lite
            "com.ss.android.ugc.tramontane" // TikTok in some regions
        )
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        statusTitle = findViewById(R.id.statusTitle)
        statusDetails = findViewById(R.id.statusDetails)
        progress = findViewById(R.id.progress)
        btnOpenTikTok = findViewById(R.id.btnOpenTikTok)
        btnUninstall = findViewById(R.id.btnUninstall)
        etApkUrl = findViewById(R.id.etApkUrl)
        tvDownloadStatus = findViewById(R.id.tvDownloadStatus)
        btnDownloadApk = findViewById(R.id.btnDownloadApk)

        findViewById<Button>(R.id.btnOpenPlayStore).setOnClickListener { openOfficialTikTok() }
        findViewById<Button>(R.id.btnPickApk).setOnClickListener { pickApk() }
        btnDownloadApk.setOnClickListener { downloadApkFromUrl() }
        btnOpenTikTok.setOnClickListener { openTikTok() }
        btnUninstall.setOnClickListener { uninstallTikTok() }
        findViewById<Button>(R.id.btnSignup).setOnClickListener { openSignup() }
        findViewById<Button>(R.id.btnRobloxSearch).setOnClickListener { openRobloxSearch() }

        refreshStatus()
    }

    override fun onResume() {
        super.onResume()
        // Refresh after returning from the "unknown sources" settings screen.
        refreshStatus()
    }

    // ------------------------------------------------------------------ status

    private fun refreshStatus() {
        installedPackage = null
        var found: PackageInfo? = null

        for (pkg in TIKTOK_PACKAGES) {
            try {
                found = packageManager.getPackageInfo(pkg, 0)
                installedPackage = pkg
                break
            } catch (e: PackageManager.NameNotFoundException) {
                // not installed, try the next candidate
            }
        }

        if (found == null) {
            statusTitle.text = "TikTok не установлен"
            statusTitle.setTextColor(resources.getColor(android.R.color.holo_red_dark, null))
            statusDetails.text = "Нажмите «Установить TikTok (Google Play)» или выберите APK-файл."
            btnOpenTikTok.isEnabled = false
            btnUninstall.isEnabled = false
            return
        }

        val versionCode = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            found.longVersionCode
        } else {
            // Deprecated below API 28, but only reached on old devices.
            found.versionCode.toLong()
        }
        val format = SimpleDateFormat("dd.MM.yyyy HH:mm", Locale.getDefault())
        statusTitle.text = "TikTok установлен"
        statusTitle.setTextColor(resources.getColor(android.R.color.holo_green_dark, null))
        statusDetails.text = buildString {
            append("Пакет: ").append(installedPackage).append('\n')
            append("Версия: ").append(found.versionName ?: "?")
                .append(" (").append(versionCode).append(")\n")
            append("Установлен: ").append(format.format(Date(found.firstInstallTime))).append('\n')
            append("Обновлён: ").append(format.format(Date(found.lastUpdateTime)))
        }
        btnOpenTikTok.isEnabled = true
        btnUninstall.isEnabled = true
    }

    // ------------------------------------------------------------ official app

    private fun openOfficialTikTok() {
        val playStore = Intent(
            Intent.ACTION_VIEW,
            Uri.parse("https://play.google.com/store/apps/details?id=com.zhiliaoapp.musically")
        )
        try {
            startActivity(playStore)
        } catch (e: ActivityNotFoundException) {
            // No Play Store (e.g. a device without Google services): use the official site.
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.tiktok.com/download")))
        }
    }

    private fun openTikTok() {
        val pkg = installedPackage ?: return
        val intent = packageManager.getLaunchIntentForPackage(pkg)
        if (intent != null) {
            startActivity(intent)
        } else {
            Toast.makeText(this, "TikTok нельзя запустить", Toast.LENGTH_SHORT).show()
        }
    }

    private fun uninstallTikTok() {
        val pkg = installedPackage ?: return
        startActivity(Intent(Intent.ACTION_UNINSTALL_PACKAGE, Uri.parse("package:$pkg")))
    }

    private fun openSignup() {
        // Official TikTok registration page (web). No Play Store needed.
        try {
            startActivity(Intent(Intent.ACTION_VIEW, Uri.parse("https://www.tiktok.com/signup")))
        } catch (e: ActivityNotFoundException) {
            Toast.makeText(this, "Нет браузера для открытия страницы", Toast.LENGTH_SHORT).show()
        }
    }

    private fun openRobloxSearch() {
        // Fresh Roblox / devlog videos on TikTok's web search.
        try {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.tiktok.com/search?q=Roblox%20devlog")
                )
            )
        } catch (e: ActivityNotFoundException) {
            startActivity(
                Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.google.com/search?q=TikTok+Roblox+devlog")
                )
            )
        }
    }

    // -------------------------------------------------------------- local APK

    private fun pickApk() {
        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
            type = "*/*"
            addCategory(Intent.CATEGORY_OPENABLE)
        }
        startActivityForResult(Intent.createChooser(intent, "Выберите APK-файл"), REQUEST_PICK_APK)
    }

    @Deprecated("Used for the simple APK picker; no AndroidX dependency needed.")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode != REQUEST_PICK_APK || resultCode != RESULT_OK) return
        val uri = data?.data ?: return

        setProgress(true)
        Thread {
            try {
                val file = File(cacheDir, "selected.apk")
                contentResolver.openInputStream(uri)?.use { input ->
                    FileOutputStream(file).use { output -> input.copyTo(output) }
                } ?: throw IllegalStateException("Не удалось открыть файл")
                validateApk(file)
                runOnUiThread {
                    setProgress(false)
                    installApkFile(file)
                }
            } catch (e: Exception) {
                runOnUiThread {
                    setProgress(false)
                    Toast.makeText(this, "Неверный APK-файл: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    // ------------------------------------------------- download inside the app

    private fun downloadApkFromUrl() {
        val urlText = etApkUrl.text.toString().trim()
        if (!urlText.startsWith("https://")) {
            Toast.makeText(this, "Нужна HTTPS-ссылка, например https://…/TikTok.apk", Toast.LENGTH_LONG).show()
            return
        }

        btnDownloadApk.isEnabled = false
        setProgress(true)
        setDownloadStatus("Скачивание…")
        Thread {
            var file: File? = null
            try {
                file = downloadFile(urlText)
                validateApk(file)
                runOnUiThread {
                    setProgress(false)
                    btnDownloadApk.isEnabled = true
                    setDownloadStatus("Скачано: ${file.name} (${file.length() / 1024} КБ). Установка…")
                    installApkFile(file)
                }
            } catch (e: Exception) {
                file?.delete()
                runOnUiThread {
                    setProgress(false)
                    btnDownloadApk.isEnabled = true
                    setDownloadStatus("Ошибка: ${e.message}")
                    Toast.makeText(this, "Не удалось скачать APK: ${e.message}", Toast.LENGTH_LONG).show()
                }
            }
        }.start()
    }

    private fun downloadFile(urlText: String): File {
        val connection = URL(urlText).openConnection() as HttpURLConnection
        connection.apply {
            connectTimeout = 15_000
            readTimeout = 30_000
            instanceFollowRedirects = true
            requestMethod = "GET"
            setRequestProperty("User-Agent", "TikTokInstaller/1.1")
        }
        try {
            val code = connection.responseCode
            if (code !in 200..299) throw IllegalStateException("сервер вернул код $code")
            val total = connection.contentLengthLong
            val dir = File(cacheDir, "downloads").apply { mkdirs() }
            val file = File(dir, apkFileName(urlText))

            connection.inputStream.use { input ->
                FileOutputStream(file).use { output ->
                    val buffer = ByteArray(8192)
                    var downloaded = 0L
                    while (true) {
                        val read = input.read(buffer)
                        if (read == -1) break
                        output.write(buffer, 0, read)
                        downloaded += read
                        runOnUiThread {
                            if (total > 0) {
                                progress.max = total.toInt()
                                progress.progress = downloaded.toInt()
                            }
                            setDownloadStatus(
                                if (total > 0) {
                                    "Скачивание: ${downloaded / 1024} / ${total / 1024} КБ"
                                } else {
                                    "Скачивание: ${downloaded / 1024} КБ…"
                                }
                            )
                        }
                    }
                }
            }
            return file
        } finally {
            connection.disconnect()
        }
    }

    private fun apkFileName(urlText: String): String {
        val path = urlText.substringBefore('?').substringBefore('#')
        val name = path.substringAfterLast('/').trim()
        return if (name.isNotBlank() && !name.contains("..") && name.length <= 64) {
            if (name.endsWith(".apk", ignoreCase = true)) name else "$name.apk"
        } else {
            "downloaded.apk"
        }
    }

    private fun setDownloadStatus(text: String) {
        tvDownloadStatus.text = text
    }

    private fun validateApk(file: File) {
        if (!file.exists() || file.length() == 0L) throw IllegalStateException("файл пуст")
        ZipFile(file).use { zip ->
            if (zip.getEntry("AndroidManifest.xml") == null || zip.getEntry("classes.dex") == null) {
                throw IllegalStateException("внутри нет AndroidManifest.xml / classes.dex")
            }
        }
    }

    private fun installApkFile(file: File) {
        if (!packageManager.canRequestPackageInstalls()) {
            Toast.makeText(
                this,
                "Разрешите установку из этого приложения в настройках, затем выберите APK снова",
                Toast.LENGTH_LONG
            ).show()
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:$packageName")
            )
            try {
                startActivity(intent)
            } catch (e: Exception) {
                startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
            }
            return
        }

        val installer = packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL)
        var session: PackageInstaller.Session? = null
        try {
            val sessionId = installer.createSession(params)
            session = installer.openSession(sessionId)

            // Session.openWrite() returns an OutputStream directly.
            val out = session.openWrite("apk", 0, file.length())
            try {
                file.inputStream().use { input -> input.copyTo(out) }
                out.flush()
            } finally {
                out.close()
            }

            val result = Intent(INSTALL_ACTION)
            val pending = PendingIntent.getBroadcast(
                this,
                sessionId,
                result,
                PendingIntent.FLAG_UPDATE_CURRENT or
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_IMMUTABLE else 0
            )

            val receiver = object : BroadcastReceiver() {
                override fun onReceive(context: Context, intent: Intent) {
                    this@MainActivity.unregisterReceiver(this)
                    val status = intent.getIntExtra(PackageInstaller.EXTRA_STATUS, -1)
                    if (status == PackageInstaller.STATUS_SUCCESS) {
                        Toast.makeText(context, "Установка завершена", Toast.LENGTH_SHORT).show()
                        this@MainActivity.refreshStatus()
                    } else {
                        val msg = intent.getStringExtra(PackageInstaller.EXTRA_STATUS_MESSAGE)
                        Toast.makeText(context, "Установка не удалась: $msg", Toast.LENGTH_LONG).show()
                    }
                }
            }
            val filter = IntentFilter(INSTALL_ACTION)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
            } else {
                @Suppress("DEPRECATION")
                registerReceiver(receiver, filter)
            }
            session.commit(pending.intentSender)
        } catch (e: Exception) {
            session?.abandon()
            Toast.makeText(this, "Не удалось начать установку: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }

    private fun setProgress(show: Boolean) {
        progress.visibility = if (show) ProgressBar.VISIBLE else ProgressBar.GONE
    }
}
