package com.techradar.app.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ItemEntity::class,
        TranslationEntity::class,
        TranslationCacheEntity::class,
        SourceEntity::class,
        TopicEntity::class,
        OfferEntity::class,
        SyncLogEntity::class,
        NotificationLogEntity::class,
        CompanyEntity::class,
        ArticleContentEntity::class,
    ],
    version = 5,
    exportSchema = true,
)
abstract class TechRadarDatabase : RoomDatabase() {

    abstract fun items(): ItemDao
    abstract fun translations(): TranslationDao
    abstract fun sources(): SourceDao
    abstract fun topics(): TopicDao
    abstract fun offers(): OfferDao
    abstract fun syncLog(): SyncLogDao
    abstract fun notifications(): NotificationLogDao
    abstract fun companies(): CompanyDao
    abstract fun articles(): ArticleContentDao

    companion object {
        /** Adds the company index without touching the reader's items or favourites. */
        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `companies` (`id` TEXT NOT NULL, " +
                        "`name` TEXT NOT NULL, `mentions` INTEGER NOT NULL, " +
                        "`firstSeenAt` INTEGER NOT NULL, `lastSeenAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`id`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_companies_mentions` ON `companies` (`mentions`)",
                )
            }
        }

        /** Indexes the feed sort order so the first screen does not re-sort the table. */
        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_items_importance` ON `items` (`importance`)",
                )
            }
        }

        /** Adds the article cache and per-source conditional-GET validators. */
        val MIGRATION_3_4 = object : Migration(3, 4) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE `sources` ADD COLUMN `etag` TEXT")
                db.execSQL("ALTER TABLE `sources` ADD COLUMN `lastModified` TEXT")
                db.execSQL(
                    "CREATE TABLE IF NOT EXISTS `article_content` (" +
                        "`itemId` TEXT NOT NULL, `text` TEXT NOT NULL, `imageUrl` TEXT, " +
                        "`wordCount` INTEGER NOT NULL, `fetchedAt` INTEGER NOT NULL, " +
                        "PRIMARY KEY(`itemId`))",
                )
                db.execSQL(
                    "CREATE INDEX IF NOT EXISTS `index_article_content_fetchedAt` " +
                        "ON `article_content` (`fetchedAt`)",
                )
            }
        }

        /** Adds the ordered text/image blocks used by the multi-image reader. */
        val MIGRATION_4_5 = object : Migration(4, 5) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    "ALTER TABLE `article_content` ADD COLUMN `blocksJson` TEXT NOT NULL DEFAULT ''",
                )
            }
        }

        fun build(context: Context): TechRadarDatabase =
            Room.databaseBuilder(context, TechRadarDatabase::class.java, "techradar.db")
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4, MIGRATION_4_5)
                .fallbackToDestructiveMigration(dropAllTables = true)
                .build()
    }
}
