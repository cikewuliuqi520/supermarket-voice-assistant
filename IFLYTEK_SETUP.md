# 讯飞语音 SDK 集成指南

## 一、注册讯飞开放平台

1. 访问 [讯飞开放平台](https://www.xfyun.cn/)
2. 注册账号并登录
3. 进入控制台 → 创建应用
4. 记录 **AppId**（后续需要填入代码）

## 二、下载 SDK

1. 在控制台选择「语音听写」服务
2. 选择「离线语音识别」（免费额度够用）
3. 下载 Android SDK（选择离线版本）

## 三、集成 SDK 到项目

### 3.1 添加 SDK 文件

```bash
# 1. 创建 libs 目录
mkdir -p app/libs

# 2. 将下载的 Msc.aar 复制到 libs 目录
cp ~/Downloads/讯飞SDK/libs/Msc.aar app/libs/

# 3. 将离线资源文件复制到 assets 目录
mkdir -p app/src/main/assets/iflytek
cp ~/Downloads/讯飞SDK/res/* app/src/main/assets/iflytek/
```

### 3.2 修改 build.gradle.kts

取消 `app/build.gradle.kts` 中的注释：

```kotlin
dependencies {
    // ... 其他依赖
    
    // 讯飞语音 SDK（取消注释）
    implementation(files("libs/Msc.aar"))
}
```

### 3.3 配置 AppId

编辑 `app/src/main/java/com/example/voiceassistant/voice/IflytekRecognizer.kt`：

```kotlin
companion object {
    // 替换为你的 AppId
    const val APPID = "你的AppId"
}
```

### 3.4 启用真实 SDK 代码

在 `IflytekRecognizer.kt` 中：
1. 取消注释顶部的 import 语句
2. 取消注释 SDK 相关代码块
3. 删除底部的「模拟实现」代码块

## 四、离线资源配置

讯飞离线识别需要资源文件，确保以下文件存在：

```
app/src/main/assets/iflytek/
├── common.jet          # 通用语言模型
├── sms_16k.jet         # 短信场景模型（可选）
└── ...
```

首次运行时，需要将资源文件复制到应用私有目录：

```kotlin
// 在 Application.onCreate() 中调用
private fun copyAssetsToFiles() {
    val assetManager = assets
    val files = assetManager.list("iflytek") ?: return
    
    val targetDir = File(filesDir, "iflytek")
    if (!targetDir.exists()) targetDir.mkdirs()
    
    files.forEach { fileName ->
        val targetFile = File(targetDir, fileName)
        if (!targetFile.exists()) {
            assetManager.open("iflytek/$fileName").use { input ->
                targetFile.outputStream().use { output ->
                    input.copyTo(output)
                }
            }
        }
    }
}
```

## 五、测试验证

1. 连接 Android 真机（模拟器麦克风效果差）
2. 运行应用
3. 授予录音权限
4. 按住录音按钮说话
5. 检查是否正确识别

## 六、常见问题

### Q: 识别失败，错误码 10118
A: 没有检测到语音输入，检查麦克风权限和硬件

### Q: 识别失败，错误码 20001
A: AppId 无效，检查是否正确配置

### Q: 离线识别不工作
A: 检查离线资源文件是否正确复制到 filesDir

### Q: 识别结果不准确
A: 尝试调整 VAD 参数或使用在线识别模式

## 七、在线识别（备选方案）

如果离线识别效果不理想，可以切换到在线模式：

```kotlin
// 修改引擎类型
recognizer.setParameter(SpeechConstant.ENGINE_TYPE, SpeechConstant.TYPE_CLOUD)
```

注意：在线模式需要网络连接，但识别准确率更高。
