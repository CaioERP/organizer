import org.gradle.api.GradleException
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.androidx.room)
    alias(libs.plugins.roborazzi)
}

val semverRegex = Regex("""^\d+\.\d+\.\d+$""")
val rawReleaseVersion = providers.gradleProperty("releaseVersion").orNull?.takeIf { it.isNotBlank() }
    ?: providers.environmentVariable("RELEASE_VERSION").orNull?.takeIf { it.isNotBlank() }

if (rawReleaseVersion != null && !semverRegex.matches(rawReleaseVersion)) {
    throw GradleException("Versão inválida: $rawReleaseVersion")
}
val resolvedVersionName = rawReleaseVersion ?: "0.0.0-dev"
val resolvedVersionCode = rawReleaseVersion?.split('.')?.map { it.toInt() }
    ?.let { it[0] * 10000 + it[1] * 100 + it[2] } ?: 1

val keystoreFile = providers.environmentVariable("KEYSTORE_FILE").orNull?.takeIf { it.isNotBlank() }
val keystorePassword = providers.environmentVariable("KEYSTORE_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val keyAliasEnv = providers.environmentVariable("KEY_ALIAS").orNull?.takeIf { it.isNotBlank() }
val keyPasswordEnv = providers.environmentVariable("KEY_PASSWORD").orNull?.takeIf { it.isNotBlank() }
val hasReleaseSigning = keystoreFile != null &&
    keystorePassword != null &&
    keyAliasEnv != null &&
    keyPasswordEnv != null

val updateRepo = providers.gradleProperty("updateRepo").orNull?.trim().orEmpty()
val escapedUpdateRepo = updateRepo.replace("\\", "\\\\").replace("\"", "\\\"")

android {
    namespace = "com.personalorganizer"
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    defaultConfig {
        applicationId = "com.personalorganizer.app"
        minSdk = 26
        targetSdk = 37
        versionCode = resolvedVersionCode
        versionName = resolvedVersionName

        buildConfigField("String", "UPDATE_REPO", "\"$escapedUpdateRepo\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = rootProject.file(keystoreFile!!)
                storePassword = keystorePassword
                keyAlias = keyAliasEnv
                keyPassword = keyPasswordEnv
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = false
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests {
            isIncludeAndroidResources = true
            all {
                // O padrão do Gradle (512 MB) não comporta a suíte inteira com Robolectric.
                it.maxHeapSize = "2g"
                if (!project.hasProperty("screenshots")) {
                    it.exclude("com/personalorganizer/screenshots/**")
                }
            }
        }
    }

    roborazzi {
        outputDir.set(rootProject.layout.projectDirectory.dir("docs/screenshots"))
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

room {
    schemaDirectory("$projectDir/schemas")
}

dependencies {
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.exifinterface)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)

    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.datastore.preferences)

    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)

    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.kotlin.test)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.roborazzi)
    testImplementation(libs.roborazzi.compose)
    testImplementation(libs.roborazzi.junit.rule)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.glance.appwidget.testing)
    testImplementation(libs.androidx.work.testing)
}
