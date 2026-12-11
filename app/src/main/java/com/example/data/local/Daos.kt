package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface UserAccountDao {
    @Query("SELECT * FROM user_accounts ORDER BY isAdmin DESC, createdAt ASC")
    fun observeAllUsers(): Flow<List<UserAccountEntity>>

    @Query("SELECT * FROM user_accounts WHERE userId = :userId LIMIT 1")
    fun observeUser(userId: String): Flow<UserAccountEntity?>

    @Query("SELECT * FROM user_accounts WHERE userId = :userId LIMIT 1")
    suspend fun getUserById(userId: String): UserAccountEntity?

    @Query("SELECT COUNT(*) FROM user_accounts")
    suspend fun countUsers(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertUser(user: UserAccountEntity)

    @Query(
        "UPDATE user_accounts SET rpmLimit = :rpmLimit, rpdLimit = :rpdLimit, " +
            "dailyTokenLimit = :dailyTokenLimit, isBlocked = :isBlocked WHERE userId = :userId"
    )
    suspend fun updateUserLimits(
        userId: String,
        rpmLimit: Int,
        rpdLimit: Int,
        dailyTokenLimit: Int,
        isBlocked: Boolean
    )
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversations WHERE userId = :userId ORDER BY updatedAt DESC")
    fun observeConversationsForUser(userId: String): Flow<List<ConversationEntity>>

    @Query("SELECT * FROM conversations WHERE id = :conversationId AND userId = :userId LIMIT 1")
    fun observeConversation(conversationId: String, userId: String): Flow<ConversationEntity?>

    @Query("SELECT * FROM conversations WHERE id = :conversationId AND userId = :userId LIMIT 1")
    suspend fun getConversation(conversationId: String, userId: String): ConversationEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertConversation(conversation: ConversationEntity)

    @Update
    suspend fun updateConversation(conversation: ConversationEntity)

    @Query("DELETE FROM conversations WHERE id = :conversationId AND userId = :userId")
    suspend fun deleteConversation(conversationId: String, userId: String)
}

@Dao
interface MessageDao {
    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId AND userId = :userId " +
            "ORDER BY createdAt ASC"
    )
    fun observeMessages(conversationId: String, userId: String): Flow<List<MessageEntity>>

    @Query(
        "SELECT * FROM messages WHERE conversationId = :conversationId AND userId = :userId " +
            "ORDER BY createdAt ASC"
    )
    suspend fun getMessagesSnapshot(conversationId: String, userId: String): List<MessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMessage(message: MessageEntity)

    @Query("UPDATE messages SET pinned = :pinned WHERE id = :messageId AND userId = :userId")
    suspend fun setPinned(messageId: String, userId: String, pinned: Boolean)

    @Query("DELETE FROM messages WHERE conversationId = :conversationId AND userId = :userId")
    suspend fun deleteMessagesForConversation(conversationId: String, userId: String)
}

@Dao
interface GatewayDao {
    @Query("SELECT * FROM gateways ORDER BY priority ASC")
    fun observeGateways(): Flow<List<GatewayEntity>>

    @Query("SELECT * FROM gateways ORDER BY priority ASC")
    suspend fun getGatewaysSnapshot(): List<GatewayEntity>

    @Query("SELECT COUNT(*) FROM gateways")
    suspend fun countGateways(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGateway(gateway: GatewayEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertGateways(gateways: List<GatewayEntity>)

    @Query("UPDATE gateways SET enabled = :enabled WHERE id = :gatewayId")
    suspend fun setEnabled(gatewayId: String, enabled: Boolean)

    @Query("UPDATE gateways SET priority = :priority WHERE id = :gatewayId")
    suspend fun setPriority(gatewayId: String, priority: Int)

    @Query("UPDATE gateways SET cooldownUntilMs = :cooldownUntilMs, lastError = :lastError WHERE id = :gatewayId")
    suspend fun setCooldown(gatewayId: String, cooldownUntilMs: Long, lastError: String)

    @Query("UPDATE gateways SET simulateFailureMode = :mode WHERE id = :gatewayId")
    suspend fun setSimulateFailureMode(gatewayId: String, mode: String)

    @Query("DELETE FROM gateways WHERE id = :gatewayId")
    suspend fun deleteGateway(gatewayId: String)
}

@Dao
interface UsageLogDao {
    @Query("SELECT * FROM usage_logs WHERE userId = :userId ORDER BY createdAt DESC")
    fun observeUserLogs(userId: String): Flow<List<UsageLogEntity>>

    @Query("SELECT * FROM usage_logs ORDER BY createdAt DESC")
    fun observeAllLogs(): Flow<List<UsageLogEntity>>

    @Query("SELECT * FROM usage_logs WHERE userId = :userId AND createdAt >= :sinceMs ORDER BY createdAt DESC")
    suspend fun getUserLogsSince(userId: String, sinceMs: Long): List<UsageLogEntity>

    @Query("SELECT * FROM usage_logs WHERE gatewayId = :gatewayId AND createdAt >= :sinceMs ORDER BY createdAt DESC")
    suspend fun getGatewayLogsSince(gatewayId: String, sinceMs: Long): List<UsageLogEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertLog(log: UsageLogEntity)
}
