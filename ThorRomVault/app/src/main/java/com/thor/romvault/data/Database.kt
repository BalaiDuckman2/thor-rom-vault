package com.thor.romvault.data

import android.content.Context
import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Database
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.Transaction
import androidx.room.TypeConverter
import androidx.room.TypeConverters
import androidx.room.Update
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import kotlinx.coroutines.flow.Flow
import kotlinx.serialization.builtins.ListSerializer
import kotlinx.serialization.builtins.serializer
import kotlinx.serialization.json.Json

// ---------------------------------------------------------------- Entités

enum class SourceType { MANIFEST, HOMEBREW_HUB }

@Entity(tableName = "sources", indices = [Index(value = ["url"], unique = true)])
data class SourceEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val url: String,
    val type: SourceType = SourceType.MANIFEST,
    val builtIn: Boolean = false,
    val enabled: Boolean = true,
    val itemCount: Int = 0,
    val lastRefresh: Long = 0,
    val lastError: String? = null,
)

@Entity(
    tableName = "games",
    indices = [Index("sourceId"), Index("platform"), Index("titleKey")],
)
data class GameEntity(
    /** "<sourceId>:<hash>" — stable entre deux rafraîchissements. */
    @PrimaryKey val id: String,
    val sourceId: Long,
    val title: String,
    val titleKey: String,
    val platform: String,
    val uris: List<String>,
    val fileName: String,
    val sizeBytes: Long,
    val sizeLabel: String?,
    val uploadDate: Long,
    val sha1: String?,
    val coverUrl: String?,
    val description: String?,
    /** Note de la communauté (0-5), si le manifeste la fournit. */
    val rating: Float? = null,
    /** Nombre de votes : sert d'indicateur de popularité. */
    @ColumnInfo(defaultValue = "0") val ratingCount: Int = 0,
    val genre: String? = null,
    @ColumnInfo(defaultValue = "0") val year: Int = 0,
)

enum class DownloadStatus {
    QUEUED, DOWNLOADING, VERIFYING, EXTRACTING, PAUSED, COMPLETED, FAILED, CANCELLED;

    val isActive get() = this == DOWNLOADING || this == VERIFYING || this == EXTRACTING
    val isFinished get() = this == COMPLETED || this == FAILED || this == CANCELLED
}

@Entity(tableName = "downloads", indices = [Index("status"), Index("gameId")])
data class DownloadEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val gameId: String,
    val title: String,
    val platform: String,
    /** URLs miroirs : essayées dans l'ordre en cas d'erreur HTTP. */
    val urls: List<String>,
    val fileName: String,
    val sha1: String?,
    val coverUrl: String?,
    val totalBytes: Long,
    val downloadedBytes: Long = 0,
    /** Avancement 0..1 de la phase de vérification / extraction. */
    val phaseProgress: Float = 0f,
    val status: DownloadStatus = DownloadStatus.QUEUED,
    val error: String? = null,
    val attempts: Int = 0,
    val createdAt: Long = System.currentTimeMillis(),
    val finishedAt: Long = 0,
    val installedPath: String? = null,
)

/** Jeux présents sur la console, dans <ROMs>/<dossier de la plateforme>/ (cache du scan SAF). */
@Entity(tableName = "installed", primaryKeys = ["platform", "nameKey"])
data class InstalledEntity(
    val platform: String,
    val nameKey: String,
    /** Nom du fichier (ou du dossier, pour un jeu multi-fichiers). */
    val displayName: String,
    /** Dossier relatif au dossier ROMs, ex. "ps2" ou "Sony/PS2". */
    val folder: String,
    /** Id SAF du document, pour la suppression. */
    val documentId: String,
    val sizeBytes: Long,
    val lastModified: Long,
    val isDirectory: Boolean,
)

// ---------------------------------------------------------------- Converters

class Converters {
    private val listSer = ListSerializer(String.serializer())

    @TypeConverter fun fromList(v: List<String>): String = Json.encodeToString(listSer, v)
    @TypeConverter fun toList(v: String): List<String> = runCatching { Json.decodeFromString(listSer, v) }.getOrDefault(emptyList())
    @TypeConverter fun fromSourceType(v: SourceType): String = v.name
    @TypeConverter fun toSourceType(v: String): SourceType = SourceType.valueOf(v)
    @TypeConverter fun fromStatus(v: DownloadStatus): String = v.name
    @TypeConverter fun toStatus(v: String): DownloadStatus = DownloadStatus.valueOf(v)
}

// ---------------------------------------------------------------- DAOs

@Dao
interface SourceDao {
    @Query("SELECT * FROM sources ORDER BY builtIn DESC, name COLLATE NOCASE")
    fun observeAll(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources WHERE enabled = 1")
    suspend fun enabled(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun get(id: Long): SourceEntity?

    @Query("SELECT * FROM sources WHERE url = :url")
    suspend fun byUrl(url: String): SourceEntity?

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(source: SourceEntity): Long

    @Update
    suspend fun update(source: SourceEntity)

    @Query("DELETE FROM sources WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface GameDao {
    @Query("SELECT * FROM games")
    fun observeAll(): Flow<List<GameEntity>>

    @Query("SELECT * FROM games WHERE id IN (:ids)")
    suspend fun byIds(ids: List<String>): List<GameEntity>

    @Query("DELETE FROM games WHERE sourceId = :sourceId")
    suspend fun deleteForSource(sourceId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(games: List<GameEntity>)

    @Transaction
    suspend fun replaceForSource(sourceId: Long, games: List<GameEntity>) {
        deleteForSource(sourceId)
        games.chunked(500).forEach { insertAll(it) }
    }
}

@Dao
interface DownloadDao {
    @Query("SELECT * FROM downloads ORDER BY CASE WHEN status IN ('COMPLETED','FAILED','CANCELLED') THEN 1 ELSE 0 END, createdAt")
    fun observeAll(): Flow<List<DownloadEntity>>

    @Query("SELECT * FROM downloads WHERE id = :id")
    suspend fun get(id: Long): DownloadEntity?

    @Query("SELECT status FROM downloads WHERE id = :id")
    suspend fun status(id: Long): DownloadStatus?

    /** Le prochain élément à traiter ; un élément "actif" orphelin (process tué) est repris en premier. */
    @Query("SELECT * FROM downloads WHERE status IN ('DOWNLOADING','VERIFYING','EXTRACTING','QUEUED') ORDER BY CASE WHEN status = 'QUEUED' THEN 1 ELSE 0 END, createdAt LIMIT 1")
    suspend fun next(): DownloadEntity?

    @Query("SELECT * FROM downloads WHERE status IN ('QUEUED','DOWNLOADING','VERIFYING','EXTRACTING','PAUSED')")
    suspend fun pending(): List<DownloadEntity>

    @Query("SELECT COUNT(*) FROM downloads WHERE gameId = :gameId AND status IN ('QUEUED','DOWNLOADING','VERIFYING','EXTRACTING','PAUSED')")
    suspend fun pendingCountFor(gameId: String): Int

    @Insert
    suspend fun insert(d: DownloadEntity): Long

    @Update
    suspend fun update(d: DownloadEntity)

    @Query("UPDATE downloads SET downloadedBytes = :done, totalBytes = :total WHERE id = :id")
    suspend fun progress(id: Long, done: Long, total: Long)

    @Query("UPDATE downloads SET phaseProgress = :p WHERE id = :id")
    suspend fun phaseProgress(id: Long, p: Float)

    @Query("UPDATE downloads SET status = :status, error = :error WHERE id = :id")
    suspend fun setStatus(id: Long, status: DownloadStatus, error: String? = null)

    @Query("DELETE FROM downloads WHERE status IN ('COMPLETED','FAILED','CANCELLED')")
    suspend fun clearFinished()
}

@Dao
interface InstalledDao {
    @Query("SELECT * FROM installed")
    fun observeAll(): Flow<List<InstalledEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(items: List<InstalledEntity>)

    @Query("DELETE FROM installed")
    suspend fun clear()

    @Query("DELETE FROM installed WHERE platform = :platform AND nameKey = :nameKey")
    suspend fun delete(platform: String, nameKey: String)

    @Transaction
    suspend fun replaceAll(items: List<InstalledEntity>) {
        clear()
        items.chunked(500).forEach { insertAll(it) }
    }
}

// ---------------------------------------------------------------- Database

/** v2 : la table "installed" (simple cache du scan) gagne dossier, id SAF, taille et date. On la recrée. */
/** v4 : index local des notes LaunchBox (téléchargé depuis l'app). */
val MIGRATION_3_4 = object : Migration(3, 4) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `ratings` (`lbPlatform` TEXT NOT NULL, `titleKey` TEXT NOT NULL, " +
                "`rating` REAL NOT NULL, `votes` INTEGER NOT NULL, `genre` TEXT, `year` INTEGER NOT NULL, " +
                "PRIMARY KEY(`lbPlatform`, `titleKey`))"
        )
    }
}

/** v3 : note, votes, genre et année des jeux. Les sources seront rafraîchies au démarrage pour les remplir. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("ALTER TABLE `games` ADD COLUMN `rating` REAL")
        db.execSQL("ALTER TABLE `games` ADD COLUMN `ratingCount` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("ALTER TABLE `games` ADD COLUMN `genre` TEXT")
        db.execSQL("ALTER TABLE `games` ADD COLUMN `year` INTEGER NOT NULL DEFAULT 0")
        db.execSQL("UPDATE `sources` SET `lastRefresh` = 0")
    }
}

val MIGRATION_1_2 = object : Migration(1, 2) {
    override fun migrate(db: SupportSQLiteDatabase) {
        db.execSQL("DROP TABLE IF EXISTS `installed`")
        db.execSQL(
            "CREATE TABLE IF NOT EXISTS `installed` (`platform` TEXT NOT NULL, `nameKey` TEXT NOT NULL, " +
                "`displayName` TEXT NOT NULL, `folder` TEXT NOT NULL, `documentId` TEXT NOT NULL, " +
                "`sizeBytes` INTEGER NOT NULL, `lastModified` INTEGER NOT NULL, `isDirectory` INTEGER NOT NULL, " +
                "PRIMARY KEY(`platform`, `nameKey`))"
        )
    }
}

@Database(
    entities = [SourceEntity::class, GameEntity::class, DownloadEntity::class, InstalledEntity::class, RatingEntity::class],
    version = 4,
    exportSchema = true,
)
@TypeConverters(Converters::class)
abstract class AppDatabase : RoomDatabase() {
    abstract fun sources(): SourceDao
    abstract fun games(): GameDao
    abstract fun downloads(): DownloadDao
    abstract fun installed(): InstalledDao
    abstract fun ratings(): RatingDao

    companion object {
        fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, "romvault.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
