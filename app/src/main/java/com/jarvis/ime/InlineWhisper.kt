package com.jarvis.ime

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import com.k2fsa.sherpa.onnx.OfflineRecognizer
import com.k2fsa.sherpa.onnx.OfflineRecognizerConfig
import com.k2fsa.sherpa.onnx.OfflineModelConfig
import com.k2fsa.sherpa.onnx.OfflineWhisperModelConfig
import com.k2fsa.sherpa.onnx.OfflineSenseVoiceModelConfig
import com.k2fsa.sherpa.onnx.FeatureConfig
import java.util.concurrent.Executors
import java.util.concurrent.Future

/** One explicit foreground keyboard dictation session. PCM is held in RAM only. */
class InlineWhisper(private val context: Context) {
    private class Session {
        @Volatile var finish = false
        @Volatile var cancel = false
    }
    private val executor = Executors.newSingleThreadExecutor()
    // Partial decoding must not block the microphone read loop. Only one
    // inference is allowed per recognizer at a time (including the final decode).
    private val previews = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var active: Session? = null
    private var engine: OfflineRecognizer? = null
    private var usingDialect = false
    private var closed = false
    val busy: Boolean get() = active != null

    @SuppressLint("MissingPermission")
    fun start(status: (String) -> Unit, partial: (String) -> Unit, done: (String?, String?) -> Unit) {
        if (closed || active != null) return
        if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) {
            done(null, "请先授权麦克风")
            return
        }
        val dialect = DialectModelStore.ready(context)
        if (!dialect && !VoiceModelStore.ready(context)) {
            done(null, "请先在 JARVIS 主界面下载离线语音模型")
            return
        }
        val session = Session()
        active = session
        fun update(message: String) {
            main.post { if (active === session && !session.cancel) status(message) }
        }
        update("正在准备离线语音…")
        executor.execute {
            var recorder: AudioRecord? = null
            var previewWork: Future<String>? = null
            var audio: FloatArray? = null
            var result: String? = null
            var error: String? = null
            try {
                if (engine != null && usingDialect != dialect) {
                    engine?.release()
                    engine = null
                }
                if (engine == null && !session.cancel) {
                    val config = OfflineRecognizerConfig(
                        featConfig = FeatureConfig(sampleRate = 16000, featureDim = 80),
                        modelConfig = if (dialect) OfflineModelConfig(
                            senseVoice = OfflineSenseVoiceModelConfig(
                                model = DialectModelStore.file(context, "model.int8.onnx").absolutePath,
                                language = "auto",
                                useInverseTextNormalization = true
                            ),
                            tokens = DialectModelStore.file(context, "tokens.txt").absolutePath,
                            numThreads = 2, debug = false, provider = "cpu", modelType = "sense_voice"
                        ) else OfflineModelConfig(
                            whisper = OfflineWhisperModelConfig(
                                encoder = VoiceModelStore.file(context, "small-encoder.int8.onnx").absolutePath,
                                decoder = VoiceModelStore.file(context, "small-decoder.int8.onnx").absolutePath,
                                language = "zh",
                                task = "transcribe"
                            ),
                            tokens = VoiceModelStore.file(context, "small-tokens.txt").absolutePath,
                            numThreads = 2,
                            debug = false,
                            provider = "cpu",
                            modelType = "whisper"
                        )
                    )
                    engine = OfflineRecognizer(null, config)
                    usingDialect = dialect
                }
                if (!session.cancel && !session.finish) {
                    val rate = 16000
                    val minBuffer = AudioRecord.getMinBufferSize(rate, AudioFormat.CHANNEL_IN_MONO,
                        AudioFormat.ENCODING_PCM_16BIT)
                    check(minBuffer > 0) { "设备不支持录音格式" }
                    val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, rate,
                        AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
                        maxOf(minBuffer, 6400))
                    recorder = mic
                    check(mic.state == AudioRecord.STATE_INITIALIZED) { "麦克风初始化失败" }
                    val decoder = engine ?: error("模型未加载")
                    val maxSeconds = 45
                    val samples = FloatArray(rate * maxSeconds)
                    audio = samples
                    val chunk = ShortArray(1600)
                    var count = 0
                    var peak = 0
                    var voicedSamples = 0
                    var firstVoiced = -1
                    var lastVoiced = -1
                    var voicedSincePreview = false
                    var previewAt = 0
                    var previewWindow: IntRange? = null
                    // Preserve a quarter-second on both sides of detected speech.
                    fun speechWindow(): IntRange {
                        val padding = rate / 4
                        val start = (firstVoiced - padding).coerceAtLeast(0)
                        val end = (lastVoiced + padding + 1).coerceIn(start, count)
                        return start until end
                    }
                    mic.startRecording()
                    check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "无法开始录音" }
                    update("正在听…说完点结束")
                    while (!session.finish && !session.cancel && count < samples.size) {
                        val n = mic.read(chunk, 0, minOf(chunk.size, samples.size - count))
                        if (n < 0) error("麦克风读取失败")
                        for (i in 0 until n) {
                            val amplitude = kotlin.math.abs(chunk[i].toInt())
                            peak = maxOf(peak, amplitude)
                            if (amplitude > 100) {
                                if (firstVoiced < 0) firstVoiced = count
                                lastVoiced = count
                                voicedSamples++
                                voicedSincePreview = true
                            }
                            samples[count++] = chunk[i] / 32768f
                        }
                        // Use the preferred SenseVoice model for interim results.
                        // Never queue catch-up work or rerun the decoder on silence.
                        if (dialect && !session.finish && !session.cancel && voicedSincePreview &&
                            count - previewAt >= rate * 2 && previewWork?.isDone != false) {
                            val window = speechWindow()
                            val snapshot = samples.copyOfRange(window.first, window.last + 1)
                            previewAt = count
                            previewWindow = window
                            voicedSincePreview = false
                            previewWork = previews.submit<String> {
                                val preview = if (session.cancel || session.finish) {
                                    snapshot.fill(0f)
                                    ""
                                } else decode(decoder, snapshot, rate)
                                if (preview.isNotBlank()) main.post {
                                    if (active === session && !session.cancel && !session.finish) partial(preview)
                                }
                                preview
                            }
                        }
                    }
                    chunk.fill(0)
                    if ((context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0) {
                        android.util.Log.i("JarvisVoiceQA", "capture samples=$count voiced=$voicedSamples cancelled=${session.cancel}")
                    }
                    mic.stop()
                    mic.release()
                    recorder = null
                    if (!session.cancel && count >= 4000 && peak > 100) {
                        update(if (count == samples.size && !session.finish)
                            "已达${maxSeconds}秒，正在识别…" else "正在本地识别…")
                        // It is unsafe to cancel the Future and immediately reuse
                        // the native recognizer: cancellation may not stop inference.
                        val preview = runCatching { previewWork?.get() }.getOrNull()
                        if (!session.cancel) {
                            val window = speechWindow()
                            result = if (previewWindow == window && !preview.isNullOrBlank()) preview
                                else decode(decoder, samples.copyOfRange(window.first, window.last + 1), rate)
                        }
                    } else if (!session.cancel) error = "未检测到有效语音，请重试"
                }
            } catch (e: Throwable) {
                error = "语音识别失败：" + (e.message ?: e.javaClass.simpleName)
            } finally {
                recorder?.let { mic ->
                    runCatching { mic.stop() }
                    runCatching { mic.release() }
                }
                audio?.fill(0f)
                // A new session or release may already be queued on executor.
                // Join any native inference first, even after cancel or mic error.
                runCatching { previewWork?.get() }
            }
            main.post {
                if (active === session) {
                    active = null
                    if (!session.cancel && !closed) done(result, error)
                }
            }
        }
    }

    private fun decode(decoder: OfflineRecognizer, pcm: FloatArray, rate: Int): String {
        val debug = (context.applicationInfo.flags and android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE) != 0
        val started = android.os.SystemClock.elapsedRealtime()
        if (debug) android.util.Log.i("JarvisVoiceQA", "decode started samples=${pcm.size}")
        try {
            val stream = decoder.createStream()
            try {
                stream.acceptWaveform(pcm, rate)
                decoder.decode(stream)
                return SpeechTextCleanup.clean(decoder.getResult(stream).text)
            } finally {
                stream.release()
            }
        } finally {
            val frameCount = pcm.size
            pcm.fill(0f)
            if (debug) android.util.Log.i("JarvisVoiceQA", "decode ended samples=$frameCount ms=${android.os.SystemClock.elapsedRealtime() - started}")
        }
    }

    fun stop() { active?.finish = true }
    fun cancel() {
        active?.cancel = true
        active = null
    }
    fun close() {
        if (closed) return
        closed = true
        cancel()
        executor.execute {
            previews.shutdown()
            runCatching { engine?.release() }
            engine = null
        }
        executor.shutdown()
    }
}
