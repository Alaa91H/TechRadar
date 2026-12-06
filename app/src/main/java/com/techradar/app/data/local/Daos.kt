package com.techradar.app.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

private const val ITEM_PROJECTION = """
    SELECT i.*, t.title AS trTitle, t.summary AS trSummary, t.provider AS trProvider
    FROM items i
    LEFT JOIN translations t ON t.itemId = i.id AND t.language = :language
"""

private const val TOPIC_FILTER = """
    (:topic = '' OR i.primaryTopic = :topic OR ',' || i.topics || ',' LIKE '%,' || :topic || ',%')
"""

private const val COMPANY_FILTER = """
    (:company = '' OR ',' || i.tags || ',' LIKE '%,' || :company || ',%')
"""

/** Everything a reader can match: headline, summary, tags, outlet and translation. */
private const val SEARCH_HAYSTACK = """
    lower(i.title || ' ' || COALESCE(i.summary, '') || ' ' || i.tags || ' ' || i.sourceName ||
          ' ' || COALESCE(t.title, '') || ' ' || COALESCE(t.summary, ''))
"""

/** All query words must appear, so "android 16" no longer matches every Android story. */
private const val SEARCH_FILTER = """
    AND (:search = '' OR (
        instr($SEARCH_HAYSTACK, :term1) > 0
        AND (:term2 = '' OR instr($SEARCH_HAYSTACK, :term2) > 0)
        AND (:term3 = '' OR instr($SEARCH_HAYSTACK, :term3) > 0)
        AND (:term4 = '' OR instr($SEARCH_HAYSTACK, :term4) > 0)
    ))
"""

/** Exact/prefix title hits and term coverage decide relevance before recency. */
private const val SEARCH_SCORE = """
    (CASE WHEN :search != '' AND lower(i.title) = :search THEN 3 ELSE 0 END
     + CASE WHEN :search != '' AND instr(lower(i.title), :search) = 1 THEN 2 ELSE 0 END
     + CASE WHEN :search != '' AND instr(lower(i.title), :search) > 0 THEN 1 ELSE 0 END
     + CASE WHEN :search != '' AND instr(lower(COALESCE(i.summary, '')), :search) > 0 THEN 1 ELSE 0 END
     + CASE WHEN :term1 != '' AND instr(lower(i.title), :term1) > 0 THEN 1 ELSE 0 END
     + CASE WHEN :term2 != '' AND instr(lower(i.title), :term2) > 0 THEN 1 ELSE 0 END
     + CASE WHEN :term3 != '' AND instr(lower(i.title), :term3) > 0 THEN 1 ELSE 0 END
     + CASE WHEN :term4 != '' AND instr(lower(i.title), :term4) > 0 THEN 1 ELSE 0 END)
"""

@Dao
interface ItemDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(items: List<ItemEntity>): List<Long>

    @Query(
        """
        $ITEM_PROJECTION
        WHERE (:favoritesOnly = 0 OR i.favorite = 1)
          AND $TOPIC_FILTER AND $COMPANY_FILTER
          $SEARCH_FILTER
        ORDER BY $SEARCH_SCORE DESC, i.importance DESC, i.publishedAt DESC
        LIMIT :limit
        """,
    )
    fun feedByImportance(
        topic: String,
        company: String,
        search: String,
        term1: String,
        term2: String,
        term3: String,
        term4: String,
        favoritesOnly: Boolean,
        language: String,
        limit: Int,
    ): Flow<List<ItemRow>>

    @Query(
        """
        $ITEM_PROJECTION
        WHERE (:favoritesOnly = 0 OR i.favorite = 1)
          AND $TOPIC_FILTER AND $COMPANY_FILTER
          $SEARCH_FILTER
        ORDER BY $SEARCH_SCORE DESC, i.publishedAt DESC
        LIMIT :limit
        """,
    )
    fun feedByDate(
        topic: String,
        company: String,
        search: String,
        term1: String,
        term2: String,
        term3: String,
        term4: String,
        favoritesOnly: Boolean,
        language: String,
        limit: Int,
    ): Flow<List<ItemRow>>

    @Query(
        """
        $ITEM_PROJECTION
        WHERE i.favorite = 1
        ORDER BY i.publishedAt DESC
        """,
    )
    fun favorites(language: String): Flow<List<ItemRow>>

    @Query(
        """
        $ITEM_PROJECTION
        WHERE i.kind = :kind
        ORDER BY i.importance DESC, i.publishedAt DESC
        LIMIT :limit
        """,
    )
    fun byKind(kind: String, language: String, limit: Int): Flow<List<ItemRow>>

    @Query("$ITEM_PROJECTION WHERE i.id = :id")
    fun detail(id: String, language: String): Flow<ItemRow?>

    @Query("SELECT * FROM items WHERE id = :id")
    suspend fun rawById(id: String): ItemEntity?

    @Query(
        """
        $ITEM_PROJECTION
        WHERE i.fetchedAt >= :since AND i.kind != 'OFFER'
        ORDER BY i.importance DESC
        LIMIT :limit
        """,
    )
    suspend fun recentWithTranslation(since: Long, language: String, limit: Int): List<ItemRow>

    @Query(
        """
        SELECT * FROM items
        WHERE publishedAt >= :since
        ORDER BY publishedAt DESC
        LIMIT :limit
        """,
    )
    suspend fun recent(since: Long, limit: Int): List<ItemEntity>

    @Query(
        """
        SELECT * FROM items
        WHERE language != :language
          AND NOT EXISTS (
            SELECT 1 FROM translations t WHERE t.itemId = items.id AND t.language = :language
          )
        ORDER BY importance DESC
        LIMIT :limit
        """,
    )
    suspend fun pendingTranslation(language: String, limit: Int): List<ItemEntity>

    @Query("UPDATE items SET favorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: String, favorite: Boolean)

    @Query("UPDATE items SET corroboration = corroboration + 1 WHERE id = :id")
    suspend fun addCorroboration(id: String)

    /** Files an existing story under a newly proposed topic. */
    @Query(
        "UPDATE items SET topics = CASE WHEN topics = '' THEN :topicId " +
            "ELSE topics || ',' || :topicId END WHERE id = :id",
    )
    suspend fun appendTopic(id: String, topicId: String)

    @Query("DELETE FROM items WHERE favorite = 0 AND publishedAt < :cutoff")
    suspend fun deleteOlderThan(cutoff: Long): Int

    @Query("SELECT COUNT(*) FROM items")
    suspend fun count(): Int

    @Query("SELECT COUNT(*) FROM items WHERE favorite = 1")
    suspend fun favoriteCount(): Int

    @Query("SELECT COUNT(*) FROM items WHERE ',' || topics || ',' LIKE '%,' || :topicId || ',%'")
    suspend fun countForTopic(topicId: String): Int

    @Query("SELECT MAX(publishedAt) FROM items WHERE sourceId = :sourceId")
    suspend fun latestForSource(sourceId: String): Long?

    @Query("DELETE FROM items")
    suspend fun clearAll(): Int

    @Query("DELETE FROM items WHERE favorite = 0")
    suspend fun clearUnfavorited(): Int
}

@Dao
interface TranslationDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(translation: TranslationEntity)

    @Query("SELECT * FROM translations WHERE itemId = :itemId AND language = :language")
    suspend fun get(itemId: String, language: String): TranslationEntity?

    @Query("SELECT * FROM translation_cache WHERE cacheKey = :key")
    suspend fun cacheGet(key: String): TranslationCacheEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun cachePut(entry: TranslationCacheEntity)

    @Query("DELETE FROM translation_cache WHERE createdAt < :cutoff")
    suspend fun pruneCache(cutoff: Long): Int

    @Query("DELETE FROM translations")
    suspend fun clearAll(): Int
}

@Dao
interface SourceDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(sources: List<SourceEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(source: SourceEntity)

    @Query("SELECT * FROM sources ORDER BY kind, name")
    fun all(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources WHERE enabled = 1")
    fun enabled(): Flow<List<SourceEntity>>

    @Query("SELECT * FROM sources WHERE enabled = 1")
    suspend fun enabledNow(): List<SourceEntity>

    @Query("SELECT * FROM sources")
    suspend fun allNow(): List<SourceEntity>

    @Query("SELECT * FROM sources WHERE id = :id")
    suspend fun byId(id: String): SourceEntity?

    @Query("UPDATE sources SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query(
        """
        UPDATE sources
        SET lastCheckedAt = :checkedAt, lastStatus = :status, lastError = :error,
            itemCount = itemCount + :newItems, lastItemAt = COALESCE(:latestItemAt, lastItemAt)
        WHERE id = :id
        """,
    )
    suspend fun recordHealth(
        id: String,
        checkedAt: Long,
        status: String,
        error: String?,
        newItems: Int,
        latestItemAt: Long?,
    )

    /** Keeps the previous validator when a server stops sending one. */
    @Query(
        "UPDATE sources SET etag = COALESCE(:etag, etag), " +
            "lastModified = COALESCE(:lastModified, lastModified) WHERE id = :id",
    )
    suspend fun setValidators(id: String, etag: String?, lastModified: String?)

    /** Refreshes an app-owned feed URL; user rows and the enabled flag are never touched. */
    @Query("UPDATE sources SET endpoint = :endpoint WHERE id = :id AND origin = 'SEED'")
    suspend fun updateSeedEndpoint(id: String, endpoint: String)

    @Query("DELETE FROM sources WHERE id = :id AND origin != 'SEED'")
    suspend fun delete(id: String): Int

    @Query("SELECT COUNT(*) FROM sources")
    suspend fun count(): Int
}

@Dao
interface TopicDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAll(topics: List<TopicEntity>): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(topic: TopicEntity)

    @Query("SELECT * FROM topics ORDER BY origin ASC, label ASC")
    fun all(): Flow<List<TopicEntity>>

    @Query("SELECT * FROM topics")
    suspend fun allNow(): List<TopicEntity>

    /**
     * Newly discovered topics, newest first, with the number of stories already filed
     * under them. Reading it as a flow keeps the trend card in step with each sync.
     */
    @Query(
        """
        SELECT t.id AS id, t.label AS label, t.labelAr AS labelAr, t.firstSeenAt AS firstSeenAt,
               (SELECT COUNT(*) FROM items i
                 WHERE ',' || i.topics || ',' LIKE '%,' || t.id || ',%') AS stories
        FROM topics t
        WHERE t.origin = 'DISCOVERED' AND t.enabled = 1
        ORDER BY stories DESC, t.firstSeenAt DESC
        LIMIT :limit
        """,
    )
    fun trending(limit: Int): Flow<List<TrendingTopicRow>>

    @Query("UPDATE topics SET enabled = :enabled WHERE id = :id")
    suspend fun setEnabled(id: String, enabled: Boolean)

    @Query("UPDATE topics SET lastSeenAt = :seenAt WHERE id = :id")
    suspend fun touch(id: String, seenAt: Long)

    @Query("DELETE FROM topics WHERE origin = 'DISCOVERED' AND id IN (:ids)")
    suspend fun deleteDiscovered(ids: List<String>): Int

    @Query("SELECT COUNT(*) FROM topics")
    suspend fun count(): Int
}

@Dao
interface ArticleContentDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(article: ArticleContentEntity)

    @Query("SELECT * FROM article_content WHERE itemId = :itemId")
    suspend fun get(itemId: String): ArticleContentEntity?

    @Query("SELECT * FROM article_content WHERE itemId = :itemId")
    fun observe(itemId: String): Flow<ArticleContentEntity?>

    @Query("DELETE FROM article_content WHERE fetchedAt < :cutoff")
    suspend fun prune(cutoff: Long): Int

    @Query("SELECT COUNT(*) FROM article_content")
    suspend fun count(): Int
}

@Dao
interface OfferDao {

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(offer: OfferEntity)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAll(offers: List<OfferEntity>)

    @Query("SELECT * FROM offers ORDER BY COALESCE(endsAt, 9223372036854775807) ASC, firstSeenAt DESC")
    fun all(): Flow<List<OfferEntity>>

    @Query("SELECT * FROM offers WHERE verifiedAt IS NOT NULL AND (endsAt IS NULL OR endsAt > :now)")
    suspend fun active(now: Long): List<OfferEntity>

    @Query("DELETE FROM offers WHERE verifiedAt IS NULL AND firstSeenAt < :cutoff")
    suspend fun pruneUnverified(cutoff: Long): Int

    /** Offers may only exist for vendor and deal sources; older rows are cleaned up here. */
    @Query("DELETE FROM offers WHERE sourceId NOT IN (SELECT id FROM sources WHERE kind IN ('OFFICIAL','DEALS'))")
    suspend fun deleteNonVendorOffers(): Int

    @Query("SELECT COUNT(*) FROM offers")
    suspend fun count(): Int
}

@Dao
interface SyncLogDao {

    @Insert
    suspend fun insert(log: SyncLogEntity)

    @Query("SELECT * FROM sync_log ORDER BY id DESC LIMIT 1")
    fun latest(): Flow<SyncLogEntity?>

    @Query("SELECT * FROM sync_log ORDER BY id DESC LIMIT 1")
    suspend fun latestNow(): SyncLogEntity?

    @Query("DELETE FROM sync_log WHERE startedAt < :cutoff")
    suspend fun prune(cutoff: Long): Int
}

@Dao
interface CompanyDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertMissing(companies: List<CompanyEntity>): List<Long>

    @Query("UPDATE companies SET mentions = mentions + :delta, lastSeenAt = :seenAt WHERE id = :id")
    suspend fun addMentions(id: String, delta: Int, seenAt: Long)

    @Query("SELECT * FROM companies ORDER BY mentions DESC, name ASC")
    fun all(): Flow<List<CompanyEntity>>

    @Query("SELECT * FROM companies ORDER BY mentions DESC, name ASC")
    suspend fun allNow(): List<CompanyEntity>

    @Query("SELECT COUNT(*) FROM companies")
    suspend fun count(): Int
}

@Dao
interface NotificationLogDao {

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insert(entry: NotificationLogEntity)

    @Query("SELECT key FROM notification_log WHERE postedAt >= :since")
    suspend fun keysSince(since: Long): List<String>

    @Query("SELECT COUNT(*) FROM notification_log WHERE postedAt >= :since")
    suspend fun countSince(since: Long): Int

    @Query("DELETE FROM notification_log WHERE postedAt < :cutoff")
    suspend fun prune(cutoff: Long): Int
}
