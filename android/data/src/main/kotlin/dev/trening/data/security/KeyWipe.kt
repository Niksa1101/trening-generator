package dev.trening.data.security

/**
 * Brisanje tajnih bajtova iz memorije (TECH 6.3). JVM ne garantuje da kopija ne postoji negde drugde
 * (GC, JIT), ali niz koji držimo posle upotrebe više ne sadrži ključ.
 */
fun ByteArray.wipe() {
    fill(0)
}

/** Isto za znakove (npr. lozinka iz polja za unos). */
fun CharArray.wipe() {
    fill('\u0000')
}

/** Izvršava [block] i zatim briše niz, i kad [block] baci izuzetak. */
inline fun <R> ByteArray.useAndWipe(block: (ByteArray) -> R): R =
    try {
        block(this)
    } finally {
        wipe()
    }

/** `true` ako je niz ceo nula (posle [wipe]); za testove i provere. */
fun ByteArray.isWiped(): Boolean = all { it == 0.toByte() }
