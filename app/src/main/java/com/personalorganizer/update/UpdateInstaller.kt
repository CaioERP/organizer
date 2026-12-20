package com.personalorganizer.update

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageInfo
import android.content.pm.PackageInstaller
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.security.MessageDigest

interface ApkDownloader {
    suspend fun download(url: String, token: String?, target: File, onProgress: (Float) -> Unit)
}

interface ApkVerifier {
    fun verify(apkFile: File): Boolean
}

interface ApkSessionInstaller {
    fun install(apkFile: File)
}

class ApkVerificationException : IOException("APK verification failed")

internal fun copyStreamWithLimit(
    input: InputStream,
    target: File,
    totalBytes: Long,
    maxBytes: Long,
    bufferSize: Int = 16 * 1024,
    onProgress: (Float) -> Unit,
) {
    target.parentFile?.mkdirs()
    var completed = false
    try {
        val buf = ByteArray(bufferSize)
        var written = 0L
        input.use { inStream ->
            FileOutputStream(target).use { outStream ->
                while (true) {
                    if (Thread.currentThread().isInterrupted) {
                        throw InterruptedException("Download cancelled")
                    }
                    val read = inStream.read(buf)
                    if (read <= 0) break
                    written += read
                    if (written > maxBytes) {
                        throw IOException("APK exceeds maximum allowed size")
                    }
                    outStream.write(buf, 0, read)
                    if (totalBytes > 0L) {
                        onProgress((written.toFloat() / totalBytes.toFloat()).coerceIn(0f, 1f))
                    }
                }
                outStream.flush()
            }
        }
        completed = true
    } finally {
        if (!completed) {
            target.delete()
        }
    }
}

internal fun signaturesMatch(installed: List<ByteArray>, archive: List<ByteArray>): Boolean {
    if (installed.isEmpty() || archive.isEmpty()) return false
    return installed.any { inst -> archive.any { arch -> inst.contentEquals(arch) } }
}

class HttpApkDownloader(
    private val maxBytes: Long = MAX_APK_BYTES,
    private val connectTimeoutMs: Int = 15_000,
    private val readTimeoutMs: Int = 30_000,
) : ApkDownloader {
    override suspend fun download(
        url: String,
        token: String?,
        target: File,
        onProgress: (Float) -> Unit,
    ) {
        try {
            withContext(Dispatchers.IO) {
                runInterruptible {
                    downloadBlocking(url, token, target, onProgress)
                }
            }
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
    }

    private fun downloadBlocking(
        startUrl: String,
        token: String?,
        target: File,
        onProgress: (Float) -> Unit,
    ) {
        var currentUrl = URL(startUrl)
        var sendAuth = !token.isNullOrBlank()
        var redirects = 0

        while (true) {
            val conn = (currentUrl.openConnection() as? HttpURLConnection)
                ?: throw IOException("Unable to open HTTP connection")
            try {
                conn.instanceFollowRedirects = false
                conn.connectTimeout = connectTimeoutMs
                conn.readTimeout = readTimeoutMs
                conn.requestMethod = "GET"
                conn.setRequestProperty("Accept", "application/octet-stream")
                conn.setRequestProperty("X-GitHub-Api-Version", "2022-11-28")
                conn.setRequestProperty("User-Agent", "PersonalOrganizer")
                if (sendAuth && !token.isNullOrBlank()) {
                    conn.setRequestProperty("Authorization", "Bearer $token")
                }

                val code = conn.responseCode
                if (code in REDIRECT_CODES) {
                    if (redirects >= MAX_REDIRECTS) {
                        throw IOException("Too many redirects")
                    }
                    val location = conn.getHeaderField("Location")
                        ?: throw IOException("Redirect without Location")
                    val nextUrl = URL(currentUrl, location)
                    if (!nextUrl.host.equals(currentUrl.host, ignoreCase = true)) {
                        sendAuth = false
                    }
                    currentUrl = nextUrl
                    redirects++
                    continue
                }

                if (code !in 200..299) {
                    throw IOException("HTTP $code")
                }

                val contentLength = conn.contentLengthLong
                if (contentLength > maxBytes) {
                    throw IOException("APK exceeds maximum allowed size")
                }

                copyStreamWithLimit(
                    input = conn.inputStream,
                    target = target,
                    totalBytes = contentLength,
                    maxBytes = maxBytes,
                    onProgress = onProgress,
                )
                return
            } finally {
                conn.disconnect()
            }
        }
    }

    companion object {
        const val MAX_APK_BYTES = 150L * 1024L * 1024L
        private const val MAX_REDIRECTS = 5
        private val REDIRECT_CODES = setOf(301, 302, 303, 307, 308)
    }
}

class AndroidApkVerifier(private val context: Context) : ApkVerifier {
    override fun verify(apkFile: File): Boolean {
        val pm = context.packageManager
        val installed = getInstalledPackageInfo(pm, context.packageName) ?: return false
        val archive = getArchivePackageInfo(pm, apkFile.absolutePath) ?: return false
        if (archive.packageName != context.packageName) return false

        val installedCerts = extractSignerDigests(installed)
        val archiveCerts = extractSignerDigests(archive)
        return signaturesMatch(installedCerts, archiveCerts)
    }

    @Suppress("DEPRECATION")
    private fun getInstalledPackageInfo(pm: PackageManager, pkg: String): PackageInfo? {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getPackageInfo(
                    pkg,
                    PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
                )
            } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNING_CERTIFICATES)
            } else {
                pm.getPackageInfo(pkg, PackageManager.GET_SIGNATURES)
            }
        } catch (_: PackageManager.NameNotFoundException) {
            null
        }
    }

    @Suppress("DEPRECATION")
    private fun getArchivePackageInfo(pm: PackageManager, path: String): PackageInfo? {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageArchiveInfo(
                path,
                PackageManager.PackageInfoFlags.of(PackageManager.GET_SIGNING_CERTIFICATES.toLong()),
            )
        } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNING_CERTIFICATES)
        } else {
            pm.getPackageArchiveInfo(path, PackageManager.GET_SIGNATURES)
        }
    }

    @Suppress("DEPRECATION")
    private fun extractSignerDigests(info: PackageInfo): List<ByteArray> {
        val signatures = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val signingInfo = info.signingInfo ?: return emptyList()
            if (signingInfo.hasMultipleSigners()) {
                signingInfo.apkContentsSigners
            } else {
                signingInfo.signingCertificateHistory
            }
        } else {
            info.signatures
        } ?: return emptyList()

        val digest = MessageDigest.getInstance("SHA-256")
        return signatures.map { sig -> digest.digest(sig.toByteArray()) }
    }
}

class PackageManagerSessionInstaller(private val context: Context) : ApkSessionInstaller {
    override fun install(apkFile: File) {
        val packageInstaller = context.packageManager.packageInstaller
        val params = PackageInstaller.SessionParams(PackageInstaller.SessionParams.MODE_FULL_INSTALL).apply {
            setAppPackageName(context.packageName)
        }
        val sessionId = packageInstaller.createSession(params)
        val session = packageInstaller.openSession(sessionId)
        var committed = false
        try {
            FileInputStream(apkFile).use { input ->
                session.openWrite("base.apk", 0, apkFile.length()).use { output ->
                    input.copyTo(output)
                    session.fsync(output)
                }
            }
            val intent = Intent(context, InstallResultReceiver::class.java)
            val flags = PendingIntent.FLAG_UPDATE_CURRENT or
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) PendingIntent.FLAG_MUTABLE else 0
            val pendingIntent = PendingIntent.getBroadcast(context, sessionId, intent, flags)
            session.commit(pendingIntent.intentSender)
            committed = true
        } finally {
            if (!committed) {
                try {
                    session.abandon()
                } catch (_: Exception) {
                    // Session already closed or invalid
                }
            }
            session.close()
        }
    }
}

class UpdateInstaller(
    private val downloader: ApkDownloader,
    private val tokens: TokenStore,
    private val verifier: ApkVerifier,
    private val sessionInstaller: ApkSessionInstaller,
    private val updatesDir: File,
    private val canInstallCheck: () -> Boolean,
    private val openSettingsAction: () -> Unit,
) {
    constructor(
        context: Context,
        downloader: ApkDownloader = HttpApkDownloader(),
        tokens: TokenStore,
        verifier: ApkVerifier = AndroidApkVerifier(context.applicationContext),
        sessionInstaller: ApkSessionInstaller = PackageManagerSessionInstaller(context.applicationContext),
    ) : this(
        downloader = downloader,
        tokens = tokens,
        verifier = verifier,
        sessionInstaller = sessionInstaller,
        updatesDir = File(context.applicationContext.cacheDir, "updates"),
        canInstallCheck = { context.applicationContext.packageManager.canRequestPackageInstalls() },
        openSettingsAction = {
            val appCtx = context.applicationContext
            val intent = Intent(
                Settings.ACTION_MANAGE_UNKNOWN_APP_SOURCES,
                Uri.parse("package:${appCtx.packageName}"),
            ).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            try {
                appCtx.startActivity(intent)
            } catch (_: Exception) {
                // System settings unavailable
            }
        },
    )

    suspend fun downloadAndInstall(release: ReleaseInfo, onProgress: (Float) -> Unit) {
        val token = tokens.get()?.takeIf { it.isNotBlank() }
        val url = if (token != null) release.apkApiUrl else release.apkUrl
        val target = File(updatesDir, "update.apk")

        try {
            downloader.download(url, token, target, onProgress)
            val valid = withContext(Dispatchers.IO) {
                verifier.verify(target)
            }
            if (!valid) {
                target.delete()
                throw ApkVerificationException()
            }
            withContext(Dispatchers.IO) {
                sessionInstaller.install(target)
            }
        } catch (e: CancellationException) {
            target.delete()
            throw e
        } catch (t: Throwable) {
            target.delete()
            throw t
        }
    }

    fun canInstall(): Boolean = canInstallCheck()

    fun openInstallPermissionSettings() = openSettingsAction()
}
