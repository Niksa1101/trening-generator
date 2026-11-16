import com.android.build.api.artifact.SingleArtifact
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.junit5.android)
}

@Suppress("UNCHECKED_CAST")
val securityLintChecks = rootProject.extra["securityLintChecks"] as List<String>

// versionCode = major * 10000 + minor * 100 + patch iz `app.versionName` (TECH 11.3)
val appVersionName: String = providers.gradleProperty("app.versionName").get()
val appVersionCode: Int =
    run {
        val parts = appVersionName.split('.').map { it.toIntOrNull() }
        require(parts.size == 3 && parts.none { it == null }) {
            "app.versionName mora biti semver major.minor.patch, a nadjeno je '$appVersionName'"
        }
        val (major, minor, patch) = parts.map { it ?: 0 }
        major * 10_000 + minor * 100 + patch
    }

// Potpis (TECH 11.2): keystore.properties postoji samo kod korisnika; bez njega release ostaje nepotpisan.
val keystorePropertiesFile: File = rootProject.file("keystore.properties")
val hasReleaseKeystore: Boolean = keystorePropertiesFile.exists()

android {
    namespace = "dev.trening.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "dev.trening"
        minSdk = 34
        targetSdk = 36
        versionCode = appVersionCode
        versionName = appVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                val props = Properties().apply { keystorePropertiesFile.inputStream().use(::load) }

                // Poruka navodi samo IME ključa, nikad vrednost (TECH 2.5).
                fun required(name: String): String =
                    requireNotNull(props.getProperty(name)) { "keystore.properties: nedostaje '$name'" }

                storeFile = rootProject.file(required("storeFile"))
                storePassword = required("storePassword")
                keyAlias = required("keyAlias")
                keyPassword = required("keyPassword")
            }
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            // FLAG_SECURE se u debug-u moze iskljuciti radi screenshot-a: -Papp.debugSecureScreens=false (TECH 6.5)
            val debugSecure = providers.gradleProperty("app.debugSecureScreens").orElse("true").get()
            buildConfigField("boolean", "SECURE_SCREENS", debugSecure)
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            buildConfigField("boolean", "SECURE_SCREENS", "true")
            if (hasReleaseKeystore) {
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

    lint {
        error += securityLintChecks
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }
}

dependencies {
    implementation(project(":engine"))
    implementation(project(":data"))
    implementation(project(":core:designsystem"))

    val composeBom = platform(libs.compose.bom)
    implementation(composeBom)
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.ui.tooling.preview)
    debugImplementation(libs.compose.ui.tooling)
    debugImplementation(libs.compose.ui.test.manifest)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testRuntimeOnly(libs.junit.vintage.engine)
    testRuntimeOnly(libs.junit.platform.launcher)
    testImplementation(libs.junit4)
    testImplementation(libs.kotest.property)
    testImplementation(libs.turbine)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
    testImplementation(composeBom)
    testImplementation(libs.compose.ui.test.junit4)
    testImplementation(libs.room.testing)

    androidTestImplementation(composeBom)
    androidTestImplementation(libs.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
}

// Bez mreze (TECH 6.5): spojeni release manifest ne sme imati INTERNET ni ACCESS_NETWORK_STATE.
abstract class CheckNoInternetTask : DefaultTask() {
    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val mergedManifest: RegularFileProperty

    @TaskAction
    fun check() {
        val manifest = mergedManifest.get().asFile.readText()
        val forbidden = listOf("android.permission.INTERNET", "android.permission.ACCESS_NETWORK_STATE")
        val found =
            forbidden.filter { permission ->
                val declaration = "<uses-permission[^>]*android:name=\"" + Regex.escape(permission) + "\""
                Regex(declaration).containsMatchIn(manifest)
            }
        if (found.isNotEmpty()) {
            throw GradleException("Release manifest ima zabranjene dozvole (TECH 6.5): ${found.joinToString()}")
        }
    }
}

androidComponents {
    onVariants(selector().withBuildType("release")) { variant ->
        val checkNoInternet =
            tasks.register<CheckNoInternetTask>("checkNoInternet") {
                group = "verification"
                description = "Pada ako spojeni release manifest ima INTERNET ili ACCESS_NETWORK_STATE"
                mergedManifest.set(variant.artifacts.get(SingleArtifact.MERGED_MANIFEST))
            }
        tasks.named("check") { dependsOn(checkNoInternet) }
    }
}

// Nepotpisan release: upozorenje na kraju assembleRelease (keystore pravi korisnik, TECH 2.5)
tasks.matching { it.name == "assembleRelease" }.configureEach {
    if (!hasReleaseKeystore) {
        doLast {
            logger.warn(
                "WARNING: android/keystore.properties ne postoji, release APK je NEPOTPISAN " +
                    "(app-release-unsigned.apk) i ne moze se instalirati. Korisnik pravi keystore po TECH 2.5.",
            )
        }
    }
}
