package com.lagradost.cloudstream3.gentv

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GentvHomeContentSnapshotTest {
    private fun item(index: Int) = GentvResumeItem(
        episodeId = index,
        title = "Title $index",
        subtitle = "Episode $index",
        progress = index / 10.0,
        actionId = "resume:$index:signature",
        imageUri = "content://com.example.gentv.images/cover/$index/abc",
    )

    @Test
    fun `uses nine-card grid only when capability is present`() {
        val grid = JSONObject(build((1..10).map(::item), mediaGrid = true))
        assertEquals("media_grid", grid.getString("template"))
        assertEquals(9, grid.getJSONArray("items").length())
        assertTrue(grid.getJSONArray("items").getJSONObject(1).getBoolean("showCaption"))
        assertEquals("More", grid.getJSONArray("items").getJSONObject(3).getString("group"))
        assertEquals("Earlier", grid.getJSONArray("items").getJSONObject(6).getString("group"))
    }

    @Test
    fun `falls back to a six-card media row`() {
        val row = JSONObject(build((1..10).map(::item), mediaGrid = false))
        assertEquals("media_row", row.getString("template"))
        assertEquals(6, row.getJSONArray("items").length())
        assertFalse(row.getJSONArray("items").getJSONObject(1).has("showCaption"))
        assertFalse(row.getJSONArray("items").getJSONObject(3).has("group"))
    }

    @Test
    fun `uses the exact exported activity component`() {
        val snapshot = JSONObject(build(listOf(item(1)), mediaGrid = true))
        assertEquals(
            "com.example.debug/com.example.ui.account.AccountSelectActivity2",
            snapshot.getJSONArray("items").getJSONObject(0).getString("activity"),
        )
    }

    @Test
    fun `empty history remains a valid display-only snapshot`() {
        val snapshot = JSONObject(build(emptyList(), mediaGrid = true))
        val empty = snapshot.getJSONArray("items").getJSONObject(0)
        assertEquals("empty", empty.getString("id"))
        assertFalse(empty.has("activity"))
        assertFalse(empty.has("actionId"))
    }

    @Test
    fun `text is bounded and strips control and bidi overrides`() {
        val cleaned = GentvHomeContentSnapshot.safeText(" a\n\u202e${"x".repeat(100)} ", 20)
        assertTrue(cleaned!!.length <= 20)
        assertFalse(cleaned.contains('\n'))
        assertFalse(cleaned.contains('\u202e'))
    }

    private fun build(items: List<GentvResumeItem>, mediaGrid: Boolean) =
        GentvHomeContentSnapshot.build(
            items,
            "com.example.debug/com.example.ui.account.AccountSelectActivity2",
            "Continue",
            "Empty",
            "Watch first",
            "More",
            "Earlier",
            mediaGrid,
        )
}
