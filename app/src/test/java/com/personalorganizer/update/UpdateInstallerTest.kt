package com.personalorganizer.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.runTest
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayInputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class UpdateInstallerTest {
    @get:Rule
    val tempFolder = TemporaryFolder()

    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private class PassthroughCipher : TokenCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext
    }

    private class FakeApkDownloader(
        var handler: suspend (url: String, token: String?, target: File, onProgress: (Float) -> Unit) -> Unit,
    ) : ApkDownloader {
        var lastUrl: String? = null
        var lastToken: String? = null

        override suspend fun download(
            url: String,
            token: String?,
            target: File,
            onProgress: (Float) -> Unit,
        ) {
            lastUrl = url
            lastToken = token
            handler(url, token, target, onProgress)
        }
    }

    private class FakeApkVerifier(var valid: Boolean = true) : ApkVerifier {
        var calls = 0
        override fun verify(apkFile: File): Boolean {
            calls++
            return valid
        }
    }

    private class FakeSessionInstaller : ApkSessionInstaller {
        var installedFile: File? = null
        var calls = 0
        override fun install(apkFile: File) {
            calls++
            installedFile = apkFile
        }
    }

    private fun sampleRelease() = ReleaseInfo(
        version = "1.2.0",
        notes = "Correções",
        apkUrl = "https://github.com/owner/repo/releases/download/v1.2.0/app.apk",
        apkApiUrl = "https://api.github.com/repos/owner/repo/releases/assets/99",
        sizeBytes = 1024L,
    )

    @Test
    fun failedDownload_deletesPartialFile() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3))
            throw IOException("Network dropped")
        }
        val verifier = FakeApkVerifier(true)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        assertFailsWith<IOException> {
            installer.downloadAndInstall(sampleRelease()) {}
        }
        assertFalse(File(cacheDir, "update.apk").exists())
        assertEquals(0, verifier.calls)
        assertEquals(0, sessionInstaller.calls)
    }

    @Test
    fun usesApiUrlWhenTokenPresent() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        tokens.set("secret-token")
        val downloader = FakeApkDownloader { _, _, target, onProgress ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
            onProgress(1f)
        }
        val verifier = FakeApkVerifier(true)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        installer.downloadAndInstall(sampleRelease()) {}

        assertEquals(sampleRelease().apkApiUrl, downloader.lastUrl)
        assertEquals("secret-token", downloader.lastToken)
        assertEquals(1, verifier.calls)
        assertEquals(1, sessionInstaller.calls)
    }

    @Test
    fun usesPublicUrlWhenTokenAbsent() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val verifier = FakeApkVerifier(true)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        installer.downloadAndInstall(sampleRelease()) {}

        assertEquals(sampleRelease().apkUrl, downloader.lastUrl)
        assertEquals(null, downloader.lastToken)
        assertEquals(1, sessionInstaller.calls)
    }

    @Test
    fun verificationFailure_deletesFileAndDoesNotInstall() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val verifier = FakeApkVerifier(valid = false)
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        assertFailsWith<ApkVerificationException> {
            installer.downloadAndInstall(sampleRelease()) {}
        }
        assertFalse(File(cacheDir, "update.apk").exists())
        assertEquals(1, verifier.calls)
        assertEquals(0, sessionInstaller.calls)
    }

    @Test
    fun beforeInstall_runsAfterDownloadAndVerifyAndBeforeInstall() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val events = mutableListOf<String>()
        val installer = UpdateInstaller(
            downloader = object : ApkDownloader {
                override suspend fun download(url: String, token: String?, target: File, onProgress: (Float) -> Unit) {
                    events += "download"
                    target.parentFile?.mkdirs()
                    target.writeBytes(byteArrayOf(1, 2, 3))
                }
            },
            tokens = tokens,
            verifier = object : ApkVerifier {
                override fun verify(apkFile: File): Boolean {
                    events += "verify"
                    return true
                }
            },
            sessionInstaller = object : ApkSessionInstaller {
                override fun install(apkFile: File) {
                    events += "install"
                }
            },
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        installer.downloadAndInstall(sampleRelease(), beforeInstall = { events += "beforeInstall" }) {}

        assertEquals(listOf("download", "verify", "beforeInstall", "install"), events)
    }

    @Test
    fun beforeInstall_doesNotRunWhenVerificationFails() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = FakeApkVerifier(valid = false),
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )
        var beforeInstallCalls = 0

        assertFailsWith<ApkVerificationException> {
            installer.downloadAndInstall(sampleRelease(), beforeInstall = { beforeInstallCalls++ }) {}
        }

        assertEquals(0, beforeInstallCalls)
        assertEquals(0, sessionInstaller.calls)
    }

    @Test
    fun beforeInstall_failureAbortsInstallAndCleansUp() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(1, 2, 3, 4))
        }
        val sessionInstaller = FakeSessionInstaller()
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = FakeApkVerifier(valid = true),
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        assertFailsWith<IOException> {
            installer.downloadAndInstall(sampleRelease(), beforeInstall = { throw IOException("backup failed") }) {}
        }

        assertEquals(0, sessionInstaller.calls)
        assertFalse(File(cacheDir, "update.apk").exists())
    }

    @Test
    fun copyStreamWithLimit_reportsProgressAndWritesBytes() {
        val target = File(tempFolder.newFolder("dl"), "update.apk")
        val data = ByteArray(1000) { it.toByte() }
        val progresses = mutableListOf<Float>()

        copyStreamWithLimit(
            input = ByteArrayInputStream(data),
            target = target,
            totalBytes = data.size.toLong(),
            maxBytes = 2000L,
            bufferSize = 250,
            onProgress = { progresses.add(it) },
        )

        assertTrue(target.exists())
        assertEquals(1000, target.readBytes().size)
        assertTrue(progresses.isNotEmpty())
        assertEquals(1f, progresses.last())
    }

    @Test
    fun copyStreamWithLimit_exceedingMaxBytes_deletesPartialAndThrows() {
        val target = File(tempFolder.newFolder("dl2"), "update.apk")
        val data = ByteArray(500) { 1 }

        assertFailsWith<IOException> {
            copyStreamWithLimit(
                input = ByteArrayInputStream(data),
                target = target,
                totalBytes = -1L,
                maxBytes = 300L,
                bufferSize = 100,
                onProgress = {},
            )
        }
        assertFalse(target.exists())
    }

    @Test
    fun copyStreamWithLimit_streamError_deletesPartialAndThrows() {
        val target = File(tempFolder.newFolder("dl3"), "update.apk")
        val failingStream = object : InputStream() {
            var count = 0
            override fun read(): Int {
                count++
                if (count > 5) throw IOException("Broken pipe")
                return 42
            }
        }

        assertFailsWith<IOException> {
            copyStreamWithLimit(
                input = failingStream,
                target = target,
                totalBytes = 100L,
                maxBytes = 1000L,
                bufferSize = 4,
                onProgress = {},
            )
        }
        assertFalse(target.exists())
    }

    @Test
    fun signaturesMatch_enforcesSetEqualityForMultiSignerAndLineageForSingleSigner() {
        val certA = byteArrayOf(1, 2, 3)
        val certB = byteArrayOf(4, 5, 6)
        val certC = byteArrayOf(7, 8, 9)

        assertFalse(signaturesMatch(null, SignerInfo(listOf(certA))))
        assertFalse(signaturesMatch(SignerInfo(listOf(certA)), null))
        assertFalse(signaturesMatch(SignerInfo(emptyList()), SignerInfo(listOf(certA))))
        assertFalse(signaturesMatch(SignerInfo(listOf(certA)), SignerInfo(emptyList())))

        // Single signer without lineage
        assertTrue(signaturesMatch(SignerInfo(listOf(certA)), SignerInfo(listOf(byteArrayOf(1, 2, 3)))))
        assertFalse(signaturesMatch(SignerInfo(listOf(certA)), SignerInfo(listOf(certB))))

        // Single signer with lineage (key rotation A -> B)
        assertTrue(
            signaturesMatch(
                installed = SignerInfo(listOf(certA)),
                archive = SignerInfo(
                    currentDigests = listOf(certB),
                    historyDigests = listOf(certA, certB),
                    hasMultipleSigners = false,
                ),
            ),
        )

        // Multi-signer requires exact set equality (not .any / subset / superset)
        val multiAB = SignerInfo(listOf(certA, certB), hasMultipleSigners = true)
        val multiBA = SignerInfo(listOf(byteArrayOf(4, 5, 6), byteArrayOf(1, 2, 3)), hasMultipleSigners = true)
        val multiAC = SignerInfo(listOf(certA, certC), hasMultipleSigners = true)
        val multiABC = SignerInfo(listOf(certA, certB, certC), hasMultipleSigners = true)

        assertTrue(signaturesMatch(multiAB, multiBA))
        assertFalse(signaturesMatch(multiAB, SignerInfo(listOf(certA))))
        assertFalse(signaturesMatch(SignerInfo(listOf(certA)), multiAB))
        assertFalse(signaturesMatch(multiAB, multiAC))
        assertFalse(signaturesMatch(multiAB, multiABC))
    }

    @Test
    fun concurrentDownloadAndInstall_isSerializedAndUsesUniqueTempFiles() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val activeDownloads = AtomicInteger(0)
        val maxConcurrent = AtomicInteger(0)
        val downloadTargets = mutableListOf<File>()
        val verifierTargets = mutableListOf<File>()
        val installedFiles = mutableListOf<File>()

        val downloader = FakeApkDownloader { _, _, target, _ ->
            val current = activeDownloads.incrementAndGet()
            maxConcurrent.updateAndGet { max -> maxOf(max, current) }
            try {
                downloadTargets.add(target)
                delay(30)
                target.parentFile?.mkdirs()
                target.writeBytes(byteArrayOf(1, 2, 3, 4))
            } finally {
                activeDownloads.decrementAndGet()
            }
        }
        val verifier = object : ApkVerifier {
            override fun verify(apkFile: File): Boolean {
                verifierTargets.add(apkFile)
                return true
            }
        }
        val sessionInstaller = object : ApkSessionInstaller {
            override fun install(apkFile: File) {
                installedFiles.add(apkFile)
            }
        }
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = verifier,
            sessionInstaller = sessionInstaller,
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        val first = async { installer.downloadAndInstall(sampleRelease()) {} }
        val second = async { installer.downloadAndInstall(sampleRelease()) {} }
        awaitAll(first, second)

        assertEquals(1, maxConcurrent.get())
        assertEquals(2, downloadTargets.size)
        assertEquals(2, downloadTargets.map { it.name }.toSet().size)
        assertTrue(downloadTargets.none { it.name == "update.apk" })
        assertEquals(downloadTargets, verifierTargets)
        assertEquals(listOf(File(cacheDir, "update.apk"), File(cacheDir, "update.apk")), installedFiles)
    }

    @Test
    fun httpDownloader_requiresHttpsForInitialAndRedirectUrls() = runTest {
        val target = File(tempFolder.newFolder("http_dl"), "update.apk")
        val downloader = HttpApkDownloader(
            openConnection = { error("Should not open connection for non-HTTPS URL") },
        )

        assertFailsWith<IOException> {
            downloader.download("http://example.com/app.apk", "tok", target) {}
        }

        val redirectToHttp = HttpApkDownloader(
            openConnection = { url ->
                object : HttpURLConnection(url) {
                    override fun disconnect() {}
                    override fun usingProxy() = false
                    override fun connect() {}
                    override fun getResponseCode() = 302
                    override fun getHeaderField(name: String?): String? =
                        if (name.equals("Location", ignoreCase = true)) "http://insecure.example.com/app.apk" else null
                }
            },
        )

        assertFailsWith<IOException> {
            redirectToHttp.download("https://api.github.com/asset", "tok", target) {}
        }
    }

    @Test
    fun httpDownloader_stripsAuthorizationOnSchemeHostOrPortChange() = runTest {
        val target = File(tempFolder.newFolder("auth_dl"), "update.apk")
        val seenAuthHeaders = mutableListOf<Pair<String, String?>>()

        fun runRedirectChain(urls: List<String>) {
            seenAuthHeaders.clear()
            var index = 0
            val downloader = HttpApkDownloader(
                openConnection = { url ->
                    val currentIdx = index++
                    object : HttpURLConnection(url) {
                        private val headers = mutableMapOf<String, String>()
                        override fun setRequestProperty(key: String?, value: String?) {
                            if (key != null && value != null) headers[key] = value
                        }
                        override fun disconnect() {}
                        override fun usingProxy() = false
                        override fun connect() {}
                        override fun getResponseCode(): Int {
                            seenAuthHeaders.add(url.toString() to headers["Authorization"])
                            return if (currentIdx < urls.lastIndex) 302 else 200
                        }
                        override fun getHeaderField(name: String?): String? =
                            if (currentIdx < urls.lastIndex && name.equals("Location", ignoreCase = true)) {
                                urls[currentIdx + 1]
                            } else {
                                null
                            }
                        override fun getContentLengthLong() = 3L
                        override fun getInputStream() = ByteArrayInputStream(byteArrayOf(1, 2, 3))
                    }
                },
            )
            kotlinx.coroutines.runBlocking {
                downloader.download(urls.first(), "secret-token", target) {}
            }
        }

        // Same scheme, host, effective port (443 == default) -> keeps Authorization
        runRedirectChain(
            listOf(
                "https://api.github.com/repos/o/r/assets/1",
                "https://api.github.com:443/repos/o/r/assets/2",
            ),
        )
        assertEquals(
            listOf<Pair<String, String?>>(
                "https://api.github.com/repos/o/r/assets/1" to "Bearer secret-token",
                "https://api.github.com:443/repos/o/r/assets/2" to "Bearer secret-token",
            ),
            seenAuthHeaders,
        )

        // Port change -> strips Authorization
        runRedirectChain(
            listOf(
                "https://api.github.com/repos/o/r/assets/1",
                "https://api.github.com:8443/repos/o/r/assets/2",
            ),
        )
        assertEquals(
            listOf(
                "https://api.github.com/repos/o/r/assets/1" to "Bearer secret-token",
                "https://api.github.com:8443/repos/o/r/assets/2" to null,
            ),
            seenAuthHeaders,
        )

        // Host change -> strips Authorization
        runRedirectChain(
            listOf(
                "https://api.github.com/repos/o/r/assets/1",
                "https://objects.githubusercontent.com/app.apk",
            ),
        )
        assertEquals(
            listOf(
                "https://api.github.com/repos/o/r/assets/1" to "Bearer secret-token",
                "https://objects.githubusercontent.com/app.apk" to null,
            ),
            seenAuthHeaders,
        )
    }

    @Test
    fun cancellationException_isRethrownAndDeletesPartial() = runTest {
        val cacheDir = tempFolder.newFolder("updates")
        val tokens = TokenStore(InMemoryPreferencesDataStore(), PassthroughCipher())
        val downloader = FakeApkDownloader { _, _, target, _ ->
            target.parentFile?.mkdirs()
            target.writeBytes(byteArrayOf(9, 9))
            throw CancellationException("Cancelled")
        }
        val installer = UpdateInstaller(
            downloader = downloader,
            tokens = tokens,
            verifier = FakeApkVerifier(true),
            sessionInstaller = FakeSessionInstaller(),
            updatesDir = cacheDir,
            canInstallCheck = { true },
            openSettingsAction = {},
        )

        assertFailsWith<CancellationException> {
            installer.downloadAndInstall(sampleRelease()) {}
        }
        assertFalse(File(cacheDir, "update.apk").exists())
    }
}
