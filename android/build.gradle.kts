import com.android.build.api.variant.AndroidComponentsExtension
import com.android.build.api.variant.HasUnitTestBuilder
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinCompile
import org.jlleitschuh.gradle.ktlint.KtlintExtension

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.room) apply false
    alias(libs.plugins.junit5.android) apply false
    alias(libs.plugins.kover) apply false
    alias(libs.plugins.ktlint)
}

// Bezbednosne Android Lint provere se tretiraju kao greske (TECH 2.4); koristi ih svaki Android modul.
extra["securityLintChecks"] =
    listOf(
        "AllowBackup",
        "ExportedContentProvider",
        "ExportedReceiver",
        "ExportedService",
        "HardcodedDebugMode",
        "PackageManagerGetSignatures",
        "SetJavaScriptEnabled",
        "TrustAllX509TrustManager",
        "UnprotectedSMSBroadcastReceiver",
        "UnsafeIntentLaunch",
        "UnsafeProtectedBroadcastReceiver",
        "UnspecifiedImmutableFlag",
        "WorldReadableFiles",
        "WorldWriteableFiles",
    )

subprojects {
    // Bytecode jvmTarget 17 za sve module (TECH 1)
    tasks.withType<KotlinCompile>().configureEach {
        compilerOptions.jvmTarget.set(JvmTarget.JVM_17)
    }

    // Lokalni testovi se pokrecu samo za debug (Compose ui-test-manifest je debug-only, a test varijante su iste)
    plugins.withId("com.android.base") {
        extensions.configure<AndroidComponentsExtension<*, *, *>>("androidComponents") {
            beforeVariants(selector().withBuildType("release")) { builder ->
                (builder as? HasUnitTestBuilder)?.enableUnitTest = false
            }
        }
    }
}

// ktlint (ktlint_official, Compose pravila) na root-u i svim list modulima; `:core` je samo kontejner.
allprojects {
    if (path == ":core") return@allprojects
    apply(plugin = "org.jlleitschuh.gradle.ktlint")
    dependencies {
        add("ktlintRuleset", rootProject.libs.compose.rules.ktlint)
    }
    extensions.configure<KtlintExtension> {
        version.set(rootProject.libs.versions.ktlint)
    }
}

// Agregat za pre commit (TECH 2.4): ktlintCheck lintDebug test :engine:koverVerify, uz proveru mreze (TECH 6.5)
val preCommitTaskNames = setOf("ktlintCheck", "lintDebug", "test")
tasks.register("preCommit") {
    group = "verification"
    description =
        "ktlintCheck + lintDebug + test + :engine:koverVerify + :app:checkNoInternet + :app:checkManifestHardening"
    dependsOn(
        provider {
            allprojects.flatMap { project -> project.tasks.matching { it.name in preCommitTaskNames } }
        },
    )
    dependsOn(":engine:koverVerify", ":app:checkNoInternet", ":app:checkManifestHardening")
}
