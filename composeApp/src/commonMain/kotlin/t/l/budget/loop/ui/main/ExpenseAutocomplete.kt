package t.l.budget.loop.ui.main

import t.l.budget.loop.data.db.TransactionEntity

private const val OFF_LOOP_LABEL = "Off-Loop"
private const val OFF_LOOP_PREFIX = "Off-Loop · "

internal data class TagSuggestionEntry(
    val display: String,
    val normalizedKey: String,
    val count: Int,
    val latestEpochMs: Long,
    val latestId: Long,
)

internal data class NoteTagLink(
    val tagKey: String,
    val count: Int,
    val latestEpochMs: Long,
    val latestId: Long,
)

internal data class NoteSuggestionEntry(
    val display: String,
    val normalizedKey: String,
    val count: Int,
    val latestEpochMs: Long,
    val latestId: Long,
    val tagLinks: Map<String, NoteTagLink>,
)

internal data class ExpenseAutocompleteIndex(
    val tags: List<TagSuggestionEntry> = emptyList(),
    val notes: List<NoteSuggestionEntry> = emptyList(),
    private val tagsByKey: Map<String, TagSuggestionEntry> = tags.associateBy { it.normalizedKey },
    private val notesByKey: Map<String, NoteSuggestionEntry> = notes.associateBy { it.normalizedKey },
) {
    fun suggestTags(query: String, limit: Int = 8): List<String> {
        if (limit <= 0 || tags.isEmpty()) return emptyList()
        val trimmed = query.trim()
        if (trimmed.isEmpty()) {
            return tags.take(limit).map { it.display }
        }
        val queryLower = trimmed.lowercase()
        val prefix = mutableListOf<TagSuggestionEntry>()
        val contains = mutableListOf<TagSuggestionEntry>()
        for (entry in tags) {
            if (entry.normalizedKey == queryLower) continue
            when {
                entry.normalizedKey.startsWith(queryLower) -> prefix += entry
                entry.normalizedKey.contains(queryLower) -> contains += entry
            }
        }
        return (prefix + contains).take(limit).map { it.display }
    }

    fun suggestNotes(
        query: String,
        selectedTag: String? = null,
        limit: Int = 8,
    ): List<String> {
        if (limit <= 0 || notes.isEmpty()) return emptyList()
        val trimmed = query.trim()
        val queryLower = trimmed.lowercase()
        val tagKey = normalizeExpenseTag(selectedTag)?.lowercase()

        val filtered = if (trimmed.isEmpty()) {
            notes
        } else {
            notes.filter { entry ->
                entry.normalizedKey != queryLower && entry.normalizedKey.contains(queryLower)
            }
        }

        val sorted = filtered.sortedWith(
            compareByDescending<NoteSuggestionEntry> { entry ->
                trimmed.isNotEmpty() && entry.normalizedKey.startsWith(queryLower)
            }.thenByDescending { entry ->
                tagKey != null && entry.tagLinks.containsKey(tagKey)
            }.thenByDescending { entry ->
                if (tagKey != null) entry.tagLinks[tagKey]?.count ?: 0 else 0
            }.thenByDescending { entry ->
                if (tagKey != null) entry.tagLinks[tagKey]?.latestEpochMs ?: Long.MIN_VALUE else 0L
            }.thenByDescending { it.count }
                .thenByDescending { it.latestEpochMs }
                .thenByDescending { it.latestId },
        )

        return sorted.take(limit).map { it.display }
    }

    fun preferredTagForNote(note: String): String? {
        val noteKey = note.trim().lowercase()
        if (noteKey.isEmpty()) return null
        val entry = notesByKey[noteKey] ?: return null
        val bestLink = entry.tagLinks.values.maxWithOrNull(
            compareBy<NoteTagLink> { it.count }
                .thenBy { it.latestEpochMs }
                .thenBy { it.latestId },
        ) ?: return null
        return tagsByKey[bestLink.tagKey]?.display
    }
}

internal fun normalizeExpenseTag(raw: String?): String? {
    var cleaned = raw?.trim().orEmpty()
    while (cleaned.startsWith(OFF_LOOP_PREFIX, ignoreCase = true)) {
        cleaned = cleaned.substring(OFF_LOOP_PREFIX.length).trim()
    }
    if (cleaned.isEmpty() || cleaned.equals(OFF_LOOP_LABEL, ignoreCase = true)) {
        return null
    }
    return cleaned
}

internal fun buildExpenseTag(rawTag: String, offLoop: Boolean): String? {
    val trimmed = normalizeExpenseTag(rawTag)
    return when {
        offLoop && trimmed != null -> "$OFF_LOOP_PREFIX$trimmed"
        offLoop -> OFF_LOOP_LABEL
        trimmed != null -> trimmed
        else -> null
    }
}

internal fun buildExpenseAutocompleteIndex(
    transactions: List<TransactionEntity>,
): ExpenseAutocompleteIndex {
    if (transactions.isEmpty()) return ExpenseAutocompleteIndex()

    class MutableTagAcc(
        var display: String,
        val normalizedKey: String,
        var count: Int,
        var latestEpochMs: Long,
        var latestId: Long,
    )

    class MutableLinkAcc(
        val tagKey: String,
        var count: Int,
        var latestEpochMs: Long,
        var latestId: Long,
    )

    class MutableNoteAcc(
        var display: String,
        val normalizedKey: String,
        var count: Int,
        var latestEpochMs: Long,
        var latestId: Long,
        val links: MutableMap<String, MutableLinkAcc> = mutableMapOf(),
    )

    val tagAccs = mutableMapOf<String, MutableTagAcc>()
    val noteAccs = mutableMapOf<String, MutableNoteAcc>()

    for (tx in transactions) {
        val epochMs = tx.date.toEpochMilliseconds()
        val normalizedTag = normalizeExpenseTag(tx.category)
        val tagKey = normalizedTag?.lowercase()

        if (normalizedTag != null && tagKey != null) {
            val existing = tagAccs[tagKey]
            if (existing == null) {
                tagAccs[tagKey] = MutableTagAcc(
                    display = normalizedTag,
                    normalizedKey = tagKey,
                    count = 1,
                    latestEpochMs = epochMs,
                    latestId = tx.id,
                )
            } else {
                existing.count += 1
                if (isNewer(epochMs, tx.id, existing.latestEpochMs, existing.latestId)) {
                    existing.display = normalizedTag
                    existing.latestEpochMs = epochMs
                    existing.latestId = tx.id
                }
            }
        }

        val cleanedNote = tx.note?.trim()?.takeIf { it.isNotEmpty() }
        if (cleanedNote != null) {
            val noteKey = cleanedNote.lowercase()
            val existing = noteAccs[noteKey]
            val acc = if (existing == null) {
                MutableNoteAcc(
                    display = cleanedNote,
                    normalizedKey = noteKey,
                    count = 1,
                    latestEpochMs = epochMs,
                    latestId = tx.id,
                ).also { noteAccs[noteKey] = it }
            } else {
                existing.count += 1
                if (isNewer(epochMs, tx.id, existing.latestEpochMs, existing.latestId)) {
                    existing.display = cleanedNote
                    existing.latestEpochMs = epochMs
                    existing.latestId = tx.id
                }
                existing
            }

            if (tagKey != null) {
                val link = acc.links[tagKey]
                if (link == null) {
                    acc.links[tagKey] = MutableLinkAcc(
                        tagKey = tagKey,
                        count = 1,
                        latestEpochMs = epochMs,
                        latestId = tx.id,
                    )
                } else {
                    link.count += 1
                    if (isNewer(epochMs, tx.id, link.latestEpochMs, link.latestId)) {
                        link.latestEpochMs = epochMs
                        link.latestId = tx.id
                    }
                }
            }
        }
    }

    val sortedTags = tagAccs.values
        .map {
            TagSuggestionEntry(
                display = it.display,
                normalizedKey = it.normalizedKey,
                count = it.count,
                latestEpochMs = it.latestEpochMs,
                latestId = it.latestId,
            )
        }
        .sortedWith(
            compareByDescending<TagSuggestionEntry> { it.count }
                .thenByDescending { it.latestEpochMs }
                .thenByDescending { it.latestId },
        )

    val sortedNotes = noteAccs.values
        .map { acc ->
            NoteSuggestionEntry(
                display = acc.display,
                normalizedKey = acc.normalizedKey,
                count = acc.count,
                latestEpochMs = acc.latestEpochMs,
                latestId = acc.latestId,
                tagLinks = acc.links.mapValues { (_, link) ->
                    NoteTagLink(
                        tagKey = link.tagKey,
                        count = link.count,
                        latestEpochMs = link.latestEpochMs,
                        latestId = link.latestId,
                    )
                },
            )
        }
        .sortedWith(
            compareByDescending<NoteSuggestionEntry> { it.count }
                .thenByDescending { it.latestEpochMs }
                .thenByDescending { it.latestId },
        )

    return ExpenseAutocompleteIndex(
        tags = sortedTags,
        notes = sortedNotes,
    )
}

private fun isNewer(
    epochMs: Long,
    id: Long,
    otherEpochMs: Long,
    otherId: Long,
): Boolean = epochMs > otherEpochMs || (epochMs == otherEpochMs && id > otherId)
