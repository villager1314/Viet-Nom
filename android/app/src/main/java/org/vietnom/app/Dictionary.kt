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
        units.forEachIndexed { i, m ->
            val key = m.value.lowercase(vi)
            val foreign = word.matches(key) && key !in singles && !vietnamese(key) &&
                aliases.none { (a,b) -> a in key && key.replaceFirst(a,b) in singles }
            val until = units.getOrNull(i+1)?.range?.first ?: source.length
            parts.put(JSONObject().put("type", if (foreign) "foreign" else "vietnamese")
                .put("start", m.range.first).put("end", m.range.last + 1)
                .put("text", source.substring(m.range.first, until).trim()))
        }
        return parts.toString()
    }
}
