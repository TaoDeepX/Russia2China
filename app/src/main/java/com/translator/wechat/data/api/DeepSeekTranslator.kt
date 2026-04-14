package com.translator.wechat.data.api

import com.google.gson.Gson
import com.google.gson.annotations.SerializedName
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.concurrent.TimeUnit

class DeepSeekTranslator {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(30, TimeUnit.SECONDS)
        .build()

    private val gson = Gson()

    private val systemPrompt = """你是一个专业的俄中翻译器。请严格遵循以下规则：
1. 如果输入是俄语，翻译成中文
2. 如果输入是中文，翻译成俄语
3. 如果输入包含两种语言，根据主要语言翻译到另一种
4. 只输出翻译结果，不要添加任何解释、注释或额外内容
5. 保持原文的语气和格式
6. 对于专业术语，尽量使用对应领域的标准译法
7. 如果提供了上下文对话记录，请结合上下文进行更准确的翻译"""

    suspend fun translate(text: String, apiKey: String): TranslationResult {
        return translateWithContext(text, apiKey, emptyList())
    }

    suspend fun translateWithContext(
        text: String,
        apiKey: String,
        contextMessages: List<Message>
    ): TranslationResult = withContext(Dispatchers.IO) {
        if (apiKey.isBlank()) {
            return@withContext TranslationResult.Error("API Key 未配置")
        }
        if (text.isBlank()) {
            return@withContext TranslationResult.Error("输入内容为空")
        }

        val messages = mutableListOf(Message(role = "system", content = systemPrompt))
        messages.addAll(contextMessages)
        messages.add(Message(role = "user", content = text))

        val requestBody = ChatRequest(
            model = "deepseek-chat",
            messages = messages,
            temperature = 0.3,
            maxTokens = 2048
        )

        val jsonBody = gson.toJson(requestBody)
        val request = Request.Builder()
            .url(API_URL)
            .addHeader("Authorization", "Bearer $apiKey")
            .addHeader("Content-Type", "application/json")
            .post(jsonBody.toRequestBody("application/json".toMediaType()))
            .build()

        try {
            val response = client.newCall(request).execute()
            val body = response.body?.string()

            if (!response.isSuccessful) {
                val errorMsg = when (response.code) {
                    401 -> "API Key 无效，请检查设置"
                    429 -> "请求频率过高，请稍后再试"
                    500, 502, 503 -> "DeepSeek 服务暂时不可用"
                    else -> "请求失败 (${response.code})"
                }
                return@withContext TranslationResult.Error(errorMsg)
            }

            val chatResponse = gson.fromJson(body, ChatResponse::class.java)
            val translatedText = chatResponse.choices.firstOrNull()?.message?.content?.trim()

            if (translatedText.isNullOrBlank()) {
                TranslationResult.Error("翻译结果为空")
            } else {
                TranslationResult.Success(translatedText)
            }
        } catch (e: Exception) {
            TranslationResult.Error("网络错误: ${e.localizedMessage ?: "未知错误"}")
        }
    }

    companion object {
        private const val API_URL = "https://api.deepseek.com/v1/chat/completions"
    }
}

sealed class TranslationResult {
    data class Success(val text: String) : TranslationResult()
    data class Error(val message: String) : TranslationResult()
}

data class ChatRequest(
    val model: String,
    val messages: List<Message>,
    val temperature: Double,
    @SerializedName("max_tokens") val maxTokens: Int
)

data class Message(
    val role: String,
    val content: String
)

data class ChatResponse(
    val choices: List<Choice>
)

data class Choice(
    val message: Message
)
