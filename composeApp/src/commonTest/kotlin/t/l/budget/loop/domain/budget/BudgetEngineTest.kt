package t.l.budget.loop.domain.budget

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue
import kotlinx.datetime.LocalDate

class BudgetEngineTest {
    private val engine = BudgetEngine()

    @Test
    fun calculateDailyRemainingUsesCarryAndSpend() {
        val remaining = engine.calculateDailyRemaining(
            dailyBudgetMinor = 1000L,
            carryMinor = -100L,
            spentTodayMinor = 200L,
        )
        assertEquals(700L, remaining)
    }

    @Test
    fun monthEndTracksSurplusAndDeficit() {
        assertEquals(250L, engine.monthEndSaved(250L))
        assertEquals(-50L, engine.monthEndSaved(-50L))
    }

    @Test
    fun computesDaysInMonthAndMonthlyCap() {
        assertEquals(29, engine.daysInMonth(LocalDate(2024, 2, 10)))
        assertEquals(28, engine.daysInMonth(LocalDate(2025, 2, 10)))
        assertEquals(30, engine.daysInMonth(LocalDate(2026, 11, 16)))
        assertEquals(54_000L, engine.effectiveMonthlyCapMinor(1800L, null, LocalDate(2026, 11, 16)))
        assertEquals(54_800L, engine.effectiveMonthlyCapMinor(1800L, 54_800L, LocalDate(2026, 11, 16)))
    }

    @Test
    fun resolvesCustomPaydayCycleBoundsAndShortMonthClamping() {
        val midNovCycle = engine.currentCycle(LocalDate(2026, 11, 16), resetDay = 14)
        assertEquals(LocalDate(2026, 11, 14), midNovCycle.start)
        assertEquals(LocalDate(2026, 12, 13), midNovCycle.endInclusive)
        assertEquals(30, engine.daysInCycle(LocalDate(2026, 11, 16), resetDay = 14))
        assertTrue(engine.isLastDayOfMonth(LocalDate(2026, 12, 13), resetDay = 14))
        assertFalse(engine.isLastDayOfMonth(LocalDate(2026, 11, 30), resetDay = 14))

        val prePaydayDecCycle = engine.currentCycle(LocalDate(2026, 12, 5), resetDay = 14)
        assertEquals(LocalDate(2026, 11, 14), prePaydayDecCycle.start)
        assertEquals(LocalDate(2026, 12, 13), prePaydayDecCycle.endInclusive)

        val shortFebCycle = engine.currentCycle(LocalDate(2027, 2, 28), resetDay = 31)
        assertEquals(LocalDate(2027, 2, 28), shortFebCycle.start)
        assertEquals(LocalDate(2027, 3, 30), shortFebCycle.endInclusive)
    }

    @Test
    fun calculatesInfusableCarryOnlyAboveDailyBudget() {
        // Daily 18, carry 20, spent 19 -> remaining 19 -> only 1 infusable
        assertEquals(100L, engine.calculateInfusableCarry(1800L, 2000L, 1900L))
        // Daily 18, carry 20, spent 5 -> remaining 33 -> 15 infusable
        assertEquals(1500L, engine.calculateInfusableCarry(1800L, 2000L, 3300L))
        // Daily 18, carry 20, spent 0 -> remaining 38 -> full 20 infusable
        assertEquals(2000L, engine.calculateInfusableCarry(1800L, 2000L, 3800L))
        // Daily 18, carry 20, spent 20 -> remaining 18 -> 0 infusable
        assertEquals(0L, engine.calculateInfusableCarry(1800L, 2000L, 1800L))
        // Daily 18, carry 20, spent 25 -> remaining 13 -> 0 infusable
        assertEquals(0L, engine.calculateInfusableCarry(1800L, 2000L, 1300L))
        // Negative carry -> 0 infusable
        assertEquals(0L, engine.calculateInfusableCarry(1800L, -500L, 1300L))
    }

    @Test
    fun detectsLastDayOfMonth() {
        assertTrue(engine.isLastDayOfMonth(LocalDate(2025, 1, 31)))
        assertTrue(engine.isLastDayOfMonth(LocalDate(2024, 2, 29)))
        assertFalse(engine.isLastDayOfMonth(LocalDate(2025, 2, 27)))
    }
}
