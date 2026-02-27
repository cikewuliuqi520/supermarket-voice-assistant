package com.example.voiceassistant.llm

import android.util.Log
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/**
 * 大模型服务 - 智谱 AI GLM-4-Flash
 * 用于增强语义理解能力
 */
object LLMService {
    
    private const val TAG = "LLMService"
    private const val API_URL = "https://open.bigmodel.cn/api/paas/v4/chat/completions"
    private const val API_KEY = "4dcec44d0fca40d2ba5426a1af7f58ef.Kxxw8a9Os8icPYaq"
    private const val MODEL = "glm-4-flash"
    
    // 系统提示词 - 定义助手角色
    private val SYSTEM_PROMPT = """
你是一个超市语音助手，帮助用户管理商品信息。你需要理解用户的意图并返回结构化的JSON响应。

支持的操作：
1. 录入商品：用户说"录入xxx多少钱"、"添加商品xxx"、"存入xxx"
2. 查询价格：用户说"xxx多少钱"、"查询xxx价格"、"xxx价格"
3. 修改价格：用户说"改价 密码xxx xxx改成多少钱"
4. 删除商品：用户说"删除xxx"
5. 统计查询：用户问"有多少商品"、"商品数量"、"当前有几个商品"
6. 列出商品：用户说"列出所有商品"、"有哪些商品"
7. 闲聊/确认：其他对话，如"是的"、"好的"、"谢谢"等

请严格按以下JSON格式返回（不要返回markdown，只返回纯JSON）：
{
  "action": "add|query|update|delete|count|list|chat",
  "product": "商品名称或null",
  "price": 数字或null,
  "spec": "规格或null",
  "category": "分类或null",
  "password": "密码或null",
  "reply": "回复用户的话"
}

示例：
用户："录入可乐3块5"
{"action":"add","product":"可乐","price":3.5,"spec":null,"category":"饮料","password":null,"reply":"好的，已录入可乐，价格3.5元"}

用户："农夫山泉多少钱"
{"action":"query","product":"农夫山泉","price":null,"spec":null,"category":null,"password":null,"reply":"正在查询农夫山泉的价格"}

用户："当前有几个商品"
{"action":"count","product":null,"price":null,"spec":null,"category":null,"password":null,"reply":"正在统计商品数量"}

用户："有哪些商品"
{"action":"list","product":null,"price":null,"spec":null,"category":null,"password":null,"reply":"正在获取商品列表"}

用户："是的"
{"action":"chat","product":null,"price":null,"spec":null,"category":null,"password":null,"reply":"好的，还有什么需要帮忙的吗？"}

用户："今天天气怎么样"
{"action":"chat","product":null,"price":null,"spec":null,"category":null,"password":null,"reply":"我是超市助手，主要帮您管理商品。您可以问我商品价格，或者录入新商品哦！"}
""".trimIndent()
    
    /**
     * 调用大模型解析用户输入
     */
    suspend fun parseUserInput(userInput: String): LLMResponse {
        return withContext(Dispatchers.IO) {
            try {
                val response = callAPI(userInput)
                parseResponse(response)
            } catch (e: Exception) {
                Log.e(TAG, "LLM调用失败", e)
                LLMResponse(
                    action = "error",
                    reply = "网络错误，请重试"
                )
            }
        }
    }
    
    /**
     * 调用智谱 API
     */
    private fun callAPI(userInput: String): String {
        val url = URL(API_URL)
        val conn = url.openConnection() as HttpURLConnection
        
        try {
            conn.requestMethod = "POST"
            conn.setRequestProperty("Content-Type", "application/json")
            conn.setRequestProperty("Authorization", "Bearer $API_KEY")
            conn.doOutput = true
            conn.connectTimeout = 10000
            conn.readTimeout = 30000
            
            // 构建请求体
            val messages = JSONArray().apply {
                put(JSONObject().apply {
                    put("role", "system")
                    put("content", SYSTEM_PROMPT)
                })
                put(JSONObject().apply {
                    put("role", "user")
                    put("content", userInput)
                })
            }
            
            val requestBody = JSONObject().apply {
                put("model", MODEL)
                put("messages", messages)
                put("temperature", 0.3)  // 低温度，更稳定的输出
                put("max_tokens", 500)
            }
            
            conn.outputStream.use { os ->
                os.write(requestBody.toString().toByteArray())
            }
            
            val responseCode = conn.responseCode
            Log.d(TAG, "API响应码: $responseCode")
            
            if (responseCode == 200) {
                return conn.inputStream.bufferedReader().readText()
            } else {
                val error = conn.errorStream?.bufferedReader()?.readText() ?: "未知错误"
                Log.e(TAG, "API错误: $error")
                throw Exception("API错误: $responseCode")
            }
        } finally {
            conn.disconnect()
        }
    }
    
    /**
     * 解析API响应
     */
    private fun parseResponse(response: String): LLMResponse {
        try {
            val json = JSONObject(response)
            val choices = json.getJSONArray("choices")
            val content = choices.getJSONObject(0)
                .getJSONObject("message")
                .getString("content")
            
            Log.d(TAG, "LLM返回: $content")
            
            // 解析返回的JSON
            val resultJson = JSONObject(content.trim())
            
            return LLMResponse(
                action = resultJson.optString("action", "chat"),
                product = resultJson.optString("product", null),
                price = if (resultJson.has("price") && !resultJson.isNull("price")) 
                    resultJson.optDouble("price") else null,
                spec = resultJson.optString("spec", null),
                category = resultJson.optString("category", null),
                password = resultJson.optString("password", null),
                reply = resultJson.optString("reply", "我没听懂，请再说一遍")
            )
        } catch (e: Exception) {
            Log.e(TAG, "解析响应失败", e)
            return LLMResponse(
                action = "error",
                reply = "理解失败，请重试"
            )
        }
    }
}

/**
 * LLM响应数据类
 */
data class LLMResponse(
    val action: String,        // add, query, update, delete, chat, error
    val product: String? = null,
    val price: Double? = null,
    val spec: String? = null,
    val category: String? = null,
    val password: String? = null,
    val reply: String
)
