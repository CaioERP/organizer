package com.personalorganizer.core

private val SEMVER_REGEX = Regex("""^\d+\.\d+\.\d+$""")

fun versionCodeOf(name: String): Int {
    require(SEMVER_REGEX.matches(name)) { "Versão inválida: $name" }
    val (major, minor, patch) = name.split('.').map { it.toInt() }
    return major * 10000 + minor * 100 + patch
}

fun isNewer(candidate: String, current: String): Boolean {
    val candidateParts = parseSemver(candidate) ?: return false
    if (current == "0.0.0-dev") return true
    val currentParts = parseSemver(current) ?: return false
    for (i in 0..2) {
        if (candidateParts[i] != currentParts[i]) {
            return candidateParts[i] > currentParts[i]
        }
    }
    return false
}

private fun parseSemver(version: String): List<Int>? {
    if (!SEMVER_REGEX.matches(version)) return null
    return version.split('.').mapNotNull { it.toIntOrNull() }.takeIf { it.size == 3 }
}
