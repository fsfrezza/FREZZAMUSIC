package com.frezzamusic.app.data

import android.content.Context
import android.media.AudioFormat
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.nio.ByteOrder
import kotlin.math.abs

internal data class SungSection(val startMs: Long, val endMs: Long)

internal object SungSections {
    // Estimate voiced activity from band-limited, centered, periodic audio.
    // Centered instruments can also score as voiced in a finished mix.
    suspend fun detect(context: Context, audio: String): List<SungSection> = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        var decoder: MediaCodec? = null
        try {
            val uri = Uri.parse(audio)
            if (uri.scheme in listOf("http", "https")) extractor.setDataSource(audio, emptyMap())
            else extractor.setDataSource(context, uri, null)
            val audioTrack = (0 until extractor.trackCount).first {
                extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME)?.startsWith("audio/") == true
            }
            extractor.selectTrack(audioTrack)
            val format = extractor.getTrackFormat(audioTrack)
            val codec = MediaCodec.createDecoderByType(checkNotNull(format.getString(MediaFormat.KEY_MIME)))
            decoder = codec
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            var channels = format.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            var inputEnded = false
            val detector = Detector()
            var stalled = 0
            while (stalled < 250) {
                ensureActive()
                if (!inputEnded) {
                    val index = codec.dequeueInputBuffer(10_000)
                    if (index >= 0) {
                        val buffer = checkNotNull(codec.getInputBuffer(index))
                        val size = extractor.readSampleData(buffer, 0)
                        inputEnded = size < 0
                        codec.queueInputBuffer(index, 0, size.coerceAtLeast(0), if (inputEnded) 0 else extractor.sampleTime,
                            if (inputEnded) MediaCodec.BUFFER_FLAG_END_OF_STREAM else 0)
                        if (!inputEnded) extractor.advance()
                    }
                }
                when (val index = codec.dequeueOutputBuffer(info, 10_000)) {
                    MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                        val output = codec.outputFormat
                        rate = output.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                        channels = output.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                        require(!output.containsKey(MediaFormat.KEY_PCM_ENCODING) ||
                            output.getInteger(MediaFormat.KEY_PCM_ENCODING) == AudioFormat.ENCODING_PCM_16BIT)
                    }
                    MediaCodec.INFO_TRY_AGAIN_LATER -> stalled++
                    else -> if (index >= 0) {
                        stalled = 0
                        val buffer = checkNotNull(codec.getOutputBuffer(index)).order(ByteOrder.nativeOrder())
                        buffer.position(info.offset)
                        buffer.limit(info.offset + info.size)
                        while (buffer.remaining() >= channels * 2) {
                            val left = buffer.short.toDouble()
                            val right = if (channels >= 2) buffer.short.toDouble() else left
                            repeat((channels - 2).coerceAtLeast(0)) { buffer.short }
                            detector.push((left + right) / 65536, (left - right) / 65536, rate)
                        }
                        codec.releaseOutputBuffer(index, false)
                        if (info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return@withContext detector.sections()
                    }
                }
            }
            error("Audio decoder stalled")
        } finally {
            try {
                decoder?.release()
            } finally {
                extractor.release()
            }
        }
    }

    fun align(cues: List<SubtitleCue>, sections: List<SungSection>, offset: Long): List<SubtitleCue>? {
        val proposed = cues.toMutableList()
        var matched = 0
        for ((index, cue) in cues.withIndex()) {
            if (cue.text.isBlank()) continue
            val previous = proposed.getOrNull(index - 1)?.startMs ?: -1
            val next = cues.getOrNull(index + 1)?.startMs ?: Long.MAX_VALUE
            val expectedStart = cue.startMs - offset
            val expectedEnd = if (cue.endMs == Long.MAX_VALUE) null else cue.endMs - offset
            val start = sections.asSequence().map { it.startMs }
                .filter { abs(it - expectedStart) <= 1500 && it + offset > previous &&
                    it + offset >= 0 && it + offset <= next - 200 }
                .minByOrNull { abs(it - expectedStart) }?.plus(offset) ?: cue.startMs
            // A sung passage may cover multiple lines. Match the end near this line's
            // existing endpoint independently, without extending into the next line.
            val end = if (expectedEnd == null) cue.endMs else sections.asSequence().map { it.endMs }
                .filter { abs(it - expectedEnd) <= 1100 && it + offset >= start + 200 && it + offset <= next }
                .minByOrNull { abs(it - expectedEnd) }?.plus(offset)
                ?: maxOf(start + 100, cue.endMs + start - cue.startMs).coerceAtMost(next)
            if (end <= start || (start == cue.startMs && end == cue.endMs)) continue
            proposed[index] = cue.copy(startMs = start, endMs = end)
            matched++
        }
        val lyricCount = cues.count { it.text.isNotBlank() }
        return proposed.takeIf { matched >= maxOf(1, (lyricCount + 3) / 4) }
    }

    private class Detector {
        private val samples = DoubleArray(320)
        private val scores = mutableListOf<Double>()
        private var count = 0
        private var phase = 0
        private var low = 0.0
        private var high = 0.0
        private var sideEnergy = 0.0

        fun push(mid: Double, side: Double, rate: Int) {
            phase += 8000
            if (phase < rate) return
            phase -= rate
            low += .14 * (mid - low)
            high += .62 * (mid - high)
            samples[count++] = high - low
            sideEnergy += side * side
            if (count != samples.size) return
            val power = samples.sumOf { it * it }
            var periodicity = 0.0
            for (lag in 14..72 step 2) {
                var cross = 0.0
                var delayed = 0.0
                var current = 0.0
                for (i in 72 until samples.size step 2) {
                    val a = samples[i]
                    val b = samples[i - lag]
                    cross += a * b
                    current += a * a
                    delayed += b * b
                }
                periodicity = maxOf(periodicity, cross / kotlin.math.sqrt(current * delayed + 1e-12))
            }
            scores += power * periodicity * periodicity * (power / (power + .3 * sideEnergy + 1e-9))
            sideEnergy = 0.0
            count = 0
        }

        fun sections(): List<SungSection> {
            if (scores.isEmpty()) return emptyList()
            val sorted = scores.sorted()
            val threshold = maxOf(.0003, sorted[sorted.size * 2 / 3] * .7)
            val sections = mutableListOf<SungSection>()
            var start = -1
            var last = -1
            var strongFrames = 0
            for (index in scores.indices) {
                val score = scores[index]
                if (score <= threshold * .55) continue
                if (index - last > 5 && start >= 0) {
                    if (last - start >= 4 && strongFrames >= 3) sections += SungSection(start * 40L, (last + 1) * 40L)
                    start = -1
                    strongFrames = 0
                }
                if (start < 0) start = index
                if (score >= threshold) strongFrames++
                last = index
            }
            if (start >= 0 && last - start >= 4 && strongFrames >= 3) sections += SungSection(start * 40L, (last + 1) * 40L)
            return sections
        }
    }
}
