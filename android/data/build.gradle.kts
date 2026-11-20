plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.room)
    alias(libs.plugins.junit5.android)
}

@Suppress("UNCHECKED_CAST")
val securityLintChecks = rootProject.extra["securityLintChecks"] as List<String>

android {
    namespace = "dev.trening.data"
    compileSdk = 36

    defaultConfig {
        minSdk = 34
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        consumerProguardFiles("consumer-rules.pro")
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    lint {
        error += securityLintChecks
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    sourceSets.getByName("test").assets.srcDir("schemas")
}

room {
    schemaDirectory("$projectDir/schemas")
}

abstract class PackageRoomSchemas : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val schemaDirectory: DirectoryProperty

    @get:OutputDirectory
    abstract val outputDirectory: DirectoryProperty

    @get:Inject
    abstract val fileSystemOperations: FileSystemOperations

    @TaskAction
    fun copySchemas() {
        fileSystemOperations.sync {
            from(schemaDirectory) {
                include("*.json")
                into("schemas")
            }
            into(outputDirectory)
        }
    }
}

androidComponents.onVariants { variant ->
    val name = variant.name.replaceFirstChar { it.uppercaseChar() }
    val packageSchemas =
        tasks.register<PackageRoomSchemas>("package${name}RoomSchemas") {
            schemaDirectory.set(layout.projectDirectory.dir("schemas/dev.trening.data.db.TreningDatabase"))
            outputDirectory.set(layout.buildDirectory.dir("generated/roomAssets/${variant.name}"))
            // Room merges the KSP export back into schemas/ before packaging the asset.
            dependsOn("ksp${name}Kotlin", "copyRoomSchemas")
        }
    variant.sources.assets?.addGeneratedSourceDirectory(packageSchemas, PackageRoomSchemas::outputDirectory)
}

dependencies {
    api(project(":engine"))

    implementation(libs.room.runtime)
    implementation(libs.room.ktx)
    ksp(libs.room.compiler)
    implementation(libs.androidx.sqlite)
    implementation(libs.androidx.sqlite.framework)
    implementation(libs.sqlcipher.android)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.bouncycastle.bcprov)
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
    testImplementation(libs.room.testing)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.test.espresso.core)
    androidTestImplementation(libs.room.testing)
    androidTestImplementation(libs.kotlinx.coroutines.test)
}
