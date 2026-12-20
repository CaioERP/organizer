package com.personalorganizer.data.repo

import androidx.room.withTransaction
import com.personalorganizer.core.text.extractUrl
import com.personalorganizer.core.time.LogicalDay
import com.personalorganizer.data.db.AppDatabase
import com.personalorganizer.data.db.LinkEntity
import com.personalorganizer.data.db.LinkStatus
import com.personalorganizer.data.db.TaggedType
import com.personalorganizer.data.net.LinkTitleFetcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch
import java.time.LocalDate

data class Link(
    val id: Long,
    val day: LocalDate,
    val url: String,
    val title: String?,
    val description: String,
    val status: LinkStatus,
    val tags: List<String>,
    val createdAt: Long = 0L,
)

class LinkRepository(
    private val db: AppDatabase,
    private val tags: TagRepository,
    private val fetcher: LinkTitleFetcher,
    private val scope: CoroutineScope,
    private val logicalDay: LogicalDay? = null,
) {
    fun observeByDay(day: LocalDate): Flow<List<Link>> = combine(
        db.links().observeByDay(day.toEpochDay()),
        tags.observeTagsByItem(TaggedType.LINK),
    ) { entities, tagsById ->
        entities.map { toLink(it, tagsById[it.id].orEmpty()) }
    }

    fun observeAll(): Flow<List<Link>> = combine(
        db.links().observeAll(),
        tags.observeTagsByItem(TaggedType.LINK),
    ) { entities, tagsById ->
        entities.map { toLink(it, tagsById[it.id].orEmpty()) }
    }

    suspend fun getAll(): List<Link> {
        val entities = db.links().getAll()
        val tagsById = tags.tagsByItem(TaggedType.LINK)
        return entities.map { toLink(it, tagsById[it.id].orEmpty()) }
    }

    suspend fun get(id: Long): Link? {
        val entity = db.links().get(id) ?: return null
        val linkTags = tags.tagsFor(TaggedType.LINK, id)
        return toLink(entity, linkTags)
    }

    suspend fun save(
        id: Long?,
        day: LocalDate,
        url: String,
        title: String?,
        description: String,
        tags: List<String>,
    ): Long {
        val cleanUrl = extractUrl(url) ?: url.trim()
        require(cleanUrl.isNotEmpty()) { "URL obrigatória" }
        val cleanTitle = title?.trim()?.takeIf { it.isNotEmpty() }
        val cleanDescription = description.trim()
        val now = logicalDay?.nowMillis() ?: System.currentTimeMillis()
        var shouldFetchTitle = false

        val savedId = db.withTransaction {
            val dao = db.links()
            val linkId = if (id == null) {
                shouldFetchTitle = cleanTitle == null
                dao.insert(
                    LinkEntity(
                        epochDay = day.toEpochDay(),
                        url = cleanUrl,
                        title = cleanTitle,
                        description = cleanDescription,
                        status = LinkStatus.TO_READ,
                        createdAt = now,
                        updatedAt = now,
                    ),
                )
            } else {
                val existing = dao.get(id)
                if (existing != null) {
                    dao.update(
                        existing.copy(
                            epochDay = day.toEpochDay(),
                            url = cleanUrl,
                            title = cleanTitle,
                            description = cleanDescription,
                            updatedAt = now,
                        ),
                    )
                    id
                } else {
                    shouldFetchTitle = cleanTitle == null
                    dao.insert(
                        LinkEntity(
                            epochDay = day.toEpochDay(),
                            url = cleanUrl,
                            title = cleanTitle,
                            description = cleanDescription,
                            status = LinkStatus.TO_READ,
                            createdAt = now,
                            updatedAt = now,
                        ),
                    )
                }
            }
            this.tags.setTags(TaggedType.LINK, linkId, tags)
            linkId
        }

        if (shouldFetchTitle) {
            scope.launch {
                val fetched = try {
                    fetcher.fetch(cleanUrl)?.trim()?.takeIf { it.isNotEmpty() }
                } catch (_: Throwable) {
                    null
                } ?: return@launch
                db.withTransaction {
                    val current = db.links().get(savedId) ?: return@withTransaction
                    if (current.title.isNullOrBlank() && current.updatedAt == now) {
                        db.links().update(current.copy(title = fetched))
                    }
                }
            }
        }

        return savedId
    }

    suspend fun setStatus(id: Long, status: LinkStatus) {
        val existing = db.links().get(id) ?: return
        val now = logicalDay?.nowMillis() ?: System.currentTimeMillis()
        db.links().update(existing.copy(status = status, updatedAt = now))
    }

    suspend fun delete(id: Long) {
        db.withTransaction {
            val existing = db.links().get(id)
            if (existing != null) {
                db.links().delete(existing)
            }
            tags.removeAllFor(TaggedType.LINK, id)
        }
    }

    private fun toLink(entity: LinkEntity, linkTags: List<String>): Link = Link(
        id = entity.id,
        day = LocalDate.ofEpochDay(entity.epochDay),
        url = entity.url,
        title = entity.title,
        description = entity.description,
        status = entity.status,
        tags = linkTags,
        createdAt = entity.createdAt,
    )
}
