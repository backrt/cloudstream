package com.lagradost.cloudstream3.gentv

import org.json.JSONArray
import org.json.JSONObject

data class GentvResumeItem(
    val episodeId: Int,
    val title: String,
    val subtitle: String?,
    val progress: Double?,
    val actionId: String,
    val imageUri: String?,
)

/** Builds a bounded GHCP 1 media grid with a media-row fallback. */
object GentvHomeContentSnapshot {
    const val MAX_GRID_ITEMS = 9
    const val MAX_ROW_ITEMS = 6

    fun build(
        items: List<GentvResumeItem>,
        actionActivity: String,
        title: String,
        emptyTitle: String,
        emptySubtitle: String,
        moreGroup: String,
        earlierGroup: String,
        mediaGrid: Boolean,
    ): String {
        val limit = if (mediaGrid) MAX_GRID_ITEMS else MAX_ROW_ITEMS
        val jsonItems = JSONArray()
        val identity = StringBuilder()

        items.asSequence()
            .distinctBy { it.episodeId }
            .take(limit)
            .forEachIndexed { index, item ->
                val itemJson = JSONObject()
                    .put("id", "resume-${item.episodeId}")
                    .put("title", safeRequired(item.title, 80, emptyTitle))
                    .put("activity", actionActivity)
                    .put("actionId", item.actionId)

                safeText(item.subtitle, 160)?.let { itemJson.put("subtitle", it) }
                item.progress
                    ?.takeIf { it.isFinite() && it > 0.0 }
                    ?.coerceIn(0.0, 1.0)
                    ?.let { itemJson.put("progress", it) }
                item.imageUri?.let { itemJson.put("image", it) }

                if (mediaGrid && (index == 1 || index == 2)) {
                    itemJson.put("showCaption", true)
                }
                if (mediaGrid && index >= 3) {
                    itemJson.put(
                        "group",
                        safeRequired(if (index < 6) moreGroup else earlierGroup, 24, "More"),
                    )
                }

                jsonItems.put(itemJson)
                identity.append(item.episodeId).append(':')
                    .append(((item.progress ?: 0.0) * 1000).toInt()).append(';')
            }

        if (jsonItems.length() == 0) {
            jsonItems.put(
                JSONObject()
                    .put("id", "empty")
                    .put("title", safeRequired(emptyTitle, 80, "Nothing to continue"))
                    .put("subtitle", safeRequired(emptySubtitle, 160, "Watch something in CloudStream first.")),
            )
        }

        return JSONObject()
            .put("protocolMajor", 1)
            .put(
                "snapshotId",
                "continue-${if (mediaGrid) "grid" else "row"}-${identity.toString().hashCode().toUInt().toString(16)}",
            )
            .put("template", if (mediaGrid) "media_grid" else "media_row")
            .put("title", safeRequired(title, 80, "Continue Watching"))
            .put("privacy", "personal")
            .put("ttlSeconds", 30)
            .put("items", jsonItems)
            .toString()
    }

    internal fun safeText(value: String?, maxLength: Int): String? {
        if (value == null) return null
        val output = StringBuilder(minOf(value.length, maxLength))
        var index = 0
        while (index < value.length && output.length < maxLength) {
            val character = value[index]
            val forbiddenBidi = character in '\u202a'..'\u202e' || character in '\u2066'..'\u2069'
            if (!character.isISOControl() && !forbiddenBidi) {
                if (character.isHighSurrogate() && index + 1 < value.length &&
                    value[index + 1].isLowSurrogate()
                ) {
                    if (output.length + 2 > maxLength) break
                    output.append(character).append(value[++index])
                } else if (!character.isLowSurrogate()) {
                    output.append(character)
                }
            }
            index++
        }
        return output.toString().trim().ifEmpty { null }
    }

    private fun safeRequired(value: String?, maxLength: Int, fallback: String): String =
        safeText(value, maxLength) ?: fallback
}
