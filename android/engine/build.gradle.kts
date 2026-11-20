import org.gradle.api.artifacts.result.ResolvedComponentResult
import org.gradle.api.artifacts.result.ResolvedDependencyResult
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.kover)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
        allWarningsAsErrors.set(true)
        // Ne dozvoljava JDK API novije od 17 (ART/D8 bez iznenadjenja)
        freeCompilerArgs.add("-Xjdk-release=17")
    }
}

dependencies {
    api(libs.kotlinx.serialization.json)

    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotest.property)
    testRuntimeOnly(libs.junit.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
}

kover {
    reports {
        verify {
            rule {
                // Linijska pokrivenost :engine >= 90% (TECH 2.4)
                minBound(90)
            }
            rule("Pokrivenost po paketu") {
                // T091: i svaki paket >= 90% (nema stub-ova koji bi ga spustili; vidi T073)
                groupBy = kotlinx.kover.gradle.plugin.dsl.GroupingEntityType.PACKAGE
                minBound(90)
            }
        }
    }
}

// :engine je cist Kotlin/JVM: nijedna Android zavisnost (TECH 3.1, 4.1)
abstract class CheckNoAndroidDeps : DefaultTask() {
    @get:Input
    abstract val resolvedModules: SetProperty<String>

    @TaskAction
    fun check() {
        val forbidden = Regex("^(android|androidx|com\\.android|com\\.google\\.android)(\\..+)?$")
        val offenders = resolvedModules.get().filter { forbidden.matches(it.substringBefore(':')) }
        if (offenders.isNotEmpty()) {
            throw GradleException(
                ":engine ne sme da ima Android zavisnosti (TECH 4.1), nadjeno: ${offenders.sorted().joinToString()}",
            )
        }
    }
}

fun collectModules(root: ResolvedComponentResult): Set<String> {
    val seen = mutableSetOf<ResolvedComponentResult>()
    val modules = mutableSetOf<String>()
    val queue = ArrayDeque(listOf(root))
    while (queue.isNotEmpty()) {
        val component = queue.removeFirst()
        if (!seen.add(component)) continue
        component.moduleVersion?.let { modules += "${it.group}:${it.name}" }
        component.dependencies.filterIsInstance<ResolvedDependencyResult>().forEach { queue += it.selected }
    }
    return modules
}

val checkNoAndroidDeps =
    tasks.register<CheckNoAndroidDeps>("checkNoAndroidDeps") {
        group = "verification"
        description = "Pada ako :engine ima android*/androidx* zavisnost (direktnu ili tranzitivnu)"
        val classpaths = listOf("compileClasspath", "runtimeClasspath", "testCompileClasspath", "testRuntimeClasspath")
        classpaths.forEach { name ->
            resolvedModules.addAll(
                configurations.named(name).flatMap { it.incoming.resolutionResult.rootComponent }.map(::collectModules),
            )
        }
    }

tasks.named("check") { dependsOn(checkNoAndroidDeps) }
tasks.matching { it.name == "compileKotlin" }.configureEach { dependsOn(checkNoAndroidDeps) }
