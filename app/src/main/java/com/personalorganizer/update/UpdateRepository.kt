package com.personalorganizer.update

import com.personalorganizer.core.isNewer
import com.personalorganizer.data.settings.SettingsRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import java.io.IOException
import java.time.Clock

class UpdateRepository(
    private val api: ReleaseApi,
    private val tokens: TokenStore,
    private val settings: SettingsRepository,
    private val clock: Clock,
    private val currentVersion: String,
    private val repo: String,
) {
    private val _available = MutableStateFlow<ReleaseInfo?>(null)
    val available: StateFlow<ReleaseInfo?> = _available.asStateFlow()

    suspend fun checkIfDue(): CheckResult? {
        if (repo.isBlank()) return null
        val lastCheck = settings.settings.first().lastUpdateCheckAt
        val now = clock.millis()
        if (lastCheck != null && now >= lastCheck && now - lastCheck < CHECK_INTERVAL_MS) {
            return null
        }
        return when (val result = checkNow()) {
            is CheckResult.Available, CheckResult.UpToDate -> result
            CheckResult.NotConfigured,
            CheckResult.NotFound,
            CheckResult.Unauthorized,
            CheckResult.Offline,
            is CheckResult.Failed -> null
        }
    }

    suspend fun checkNow(): CheckResult {
        val trimmedRepo = repo.trim()
        if (trimmedRepo.isEmpty()) return CheckResult.NotConfigured

        val token = tokens.get()
        val (code, body) = try {
            api.latest(trimmedRepo, token)
        } catch (e: CancellationException) {
            throw e
        } catch (_: IOException) {
            return CheckResult.Offline
        } catch (_: Throwable) {
            return CheckResult.Failed(null)
        }

        if (code >= 0) settings.setLastUpdateCheckAt(clock.millis())
        return when (code) {
            in 200..299 -> {
                val release = body?.let(::parseLatestRelease)
                if (release != null && isNewer(release.version, currentVersion)) {
                    _available.value = release
                    CheckResult.Available(release)
                } else {
                    _available.value = null
                    CheckResult.UpToDate
                }
            }
            404 -> CheckResult.NotFound
            401, 403 -> CheckResult.Unauthorized
            else -> if (code < 0) CheckResult.Offline else CheckResult.Failed(code)
        }
    }

    companion object {
        const val CHECK_INTERVAL_MS = 24L * 60L * 60L * 1000L
    }
}
