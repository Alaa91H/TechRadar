package com.techradar.core

import com.techradar.core.taxonomy.Brands
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BrandsTest {

    @Test
    fun `ids are lowercase and unique`() {
        assertEquals(Brands.all.size, Brands.all.toSet().size)
        Brands.all.forEach { id ->
            assertEquals("$id must be lowercase", id, id.lowercase())
            assertTrue("$id must not be blank", id.isNotBlank())
        }
    }

    @Test
    fun `every id has a display label`() {
        Brands.all.forEach { id ->
            val label = Brands.label(id)
            assertNotNull("$id has no label", label)
            assertTrue("$id has a blank label", !label.isNullOrBlank())
            assertTrue("$id label too short", label!!.length >= 2)
        }
        assertNull(Brands.label("not-a-company"))
    }

    @Test
    fun `the spec companies are all recognised`() {
        listOf(
            "openai", "anthropic", "deepmind", "meta", "microsoft", "nvidia", "xai",
            "deepseek", "mistral", "qwen", "hugging face", "cohere", "perplexity",
            "aws", "ibm", "intel", "amd", "qualcomm", "apple", "mediatek", "samsung",
            "tsmc", "epson", "canon", "bambu lab", "prusa", "ubiquiti", "cisco",
            "seagate", "western digital", "digitalocean", "hetzner", "cloudflare",
            "nintendo", "valve", "boston dynamics", "spacex", "ionq",
        ).forEach { company ->
            assertTrue("missing company: $company", company in Brands.known)
        }
    }

    @Test
    fun `extract keeps only company tags and drops duplicates`() {
        val tags = listOf("openai", "gpt-5", "CVE-2026-1", "OpenAI", "intel", "12.4", "")
        assertEquals(listOf("openai", "intel"), Brands.extract(tags))
    }
}
