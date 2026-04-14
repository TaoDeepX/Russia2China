package com.translator.wechat.data

import com.translator.wechat.App
import com.translator.wechat.data.api.DeepSeekTranslator
import com.translator.wechat.data.api.Message
import com.translator.wechat.data.api.TranslationResult
import com.translator.wechat.data.db.ConversationEntity
import com.translator.wechat.data.db.TranslationEntity
import com.translator.wechat.util.PreferenceManager
import kotlinx.coroutines.flow.Flow

class TranslationRepository {

    private val translator = DeepSeekTranslator()
    private val dao = App.instance.database.translationDao()
    private val conversationDao = App.instance.database.conversationDao()
    private val prefs = PreferenceManager(App.instance)

    suspend fun translate(text: String, conversationId: Long = 0): TranslationResult {
        val apiKey = prefs.getApiKey()

        val contextMessages = if (conversationId > 0) {
            buildContextMessages(conversationId)
        } else {
            emptyList()
        }

        val result = translator.translateWithContext(text, apiKey, contextMessages)

        if (result is TranslationResult.Success) {
            val isRussian = text.any { it in '\u0400'..'\u04FF' }
            dao.insert(
                TranslationEntity(
                    conversationId = conversationId,
                    sourceText = text,
                    translatedText = result.text,
                    sourceLanguage = if (isRussian) "ru" else "zh",
                    targetLanguage = if (isRussian) "zh" else "ru"
                )
            )
            if (conversationId > 0) {
                conversationDao.touch(conversationId)
            }
        }

        return result
    }

    private suspend fun buildContextMessages(conversationId: Long): List<Message> {
        val history = dao.getByConversationList(conversationId)
        val messages = mutableListOf<Message>()
        for (entry in history.takeLast(20)) {
            messages.add(Message(role = "user", content = entry.sourceText))
            messages.add(Message(role = "assistant", content = entry.translatedText))
        }
        return messages
    }

    suspend fun createConversation(title: String = "新对话"): Long {
        return conversationDao.insert(ConversationEntity(title = title))
    }

    suspend fun renameConversation(id: Long, title: String) {
        conversationDao.updateTitle(id, title)
    }

    suspend fun deleteConversation(id: Long) {
        dao.deleteByConversation(id)
        conversationDao.deleteById(id)
    }

    fun getAllConversations(): Flow<List<ConversationEntity>> = conversationDao.getAllConversations()

    fun getConversationMessages(conversationId: Long): Flow<List<TranslationEntity>> =
        dao.getByConversation(conversationId)

    fun getAllTranslations(): Flow<List<TranslationEntity>> = dao.getAllTranslations()

    fun getFavorites(): Flow<List<TranslationEntity>> = dao.getFavorites()

    suspend fun toggleFavorite(id: Long, isFavorite: Boolean) = dao.updateFavorite(id, isFavorite)

    suspend fun delete(id: Long) = dao.deleteById(id)

    suspend fun clearHistory() = dao.clearNonFavorites()
}
