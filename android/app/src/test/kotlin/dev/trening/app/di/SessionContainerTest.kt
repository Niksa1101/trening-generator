package dev.trening.app.di

import dev.trening.data.db.TreningDatabase
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SessionContainerTest {
    @Test
    fun `otključana sesija izlaže svaki DAO iz baze`() {
        val databaseDaos =
            TreningDatabase::class.java.declaredMethods
                .filter { it.name.endsWith("Dao") && it.parameterCount == 0 }
                .map { it.returnType }
                .toSet()
        val sessionDaos =
            SessionContainer::class.java.declaredMethods
                .filter { it.name.startsWith("get") && it.name.endsWith("Dao") && it.parameterCount == 0 }
                .map { it.returnType }
                .toSet()

        assertEquals(databaseDaos, sessionDaos)
    }
}
