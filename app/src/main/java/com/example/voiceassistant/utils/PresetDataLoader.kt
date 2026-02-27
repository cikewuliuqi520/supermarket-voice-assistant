package com.example.voiceassistant.utils

import android.content.Context
import android.util.Log
import com.example.voiceassistant.data.Product
import com.example.voiceassistant.repository.ProductRepository
import java.io.BufferedReader
import java.io.InputStreamReader

/**
 * 预置数据加载器
 * 首次启动时自动导入示例商品
 */
object PresetDataLoader {
    
    private const val TAG = "PresetDataLoader"
    private const val PREF_NAME = "voice_assistant_prefs"
    private const val KEY_DATA_LOADED = "preset_data_loaded"
    
    /**
     * 检查并加载预置数据
     */
    suspend fun loadIfNeeded(context: Context, repository: ProductRepository) {
        val prefs = context.getSharedPreferences(PREF_NAME, Context.MODE_PRIVATE)
        
        // 检查数据库是否为空
        val count = repository.getProductCount()
        Log.d(TAG, "当前商品数量: $count")
        
        if (count > 0) {
            Log.d(TAG, "数据库已有商品，跳过预置数据")
            prefs.edit().putBoolean(KEY_DATA_LOADED, true).apply()
            return
        }
        
        // 加载预置数据
        try {
            val products = loadFromAssets(context)
            Log.d(TAG, "从 CSV 读取到 ${products.size} 个商品")
            
            if (products.isNotEmpty()) {
                repository.importProducts(products)
                val newCount = repository.getProductCount()
                Log.d(TAG, "导入后商品数量: $newCount")
            }
            prefs.edit().putBoolean(KEY_DATA_LOADED, true).apply()
        } catch (e: Exception) {
            Log.e(TAG, "加载预置数据失败", e)
        }
    }
    
    /**
     * 从 assets 加载 CSV 数据
     */
    private fun loadFromAssets(context: Context): List<Product> {
        val products = mutableListOf<Product>()
        
        try {
            context.assets.open("preset_products.csv").use { inputStream ->
                BufferedReader(InputStreamReader(inputStream, "UTF-8")).use { reader ->
                    var isFirstLine = true
                    reader.forEachLine { line ->
                        if (isFirstLine) {
                            isFirstLine = false
                            return@forEachLine // 跳过标题行
                        }
                        
                        val parts = line.split(",")
                        if (parts.size >= 2) {
                            val name = parts[0].trim()
                            val price = parts[1].trim().toDoubleOrNull() ?: 0.0
                            val spec = parts.getOrNull(2)?.trim() ?: ""
                            val category = parts.getOrNull(3)?.trim() ?: ""
                            
                            if (name.isNotBlank() && price > 0) {
                                products.add(Product(
                                    name = name,
                                    price = price,
                                    spec = spec,
                                    category = category
                                ))
                            }
                        }
                    }
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "读取 CSV 失败", e)
        }
        
        return products
    }
}
