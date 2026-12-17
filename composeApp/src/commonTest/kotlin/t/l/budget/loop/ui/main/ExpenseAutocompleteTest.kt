package t.l.budget.loop.ui.main

import kotlinx.datetime.Instant
import t.l.budget.loop.data.db.TransactionEntity
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ExpenseAutocompleteTest {
    private fun tx(
        id: Long,
        epochSeconds: Long,
        note: String?,
        category: String?,
    ): TransactionEntity = TransactionEntity(
        id = id,
        amountMinor = 500L,
        amountDefaultMinor = 500L,
        currency = "EUR",
        date = Instant.fromEpochSeconds(epochSeconds),
        note = note,
        category = category,
    )

    @Test
    fun ranksTagsAndNotesByFrequencyThenRecencyAndDeduplicatesCaseInsensitively() {
        val index = buildExpenseAutocompleteIndex(
            listOf(
                tx(1, 1000, "Rewe", "Groceries"),
                tx(2, 2000, "rewe", "groceries"),
                tx(3, 3000, "satt happen", "lunch"),
                tx(4, 2500, "steam", "gaming"),
                tx(5, 3500, "steam", "gaming"),
            ),
        )

        // Both groceries and gaming appear 2x; gaming is more recent (3500 vs 2000).
        assertEquals(listOf("gaming", "groceries", "lunch"), index.suggestTags(""))
        // Rewe/rewe deduplicated keeping newest casing ("rewe"), ranked behind steam (2x, 3500)
        assertEquals(listOf("steam", "rewe", "satt happen"), index.suggestNotes(""))
    }

    @Test
    fun stripsOffLoopPrefixAndExcludesBareOffLoopFromTagSuggestions() {
        val index = buildExpenseAutocompleteIndex(
            listOf(
                tx(1, 1000, "godaddy", "Off-Loop"),
                tx(2, 2000, "amazon", "Off-Loop · cleaning supplies"),
                tx(3, 3000, "dm", "cleaning supplies"),
            ),
        )

        assertEquals(listOf("cleaning supplies"), index.suggestTags(""))
        assertNull(index.preferredTagForNote("godaddy"))
        assertEquals("cleaning supplies", index.preferredTagForNote("amazon"))
        assertEquals("Off-Loop · cleaning supplies", buildExpenseTag("Off-Loop · cleaning supplies", offLoop = true))
        assertEquals("Off-Loop", buildExpenseTag("Off-Loop", offLoop = true))
    }

    @Test
    fun prioritizesPrefixMatchesOverSubstringMatchesAndHidesExactMatch() {
        val index = buildExpenseAutocompleteIndex(
            listOf(
                tx(1, 1000, "satt happen", "lunch"),
                tx(2, 2000, "satt happen", "lunch"),
                tx(3, 3000, "satt happen", "lunch"),
                tx(4, 1500, "happen burger", "dinner"),
            ),
        )

        assertEquals(listOf("happen burger", "satt happen"), index.suggestNotes("hap"))
        assertEquals(emptyList(), index.suggestNotes("satt happen"))
        assertEquals(emptyList(), index.suggestTags("LUNCH"))
    }

    @Test
    fun prioritizesNotesPairedWithSelectedTagAndReturnsPreferredTagForNote() {
        val index = buildExpenseAutocompleteIndex(
            listOf(
                tx(1, 1000, "rewe", "groceries"),
                tx(2, 2000, "rewe", "groceries"),
                tx(3, 3000, "rewe", "snacks"),
                tx(4, 4000, "satt happen", "lunch"),
                tx(5, 5000, "burger king", "lunch"),
                tx(6, 6000, "satt happen", "lunch"),
            ),
        )

        assertEquals(listOf("satt happen", "burger king", "rewe"), index.suggestNotes("", selectedTag = "lunch"))
        assertEquals("groceries", index.preferredTagForNote("rewe"))
        assertEquals("lunch", index.preferredTagForNote("Satt Happen"))
    }
}
