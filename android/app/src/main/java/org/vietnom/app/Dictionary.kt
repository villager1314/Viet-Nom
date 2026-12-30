package org.vietnom.app

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

data class Conversion(val tokens: List<Token>, val foreign: Int, val unknown: Int)

data class Token(val start: Int, val end: Int, val options: List<String>)

class Dictionary(assets: AssetManager) {
    private val vi = Locale("vi")
    private val entries = HashMap<String, List<String>>()
    private val singles = HashSet<String>()
    private val lengths: List<Int>
    private val word = Regex("""\p{L}+""")
    private val syllable = Regex("(?:(?:ngh|ng|gh|gi|qu|ch|kh|nh|ph|th|tr)|[bcdđghklmnpqrstvx])?[aăâeêioôơuưy]+(?:ch|ng|nh|[cmnpt])?")
    private val tones = Regex("[\u0300\u0301\u0303\u0309\u0323]")
    private val aliases = "òa óa ỏa õa ọa òe óe ỏe õe ọe ùy úy ủy ũy ụy".split(" ")
        .zip("oà oá oả oã oạ oè oé oẻ oẽ oẹ uỳ uý uỷ uỹ uỵ".split(" "))

    // Only move the tone in open syllables. Keep qu + y and closed syllables intact.
    private val spellings = (aliases + aliases.map { it.second to it.first }).toMap()
    private fun alternate(s: String): String? {
        if (s.length == 2 && s[0] in "hklmst") {
            val series = "iíìỉĩịyýỳỷỹỵ"
            val n = series.indexOf(s[1])
            if (n >= 0) return s.take(1) + series[(n + 6) % 12]
        }
        if (s.startsWith("qu")) return null
        return spellings[s.takeLast(2)]?.let { s.dropLast(2) + it }
    }

    private fun nfc(value: String) = Normalizer.normalize(value, Normalizer.Form.NFC)

    init {
        fun add(pair: JSONArray) {
            val key = nfc(pair.getString(0)).lowercase(vi)
            if (key.isEmpty()) return
            val values = pair.getString(1).trimStart('【','〖').trimEnd('】','〗')
                .split('/').map { it.substringBefore('（').trim() }.filter { it.isNotBlank() }
            if (values.isNotEmpty()) entries[key] = (values + entries[key].orEmpty()).distinct()
            if (' ' !in key) singles.add(key)
        }
        val base = JSONArray(assets.open("base-nom.json").bufferedReader().use { it.readText() })
        for (i in 0 until base.length()) add(base.getJSONArray(i))
        assets.open("hannom-dictionary.js").bufferedReader().useLines { lines ->
            lines.map { it.trim() }.filter { it.startsWith("[") }
                .forEach { add(JSONArray(it.removeSuffix(","))) }
        }
        // Add missing forms only. Never replace a recorded reading or its candidates.
        val additions = sortedMapOf<String, List<String>>()
        for (key in entries.keys.sorted()) {
            val variants = mutableListOf(key)
            for (part in word.findAll(key)) {
                val alt = alternate(part.value) ?: continue
                val count = variants.size
                for (i in 0 until count) {
                    val variant = variants[i].replaceRange(part.range, alt)
                    variants.add(variant)
                    if (variant !in entries && variant !in additions)
                        additions[variant] = entries.getValue(key)
                }
            }
        }
        entries.putAll(additions)
        singles.addAll(additions.keys.filter { ' ' !in it })
        lengths = entries.keys.map { it.length }.distinct().sortedDescending()
    }

    private fun vietnamese(token: String): Boolean {
        val plain = nfc(tones.replace(Normalizer.normalize(token, Normalizer.Form.NFD), ""))
        return syllable.matches(plain.lowercase(vi))
    }

    // Each CJK base and its optional variation selector occupy one tap target.
    private val cluster = Regex("""(?s).\p{M}*""")
    private fun glyphs(value: String) = cluster.findAll(value).map { it.value }.toList()

    fun convert(input: String): Conversion {
        val source = nfc(input)
        val tokens = mutableListOf<Token>()
        var foreign = 0
        var unknown = 0
        var i = 0
        while (i < source.length) {
            val start = i
            val key = lengths.firstNotNullOfOrNull { len ->
                val end = start + len
                if (end > source.length || (end < source.length &&
                        source[end - 1].isLetter() && source[end].isLetter())) null
                else source.substring(start, end).lowercase(vi).takeIf { it.length == len && it in entries }
            }
            if (key == null) {
                val raw = word.matchAt(source, start)?.value
                if (raw != null) {
                    if (vietnamese(raw)) unknown++ else foreign++
                }
                val value = raw ?: source.substring(start, source.offsetByCodePoints(start, 1))
                i += value.length
                if (value != " " && value != "\t") tokens.add(Token(start, i, listOf(value)))
                continue
            }
            i += key.length
            val options = entries.getValue(key)
            val words = word.findAll(source.substring(start, i)).toList()
            val variants = options.map { glyphs(it) }
            val count = variants.first().size
            val aligned = words.size == count
            for (position in 0 until count) {
                val part = if (aligned) words[position] else null
                val startAt = part?.let { start + it.range.first } ?: start
                val endAt = part?.let { start + it.range.last + 1 } ?: i
                val candidates = variants.filter { it.size == count }.map { it[position] }.toMutableList()
                if (part != null && words.size > 1) {
                    candidates += entries[part.value.lowercase(vi)].orEmpty().filter { glyphs(it).size == 1 }
                }
                tokens.add(Token(startAt, endAt, candidates.distinct()))
            }
        }
        return Conversion(tokens, foreign, unknown)
    }

    fun segments(input: String): String {
        val source = nfc(input)
        val parts = JSONArray()
        val units = Regex("""[\p{L}\p{M}]+|\p{N}+(?:[.,]\p{N}+)*""").findAll(source).toList()
        var groupStart = 0
        var engine = ""
        var words = JSONArray()
        var weight = 0
        fun flush(end: Int) {
            if (words.length() == 0) return
            parts.put(JSONObject().put("type", engine).put("start", groupStart)
                .put("text", source.substring(groupStart, end))
                .put("words", words).put("weight", weight))
            words = JSONArray()
            weight = 0
            groupStart = end
        }
        units.forEachIndexed { i, m ->
            val key = m.value.lowercase(vi)
            val foreign = word.matches(key) && key !in singles && !vietnamese(key)
            val until = units.getOrNull(i+1)?.range?.first ?: source.length
            val type = if (foreign) "foreign" else "vietnamese"
            if (type != engine || m.range.first - groupStart >= 300) flush(m.range.first)
            engine = type
            val end = m.range.last + 1
            val gap = source.substring(end, until)
            val sentence = gap.any { it in ".!?…\n" }
            words.put(JSONObject().put("start", m.range.first).put("end", end).put("at", weight))
            weight += 8 + m.value.length.coerceAtMost(9) + when {
                sentence -> 11
                gap.any { it in ",;:" } -> 6
                else -> 0
            }
            if (sentence && until - groupStart >= 140) flush(until)
        }
        flush(source.length)
        return parts.toString()
    }
}
