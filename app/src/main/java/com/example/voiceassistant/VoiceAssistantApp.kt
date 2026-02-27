package com.example.voiceassistant

import android.app.Application
import com.example.voiceassistant.data.AppDatabase
import com.example.voiceassistant.repository.ProductRepository
import com.example.voiceassistant.utils.PresetDataLoader
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * 应用入口类
 * 初始化全局依赖
 */
class VoiceAssistantApp : Application() {
    
    // 数据库实例
    val database: AppDatabase by lazy { AppDatabase.getInstance(this) }
    
    // 商品仓库
    val productRepository: ProductRepository by lazy { ProductRepository(database) }
    
    override fun onCreate() {
        super.onCreate()
        instance = this
        
        // 设置 Repository 的 Context（用于自动导出 CSV）
        productRepository.setContext(this)
        
        // 加载预置商品数据
        CoroutineScope(Dispatchers.IO).launch {
            PresetDataLoader.loadIfNeeded(this@VoiceAssistantApp, productRepository)
        }
    }
    
    companion object {
        lateinit var instance: VoiceAssistantApp
            private set
    }
}
