package com.qingji.todo.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface TodoDao {

    @Query(
        """
        SELECT * FROM todos
        ORDER BY
            isCompleted ASC,
            CASE WHEN isCompleted = 0 AND dueAtMillis IS NOT NULL THEN 0 ELSE 1 END ASC,
            CASE WHEN isCompleted = 0 THEN dueAtMillis END ASC,
            CASE WHEN isCompleted = 0 THEN createdAtMillis END DESC,
            completedAtMillis DESC
        """
    )
    fun observeAll(): Flow<List<TodoItem>>

    @Query(
        """
        SELECT * FROM todos
        ORDER BY
            isCompleted ASC,
            CASE WHEN isCompleted = 0 AND dueAtMillis IS NOT NULL THEN 0 ELSE 1 END ASC,
            CASE WHEN isCompleted = 0 THEN dueAtMillis END ASC,
            CASE WHEN isCompleted = 0 THEN createdAtMillis END DESC,
            completedAtMillis DESC
        """
    )
    suspend fun getAllSync(): List<TodoItem>

    @Query("SELECT * FROM todos WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): TodoItem?

    @Query("SELECT * FROM todos WHERE isCompleted = 0 AND reminderEnabled = 1 AND dueAtMillis IS NOT NULL")
    suspend fun getPendingWithReminders(): List<TodoItem>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(item: TodoItem): Long

    @Update
    suspend fun update(item: TodoItem)

    @Query("DELETE FROM todos WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM todos WHERE isCompleted = 1")
    suspend fun deleteCompleted()
}
