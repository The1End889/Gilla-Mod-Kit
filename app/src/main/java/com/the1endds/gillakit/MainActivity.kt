package com.the1endds.gillakit

import android.app.DownloadManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.Settings
import android.widget.Toast
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.FileProvider
import androidx.core.content.ContextCompat
import com.the1endds.gillakit.databinding.ActivityMainBinding
import java.io.File

data class ApkItem(
    val displayName: String,
    val packageName: String,
    val downloadUrl: String? = null,   // null = no public URL yet
    val fileName: String
)

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    // The list that shows in the info popup + what "Download all" tries
    private val apkList = listOf(
        ApkItem(
            displayName = "GillaMod REVOKE MENU",
            packageName = "com.gilla.launcher",
            downloadUrl = null, // no public link yet
            fileName = "GillaMod-REVOKE_MENU.apk"
        ),
        ApkItem(
            displayName = "Lightning Launcher",
            packageName = "com.threethan.launcher",
            downloadUrl = null,
            fileName = "LightningLauncher.apk"
        ),
        ApkItem(
            displayName = "RASPSU",
            packageName = "unknown.raspsu", // update when you have the real package
            downloadUrl = null,
            fileName = "RASPSU.apk"
        ),
        ApkItem(
            displayName = "DeRootify v1.0.2",
            packageName = "com.derootify.app",
            downloadUrl = null,
            fileName = "DeRootify-v1.0.2.apk"
        ),
        ApkItem(
            displayName = "Device Unbanner (HWID Bypass)",
            packageName = "com.gilla.hwidswitcher",
            downloadUrl = null,
            fileName = "Device Unbanner.apk"
        ),
        ApkItem(
            displayName = "tiramisu",
            packageName = "tir.am.isu",
            downloadUrl = "https://github.com/justbytee/tiramisu/releases/download/v.01.3/tiramisu.apk",
            fileName = "tiramisu.apk"
        )
    )

    private var currentDownloadId: Long = -1L
    private val downloadReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            val id = intent?.getLongExtra(DownloadManager.EXTRA_DOWNLOAD_ID, -1) ?: return
            if (id == currentDownloadId) {
                installDownloadedApk(id)
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        // Register download complete receiver
        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadReceiver, filter, RECEIVER_EXPORTED)
        } else {
            registerReceiver(downloadReceiver, filter)
        }

        binding.btnDownloadAll.setOnClickListener {
            if (!canInstallPackages()) {
                promptEnableUnknownSources()
                return@setOnClickListener
            }
            startDownloadAll()
        }

        binding.btnWhatsDownloaded.setOnClickListener {
            showWhatsBeingDownloaded()
        }

        // First launch soft check
        if (!canInstallPackages()) {
            binding.statusText.text = "Need permission to install APKs → tap Download all"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try {
            unregisterReceiver(downloadReceiver)
        } catch (_: Exception) {}
    }

    private fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else {
            true
        }
    }

    private fun promptEnableUnknownSources() {
        AlertDialog.Builder(this)
            .setTitle("Allow installs from this app")
            .setMessage("To install the mods you need to allow this app to install unknown apps.\n\nI will open the settings page for you.")
            .setPositiveButton("Open Settings") { _, _ ->
                try {
                    val intent = Intent(Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES).apply {
                        data = Uri.parse("package:$packageName")
                    }
                    startActivity(intent)
                } catch (e: Exception) {
                    // Fallback for older / weird devices
                    startActivity(Intent(Settings.ACTION_SECURITY_SETTINGS))
                }
            }
            .setNegativeButton("Later", null)
            .show()
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return try {
            packageManager.getPackageInfo(packageName, 0)
            true
        } catch (e: PackageManager.NameNotFoundException) {
            false
        }
    }

    private fun showWhatsBeingDownloaded() {
        val sb = StringBuilder()
        sb.append("These APKs are in the kit:\n\n")
        apkList.forEachIndexed { index, item ->
            val status = if (isPackageInstalled(item.packageName)) "✅ already installed" else "⬇️ will download / install"
            sb.append("${index + 1}. ${item.displayName}\n   $status\n\n")
        }
        sb.append("\nOnly the ones that are NOT already installed will be downloaded.")

        AlertDialog.Builder(this)
            .setTitle("Whats being downloaded")
            .setMessage(sb.toString())
            .setPositiveButton("Got it", null)
            .show()
    }

    private fun startDownloadAll() {
        val missing = apkList.filter { !isPackageInstalled(it.packageName) }

        if (missing.isEmpty()) {
            binding.statusText.text = "Everything already installed 🔥"
            Toast.makeText(this, "All mods already installed", Toast.LENGTH_SHORT).show()
            return
        }

        // Right now only tiramisu has a real public URL.
        // The others will show as "no download link yet".
        val downloadable = missing.filter { it.downloadUrl != null }

        if (downloadable.isEmpty()) {
            AlertDialog.Builder(this)
                .setTitle("No public links yet")
                .setMessage(
                    "Right now only tiramisu has a public download URL.\n\n" +
                    "GillaMod, Lightning, RASPSU, DeRootify and Device Unbanner need permanent links " +
                    "or to be put in the app assets.\n\n" +
                    "Tell me the links and I’ll wire them in."
                )
                .setPositiveButton("OK", null)
                .show()
            return
        }

        // Start with the first downloadable one (can expand later to queue)
        val next = downloadable.first()
        downloadApk(next)
    }

    private fun downloadApk(item: ApkItem) {
        val url = item.downloadUrl ?: return

        binding.statusText.text = "Downloading ${item.displayName}..."
        binding.progressBar.visibility = android.view.View.VISIBLE
        binding.progressBar.isIndeterminate = true
        binding.btnDownloadAll.isEnabled = false

        val request = DownloadManager.Request(Uri.parse(url)).apply {
            setTitle("Downloading ${item.displayName}")
            setDescription("The1Endds Gilla Mod Kit")
            setNotificationVisibility(DownloadManager.Request.VISIBILITY_VISIBLE_NOTIFY_COMPLETED)
            setDestinationInExternalPublicDir(Environment.DIRECTORY_DOWNLOADS, item.fileName)
            setAllowedOverMetered(true)
            setAllowedOverRoaming(true)
        }

        val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        currentDownloadId = dm.enqueue(request)

        Toast.makeText(this, "Started download: ${item.displayName}", Toast.LENGTH_SHORT).show()
    }

    private fun installDownloadedApk(downloadId: Long) {
        val dm = getSystemService(DOWNLOAD_SERVICE) as DownloadManager
        val query = DownloadManager.Query().setFilterById(downloadId)
        val cursor = dm.query(query)

        if (cursor.moveToFirst()) {
            val statusIdx = cursor.getColumnIndex(DownloadManager.COLUMN_STATUS)
            val status = cursor.getInt(statusIdx)

            if (status == DownloadManager.STATUS_SUCCESSFUL) {
                val uriIdx = cursor.getColumnIndex(DownloadManager.COLUMN_LOCAL_URI)
                val localUri = cursor.getString(uriIdx)
                val file = File(Uri.parse(localUri).path ?: return)

                binding.statusText.text = "Download done → installing..."
                binding.progressBar.visibility = android.view.View.GONE
                binding.btnDownloadAll.isEnabled = true

                installApkFile(file)
            } else {
                binding.statusText.text = "Download failed"
                binding.progressBar.visibility = android.view.View.GONE
                binding.btnDownloadAll.isEnabled = true
            }
        }
        cursor.close()
    }

    private fun installApkFile(file: File) {
        try {
            val uri = FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )
            val intent = Intent(Intent.ACTION_VIEW).apply {
                setDataAndType(uri, "application/vnd.android.package-archive")
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            startActivity(intent)
        } catch (e: Exception) {
            binding.statusText.text = "Install failed: ${e.message}"
            Toast.makeText(this, "Could not start install: ${e.message}", Toast.LENGTH_LONG).show()
        }
    }
}
