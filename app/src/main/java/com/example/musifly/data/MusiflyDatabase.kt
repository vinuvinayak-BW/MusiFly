package com.example.musifly.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        SavedTrackEntity::class,
        PlaylistPlaybackSettings::class,
        LibraryTrackEntity::class,
        SmartPlaylistEntity::class,
        OfflineTrackEntity::class,
        UserPlaylistEntity::class,
        PlaylistCollaboratorEntity::class,
        PlaylistTrackEntity::class,
        SocialActivityEntity::class,
        JamSessionEntity::class,
        JamParticipantEntity::class,
        JamQueueItemEntity::class,
        ListeningHistoryEntity::class,
        ImportedPlaylistMetaEntity::class,
        ImportedPlaylistTrackEntity::class,
        RecentSearchEntity::class,
        SearchLyricIndexEntity::class,
        OfflineCachedTrackEntity::class
    ],
    version = 17,
    exportSchema = false
)
abstract class MusiflyDatabase : RoomDatabase() {
    abstract fun recentSearchDao(): RecentSearchDao
    abstract fun savedTrackDao(): SavedTrackDao
    abstract fun playlistPlaybackSettingsDao(): PlaylistPlaybackSettingsDao
    abstract fun libraryTrackDao(): LibraryTrackDao
    abstract fun smartPlaylistDao(): SmartPlaylistDao
    abstract fun offlineTrackDao(): OfflineTrackDao
    abstract fun offlineCacheDao(): OfflineCacheDao
    abstract fun socialPlaylistDao(): SocialPlaylistDao
    abstract fun playlistCollaboratorDao(): PlaylistCollaboratorDao
    abstract fun playlistTrackDao(): PlaylistTrackDao
    abstract fun socialActivityDao(): SocialActivityDao
    abstract fun jamDao(): JamDao
    abstract fun listeningHistoryDao(): ListeningHistoryDao
    abstract fun playlistEditDao(): PlaylistEditDao

    companion object {
        @Volatile private var instance: MusiflyDatabase? = null

        fun get(context: Context): MusiflyDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                MusiflyDatabase::class.java,
                "musifly.db"
            ).addMigrations(
                MIGRATION_1_2,
                MIGRATION_2_3,
                MIGRATION_3_4,
                MIGRATION_4_5,
                MIGRATION_5_6,
                MIGRATION_6_7,
                MIGRATION_7_8,
                MIGRATION_8_9,
                MIGRATION_9_10,
                MIGRATION_10_11,
                MIGRATION_11_12,
                MIGRATION_12_13,
                MIGRATION_13_14,
                MIGRATION_14_15,
                MIGRATION_15_16,
                MIGRATION_16_17
            ).build().also { instance = it }
        }

        private val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS playlist_playback_settings (playlistId TEXT NOT NULL, crossfadeSeconds INTEGER, equalizerPreset TEXT, PRIMARY KEY(playlistId))")
            }
        }

        private val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS library_tracks (trackId TEXT NOT NULL PRIMARY KEY, trackName TEXT NOT NULL, artistNames TEXT NOT NULL, releaseYear INTEGER, bpm REAL, lastPlayedEpochMs INTEGER NOT NULL, isLiked INTEGER NOT NULL, playlistIdsJson TEXT NOT NULL, playlistNamesJson TEXT NOT NULL, importedAtEpochMs INTEGER NOT NULL)")
                db.execSQL("CREATE TABLE IF NOT EXISTS smart_playlists (id TEXT NOT NULL PRIMARY KEY, name TEXT NOT NULL, rulesJson TEXT NOT NULL, updatedAtEpochMs INTEGER NOT NULL)")
            }
        }

        private val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS offline_tracks (fileName TEXT NOT NULL PRIMARY KEY, trackId TEXT NOT NULL, title TEXT NOT NULL, artist TEXT NOT NULL, remoteUrl TEXT NOT NULL, durationMs INTEGER NOT NULL, sizeBytes INTEGER NOT NULL, createdAtEpochMs INTEGER NOT NULL)")
                db.execSQL("CREATE UNIQUE INDEX IF NOT EXISTS index_offline_tracks_trackId ON offline_tracks(trackId)")
            }
        }

        private val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Rebuild smart_playlists so the new NOT NULL visibility column has no implicit
                // default, matching the schema Room generates from SmartPlaylistEntity.
                db.execSQL("CREATE TABLE IF NOT EXISTS `smart_playlists_new` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `rulesJson` TEXT NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, `visibility` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("INSERT INTO `smart_playlists_new` (`id`, `name`, `rulesJson`, `updatedAtEpochMs`, `visibility`) SELECT `id`, `name`, `rulesJson`, `updatedAtEpochMs`, 'PRIVATE' FROM `smart_playlists`")
                db.execSQL("DROP TABLE `smart_playlists`")
                db.execSQL("ALTER TABLE `smart_playlists_new` RENAME TO `smart_playlists`")

                db.execSQL("CREATE TABLE IF NOT EXISTS `user_playlists` (`id` TEXT NOT NULL, `name` TEXT NOT NULL, `description` TEXT NOT NULL, `ownerId` TEXT NOT NULL, `ownerName` TEXT NOT NULL, `visibility` TEXT NOT NULL, `updatedAtEpochMs` INTEGER NOT NULL, `version` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_collaborators` (`playlistId` TEXT NOT NULL, `userId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `role` TEXT NOT NULL, `status` TEXT NOT NULL, `invitedBy` TEXT, `joinedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `userId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_collaborators_userId` ON `playlist_collaborators` (`userId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_tracks` (`entryId` TEXT NOT NULL, `playlistId` TEXT NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `position` INTEGER NOT NULL, `addedByUserId` TEXT NOT NULL, `addedByName` TEXT NOT NULL, `addedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`entryId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_playlistId` ON `playlist_tracks` (`playlistId`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_tracks_trackId` ON `playlist_tracks` (`trackId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `social_activity` (`id` TEXT NOT NULL, `actorId` TEXT NOT NULL, `actorName` TEXT NOT NULL, `type` TEXT NOT NULL, `summary` TEXT NOT NULL, `playlistId` TEXT, `jamId` TEXT, `trackId` TEXT, `audience` TEXT NOT NULL, `shared` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_social_activity_createdAtEpochMs` ON `social_activity` (`createdAtEpochMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_social_activity_actorId` ON `social_activity` (`actorId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `jam_sessions` (`id` TEXT NOT NULL, `joinCode` TEXT NOT NULL, `title` TEXT NOT NULL, `hostId` TEXT NOT NULL, `hostName` TEXT NOT NULL, `playlistId` TEXT, `visibility` TEXT NOT NULL, `isActive` INTEGER NOT NULL, `createdAtEpochMs` INTEGER NOT NULL, `endedAtEpochMs` INTEGER, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_jam_sessions_joinCode` ON `jam_sessions` (`joinCode`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_jam_sessions_hostId` ON `jam_sessions` (`hostId`)")
                db.execSQL("CREATE TABLE IF NOT EXISTS `jam_participants` (`jamId` TEXT NOT NULL, `userId` TEXT NOT NULL, `displayName` TEXT NOT NULL, `role` TEXT NOT NULL, `isConnected` INTEGER NOT NULL, `joinedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`jamId`, `userId`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `jam_queue_items` (`entryId` TEXT NOT NULL, `jamId` TEXT NOT NULL, `trackId` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `streamUrl` TEXT NOT NULL, `position` INTEGER NOT NULL, `addedByUserId` TEXT NOT NULL, `addedByName` TEXT NOT NULL, `addedAtEpochMs` INTEGER NOT NULL, PRIMARY KEY(`entryId`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_jam_queue_items_jamId` ON `jam_queue_items` (`jamId`)")
            }
        }

        private val MIGRATION_5_6 = object : Migration(5, 6) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Platform badge for the unified library (Spotify, YouTube Music, Apple Music, local files).
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `sourcePlatform` TEXT NOT NULL DEFAULT 'LOCAL'")
            }
        }

        private val MIGRATION_6_7 = object : Migration(6, 7) {
            override fun migrate(db: SupportSQLiteDatabase) {
                // Explicit playlist ordering for imported/public playlist editing.
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `sortOrder` INTEGER NOT NULL DEFAULT 0")

                // Silently logged listening sessions powering achievements and recaps.
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `listening_history` (" +
                        "`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
                        "`trackId` TEXT NOT NULL, " +
                        "`trackTitle` TEXT NOT NULL, " +
                        "`artistName` TEXT NOT NULL, " +
                        "`albumArtUrl` TEXT NOT NULL, " +
                        "`playlistId` TEXT NOT NULL, " +
                        "`playlistName` TEXT NOT NULL, " +
                        "`listenedMs` INTEGER NOT NULL, " +
                        "`timestampMs` INTEGER NOT NULL)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_history_timestampMs` ON `listening_history` (`timestampMs`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_listening_history_trackId` ON `listening_history` (`trackId`)")

                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `imported_playlist_meta` (" +
                        "`playlistKey` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, " +
                        "`description` TEXT NOT NULL, " +
                        "`updatedAtEpochMs` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`playlistKey`))"
                )
            }
        }

        private val MIGRATION_7_8 = object : Migration(7, 8) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `sourceUrl` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_8_9 = object : Migration(8, 9) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `cachedStreamUrl` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `cachedStreamExpiryMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `cachedStreamProvider` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `cachedStreamSourcePageUrl` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `cachedStreamBitrate` INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE `library_tracks` ADD COLUMN `cachedStreamQuality` TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_9_10 = object : Migration(9, 10) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `imported_playlist_meta` ADD COLUMN `sourcePlatform` TEXT NOT NULL DEFAULT 'SPOTIFY'")
                db.execSQL("ALTER TABLE `imported_playlist_meta` ADD COLUMN `coverUrl` TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE `imported_playlist_meta` ADD COLUMN `createdAtEpochMs` INTEGER NOT NULL DEFAULT 0")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `imported_playlist_tracks` (" +
                        "`playlistKey` TEXT NOT NULL, `trackId` TEXT NOT NULL, `sortOrder` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`playlistKey`, `trackId`), " +
                        "FOREIGN KEY(`playlistKey`) REFERENCES `imported_playlist_meta`(`playlistKey`) ON UPDATE NO ACTION ON DELETE CASCADE, " +
                        "FOREIGN KEY(`trackId`) REFERENCES `library_tracks`(`trackId`) ON UPDATE NO ACTION ON DELETE CASCADE)"
                )
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_imported_playlist_tracks_playlistKey` ON `imported_playlist_tracks` (`playlistKey`)")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_imported_playlist_tracks_trackId` ON `imported_playlist_tracks` (`trackId`)")

                // Convert the previous JSON membership representation into explicit FK rows.
                db.query("SELECT trackId, playlistIdsJson, playlistNamesJson, sourcePlatform, sortOrder, importedAtEpochMs FROM library_tracks").use { cursor ->
                    val trackIdIndex = cursor.getColumnIndexOrThrow("trackId")
                    val idsIndex = cursor.getColumnIndexOrThrow("playlistIdsJson")
                    val namesIndex = cursor.getColumnIndexOrThrow("playlistNamesJson")
                    val sourceIndex = cursor.getColumnIndexOrThrow("sourcePlatform")
                    val orderIndex = cursor.getColumnIndexOrThrow("sortOrder")
                    val importedAtIndex = cursor.getColumnIndexOrThrow("importedAtEpochMs")
                    val gson = com.google.gson.Gson()
                    while (cursor.moveToNext()) {
                        val trackId = cursor.getString(trackIdIndex)
                        val keys = runCatching {
                            gson.fromJson(cursor.getString(idsIndex), Array<String>::class.java)?.toList().orEmpty()
                        }.getOrDefault(emptyList())
                        val names = runCatching {
                            gson.fromJson(cursor.getString(namesIndex), Array<String>::class.java)?.toList().orEmpty()
                        }.getOrDefault(emptyList())
                        keys.forEachIndexed { index, rawKey ->
                            val key = rawKey.trim()
                            if (key.isBlank()) return@forEachIndexed
                            val name = names.getOrNull(index)?.takeIf(String::isNotBlank) ?: "Imported playlist"
                            val createdAt = cursor.getLong(importedAtIndex)
                            val sourcePlatform = cursor.getString(sourceIndex)
                                .let { if (it == "LOCAL_FILE") "LOCAL_CSV" else it }
                            db.execSQL(
                                "INSERT OR IGNORE INTO `imported_playlist_meta` (`playlistKey`,`name`,`description`,`updatedAtEpochMs`,`sourcePlatform`,`coverUrl`,`createdAtEpochMs`) VALUES (?,?, '', ?, ?, '', ?)",
                                arrayOf(key, name, createdAt, sourcePlatform, createdAt)
                            )
                            db.execSQL(
                                "UPDATE `imported_playlist_meta` SET `sourcePlatform` = ?, `createdAtEpochMs` = CASE WHEN `createdAtEpochMs` = 0 THEN ? ELSE `createdAtEpochMs` END WHERE `playlistKey` = ?",
                                arrayOf(sourcePlatform, createdAt, key)
                            )
                            db.execSQL(
                                "INSERT OR IGNORE INTO `imported_playlist_tracks` (`playlistKey`,`trackId`,`sortOrder`) VALUES (?,?,?)",
                                arrayOf(key, trackId, cursor.getInt(orderIndex))
                            )
                        }
                    }
                }
            }
        }

        private val MIGRATION_10_11 = object : Migration(10, 11) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `track_cues` (`id` TEXT NOT NULL, `trackKey` TEXT NOT NULL, `timestampMs` INTEGER NOT NULL, `label` TEXT NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_track_cues_trackKey_timestampMs` ON `track_cues` (`trackKey`, `timestampMs`)")
            }
        }

        private val MIGRATION_11_12 = object : Migration(11, 12) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `private_mashups` (`id` TEXT NOT NULL, `mashupTitle` TEXT NOT NULL, `trackATitle` TEXT NOT NULL, `trackAArtist` TEXT NOT NULL, `trackAArtworkUrl` TEXT, `trackASourceUrl` TEXT NOT NULL, `trackAStreamUrl` TEXT NOT NULL DEFAULT '', `trackAStreamExpiryMs` INTEGER NOT NULL DEFAULT 0, `trackBTitle` TEXT NOT NULL, `trackBArtist` TEXT NOT NULL, `trackBArtworkUrl` TEXT, `trackBSourceUrl` TEXT NOT NULL, `trackBStreamUrl` TEXT NOT NULL DEFAULT '', `trackBStreamExpiryMs` INTEGER NOT NULL DEFAULT 0, `deckVolumeBalance` REAL NOT NULL, `deckBSpeed` REAL NOT NULL, `deckBStartOffsetMs` INTEGER NOT NULL, `eqBlendMode` TEXT NOT NULL, `isPrivate` INTEGER NOT NULL, `createdAt` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE INDEX IF NOT EXISTS `index_private_mashups_createdAt` ON `private_mashups` (`createdAt`)")
            }
        }

        private val MIGRATION_12_13 = object : Migration(12, 13) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `track_cues`")
            }
        }

        private val MIGRATION_16_17 = object : Migration(16, 17) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `offline_cached_tracks` (`cacheKey` TEXT NOT NULL PRIMARY KEY, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `artworkUrl` TEXT, `sourceUri` TEXT NOT NULL, `contentLength` INTEGER NOT NULL, `durationMs` INTEGER NOT NULL, `playCount` INTEGER NOT NULL, `lastPlayedAtMs` INTEGER NOT NULL)")
                db.execSQL("ALTER TABLE offline_tracks ADD COLUMN playCount INTEGER NOT NULL DEFAULT 0")
                db.execSQL("ALTER TABLE offline_tracks ADD COLUMN lastPlayedAtMs INTEGER NOT NULL DEFAULT 0")
            }
        }

        private val MIGRATION_15_16 = object : Migration(15, 16) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE library_tracks ADD COLUMN artworkUrl TEXT NOT NULL DEFAULT ''")
                db.execSQL("ALTER TABLE playlist_tracks ADD COLUMN artworkUrl TEXT NOT NULL DEFAULT ''")
            }
        }

        private val MIGRATION_14_15 = object : Migration(14, 15) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("CREATE TABLE IF NOT EXISTS `recent_searches` (`id` TEXT NOT NULL, `kind` TEXT NOT NULL, `query` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `sourceUrl` TEXT NOT NULL, `artworkUrl` TEXT NOT NULL, `platform` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
                db.execSQL("CREATE TABLE IF NOT EXISTS `search_lyric_index` (`id` TEXT NOT NULL, `title` TEXT NOT NULL, `artist` TEXT NOT NULL, `sourceUrl` TEXT NOT NULL, `platform` TEXT NOT NULL, `durationMs` INTEGER NOT NULL, `tokens` TEXT NOT NULL, `updatedAtMs` INTEGER NOT NULL, PRIMARY KEY(`id`))")
            }
        }

        private val MIGRATION_13_14 = object : Migration(13, 14) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("DROP TABLE IF EXISTS `private_mashups`")
            }
        }
    }
}
