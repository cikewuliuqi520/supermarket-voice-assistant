package com.example.voiceassistant.repository

import android.content.Context
import android.util.Log
import com.example.voiceassistant.data.AppDatabase
import com.example.voiceassistant.data.Product
import com.github.promeg.pinyinhelper.Pinyin
import kotlinx.coroutines.flow.Flow
import java.io.File
import java.io.FileWriter

/**
 * 商品仓库
 * 提供商品数据的业务操作
 */
class ProductRepository(private val database: AppDatabase) {
    
    companion object {
        private const val TAG = "ProductRepository"
    }
    
    private val productDao = database.productDao()
    
    // Context 用于导出 CSV
    private var appContext: Context? = null
    
    fun setContext(context: Context) {
        appContext = context.applicationContext
        Log.d(TAG, "Context 已设置")
    }
    
    /**
     * 获取所有商品（Flow 实时更新）
     */
    fun getAllProducts(): Flow<List<Product>> = productDao.getAllProducts()
    
    /**
     * 搜索商品（模糊匹配）
     */
    suspend fun searchProducts(keyword: String): List<Product> {
        if (keyword.isBlank()) return emptyList()
        
        // 同时用原文和拼音搜索
        val pinyinKeyword = toPinyin(keyword)
        val results = productDao.searchByKeyword(keyword).toMutableList()
        
        // 如果拼音不同，再用拼音搜索
        if (pinyinKeyword != keyword.lowercase()) {
            val pinyinResults = productDao.searchByKeyword(pinyinKeyword)
            pinyinResults.forEach { product ->
                if (results.none { it.id == product.id }) {
                    results.add(product)
                }
            }
        }
        
        return results.take(10)
    }
    
    /**
     * 根据名称精确查找商品
     */
    suspend fun findByName(name: String): Product? {
        return productDao.getByName(name)
    }
    
    /**
     * 添加商品（如果已存在则更新）
     */
    suspend fun addProduct(name: String, price: Double, spec: String = "", category: String = ""): Product {
        // 检查是否已存在
        val existing = productDao.getByName(name)
        
        if (existing != null) {
            // 已存在，更新信息
            val updated = existing.copy(
                price = price,
                spec = if (spec.isNotBlank()) spec else existing.spec,
                category = if (category.isNotBlank()) category else existing.category,
                updateTime = System.currentTimeMillis()
            )
            productDao.update(updated)
            exportToCsv()
            return updated
        }
        
        // 不存在，新增
        val product = Product(
            name = name,
            price = price,
            spec = spec,
            category = category,
            namePinyin = toPinyin(name)
        )
        val id = productDao.insert(product)
        exportToCsv()
        return product.copy(id = id)
    }
    
    /**
     * 更新商品价格
     */
    suspend fun updatePrice(productId: Long, newPrice: Double): Boolean {
        val product = productDao.getById(productId) ?: return false
        val updated = product.copy(
            price = newPrice,
            updateTime = System.currentTimeMillis()
        )
        productDao.update(updated)
        
        // 自动导出 CSV
        exportToCsv()
        
        return true
    }
    
    /**
     * 更新商品（按名称查找，支持模糊匹配）
     */
    suspend fun updatePriceByName(name: String, newPrice: Double): Boolean {
        // 先尝试精确匹配
        var product = productDao.getByName(name)
        
        // 如果精确匹配失败，尝试模糊搜索
        if (product == null) {
            val results = productDao.searchByKeyword(name)
            // 找到唯一匹配或第一个匹配
            product = results.firstOrNull()
        }
        
        if (product == null) {
            Log.w(TAG, "找不到商品: $name")
            return false
        }
        
        Log.d(TAG, "找到商品: ${product.name}, 更新价格: ${product.price} -> $newPrice")
        return updatePrice(product.id, newPrice)
    }
    
    /**
     * 删除商品
     */
    suspend fun deleteProduct(product: Product) {
        productDao.delete(product)
    }
    
    /**
     * 删除商品（按名称）
     */
    suspend fun deleteByName(name: String): Boolean {
        val product = productDao.getByName(name) ?: return false
        productDao.delete(product)
        
        // 自动导出 CSV
        exportToCsv()
        
        return true
    }
    
    /**
     * 批量导入商品
     */
    suspend fun importProducts(products: List<Product>) {
        val productsWithPinyin = products.map { 
            it.copy(namePinyin = toPinyin(it.name)) 
        }
        productDao.insertAll(productsWithPinyin)
        
        // 自动导出 CSV
        exportToCsv()
    }
    
    /**
     * 获取商品总数
     */
    suspend fun getProductCount(): Int = productDao.getCount()
    
    /**
     * 获取所有分类
     */
    suspend fun getAllCategories(): List<String> = productDao.getAllCategories()
    
    /**
     * 获取所有商品列表（用于导出）
     */
    suspend fun getAllProductsList(): List<Product> = productDao.getAllProductsList()
    
    /**
     * 导出数据到 CSV 文件
     */
    private suspend fun exportToCsv() {
        val context = appContext
        if (context == null) {
            Log.e(TAG, "Context 未设置，无法导出 CSV！请检查 VoiceAssistantApp.onCreate()")
            return
        }
        
        try {
            val products = productDao.getAllProductsList()
            val file = File(context.filesDir, "products_backup.csv")
            
            FileWriter(file).use { writer ->
                writer.write("商品名称,价格,规格,分类\n")
                products.forEach { product ->
                    writer.write("${product.name},${product.price},${product.spec},${product.category}\n")
                }
            }
            Log.d(TAG, "CSV 自动导出成功: ${products.size} 个商品 -> ${file.absolutePath}")
        } catch (e: Exception) {
            Log.e(TAG, "CSV 导出失败", e)
        }
    }
    
    /**
     * 手动导出到指定路径
     */
    suspend fun exportToFile(file: File): Boolean {
        return try {
            val products = productDao.getAllProductsList()
            FileWriter(file).use { writer ->
                writer.write("商品名称,价格,规格,分类\n")
                products.forEach { product ->
                    writer.write("${product.name},${product.price},${product.spec},${product.category}\n")
                }
            }
            true
        } catch (e: Exception) {
            false
        }
    }
    
    /**
     * 清空所有商品
     */
    suspend fun clearAll() {
        productDao.deleteAll()
        exportToCsv()
    }
    
    /**
     * 按分类获取商品
     */
    suspend fun getProductsByCategory(category: String): List<Product> {
        return productDao.getByCategory(category)
    }
    
    /**
     * 按价格上限查询
     */
    suspend fun getProductsByMaxPrice(maxPrice: Double): List<Product> {
        return productDao.getByMaxPrice(maxPrice)
    }
    
    /**
     * 按价格区间查询
     */
    suspend fun getProductsByPriceRange(minPrice: Double, maxPrice: Double): List<Product> {
        return productDao.getByPriceRange(minPrice, maxPrice)
    }
    
    /**
     * 获取最便宜的商品
     */
    suspend fun getCheapestProducts(limit: Int = 5): List<Product> {
        return productDao.getCheapest(limit)
    }
    
    /**
     * 获取最贵的商品
     */
    suspend fun getMostExpensiveProducts(limit: Int = 5): List<Product> {
        return productDao.getMostExpensive(limit)
    }
    
    /**
     * 按分类获取最便宜的商品
     */
    suspend fun getCheapestByCategory(category: String, limit: Int = 5): List<Product> {
        return productDao.getCheapestByCategory(category, limit)
    }
    
    /**
     * 获取分类下的商品数量
     */
    suspend fun getCountByCategory(category: String): Int {
        return productDao.getCountByCategory(category)
    }
    
    /**
     * 获取平均价格
     */
    suspend fun getAveragePrice(): Double {
        return productDao.getAveragePrice() ?: 0.0
    }
    
    /**
     * 按分类获取平均价格
     */
    suspend fun getAveragePriceByCategory(category: String): Double {
        return productDao.getAveragePriceByCategory(category) ?: 0.0
    }
    
    /**
     * 删除商品（支持模糊匹配）
     */
    suspend fun deleteByNameFuzzy(name: String): Boolean {
        // 先尝试精确匹配
        var product = productDao.getByName(name)
        
        // 如果精确匹配失败，尝试模糊搜索
        if (product == null) {
            val results = productDao.searchByKeyword(name)
            product = results.firstOrNull()
        }
        
        if (product == null) {
            return false
        }
        
        productDao.delete(product)
        exportToCsv()
        return true
    }
    
    /**
     * 按分类删除所有商品
     */
    suspend fun deleteByCategory(category: String): Int {
        val count = productDao.getCountByCategory(category)
        if (count > 0) {
            productDao.deleteByCategory(category)
            exportToCsv()
        }
        return count
    }
    
    /**
     * 比较两个商品价格
     */
    suspend fun compareProducts(name1: String, name2: String): Pair<Product?, Product?> {
        val product1 = searchProducts(name1).firstOrNull()
        val product2 = searchProducts(name2).firstOrNull()
        return Pair(product1, product2)
    }
    
    /**
     * 转换为拼音（用于模糊搜索）
     */
    private fun toPinyin(text: String): String {
        return buildString {
            text.forEach { char ->
                append(Pinyin.toPinyin(char).lowercase())
            }
        }
    }
}
