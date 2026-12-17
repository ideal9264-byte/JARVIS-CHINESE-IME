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

/** One explicit foreground keyboard dictation session. PCM is held in RAM only. */
class InlineWhisper(private val context: Context) {
    private class Session {
        @Volatile var finish = false
        @Volatile var cancel = false
    }
    private val executor = Executors.newSingleThreadExecutor()
    private val main = Handler(Looper.getMainLooper())
    private var active: Session? = null
    private var engine: OfflineRecognizer? = null
    private var usingDialect = false
    private var closed = false
    val busy: Boolean get() = active != null

    @SuppressLint("MissingPermission")
    fun start(status: (String) -> Unit, done: (String?, String?) -> Unit) {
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
                    val samples = FloatArray(rate * 25)
                    val chunk = ShortArray(1600)
                    var count = 0
                    var peak = 0
                    mic.startRecording()
                    check(mic.recordingState == AudioRecord.RECORDSTATE_RECORDING) { "无法开始录音" }
                    update("正在听…说完点结束")
                    while (!session.finish && !session.cancel && count < samples.size) {
                        val n = mic.read(chunk, 0, minOf(chunk.size, samples.size - count))
                        if (n < 0) error("麦克风读取失败")
                        for (i in 0 until n) {
                            peak = maxOf(peak, kotlin.math.abs(chunk[i].toInt()))
                            samples[count++] = chunk[i] / 32768f
                        }
                    }
                    mic.stop()
                    mic.release()
                    recorder = null
                    if (!session.cancel && count >= 4000 && peak > 100) {
                        update("正在本地识别…")
                        val decoder = engine ?: error("模型未加载")
                        val stream = decoder.createStream()
                        try {
                            stream.acceptWaveform(samples.copyOf(count), rate)
                            decoder.decode(stream)
                            result = SpeechTextCleanup.clean(decoder.getResult(stream).text)
                        } finally { stream.release() }
                    } else if (!session.cancel) error = "未检测到有效语音，请重试"
                }
            } catch (e: Throwable) {
                error = "语音识别失败：" + (e.message ?: e.javaClass.simpleName)
            } finally {
                recorder?.let { mic ->
                    runCatching { mic.stop() }
                    runCatching { mic.release() }
                }
            }
            main.post {
                if (active === session) {
                    active = null
                    if (!session.cancel && !closed) done(result, error)
                }
            }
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
        executor.execute { runCatching { engine?.release() }; engine = null }
        executor.shutdown()
    }
}
