package com.personalorganizer.update

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.io.IOException
import java.time.Clock
import java.time.Instant
import java.time.ZoneOffset
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertIs
import kotlin.test.assertNull

class UpdateRepositoryTest {
    private class InMemoryPreferencesDataStore : DataStore<Preferences> {
        private val state = MutableStateFlow(emptyPreferences())
        override val data: Flow<Preferences> = state
        override suspend fun updateData(transform: suspend (t: Preferences) -> Preferences): Preferences {
            val updated = transform(state.value)
            state.value = updated
            return updated
        }
    }

    private class MutableClock(private var now: Instant) : Clock() {
        override fun getZone() = ZoneOffset.UTC
        override fun withZone(zone: java.time.ZoneId) = this
        override fun instant(): Instant = now
        fun advanceHours(hours: Long) {
            now = now.plusSeconds(hours * 3600)
        }
    }

    private class FakeReleaseApi(
        var handler: suspend (repo: String, token: String?) -> Pair<Int, String?>,
    ) : ReleaseApi {
        var calls = 0
        var lastToken: String? = null
        override suspend fun latest(repo: String, token: String?): Pair<Int, String?> {
            calls++
            lastToken = token
            return handler(repo, token)
        }
    }

    private class PassthroughCipher : TokenCipher {
        override fun encrypt(plaintext: ByteArray): ByteArray = plaintext
        override fun decrypt(ciphertext: ByteArray): ByteArray = ciphertext
    }

    private fun releaseJson(tag: String = "v1.2.0"): String = """
        {
          "tag_name": "$tag",
          "draft": false,
          "prerelease": false,
          "body": "Notas da versão",
          "assets": [
            {
              "name": "app.apk",
              "browser_download_url": "https://example.com/app.apk",
              "url": "https://api.github.com/repos/o/r/releases/assets/1",
              "size": 1024
            }
          ]
        }
    """.trimIndent()

    private fun createDeps(
        clock: Clock,
        api: ReleaseApi,
        currentVersion: String = "1.0.0",
        repo: String = "owner/repo",
    ): Triple<UpdateRepository, SettingsRepository, TokenStore> {
        val settingsDs = InMemoryPreferencesDataStore()
        val secureDs = InMemoryPreferencesDataStore()
        val settings = SettingsRepository(settingsDs)
        val tokens = TokenStore(secureDs, PassthroughCipher())
        val updateRepo = UpdateRepository(
            api = api,
            tokens = tokens,
            settings = settings,
            clock = clock,
            currentVersion = currentVersion,
            repo = repo,
        )
        return Triple(updateRepo, settings, tokens)
    }

    @Test
    fun checkIfDue_skipsWithin24h() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 200 to releaseJson("v1.0.0") }
        val (repo, settings, _) = createDeps(clock, api)

        settings.setLastUpdateCheckAt(clock.millis())
        clock.advanceHours(23)

        val result = repo.checkIfDue()
        assertNull(result)
        assertEquals(0, api.calls)
    }

    @Test
    fun checkIfDue_runsAfter24h_andSavesTime() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 200 to releaseJson("v1.2.0") }
        val (repo, settings, _) = createDeps(clock, api)

        settings.setLastUpdateCheckAt(clock.millis())
        assertEquals(clock.millis(), settings.settings.first().lastUpdateCheckAt)
        clock.advanceHours(25)

        val result = repo.checkIfDue()
        assertIs<CheckResult.Available>(result)
        assertEquals(1, api.calls)
        assertEquals(clock.millis(), settings.settings.first().lastUpdateCheckAt)
    }

    @Test
    fun available_setWhenNewer() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 200 to releaseJson("v1.2.0") }
        val (repo, _, _) = createDeps(clock, api, currentVersion = "1.0.0")

        val result = repo.checkNow()
        val available = assertIs<CheckResult.Available>(result)
        assertEquals("1.2.0", available.release.version)
        assertEquals(available.release, repo.available.value)
    }

    @Test
    fun upToDate_whenSameVersion() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 200 to releaseJson("v1.0.0") }
        val (repo, _, _) = createDeps(clock, api, currentVersion = "1.0.0")

        val result = repo.checkNow()
        assertIs<CheckResult.UpToDate>(result)
        assertNull(repo.available.value)
    }

    @Test
    fun notFound_mapped() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 404 to null }
        val (repo, _, _) = createDeps(clock, api)

        assertIs<CheckResult.NotFound>(repo.checkNow())
    }

    @Test
    fun unauthorized_mapped() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 401 to null }
        val (repo, _, _) = createDeps(clock, api)
        assertIs<CheckResult.Unauthorized>(repo.checkNow())

        api.handler = { _, _ -> 403 to null }
        assertIs<CheckResult.Unauthorized>(repo.checkNow())
    }

    @Test
    fun notConfigured_whenRepoEmpty() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 200 to releaseJson() }
        val (repo, _, _) = createDeps(clock, api, repo = "   ")

        assertIs<CheckResult.NotConfigured>(repo.checkNow())
        assertEquals(0, api.calls)
    }

    @Test
    fun offline_silentInAutomaticCheck() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> throw IOException("No network") }
        val (repo, settings, _) = createDeps(clock, api)

        assertIs<CheckResult.Offline>(repo.checkNow())
        assertNull(repo.checkIfDue())
        assertNull(settings.settings.first().lastUpdateCheckAt)
    }

    @Test
    fun tokenSentWhenPresent() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 200 to releaseJson() }
        val (repo, _, tokens) = createDeps(clock, api)

        tokens.set("secret_token")
        repo.checkNow()
        assertEquals("secret_token", api.lastToken)
    }

    @Test
    fun cancellation_rethrown() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> throw CancellationException("cancelled") }
        val (repo, _, _) = createDeps(clock, api)

        assertFailsWith<CancellationException> {
            repo.checkNow()
        }
    }

    @Test
    fun rateLimit_isFailedNotUnauthorized() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 429 to null }
        val (repo, _, _) = createDeps(clock, api)
        assertEquals(CheckResult.Failed(429), repo.checkNow())
    }

    @Test
    fun httpError_recordsAttempt_soAutomaticCheckBacksOff() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 500 to null }
        val (repo, settings, _) = createDeps(clock, api)
        assertNull(repo.checkIfDue())
        assertEquals(clock.millis(), settings.settings.first().lastUpdateCheckAt)
        clock.advanceHours(1)
        assertNull(repo.checkIfDue())
        assertEquals(1, api.calls)
    }

    @Test
    fun checkIfDue_runsWhenClockMovedBackwards() = runTest {
        val clock = MutableClock(Instant.parse("2026-12-20T10:00:00Z"))
        val api = FakeReleaseApi { _, _ -> 200 to releaseJson("v1.2.0") }
        val (repo, settings, _) = createDeps(clock, api)
        settings.setLastUpdateCheckAt(clock.millis())
        clock.advanceHours(-5)
        assertIs<CheckResult.Available>(repo.checkIfDue())
        assertEquals(1, api.calls)
    }
}
