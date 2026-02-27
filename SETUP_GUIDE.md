# 讯飞离线语音识别 SDK 集成指南

## 一、注册讯飞账号

1. 访问 https://www.xfyun.cn/
2. 注册开发者账号
3. 实名认证（个人/企业）

## 二、创建应用

1. 登录控制台
2. 点击「创建应用」
3. 填写应用信息：
   - 应用名称：超市语音助手
   - 应用平台：Android
   - 应用分类：工具
4. 记录 **AppId**（后面要用）

## 三、开通离线语音识别服务

1. 在应用详情页，点击「添加新服务」
2. 选择「语音识别」→「离线命令词识别」或「离线语音听写」
3. 根据需要选择免费版或付费版

## 四、下载 SDK

1. 在应用详情页，点击「SDK 下载」
2. 选择：
   - 平台：Android
   - 功能：离线语音识别
3. 下载 SDK 压缩包

## 五、集成到项目

### 5.1 复制文件

将 SDK 中的文件复制到项目：

```
SDK 文件                          →  项目位置
libs/Msc.jar                      →  app/libs/Msc.jar
libs/armeabi-v7a/libmsc.so        →  app/src/main/jniLibs/armeabi-v7a/libmsc.so
libs/arm64-v8a/libmsc.so          →  app/src/main/jniLibs/arm64-v8a/libmsc.so
assets/                           →  app/src/main/assets/
```

### 5.2 修改 build.gradle.kts

```kotlin
dependencies {
    // 添加讯飞 SDK
    implementation(files("libs/Msc.jar"))
    
    // ... 其他依赖
}
```

### 5.3 初始化 SDK

修改 `VoiceAssistantApp.kt`：

```kotlin
import com.iflytek.cloud.SpeechConstant
import com.iflytek.cloud.SpeechUtility

class VoiceAssistantApp : Application() {
    override fun onCreate() {
        super.onCreate()
        instance = this
        
        // 初始化讯飞 SDK（替换为你的 AppId）
        SpeechUtility.createUtility(this, SpeechConstant.APPID + "=你的AppId")
    }
}
```

### 5.4 实现语音识别

修改 `SpeechManager.kt`：

```kotlin
import com.iflytek.cloud.RecognizerListener
import com.iflytek.cloud.RecognizerResult
import com.iflytek.cloud.SpeechConstant
import com.iflytek.cloud.SpeechError
import com.iflytek.cloud.SpeechRecognizer

class SpeechManager(private val context: Context) {
    
    private var recognizer: SpeechRecognizer? = null
    
    private fun initASR() {
        recognizer = SpeechRecognizer.createRecognizer(context) { code ->
            if (code != ErrorCode.SUCCESS) {
                Log.e("SpeechManager", "初始化失败，错误码：$code")
            }
        }
        
        // 设置离线识别参数
        recognizer?.apply {
            setParameter(SpeechConstant.DOMAIN, "iat")
            setParameter(SpeechConstant.LANGUAGE, "zh_cn")
            setParameter(SpeechConstant.ACCENT, "mandarin") // 普通话
            setParameter(SpeechConstant.ENGINE_TYPE, SpeechConstant.TYPE_LOCAL) // 离线
            setParameter(SpeechConstant.ASR_AUDIO_PATH, context.externalCacheDir?.absolutePath + "/asr.pcm")
        }
    }
    
    fun startListening() {
        recognizer?.startListening(recognizerListener)
    }
    
    fun stopListening() {
        recognizer?.stopListening()
    }
    
    private val recognizerListener = object : RecognizerListener {
        override fun onResult(result: RecognizerResult?, isLast: Boolean) {
            result?.resultString?.let { json ->
                // 解析识别结果
                val text = parseResult(json)
                if (isLast && text.isNotEmpty()) {
                    onRecognitionResult?.invoke(text)
                }
            }
        }
        
        override fun onError(error: SpeechError?) {
            onRecognitionError?.invoke(error?.errorDescription ?: "未知错误")
        }
        
        override fun onBeginOfSpeech() {}
        override fun onEndOfSpeech() {}
        override fun onVolumeChanged(volume: Int, data: ByteArray?) {}
        override fun onEvent(eventType: Int, arg1: Int, arg2: Int, obj: Bundle?) {}
    }
    
    private fun parseResult(json: String): String {
        // 解析讯飞返回的 JSON 结果
        // 格式：{"sn":1,"ls":true,"bg":0,"ed":0,"ws":[{"bg":0,"cw":[{"w":"你好","sc":0}]}]}
        try {
            val jsonObject = JSONObject(json)
            val wsArray = jsonObject.getJSONArray("ws")
            val sb = StringBuilder()
            for (i in 0 until wsArray.length()) {
                val cwArray = wsArray.getJSONObject(i).getJSONArray("cw")
                sb.append(cwArray.getJSONObject(0).getString("w"))
            }
            return sb.toString()
        } catch (e: Exception) {
            return ""
        }
    }
}
```

## 六、离线资源配置

离线识别需要下载语言模型资源：

1. 在讯飞控制台下载离线资源包
2. 将资源文件放入 `app/src/main/assets/` 目录
3. 首次运行时会自动加载

## 七、常见问题

### Q1: 识别不准确
- 检查麦克风权限是否授予
- 确保环境噪音不要太大
- 尝试说话更清晰、语速适中

### Q2: 初始化失败
- 检查 AppId 是否正确
- 检查网络连接（首次需要联网验证）
- 检查 SDK 文件是否完整

### Q3: 离线模式不工作
- 确保已下载离线资源包
- 检查 ENGINE_TYPE 是否设置为 TYPE_LOCAL
- 首次使用需要联网激活

## 八、测试建议

1. 先用在线模式测试基本功能
2. 确认在线模式正常后，切换到离线模式
3. 在真实收银台环境测试，评估噪音影响
