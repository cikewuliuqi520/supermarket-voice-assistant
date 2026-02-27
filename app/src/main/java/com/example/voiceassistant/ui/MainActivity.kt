package com.example.voiceassistant.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.view.inputmethod.EditorInfo
import android.widget.ArrayAdapter
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AlertDialog
import androidx.appcompat.app.AppCompatActivity
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.lifecycleScope
import androidx.recyclerview.widget.LinearLayoutManager
import com.example.voiceassistant.databinding.ActivityMainBinding
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.launch

/**
 * 主界面
 * 简洁的文字交互界面
 */
class MainActivity : AppCompatActivity() {

    private lateinit var binding: ActivityMainBinding
    private val viewModel: MainViewModel by viewModels()

    private lateinit var messageAdapter: MessageAdapter
    
    // 快速拨号联系人
    private val contacts = mapOf(
        "杨磊" to "18186462692",
        "杨振武" to "15271699322",
        "刘维菊" to "13545446370"
    )
    
    // 文件选择器
    private val filePickerLauncher = registerForActivityResult(
        ActivityResultContracts.GetContent()
    ) { uri: Uri? ->
        uri?.let { handleFileImport(it) }
    }
    
    // 电话权限请求
    private val phonePermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { isGranted ->
        if (isGranted) {
            pendingPhoneNumber?.let { makePhoneCall(it) }
        } else {
            showMessage("需要电话权限才能拨打")
        }
        pendingPhoneNumber = null
    }
    
    private var pendingPhoneNumber: String? = null

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        binding = ActivityMainBinding.inflate(layoutInflater)
        setContentView(binding.root)

        initViews()
        observeState()
    }

    /**
     * 初始化视图
     */
    private fun initViews() {
        // 消息列表
        messageAdapter = MessageAdapter()
        binding.messageList.apply {
            layoutManager = LinearLayoutManager(this@MainActivity).apply {
                stackFromEnd = true
            }
            adapter = messageAdapter
        }

        // 输入框 - 回车发送
        binding.inputText.setOnEditorActionListener { _, actionId, _ ->
            if (actionId == EditorInfo.IME_ACTION_SEND) {
                sendMessage()
                true
            } else {
                false
            }
        }
        
        // 快速拨号按钮
        binding.callYangLei?.setOnClickListener { dialNumber("杨磊") }
        binding.callYangZhenWu?.setOnClickListener { dialNumber("杨振武") }
        binding.callLiuWeiJu?.setOnClickListener { dialNumber("刘维菊") }
        
        // 导出按钮
        binding.exportButton?.setOnClickListener {
            exportData()
        }
        
        // 导入按钮
        binding.importButton?.setOnClickListener {
            showImportDialog()
        }
        
        // 分类筛选按钮
        binding.categoryButton?.setOnClickListener {
            showCategoryDialog()
        }
    }
    
    /**
     * 发送消息
     */
    private fun sendMessage() {
        val input = binding.inputText.text?.toString() ?: return
        if (input.isNotBlank()) {
            viewModel.processVoiceInput(input)
            binding.inputText.text?.clear()
        }
    }

    /**
     * 观察状态变化
     */
    private fun observeState() {
        // 观察消息列表
        lifecycleScope.launch {
            viewModel.messages.collectLatest { messages ->
                messageAdapter.submitList(messages)
                // 滚动到底部
                if (messages.isNotEmpty()) {
                    binding.messageList.smoothScrollToPosition(messages.size - 1)
                }
            }
        }

        // 观察 UI 状态
        lifecycleScope.launch {
            viewModel.uiState.collectLatest { state ->
                binding.productCountText.text = "商品：${state.productCount}"
            }
        }

        // 观察搜索结果（多选）
        lifecycleScope.launch {
            viewModel.searchResults.collectLatest { results ->
                if (results.isNotEmpty()) {
                    showProductSelection(results)
                }
            }
        }
        
        // 观察导入状态
        lifecycleScope.launch {
            viewModel.importState.collectLatest { state ->
                when (state) {
                    is ImportState.Success -> {
                        showMessage("成功导入 ${state.count} 个商品")
                        viewModel.resetImportState()
                    }
                    is ImportState.Error -> {
                        showMessage("导入失败：${state.message}")
                        viewModel.resetImportState()
                    }
                    else -> {}
                }
            }
        }
    }

    /**
     * 显示商品选择（多个匹配结果时）
     */
    private fun showProductSelection(products: List<com.example.voiceassistant.data.Product>) {
        val items = products.mapIndexed { index, p -> 
            "${index + 1}. ${p.name} ${p.formatPrice()}" 
        }.toTypedArray()
        
        AlertDialog.Builder(this)
            .setTitle("找到多个商品")
            .setItems(items) { _, which ->
                viewModel.selectProduct(which)
            }
            .setNegativeButton("取消") { _, _ ->
                viewModel.clearSearchResults()
            }
            .show()
    }
    
    /**
     * 导出数据
     */
    private fun exportData() {
        lifecycleScope.launch {
            try {
                val repository = com.example.voiceassistant.VoiceAssistantApp.instance.productRepository
                val products = repository.getAllProductsList()
                
                if (products.isEmpty()) {
                    showMessage("没有商品可导出")
                    return@launch
                }
                
                // 导出 CSV 文件（用于同步脚本）
                val csvFile = java.io.File(filesDir, "products_backup.csv")
                java.io.FileWriter(csvFile).use { writer ->
                    writer.write("商品名称,价格,规格,分类\n")
                    products.forEach { product ->
                        writer.write("${product.name},${product.price},${product.spec},${product.category}\n")
                    }
                }
                
                // 导出 TXT 文件（用于分享阅读）
                val txtFile = java.io.File(filesDir, "商品清单.txt")
                java.io.FileWriter(txtFile).use { writer ->
                    writer.write("商品清单\n")
                    writer.write("共 ${products.size} 个商品\n")
                    writer.write("================================\n\n")
                    
                    // 按分类分组
                    val grouped = products.groupBy { it.category.ifBlank { "未分类" } }
                    grouped.forEach { (category, items) ->
                        writer.write("【$category】\n")
                        items.forEach { product ->
                            val spec = if (product.spec.isNotBlank()) " (${product.spec})" else ""
                            writer.write("  ${product.name}$spec - ${product.price}元\n")
                        }
                        writer.write("\n")
                    }
                    
                    writer.write("================================\n")
                    writer.write("导出时间：${java.text.SimpleDateFormat("yyyy-MM-dd HH:mm", java.util.Locale.CHINESE).format(java.util.Date())}\n")
                }
                
                // 分享 TXT 文件
                shareFile(txtFile, products.size)
            } catch (e: Exception) {
                showMessage("导出失败：${e.message}")
            }
        }
    }
    
    /**
     * 分享文件
     */
    private fun shareFile(file: java.io.File, count: Int) {
        try {
            val uri = androidx.core.content.FileProvider.getUriForFile(
                this,
                "${packageName}.fileprovider",
                file
            )
            
            val intent = android.content.Intent(android.content.Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(android.content.Intent.EXTRA_STREAM, uri)
                putExtra(android.content.Intent.EXTRA_SUBJECT, "商品清单")
                addFlags(android.content.Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            
            startActivity(android.content.Intent.createChooser(intent, "导出 $count 个商品"))
        } catch (e: Exception) {
            showMessage("分享失败：${e.message}")
        }
    }
    
    /**
     * 显示导入对话框
     */
    private fun showImportDialog() {
        AlertDialog.Builder(this)
            .setTitle("导入商品")
            .setMessage("CSV格式：商品名称,价格,规格,分类")
            .setPositiveButton("选择文件") { _, _ ->
                filePickerLauncher.launch("text/*")
            }
            .setNegativeButton("取消", null)
            .show()
    }
    
    /**
     * 处理文件导入
     */
    private fun handleFileImport(uri: Uri) {
        viewModel.importFile(this, uri)
    }
    
    /**
     * 显示分类筛选对话框
     */
    private fun showCategoryDialog() {
        lifecycleScope.launch {
            val categories = viewModel.categories.value.toMutableList()
            categories.add(0, "全部")
            
            val adapter = ArrayAdapter(
                this@MainActivity,
                android.R.layout.simple_list_item_single_choice,
                categories
            )
            
            val currentSelection = viewModel.selectedCategory.value
            val checkedItem = if (currentSelection == null) 0 else categories.indexOf(currentSelection)
            
            AlertDialog.Builder(this@MainActivity)
                .setTitle("选择分类")
                .setSingleChoiceItems(adapter, checkedItem) { dialog, which ->
                    val selected = if (which == 0) null else categories[which]
                    viewModel.selectCategory(selected)
                    dialog.dismiss()
                }
                .setNegativeButton("取消", null)
                .show()
        }
    }

    /**
     * 显示提示消息
     */
    private fun showMessage(message: String) {
        com.google.android.material.snackbar.Snackbar.make(
            binding.root, message, com.google.android.material.snackbar.Snackbar.LENGTH_SHORT
        ).show()
    }
    
    /**
     * 拨打电话
     */
    private fun dialNumber(name: String) {
        val phoneNumber = contacts[name] ?: return
        
        // 检查权限
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.CALL_PHONE) 
            == PackageManager.PERMISSION_GRANTED) {
            makePhoneCall(phoneNumber)
        } else {
            // 请求权限
            pendingPhoneNumber = phoneNumber
            phonePermissionLauncher.launch(Manifest.permission.CALL_PHONE)
        }
    }
    
    /**
     * 执行拨打电话
     */
    private fun makePhoneCall(phoneNumber: String) {
        try {
            val intent = Intent(Intent.ACTION_CALL).apply {
                data = Uri.parse("tel:$phoneNumber")
            }
            startActivity(intent)
        } catch (e: Exception) {
            showMessage("拨打失败：${e.message}")
        }
    }
}
