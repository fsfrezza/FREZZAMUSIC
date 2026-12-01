package com.frezzamusic.app.data

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit

internal class AppUpdateInstaller(private val context: Context) {
    private val client = OkHttpClient.Builder().callTimeout(5, TimeUnit.MINUTES).build()

    @Suppress("DEPRECATION")
    suspend fun prepare(release: AppRelease): Intent = withContext(Dispatchers.IO) {
        val id = AppUpdateManifest.files.getValue(context.packageName)
        val directory = File(context.cacheDir, "updates").apply { mkdirs() }
        val temporary = File.createTempFile("download-", ".apk", directory)
        try {
            val request = Request.Builder()
                .url("https://drive.google.com/uc?export=download&id=$id").build()
            client.newCall(request).execute().use { response ->
                check(response.isSuccessful)
                val body = checkNotNull(response.body)
                val limit = 100L * 1024 * 1024
                require(body.contentLength() <= limit)
                body.byteStream().use { input ->
                    temporary.outputStream().use { output ->
                        val buffer = ByteArray(64 * 1024)
                        var total = 0L
                        while (true) {
                            ensureActive()
                            val count = input.read(buffer)
                            if (count < 0) break
                            total += count
                            require(total <= limit)
                            output.write(buffer, 0, count)
                        }
                        require(body.contentLength() < 0 || total == body.contentLength())
                    }
                }
            }
            val pm = context.packageManager
            val flags = if (Build.VERSION.SDK_INT >= 28) PackageManager.GET_SIGNING_CERTIFICATES
                else PackageManager.GET_SIGNATURES
            val installed = pm.getPackageInfo(context.packageName, flags)
            val downloaded = checkNotNull(pm.getPackageArchiveInfo(temporary.absolutePath, flags))
            require(downloaded.packageName == installed.packageName)
            if (Build.VERSION.SDK_INT >= 28) {
                require(downloaded.longVersionCode == release.versionCode.toLong())
                require(downloaded.longVersionCode > installed.longVersionCode)
                val current = checkNotNull(installed.signingInfo).apkContentsSigners
                val incoming = checkNotNull(downloaded.signingInfo).apkContentsSigners
                require(current.isNotEmpty() && current.toSet() == incoming.toSet())
            } else {
                require(downloaded.versionCode == release.versionCode)
                require(downloaded.versionCode > installed.versionCode)
                val current = checkNotNull(installed.signatures)
                require(current.isNotEmpty() && current.toSet() == downloaded.signatures?.toSet())
            }
            val apk = File(directory, "update.apk")
            check(temporary.renameTo(apk))
            val uri = FileProvider.getUriForFile(context, "${context.packageName}.updates", apk)
            Intent(Intent.ACTION_VIEW).setDataAndType(uri, "application/vnd.android.package-archive")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } finally {
            temporary.delete()
        }
    }
}
