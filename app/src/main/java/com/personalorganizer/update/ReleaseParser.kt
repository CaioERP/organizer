package com.personalorganizer.update

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

data class ReleaseInfo(
    val version: String,
    val notes: String,
    val apkUrl: String,
    val apkApiUrl: String,
    val sizeBytes: Long,
)

@Serializable
private data class GitHubAssetDto(
    val name: String = "",
    @SerialName("browser_download_url")
    val browserDownloadUrl: String = "",
    val url: String = "",
    val size: Long = 0L,
)

@Serializable
private data class GitHubReleaseDto(
    @SerialName("tag_name")
    val tagName: String = "",
    val draft: Boolean = false,
    val prerelease: Boolean = false,
    val body: String? = null,
    val assets: List<GitHubAssetDto> = emptyList(),
)

private val releaseJson = Json {
    ignoreUnknownKeys = true
}

fun parseLatestRelease(json: String): ReleaseInfo? {
    val dto = try {
        releaseJson.decodeFromString<GitHubReleaseDto>(json)
    } catch (_: Exception) {
        return null
    }
    if (dto.draft || dto.prerelease) return null
    val version = dto.tagName.trim().removePrefix("v")
    if (version.isBlank()) return null

    val apk = dto.assets
        .filter { it.name.endsWith(".apk", ignoreCase = true) }
        .singleOrNull()
        ?: return null
    if (apk.browserDownloadUrl.isBlank() || apk.url.isBlank()) return null

    return ReleaseInfo(
        version = version,
        notes = dto.body.orEmpty(),
        apkUrl = apk.browserDownloadUrl,
        apkApiUrl = apk.url,
        sizeBytes = apk.size,
    )
}
