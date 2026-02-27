package com.example.voiceassistant.utils

import android.content.Context
import android.net.Uri
import com.example.voiceassistant.data.Product
import java.io.BufferedReader
import java.io.InputStream
import java.io.InputStreamReader

/**
 * CSV 导入工具
 * 支持从 CSV 文件批量导入商品数据
 * 
 * CSV 格式要求（第一行为标题）：
 * 商品名称,价格,规格,分类
 * 农夫山泉,2.5,550ml,饮料
 */
class CsvImporter(private val context: Context) {
    
    /**
     * 从 Uri 导入 CSV 文件
     */
    fun importFromUri(uri: Uri): ImportResult {
        return try {
            context.contentResolver.openInputStream(uri)?.use { inputStream ->
                importFromStream(inputStream)
            } ?: ImportResult.Error("无法打开文件")
        } catch (e: Exception) {
            ImportResult.Error("导入失败：${e.message}")
        }
    }
    
    /**
     * 从输入流导入
     */
    fun importFromStream(inputStream: InputStream): ImportResult {
        val products = mutableListOf<Product>()
        val errors = mutableListOf<String>()
        
        try {
            val reader = BufferedReader(InputStreamReader(inputStream, "UTF-8"))
            var lineNumber = 0
            
            reader.forEachLine { line ->
                lineNumber++
                
                // 跳过标题行
                if (lineNumber == 1) return@forEachLine
                
                // 跳过空行
                if (line.isBlank()) return@forEachLine
                
                try {
                    val parts = line.split(",").map { it.trim() }
                    
                    // 至少需要名称和价格
                    if (parts.size < 2) {
                        errors.add("第${lineNumber}行：格式错误，已跳过")
                        return@forEachLine
                    }
                    
                    val name = parts[0]
                    if (name.isBlank()) {
                        errors.add("第${lineNumber}行：商品名称为空，已跳过")
                        return@forEachLine
                    }
                    
                    val price = parts[1].toDoubleOrNull()
                    if (price == null || price <= 0) {
                        errors.add("第${lineNumber}行：价格无效，已跳过")
                        return@forEachLine
                    }
                    
                    val spec = parts.getOrNull(2) ?: ""
                    val category = parts.getOrNull(3) ?: ""
                    
                    products.add(Product(
                        name = name,
                        price = price,
                        spec = spec,
                        category = category
                    ))
                    
                } catch (e: Exception) {
                    errors.add("第${lineNumber}行：解析失败 - ${e.message}")
                }
            }
            
            reader.close()
            
        } catch (e: Exception) {
            return ImportResult.Error("文件解析失败：${e.message}")
        }
        
        return if (products.isNotEmpty()) {
            ImportResult.Success(products, errors)
        } else {
            ImportResult.Error("没有有效的商品数据")
        }
    }
}

/**
 * 导入结果
 */
sealed class ImportResult {
    data class Success(
        val products: List<Product>,
        val warnings: List<String> = emptyList()
    ) : ImportResult()
    
    data class Error(val message: String) : ImportResult()
}
