package com.nghenhac.app.data.audio

import com.nghenhac.app.data.info.Net
import com.nghenhac.app.playback.audio.Band
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.net.URLDecoder
import java.net.URLEncoder
import java.security.MessageDigest
import kotlin.math.abs

/** Một tai nghe đã có người đo. */
data class PhoneModel(val name: String, val path: String, val by: String)

class PhoneCurve(val model: PhoneModel, val bands: List<Band>)

/**
 * Đường chỉnh cho từng tai nghe của dự án AutoEq (giấy phép MIT).
 * Danh sách tải một lần rồi giữ trong máy, so tên ngay trên máy, chỉ tải thêm đúng đường của tai nghe cần dùng.
 * Cách so tên phải giống App/electron/autoeq.js của bản PC.
 */
class AutoEq(private val dir: File, private val text: suspend (String) -> String) {
    constructor(dir: File, net: Net) : this(dir, { url -> net.text(url) })

    private val lock = Mutex()
    private var models: List<PhoneModel>? = null

    suspend fun search(query: String): List<PhoneModel> = withContext(Dispatchers.Default) { search(all(), query.take(80)) }

    /** Đường đã chọn tay, không có thì tìm theo tên thiết bị. null khi không chắc là tai nghe nào. */
    suspend fun find(device: String, picked: String?): PhoneCurve? = withContext(Dispatchers.Default) {
        val list = all()
        val model = if (picked != null) list.firstOrNull { it.path == picked } else match(list, device.take(120))
        model?.let { PhoneCurve(it, bandsOf(it)) }
    }

    private suspend fun all(): List<PhoneModel> = lock.withLock {
        val file = File(dir, "index.md")
        val fresh = file.exists() && System.currentTimeMillis() - file.lastModified() < FRESH_MS
        if (fresh) models?.let { return it }
        val loaded = if (fresh) {
            withContext(Dispatchers.IO) { file.readText() }
        } else {
            runCatching { text("$ROOT/INDEX.md").also { if (parseIndex(it).isEmpty()) throw IOException("empty") else save(file, it) } }
                .getOrElse { if (file.exists()) file.readText() else throw it }
        }
        parseIndex(loaded).also { models = it }
    }

    private suspend fun bandsOf(model: PhoneModel): List<Band> {
        val key = MessageDigest.getInstance("SHA-1").digest(model.path.toByteArray()).joinToString("") { "%02x".format(it) }
        val file = File(dir, "$key.txt")
        if (file.exists()) parseFilters(file.readText()).takeIf { it.isNotEmpty() }?.let { return it }
        val folder = model.path.split('/').joinToString("/") { encode(URLDecoder.decode(it.replace("+", "%2B"), "UTF-8")) }
        val loaded = text("$ROOT/$folder/${encode(model.name)}%20ParametricEQ.txt")
        val bands = parseFilters(loaded)
        if (bands.isEmpty()) throw IOException("empty")
        save(file, loaded)
        return bands
    }

    private suspend fun save(file: File, text: String) = withContext(Dispatchers.IO) {
        dir.mkdirs()
        val part = File(dir, "${file.name}.tmp")
        part.writeText(text)
        if (!part.renameTo(file)) {
            file.delete()
            part.renameTo(file)
        }
    }

    internal companion object {
        const val ROOT = "https://raw.githubusercontent.com/jaakkopasanen/AutoEq/master/results"
        const val FRESH_MS = 30L * 24 * 3600 * 1000
        private val SOURCES = listOf("oratory1990", "crinacle", "rtings", "innerfidelity")
        private val KINDS = mapOf("LSC" to 1, "LS" to 1, "PK" to 0, "HSC" to -1, "HS" to -1)

        /** Từ đứng ngay sau tên mà gặp thì là đời khác của tai nghe đó. */
        private val NEXT = Regex("\\d|^(pro|max|plus|ultra|lite|mini|se|fe|air|nc|neo|open|anc|ii|iii|iv|v|gen)$")
        private val PLAIN = Regex("^(headphones?|headset|earphones?|earbuds?|stereo|bluetooth|tws|s|\\d)$")
        private val NOTE = Regex("\\((?!\\d\\))[^)]*\\)")
        private val LE = Regex("\\ble[-_ ]")
        private val QC = Regex("\\bqc ?(?=\\d|ultra|earbuds)")
        private val GENERIC = Regex("\\b(wireless|headphones|over-ear)\\b")
        private val OTHER = Regex("[^\\p{L}\\p{N}+]+")
        private val LINE = Regex("^- \\[(.+)]\\(\\./(.+)\\) by (.+?)(?: on (.+))?$")
        private val FILTER = Regex("^Filter \\d+: ON (\\w+) Fc ([\\d.]+) Hz Gain (-?[\\d.]+) dB Q ([\\d.]+)")
        private val EXTRA = Regex("\\(([^)]*)\\)")

        private fun encode(text: String) = URLEncoder.encode(text, "UTF-8").replace("+", "%20")

        private fun words(text: String) = text.lowercase()
            .replace(NOTE, " ").replace(LE, " ").replace(QC, "quietcomfort ").replace(GENERIC, " ").replace(OTHER, " ")
            .split(' ').filter { it.isNotEmpty() }

        fun parseIndex(text: String): List<PhoneModel> =
            text.lineSequence().mapNotNull { LINE.find(it.trim()) }.map { PhoneModel(it.groupValues[1], it.groupValues[2], it.groupValues[3]) }.toList()

        private fun rank(model: PhoneModel): Int {
            val source = SOURCES.indexOf(model.by.lowercase()).let { if (it < 0) SOURCES.size else it }
            val extra = EXTRA.find(model.name)?.groupValues?.get(1)?.lowercase()
            val kind = when {
                extra == null -> 0
                "anc on" in extra || "noise cancelling on" in extra || "default" in extra -> 1
                "anc off" in extra -> 2
                else -> 3
            }
            return kind * 10 + source
        }

        fun match(list: List<PhoneModel>, device: String): PhoneModel? {
            val have = words(device)
            val whole = have.joinToString("")
            if (whole.length < 3) return null
            var best: PhoneModel? = null
            var top = Int.MIN_VALUE
            for (item in list) {
                val all = words(item.name)
                for (drop in 0..minOf(2, all.size - 1)) {
                    val model = all.drop(drop)
                    val text = model.joinToString("")
                    val digit = text.any { it in '0'..'9' }
                    if (text.length < 4 || (drop > 0 && !digit && (drop > 1 || model.size < 2))) continue
                    if (whole != text && !within(have, text, if (drop > 0) all[drop - 1] else null)) continue
                    val score = text.length * 1000 - rank(item)
                    if (score > top) {
                        top = score
                        best = item
                    }
                    break
                }
            }
            return best
        }

        /** Tên máy có chứa trọn tên tai nghe không, ví dụ "An’s AirPods Pro". */
        private fun within(have: List<String>, text: String, brand: String?): Boolean {
            if (text.length < 5) return false
            for (i in have.indices) {
                if (brand != null && i > 0 && have[i - 1] != brand && !PLAIN.matches(have[i - 1])) continue
                var joined = ""
                var j = i
                while (j < have.size && joined.length < text.length) {
                    joined += have[j++]
                    if (joined == text && !NEXT.containsMatchIn(have.getOrElse(j) { "" })) return true
                }
            }
            return false
        }

        fun search(list: List<PhoneModel>, query: String): List<PhoneModel> {
            val need = words(query)
            if (need.isEmpty()) return emptyList()
            return list.filter { item -> item.name.lowercase().let { name -> need.all { it in name } } }
                .groupBy { it.name.lowercase() }.values.map { same -> same.minBy(::rank) }
                .sortedWith(compareBy({ it.name.length }, { it.name })).take(40)
        }

        fun parseFilters(text: String): List<Band> = text.lineSequence().mapNotNull { FILTER.find(it.trim()) }.mapNotNull { m ->
            val kind = KINDS[m.groupValues[1]] ?: return@mapNotNull null
            val (hz, gain, q) = m.groupValues.drop(2).map { it.toDoubleOrNull() ?: return@mapNotNull null }
            Band(kind, hz, gain, q).takeIf { hz in 10.0..24000.0 && abs(gain) <= 24 && q in 0.1..12.0 }
        }.take(12).toList()
    }
}
