package com.example.voiceassistant.data

import androidx.room.*
import kotlinx.coroutines.flow.Flow

/**
 * 商品数据访问对象
 * 提供商品的增删改查操作
 */
@Dao
interface ProductDao {
    
    /**
     * 插入商品，冲突时替换
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(product: Product): Long
    
    /**
     * 批量插入商品
     */
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(products: List<Product>)
    
    /**
     * 更新商品
     */
    @Update
    suspend fun update(product: Product)
    
    /**
     * 删除商品
     */
    @Delete
    suspend fun delete(product: Product)
    
    /**
     * 根据 ID 查询商品
     */
    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun getById(id: Long): Product?
    
    /**
     * 根据名称精确查询
     */
    @Query("SELECT * FROM products WHERE name = :name LIMIT 1")
    suspend fun getByName(name: String): Product?
    
    /**
     * 模糊搜索商品（按名称或拼音）
     */
    @Query("""
        SELECT * FROM products 
        WHERE name LIKE '%' || :keyword || '%' 
           OR namePinyin LIKE '%' || :keyword || '%'
        ORDER BY name
        LIMIT 10
    """)
    suspend fun searchByKeyword(keyword: String): List<Product>
    
    /**
     * 按分类查询商品
     */
    @Query("SELECT * FROM products WHERE category = :category ORDER BY name")
    suspend fun getByCategory(category: String): List<Product>
    
    /**
     * 获取所有商品
     */
    @Query("SELECT * FROM products ORDER BY name")
    fun getAllProducts(): Flow<List<Product>>
    
    /**
     * 获取所有分类
     */
    @Query("SELECT DISTINCT category FROM products WHERE category != '' ORDER BY category")
    suspend fun getAllCategories(): List<String>
    
    /**
     * 获取商品总数
     */
    @Query("SELECT COUNT(*) FROM products")
    suspend fun getCount(): Int
    
    /**
     * 获取所有商品列表（用于导出）
     */
    @Query("SELECT * FROM products ORDER BY category, name")
    suspend fun getAllProductsList(): List<Product>
    
    /**
     * 清空所有商品
     */
    @Query("DELETE FROM products")
    suspend fun deleteAll()
    
    /**
     * 按分类删除商品
     */
    @Query("DELETE FROM products WHERE category = :category")
    suspend fun deleteByCategory(category: String)
    
    /**
     * 按价格范围查询
     */
    @Query("SELECT * FROM products WHERE price <= :maxPrice ORDER BY price")
    suspend fun getByMaxPrice(maxPrice: Double): List<Product>
    
    /**
     * 按价格范围查询（区间）
     */
    @Query("SELECT * FROM products WHERE price >= :minPrice AND price <= :maxPrice ORDER BY price")
    suspend fun getByPriceRange(minPrice: Double, maxPrice: Double): List<Product>
    
    /**
     * 获取最便宜的商品
     */
    @Query("SELECT * FROM products ORDER BY price ASC LIMIT :limit")
    suspend fun getCheapest(limit: Int = 5): List<Product>
    
    /**
     * 获取最贵的商品
     */
    @Query("SELECT * FROM products ORDER BY price DESC LIMIT :limit")
    suspend fun getMostExpensive(limit: Int = 5): List<Product>
    
    /**
     * 按分类获取最便宜的商品
     */
    @Query("SELECT * FROM products WHERE category = :category ORDER BY price ASC LIMIT :limit")
    suspend fun getCheapestByCategory(category: String, limit: Int = 5): List<Product>
    
    /**
     * 获取分类下的商品数量
     */
    @Query("SELECT COUNT(*) FROM products WHERE category = :category")
    suspend fun getCountByCategory(category: String): Int
    
    /**
     * 获取平均价格
     */
    @Query("SELECT AVG(price) FROM products")
    suspend fun getAveragePrice(): Double?
    
    /**
     * 按分类获取平均价格
     */
    @Query("SELECT AVG(price) FROM products WHERE category = :category")
    suspend fun getAveragePriceByCategory(category: String): Double?
}
