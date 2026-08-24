package com.buct.schedule.data

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface TermDao {
    @Query("SELECT * FROM terms ORDER BY startMondayEpochDay DESC")
    fun observeAll(): Flow<List<TermEntity>>

    @Query("SELECT * FROM terms ORDER BY startMondayEpochDay DESC")
    suspend fun all(): List<TermEntity>

    @Query("SELECT * FROM terms WHERE id = :id LIMIT 1")
    fun observeById(id: Long): Flow<TermEntity?>

    @Query("SELECT * FROM terms WHERE id = :id LIMIT 1")
    suspend fun byId(id: Long): TermEntity?

    @Query("SELECT * FROM terms WHERE xnm = :xnm AND xqm = :xqm LIMIT 1")
    suspend fun findByCodes(xnm: String, xqm: String): TermEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(term: TermEntity): Long

    @Query("DELETE FROM terms WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface CourseDao {
    @Query("SELECT * FROM courses WHERE termId = :termId")
    fun observeByTerm(termId: Long): Flow<List<CourseEntity>>

    @Query("SELECT * FROM courses WHERE termId = :termId")
    suspend fun byTerm(termId: Long): List<CourseEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(course: CourseEntity): Long

    @Query("DELETE FROM courses WHERE termId = :termId")
    suspend fun deleteByTerm(termId: Long)

    @Query("DELETE FROM courses WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface SessionDao {
    @Query(
        "SELECT s.* FROM sessions s INNER JOIN courses c ON s.courseId = c.id " +
            "WHERE c.termId = :termId",
    )
    fun observeByTerm(termId: Long): Flow<List<SessionEntity>>

    @Query(
        "SELECT s.* FROM sessions s INNER JOIN courses c ON s.courseId = c.id " +
            "WHERE c.termId = :termId",
    )
    suspend fun byTerm(termId: Long): List<SessionEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(session: SessionEntity): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(sessions: List<SessionEntity>)

    @Query("DELETE FROM sessions WHERE courseId IN (SELECT id FROM courses WHERE termId = :termId)")
    suspend fun deleteByTerm(termId: Long)
}
