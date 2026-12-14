package com.openiv.lite.core

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import java.nio.charset.StandardCharsets
import kotlin.math.max
import kotlin.math.min

data class AwcStream(
    val id: Int,
    val size: Int,
    val sampleRate: Int,
    val codec: Int,
    val tag55Offset: Int,
    val tag76Offset: Int,
    val data: ByteArray
) {
    val codecLabel: String
        get() = when (codec) {
            0, 2 -> "PCM 16-bit"
            4 -> "IMA ADPCM"
            5 -> "XMA2"
            11, 12 -> "Opus/Vorbis"
            else -> "Codec #$codec"
        }
}

data class AwcDocument(
    val name: String,
    var bytes: ByteArray,
    var streams: List<AwcStream>
)

object AwcCodec {

    private const val MAGIC_ADAT = 0x54414441
    private var activeTrack: AudioTrack? = null

    fun parse(name: String, b: ByteArray): AwcDocument {
        if (b.size < 16 || BinaryUtils.i32le(b, 0) != MAGIC_ADAT) {
            throw IllegalArgumentException("Bukan file ADAT (.awc).")
        }
        val fl = BinaryUtils.i32le(b, 4)
        val n = BinaryUtils.i32le(b, 8)
        var p = 16
        if ((fl and 0x400000) != 0) p += 4
        if ((fl and 0x10000) != 0) p += n * 2
        if ((fl and 0x200000) != 0) p += (n + 1) * 4

        val headers = mutableListOf<Pair<Int, Int>>()
        for (i in 0 until n) {
            if (p + 4 > b.size) break
            val x = BinaryUtils.i32le(b, p)
            headers += (x and 0x1FFFFFFF) to (x ushr 29)
            p += 4
        }

        val streams = mutableListOf<AwcStream>()
        for ((id, tagCount) in headers) {
            var off = -1
            var sz = 0
            var sr = 44100
            var cd = -1
            var t5 = -1
            var t7 = -1
            for (t in 0 until tagCount) {
                if (p + 8 > b.size) break
                val g = BinaryUtils.u64le(b, p)
                val ty = ((g ushr 56) and 0xFFL).toInt()
                val z = ((g ushr 28) and 0x0FFFFFFFL).toInt()
                val o = (g and 0x0FFFFFFFL).toInt()
                if (ty == 0x55) {
                    off = o; sz = z; t5 = p
                } else if (ty == 0x76 && o + 16 <= b.size) {
                    t7 = o
                    sr = BinaryUtils.u16le(b, o + 8)
                    cd = b[o + 15].toInt() and 0xFF
                }
                p += 8
            }
            if (off >= 0 && off + sz <= b.size) {
                streams += AwcStream(
                    id = id,
                    size = sz,
                    sampleRate = sr,
                    codec = cd,
                    tag55Offset = t5,
                    tag76Offset = t7,
                    data = b.copyOfRange(off, off + sz)
                )
            }
        }
        return AwcDocument(name, b, streams)
    }

    fun replaceStreamWithWav(doc: AwcDocument, targetStream: AwcStream, wavBytes: ByteArray): AwcDocument {
        if (wavBytes.size < 44 ||
            String(wavBytes, 0, 4, StandardCharsets.US_ASCII) != "RIFF" ||
            String(wavBytes, 8, 4, StandardCharsets.US_ASCII) != "WAVE"
        ) {
            error("Bukan file WAV yang valid.")
        }
        var ch = 1
        var sr = 44100
        var pcm: ByteArray? = null
        var p = 12
        while (p + 8 <= wavBytes.size) {
            val id = String(wavBytes, p, 4, StandardCharsets.US_ASCII)
            val sz = BinaryUtils.i32le(wavBytes, p + 4)
            val ds = p + 8
            if (id == "fmt " && ds + 8 <= wavBytes.size) {
                ch = BinaryUtils.u16le(wavBytes, ds + 2)
                sr = BinaryUtils.i32le(wavBytes, ds + 4)
            } else if (id == "data" && ds + sz <= wavBytes.size) {
                pcm = wavBytes.copyOfRange(ds, ds + sz)
            }
            p = ds + sz + (sz and 1)
        }
        var mono = pcm ?: error("Data audio WAV tidak ditemukan.")
        if (ch > 1) {
            val frames = mono.size / (2 * ch)
            val out = ByteArray(frames * 2)
            for (i in 0 until frames) {
                var sum = 0
                for (c in 0 until ch) {
                    val o = (i * ch + c) * 2
                    val sample = ((mono[o].toInt() and 0xFF) or (mono[o + 1].toInt() shl 8)).toShort().toInt()
                    sum += sample
                }
                val avg = (sum / ch).coerceIn(-32768, 32767)
                out[i * 2] = (avg and 0xFF).toByte()
                out[i * 2 + 1] = ((avg ushr 8) and 0xFF).toByte()
            }
            mono = out
        }

        val alignedLen = ((doc.bytes.size + 15) / 16) * 16
        val out = ByteArray(alignedLen + mono.size)
        System.arraycopy(doc.bytes, 0, out, 0, doc.bytes.size)
        System.arraycopy(mono, 0, out, alignedLen, mono.size)
        val tag55 = (0x55L shl 56) or
            ((mono.size.toLong() and 0x0FFFFFFFL) shl 28) or
            (alignedLen.toLong() and 0x0FFFFFFFL)
        BinaryUtils.putU64le(out, targetStream.tag55Offset, tag55)
        if (targetStream.tag76Offset >= 0) {
            BinaryUtils.putU32le(out, targetStream.tag76Offset, (mono.size ushr 1).toLong())
            BinaryUtils.putU16le(out, targetStream.tag76Offset + 8, sr)
            out[targetStream.tag76Offset + 15] = 0
        }
        val updated = parse(doc.name, out)
        doc.bytes = updated.bytes
        doc.streams = updated.streams
        return doc
    }

    fun playStream(stream: AwcStream) {
        stopPlayback()
        if (stream.codec != 0 && stream.codec != 2) return
        val pcm = stream.data
        if (pcm.isEmpty()) return
        val rate = max(8000, min(192000, stream.sampleRate))
        val minBuf = AudioTrack.getMinBufferSize(
            rate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT
        ).coerceAtLeast(pcm.size)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(rate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build()
            )
            .setBufferSizeInBytes(minBuf)
            .setTransferMode(AudioTrack.MODE_STATIC)
            .build()
        track.write(pcm, 0, pcm.size)
        track.play()
        activeTrack = track
    }

    fun stopPlayback() {
        try {
            activeTrack?.stop()
            activeTrack?.release()
        } catch (_: Exception) {
        }
        activeTrack = null
    }
}
