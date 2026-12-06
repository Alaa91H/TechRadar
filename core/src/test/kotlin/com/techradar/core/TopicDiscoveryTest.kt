package com.techradar.core

import com.techradar.core.discovery.Headline
import com.techradar.core.discovery.TopicDiscovery
import com.techradar.core.model.TopicOrigin
import com.techradar.core.taxonomy.SeedTopics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class TopicDiscoveryTest {

    @Test
    fun `proposes a topic from a term repeated across independent sources`() {
        val headlines = listOf(
            Headline("a", "Graphcore unveils new IPU for AI inference"),
            Headline("b", "Graphcore raises funding for its chip roadmap"),
            Headline("c", "Why Graphcore matters for European silicon"),
        )
        val topics = TopicDiscovery(SeedTopics.all).discover(headlines)
        val found = topics.firstOrNull { it.label.equals("Graphcore", ignoreCase = true) }
        assertTrue("expected Graphcore proposal, got $topics", found != null)
        assertEquals(TopicOrigin.DISCOVERED, found!!.origin)
        assertTrue(found.id.startsWith("x-"))
    }

    @Test
    fun `does not propose companies as new domains`() {
        val headlines = listOf(
            Headline("a", "Google ships a new Pixel feature"),
            Headline("b", "Google and OpenAI announce a partnership"),
            Headline("c", "OpenAI releases a model update"),
            Headline("d", "OpenAI and Google compete on agents"),
        )
        val topics = TopicDiscovery(SeedTopics.all).discover(headlines)
        assertTrue(
            "companies leaked as topics: ${topics.map { it.id }}",
            topics.none { it.id in setOf("x-google", "x-openai") },
        )
    }

    @Test
    fun `does not propose known topics or single-source noise`() {
        val headlines = listOf(
            Headline("a", "Kubernetes 1.40 ships new scheduler"),
            Headline("b", "Google announces Gemini update"),
            Headline("c", "Microsoft patches Windows"),
        )
        val topics = TopicDiscovery(SeedTopics.all).discover(headlines)
        assertTrue(topics.none { it.label.equals("Kubernetes", ignoreCase = true) })
        assertTrue(topics.none { it.label.equals("Gemini", ignoreCase = true) })
    }

    @Test
    fun `does not propose ordinary words that also appear in lower case`() {
        val headlines = listOf(
            Headline("a", "Apple Releases New Firmware"),
            Headline("b", "Samsung Releases New Firmware"),
            Headline("c", "Firmware update brings fixes"),
            Headline("d", "New firmware released today"),
        )
        val topics = TopicDiscovery(SeedTopics.all).discover(headlines)
        assertTrue(
            "ordinary words leaked: ${topics.map { it.label }}",
            topics.none { it.id == "x-firmware" || it.id == "x-releases" },
        )
    }

    @Test
    fun `ignores sentence-start verbs and contractions`() {
        val headlines = listOf(
            Headline("a", "Introducing the new Pixel"),
            Headline("b", "Introducing our developer roadmap"),
            Headline("c", "Why Don't chips scale"),
            Headline("d", "Don't buy last year's model"),
            Headline("e", "Don't count on it"),
        )
        val topics = TopicDiscovery(SeedTopics.all).discover(headlines)
        assertTrue(
            "grammar leaked as topics: ${topics.map { it.label }}",
            topics.none { it.id == "x-introducing" || it.id == "x-don" },
        )
    }

    @Test
    fun `respects the proposal limit`() {
        val headlines = (1..10).flatMap { index ->
            listOf(
                Headline("s1", "Chip startup Weyland$index ships a new platform"),
                Headline("s2", "Investors back Weyland$index developer tools"),
                Headline("s3", "Roadmap update from Weyland$index"),
            )
        }
        val topics = TopicDiscovery(SeedTopics.all).discover(headlines, limit = 2)
        assertEquals(2, topics.size)
    }
}
