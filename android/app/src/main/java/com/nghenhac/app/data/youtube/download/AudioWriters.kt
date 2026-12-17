package com.nghenhac.app.data.youtube.download

import de.sciss.jump3r.mp3.BitStream
import de.sciss.jump3r.mp3.GainAnalysis
import de.sciss.jump3r.mp3.ID3Tag
import de.sciss.jump3r.mp3.Lame
import de.sciss.jump3r.mp3.Presets
import de.sciss.jump3r.mp3.Quantize
import de.sciss.jump3r.mp3.QuantizePVT
import de.sciss.jump3r.mp3.Reservoir
import de.sciss.jump3r.mp3.Takehiro
import de.sciss.jump3r.mp3.VBRTag
import de.sciss.jump3r.mp3.Version
import de.sciss.jump3r.mpg.MPGLib
import java.io.ByteArrayOutputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Base64

/** Tên bài, nghệ sĩ, ảnh bìa ghi vào file tải về. */
class AudioTags(val title: String, val artist: String, val cover: ByteArray?) {
    val coverType: String
        get() = if (cover != null && cover.size > 3 && cover[0] == 0x89.toByte()) "image/png" else "image/jpeg"
}

/**
 * Đóng gói tiếng Opus vào file .ogg. Tiếng giữ nguyên, không nén lại nên không mất chất lượng.
 * Theo RFC 3533 (Ogg) và RFC 7845 (Opus trong Ogg).
 */
class OggOpusWriter(private val out: OutputStream, head: ByteArray, tags: AudioTags) {
    private val lacing = ByteArrayOutputStream()
    private val body = ByteArrayOutputStream()
    private var sequence = 0
    private var granule = 0L

    init {
        packet(head)
        flush(FIRST, 0)
        packet(comments(tags))
        flush(0, 0)
    }

    fun write(packet: ByteArray) {
        if (packet.isEmpty()) return
        // Một trang chứa tối đa 255 khúc, gói sắp tràn thì sang trang mới.
        if (lacing.size() + packet.size / 255 + 1 > PAGE_SEGMENTS) flush(0, granule)
        packet(packet)
        granule += samples(packet)
    }

    fun finish() {
        flush(LAST, granule)
        out.flush()
    }

    private fun packet(data: ByteArray) {
        var at = 0
        while (true) {
            if (lacing.size() == MAX_SEGMENTS) flush(0, NO_PACKET_ENDS, continues = true)
            val size = minOf(255, data.size - at)
            lacing.write(size)
            body.write(data, at, size)
            at += size
            if (size < 255) return
        }
    }

    private var continued = false

    private fun flush(flags: Int, granule: Long, continues: Boolean = false) {
        val segments = lacing.toByteArray()
        val page = ByteBuffer.allocate(27 + segments.size + body.size()).order(ByteOrder.LITTLE_ENDIAN)
            .put("OggS".toByteArray())
            .put(0)
            .put((flags or if (continued) CONTINUED else 0).toByte())
            .putLong(granule)
            .putInt(SERIAL)
            .putInt(sequence++)
            .putInt(0)
            .put(segments.size.toByte())
            .put(segments)
            .put(body.toByteArray())
        page.putInt(22, crc(page.array()))
        out.write(page.array())
        lacing.reset()
        body.reset()
        continued = continues
    }

    /** Số mẫu (48 kHz) trong một gói, tính từ byte đầu của gói. */
    private fun samples(packet: ByteArray): Int {
        val toc = packet[0].toInt() and 0xFF
        val config = toc shr 3
        val frame = when {
            config < 12 -> intArrayOf(480, 960, 1920, 2880)[config and 3]
            config < 16 -> intArrayOf(480, 960)[config and 1]
            else -> intArrayOf(120, 240, 480, 960)[config and 3]
        }
        val count = when (toc and 3) {
            0 -> 1
            3 -> if (packet.size > 1) packet[1].toInt() and 63 else 0
            else -> 2
        }
        return frame * count
    }

    private fun comments(tags: AudioTags): ByteArray {
        val picture = tags.cover?.let { cover ->
            val type = tags.coverType.toByteArray()
            // Loại 3 = ảnh bìa trước. Kích thước để 0, trình đọc tự xem trong ảnh.
            val block = ByteBuffer.allocate(32 + type.size + cover.size)
                .putInt(3).putInt(type.size).put(type).putInt(0)
                .putInt(0).putInt(0).putInt(0).putInt(0)
                .putInt(cover.size).put(cover)
            "METADATA_BLOCK_PICTURE=" + Base64.getEncoder().encodeToString(block.array())
        }
        val lines = listOfNotNull("TITLE=${tags.title}", "ARTIST=${tags.artist}", picture).map { it.toByteArray() }
        val vendor = "Lunea".toByteArray()
        val data = ByteBuffer.allocate(8 + 4 + vendor.size + 4 + lines.sumOf { 4 + it.size }).order(ByteOrder.LITTLE_ENDIAN)
        data.put("OpusTags".toByteArray()).putInt(vendor.size).put(vendor).putInt(lines.size)
        lines.forEach { data.putInt(it.size).put(it) }
        return data.array()
    }

    private fun crc(data: ByteArray): Int {
        var crc = 0
        for (b in data) crc = (crc shl 8) xor CRC[((crc ushr 24) xor (b.toInt() and 0xFF)) and 0xFF]
        return crc
    }

    companion object {
        private const val SERIAL = 0x4E4E
        private const val CONTINUED = 1
        private const val FIRST = 2
        private const val LAST = 4
        private const val MAX_SEGMENTS = 255
        private const val PAGE_SEGMENTS = 200
        private const val NO_PACKET_ENDS = -1L
        private val CRC = IntArray(256) { i ->
            var r = i shl 24
            repeat(8) { r = if (r < 0) (r shl 1) xor 0x04C11DB7 else r shl 1 }
            r
        }

        /** Phần mở đầu chuẩn, dùng khi file gốc không kèm. */
        fun defaultHead(channels: Int): ByteArray = ByteBuffer.allocate(19).order(ByteOrder.LITTLE_ENDIAN)
            .put("OpusHead".toByteArray()).put(1).put(channels.toByte()).putShort(312).putInt(48_000).putShort(0).put(0)
            .array()
    }
}

/** Nén PCM 16 bit thành MP3 bằng jump3r, bản Java của LAME (LGPL). */
class Mp3Writer(private val out: OutputStream, sampleRate: Int, private val channels: Int, kbps: Int, tags: AudioTags) {
    private val lame = Lame()
    private val flags = run {
        val bits = BitStream()
        val gain = GainAnalysis()
        val mpg = MPGLib()
        val version = Version()
        val vbr = VBRTag()
        val presets = Presets()
        val table = QuantizePVT()
        val quantize = Quantize()
        val id3 = ID3Tag()
        val reservoir = Reservoir()
        val huffman = Takehiro()
        lame.setModules(gain, bits, presets, table, quantize, vbr, version, id3, mpg)
        bits.setModules(gain, mpg, version, vbr)
        id3.setModules(bits, version)
        presets.setModules(lame)
        quantize.setModules(bits, reservoir, table, huffman)
        table.setModules(huffman, reservoir, lame.enc.psy)
        reservoir.setModules(bits)
        huffman.setModules(table)
        vbr.setModules(lame, bits, version)
        lame.lame_init().also {
            it.num_channels = channels
            it.in_samplerate = sampleRate
            it.out_samplerate = sampleRate
            it.brate = kbps
            it.quality = 5
            it.bWriteVbrTag = false
            id3.id3tag_init(it)
            it.write_id3tag_automatic = false
            check(lame.lame_init_params(it) >= 0) { "mp3" }
        }
    }

    init {
        out.write(id3(tags))
    }

    /** [pcm]: các kênh xen kẽ nhau. */
    fun write(pcm: ShortArray, size: Int) {
        val frames = size / channels
        if (frames == 0) return
        // LAME nhận số 32 bit.
        val left = IntArray(frames) { pcm[it * channels].toInt() shl 16 }
        val right = if (channels == 1) left else IntArray(frames) { pcm[it * channels + 1].toInt() shl 16 }
        val mp3 = ByteArray(frames * 5 / 4 + 7200)
        val count = lame.lame_encode_buffer_int(flags, left, right, frames, mp3, 0, mp3.size)
        check(count >= 0) { "mp3" }
        out.write(mp3, 0, count)
    }

    fun finish() {
        val mp3 = ByteArray(7200)
        val count = lame.lame_encode_flush(flags, mp3, 0, mp3.size)
        if (count > 0) out.write(mp3, 0, count)
        out.flush()
        lame.lame_close(flags)
    }

    /** Thẻ ID3v2.3. */
    private fun id3(tags: AudioTags): ByteArray {
        val frames = ByteArrayOutputStream()
        fun frame(id: String, data: ByteArray) {
            frames.write(ByteBuffer.allocate(10).put(id.toByteArray()).putInt(data.size).putShort(0).array())
            frames.write(data)
        }
        // 1 = UTF-16 có dấu thứ tự byte.
        fun text(value: String) = byteArrayOf(1) + value.toByteArray(Charsets.UTF_16)
        frame("TIT2", text(tags.title))
        frame("TPE1", text(tags.artist))
        if (tags.cover != null) {
            frame("APIC", byteArrayOf(0) + tags.coverType.toByteArray() + byteArrayOf(0, 3, 0) + tags.cover)
        }
        val size = frames.size()
        val header = ByteBuffer.allocate(10).put("ID3".toByteArray()).put(3).put(0).put(0)
        for (shift in intArrayOf(21, 14, 7, 0)) header.put(((size shr shift) and 0x7F).toByte())
        return header.array() + frames.toByteArray()
    }
}
