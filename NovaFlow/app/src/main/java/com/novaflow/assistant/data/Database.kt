package com.novaflow.assistant.data

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Delete
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "notes")
data class Note(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val body: String,
    val folder: String = "General",
    val updatedAt: Long = System.currentTimeMillis(),
)

@Entity(tableName = "tasks")
data class Task(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val priority: Int = 1, // 0 low, 1 normal, 2 high
    val dueAt: Long? = null,
    val done: Boolean = false,
    val study: Boolean = false,
    val daily: Boolean = false,
    val latitude: Double? = null,
    val longitude: Double? = null,
)

@Entity(tableName = "history")
data class History(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val input: String,
    val reply: String,
    val success: Boolean,
    val isChat: Boolean,
    val at: Long = System.currentTimeMillis(),
)

/** A preference the user explicitly saved. kind: "Favorite app", "Music", "Common command", "Other". */
@Entity(tableName = "memory")
data class Memory(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val kind: String,
    val value: String,
)

/** Routines double as personal shortcuts: say the name to run the steps (one command per line). */
@Entity(tableName = "routines")
data class Routine(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val steps: String,
)

data class Frequent(val input: String, val uses: Int)

@Dao
interface NovaDao {
    @Query("SELECT * FROM notes ORDER BY updatedAt DESC") fun notes(): Flow<List<Note>>
    @Query("SELECT * FROM notes WHERE title LIKE '%' || :q || '%' OR body LIKE '%' || :q || '%' OR folder LIKE '%' || :q || '%' ORDER BY updatedAt DESC LIMIT 50")
    suspend fun searchNotes(q: String): List<Note>
    @Upsert suspend fun save(note: Note)
    @Delete suspend fun delete(note: Note)

    @Query("SELECT * FROM tasks ORDER BY done, priority DESC, dueAt IS NULL, dueAt") fun tasks(): Flow<List<Task>>
    @Query("SELECT * FROM tasks WHERE done = 0") suspend fun openTasks(): List<Task>
    @Query("SELECT * FROM tasks WHERE title LIKE '%' || :q || '%' LIMIT 50") suspend fun searchTasks(q: String): List<Task>
    @Query("SELECT * FROM tasks WHERE id = :id") suspend fun task(id: Long): Task?
    @androidx.room.Insert suspend fun insert(task: Task): Long
    @androidx.room.Update suspend fun update(task: Task)
    @Delete suspend fun delete(task: Task)

    @Query("SELECT * FROM history ORDER BY at DESC LIMIT 500") fun history(): Flow<List<History>>
    @Query("SELECT * FROM history WHERE input LIKE '%' || :q || '%' OR reply LIKE '%' || :q || '%' ORDER BY at DESC LIMIT 50")
    suspend fun searchHistory(q: String): List<History>
    @Query("SELECT * FROM history WHERE isChat = 1 ORDER BY at DESC LIMIT :n") suspend fun recentChat(n: Int): List<History>
    @Query("SELECT input, COUNT(*) AS uses FROM history WHERE success = 1 AND isChat = 0 GROUP BY input ORDER BY uses DESC LIMIT 5")
    fun frequent(): Flow<List<Frequent>>
    @androidx.room.Insert suspend fun insert(history: History)
    @Delete suspend fun delete(history: History)
    @Query("DELETE FROM history") suspend fun clearHistory()

    @Query("SELECT * FROM memory ORDER BY kind, value") fun memories(): Flow<List<Memory>>
    @Query("SELECT * FROM memory") suspend fun memoryList(): List<Memory>
    @Upsert suspend fun save(memory: Memory)
    @Delete suspend fun delete(memory: Memory)

    @Query("SELECT * FROM routines ORDER BY name") fun routines(): Flow<List<Routine>>
    @Query("SELECT * FROM routines") suspend fun routineList(): List<Routine>
    @Upsert suspend fun save(routine: Routine)
    @Delete suspend fun delete(routine: Routine)
}

@Database(entities = [Note::class, Task::class, History::class, Memory::class, Routine::class], version = 1, exportSchema = false)
abstract class NovaDatabase : RoomDatabase() {
    abstract fun dao(): NovaDao

    companion object {
        @Volatile private var instance: NovaDatabase? = null
        fun get(context: Context): NovaDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(context.applicationContext, NovaDatabase::class.java, "nova.db")
                .build().also { instance = it }
        }
    }
}
