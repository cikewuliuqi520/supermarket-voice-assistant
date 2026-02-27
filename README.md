# 🛒 超市语音助手 (Supermarket Voice Assistant)

一款面向超市收银场景的 Android 语音交互应用，支持语音查价、商品管理、智能对话等功能。结合讯飞离线语音识别、智谱 GLM-4 大模型和本地 NLP 规则引擎，实现了离线可用、在线增强的混合智能架构。

<p align="center">
  <img src="screenshot.png" width="300" alt="应用截图" />
</p>

## ✨ 核心功能

| 功能 | 说明 | 示例语音指令 |
|------|------|-------------|
| 语音查价 | 说出商品名即可查询价格，支持模糊匹配和拼音搜索 | "农夫山泉多少钱" |
| 商品录入 | 语音录入新商品，支持多轮对话补全信息 | "录入 苹果 5元 500g 水果" |
| 价格修改 | 语音修改商品价格 | "农夫山泉改成4元" |
| 商品删除 | 语音删除商品 | "删除农夫山泉" |
| 价格比较 | 对比两个商品价格 | "可乐和雪碧哪个便宜" |
| 分类浏览 | 按分类查看商品 | "有什么饮料" |
| 总价计算 | 计算多件商品总价 | "可乐3瓶多少钱" |
| 预算筛选 | 按价格区间查询 | "10块钱以下的零食" |
| CSV 导入/导出 | 批量导入商品数据，自动备份 | 支持 CSV 文件 |

## 🏗️ 技术架构

```
┌─────────────────────────────────────────────┐
│                   UI Layer                   │
│         MainActivity + MessageAdapter        │
│              (ViewBinding + MVVM)            │
├─────────────────────────────────────────────┤
│               ViewModel Layer                │
│    MainViewModel (三种 AI 模式切换)           │
├──────────┬──────────────┬───────────────────┤
│ Agent 模式│   LLM 模式   │    规则引擎模式    │
│ (ReAct)  │ (GLM-4-Flash)│  (CommandParser)  │
├──────────┴──────────────┴───────────────────┤
│              Repository Layer                │
│     ProductRepository (拼音模糊搜索)          │
├─────────────────────────────────────────────┤
│               Data Layer                     │
│        Room Database + CSV Backup            │
├──────────┬──────────────────────────────────┤
│  语音识别  │          语音合成                 │
│ 讯飞离线SDK│      Android TTS                 │
│ + 系统ASR │                                  │
└──────────┴──────────────────────────────────┘
```

### 技术栈

- **语言**: Kotlin
- **架构**: MVVM + Repository Pattern
- **UI**: ViewBinding + RecyclerView
- **数据库**: Room (SQLite) + KSP
- **语音识别**: 讯飞 AIKit 离线 SDK + Android 系统 ASR (双引擎)
- **语音合成**: Android 系统 TTS
- **大模型**: 智谱 GLM-4-Flash (ReAct Agent 架构)
- **模糊搜索**: TinyPinyin 拼音转换
- **异步处理**: Kotlin Coroutines + StateFlow

## 🧠 AI 架构设计

应用支持三种 AI 处理模式，可在运行时切换：

### 1. ReAct Agent 模式 (默认)
基于 ReAct (Reasoning + Acting) 框架，支持多轮推理和工具调用：
- 思考 (Thought) → 行动 (Action) → 观察 (Observation) 循环
- 9 种内置工具：商品搜索、添加、改价、计算、记忆等
- 支持多轮对话补全商品信息
- 网络不可用时自动降级到本地处理

### 2. LLM 模式
直接调用大模型解析用户意图，返回结构化 JSON 响应。

### 3. 规则引擎模式 (离线)
纯本地关键词匹配，无需网络，覆盖 20+ 种交互场景：
- 价格查询、比较、区间筛选
- 商品录入、修改、删除
- 分类浏览、统计分析
- 总价计算、库存查询

## 📁 项目结构

```
app/src/main/java/com/example/voiceassistant/
├── VoiceAssistantApp.kt          # Application 入口，初始化全局依赖
├── data/
│   ├── Product.kt                # 商品实体 (Room Entity)
│   ├── ProductDao.kt             # 数据访问对象 (DAO)
│   ├── Memory.kt                 # 长期记忆实体 (Agent 记忆系统)
│   └── AppDatabase.kt            # Room 数据库配置
├── llm/
│   ├── AgentService.kt           # ReAct Agent 服务 (多轮推理+工具调用)
│   └── LLMService.kt             # 智谱 GLM-4 API 封装
├── nlp/
│   └── CommandParser.kt          # 本地规则引擎 (指令解析)
├── voice/
│   ├── SpeechManager.kt          # 语音管理器 (统一接口)
│   ├── IflytekRecognizer.kt      # 讯飞离线语音识别
│   └── SystemRecognizer.kt       # Android 系统语音识别
├── repository/
│   └── ProductRepository.kt      # 商品仓库 (业务逻辑+拼音搜索)
├── ui/
│   ├── MainActivity.kt           # 主界面
│   ├── MainViewModel.kt          # ViewModel (MVVM)
│   └── MessageAdapter.kt         # 对话消息适配器
└── utils/
    ├── CsvImporter.kt            # CSV 导入
    ├── CsvExporter.kt            # CSV 导出
    └── PresetDataLoader.kt       # 预置数据加载
```

## 🚀 快速开始

### 环境要求

- Android Studio Hedgehog 或更高版本
- JDK 17
- Android SDK 34 (compileSdk)
- Android 7.0+ (minSdk 24) 设备或模拟器

### 构建运行

```bash
# 克隆项目
git clone https://gitlab.com/your-username/supermarket-voice-assistant.git

# 用 Android Studio 打开项目根目录
# 连接 Android 设备或启动模拟器
# 点击 Run 按钮即可
```

### CSV 导入格式

支持通过 CSV 文件批量导入商品数据：

```csv
商品名称,价格,规格,分类
农夫山泉,2.5,550ml,饮料
康师傅方便面,5,袋装,零食
蒙牛纯牛奶,6.5,250ml,乳制品
```

## 📝 使用说明

### 语音交互示例

```
👤 "农夫山泉多少钱"
🤖 "农夫山泉 2.5元 550ml [饮料]"

👤 "可乐和雪碧哪个便宜"
🤖 "可乐更便宜，3元；雪碧 3.5元"

👤 "录入 苹果 5元 500g 水果"
🤖 "已录入：苹果 5元 500g 水果"

👤 "10块钱以下的零食"
🤖 "10元以下的零食商品：
    • 乐事薯片 8.5元
    • 奥利奥 9.9元"

👤 "可乐3瓶农夫山泉5瓶多少钱"
🤖 "可乐×3 = 9元
    农夫山泉×5 = 12.5元
    合计：21.5元"
```

## 🔧 配置说明

### 讯飞离线语音识别

项目已集成讯飞 AIKit SDK，首次使用需联网完成授权。如需使用自己的账号：

1. 注册 [讯飞开放平台](https://www.xfyun.cn/)
2. 创建应用，开通离线命令词识别能力
3. 修改 `IflytekRecognizer.kt` 中的 `APPID`、`API_KEY`、`API_SECRET`

### 智谱大模型

项目使用智谱 GLM-4-Flash 作为大模型后端。如需更换：

1. 注册 [智谱 AI 开放平台](https://open.bigmodel.cn/)
2. 获取 API Key
3. 修改 `AgentService.kt` 和 `LLMService.kt` 中的 `API_KEY`

> ⚠️ 提示：即使没有网络，应用也能通过本地规则引擎正常工作。

## 📄 License

MIT License
