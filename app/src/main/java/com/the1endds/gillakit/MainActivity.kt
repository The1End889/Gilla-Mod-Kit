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
import com.the1endds.gillakit.databinding.ActivityMainBinding
import java.io.File
import java.io.FileOutputStream

data class ApkItem(
    val displayName: String,
    val packageName: String,
    val downloadUrl: String? = null,
    val fileName: String
)

class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding

    private val apkList = listOf(
        ApkItem("GillaMod REVOKE MENU", "com.gilla.launcher", null, "GillaMod-REVOKE_MENU.apk"),
        ApkItem("Lightning Launcher", "com.threethan.launcher", null, "LightningLauncher.apk"),
        ApkItem("RASPSU", "unknown.raspsu", null, "RASPSU.apk"),
        ApkItem("DeRootify v1.0.2", "com.derootify.app", null, "DeRootify-v1.0.2.apk"),
        ApkItem("Device Unbanner (HWID Bypass)", "com.gilla.hwidswitcher", null, "Device Unbanner.apk"),
        ApkItem("tiramisu", "tir.am.isu",
            "https://github.com/justbytee/tiramisu/releases/download/v.01.3/tiramisu.apk",
            "tiramisu.apk")
    )

    private var currentDownloadId: Long = -1L
    private var pendingInstallQueue = mutableListOf<ApkItem>()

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

        val filter = IntentFilter(DownloadManager.ACTION_DOWNLOAD_COMPLETE)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            registerReceiver(downloadReceiver, filter, RECEIVER_EXPORTED)
        } else {
            @Suppress("UnspecifiedRegisterReceiverFlag")
            registerReceiver(downloadReceiver, filter)
        }

        binding.btnDownloadAll.setOnClickListener {
            if (!canInstallPackages()) {
                promptEnableUnknownSources()
                return@setOnClickListener
            }
            startInstallAll()
        }

        binding.btnWhatsDownloaded.setOnClickListener {
            showWhatsBeingDownloaded()
        }

        if (!canInstallPackages()) {
            binding.statusText.text = "Need permission to install APKs → tap Download all"
        } else {
            binding.statusText.text = "Ready — put APKs in assets/ for local install"
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        try { unregisterReceiver(downloadReceiver) } catch (_: Exception) {}
    }

    private fun canInstallPackages(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            packageManager.canRequestPackageInstalls()
        } else true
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

    private fun hasLocalAsset(fileName: String): Boolean {
        return try {
            assets.open(fileName).close()
            true
        } catch (e: Exception) {
            false
        }
    }

    private fun showWhatsBeingDownloaded() {
        val sb = StringBuilder()
        sb.append("These APKs are in the kit:\n\n")
        apkList.forEachIndexed { index, item ->
            val installed = isPackageInstalled(item.packageName)
            val local = hasLocalAsset(item.fileName)
            val status = when {
                installed -> "✅ already installed"
                local -> "📦 local asset → will install"
                item.downloadUrl != null -> "⬇️ will download"
                else -> "❌ no local file + no download link"
            }
            sb.append("${index + 1}. ${item.displayName}\n   $status\n\n")
        }
        sb.append("Only missing ones get installed.")

        AlertDialog.Builder(this)
            .setTitle("Whats being downloaded / installed")
            .setMessage(sb.toString())
            .setPositiveButton("Got it", null)
            .show()
    }

    private fun startInstallAll() {
        val missing = apkList.filter { !isPackageInstalled(it.packageName) }

        if (missing.isEmpty()) {
            binding.statusText.text = "Everything already installed 🔥"
            Toast.makeText(this, "All mods already installed", Toast.LENGTH_SHORT).show()
            return
        }

        pendingInstallQueue.clear()
        pendingInstallQueue.addAll(missing)

        processNextInQueue()
    }

    private fun processNextInQueue() {
        if (pendingInstallQueue.isEmpty()) {
            binding.statusText.text = "Done with queue"
            binding.progressBar.visibility = android.view.View.GONE
            binding.btnDownloadAll.isEnabled = true
            return
        }

        val next = pendingInstallQueue.removeAt(0)

        // Prefer local asset
        if (hasLocalAsset(next.fileName)) {
            binding.statusText.text = "Installing local: ${next.displayName}"
            binding.progressBar.visibility = android.view.View.VISIBLE
            binding.progressBar.isIndeterminate = true
            binding.btnDownloadAll.isEnabled = false

            val extracted = extractAssetToCache(next.fileName)
            if (extracted != null) {
                installApkFile(extracted)
                // After user finishes the system install dialog, they can tap Download all again for the rest
                // or we could chain, but system install is async so keep simple for now
                binding.statusText.text = "Install prompt shown for ${next.displayName}. Tap Download all again for next."
                binding.progressBar.visibility = android.view.View.GONE
                binding.btnDownloadAll.isEnabled = true
            } else {
                binding.statusText.text = "Failed to extract ${next.fileName}"
                processNextInQueue()
            }
            return
        }

        // Fallback to download if URL exists
        if (next.downloadUrl != null) {
            downloadApk(next)
            return
        }

        // Nothing available
        Toast.makeText(this, "No local asset or URL for ${next.displayName}", Toast.LENGTH_SHORT).show()
        processNextInQueue()
    }

    private fun extractAssetToCache(fileName: String): File? {
        return try {
            val outFile = File(cacheDir, fileName)
            assets.open(fileName).use { input ->
                FileOutputStream(outFile).use { output ->
                    input.copyTo(output)
                }
            }
            outFile
        } catch (e: Exception) {
            e.printStackTrace()
            null
        }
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
