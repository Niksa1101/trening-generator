package dev.trening.engine.testing

import org.junit.jupiter.api.Tag

// JUnit 5 tagovi iz TECH 10.1; koriste se kao anotacije na klasi ili metodi testa.

/** Golden dani iz Sistema (Letnji, Beast, Zimski), bez v2 overlay-a. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(Tags.GOLDEN)
annotation class Golden

/** Paritet TS <-> Kotlin nad fixture-ima iz `parity/`. */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(Tags.PARITY)
annotation class Parity

/** Property-based testovi (Kotest property). */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(Tags.PROPERTY)
annotation class Property

/** Testovi v2 pravila (overlay, safety, periodizacija). */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(Tags.V2)
annotation class V2

/** Sporiji testovi (velike matrice). */
@Target(AnnotationTarget.CLASS, AnnotationTarget.FUNCTION)
@Retention(AnnotationRetention.RUNTIME)
@Tag(Tags.SLOW)
annotation class Slow

/** Imena tagova (za `includeTags`/`excludeTags` u Gradle-u). */
object Tags {
    const val GOLDEN = "golden"
    const val PARITY = "parity"
    const val PROPERTY = "property"
    const val V2 = "v2"
    const val SLOW = "slow"
}
