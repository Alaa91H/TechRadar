package com.techradar.core.feed

import com.techradar.core.model.RawEntry
import com.techradar.core.model.RepoMeta
import com.techradar.core.model.SecurityMeta
import com.techradar.core.model.Severity
import com.techradar.core.text.Text
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.ZoneOffset
import kotlin.math.max

private val json = Json { ignoreUnknownKeys = true; isLenient = true }

/** Hacker News item endpoint (public Firebase API, no key). */
object HackerNewsParser {

    fun parseItem(body: String, now: Long): RawEntry? {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return null
        val type = root.string("type")
        if (type != "story" && type != "job") return null
        val id = root.string("id") ?: return null
        val title = root.string("title") ?: return null
        val url = root.string("url") ?: "https://news.ycombinator.com/item?id=$id"
        val points = root["score"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        val comments = root["descendants"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
        val by = root.string("by")
        val time = root["time"]?.jsonPrimitive?.content?.toLongOrNull()?.times(1000) ?: now
        val details = buildList {
            add("$points points")
            if (comments > 0) add("$comments comments")
            if (by != null) add("by $by")
        }.joinToString(" · ")
        return RawEntry(
            title = Text.collapse(title),
            link = url,
            summary = details,
            publishedAt = time,
            hints = listOf("dev-tools", "oss-projects"),
        )
    }
}

/** GitHub repository search (public unauthenticated API). */
object GitHubParser {

    fun parse(body: String, now: Long): List<RawEntry> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val items = root["items"]?.jsonArray ?: return emptyList()
        return items.mapNotNull { element ->
            val repo = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val fullName = repo.string("full_name") ?: return@mapNotNull null
            val url = repo.string("html_url") ?: return@mapNotNull null
            val description = repo.string("description")
            val stars = repo["stargazers_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            val forks = repo["forks_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            val language = repo.string("language")
            val license = repo["license"]?.jsonObject?.string("spdx_id")
            val created = FeedDateParser.parse(repo.string("created_at"), now)
            val pushed = FeedDateParser.parse(repo.string("pushed_at"), now)
            val repoTopics: List<String> = runCatching {
                repo["topics"]?.jsonArray?.map { it.jsonPrimitive.content } ?: emptyList()
            }.getOrDefault(emptyList())
            val ageDays = max(1.0, (now - created) / 86_400_000.0)
            val trending = (stars / ageDays) + (if (now - pushed < 7 * 86_400_000L) 25.0 else 0.0)
            val summary = buildString {
                if (!description.isNullOrBlank()) append(Text.truncate(Text.stripHtml(description), 320))
                if (isNotEmpty()) append(" · ")
                append("★ $stars · fork $forks")
                if (language != null) append(" · $language")
                if (license != null && license != "NOASSERTION") append(" · $license")
            }
            RawEntry(
                title = fullName,
                link = url,
                summary = summary,
                publishedAt = created,
                hints = listOf("oss-projects", "dev-tools"),
                meta = RepoMeta(
                    owner = fullName.substringBefore('/'),
                    stars = stars,
                    forks = forks,
                    language = language,
                    license = license,
                    trendingScore = trending,
                    repoTopics = repoTopics,
                ),
            )
        }
    }
}

/** GitLab public projects API (no key for public data). */
object GitLabParser {

    private val junkName = Regex("(?i)(deletion_scheduled|temp scan|theme store|test repo)")

    fun parse(body: String, now: Long, limit: Int = 30): List<RawEntry> {
        val root = runCatching { json.parseToJsonElement(body).jsonArray }.getOrNull()
            ?: return emptyList()
        return root.mapNotNull { element ->
            val project = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val fullName = project.string("path_with_namespace") ?: return@mapNotNull null
            val url = project.string("web_url") ?: return@mapNotNull null
            if (!url.startsWith("https://")) return@mapNotNull null
            if (junkName.containsMatchIn(fullName)) return@mapNotNull null
            val description = project.string("description")?.let { Text.stripHtml(it) }
            val stars = project["star_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            val forks = project["forks_count"]?.jsonPrimitive?.content?.toIntOrNull() ?: 0
            // GitLab's newest list is mostly empty shells; keep projects that already
            // show intent (a description or a single star) instead of storing noise.
            if (stars == 0 && description.isNullOrBlank()) return@mapNotNull null
            val topics = runCatching {
                project["topics"]?.jsonArray?.map { it.jsonPrimitive.content }.orEmpty()
            }.getOrDefault(emptyList())
            val created = FeedDateParser.parse(project.string("created_at"), now)
            val ageDays = max(1.0, (now - created) / 86_400_000.0)
            val summary = buildString {
                if (!description.isNullOrBlank()) append(Text.truncate(description, 320))
                if (isNotEmpty()) append(" · ")
                append("★ $stars · fork $forks · GitLab")
            }
            RawEntry(
                title = fullName,
                link = url,
                summary = summary,
                publishedAt = created,
                hints = listOf("oss-projects", "dev-tools"),
                meta = RepoMeta(
                    owner = fullName.substringBefore('/'),
                    stars = stars,
                    forks = forks,
                    trendingScore = stars / ageDays,
                    repoTopics = topics,
                ),
            )
        }.take(limit)
    }
}

/** NVD CVE API 2.0 (public, rate limited). */
object NvdParser {

    fun parse(body: String, now: Long): List<RawEntry> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val vulnerabilities = root["vulnerabilities"]?.jsonArray ?: return emptyList()
        return vulnerabilities.mapNotNull { element ->
            val cve = runCatching { element.jsonObject["cve"]?.jsonObject }.getOrNull() ?: return@mapNotNull null
            val id = cve.string("id") ?: return@mapNotNull null
            val description = runCatching {
                cve["descriptions"]?.jsonArray
                    ?.firstOrNull { it.jsonObject.string("lang") == "en" }
                    ?.jsonObject?.string("value")
            }.getOrNull().orEmpty()
            val published = FeedDateParser.parse(cve.string("published"), now)
            val score = extractCvss(cve)
            val severity = Severity.fromCvss(score)
            val affected = extractAffected(cve)
            val summary = buildList {
                if (description.isNotBlank()) add(Text.truncate(Text.stripHtml(description), 420))
                if (score != null) add("CVSS ${"%.1f".format(score)} · ${severity.name}")
                if (affected.isNotEmpty()) add("المتأثر: " + affected.take(3).joinToString(", "))
            }.joinToString(" · ")
            RawEntry(
                title = "$id · ${affected.firstOrNull() ?: "Security advisory"}",
                link = "https://nvd.nist.gov/vuln/detail/$id",
                summary = summary,
                publishedAt = published,
                hints = listOf("security-vulns"),
                meta = SecurityMeta(
                    cveId = id,
                    cvss = score,
                    severity = severity,
                    exploited = false,
                    affected = affected,
                ),
            )
        }
    }

    private fun extractCvss(cve: JsonObject): Double? {
        val metrics = cve["metrics"]?.jsonObject ?: return null
        for (key in listOf("cvssMetricV31", "cvssMetricV40", "cvssMetricV30", "cvssMetricV2")) {
            val entry = metrics[key]?.jsonArray?.firstOrNull() ?: continue
            val score = entry.jsonObject["cvssData"]?.jsonObject?.string("baseScore")?.toDoubleOrNull()
            if (score != null) return score
        }
        return null
    }

    private fun extractAffected(cve: JsonObject): List<String> {
        val nodes = cve["configurations"]?.jsonArray ?: return emptyList()
        val products = linkedSetOf<String>()
        nodes.forEach { node ->
            node.jsonObject["nodes"]?.jsonArray?.forEach { inner ->
                inner.jsonObject["cpeMatch"]?.jsonArray?.forEach { match ->
                    val criteria = match.jsonObject.string("criteria") ?: return@forEach
                    val parts = criteria.split(':')
                    if (parts.size >= 5) {
                        val vendor = parts[3].replace('_', ' ')
                        val product = parts[4].replace('_', ' ')
                        if (vendor != "*" && product != "*") products += "$vendor $product"
                    }
                }
            }
        }
        return products.take(6).toList()
    }
}

/** CISA Known Exploited Vulnerabilities catalogue (public JSON feed). */
object CisaKevParser {

    fun parse(body: String, now: Long, limit: Int = 40): List<RawEntry> {
        val root = runCatching { json.parseToJsonElement(body).jsonObject }.getOrNull() ?: return emptyList()
        val vulnerabilities = root["vulnerabilities"]?.jsonArray ?: return emptyList()
        return vulnerabilities.mapNotNull { element ->
            val entry = runCatching { element.jsonObject }.getOrNull() ?: return@mapNotNull null
            val cveId = entry.string("cveID") ?: return@mapNotNull null
            val vendor = entry.string("vendorProject").orEmpty()
            val product = entry.string("product").orEmpty()
            val name = entry.string("vulnerabilityName").orEmpty()
            val dateAdded = entry.string("dateAdded").orEmpty()
            val added = runCatching {
                LocalDate.parse(dateAdded).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
            }.getOrDefault(now)
            val description = entry.string("shortDescription").orEmpty()
            val action = entry.string("requiredAction")
            RawEntry(
                title = "$cveId · $vendor $product — $name".trim(),
                link = "https://nvd.nist.gov/vuln/detail/$cveId",
                summary = buildList {
                    if (description.isNotBlank()) add(Text.truncate(description, 380))
                    if (!action.isNullOrBlank()) add("الإجراء: ${Text.truncate(action, 160)}")
                }.joinToString(" · "),
                publishedAt = added,
                hints = listOf("security-vulns", "security-breaches"),
                meta = SecurityMeta(
                    cveId = cveId,
                    severity = Severity.HIGH,
                    exploited = true,
                    affected = listOf("$vendor $product".trim()),
                    vendor = vendor.ifBlank { null },
                ),
            )
        }
            .sortedByDescending { it.publishedAt }
            .take(limit)
            .map { entry -> entry.copy(publishedAt = if (entry.publishedAt > now) now else entry.publishedAt) }
    }
}

private fun JsonObject.string(key: String): String? =
    runCatching { this[key]?.jsonPrimitive?.content?.takeIf { it != "null" } }.getOrNull()
