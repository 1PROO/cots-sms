package dev.cots.sms.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

data class PkgCount(val pkg: String, val c: Int)

@Dao
interface MessageDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(m: Message): Long

    @Query(
        """
        SELECT * FROM messages
        WHERE (:pkg IS NULL OR pkg = :pkg)
          AND (:q = '' OR sender LIKE '%' || :q || '%' OR body LIKE '%' || :q || '%')
        ORDER BY pinned DESC, ts DESC
        LIMIT 600
        """
    )
    fun filtered(pkg: String?, q: String): Flow<List<Message>>

    @Query("SELECT * FROM messages ORDER BY pinned DESC, ts DESC LIMIT :limit")
    fun recent(limit: Int): Flow<List<Message>>

    @Query("SELECT * FROM messages WHERE groupKey = :key ORDER BY ts ASC LIMIT 500")
    fun thread(key: String): Flow<List<Message>>

    @Query("SELECT pkg, COUNT(*) AS c FROM messages GROUP BY pkg ORDER BY c DESC LIMIT 12")
    fun byPkg(): Flow<List<PkgCount>>

    @Query("SELECT COUNT(*) FROM messages WHERE isRead = 0")
    fun unread(): Flow<Int>

    @Query("UPDATE messages SET isRead = 1 WHERE groupKey = :key")
    suspend fun readThread(key: String)

    @Query("UPDATE messages SET pinned = :p WHERE id = :id")
    suspend fun pin(id: Long, p: Boolean)

    @Query("DELETE FROM messages WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("DELETE FROM messages WHERE pkg = :pkg")
    suspend fun deletePkg(pkg: String)

    @Query("DELETE FROM messages")
    suspend fun wipe()
}
