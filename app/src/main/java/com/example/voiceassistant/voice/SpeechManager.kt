package com.example.voiceassistant.voice

import android.content.Context
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import java.util.*

/**
 * 语音管理器
 * 封装语音识别（系统）和语音合成（系统 TTS）功能
 */
class SpeechManager(private val context: Context) {
    
    companion object {
        private const val TAG = "SpeechManager"
    }
    
    // 语音合成（TTS）
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    
    // 系统语音识别
    private var recognizer: SystemRecognizer? = null
    private var isRecognizerReady = false
    
    // 语音识别回调
    var onRecognitionResult: ((String) -> Unit)? = null
    var onRecognitionError: ((String) -> Unit)? = null
    var onVolumeChanged: ((Int) -> Unit)? = null
    
    // TTS 回调
    var onSpeakStart: (() -> Unit)? = null
    var onSpeakDone: (() -> Unit)? = null
    
    // 状态回调
    var onStatusChanged: ((String) -> Unit)? = null
    
    /**
     * 初始化语音管理器
     */
    fun init() {
        initTTS()
        initASR()
    }
    
    /**
     * 初始化语音合成
     */
    private fun initTTS() {
        tts = TextToSpeech(context) { status ->
            if (status == TextToSpeech.SUCCESS) {
                val result = tts?.setLanguage(Locale.CHINESE)
                ttsReady = result != TextToSpeech.LANG_MISSING_DATA 
                        && result != TextToSpeech.LANG_NOT_SUPPORTED
                
                // 设置语速
                tts?.setSpeechRate(1.1f)
                
                // 设置回调
                tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) {
                        onSpeakStart?.invoke()
                    }
                    
                    override fun onDone(utteranceId: String?) {
                        onSpeakDone?.invoke()
                    }
                    
                    override fun onError(utteranceId: String?) {
                        onSpeakDone?.invoke()
                    }
                })
                
                Log.d(TAG, "TTS 初始化成功")
            } else {
                Log.e(TAG, "TTS 初始化失败")
            }
        }
    }
    
    /**
     * 初始化语音识别（系统语音识别）
     */
    private fun initASR() {
        recognizer = SystemRecognizer(context)
        
        // 设置回调
        recognizer?.onResult = { text ->
            Log.d(TAG, "识别结果: $text")
            onRecognitionResult?.invoke(text)
        }
        
        recognizer?.onError = { error ->
            Log.e(TAG, "识别错误: $error")
            onRecognitionError?.invoke(error)
        }
        
        recognizer?.onPartialResult = { text ->
            // 实时显示部分结果
            onStatusChanged?.invoke("识别中: $text")
        }
        
        recognizer?.onReadyForSpeech = {
            onStatusChanged?.invoke("请说话...")
        }
        
        recognizer?.onEndOfSpeech = {
            onStatusChanged?.invoke("识别中...")
        }
        
        // 初始化
        isRecognizerReady = recognizer?.init() ?: false
        Log.d(TAG, "语音识别初始化: $isRecognizerReady")
        onStatusChanged?.invoke("按住说话")
    }
    
    /**
     * 开始语音识别
     */
    fun startListening() {
        if (!isRecognizerReady) {
            onRecognitionError?.invoke("语音识别未就绪")
            return
        }
        recognizer?.startListening()
    }
    
    /**
     * 停止语音识别
     */
    fun stopListening() {
        recognizer?.stopListening()
    }
    
    /**
     * 取消语音识别
     */
    fun cancelListening() {
        recognizer?.cancel()
    }
    
    /**
     * 语音播报
     */
    fun speak(text: String) {
        if (ttsReady) {
            tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "utterance_${System.currentTimeMillis()}")
        }
    }
    
    /**
     * 停止播报
     */
    fun stopSpeaking() {
        tts?.stop()
    }
    
    /**
     * 释放资源
     */
    fun release() {
        tts?.stop()
        tts?.shutdown()
        tts = null
        recognizer?.release()
        recognizer = null
    }
    
    /**
     * 模拟识别结果（开发测试用）
     */
    fun simulateRecognition(text: String) {
        onRecognitionResult?.invoke(text)
    }
}
