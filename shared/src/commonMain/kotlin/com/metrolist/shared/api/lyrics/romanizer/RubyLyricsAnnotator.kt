/*
 * Metrolist Project (C) 2026
 * Licensed under GPL-3.0 | See git history for contributors
 */

package com.metrolist.shared.api.lyrics.romanizer

import com.metrolist.shared.model.WordTimestamp
import meow.nyx.glyphmind.containsJapaneseKanji

data class RubySegment(
    val base: String,
    val ruby: String? = null,
)

object RubyLyricsAnnotator {
    private enum class ChunkType { KANJI, KANA, OTHER }

    private data class ScriptChunk(
        val text: String,
        val type: ChunkType,
    )

    private val romajiDigraphs =
        mapOf(
            "kya" to "きゃ",
            "kyu" to "きゅ",
            "kyo" to "きょ",
            "gya" to "ぎゃ",
            "gyu" to "ぎゅ",
            "gyo" to "ぎょ",
            "sha" to "しゃ",
            "shu" to "しゅ",
            "sho" to "しょ",
            "sya" to "しゃ",
            "syu" to "しゅ",
            "syo" to "しょ",
            "ja" to "じゃ",
            "ju" to "じゅ",
            "jo" to "じょ",
            "jya" to "じゃ",
            "jyu" to "じゅ",
            "jyo" to "じょ",
            "zya" to "じゃ",
            "zyu" to "じゅ",
            "zyo" to "じょ",
            "cha" to "ちゃ",
            "chu" to "ちゅ",
            "cho" to "ちょ",
            "cya" to "ちゃ",
            "cyu" to "ちゅ",
            "cyo" to "ちょ",
            "tya" to "ちゃ",
            "tyu" to "ちゅ",
            "tyo" to "ちょ",
            "nya" to "にゃ",
            "nyu" to "にゅ",
            "nyo" to "にょ",
            "hya" to "ひゃ",
            "hyu" to "ひゅ",
            "hyo" to "ひょ",
            "bya" to "びゃ",
            "byu" to "びゅ",
            "byo" to "びょ",
            "pya" to "ぴゃ",
            "pyu" to "ぴゅ",
            "pyo" to "ぴょ",
            "mya" to "みゃ",
            "myu" to "みゅ",
            "myo" to "みょ",
            "rya" to "りゃ",
            "ryu" to "りゅ",
            "ryo" to "りょ",
            "shi" to "し",
            "chi" to "ち",
            "tsu" to "つ",
            "dji" to "ぢ",
            "dzu" to "づ",
            "she" to "しぇ",
            "che" to "ちぇ",
            "je" to "じぇ",
            "tsa" to "つぁ",
            "tsi" to "つぃ",
            "tse" to "つぇ",
            "tso" to "つぉ",
            "fa" to "ふぁ",
            "fi" to "ふぃ",
            "fe" to "ふぇ",
            "fo" to "ふぉ",
            "va" to "ゔぁ",
            "vi" to "ゔぃ",
            "vu" to "ゔ",
            "ve" to "ゔぇ",
            "vo" to "ゔぉ",
            "ti" to "てぃ",
            "di" to "でぃ",
            "tu" to "とぅ",
            "du" to "どぅ",
            "wi" to "うぃ",
            "we" to "うぇ",
            "wo" to "を",
        )

    private val romajiMonographs =
        mapOf(
            "ka" to "か",
            "ki" to "き",
            "ku" to "く",
            "ke" to "け",
            "ko" to "こ",
            "ga" to "が",
            "gi" to "ぎ",
            "gu" to "ぐ",
            "ge" to "げ",
            "go" to "ご",
            "sa" to "さ",
            "si" to "し",
            "su" to "す",
            "se" to "せ",
            "so" to "そ",
            "za" to "ざ",
            "zi" to "じ",
            "zu" to "ず",
            "ze" to "ぜ",
            "zo" to "ぞ",
            "ta" to "た",
            "ti" to "ち",
            "tu" to "つ",
            "te" to "て",
            "to" to "と",
            "da" to "だ",
            "di" to "ぢ",
            "du" to "づ",
            "de" to "で",
            "do" to "ど",
            "na" to "な",
            "ni" to "に",
            "nu" to "ぬ",
            "ne" to "ね",
            "no" to "の",
            "ha" to "は",
            "hi" to "ひ",
            "hu" to "ふ",
            "fu" to "ふ",
            "he" to "へ",
            "ho" to "ほ",
            "ba" to "ば",
            "bi" to "び",
            "bu" to "ぶ",
            "be" to "べ",
            "bo" to "ぼ",
            "pa" to "ぱ",
            "pi" to "ぴ",
            "pu" to "ぷ",
            "pe" to "ぺ",
            "po" to "ぽ",
            "ma" to "ま",
            "mi" to "み",
            "mu" to "む",
            "me" to "め",
            "mo" to "も",
            "ya" to "や",
            "yu" to "ゆ",
            "yo" to "よ",
            "ra" to "ら",
            "ri" to "り",
            "ru" to "る",
            "re" to "れ",
            "ro" to "ろ",
            "wa" to "わ",
            "wo" to "を",
            "ji" to "じ",
            "ja" to "じゃ",
            "ju" to "じゅ",
            "jo" to "じょ",
            "a" to "あ",
            "i" to "い",
            "u" to "う",
            "e" to "え",
            "o" to "お",
        )

    private val sokuonConsonants = setOf('k', 's', 't', 'p', 'c', 'g', 'z', 'd', 'b', 'h', 'f', 'j')
    private val vowels = setOf('a', 'i', 'u', 'e', 'o')

    fun romajiToHiragana(romaji: String): String {
        if (romaji.isBlank()) return ""
        val normalized = normalizeRomajiInput(romaji)
        val out = StringBuilder(normalized.length)
        var i = 0
        while (i < normalized.length) {
            val ch = normalized[i]
            if (ch == '\'' || ch == '’') {
                i++
                continue
            }
            if (!ch.isLetter()) {
                out.append(ch)
                i++
                continue
            }
            if (ch == 'n') {
                val next = normalized.getOrNull(i + 1)
                if (next == null || next == '\'' || next == '’' || (!next.isLetter()) || (next !in vowels && next != 'y' && next != 'n')) {
                    out.append('ん')
                    i++
                    if (next == '\'' || next == '’') i++
                    continue
                }
                if (next == 'n' && (normalized.getOrNull(i + 2)?.let { it !in vowels && it != 'y' } != false)) {
                    out.append('ん')
                    i += 2
                    continue
                }
            }
            if (i + 2 < normalized.length && normalized[i] == 't' && normalized[i + 1] == 'c' && normalized[i + 2] == 'h') {
                out.append('っ')
                i++
                continue
            }
            val next = normalized.getOrNull(i + 1)
            if (next == ch && ch in sokuonConsonants) {
                out.append('っ')
                i++
                continue
            }
            val tri = if (i + 3 <= normalized.length) normalized.substring(i, i + 3) else null
            val triKana = tri?.let(romajiDigraphs::get)
            if (triKana != null) {
                out.append(triKana)
                i += 3
                continue
            }
            val di = if (i + 2 <= normalized.length) normalized.substring(i, i + 2) else null
            val diKana = di?.let { romajiDigraphs[it] ?: romajiMonographs[it] }
            if (diKana != null) {
                out.append(diKana)
                i += 2
                continue
            }
            val single = romajiMonographs[ch.toString()]
            if (single != null) {
                out.append(single)
                i++
                continue
            }
            out.append(ch)
            i++
        }
        return out.toString()
    }

    private fun normalizeRomajiInput(input: String): String {
        val sb = StringBuilder(input.length)
        for (ch in input.lowercase()) {
            when (ch) {
                'ā', 'â', 'à', 'á' -> sb.append("aa")
                'ī', 'î', 'ì', 'í' -> sb.append("ii")
                'ū', 'û', 'ù', 'ú' -> sb.append("uu")
                'ē', 'ê', 'è', 'é' -> sb.append("ee")
                'ō', 'ô', 'ò', 'ó' -> sb.append("ou")
                'ń', 'ň', 'ñ' -> sb.append('n')
                '-', '\u0304' -> {}
                else -> sb.append(ch)
            }
        }
        return sb.toString()
    }

    fun furiganaForWord(
        original: String,
        romaji: String,
    ): String? {
        if (!containsJapaneseKanji(original) || romaji.isBlank()) return null
        val hiragana = romajiToHiragana(romaji).replace(Regex("\\s+"), "").trim()
        return hiragana.takeIf { it.isNotBlank() && it != toHiragana(original) }
    }

    fun buildRubySegments(
        text: String,
        romanizedText: String?,
        words: List<WordTimestamp>? = null,
        romanizedWords: List<WordTimestamp>? = null,
        preferJapaneseFurigana: Boolean = false,
    ): List<RubySegment> {
        if (text.isBlank()) return emptyList()
        val mainWords = words?.filter { !it.isBackground }?.takeIf { it.isNotEmpty() }
        val romWords = romanizedWords?.filter { !it.isBackground }?.takeIf { it.isNotEmpty() }

        if (preferJapaneseFurigana && containsJapaneseKanji(text)) {
            if (mainWords != null && romWords != null && mainWords.size == romWords.size) {
                val segments = mutableListOf<RubySegment>()
                for (i in mainWords.indices) {
                    val wordText = mainWords[i].text
                    val romText = romWords[i].text
                    val suffix = if (mainWords[i].hasTrailingSpace) " " else ""
                    if (containsJapaneseKanji(wordText)) {
                        segments += alignJapaneseToRuby(wordText, romText)
                        if (suffix.isNotEmpty()) segments += RubySegment(suffix, null)
                    } else {
                        segments += RubySegment(wordText + suffix, null)
                    }
                }
                return mergePlainSegments(segments)
            }
            if (!romanizedText.isNullOrBlank()) {
                return mergePlainSegments(alignJapaneseToRuby(text, romanizedText))
            }
        }

        if (mainWords != null && romWords != null && mainWords.size == romWords.size) {
            return mergePlainSegments(
                mainWords.mapIndexed { index, word ->
                    val suffix = if (word.hasTrailingSpace) " " else ""
                    val rom = romWords[index].text.trim()
                    val base = word.text + suffix
                    val ruby =
                        rom.takeIf {
                            it.isNotBlank() &&
                                !isPunctuationOnly(word.text) &&
                                !it.equals(word.text.trim(), ignoreCase = true)
                        }
                    RubySegment(base = base, ruby = ruby)
                },
            )
        }

        val cleanRom = romanizedText?.trim()?.takeIf { it.isNotBlank() && !it.equals(text.trim(), ignoreCase = true) }
            ?: return listOf(RubySegment(text, null))

        val baseTokens = splitWordsPreservingSpacing(text)
        val romTokens = cleanRom.split(Regex("\\s+")).filter(String::isNotBlank)
        if (baseTokens.count { it.isWord } == romTokens.size && romTokens.isNotEmpty()) {
            var romIdx = 0
            return mergePlainSegments(
                baseTokens.map { token ->
                    if (token.isWord) {
                        val rom = romTokens[romIdx++]
                        val ruby = rom.takeIf { !it.equals(token.text.trim(), ignoreCase = true) }
                        RubySegment(token.text, ruby)
                    } else {
                        RubySegment(token.text, null)
                    }
                },
            )
        }

        return listOf(RubySegment(base = text, ruby = cleanRom))
    }

    private fun alignJapaneseToRuby(
        original: String,
        romaji: String,
    ): List<RubySegment> {
        val chunks = chunkJapaneseScript(original)
        if (chunks.none { it.type == ChunkType.KANJI }) {
            return listOf(RubySegment(original, null))
        }
        val hiraganaRaw = romajiToHiragana(romaji)
        val hiragana = hiraganaRaw.filterNot(Char::isWhitespace)
        if (hiragana.isBlank()) return listOf(RubySegment(original, null))

        val result = mutableListOf<RubySegment>()
        var kanaPos = 0

        for (index in chunks.indices) {
            val chunk = chunks[index]
            when (chunk.type) {
                ChunkType.OTHER -> {
                    val skipped = advancePastPunctuation(hiragana, kanaPos, chunk.text)
                    kanaPos = skipped
                    result += RubySegment(chunk.text, null)
                }

                ChunkType.KANA -> {
                    val anchor = toHiragana(chunk.text)
                    val match = findKanaAnchor(hiragana, kanaPos, anchor)
                    kanaPos = if (match != null) match.second else (kanaPos + anchor.length).coerceAtMost(hiragana.length)
                    result += RubySegment(chunk.text, null)
                }

                ChunkType.KANJI -> {
                    val nextAnchorRange = findNextKanaAnchor(chunks, index + 1, hiragana, kanaPos)
                    val endPos =
                        when {
                            nextAnchorRange != null -> nextAnchorRange.first
                            chunks.drop(index + 1).none { it.type == ChunkType.KANJI } -> hiragana.length
                            else -> (kanaPos + chunk.text.length * 2).coerceAtMost(hiragana.length)
                        }
                    val reading =
                        if (endPos > kanaPos && kanaPos < hiragana.length) {
                            hiragana.substring(kanaPos, endPos.coerceAtMost(hiragana.length))
                        } else {
                            ""
                        }
                    kanaPos = endPos.coerceAtLeast(kanaPos)
                    result += RubySegment(chunk.text, reading.takeIf(String::isNotBlank))
                }
            }
        }
        return result
    }

    private fun findNextKanaAnchor(
        chunks: List<ScriptChunk>,
        startIndex: Int,
        hiragana: String,
        fromPos: Int,
    ): Pair<Int, Int>? {
        for (i in startIndex until chunks.size) {
            val candidate = chunks[i]
            if (candidate.type == ChunkType.KANA) {
                val anchor = toHiragana(candidate.text)
                val found = findKanaAnchor(hiragana, fromPos + 1, anchor)
                if (found != null) return found
            }
            if (candidate.type == ChunkType.KANJI) return null
        }
        return null
    }

    private fun findKanaAnchor(
        hiragana: String,
        startPos: Int,
        anchor: String,
    ): Pair<Int, Int>? {
        if (anchor.isEmpty() || startPos >= hiragana.length) return null
        val alternatives =
            buildList {
                add(anchor)
                if (anchor == "は") add("わ")
                if (anchor == "へ") add("え")
                if (anchor == "を") add("お")
                if (anchor.contains('は')) add(anchor.replace('は', 'わ'))
                if (anchor.contains('へ')) add(anchor.replace('へ', 'え'))
                if (anchor.contains('を')) add(anchor.replace('を', 'お'))
            }.distinct()
        var best: Pair<Int, Int>? = null
        for (alt in alternatives) {
            val idx = hiragana.indexOf(alt, startIndex = startPos)
            if (idx >= 0 && (best == null || idx < best.first)) {
                best = idx to (idx + alt.length)
            }
        }
        return best
    }

    private fun advancePastPunctuation(
        hiragana: String,
        startPos: Int,
        otherText: String,
    ): Int {
        var pos = startPos
        val cleanOther = otherText.filterNot(Char::isWhitespace)
        if (cleanOther.isEmpty()) return pos
        for (ch in cleanOther) {
            if (pos < hiragana.length && hiragana[pos] == ch) {
                pos++
            }
        }
        return pos
    }

    private fun chunkJapaneseScript(text: String): List<ScriptChunk> {
        if (text.isEmpty()) return emptyList()
        val chunks = mutableListOf<ScriptChunk>()
        val current = StringBuilder()
        var currentType = charChunkType(text[0])
        for (ch in text) {
            val type = charChunkType(ch)
            if (type != currentType) {
                chunks += ScriptChunk(current.toString(), currentType)
                current.clear()
                currentType = type
            }
            current.append(ch)
        }
        if (current.isNotEmpty()) {
            chunks += ScriptChunk(current.toString(), currentType)
        }
        return chunks
    }

    private fun charChunkType(ch: Char): ChunkType =
        when {
            isKanji(ch) -> ChunkType.KANJI
            isKana(ch) -> ChunkType.KANA
            else -> ChunkType.OTHER
        }

    private fun isKanji(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x4E00..0x9FFF) || (code in 0x3400..0x4DBF) || ch == '々' || ch == 'ヶ'
    }

    private fun isKana(ch: Char): Boolean {
        val code = ch.code
        return (code in 0x3040..0x309F) || (code in 0x30A0..0x30FF)
    }

    private fun toHiragana(text: String): String =
        buildString(text.length) {
            for (ch in text) {
                val code = ch.code
                if (code in 0x30A1..0x30F6) {
                    append((code - 0x60).toChar())
                } else {
                    append(ch)
                }
            }
        }

    private data class WordPiece(
        val text: String,
        val isWord: Boolean,
    )

    private fun splitWordsPreservingSpacing(text: String): List<WordPiece> {
        val result = mutableListOf<WordPiece>()
        var i = 0
        while (i < text.length) {
            if (text[i].isWhitespace()) {
                val start = i
                while (i < text.length && text[i].isWhitespace()) i++
                if (result.isNotEmpty()) {
                    val last = result.removeAt(result.lastIndex)
                    result += last.copy(text = last.text + text.substring(start, i))
                } else {
                    result += WordPiece(text.substring(start, i), isWord = false)
                }
            } else {
                val start = i
                while (i < text.length && !text[i].isWhitespace()) i++
                val token = text.substring(start, i)
                result += WordPiece(token, isWord = !isPunctuationOnly(token))
            }
        }
        return result
    }

    private fun isPunctuationOnly(text: String): Boolean = text.all { !it.isLetterOrDigit() }

    private fun mergePlainSegments(segments: List<RubySegment>): List<RubySegment> {
        if (segments.size <= 1) return segments
        val merged = mutableListOf<RubySegment>()
        for (segment in segments) {
            val prev = merged.lastOrNull()
            if (prev != null && prev.ruby == null && segment.ruby == null) {
                merged[merged.lastIndex] = RubySegment(prev.base + segment.base, null)
            } else {
                merged += segment
            }
        }
        return merged
    }
}
