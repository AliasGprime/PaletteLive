package io.github.aliasgprime.palettelive.data.store

import android.content.Context
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Upsert

/** Dernière réponse valide d'une source, déjà convertie en modèle de l'application (JSON). */
@Entity(tableName = "documents")
data class DocumentEntity(@PrimaryKey val key: String, val body: String, val fetchedAt: Long)

/** État de suivi d'un match : ce qui a déjà été annoncé. Survit à l'arrêt de l'application. */
@Entity(tableName = "tracked_games")
data class TrackedGameEntity(@PrimaryKey val gameId: Long, val state: String, val updatedAt: Long)

@Entity(tableName = "source_status")
data class SourceStatusEntity(
    @PrimaryKey val source: String,
    val lastSuccess: Long?,
    val lastFailure: Long?,
    val lastError: String?,
)

@Dao
interface AppDao {
    @Query("SELECT * FROM documents WHERE `key` = :key")
    suspend fun document(key: String): DocumentEntity?

    @Upsert
    suspend fun put(document: DocumentEntity)

    @Query("DELETE FROM documents WHERE fetchedAt < :before")
    suspend fun deleteDocumentsOlderThan(before: Long)

    @Query("SELECT * FROM tracked_games WHERE gameId = :gameId")
    suspend fun trackedGame(gameId: Long): TrackedGameEntity?

    @Upsert
    suspend fun put(game: TrackedGameEntity)

    @Query("DELETE FROM tracked_games WHERE gameId = :gameId")
    suspend fun deleteTrackedGame(gameId: Long)

    @Query("DELETE FROM tracked_games WHERE updatedAt < :before")
    suspend fun deleteTrackedGamesOlderThan(before: Long)

    @Query("SELECT * FROM source_status")
    suspend fun sourceStatuses(): List<SourceStatusEntity>

    @Upsert
    suspend fun put(status: SourceStatusEntity)
}

@Database(
    entities = [DocumentEntity::class, TrackedGameEntity::class, SourceStatusEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        fun open(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "palettelive.db").build()
    }
}
