package com.xingheyuzhuan.shiguangschedule.ui.campus.expense

import android.Manifest
import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat

/**
 * 语音记账。
 *
 * 两条路：
 *  ① 系统内置识别（SpeechRecognizer）—— 有就用，响应快
 *  ② 系统「语音输入」界面（RecognizerIntent）—— ①不可用时兜底（很多国产机只支持这个）
 */
@Composable
internal fun rememberVoiceInput(
    onResult: (String) -> Unit,
    onError: (String) -> Unit,
): VoiceInputHandle {
    val context = LocalContext.current
    var listening by remember { mutableStateOf(false) }
    var lastText by remember { mutableStateOf("") }

    val recognizer = remember {
        runCatching {
            if (!SpeechRecognizer.isRecognitionAvailable(context)) null
            else SpeechRecognizer.createSpeechRecognizer(context)
        }.getOrNull()
    }

    // 兜底：拉起系统语音输入界面
    val fallbackLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        listening = false
        if (result.resultCode == Activity.RESULT_OK) {
            val text = result.data
                ?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)
                ?.firstOrNull()
                .orEmpty()
            if (text.isNotBlank()) onResult(text) else onError("没听清，再说一次")
        }
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (!granted) onError("需要麦克风权限才能语音记账")
    }

    fun hasAudioPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun buildIntent(): Intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
        putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
        putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
        putExtra(RecognizerIntent.EXTRA_PROMPT, "说一句：食堂吃饭十五块")
        putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 3)
    }

    DisposableEffect(Unit) {
        onDispose { runCatching { recognizer?.destroy() } }
    }

    fun start() {
        if (!hasAudioPermission()) {
            permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            onError("请允许麦克风权限后再点一次")
            return
        }

        val r = recognizer
        if (r == null) {
            // 没有内置识别 → 拉起系统语音输入
            listening = true
            try {
                fallbackLauncher.launch(buildIntent())
            } catch (_: ActivityNotFoundException) {
                listening = false
                onError("这台手机没装语音识别，可以用语音输入法直接打字")
            }
            return
        }

        listening = true
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) {}
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() { listening = false }
            override fun onError(error: Int) {
                listening = false
                // 不再自动拉系统面板：同一个引擎会再弹一次同样的错，反而更懵
                onError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH -> "没听清，再说一次"
                        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "没听到声音，再说一次"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "需要麦克风权限"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                            "语音引擎连不上（系统提示要授权/联网）。可以去 设置→应用→语音引擎 打开联网权限，" +
                                "或者用输入法的语音输入直接打字"
                        SpeechRecognizer.ERROR_SERVER -> "语音服务暂时不可用，先手打吧"
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "上一次还在识别，等一下再点"
                        else -> "识别失败（$error），可以用输入法语音输入"
                    }
                )
            }
            override fun onResults(results: Bundle?) {
                listening = false
                val text = results
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    .orEmpty()
                lastText = text
                if (text.isNotBlank()) onResult(text) else onError("没听清，再说一次")
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults
                    ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull()
                    ?.let { lastText = it }
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        runCatching { r.startListening(buildIntent()) }
    }

    return VoiceInputHandle(
        available = true,
        listening = listening,
        partial = lastText,
        start = ::start,
        stop = { runCatching { recognizer?.stopListening() }; listening = false },
    )
}

internal data class VoiceInputHandle(
    val available: Boolean,
    val listening: Boolean,
    val partial: String,
    val start: () -> Unit,
    val stop: () -> Unit,
)
