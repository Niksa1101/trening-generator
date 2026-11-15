package dev.trening.engine.testing

/** Putanja u JSON stablu: `$.days[3].blocks[0]`. Segmenti su kljucevi ili indeksi. */
data class JsonPath(
    val segments: List<Segment> = emptyList(),
) {
    sealed interface Segment {
        data class Key(
            val name: String,
        ) : Segment

        data class Index(
            val value: Int,
        ) : Segment
    }

    fun key(name: String) = JsonPath(segments + Segment.Key(name))

    fun index(value: Int) = JsonPath(segments + Segment.Index(value))

    override fun toString(): String =
        buildString {
            append(ROOT)
            for (s in segments) {
                when (s) {
                    is Segment.Key -> append('.').append(s.name)
                    is Segment.Index -> append('[').append(s.value).append(']')
                }
            }
        }

    companion object {
        const val ROOT: String = "$"

        /** Obrazac putanje: isto kao [toString], uz `*` za bilo koji kljuc i `[*]` za bilo koji indeks. */
        fun pattern(text: String): JsonPathPattern = JsonPathPattern.parse(text)
    }
}

/** Obrazac putanje sa zamenskim znakovima; pokriva cvor i sve ispod njega. */
class JsonPathPattern private constructor(
    private val tokens: List<Token>,
    private val text: String,
) {
    private sealed interface Token {
        data class Key(
            val name: String,
        ) : Token

        data class Index(
            val value: Int,
        ) : Token

        data object AnyKey : Token

        data object AnyIndex : Token
    }

    /** `true` ako je [path] ovaj cvor ili neki cvor ispod njega. */
    fun covers(path: JsonPath): Boolean {
        val segs = path.segments
        if (segs.size < tokens.size) return false
        return tokens.indices.all { i -> matches(tokens[i], segs[i]) }
    }

    private fun matches(
        token: Token,
        segment: JsonPath.Segment,
    ): Boolean =
        when (token) {
            is Token.Key -> segment is JsonPath.Segment.Key && segment.name == token.name
            is Token.Index -> segment is JsonPath.Segment.Index && segment.value == token.value
            Token.AnyKey -> segment is JsonPath.Segment.Key
            Token.AnyIndex -> segment is JsonPath.Segment.Index
        }

    override fun toString(): String = text

    companion object {
        fun parse(text: String): JsonPathPattern {
            require(text.startsWith(JsonPath.ROOT)) { "Putanja mora da pocne sa ${JsonPath.ROOT}: $text" }
            val tokens = mutableListOf<Token>()
            var i = 1
            while (i < text.length) {
                when (text[i]) {
                    '.' -> {
                        var end = i + 1
                        while (end < text.length && text[end] != '.' && text[end] != '[') end++
                        val name = text.substring(i + 1, end)
                        require(name.isNotEmpty()) { "Prazan kljuc u putanji: $text" }
                        tokens += if (name == "*") Token.AnyKey else Token.Key(name)
                        i = end
                    }
                    '[' -> {
                        val end = text.indexOf(']', i)
                        require(end > i) { "Nezatvorena zagrada u putanji: $text" }
                        val inner = text.substring(i + 1, end)
                        val index = inner.toIntOrNull()
                        tokens +=
                            when {
                                inner == "*" -> Token.AnyIndex
                                index != null -> Token.Index(index)
                                else -> throw IllegalArgumentException("Los indeks u putanji: $text")
                            }
                        i = end + 1
                    }
                    else -> throw IllegalArgumentException("Neocekivan znak '${text[i]}' u putanji: $text")
                }
            }
            return JsonPathPattern(tokens, text)
        }
    }
}
