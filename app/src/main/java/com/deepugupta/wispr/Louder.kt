// Wispr by Deepu Gupta. Copyright 2026 Deepu Gupta. SPDX-License-Identifier: Apache-2.0
package com.deepugupta.wispr

import android.media.MediaCodec
import android.media.MediaCodecInfo
import android.media.MediaMuxer
import android.media.MediaExtractor
import android.media.MediaFormat
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sqrt

/**
 * Cleans a recording before it is transcribed: turns a soft one up. Very long ones are left alone.
 */
object Louder {
    private const val QUIET = 0.25f
    private const val TARGET = 0.7f
    private const val MAX_GAIN = 10f
    private const val SILENCE = 0.003
    private const val CLEAR = 0.05
    private const val MAX_US = 5 * 60 * 1_000_000L

    /** Off only in device tests: an emulator mic hears nothing but noise. */
    @Volatile var checkVoice = true

    /** A louder copy next to [src] (AAC, a WAV only if the phone cannot encode), or [src] itself when nothing needs doing. */
    fun boost(src: File, noVoice: () -> Unit = {}): File = runCatching {
        val (pcm, rate) = decode(src) ?: return src
        if (checkVoice && !hasVoice(pcm, rate)) { noVoice(); return src }
        val out = amplify(pcm, rate) ?: return src
        // a WAV is five times the upload of AAC: minutes on a slow uplink
        val small = File(src.path + ".loud.m4a")
        if (runCatching { encode(out, small) }.isSuccess) small else {
            small.delete()
            File(src.path + ".wav").apply { writeBytes(out) }
        }
    }.getOrDefault(src)

    /**
     * False for silence and steady noise (fan, hiss, traffic hum): speech models invent words for those.
     * Speech rises and falls, so its loud moments stand well above its quiet ones.
     */
    internal fun hasVoice(pcm: ShortArray, rate: Int): Boolean {
        val frame = rate / 33 // 30 ms
        if (pcm.size < frame * 10) return true
        val levels = levels(pcm, frame).apply { sort() }
        val loud = loud(levels)
        val quiet = levels[levels.size / 10]
        return loud > SILENCE && (loud > CLEAR || loud > quiet * 2.5)
    }

    private fun levels(pcm: ShortArray, frame: Int) = DoubleArray(pcm.size / frame) { i ->
        var sum = 0.0
        for (k in i * frame until (i + 1) * frame) sum += pcm[k].toDouble() * pcm[k]
        sqrt(sum / frame) / 32767
    }

    /** About 0.2 s of sound is enough, however long the recording. */
    private fun loud(sorted: DoubleArray) = sorted[sorted.size - 1 - minOf(sorted.size / 20, 6)]

    /** Mono 16-bit samples to a 16 kHz WAV, turned up if soft; null if loud enough. */
    internal fun amplify(pcm: ShortArray, rate: Int): ByteArray? {
        if (pcm.isEmpty()) return null
        val step = (rate / 16000).coerceAtLeast(1)
        // the 99.5th percentile, so one tap on the phone doesn't count as a loud voice
        val sorted = IntArray(pcm.size) { abs(pcm[it].toInt()) }.apply { sort() }
        val peak = sorted[((sorted.size - 1) * 0.995).toInt()] / 32767f
        if (peak <= 0f || peak > QUIET) return null
        val gain = minOf(TARGET / peak, MAX_GAIN)
        val n = pcm.size / step
        val wav = ByteBuffer.allocate(44 + n * 2).order(ByteOrder.LITTLE_ENDIAN)
        val hz = rate / step
        wav.put("RIFF".toByteArray()).putInt(36 + n * 2).put("WAVEfmt ".toByteArray())
        wav.putInt(16).putShort(1).putShort(1).putInt(hz).putInt(hz * 2).putShort(2).putShort(16)
        wav.put("data".toByteArray()).putInt(n * 2)
        for (i in 0 until n) {
            var sum = 0
            for (k in 0 until step) sum += pcm[i * step + k]
            wav.putShort((sum / step * gain).roundToInt().coerceIn(-32768, 32767).toShort())
        }
        return wav.array()
    }

    /** [wav] as made by [amplify] (44 byte header, mono 16-bit) to AAC in an MP4 file. */
    internal fun encode(wav: ByteArray, out: File) {
        val rate = ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN).getInt(24)
        val format = MediaFormat.createAudioFormat(MediaFormat.MIMETYPE_AUDIO_AAC, rate, 1).apply {
            setInteger(MediaFormat.KEY_AAC_PROFILE, MediaCodecInfo.CodecProfileLevel.AACObjectLC)
            setInteger(MediaFormat.KEY_BIT_RATE, 48_000)
        }
        val c = MediaCodec.createEncoderByType(MediaFormat.MIMETYPE_AUDIO_AAC)
        var muxer: MediaMuxer? = null
        try {
            c.configure(format, null, null, MediaCodec.CONFIGURE_FLAG_ENCODE)
            c.start()
            val m = MediaMuxer(out.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4).also { muxer = it }
            val info = MediaCodec.BufferInfo()
            var at = 44
            var fed = false
            var track = -1
            var idle = 0
            while (idle < 500) {
                if (!fed) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val buf = c.getInputBuffer(i)!!
                        val n = minOf(buf.capacity(), wav.size - at) and 1.inv()
                        buf.clear()
                        buf.put(wav, at, n)
                        fed = n == 0
                        c.queueInputBuffer(i, 0, n, (at - 44) / 2 * 1_000_000L / rate, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        at += n
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) { track = m.addTrack(c.outputFormat); m.start() }
                else if (o >= 0) {
                    idle = 0
                    if (info.size > 0 && info.flags and MediaCodec.BUFFER_FLAG_CODEC_CONFIG == 0) m.writeSampleData(track, c.getOutputBuffer(o)!!, info)
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) { m.stop(); return }
                } else idle++
            }
            error("encoder stalled")
        } finally {
            muxer?.release()
            c.release()
        }
    }

    internal fun decode(src: File): Pair<ShortArray, Int>? {
        val ex = MediaExtractor()
        var codec: MediaCodec? = null
        try {
            ex.setDataSource(src.path)
            val format = ex.getTrackFormat(0)
            if (format.getLong(MediaFormat.KEY_DURATION) > MAX_US) return null
            ex.selectTrack(0)
            val c = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
            codec = c
            c.configure(format, null, null, 0)
            c.start()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            val bytes = ByteArrayOutputStream()
            val info = MediaCodec.BufferInfo()
            var fed = false
            var idle = 0
            while (idle < 500) {
                if (!fed) {
                    val i = c.dequeueInputBuffer(10_000)
                    if (i >= 0) {
                        val size = ex.readSampleData(c.getInputBuffer(i)!!, 0)
                        fed = size < 0
                        c.queueInputBuffer(i, 0, maxOf(size, 0), if (fed) 0 else ex.sampleTime, if (fed) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!fed) ex.advance()
                    }
                }
                val o = c.dequeueOutputBuffer(info, 10_000)
                if (o >= 0) {
                    idle = 0
                    val chunk = ByteArray(info.size)
                    c.getOutputBuffer(o)!!.apply { position(info.offset) }.get(chunk)
                    bytes.write(chunk)
                    c.releaseOutputBuffer(o, false)
                    if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) {
                        val all = ByteBuffer.wrap(bytes.toByteArray()).order(ByteOrder.LITTLE_ENDIAN).asShortBuffer()
                        return ShortArray(all.limit() / channels) { all.get(it * channels) } to rate
                    }
                } else if (o == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                    rate = c.outputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                    channels = c.outputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                } else idle++
            }
            return null // the decoder stalled: keep the original
        } finally {
            codec?.release()
            ex.release()
        }
    }
}
