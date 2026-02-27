package com.example.voiceassistant.data

import androidx.room.*

/**
 * 长期记忆实体
 */
@Entity(tableName = "memories")
data class Memory(
    @PrimaryKey(autoGenerate = true)
    val id: Long = 0,
    
    @ColumnInfo(name = "content")
    val content: String,           // 记忆内容
    
    @ColumnInfo(name = "type")
    val type: String = "fact",     // 类型: fact(事实), preference(偏好), context(上下文)
    
    @ColumnInfo(name = "keywords")
    val keywords: String = "",     // 关键词，用于检索
    
    @ColumnInfo(name = "create_time")
    val createTime: Long = System.currentTimeMillis(),
    
    @ColumnInfo(name = "access_count")
    val accessCount: Int = 0,      // 访问次数
    
    @ColumnInfo(name = "last_access")
    val lastAccess: Long = System.currentTimeMillis()
)

/**
 * 记忆 DAO
 */
@Dao
interface MemoryDao {
    
    @Query("SELECT * FROM memories ORDER BY last_access DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 10): List<Memory>
    
    @Query("SELECT * FROM memories WHERE content LIKE '%' || :keyword || '%' OR keywords LIKE '%' || :keyword || '%' ORDER BY access_count DESC LIMIT :limit")
    suspend fun search(keyword: String, limit: Int = 5): List<Memory>
    
    @Query("SELECT * FROM memories WHERE type = :type ORDER BY last_access DESC LIMIT :limit")
    suspend fun getByType(type: String, limit: Int = 10): List<Memory>
    
    @Insert
    suspend fun insert(memory: Memory): Long
    
    @Update
    suspend fun update(memory: Memory)
    
    @Query("UPDATE memories SET access_count = access_count + 1, last_access = :time WHERE id = :id")
    suspend fun updateAccess(id: Long, time: Long = System.currentTimeMillis())
    
    @Query("DELETE FROM memories WHERE id = :id")
    suspend fun delete(id: Long)
    
    @Query("DELETE FROM memories")
    suspend fun deleteAll()
    
    @Query("SELECT COUNT(*) FROM memories")
    suspend fun getCount(): Int
}
