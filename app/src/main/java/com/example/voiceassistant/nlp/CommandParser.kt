package com.example.voiceassistant.nlp

/**
 * 指令解析器
 * 使用规则引擎解析用户语音指令
 */
class CommandParser {
    
    companion object {
        // 修改密码（可配置）
        const val MODIFY_PASSWORD = "147258"
        
        // 查询关键词
        private val QUERY_KEYWORDS = listOf("多少钱", "价格", "查", "查询", "什么价", "几块", "几元", "多少")
        
        // 录入关键词
        private val ADD_KEYWORDS = listOf("录入", "添加", "新增", "加一个", "记录", "存入", "入库")
        
        // 修改关键词
        private val MODIFY_KEYWORDS = listOf("改价", "修改", "改成", "调价", "更新价格")
        
        // 删除关键词
        private val DELETE_KEYWORDS = listOf("删除", "删掉", "移除")
    }
    
    /**
     * 解析用户输入，返回指令结果
     */
    fun parse(input: String): CommandResult {
        val text = input.trim()
        
        // 1. 检查是否是修改指令（需要密码验证）
        if (isModifyCommand(text)) {
            return parseModifyCommand(text)
        }
        
        // 2. 检查是否是录入指令
        if (isAddCommand(text)) {
            return parseAddCommand(text)
        }
        
        // 3. 检查是否是删除指令
        if (isDeleteCommand(text)) {
            return parseDeleteCommand(text)
        }
        
        // 4. 默认当作查询指令
        return parseQueryCommand(text)
    }
    
    /**
     * 判断是否是修改指令
     */
    private fun isModifyCommand(text: String): Boolean {
        return MODIFY_KEYWORDS.any { text.contains(it) }
    }
    
    /**
     * 判断是否是录入指令
     */
    private fun isAddCommand(text: String): Boolean {
        return ADD_KEYWORDS.any { text.contains(it) }
    }
    
    /**
     * 判断是否是删除指令
     */
    private fun isDeleteCommand(text: String): Boolean {
        return DELETE_KEYWORDS.any { text.contains(it) }
    }
    
    /**
     * 解析修改指令
     * 格式示例："改价 密码 147258 农夫山泉 3块5"
     */
    private fun parseModifyCommand(text: String): CommandResult {
        // 检查密码
        if (!text.contains(MODIFY_PASSWORD)) {
            return CommandResult.Error("修改价格需要密码验证，请说：改价 密码 $MODIFY_PASSWORD 商品名 新价格")
        }
        
        // 移除关键词和密码，提取商品名和价格
        var cleanText = text
        MODIFY_KEYWORDS.forEach { cleanText = cleanText.replace(it, "") }
        cleanText = cleanText.replace("密码", "").replace(MODIFY_PASSWORD, "").trim()
        
        // 提取价格
        val priceInfo = extractPrice(cleanText)
        if (priceInfo == null) {
            return CommandResult.Error("没有识别到价格，请说清楚新价格是多少")
        }
        
        // 提取商品名
        val productName = cleanText.replace(priceInfo.originalText, "").trim()
        if (productName.isEmpty()) {
            return CommandResult.Error("没有识别到商品名称")
        }
        
        return CommandResult.Modify(productName, priceInfo.price)
    }
    
    /**
     * 解析录入指令
     * 格式示例："录入 农夫山泉 550毫升 3块5 饮料"
     * 或："存入商品，巧克力5元"
     */
    private fun parseAddCommand(text: String): CommandResult {
        var cleanText = text
        ADD_KEYWORDS.forEach { cleanText = cleanText.replace(it, "") }
        // 移除常见标点和"商品"字样
        cleanText = cleanText.replace("商品", "")
            .replace("，", " ")
            .replace(",", " ")
            .replace("。", "")
            .replace(".", " ")
            .trim()
        
        // 提取价格
        val priceInfo = extractPrice(cleanText)
        if (priceInfo == null) {
            return CommandResult.Error("没有识别到价格，请说清楚价格是多少，例如：录入 巧克力 5元")
        }
        
        // 移除价格部分
        cleanText = cleanText.replace(priceInfo.originalText, "").trim()
        
        // 提取规格（数字+单位的组合）
        val spec = extractSpec(cleanText)
        if (spec != null) {
            cleanText = cleanText.replace(spec, "").trim()
        }
        
        // 提取分类（常见分类关键词）
        val category = extractCategory(cleanText)
        if (category != null) {
            cleanText = cleanText.replace(category, "").trim()
        }
        
        // 剩余部分作为商品名（去除多余空格）
        val productName = cleanText.split("\\s+".toRegex()).filter { it.isNotBlank() }.joinToString("")
        if (productName.isEmpty()) {
            return CommandResult.Error("没有识别到商品名称，请说：录入 商品名 价格")
        }
        
        return CommandResult.Add(
            name = productName,
            price = priceInfo.price,
            spec = spec ?: "",
            category = category ?: ""
        )
    }
    
    /**
     * 解析删除指令
     */
    private fun parseDeleteCommand(text: String): CommandResult {
        var cleanText = text
        DELETE_KEYWORDS.forEach { cleanText = cleanText.replace(it, "") }
        val productName = cleanText.trim()
        
        if (productName.isEmpty()) {
            return CommandResult.Error("请说要删除的商品名称")
        }
        
        return CommandResult.Delete(productName)
    }
    
    /**
     * 解析查询指令
     */
    private fun parseQueryCommand(text: String): CommandResult {
        var cleanText = text
        QUERY_KEYWORDS.forEach { cleanText = cleanText.replace(it, "") }
        val productName = cleanText.trim()
        
        if (productName.isEmpty()) {
            return CommandResult.Error("请说要查询的商品名称")
        }
        
        return CommandResult.Query(productName)
    }
    
    /**
     * 提取价格
     * 支持格式：3块5、3.5元、三块五、3元5角
     */
    private fun extractPrice(text: String): PriceInfo? {
        // 匹配 "X块Y" 或 "X元Y角" 格式
        val pattern1 = Regex("(\\d+)[块元](\\d)?[毛角]?")
        pattern1.find(text)?.let { match ->
            val yuan = match.groupValues[1].toDoubleOrNull() ?: return@let
            val jiao = match.groupValues.getOrNull(2)?.toDoubleOrNull() ?: 0.0
            return PriceInfo(yuan + jiao / 10, match.value)
        }
        
        // 匹配 "X.Y元" 格式
        val pattern2 = Regex("(\\d+\\.\\d+)[元块]?")
        pattern2.find(text)?.let { match ->
            val price = match.groupValues[1].toDoubleOrNull() ?: return@let
            return PriceInfo(price, match.value)
        }
        
        // 匹配纯数字（假设是元）
        val pattern3 = Regex("(\\d+)[元块]")
        pattern3.find(text)?.let { match ->
            val price = match.groupValues[1].toDoubleOrNull() ?: return@let
            return PriceInfo(price, match.value)
        }
        
        return null
    }
    
    /**
     * 提取规格
     */
    private fun extractSpec(text: String): String? {
        // 匹配常见规格格式
        val patterns = listOf(
            Regex("\\d+[毫升mlML升L]"),
            Regex("\\d+[克gG千克kg公斤斤两]"),
            Regex("\\d+[个只支瓶罐袋包盒箱]"),
            Regex("\\d+[寸英寸厘米cm米m]")
        )
        
        for (pattern in patterns) {
            pattern.find(text)?.let { return it.value }
        }
        return null
    }
    
    /**
     * 提取分类
     */
    private fun extractCategory(text: String): String? {
        val categories = listOf(
            "饮料", "零食", "日用品", "调味品", "生鲜", "水果", "蔬菜",
            "肉类", "酒水", "烟草", "粮油", "乳制品", "冷冻食品", "熟食"
        )
        return categories.find { text.contains(it) }
    }
    
    /**
     * 价格信息
     */
    private data class PriceInfo(val price: Double, val originalText: String)
}

/**
 * 指令解析结果
 */
sealed class CommandResult {
    // 查询商品
    data class Query(val productName: String) : CommandResult()
    
    // 添加商品
    data class Add(
        val name: String,
        val price: Double,
        val spec: String,
        val category: String
    ) : CommandResult()
    
    // 修改价格
    data class Modify(val productName: String, val newPrice: Double) : CommandResult()
    
    // 删除商品
    data class Delete(val productName: String) : CommandResult()
    
    // 解析错误
    data class Error(val message: String) : CommandResult()
}
