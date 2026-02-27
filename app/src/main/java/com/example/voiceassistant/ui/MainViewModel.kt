package com.example.voiceassistant.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.voiceassistant.VoiceAssistantApp
import com.example.voiceassistant.data.Product
import com.example.voiceassistant.llm.AgentService
import com.example.voiceassistant.llm.LLMService
import com.example.voiceassistant.nlp.CommandParser
import com.example.voiceassistant.nlp.CommandResult
import com.example.voiceassistant.utils.CsvImporter
import com.example.voiceassistant.utils.ImportResult
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * 主界面 ViewModel
 * 处理业务逻辑，连接 UI 和数据层
 */
class MainViewModel : ViewModel() {
    
    private val repository = VoiceAssistantApp.instance.productRepository
    private val commandParser = CommandParser()
    
    // AI 模式：agent(ReAct Agent), llm(简单LLM), rules(规则引擎)
    var aiMode = "agent"
    
    // UI 状态
    private val _uiState = MutableStateFlow(UiState())
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()
    
    // 对话历史
    private val _messages = MutableStateFlow<List<Message>>(emptyList())
    val messages: StateFlow<List<Message>> = _messages.asStateFlow()
    
    // 搜索结果（多个匹配时供选择）
    private val _searchResults = MutableStateFlow<List<Product>>(emptyList())
    val searchResults: StateFlow<List<Product>> = _searchResults.asStateFlow()
    
    // 分类列表
    private val _categories = MutableStateFlow<List<String>>(emptyList())
    val categories: StateFlow<List<String>> = _categories.asStateFlow()
    
    // 当前选中的分类
    private val _selectedCategory = MutableStateFlow<String?>(null)
    val selectedCategory: StateFlow<String?> = _selectedCategory.asStateFlow()
    
    // 导入状态
    private val _importState = MutableStateFlow<ImportState>(ImportState.Idle)
    val importState: StateFlow<ImportState> = _importState.asStateFlow()
    
    init {
        // 加载商品数量和分类
        viewModelScope.launch {
            val count = repository.getProductCount()
            _uiState.value = _uiState.value.copy(productCount = count)
            loadCategories()
        }
    }
    
    /**
     * 加载分类列表
     */
    private suspend fun loadCategories() {
        val cats = repository.getAllCategories()
        _categories.value = cats
    }
    
    /**
     * 选择分类筛选
     */
    fun selectCategory(category: String?) {
        _selectedCategory.value = category
        if (category != null) {
            addMessage(Message("已筛选分类：$category", isUser = false))
        } else {
            addMessage(Message("已清除分类筛选", isUser = false))
        }
    }
    
    /**
     * 处理语音识别结果
     */
    fun processVoiceInput(text: String): ProcessResult {
        // 添加用户消息
        addMessage(Message(text, isUser = true))
        
        when (aiMode) {
            "agent" -> {
                // 使用 ReAct Agent 模式
                processWithAgent(text)
                return ProcessResult("正在思考...", success = true)
            }
            "llm" -> {
                // 使用简单 LLM 模式
                processWithLLM(text)
                return ProcessResult("正在理解...", success = true)
            }
            else -> {
                // 使用规则引擎模式
                return processWithRules(text)
            }
        }
    }
    
    /**
     * 使用 ReAct Agent 处理输入
     */
    private fun processWithAgent(text: String) {
        viewModelScope.launch {
            try {
                val result = AgentService.process(text)
                
                // 显示思考过程（可选）
                if (result.thought != null && result.toolUsed != null) {
                    // 可以在调试模式下显示
                    // addMessage(Message("💭 ${result.thought}\n🔧 使用工具: ${result.toolUsed}", isUser = false))
                }
                
                addMessage(Message(result.answer, isUser = false))
                
                // 更新商品数量
                _uiState.value = _uiState.value.copy(productCount = repository.getProductCount())
                loadCategories()
            } catch (e: Exception) {
                // Agent 失败，回退到规则引擎
                addMessage(Message("网络不佳，使用本地解析", isUser = false))
                processWithRules(text)
            }
        }
    }
    
    /**
     * 使用 LLM 处理输入
     */
    private fun processWithLLM(text: String) {
        viewModelScope.launch {
            try {
                val llmResponse = LLMService.parseUserInput(text)
                
                when (llmResponse.action) {
                    "add" -> {
                        if (llmResponse.product != null && llmResponse.price != null) {
                            handleAddFromLLM(
                                llmResponse.product,
                                llmResponse.price,
                                llmResponse.spec,
                                llmResponse.category,
                                llmResponse.reply
                            )
                        } else {
                            addMessage(Message(llmResponse.reply, isUser = false))
                        }
                    }
                    "query" -> {
                        if (llmResponse.product != null) {
                            handleQueryFromLLM(llmResponse.product)
                        } else {
                            addMessage(Message(llmResponse.reply, isUser = false))
                        }
                    }
                    "update" -> {
                        if (llmResponse.product != null && llmResponse.price != null) {
                            // 检查密码
                            if (llmResponse.password == CommandParser.MODIFY_PASSWORD) {
                                handleModifyFromLLM(llmResponse.product, llmResponse.price)
                            } else {
                                addMessage(Message("修改价格需要密码验证，请说：改价 密码 ${CommandParser.MODIFY_PASSWORD} 商品名 新价格", isUser = false))
                            }
                        } else {
                            addMessage(Message(llmResponse.reply, isUser = false))
                        }
                    }
                    "delete" -> {
                        if (llmResponse.product != null) {
                            handleDeleteFromLLM(llmResponse.product)
                        } else {
                            addMessage(Message(llmResponse.reply, isUser = false))
                        }
                    }
                    "count" -> {
                        // 统计商品数量
                        val count = repository.getProductCount()
                        addMessage(Message("当前共有 $count 个商品", isUser = false))
                    }
                    "list" -> {
                        // 列出商品
                        handleListProducts()
                    }
                    "chat", "error" -> {
                        addMessage(Message(llmResponse.reply, isUser = false))
                    }
                    else -> {
                        addMessage(Message(llmResponse.reply, isUser = false))
                    }
                }
            } catch (e: Exception) {
                // LLM 失败，回退到规则引擎
                addMessage(Message("网络不佳，使用本地解析", isUser = false))
                processWithRules(text)
            }
        }
    }
    
    /**
     * LLM 模式 - 添加商品
     */
    private suspend fun handleAddFromLLM(name: String, price: Double, spec: String?, category: String?, reply: String) {
        val existing = repository.findByName(name)
        if (existing != null) {
            addMessage(Message("「$name」已存在，当前价格 ${existing.formatPrice()}。如需修改请说：改价 密码 ${CommandParser.MODIFY_PASSWORD} $name 新价格", isUser = false))
            return
        }
        
        val product = repository.addProduct(name, price, spec ?: "", category ?: "")
        addMessage(Message("已添加：${product.toSpeechText()}", isUser = false))
        
        _uiState.value = _uiState.value.copy(productCount = repository.getProductCount())
        loadCategories()
    }
    
    /**
     * LLM 模式 - 查询商品
     */
    private suspend fun handleQueryFromLLM(productName: String) {
        val products = repository.searchProducts(productName)
        
        val response = when {
            products.isEmpty() -> "没有找到「$productName」相关的商品"
            products.size == 1 -> products[0].toSpeechText()
            else -> {
                _searchResults.value = products
                "找到${products.size}个相关商品：\n" +
                    products.mapIndexed { index, p -> "${index + 1}. ${p.toDisplayText()}" }.joinToString("\n")
            }
        }
        
        addMessage(Message(response, isUser = false))
    }
    
    /**
     * LLM 模式 - 修改价格
     */
    private suspend fun handleModifyFromLLM(productName: String, newPrice: Double) {
        val success = repository.updatePriceByName(productName, newPrice)
        
        val response = if (success) {
            "已将「$productName」价格修改为 ${formatPrice(newPrice)}"
        } else {
            "没有找到「$productName」，无法修改"
        }
        
        addMessage(Message(response, isUser = false))
    }
    
    /**
     * LLM 模式 - 删除商品
     */
    private suspend fun handleDeleteFromLLM(productName: String) {
        val success = repository.deleteByName(productName)
        
        val response = if (success) {
            "已删除「$productName」"
        } else {
            "没有找到「$productName」，无法删除"
        }
        
        addMessage(Message(response, isUser = false))
        
        _uiState.value = _uiState.value.copy(productCount = repository.getProductCount())
        loadCategories()
    }
    
    /**
     * LLM 模式 - 列出商品
     */
    private suspend fun handleListProducts() {
        val count = repository.getProductCount()
        if (count == 0) {
            addMessage(Message("目前没有商品，您可以说「录入 商品名 价格」来添加", isUser = false))
            return
        }
        
        // 获取前10个商品
        val products = repository.searchProducts("")
        if (products.isEmpty()) {
            addMessage(Message("共有 $count 个商品", isUser = false))
        } else {
            val list = products.take(10).mapIndexed { index, p -> 
                "${index + 1}. ${p.name} ${p.formatPrice()}" 
            }.joinToString("\n")
            val more = if (count > 10) "\n...还有 ${count - 10} 个商品" else ""
            addMessage(Message("商品列表：\n$list$more", isUser = false))
        }
    }
    
    /**
     * 使用规则引擎处理输入（备用）
     */
    private fun processWithRules(text: String): ProcessResult {
        val result = commandParser.parse(text)
        
        return when (result) {
            is CommandResult.Query -> handleQuery(result.productName)
            is CommandResult.Add -> handleAdd(result)
            is CommandResult.Modify -> handleModify(result)
            is CommandResult.Delete -> handleDelete(result.productName)
            is CommandResult.Error -> {
                val response = result.message
                addMessage(Message(response, isUser = false))
                ProcessResult(response, success = false)
            }
        }
    }
    
    /**
     * 处理查询指令
     */
    private fun handleQuery(productName: String): ProcessResult {
        var response: String
        var success = true
        
        viewModelScope.launch {
            val products = repository.searchProducts(productName)
            
            when {
                products.isEmpty() -> {
                    response = "没有找到「$productName」相关的商品"
                    success = false
                }
                products.size == 1 -> {
                    val product = products[0]
                    response = product.toSpeechText()
                }
                else -> {
                    // 多个匹配结果
                    _searchResults.value = products
                    response = "找到${products.size}个相关商品，请选择：\n" +
                            products.mapIndexed { index, p -> 
                                "${index + 1}. ${p.toDisplayText()}" 
                            }.joinToString("\n")
                }
            }
            
            addMessage(Message(response, isUser = false))
        }
        
        // 返回初始响应（异步更新后会通过 StateFlow 通知）
        return ProcessResult("正在查询...", success = true)
    }
    
    /**
     * 处理添加指令
     */
    private fun handleAdd(cmd: CommandResult.Add): ProcessResult {
        viewModelScope.launch {
            // 检查是否已存在
            val existing = repository.findByName(cmd.name)
            if (existing != null) {
                val response = "「${cmd.name}」已存在，当前价格 ${existing.formatPrice()}。如需修改请说：改价 密码 ${CommandParser.MODIFY_PASSWORD} ${cmd.name} 新价格"
                addMessage(Message(response, isUser = false))
                return@launch
            }
            
            // 添加新商品
            val product = repository.addProduct(cmd.name, cmd.price, cmd.spec, cmd.category)
            val response = "已添加：${product.toSpeechText()}"
            addMessage(Message(response, isUser = false))
            
            // 更新商品数量和分类
            _uiState.value = _uiState.value.copy(
                productCount = repository.getProductCount()
            )
            loadCategories()
        }
        
        return ProcessResult("正在添加...", success = true)
    }
    
    /**
     * 处理修改指令
     */
    private fun handleModify(cmd: CommandResult.Modify): ProcessResult {
        viewModelScope.launch {
            val success = repository.updatePriceByName(cmd.productName, cmd.newPrice)
            
            val response = if (success) {
                "已将「${cmd.productName}」价格修改为 ${formatPrice(cmd.newPrice)}"
            } else {
                "没有找到「${cmd.productName}」，无法修改"
            }
            
            addMessage(Message(response, isUser = false))
        }
        
        return ProcessResult("正在修改...", success = true)
    }
    
    /**
     * 处理删除指令
     */
    private fun handleDelete(productName: String): ProcessResult {
        viewModelScope.launch {
            val success = repository.deleteByName(productName)
            
            val response = if (success) {
                "已删除「$productName」"
            } else {
                "没有找到「$productName」，无法删除"
            }
            
            addMessage(Message(response, isUser = false))
            
            // 更新商品数量和分类
            _uiState.value = _uiState.value.copy(
                productCount = repository.getProductCount()
            )
            loadCategories()
        }
        
        return ProcessResult("正在删除...", success = true)
    }
    
    /**
     * 导入 CSV 文件
     */
    fun importFile(context: Context, uri: Uri) {
        viewModelScope.launch {
            _importState.value = ImportState.Loading
            
            val importer = CsvImporter(context)
            when (val result = importer.importFromUri(uri)) {
                is ImportResult.Success -> {
                    repository.importProducts(result.products)
                    val count = result.products.size
                    
                    _importState.value = ImportState.Success(count, result.warnings)
                    addMessage(Message("成功导入 $count 个商品", isUser = false))
                    
                    _uiState.value = _uiState.value.copy(
                        productCount = repository.getProductCount()
                    )
                    loadCategories()
                }
                is ImportResult.Error -> {
                    _importState.value = ImportState.Error(result.message)
                    addMessage(Message("导入失败：${result.message}", isUser = false))
                }
            }
        }
    }
    
    /**
     * 重置导入状态
     */
    fun resetImportState() {
        _importState.value = ImportState.Idle
    }
    
    /**
     * 选择搜索结果中的商品
     */
    fun selectProduct(index: Int) {
        val products = _searchResults.value
        if (index in products.indices) {
            val product = products[index]
            val response = product.toSpeechText()
            addMessage(Message(response, isUser = false))
            _searchResults.value = emptyList()
        }
    }
    
    /**
     * 清空搜索结果
     */
    fun clearSearchResults() {
        _searchResults.value = emptyList()
    }
    
    /**
     * 添加消息到对话历史
     */
    private fun addMessage(message: Message) {
        _messages.value = _messages.value + message
    }
    
    /**
     * 清空对话历史
     */
    fun clearMessages() {
        _messages.value = emptyList()
    }
    
    /**
     * 格式化价格
     */
    private fun formatPrice(price: Double): String {
        return if (price == price.toLong().toDouble()) {
            "${price.toLong()}元"
        } else {
            String.format("%.1f元", price)
        }
    }
}

/**
 * UI 状态
 */
data class UiState(
    val isListening: Boolean = false,
    val isSpeaking: Boolean = false,
    val productCount: Int = 0
)

/**
 * 对话消息
 */
data class Message(
    val text: String,
    val isUser: Boolean,
    val timestamp: Long = System.currentTimeMillis()
)

/**
 * 处理结果
 */
data class ProcessResult(
    val response: String,
    val success: Boolean
)

/**
 * 导入状态
 */
sealed class ImportState {
    object Idle : ImportState()
    object Loading : ImportState()
    data class Success(val count: Int, val warnings: List<String>) : ImportState()
    data class Error(val message: String) : ImportState()
}
