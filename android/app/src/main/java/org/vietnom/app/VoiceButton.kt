package org.vietnom.app

import android.Manifest
import android.annotation.SuppressLint
import android.content.pm.PackageManager
import android.content.res.AssetManager
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.widget.Toast
import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.k2fsa.sherpa.onnx.*
import kotlinx.coroutines.*
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

private const val hz = 16000
private enum class Stage { Idle, Recording, Decoding }

@SuppressLint("MissingPermission")
private suspend fun capture(stop: AtomicBoolean): FloatArray = withContext(Dispatchers.IO) {
    val channel = AudioFormat.CHANNEL_IN_MONO
    val encoding = AudioFormat.ENCODING_PCM_16BIT
    val minimum = AudioRecord.getMinBufferSize(hz, channel, encoding)
    check(minimum > 0)
    val recorder = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION,
        hz, channel, encoding, maxOf(minimum * 2, 8192))
    val data = ShortArray(hz * 30)
    var count = 0
    try {
        check(recorder.state == AudioRecord.STATE_INITIALIZED)
        recorder.startRecording()
        check(recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING)
        while (!stop.get() && count < data.size) {
            ensureActive()
            val n = recorder.read(data, count, minOf(640, data.size - count))
            check(n > 0)
            count += n
        }
    } finally {
        if (recorder.recordingState == AudioRecord.RECORDSTATE_RECORDING) runCatching { recorder.stop() }
        recorder.release()
    }
    if (count < hz / 5) return@withContext FloatArray(0)
    FloatArray(count) { data[it] / 32768f }
}

private fun transcribe(assets: AssetManager, audio: FloatArray): String {
    if (audio.isEmpty()) return ""
    val model = OfflineModelConfig(
        transducer = OfflineTransducerModelConfig(
            encoder = "vi-asr/encoder.int8.onnx",
            decoder = "vi-asr/decoder.onnx",
            joiner = "vi-asr/joiner.int8.onnx"),
        tokens = "vi-asr/tokens.txt", numThreads = 2)
    val recognizer = OfflineRecognizer(assets, OfflineRecognizerConfig(modelConfig = model))
    try {
        val stream = recognizer.createStream()
        try {
            stream.acceptWaveform(audio, hz)
            recognizer.decode(stream)
            return recognizer.getResult(stream).text.trim().lowercase(Locale("vi"))
        } finally { stream.release() }
    } finally { recognizer.release() }
}

@Composable
fun VoiceButton(enabled: Boolean, onBusy: (Boolean) -> Unit, onResult: (String) -> Unit) {
    val context = LocalContext.current
    val lifecycle = (LocalActivity.current as MainActivity).lifecycle
    val scope = rememberCoroutineScope()
    val finish = remember { AtomicBoolean() }
    var stage by remember { mutableStateOf(Stage.Idle) }
    var task by remember { mutableStateOf<Job?>(null) }
    val deliver by rememberUpdatedState(onResult)
    fun notice(message: String) = Toast.makeText(context, message, Toast.LENGTH_SHORT).show()
    fun begin() {
        if (!enabled || stage != Stage.Idle) return
        finish.set(false)
        stage = Stage.Recording
        onBusy(true)
        task = scope.launch {
            try {
                val audio = capture(finish)
                stage = Stage.Decoding
                val result = withContext(Dispatchers.Default) { transcribe(context.assets, audio) }
                if (result.isBlank()) notice("没听清，请再说一次") else deliver(result)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                notice(if (stage == Stage.Recording) "无法录音，请检查麦克风权限和占用情况" else "离线识别失败，请重试")
            } finally {
                stage = Stage.Idle
                onBusy(false)
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {
        if (it) begin() else notice("允许麦克风权限后才能使用语音输入")
    }
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_STOP) {
                finish.set(true)
                task?.cancel()
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            finish.set(true)
            task?.cancel()
        }
    }
    when (stage) {
        Stage.Idle -> IconButton(enabled = enabled, onClick = {
            if (context.checkSelfPermission(Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED)
                begin()
            else permission.launch(Manifest.permission.RECORD_AUDIO)
        }) { Icon(painterResource(R.drawable.mic_input), "越南语语音输入") }
        Stage.Recording -> TextButton({ finish.set(true) }) { Text("停止录音") }
        Stage.Decoding -> Text("识别中…", style = MaterialTheme.typography.labelMedium)
    }
}
