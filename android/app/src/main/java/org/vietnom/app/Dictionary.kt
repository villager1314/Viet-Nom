package org.vietnom.app

import android.content.res.AssetManager
import org.json.JSONArray
import org.json.JSONObject
import java.text.Normalizer
import java.util.Locale

data class Conversion(val text: String, val foreign: Int, val unknown: Int)

class Dictionary(assets: AssetManager) {
    private val vi = Locale("vi")
    private val entries = HashMap<String, String>()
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
            entries[key] = pair.getString(1).trimStart('【','〖').trimEnd('】','〗')
                .substringBefore('/').substringBefore('（').trim()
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

    fun convert(input: String): Conversion {
        val source = nfc(input)
        val lower = source.lowercase(vi)
        val out = StringBuilder()
        var foreign = 0
        var unknown = 0
        var i = 0
        while (i < source.length) {
            val size = lengths.firstOrNull { len ->
                val end = i + len
                end <= source.length && (end == source.length ||
                    !source[end - 1].isLetter() || !source[end].isLetter()) &&
                    lower.substring(i, end) in entries
            }
            if (size != null) {
                out.append(entries.getValue(lower.substring(i, i + size)))
                i += size
            } else {
                val token = word.matchAt(source, i)?.value
                if (token == null) out.append(source[i++])
                else {
                    if (vietnamese(token)) unknown++ else foreign++
                    out.append(token)
                    i += token.length
                }
            }
        }
        return Conversion(out.toString().replace(Regex("[ \t]+"), ""), foreign, unknown)
    }

    fun segments(input: String): String {
        val parts = JSONArray()
        var last: JSONObject? = null
        for (m in Regex("""\p{L}+|[^\p{L}]+""").findAll(nfc(input))) {
            val key = m.value.lowercase(vi)
            val prev = last
            val type = when {
                !word.matches(key) -> prev?.getString("type") ?: "vietnamese"
                key in singles || vietnamese(key) || aliases.any { (a,b) ->
                    a in key && key.replaceFirst(a,b) in singles
                } -> "vietnamese"
                else -> "foreign"
            }
            if (prev != null && prev.getString("type") == type)
                prev.put("text", prev.getString("text") + m.value)
            else {
                last = JSONObject().put("type", type).put("text", m.value)
                parts.put(last)
            }
        }
        return parts.toString()
    }
}
