package com.example.voiceassistant.data

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * 商品实体类
 * 存储商品的基本信息：名称、价格、规格、分类
 */
@Entity(tableName = "products")
data class Product(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    
    // 商品名称
    val name: String,
    
    // 商品价格（单位：元）
    val price: Double,
    
    // 商品规格（如：500ml、1斤、1盒）
    val spec: String = "",
    
    // 商品分类（如：饮料、零食、日用品）
    val category: String = "",
    
    // 名称拼音（用于模糊搜索）
    val namePinyin: String = "",
    
    // 更新时间
    val updateTime: Long = System.currentTimeMillis()
) {
    /**
     * 格式化价格显示
     */
    fun formatPrice(): String {
        return if (price == price.toLong().toDouble()) {
            "${price.toLong()}元"
        } else {
            String.format("%.1f元", price)
        }
    }
    
    /**
     * 完整信息描述（用于语音播报）
     */
    fun toSpeechText(): String {
        val sb = StringBuilder(name)
        if (spec.isNotEmpty()) {
            sb.append("，$spec")
        }
        sb.append("，${formatPrice()}")
        return sb.toString()
    }
    
    /**
     * 显示文本（用于界面展示）
     */
    fun toDisplayText(): String {
        val sb = StringBuilder(name)
        if (spec.isNotEmpty()) {
            sb.append(" ($spec)")
        }
        sb.append(" - ${formatPrice()}")
        if (category.isNotEmpty()) {
            sb.append(" [$category]")
        }
        return sb.toString()
    }
}
