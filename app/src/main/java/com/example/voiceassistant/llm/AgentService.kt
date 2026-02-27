package com.example.voiceassistant.llm

import android.util.Log
import com.example.voiceassistant.VoiceAssistantApp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.*

/**
 * ReAct Agent 服务
 * 支持多轮推理和工具调用
 */
object AgentService {
    
    private const val TAG = "AgentService"
    private const val API_URL = "https://open.bigmodel.cn/api/paas/v4/chat/completions"
    private const val API_KEY = "4dcec44d0fca40d2ba5426a1af7f58ef.Kxxw8a9Os8icPYaq"
    private const val MODEL = "glm-4-flash"
    
    // 对话历史（短期记忆）
    private val conversationHistory = mutableListOf<ChatMessage>()
    private const val MAX_HISTORY = 10
    
    // 可用工具定义
    private val tools = listOf(
        Tool("search_product", "搜索商品价格", listOf("product_name" to "商品名称")),
        Tool("add_product", "添加新商品", listOf("name" to "商品名", "price" to "价格")),
        Tool("update_price", "修改商品价格", listOf("name" to "商品名", "price" to "新价格")),
        Tool("get_time", "获取当前时间", emptyList()),
        Tool("calculate", "计算数学表达式", listOf("expression" to "数学表达式")),
        Tool("remember", "记住重要信息", listOf("content" to "要记住的内容")),
        Tool("recall", "回忆相关信息", listOf("keyword" to "关键词")),
        Tool("count_products", "统计商品数量", emptyList()),
        Tool("list_products", "列出商品", emptyList())
    )
    
    // 系统提示词
    private val SYSTEM_PROMPT = """
你是一个智能超市助手，具备推理和工具调用能力。

## 可用工具
${tools.joinToString("\n") { "- ${it.name}: ${it.description}" }}

## 商品录入规则
录入商品需要4个字段：商品名称、价格、规格、分类
- 如果用户只说了部分信息，你需要追问缺失的字段
- 例如用户说"录入苹果"，你应该追问价格、规格、分类
- 规格示例：500g、1kg、1瓶、1袋、250ml
- 分类示例：水果、蔬菜、饮料、零食、日用品、粮油、乳制品、冷冻

## 回复格式
返回JSON格式：
{
  "thought": "思考过程",
  "action": "tool_call/final_answer/ask_more",
  "tool": "工具名称",
  "tool_input": {"参数名": "参数值"},
  "answer": "回复内容",
  "missing_fields": ["缺失的字段列表"]
}

## 示例
用户: "录入苹果5块"
{"thought":"用户要录入苹果，价格5元，但缺少规格和分类","action":"ask_more","tool":null,"tool_input":null,"answer":"好的，苹果5元。请问规格是多少？（如：500g、1斤）","missing_fields":["spec","category"]}

用户: "500g"
{"thought":"用户补充了规格500g，还缺分类","action":"ask_more","tool":null,"tool_input":null,"answer":"好的，500g。请问分类是什么？（如：水果、蔬菜）","missing_fields":["category"]}

用户: "水果"
{"thought":"信息完整了，可以录入：苹果 5元 500g 水果","action":"tool_call","tool":"add_product","tool_input":{"name":"苹果","price":5,"spec":"500g","category":"水果"},"answer":null,"missing_fields":[]}

用户: "可乐多少钱"
{"thought":"用户查询可乐价格","action":"tool_call","tool":"search_product","tool_input":{"product_name":"可乐"},"answer":null,"missing_fields":[]}

用户: "农夫山泉改成4元"
{"thought":"用户要修改农夫山泉的价格为4元","action":"tool_call","tool":"update_price","tool_input":{"name":"农夫山泉","price":4},"answer":null,"missing_fields":[]}

用户: "你好"
{"thought":"用户打招呼","action":"final_answer","tool":null,"tool_input":null,"answer":"你好！我是超市助手，可以帮您查询商品价格、录入商品。","missing_fields":[]}
""".trimIndent()
    
    // 待补全的商品信息
    private var pendingProduct: MutableMap<String, Any?> = mutableMapOf()

    /**
     * 处理用户输入（ReAct循环）
     */
    suspend fun process(userInput: String): AgentResult {
        return withContext(Dispatchers.IO) {
            try {
                // 添加用户消息到历史
                addToHistory(ChatMessage("user", userInput))
                
                val inputLower = userInput.lowercase()
                
                // 以下操作直接使用本地处理（不依赖 LLM，更快更准确）
                val useLocalProcessing = 
                    // 修改价格
                    inputLower.contains("改成") || inputLower.contains("改为") ||
                    (inputLower.contains("修改") && Regex("\\d").containsMatchIn(userInput)) ||
                    // 查询价格
                    inputLower.contains("多少钱") || inputLower.contains("价格") ||
                    // 分类查询
                    inputLower.contains("有什么") || inputLower.contains("有哪些") ||
                    inputLower.contains("都有什么") ||
                    // 有没有
                    inputLower.contains("有没有") || inputLower.contains("卖不卖") ||
                    // 最便宜/最贵
                    inputLower.contains("最便宜") || inputLower.contains("最贵") ||
                    // 价格区间
                    inputLower.contains("以下") || inputLower.contains("以内") ||
                    // 比较
                    inputLower.contains("哪个便宜") || inputLower.contains("哪个贵") ||
                    // 计算
                    Regex("\\d+\\s*[瓶个袋包箱]").containsMatchIn(userInput) ||
                    // 删除
                    inputLower.contains("删除") || inputLower.contains("删掉") ||
                    // 统计
                    inputLower.contains("平均") || inputLower.contains("几个商品") ||
                    // 录入
                    inputLower.contains("录入") || inputLower.contains("添加") ||
                    // 帮助
                    inputLower.contains("帮助") || inputLower.contains("怎么用") ||
                    // 列出
                    inputLower.contains("列出") || inputLower.contains("所有商品")
                
                if (useLocalProcessing) {
                    Log.d(TAG, "使用本地处理: $userInput")
                    val result = handleFallback(userInput)
                    addToHistory(ChatMessage("assistant", result))
                    return@withContext AgentResult(result, "本地处理", null)
                }
                
                // 第一轮：让模型思考并决定行动
                val response = callLLM(userInput)
                val agentResponse = parseAgentResponse(response)
                
                when (agentResponse.action) {
                    "tool_call" -> {
                        // 执行工具
                        val toolResult = executeTool(agentResponse.tool, agentResponse.toolInput)
                        
                        // 清空待补全信息
                        pendingProduct.clear()
                        
                        // 第二轮：让模型根据工具结果生成最终回答
                        val finalResponse = callLLMWithToolResult(userInput, agentResponse, toolResult)
                        val finalAnswer = parseFinalAnswer(finalResponse)
                        
                        addToHistory(ChatMessage("assistant", finalAnswer))
                        AgentResult(finalAnswer, agentResponse.thought, agentResponse.tool)
                    }
                    "ask_more" -> {
                        // 需要补充信息
                        val answer = agentResponse.answer ?: "请补充更多信息"
                        addToHistory(ChatMessage("assistant", answer))
                        AgentResult(answer, agentResponse.thought, null)
                    }
                    "final_answer" -> {
                        val answer = agentResponse.answer ?: "有什么可以帮您的吗？"
                        
                        // 如果回答包含"没有找到"或"抱歉"，但用户在问价格，强制查数据库
                        if ((answer.contains("没有找到") || answer.contains("抱歉") || answer.contains("目前没有")) 
                            && (userInput.contains("多少钱") || userInput.contains("价格"))) {
                            val result = handleFallback(userInput)
                            addToHistory(ChatMessage("assistant", result))
                            AgentResult(result, "强制本地查询", null)
                        } else {
                            addToHistory(ChatMessage("assistant", answer))
                            AgentResult(answer, agentResponse.thought, null)
                        }
                    }
                    "fallback" -> {
                        // 解析失败，使用简单的关键词匹配
                        val result = handleFallback(userInput)
                        addToHistory(ChatMessage("assistant", result))
                        AgentResult(result, "使用本地解析", null)
                    }
                    else -> {
                        AgentResult("有什么可以帮您的吗？", null, null)
                    }
                }
            } catch (e: Exception) {
                Log.e(TAG, "Agent处理失败", e)
                // 网络错误时使用本地解析
                val result = handleFallback(userInput)
                AgentResult(result, "网络错误，使用本地解析", null)
            }
        }
    }
    
    /**
     * 本地备用处理 - 确保所有查询都能得到答案
     */
    private suspend fun handleFallback(userInput: String): String {
        val input = userInput.trim()
        val inputLower = input.lowercase()
        val repository = VoiceAssistantApp.instance.productRepository
        
        // 提取可能的商品名（去掉常见词汇）
        val productName = input
            .replace("多少钱", "")
            .replace("价格", "")
            .replace("查询", "")
            .replace("查一下", "")
            .replace("帮我查", "")
            .replace("请问", "")
            .replace("？", "")
            .replace("?", "")
            .replace("的", "")
            .replace("呢", "")
            .trim()
        
        // 专门处理修改价格的商品名提取
        fun extractProductNameForUpdate(): String {
            val patterns = listOf(
                Regex("(.+?)(?:改成|改为|调整为|更新为|修改为)"),
                Regex("(?:修改|调整|更新)(.+?)(?:为|到|成)")
            )
            for (pattern in patterns) {
                val match = pattern.find(input)
                if (match != null) {
                    return match.groupValues[1].trim()
                }
            }
            return input
                .replace(Regex("\\d+\\.?\\d*\\s*元?"), "")
                .replace("改成", "").replace("改为", "")
                .replace("修改", "").replace("调整", "").replace("更新", "")
                .trim()
        }
        
        // 提取价格数字
        fun extractPrice(): Double? {
            val pricePattern = Regex("(\\d+\\.?\\d*)\\s*元?")
            return pricePattern.find(input)?.groupValues?.get(1)?.toDoubleOrNull()
        }
        
        // 提取分类名
        fun extractCategory(): String? {
            val categories = listOf("饮料", "零食", "乳制品", "冷冻", "日用品", "粮油", "调味品", "食品", "母婴", "水果", "蔬菜")
            return categories.find { inputLower.contains(it) }
        }
        
        return when {
            // ========== 1. 修改价格 ==========
            inputLower.contains("改成") || inputLower.contains("改为") || 
            (inputLower.contains("修改") && Regex("\\d").containsMatchIn(input)) || 
            (inputLower.contains("调整") && Regex("\\d").containsMatchIn(input)) -> {
                val name = extractProductNameForUpdate()
                val newPrice = extractPrice()
                
                Log.d(TAG, "修改价格: name=$name, price=$newPrice")
                
                if (newPrice != null && name.isNotBlank()) {
                    val success = repository.updatePriceByName(name, newPrice)
                    if (success) "已将「$name」价格修改为 ${newPrice}元"
                    else "没有找到「$name」，无法修改"
                } else {
                    "请说：商品名 改成 价格\n例如：农夫山泉改成4元"
                }
            }
            
            // ========== 2. 价格比较 ==========
            inputLower.contains("哪个便宜") || inputLower.contains("哪个贵") ||
            inputLower.contains("和") && (inputLower.contains("比") || inputLower.contains("便宜") || inputLower.contains("贵")) -> {
                // 提取两个商品名：可乐和雪碧哪个便宜
                val pattern = Regex("(.+?)和(.+?)(?:哪个|谁|比)")
                val match = pattern.find(input)
                if (match != null) {
                    val name1 = match.groupValues[1].trim()
                    val name2 = match.groupValues[2].trim()
                    val (p1, p2) = repository.compareProducts(name1, name2)
                    when {
                        p1 == null && p2 == null -> "没有找到「$name1」和「$name2」"
                        p1 == null -> "没有找到「$name1」，${p2!!.name} ${p2.formatPrice()}"
                        p2 == null -> "没有找到「$name2」，${p1.name} ${p1.formatPrice()}"
                        p1.price < p2.price -> "${p1.name}更便宜，${p1.formatPrice()}；${p2.name} ${p2.formatPrice()}"
                        p1.price > p2.price -> "${p2.name}更便宜，${p2.formatPrice()}；${p1.name} ${p1.formatPrice()}"
                        else -> "价格一样，都是${p1.formatPrice()}"
                    }
                } else {
                    "请说：商品A和商品B哪个便宜\n例如：可乐和雪碧哪个便宜"
                }
            }
            
            // ========== 3. 最便宜/最贵 ==========
            inputLower.contains("最便宜") || inputLower.contains("最cheap") -> {
                val category = extractCategory()
                val products = if (category != null) {
                    repository.getCheapestByCategory(category, 5)
                } else {
                    repository.getCheapestProducts(5)
                }
                if (products.isEmpty()) {
                    if (category != null) "没有${category}类商品" else "没有商品"
                } else {
                    val prefix = if (category != null) "${category}类最便宜的：\n" else "最便宜的商品：\n"
                    prefix + products.joinToString("\n") { "• ${it.name} ${it.formatPrice()}" }
                }
            }
            
            inputLower.contains("最贵") -> {
                val products = repository.getMostExpensiveProducts(5)
                if (products.isEmpty()) "没有商品"
                else "最贵的商品：\n" + products.joinToString("\n") { "• ${it.name} ${it.formatPrice()}" }
            }
            
            // ========== 4. 价格区间查询 ==========
            inputLower.contains("以下") || inputLower.contains("以内") || inputLower.contains("块钱") && inputLower.contains("有") -> {
                val maxPrice = extractPrice()
                val category = extractCategory()
                if (maxPrice != null) {
                    val products = repository.getProductsByMaxPrice(maxPrice)
                    val filtered = if (category != null) products.filter { it.category == category } else products
                    if (filtered.isEmpty()) {
                        "${maxPrice}元以下没有${category ?: ""}商品"
                    } else {
                        val prefix = "${maxPrice}元以下的${category ?: ""}商品：\n"
                        prefix + filtered.take(10).joinToString("\n") { "• ${it.name} ${it.formatPrice()}" }
                    }
                } else {
                    "请说价格，例如：10块钱以下的零食"
                }
            }
            
            // ========== 5. 分类查询 ==========
            inputLower.contains("有什么") || inputLower.contains("有哪些") || 
            inputLower.contains("都有什么") || (inputLower.contains("类") && inputLower.contains("商品")) -> {
                val category = extractCategory()
                if (category != null) {
                    val products = repository.getProductsByCategory(category)
                    if (products.isEmpty()) {
                        "没有${category}类商品"
                    } else {
                        "${category}类共${products.size}个：\n" + 
                        products.take(10).joinToString("\n") { "• ${it.name} ${it.formatPrice()}" } +
                        if (products.size > 10) "\n...等${products.size}个" else ""
                    }
                } else {
                    // 没有指定分类，列出所有分类或商品
                    val categories = repository.getAllCategories()
                    val totalCount = repository.getProductCount()
                    if (totalCount == 0) {
                        "目前没有商品，说「录入 商品名 价格」添加"
                    } else if (categories.isNotEmpty()) {
                        "共${totalCount}个商品，分类：${categories.joinToString("、")}\n说「有什么饮料」查看具体分类"
                    } else {
                        // 没有分类信息，直接列出商品
                        val products = repository.getAllProductsList()
                        "共${products.size}个商品：\n" + 
                        products.take(10).joinToString("\n") { "• ${it.name} ${it.formatPrice()}" } +
                        if (products.size > 10) "\n...等${products.size}个" else ""
                    }
                }
            }
            
            // ========== 6. 计算总价 ==========
            inputLower.contains("一共") || inputLower.contains("总共") || inputLower.contains("合计") ||
            (Regex("\\d+\\s*[瓶个袋包箱]").containsMatchIn(input) && inputLower.contains("多少")) -> {
                // 解析多种格式：
                // - 可乐3瓶、农夫山泉5瓶
                // - 3瓶可乐、5个苹果
                // - 买5瓶农夫山泉
                val patterns = listOf(
                    Regex("([\\u4e00-\\u9fa5]+?)(\\d+)\\s*[瓶个袋包箱盒]"),  // 可乐3瓶
                    Regex("(\\d+)\\s*[瓶个袋包箱盒]\\s*([\\u4e00-\\u9fa5]+)"),  // 3瓶可乐
                    Regex("买?(\\d+)\\s*[瓶个袋包箱盒]?\\s*([\\u4e00-\\u9fa5]+)")  // 买5瓶农夫山泉
                )
                
                val items = mutableListOf<Pair<String, Int>>()  // 商品名, 数量
                
                // 尝试第一种格式：可乐3瓶
                val pattern1 = Regex("([\\u4e00-\\u9fa5]+?)(\\d+)\\s*[瓶个袋包箱盒]")
                pattern1.findAll(input).forEach { match ->
                    val name = match.groupValues[1]
                    val qty = match.groupValues[2].toIntOrNull() ?: 1
                    items.add(Pair(name, qty))
                }
                
                // 如果第一种没匹配到，尝试第二种：3瓶可乐
                if (items.isEmpty()) {
                    val pattern2 = Regex("(\\d+)\\s*[瓶个袋包箱盒]\\s*([\\u4e00-\\u9fa5]+)")
                    pattern2.findAll(input).forEach { match ->
                        val qty = match.groupValues[1].toIntOrNull() ?: 1
                        val name = match.groupValues[2]
                        items.add(Pair(name, qty))
                    }
                }
                
                if (items.isNotEmpty()) {
                    var total = 0.0
                    val details = mutableListOf<String>()
                    var allFound = true
                    
                    for ((name, quantity) in items) {
                        val products = repository.searchProducts(name)
                        if (products.isNotEmpty()) {
                            val p = products.first()
                            val subtotal = p.price * quantity
                            total += subtotal
                            details.add("${p.name}×$quantity = ${subtotal}元")
                        } else {
                            details.add("$name - 未找到")
                            allFound = false
                        }
                    }
                    
                    details.joinToString("\n") + "\n" +
                    if (allFound) "合计：${String.format("%.1f", total)}元" else "部分商品未找到"
                } else {
                    "请说：商品数量，例如：可乐3瓶多少钱"
                }
            }
            
            // ========== 7. 有没有/卖不卖 ==========
            inputLower.contains("有没有") || inputLower.contains("卖不卖") || 
            inputLower.contains("有吗") || inputLower.contains("卖吗") -> {
                val name = input
                    .replace("有没有", "").replace("卖不卖", "")
                    .replace("有吗", "").replace("卖吗", "")
                    .replace("？", "").replace("?", "").trim()
                if (name.isNotBlank()) {
                    val products = repository.searchProducts(name)
                    if (products.isEmpty()) {
                        "没有「$name」，要录入吗？"
                    } else if (products.size == 1) {
                        "有的，${products[0].name} ${products[0].formatPrice()}"
                    } else {
                        "有${products.size}个相关商品：\n" + 
                        products.take(5).joinToString("\n") { "• ${it.name} ${it.formatPrice()}" }
                    }
                } else {
                    "请说商品名，例如：有没有牛奶"
                }
            }
            
            // ========== 8. 规格查询 ==========
            inputLower.contains("多大") || inputLower.contains("多重") || 
            inputLower.contains("规格") || inputLower.contains("几种") -> {
                val name = productName.replace("规格", "").replace("多大", "")
                    .replace("多重", "").replace("几种", "").trim()
                if (name.isNotBlank()) {
                    val products = repository.searchProducts(name)
                    if (products.isEmpty()) {
                        "没有找到「$name」"
                    } else if (products.size == 1) {
                        val p = products[0]
                        if (p.spec.isNotBlank()) "${p.name}：${p.spec}，${p.formatPrice()}"
                        else "${p.name} ${p.formatPrice()}，规格未录入"
                    } else {
                        "找到${products.size}种：\n" + 
                        products.joinToString("\n") { "• ${it.name} ${if (it.spec.isNotBlank()) it.spec else "规格未录入"} ${it.formatPrice()}" }
                    }
                } else {
                    "请说商品名，例如：农夫山泉多大瓶"
                }
            }
            
            // ========== 9. 删除商品 ==========
            inputLower.contains("删除") || inputLower.contains("删掉") || inputLower.contains("移除") -> {
                val name = input
                    .replace("删除", "").replace("删掉", "").replace("移除", "")
                    .replace("商品", "").trim()
                
                // 检查是否是删除分类
                val category = extractCategory()
                if (category != null && (inputLower.contains("所有") || inputLower.contains("全部"))) {
                    val count = repository.deleteByCategory(category)
                    if (count > 0) "已删除${category}类全部${count}个商品"
                    else "没有${category}类商品"
                } else if (name.isNotBlank()) {
                    val success = repository.deleteByNameFuzzy(name)
                    if (success) "已删除「$name」"
                    else "没有找到「$name」"
                } else {
                    "请说要删除的商品名，例如：删除农夫山泉"
                }
            }
            
            // ========== 10. 清空 ==========
            inputLower.contains("清空") && inputLower.contains("所有") -> {
                "⚠️ 清空所有商品是危险操作\n请说「确认清空所有商品」来执行"
            }
            
            inputLower.contains("确认清空所有商品") -> {
                repository.clearAll()
                "已清空所有商品"
            }
            
            // ========== 11. 统计分析 ==========
            inputLower.contains("平均") && inputLower.contains("价格") -> {
                val category = extractCategory()
                if (category != null) {
                    val avg = repository.getAveragePriceByCategory(category)
                    val count = repository.getCountByCategory(category)
                    "${category}类共${count}个商品，平均价格 ${String.format("%.1f", avg)}元"
                } else {
                    val avg = repository.getAveragePrice()
                    val count = repository.getProductCount()
                    "共${count}个商品，平均价格 ${String.format("%.1f", avg)}元"
                }
            }
            
            inputLower.contains("几个") && extractCategory() != null -> {
                val category = extractCategory()!!
                val count = repository.getCountByCategory(category)
                "${category}类共有 $count 个商品"
            }
            
            // ========== 12. 推荐 ==========
            inputLower.contains("推荐") || inputLower.contains("划算") || inputLower.contains("热销") -> {
                val products = repository.getCheapestProducts(5)
                if (products.isEmpty()) "没有商品"
                else "推荐实惠商品：\n" + products.joinToString("\n") { "• ${it.name} ${it.formatPrice()}" }
            }
            
            // ========== 13. 帮助 ==========
            inputLower.contains("帮助") || inputLower.contains("怎么用") || 
            inputLower.contains("能做什么") || inputLower.contains("功能") -> {
                """我是超市助手，可以帮您：
• 查价格：可乐多少钱
• 比价格：可乐和雪碧哪个便宜
• 找便宜：最便宜的饮料
• 按预算：10块钱以下的零食
• 看分类：有什么饮料
• 算总价：可乐3瓶多少钱
• 查库存：有没有牛奶
• 改价格：农夫山泉改成4元
• 录商品：录入 苹果 5元 500g 水果
• 删商品：删除农夫山泉
• 看统计：平均价格多少"""
            }
            
            // ========== 14. 查询价格 ==========
            inputLower.contains("多少钱") || inputLower.contains("价格") || 
            inputLower.contains("查询") || inputLower.contains("查一下") -> {
                if (productName.isNotBlank()) {
                    searchAndReply(productName)
                } else {
                    "请告诉我您要查询什么商品的价格"
                }
            }
            
            // ========== 15. 录入商品 ==========
            inputLower.contains("录入") || inputLower.contains("添加") || inputLower.contains("存入") -> {
                // 尝试解析：录入 苹果 5元 500g 水果
                val parts = input.replace("录入", "").replace("添加", "").replace("存入", "")
                    .trim().split(Regex("\\s+"))
                if (parts.size >= 2) {
                    val name = parts[0]
                    val price = parts.getOrNull(1)?.replace("元", "")?.toDoubleOrNull()
                    val spec = parts.getOrNull(2) ?: ""
                    val category = parts.getOrNull(3) ?: ""
                    
                    if (price != null) {
                        val product = repository.addProduct(name, price, spec, category)
                        "已录入：${product.name} ${product.formatPrice()} $spec $category"
                    } else {
                        "请按格式说：录入 商品名 价格 规格 分类\n例如：录入 苹果 5元 500g 水果"
                    }
                } else {
                    "请按格式说：录入 商品名 价格 规格 分类\n例如：录入 苹果 5元 500g 水果"
                }
            }
            
            // ========== 16. 统计商品数量 ==========
            inputLower.contains("多少") && inputLower.contains("商品") || 
            inputLower.contains("几个商品") || inputLower.contains("商品数量") -> {
                val count = repository.getProductCount()
                "当前共有 $count 个商品"
            }
            
            // ========== 17. 列出所有商品 ==========
            inputLower.contains("列出") || inputLower.contains("所有商品") -> {
                val products = repository.getAllProductsList()
                if (products.isEmpty()) {
                    "目前没有商品"
                } else {
                    val list = products.take(10).joinToString("、") { "${it.name}${it.formatPrice()}" }
                    if (products.size > 10) "商品：$list ...等共${products.size}个" else "商品：$list"
                }
            }
            
            // ========== 18. 时间 ==========
            inputLower.contains("几点") || inputLower.contains("时间") -> {
                val sdf = java.text.SimpleDateFormat("HH:mm", java.util.Locale.CHINESE)
                "现在是 ${sdf.format(java.util.Date())}"
            }
            
            // ========== 19. 问候 ==========
            inputLower.contains("你好") || inputLower.contains("在吗") || inputLower.contains("嗨") -> {
                "你好！我是超市助手，说「帮助」查看我能做什么"
            }
            
            // ========== 20. 默认：尝试当作商品名查询 ==========
            productName.length >= 1 -> {
                searchAndReply(productName)
            }
            
            else -> {
                "我是超市助手，说「帮助」查看功能列表"
            }
        }
    }
    
    /**
     * 搜索商品并返回结果
     */
    private suspend fun searchAndReply(productName: String): String {
        val repository = VoiceAssistantApp.instance.productRepository
        val products = repository.searchProducts(productName)
        
        return when {
            products.isEmpty() -> {
                "没有找到「$productName」，要录入吗？\n说：录入 $productName 价格 规格 分类"
            }
            products.size == 1 -> {
                val p = products[0]
                "${p.name} ${p.formatPrice()}" + 
                    (if (p.spec.isNotBlank()) " ${p.spec}" else "") +
                    (if (p.category.isNotBlank()) " [${p.category}]" else "")
            }
            else -> {
                products.take(5).joinToString("\n") { p ->
                    "${p.name} ${p.formatPrice()}" +
                        (if (p.spec.isNotBlank()) " ${p.spec}" else "")
                }
            }
        }
    }
    
    /**
     * 执行工具
     */
    private suspend fun executeTool(toolName: String?, input: Map<String, Any>?): String {
        val repository = VoiceAssistantApp.instance.productRepository
        val memoryDao = VoiceAssistantApp.instance.database.memoryDao()
        
        return when (toolName) {
            "search_product" -> {
                val name = input?.get("product_name")?.toString() ?: ""
                val products = repository.searchProducts(name)
                if (products.isEmpty()) {
                    "没有找到「$name」相关的商品"
                } else {
                    products.joinToString("；") { "${it.name} ${it.formatPrice()}" }
                }
            }
            "add_product" -> {
                val name = input?.get("name")?.toString() ?: ""
                val price = input?.get("price")?.toString()?.toDoubleOrNull() ?: 0.0
                val spec = input?.get("spec")?.toString() ?: ""
                val category = input?.get("category")?.toString() ?: ""
                
                if (name.isNotBlank() && price > 0) {
                    val product = repository.addProduct(name, price, spec, category)
                    "已添加：${product.name} ${product.formatPrice()} $spec $category"
                } else {
                    "添加失败，请提供商品名和价格"
                }
            }
            "update_price" -> {
                val name = input?.get("name")?.toString() ?: ""
                val price = input?.get("price")?.toString()?.toDoubleOrNull() ?: 0.0
                
                if (name.isNotBlank() && price > 0) {
                    val success = repository.updatePriceByName(name, price)
                    if (success) {
                        "已将「$name」价格修改为 ${price}元"
                    } else {
                        // 如果商品不存在，尝试添加
                        val product = repository.addProduct(name, price, "", "")
                        "商品不存在，已新增：${product.name} ${product.formatPrice()}"
                    }
                } else {
                    "修改失败，请提供商品名和新价格"
                }
            }
            "get_time" -> {
                val sdf = SimpleDateFormat("yyyy年MM月dd日 HH:mm:ss EEEE", Locale.CHINESE)
                sdf.format(Date())
            }
            "calculate" -> {
                val expr = input?.get("expression")?.toString() ?: ""
                try {
                    val result = evaluateExpression(expr)
                    "$expr = $result"
                } catch (e: Exception) {
                    "计算失败：${e.message}"
                }
            }
            "remember" -> {
                val content = input?.get("content")?.toString() ?: ""
                if (content.isNotBlank()) {
                    val memory = com.example.voiceassistant.data.Memory(
                        content = content,
                        keywords = extractKeywords(content)
                    )
                    memoryDao.insert(memory)
                    "好的，我记住了"
                } else {
                    "请告诉我要记住什么"
                }
            }
            "recall" -> {
                val keyword = input?.get("keyword")?.toString() ?: ""
                val memories = if (keyword.isBlank()) {
                    memoryDao.getRecent(5)
                } else {
                    memoryDao.search(keyword, 5)
                }
                if (memories.isEmpty()) {
                    "没有找到相关记忆"
                } else {
                    memories.joinToString("；") { it.content }
                }
            }
            "count_products" -> {
                val count = repository.getProductCount()
                "当前共有 $count 个商品"
            }
            "list_products" -> {
                val products = repository.searchProducts("")
                if (products.isEmpty()) {
                    "目前没有商品"
                } else {
                    products.take(10).joinToString("、") { "${it.name}${it.formatPrice()}" }
                }
            }
            else -> "未知工具"
        }
    }
    
    /**
     * 简单数学表达式计算
     */
    private fun evaluateExpression(expr: String): Double {
        // 简单实现：只支持基本四则运算
        val cleanExpr = expr.replace(" ", "")
            .replace("×", "*")
            .replace("÷", "/")
            .replace("x", "*")
        
        return object : Any() {
            var pos = -1
            var ch = 0
            
            fun nextChar() {
                ch = if (++pos < cleanExpr.length) cleanExpr[pos].code else -1
            }
            
            fun eat(charToEat: Int): Boolean {
                while (ch == ' '.code) nextChar()
                if (ch == charToEat) {
                    nextChar()
                    return true
                }
                return false
            }
            
            fun parse(): Double {
                nextChar()
                val x = parseExpression()
                if (pos < cleanExpr.length) throw RuntimeException("Unexpected: ${ch.toChar()}")
                return x
            }
            
            fun parseExpression(): Double {
                var x = parseTerm()
                while (true) {
                    when {
                        eat('+'.code) -> x += parseTerm()
                        eat('-'.code) -> x -= parseTerm()
                        else -> return x
                    }
                }
            }
            
            fun parseTerm(): Double {
                var x = parseFactor()
                while (true) {
                    when {
                        eat('*'.code) -> x *= parseFactor()
                        eat('/'.code) -> x /= parseFactor()
                        else -> return x
                    }
                }
            }
            
            fun parseFactor(): Double {
                if (eat('+'.code)) return parseFactor()
                if (eat('-'.code)) return -parseFactor()
                
                var x: Double
                val startPos = pos
                if (eat('('.code)) {
                    x = parseExpression()
                    eat(')'.code)
                } else if (ch >= '0'.code && ch <= '9'.code || ch == '.'.code) {
                    while (ch >= '0'.code && ch <= '9'.code || ch == '.'.code) nextChar()
                    x = cleanExpr.substring(startPos, pos).toDouble()
                } else {
                    throw RuntimeException("Unexpected: ${ch.toChar()}")
                }
                return x
            }
        }.parse()
    }
    
    /**
     * 提取关键词
     */
    private fun extractKeywords(content: String): String {
        // 简单实现：提取数字和中文词
        val keywords = mutableListOf<String>()
        val numberPattern = Regex("\\d+")
        keywords.addAll(numberPattern.findAll(content).map { it.value })
        return keywords.take(5).joinToString(",")
    }
    
    /**
     * 调用 LLM
     */
    private fun callLLM(userInput: String): String {
        val url = URL(API_URL)
        val conn = url.openConnection() as HttpURLConnection
        
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $API_KEY")
            conn.doOutput = true
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", SYSTEM_PROMPT))
                // 添加历史对话
                conversationHistory.takeLast(MAX_HISTORY).forEach { msg ->
                    put(JSONObject().put("role", msg.role).put("content", msg.content))
                }
            }
            
            val requestBody = JSONObject().apply {
                put("model", MODEL)
                put("messages", messages)
                put("temperature", 0.3)
                put("max_tokens", 800)
            }
            
            conn.outputStream.use { it.write(requestBody.toString().toByteArray()) }
            
            return if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().readText()
            } else {
                throw Exception("API错误: ${conn.responseCode}")
            }
        } finally {
            conn.disconnect()
        }
    }
    
    /**
     * 带工具结果调用 LLM
     */
    private fun callLLMWithToolResult(userInput: String, agentResponse: AgentResponse, toolResult: String): String {
        val url = URL(API_URL)
        val conn = url.openConnection() as HttpURLConnection
        
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $API_KEY")
            conn.doOutput = true
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            
            val messages = JSONArray().apply {
                put(JSONObject().put("role", "system").put("content", 
                    "根据工具执行结果，生成友好的回复给用户。只返回回复内容，不要JSON格式。"))
                put(JSONObject().put("role", "user").put("content", 
                    "用户问题：$userInput\n工具：${agentResponse.tool}\n执行结果：$toolResult\n请生成回复："))
            }
            
            val requestBody = JSONObject().apply {
                put("model", MODEL)
                put("messages", messages)
                put("temperature", 0.5)
                put("max_tokens", 300)
            }
            
            conn.outputStream.use { it.write(requestBody.toString().toByteArray()) }
            
            return if (conn.responseCode == 200) {
                conn.inputStream.bufferedReader().readText()
            } else {
                toolResult // 失败时直接返回工具结果
            }
        } finally {
            conn.disconnect()
        }
    }
    
    /**
     * 解析 Agent 响应
     */
    private fun parseAgentResponse(response: String): AgentResponse {
        try {
            val json = JSONObject(response)
            val content = json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            
            Log.d(TAG, "LLM返回: $content")
            
            // 尝试解析JSON
            val cleanContent = content.trim()
                .removePrefix("```json")
                .removePrefix("```")
                .removeSuffix("```")
                .trim()
            
            // 尝试找到JSON部分
            val jsonStart = cleanContent.indexOf("{")
            val jsonEnd = cleanContent.lastIndexOf("}") + 1
            
            if (jsonStart >= 0 && jsonEnd > jsonStart) {
                val jsonStr = cleanContent.substring(jsonStart, jsonEnd)
                val resultJson = JSONObject(jsonStr)
                
                val toolInput = mutableMapOf<String, Any>()
                resultJson.optJSONObject("tool_input")?.let { input ->
                    input.keys().forEach { key ->
                        toolInput[key] = input.get(key)
                    }
                }
                
                val action = resultJson.optString("action", "final_answer")
                
                // 如果是 tool_call 但没有 tool，改为 fallback
                if (action == "tool_call" && resultJson.optString("tool", "").isBlank()) {
                    return AgentResponse(action = "fallback", answer = null)
                }
                
                return AgentResponse(
                    thought = resultJson.optString("thought", null),
                    action = action,
                    tool = if (resultJson.has("tool") && !resultJson.isNull("tool")) 
                        resultJson.getString("tool") else null,
                    toolInput = toolInput,
                    answer = if (resultJson.has("answer") && !resultJson.isNull("answer")) 
                        resultJson.getString("answer") else null
                )
            }
            
            // 如果没有找到JSON，把整个内容当作回答
            if (cleanContent.isNotBlank()) {
                return AgentResponse(action = "final_answer", answer = cleanContent)
            }
            
            return AgentResponse(action = "fallback", answer = null)
        } catch (e: Exception) {
            Log.e(TAG, "解析失败: ${e.message}", e)
            // 解析失败时使用 fallback
            return AgentResponse(action = "fallback", answer = null)
        }
    }
    
    /**
     * 解析最终回答
     */
    private fun parseFinalAnswer(response: String): String {
        return try {
            val json = JSONObject(response)
            json.getJSONArray("choices")
                .getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
                .trim()
        } catch (e: Exception) {
            "处理完成"
        }
    }
    
    /**
     * 添加到对话历史
     */
    private fun addToHistory(message: ChatMessage) {
        conversationHistory.add(message)
        if (conversationHistory.size > MAX_HISTORY * 2) {
            conversationHistory.removeAt(0)
        }
    }
    
    /**
     * 清空对话历史
     */
    fun clearHistory() {
        conversationHistory.clear()
    }
}

// 数据类
data class ChatMessage(val role: String, val content: String)
data class Tool(val name: String, val description: String, val params: List<Pair<String, String>>)
data class AgentResponse(
    val thought: String? = null,
    val action: String,
    val tool: String? = null,
    val toolInput: Map<String, Any>? = null,
    val answer: String? = null
)
data class AgentResult(
    val answer: String,
    val thought: String?,
    val toolUsed: String?
)
