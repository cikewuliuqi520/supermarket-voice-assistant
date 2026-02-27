package com.example.voiceassistant.utils

import android.content.Context
import android.os.Environment
import android.util.Log
import com.example.voiceassistant.data.Product
import com.example.voiceassistant.repository.ProductRepository
import java.io.File
import java.io.FileWriter

/**
 * CSV 导出器
 * 将数据库数据导出到 CSV 文件
 */
object CsvExporter {
    
    private const val TAG = "CsvExporter"
    private const val FILE_NAME = "products_backup.csv"
    
    /**
     * 导出所有商品到 CSV 文件
     * 保存到 Download 目录
     */
    suspend fun exportToDownload(context: Context, repository: ProductRepository): ExportResult {
        return try {
            val products = repository.getAllProductsList()
            
            if (products.isEmpty()) {
                return ExportResult.Error("没有商品可导出")
            }
            
            // 保存到 Download 目录
            val downloadDir = Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS)
            val file = File(downloadDir, FILE_NAME)
            
            writeToFile(file, products)
            
            Log.d(TAG, "导出成功: ${file.absolutePath}")
            ExportResult.Success(file.absolutePath, products.size)
        } catch (e: Exception) {
            Log.e(TAG, "导出失败", e)
            ExportResult.Error(e.message ?: "导出失败")
        }
    }
    
    /**
     * 导出到 App 私有目录（不需要权限）
     */
    suspend fun exportToAppDir(context: Context, repository: ProductRepository): ExportResult {
        return try {
            val products = repository.getAllProductsList()
            
            if (products.isEmpty()) {
                return ExportResult.Error("没有商品可导出")
            }
            
            // 保存到 App 私有目录
            val file = File(context.filesDir, FILE_NAME)
            
            writeToFile(file, products)
            
            Log.d(TAG, "导出成功: ${file.absolutePath}")
            ExportResult.Success(file.absolutePath, products.size)
        } catch (e: Exception) {
            Log.e(TAG, "导出失败", e)
            ExportResult.Error(e.message ?: "导出失败")
        }
    }
    
    /**
     * 写入 CSV 文件
     */
    private fun writeToFile(file: File, products: List<Product>) {
        FileWriter(file).use { writer ->
            // 写入标题行
            writer.write("商品名称,价格,规格,分类\n")
            
            // 写入数据行
            products.forEach { product ->
                val line = "${product.name},${product.price},${product.spec},${product.category}\n"
                writer.write(line)
            }
        }
    }
}

sealed class ExportResult {
    data class Success(val filePath: String, val count: Int) : ExportResult()
    data class Error(val message: String) : ExportResult()
}
