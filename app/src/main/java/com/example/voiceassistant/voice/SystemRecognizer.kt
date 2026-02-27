package com.example.voiceassistant.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log

/**
 * 系统语音识别封装
 * 使用 Android 系统自带的语音识别服务
 */
class SystemRecognizer(private val context: Context) {
    
    companion object {
        private const val TAG = "SystemRecognizer"
    }
    
    private var speechRecognizer: SpeechRecognizer? = null
    private var isListening = false
    
    // 回调
    var onResult: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onPartialResult: ((String) -> Unit)? = null
    var onReadyForSpeech: (() -> Unit)? = null
    var onEndOfSpeech: (() -> Unit)? = null
    
    /**
     * 初始化 - 小米等国产手机可能返回 false，但实际可以用
     */
    fun init(): Boolean {
        // 不检查 isRecognitionAvailable，直接创建
        // 小米手机虽然返回 false，但实际可能支持
        try {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context)
            speechRecognizer?.setRecognitionListener(recognitionListener)
            Log.d(TAG, "语音识别器创建成功")
            return true
        } catch (e: Exception) {
            Log.e(TAG, "创建语音识别器失败", e)
            return false
        }
    }
    
    /**
     * 开始识别
     */
    fun startListening() {
        if (isListening) {
            Log.w(TAG, "已经在识别中")
            return
        }
        
        // 如果识别器为空，尝试重新创建
        if (speechRecognizer == null) {
            init()
        }
        
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, "zh-CN")
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 1)
            // 增加超时时间 - 说完后等待时间
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 3000L)
            // 增加最小说话时间
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 5000L)
            // 不限制识别时长
            putExtra("android.speech.extra.DICTATION_MODE", true)
        }
        
        try {
            speechRecognizer?.startListening(intent)
            isListening = true
            Log.d(TAG, "开始语音识别")
        } catch (e: Exception) {
            Log.e(TAG, "启动识别失败", e)
            onError?.invoke("启动识别失败: ${e.message}")
        }
    }
    
    /**
     * 停止识别
     */
    fun stopListening() {
        if (!isListening) return
        
        try {
            speechRecognizer?.stopListening()
        } catch (e: Exception) {
            Log.e(TAG, "停止识别异常", e)
        }
        isListening = false
    }
    
    /**
     * 取消识别
     */
    fun cancel() {
        try {
            speechRecognizer?.cancel()
        } catch (e: Exception) {
            Log.e(TAG, "取消识别异常", e)
        }
        isListening = false
    }
    
    /**
     * 释放资源
     */
    fun release() {
        cancel()
        speechRecognizer?.destroy()
        speechRecognizer = null
    }
    
    /**
     * 识别监听器
     */
    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            Log.d(TAG, "准备就绪，请说话")
            onReadyForSpeech?.invoke()
        }
        
        override fun onBeginningOfSpeech() {
            Log.d(TAG, "检测到语音")
        }
        
        override fun onRmsChanged(rmsdB: Float) {
            // 音量变化
        }
        
        override fun onBufferReceived(buffer: ByteArray?) {}
        
        override fun onEndOfSpeech() {
            Log.d(TAG, "语音结束")
            isListening = false
            onEndOfSpeech?.invoke()
        }
        
        override fun onError(error: Int) {
            isListening = false
            val errorMsg = when (error) {
                SpeechRecognizer.ERROR_AUDIO -> "录音错误"
                SpeechRecognizer.ERROR_CLIENT -> "客户端错误，请重试"
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "权限不足，请授予麦克风权限"
                SpeechRecognizer.ERROR_NETWORK -> "网络错误，请检查网络连接"
                SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "网络超时，请重试"
                SpeechRecognizer.ERROR_NO_MATCH -> "没有识别到语音，请再说一遍"
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "识别服务忙，请稍后重试"
                SpeechRecognizer.ERROR_SERVER -> "服务器错误，请重试"
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "说话时间太长或没有检测到语音，请简短说话后松开按钮"
                else -> "识别错误: $error"
            }
            Log.e(TAG, "识别错误: $errorMsg (code=$error)")
            
            // 重新初始化识别器，避免下次失败
            release()
            init()
            
            onError?.invoke(errorMsg)
        }
        
        override fun onResults(results: Bundle?) {
            isListening = false
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val result = matches?.firstOrNull() ?: ""
            
            Log.d(TAG, "识别结果: $result")
            if (result.isNotBlank()) {
                onResult?.invoke(result)
            } else {
                onError?.invoke("没有识别到内容")
            }
        }
        
        override fun onPartialResults(partialResults: Bundle?) {
            val matches = partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
            val result = matches?.firstOrNull() ?: ""
            if (result.isNotBlank()) {
                onPartialResult?.invoke(result)
            }
        }
        
        override fun onEvent(eventType: Int, params: Bundle?) {}
    }
}
