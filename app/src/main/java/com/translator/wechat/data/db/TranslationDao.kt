package com.translator.wechat.data.db

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TranslationDao {

    @Insert
    suspend fun insert(translation: TranslationEntity)

    @Query("SELECT * FROM translations ORDER BY timestamp DESC")
    fun getAllTranslations(): Flow<List<TranslationEntity>>

    @Query("SELECT * FROM translations WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    fun getByConversation(conversationId: Long): Flow<List<TranslationEntity>>

    @Query("SELECT * FROM translations WHERE conversationId = :conversationId ORDER BY timestamp ASC")
    suspend fun getByConversationList(conversationId: Long): List<TranslationEntity>

    @Query("SELECT * FROM translations WHERE isFavorite = 1 ORDER BY timestamp DESC")
    fun getFavorites(): Flow<List<TranslationEntity>>

    @Query("UPDATE translations SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun updateFavorite(id: Long, isFavorite: Boolean)

    @Query("DELETE FROM translations WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM translations WHERE conversationId = :conversationId")
    suspend fun deleteByConversation(conversationId: Long)

    @Query("DELETE FROM translations WHERE isFavorite = 0")
    suspend fun clearNonFavorites()
}
