package com.personalorganizer.core

private val SEMVER_REGEX = Regex("""^\d+\.\d+\.\d+$""")

fun versionCodeOf(name: String): Int {
    require(SEMVER_REGEX.matches(name)) { "Versão inválida: $name" }
    val (major, minor, patch) = name.split('.').map { it.toInt() }
    return major * 10000 + minor * 100 + patch
}
