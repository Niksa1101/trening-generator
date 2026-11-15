package dev.trening.designsystem.theme

import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontListFontFamily
import androidx.compose.ui.text.font.FontWeight
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import java.io.File
import java.nio.ByteBuffer

/**
 * Provera pakovanih fontova bez Android okruženja: čita se TTF fajlova iz `src/main/res/font`, parsira `cmap`
 * (formati 4 i 12) i `OS/2.usWeightClass`. Time se dokazuje da svaki fajl ima latin-ext (č ć š ž đ)
 * i težinu iz TECH 9.3. Test radi iz direktorijuma modula (Gradle `test` working dir).
 */
class TgFontsTest {
    private class Spec(
        val file: String,
        val weight: Int,
    )

    private val families: Map<String, Pair<FontFamily, List<Spec>>> =
        mapOf(
            "Source Sans 3" to
                (
                    TgFonts.heading to
                        listOf(Spec("source_sans_3_semibold.ttf", 600), Spec("source_sans_3_bold.ttf", 700))
                ),
            "IBM Plex Sans" to
                (
                    TgFonts.body to
                        listOf(
                            Spec("ibm_plex_sans_regular.ttf", 400),
                            Spec("ibm_plex_sans_medium.ttf", 500),
                            Spec("ibm_plex_sans_semibold.ttf", 600),
                        )
                ),
            "Geist Mono" to
                (
                    TgFonts.mono to
                        listOf(
                            Spec("geist_mono_regular.ttf", 400),
                            Spec("geist_mono_medium.ttf", 500),
                            Spec("geist_mono_semibold.ttf", 600),
                        )
                ),
        )

    private val fontDir = File("src/main/res/font")

    // č ć š ž đ i velika slova (latin-ext), plus znakovi iz notacije plana
    private val serbianLatin = "čćšžđČĆŠŽĐ"
    private val planSymbols = "×–−·…"

    private class Ttf(
        val tables: Map<String, ByteBuffer>,
    ) {
        private val cmap: Set<Int> = parseCmap(tables.getValue("cmap"))

        val weightClass: Int = tables.getValue("OS/2").getShort(4).toInt() and 0xFFFF

        fun hasGlyph(codePoint: Int) = codePoint in cmap

        companion object {
            fun parse(file: File): Ttf {
                val buf = ByteBuffer.wrap(file.readBytes())
                val numTables = buf.getShort(4).toInt() and 0xFFFF
                val tables = HashMap<String, ByteBuffer>()
                for (i in 0 until numTables) {
                    val rec = 12 + i * 16
                    val tag = String(ByteArray(4) { buf.get(rec + it) }, Charsets.US_ASCII)
                    val offset = buf.getInt(rec + 8)
                    val length = buf.getInt(rec + 12)
                    val view = buf.duplicate()
                    view.position(offset)
                    view.limit(offset + length)
                    tables[tag] = view.slice()
                }
                return Ttf(tables)
            }

            private fun parseCmap(cmap: ByteBuffer): Set<Int> {
                val result = HashSet<Int>()
                val numSubtables = cmap.getShort(2).toInt() and 0xFFFF
                for (i in 0 until numSubtables) {
                    val offset = cmap.getInt(4 + i * 8 + 4)
                    when (cmap.getShort(offset).toInt() and 0xFFFF) {
                        4 -> readFormat4(cmap, offset, result)
                        12 -> readFormat12(cmap, offset, result)
                    }
                }
                return result
            }

            private fun u16(
                b: ByteBuffer,
                pos: Int,
            ) = b.getShort(pos).toInt() and 0xFFFF

            private fun readFormat4(
                b: ByteBuffer,
                base: Int,
                out: MutableSet<Int>,
            ) {
                val segCount = u16(b, base + 6) / 2
                val endCodes = base + 14
                val startCodes = endCodes + segCount * 2 + 2
                val idDeltas = startCodes + segCount * 2
                val idRangeOffsets = idDeltas + segCount * 2
                for (s in 0 until segCount) {
                    val end = u16(b, endCodes + s * 2)
                    val start = u16(b, startCodes + s * 2)
                    val rangeOffset = u16(b, idRangeOffsets + s * 2)
                    val delta = u16(b, idDeltas + s * 2)
                    for (cp in start..end) {
                        if (cp == 0xFFFF) continue
                        val glyph =
                            if (rangeOffset == 0) {
                                (cp + delta) and 0xFFFF
                            } else {
                                val pos = idRangeOffsets + s * 2 + rangeOffset + (cp - start) * 2
                                val g = u16(b, pos)
                                if (g == 0) 0 else (g + delta) and 0xFFFF
                            }
                        if (glyph != 0) out += cp
                    }
                }
            }

            private fun readFormat12(
                b: ByteBuffer,
                base: Int,
                out: MutableSet<Int>,
            ) {
                val groups = b.getInt(base + 12)
                for (g in 0 until groups) {
                    val rec = base + 16 + g * 12
                    val start = b.getInt(rec)
                    val end = b.getInt(rec + 4)
                    val startGlyph = b.getInt(rec + 8)
                    for (cp in start..end) if (startGlyph + (cp - start) != 0) out += cp
                }
            }
        }
    }

    private fun load(spec: Spec): Ttf {
        val f = File(fontDir, spec.file)
        assertTrue(f.isFile, "nedostaje ${f.path}")
        return Ttf.parse(f)
    }

    @Test
    fun `svaki font fajl sadrzi latin-ext slova srpskog i znakove notacije`() {
        families.forEach { (family, entry) ->
            entry.second.forEach { spec ->
                val ttf = load(spec)
                (serbianLatin + planSymbols + "0123456789").forEach { ch ->
                    assertTrue(ttf.hasGlyph(ch.code), "$family ${spec.file}: nedostaje U+%04X '$ch'".format(ch.code))
                }
            }
        }
    }

    @Test
    fun `svaka tezina iz TECH 9-3 postoji i poklapa se sa OS2 usWeightClass`() {
        families.forEach { (family, entry) ->
            entry.second.forEach { spec ->
                assertEquals(spec.weight, load(spec).weightClass, "$family ${spec.file}")
            }
        }
    }

    @Test
    fun `FontFamily-ji u temi sadrze tacno trazene tezine`() {
        families.forEach { (family, entry) ->
            val declared =
                (entry.first as FontListFontFamily).fonts.map { it.weight }.sortedBy { it.weight }
            val expected = entry.second.map { FontWeight(it.weight) }.sortedBy { it.weight }
            assertEquals(expected, declared, family)
        }
    }

    @Test
    fun `u res font nema neprijavljenih ili duplih fajlova`() {
        val expected =
            families.values
                .flatMap { it.second }
                .map { it.file }
                .toSet()
        val actual =
            fontDir
                .listFiles()
                .orEmpty()
                .map { it.name }
                .toSet()
        assertEquals(expected, actual)
    }
}
