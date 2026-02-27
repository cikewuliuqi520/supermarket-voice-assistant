package com.example.voiceassistant.voice

import android.content.Context
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.util.Log
import com.iflytek.aikit.core.*
import java.io.File
import java.io.FileOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/**
 * 讯飞 AIKit 离线命令词识别封装
 * 基于 ESR (Embedded Speech Recognition) 能力
 */
class IflytekRecognizer(private val context: Context) {
    
    companion object {
        private const val TAG = "IflytekRecognizer"
        
        // 讯飞 AppId、ApiKey、ApiSecret
        const val APPID = "67223afa"
        const val API_KEY = "60a389fc679d35a4d1cb20673a7b0bcd"
        const val API_SECRET = "ODIwYTJkY2FhMDBiOGZhNmRkY2M5M2Q2"
        
        // 能力 ID
        private const val ABILITY_ID = "e75f07b62"
        
        // 录音参数
        private const val SAMPLE_RATE = 16000
        private const val BUFFER_SIZE = 1280
    }
    
    // 识别回调
    var onResult: ((String) -> Unit)? = null
    var onError: ((String) -> Unit)? = null
    var onVolumeChanged: ((Int) -> Unit)? = null
    
    // 状态
    @Volatile
    private var isInitialized = false
    @Volatile
    private var engineInit = false
    private val isRecording = AtomicBoolean(false)
    private val isEnd = AtomicBoolean(true)
    @Volatile
    private var initError: String? = null
    
    // 录音器
    private var audioRecord: AudioRecord? = null
    private var aiHandle: AiHandle? = null
    private var recordThread: Thread? = null
    
    // 工作目录
    private val workDir: String by lazy {
        context.filesDir.absolutePath + "/iflytek"
    }
    
    // 状态回调（用于 UI 显示）
    var onStatusChanged: ((String) -> Unit)? = null
    
    /**
     * 初始化 SDK
     */
    fun initSdk() {
        Log.d(TAG, "开始初始化 SDK...")
        onStatusChanged?.invoke("正在初始化语音引擎...")
        
        Log.d(TAG, "APPID: $APPID")
        Log.d(TAG, "工作目录: $workDir")
        
        try {
            // 创建工作目录
            val workDirFile = File(workDir)
            workDirFile.mkdirs()
            Log.d(TAG, "工作目录创建: ${workDirFile.exists()}")
            
            // 复制资源文件
            copyAssetsToWorkDir()
            
            // 生成命令词文件
            generateFsaFile()
            
            // 检查是否在模拟器上运行
            if (isEmulator()) {
                Log.w(TAG, "检测到模拟器，讯飞 SDK 可能不支持")
                initError = "模拟器不支持语音识别，请使用真机"
                return
            }
            
            // 设置日志
            AiHelper.getInst().setLogInfo(LogLvl.DEBUG, 1, "$workDir/aikit.log")
            
            // 初始化参数
            val params = BaseLibrary.Params.builder()
                .appId(APPID)
                .apiKey(API_KEY)
                .apiSecret(API_SECRET)
                .workDir(workDir)
                .build()
            
            Log.d(TAG, "SDK 参数配置完成，开始初始化...")
            onStatusChanged?.invoke("正在联网授权...")
            
            // 注册授权监听（必须在 initEntry 之前）
            AiHelper.getInst().registerListener(coreListener)
            
            // 初始化 SDK（需要在子线程）
            Thread {
                try {
                    Log.d(TAG, "调用 initEntry...")
                    AiHelper.getInst().initEntry(context.applicationContext, params)
                    Log.d(TAG, "initEntry 调用完成")
                } catch (e: Exception) {
                    Log.e(TAG, "SDK 初始化异常", e)
                    initError = "SDK 初始化失败: ${e.message}"
                }
            }.start()
            
        } catch (e: Exception) {
            Log.e(TAG, "SDK 初始化失败", e)
            initError = "初始化失败: ${e.message}"
        }
    }
    
    /**
     * 检测是否在模拟器上运行
     */
    private fun isEmulator(): Boolean {
        val isEmu = (android.os.Build.FINGERPRINT.startsWith("generic")
                || android.os.Build.FINGERPRINT.startsWith("unknown")
                || android.os.Build.MODEL.contains("google_sdk")
                || android.os.Build.MODEL.contains("Emulator")
                || android.os.Build.MODEL.contains("Android SDK built for x86")
                || android.os.Build.MANUFACTURER.contains("Genymotion")
                || android.os.Build.BRAND.startsWith("generic")
                || android.os.Build.DEVICE.startsWith("generic")
                || "google_sdk" == android.os.Build.PRODUCT)
        Log.d(TAG, "设备信息: MODEL=${android.os.Build.MODEL}, BRAND=${android.os.Build.BRAND}, isEmulator=$isEmu")
        return isEmu
    }
    
    /**
     * 授权回调
     */
    private val coreListener = object : CoreListener {
        override fun onAuthStateChange(type: ErrType, code: Int) {
            Log.d(TAG, "===== 授权回调 =====")
            Log.d(TAG, "type: $type, code: $code")
            
            when (type) {
                ErrType.AUTH -> {
                    if (code == 0) {
                        isInitialized = true
                        initError = null
                        Log.d(TAG, "✓ SDK 授权成功!")
                        onStatusChanged?.invoke("语音引擎就绪")
                        
                        // 注册能力监听
                        AiHelper.getInst().registerListener(ABILITY_ID, abilityListener)
                        
                        // 初始化引擎
                        initEngine()
                    } else {
                        initError = "SDK 授权失败，错误码: $code"
                        Log.e(TAG, "✗ SDK 授权失败: $code")
                        Log.e(TAG, "请检查: 1.网络连接 2.AppId/ApiKey/ApiSecret是否正确 3.应用是否已在讯飞控制台创建")
                        onStatusChanged?.invoke("授权失败: $code")
                    }
                }
                ErrType.HTTP -> {
                    Log.d(TAG, "HTTP 状态: $code")
                    if (code != 0) {
                        initError = "网络请求失败: $code，请检查网络连接"
                    }
                }
                else -> {
                    Log.d(TAG, "其他状态: type=$type, code=$code")
                }
            }
        }
    }
    
    /**
     * 能力监听回调
     */
    private val abilityListener = object : AiListener {
        override fun onResult(handleID: Int, outputData: List<AiResponse>?, usrContext: Any?) {
            if (outputData.isNullOrEmpty()) return
            
            for (response in outputData) {
                val key = response.key
                val bytes = response.value
                
                try {
                    val result = String(bytes, Charsets.UTF_8)
                    Log.d(TAG, "识别结果 [$key]: $result")
                    
                    // pgs 是实时结果，plain 是最终结果
                    if (key.contains("plain") || key.contains("pgs")) {
                        onResult?.invoke(result.trim())
                    }
                } catch (e: Exception) {
                    Log.e(TAG, "解析结果失败", e)
                }
                
                // 识别完成
                if (response.status == 2) {
                    end()
                }
            }
        }
        
        override fun onEvent(handleID: Int, event: Int, list: List<AiResponse>?, context: Any?) {
            Log.d(TAG, "onEvent: handleID=$handleID, event=$event")
        }
        
        override fun onError(handleID: Int, code: Int, msg: String?, context: Any?) {
            Log.e(TAG, "识别错误: code=$code, msg=$msg")
            onError?.invoke(msg ?: "识别错误: $code")
            stopListening()
        }
    }
    
    /**
     * 初始化引擎
     */
    private fun initEngine() {
        if (engineInit) return
        
        try {
            val engineBuilder = AiRequest.builder()
            engineBuilder.param("decNetType", "fsa")
            engineBuilder.param("punishCoefficient", 0.0)
            engineBuilder.param("wfst_addType", 0) // 0=中文
            
            val ret = AiHelper.getInst().engineInit(ABILITY_ID, engineBuilder.build())
            if (ret != 0) {
                Log.e(TAG, "引擎初始化失败: $ret")
                return
            }
            
            engineInit = true
            Log.d(TAG, "引擎初始化成功")
            
        } catch (e: Exception) {
            Log.e(TAG, "引擎初始化异常", e)
        }
    }
    
    /**
     * 开始识别
     */
    fun startListening() {
        Log.d(TAG, "startListening called, isInitialized=$isInitialized, engineInit=$engineInit")
        
        if (!isInitialized) {
            val errorMsg = initError ?: "语音识别未就绪，请稍后再试（首次使用需要联网授权）"
            Log.w(TAG, "SDK 未初始化: $errorMsg")
            onError?.invoke(errorMsg)
            return
        }
        
        if (!engineInit) {
            Log.w(TAG, "引擎未初始化，尝试初始化...")
            initEngine()
            if (!engineInit) {
                onError?.invoke("语音引擎初始化失败，请重启应用")
                return
            }
        }
        
        if (isRecording.get()) {
            Log.w(TAG, "正在录音中")
            return
        }
        
        try {
            // 开始会话
            val ret = start()
            if (ret != 0) {
                onError?.invoke("启动识别失败: $ret")
                return
            }
            
            // 创建录音器
            createAudioRecord()
            
            // 开始录音
            isRecording.set(true)
            audioRecord?.startRecording()
            
            // 启动录音线程
            recordThread = Thread {
                recordLoop()
            }
            recordThread?.start()
            
            Log.d(TAG, "开始录音")
            
        } catch (e: Exception) {
            Log.e(TAG, "启动录音失败", e)
            onError?.invoke("启动录音失败: ${e.message}")
        }
    }
    
    /**
     * 停止识别
     */
    fun stopListening() {
        if (!isRecording.get()) return
        
        isRecording.set(false)
        
        try {
            audioRecord?.stop()
            recordThread?.join(1000)
        } catch (e: Exception) {
            Log.e(TAG, "停止录音异常", e)
        }
        
        Log.d(TAG, "停止录音")
    }
    
    /**
     * 取消识别
     */
    fun cancel() {
        stopListening()
        end()
    }
    
    /**
     * 释放资源
     */
    fun release() {
        cancel()
        
        if (engineInit) {
            AiHelper.getInst().engineUnInit(ABILITY_ID)
            engineInit = false
        }
        
        AiHelper.getInst().unInit()
        isInitialized = false
        
        audioRecord?.release()
        audioRecord = null
    }
    
    /**
     * 开始会话
     */
    private fun start(): Int {
        // 加载命令词资源
        val fsaPath = "$workDir/fsa/commands.txt"
        val customBuilder = AiRequest.builder()
        customBuilder.customText("FSA", fsaPath, 0)
        
        var ret = AiHelper.getInst().loadData(ABILITY_ID, customBuilder.build())
        if (ret != 0) {
            Log.e(TAG, "loadData 失败: $ret")
            return ret
        }
        
        // 指定数据集
        ret = AiHelper.getInst().specifyDataSet(ABILITY_ID, "FSA", intArrayOf(0))
        if (ret != 0) {
            Log.e(TAG, "specifyDataSet 失败: $ret")
            return ret
        }
        
        // 设置参数
        val paramBuilder = AiRequest.builder()
        paramBuilder.param("languageType", 0) // 0=中文
        paramBuilder.param("vadEndGap", 60)
        paramBuilder.param("vadOn", true)
        paramBuilder.param("beamThreshold", 20)
        paramBuilder.param("hisGramThreshold", 3000)
        paramBuilder.param("vadLinkOn", false)
        paramBuilder.param("vadSpeechEnd", 80)
        paramBuilder.param("vadResponsetime", 1000)
        paramBuilder.param("postprocOn", false)
        
        isEnd.set(false)
        aiHandle = AiHelper.getInst().start(ABILITY_ID, paramBuilder.build(), null)
        
        if (aiHandle?.code != 0) {
            Log.e(TAG, "start 失败: ${aiHandle?.code}")
            return aiHandle?.code ?: -1
        }
        
        return 0
    }
    
    /**
     * 录音循环
     */
    private fun recordLoop() {
        val buffer = ByteArray(BUFFER_SIZE)
        var isFirst = true
        
        while (isRecording.get()) {
            val read = audioRecord?.read(buffer, 0, BUFFER_SIZE) ?: 0
            
            if (read > 0) {
                // 计算音量
                val volume = calculateVolume(buffer)
                onVolumeChanged?.invoke(volume)
                
                // 发送音频数据
                val status = when {
                    isFirst -> {
                        isFirst = false
                        AiStatus.BEGIN
                    }
                    else -> AiStatus.CONTINUE
                }
                
                write(buffer, status)
            }
        }
        
        // 发送结束帧
        write(ByteArray(BUFFER_SIZE), AiStatus.END)
    }
    
    /**
     * 写入音频数据
     */
    private fun write(data: ByteArray, status: AiStatus) {
        if (isEnd.get()) return
        
        val dataBuilder = AiRequest.builder()
        val aiAudio = AiAudio.get("audio").data(data).status(status).valid()
        dataBuilder.payload(aiAudio)
        
        val ret = AiHelper.getInst().write(dataBuilder.build(), aiHandle)
        if (ret == 0) {
            AiHelper.getInst().read(ABILITY_ID, aiHandle)
        }
    }
    
    /**
     * 结束会话
     */
    private fun end() {
        if (!isEnd.get()) {
            AiHelper.getInst().end(aiHandle)
            isEnd.set(true)
            aiHandle = null
            
            // 卸载资源
            AiHelper.getInst().unLoadData(ABILITY_ID, "FSA", 0)
        }
    }
    
    /**
     * 创建录音器
     */
    private fun createAudioRecord() {
        if (audioRecord == null) {
            audioRecord = AudioRecord(
                MediaRecorder.AudioSource.MIC,
                SAMPLE_RATE,
                AudioFormat.CHANNEL_IN_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
                BUFFER_SIZE * 2
            )
        }
    }
    
    /**
     * 计算音量
     */
    private fun calculateVolume(buffer: ByteArray): Int {
        var sum = 0.0
        for (i in buffer.indices step 2) {
            val v1 = buffer[i].toInt() and 0xFF
            val v2 = buffer[i + 1].toInt() and 0xFF
            var temp = v1 + (v2 shl 8)
            if (temp >= 0x8000) {
                temp = 0xFFFF - temp
            }
            sum += kotlin.math.abs(temp)
        }
        val avg = sum / buffer.size / 2
        return (kotlin.math.log10(1 + avg) * 10).toInt()
    }
    
    /**
     * 复制 assets 资源到工作目录
     */
    private fun copyAssetsToWorkDir() {
        val assetManager = context.assets
        val files = assetManager.list("iflytek") ?: return
        
        for (fileName in files) {
            if (fileName == "fsa" || fileName == "testAudio") continue
            
            val targetFile = File(workDir, fileName)
            if (!targetFile.exists()) {
                assetManager.open("iflytek/$fileName").use { input ->
                    FileOutputStream(targetFile).use { output ->
                        input.copyTo(output)
                    }
                }
                Log.d(TAG, "复制资源: $fileName")
            }
        }
    }
    
    /**
     * 生成命令词文件（FSA 格式）
     * 这里定义所有可识别的命令词
     */
    private fun generateFsaFile() {
        val fsaDir = File(workDir, "fsa")
        fsaDir.mkdirs()
        
        val fsaFile = File(fsaDir, "commands.txt")
        
        // FSA 格式的命令词列表
        // 包含查询、录入、修改、删除等指令
        val commands = buildString {
            appendLine("#FSA 1.0;")
            appendLine("0\t1\t<esr>")
            appendLine(";")
            
            // 定义命令词（用 | 分隔多个词）
            val keywords = listOf(
                // 查询相关
                "多少钱", "什么价", "价格", "查询", "查一下",
                // 录入相关  
                "录入", "添加", "新增", "加一个",
                // 修改相关
                "改价", "修改", "改成", "调价",
                // 删除相关
                "删除", "删掉", "移除",
                // 常见商品名（可以动态扩展）
                "农夫山泉", "可口可乐", "百事可乐", "康师傅", "统一",
                "蒙牛", "伊利", "娃哈哈", "王老吉", "加多宝",
                "乐事", "奥利奥", "好丽友", "旺旺", "达利园",
                // 数字
                "一", "二", "三", "四", "五", "六", "七", "八", "九", "十",
                "块", "元", "毛", "角",
                // 分类
                "饮料", "零食", "日用品", "调味品", "乳制品",
                // 密码
                "密码", "一四七二五八"
            )
            
            append("<esr>:")
            append(keywords.joinToString("|"))
            appendLine(";")
        }
        
        fsaFile.writeText(commands, Charsets.UTF_8)
        Log.d(TAG, "生成命令词文件: ${fsaFile.absolutePath}")
    }
    
    /**
     * 模拟识别结果（开发测试用）
     */
    fun simulateResult(text: String) {
        onResult?.invoke(text)
    }
}
