package com.lanmediabrowser.util

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.runtime.Immutable
import androidx.core.content.FileProvider
import com.lanmediabrowser.data.api.NetworkClients
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.Request
import java.io.File
import java.io.FileOutputStream

@Immutable
sealed interface OtaUpdateStatus {
    data object Idle : OtaUpdateStatus
    data class Downloading(
        val percent: Int,
        val downloadedMb: Float,
        val totalMb: Float
    ) : OtaUpdateStatus
    data object WaitingInstallPermission : OtaUpdateStatus
    data class Error(val message: String) : OtaUpdateStatus
}

/**
 * Native In-App Direct APK Updater ("应用内直接更新"):
 * - Streams /download/apk directly over LAN into cacheDir/ota/ with real-time progress
 * - Verifies ZIP/APK magic header so truncated downloads never launch
 * - Launches the Android system package installer directly via FileProvider (zero browser links!)
 */
object AppUpdater {

    private var pendingApkFile: File? = null

    suspend fun downloadAndInstall(
        context: Context,
        apkUrl: String,
        expectedBytes: Long,
        onStatus: (OtaUpdateStatus) -> Unit
    ) {
        val appCtx = context.applicationContext
        val resultFile = withContext(Dispatchers.IO) {
            runCatching {
                val otaDir = File(appCtx.cacheDir, "ota").apply { mkdirs() }
                val tmpFile = File(otaDir, "LanMediaBrowser-downloading.apk")
                val destFile = File(otaDir, "LanMediaBrowser-update.apk")
                if (tmpFile.exists()) tmpFile.delete()

                val req = Request.Builder().url(apkUrl).get().build()
                NetworkClients.sharedHttpClient.newCall(req).execute().use { resp ->
                    if (!resp.isSuccessful) {
                        throw IllegalStateException("服务端安装包未就绪 (HTTP ${resp.code})")
                    }
                    val body = resp.body ?: throw IllegalStateException("安装包内容为空")
                    val totalLen = body.contentLength().takeIf { it > 0L } ?: expectedBytes
                    val totalMb = if (totalLen > 0L) (totalLen / 1048576f) else 2.5f

                    onStatus(OtaUpdateStatus.Downloading(0, 0f, totalMb))

                    var readSum = 0L
                    var lastReportedPct = -1
                    val buf = ByteArray(32 * 1024)

                    body.byteStream().use { input ->
                        FileOutputStream(tmpFile).use { out ->
                            while (true) {
                                val n = input.read(buf)
                                if (n <= 0) break
                                out.write(buf, 0, n)
                                readSum += n
                                val pct = if (totalLen > 0L) {
                                    ((readSum * 100L) / totalLen).toInt().coerceIn(0, 99)
                                } else 50
                                if (pct != lastReportedPct) {
                                    lastReportedPct = pct
                                    onStatus(
                                        OtaUpdateStatus.Downloading(
                                            percent = pct,
                                            downloadedMb = readSum / 1048576f,
                                            totalMb = totalMb
                                        )
                                    )
                                }
                            }
                            out.flush()
                        }
                    }

                    // Verify APK ZIP magic header ('P', 'K')
                    if (tmpFile.length() < 100_000L) {
                        throw IllegalStateException("下载包体积异常 (${tmpFile.length()} B)")
                    }
                    val magic = ByteArray(2)
                    tmpFile.inputStream().use { it.read(magic) }
                    if (magic[0] != 0x50.toByte() || magic[1] != 0x4B.toByte()) {
                        throw IllegalStateException("安装包校验未通过")
                    }

                    if (destFile.exists()) destFile.delete()
                    if (!tmpFile.renameTo(destFile)) {
                        tmpFile.copyTo(destFile, overwrite = true)
                        tmpFile.delete()
                    }
                    destFile
                }
            }
        }

        resultFile.fold(
            onSuccess = { apkFile ->
                launchInstallerOrRequestPermission(appCtx, apkFile, onStatus)
            },
            onFailure = { err ->
                onStatus(OtaUpdateStatus.Error(err.message ?: "更新下载失败"))
            }
        )
    }

    fun launchInstallerOrRequestPermission(
        context: Context,
        apkFile: File,
        onStatus: (OtaUpdateStatus) -> Unit
    ) {
        if (!apkFile.exists()) {
            onStatus(OtaUpdateStatus.Idle)
            return
        }

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && !context.packageManager.canRequestPackageInstalls()) {
            pendingApkFile = apkFile
            onStatus(OtaUpdateStatus.WaitingInstallPermission)
            val permIntent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${context.packageName}")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            runCatching { context.startActivity(permIntent) }
            return
        }

        pendingApkFile = null
        onStatus(OtaUpdateStatus.Idle)
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            apkFile
        )
        val installIntent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, "application/vnd.android.package-archive")
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        runCatching { context.startActivity(installIntent) }
            .onFailure { onStatus(OtaUpdateStatus.Error("无法拉起系统安装器: ${it.message}")) }
    }

    fun resumePendingInstallIfPermitted(context: Context, onStatus: (OtaUpdateStatus) -> Unit) {
        val pending = pendingApkFile ?: return
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O || context.packageManager.canRequestPackageInstalls()) {
            launchInstallerOrRequestPermission(context.applicationContext, pending, onStatus)
        }
    }
}
