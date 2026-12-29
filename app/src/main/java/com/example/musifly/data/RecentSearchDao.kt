package com.example.musifly.data

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "recent_searches")
data class RecentSearchEntity(
    @PrimaryKey val id: String,
    val kind: String,
    val query: String,
    val title: String,
    val artist: String,
    val sourceUrl: String,
    val artworkUrl: String,
    val platform: String,
    val durationMs: Long,
    val updatedAtMs: Long
)

@Entity(tableName = "search_lyric_index")
data class SearchLyricIndexEntity(
    @PrimaryKey val id: String,
    val title: String,
    val artist: String,
    val sourceUrl: String,
    val platform: String,
    val durationMs: Long,
    val tokens: String,
    val updatedAtMs: Long
)

@Dao
interface RecentSearchDao {
    @Upsert
    suspend fun indexLyrics(entry: SearchLyricIndexEntity)

    @Query("SELECT * FROM search_lyric_index WHERE tokens LIKE :pattern ORDER BY updatedAtMs DESC LIMIT 50")
    suspend fun findIndexedLyrics(pattern: String): List<SearchLyricIndexEntity>

    @Query("DELETE FROM search_lyric_index WHERE id NOT IN (SELECT id FROM search_lyric_index ORDER BY updatedAtMs DESC LIMIT 1000)")
    suspend fun trimLyricIndex()
    @Query("SELECT * FROM recent_searches WHERE kind = :kind ORDER BY updatedAtMs DESC LIMIT 50")
    fun observe(kind: String): Flow<List<RecentSearchEntity>>

    @Upsert
    suspend fun upsert(entry: RecentSearchEntity)

    @Query("DELETE FROM recent_searches WHERE kind = :kind")
    suspend fun clear(kind: String)

    @Query("DELETE FROM recent_searches WHERE kind = :kind AND id NOT IN (SELECT id FROM recent_searches WHERE kind = :kind ORDER BY updatedAtMs DESC LIMIT 50)")
    suspend fun trim(kind: String)
}
