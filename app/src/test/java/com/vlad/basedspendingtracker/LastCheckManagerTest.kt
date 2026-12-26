package com.vlad.basedspendingtracker

import com.vlad.basedspendingtracker.data.LastCheckManager.Companion.datesToCheck
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class LastCheckManagerTest {
    private val today = LocalDate.of(2026, 12, 5)

    @Test
    fun twoDaysAway_includesToday() {
        assertEquals(
            listOf(Triple(2026, 12, 4), Triple(2026, 12, 5)),
            datesToCheck("2026-12-03", today)
        )
    }

    @Test
    fun alreadyCheckedToday_nothingToDo() {
        assertEquals(emptyList<Triple<Int, Int, Int>>(), datesToCheck("2026-12-05", today))
    }

    @Test
    fun firstRun_checksToday() {
        assertEquals(listOf(Triple(2026, 12, 5)), datesToCheck(null, today))
    }

    @Test
    fun unreadableValue_checksToday() {
        assertEquals(listOf(Triple(2026, 12, 5)), datesToCheck("garbage", today))
    }

    @Test
    fun acrossMonthAndYearEnd() {
        assertEquals(
            listOf(Triple(2026, 12, 31), Triple(2027, 1, 1)),
            datesToCheck("2026-12-30", LocalDate.of(2027, 1, 1))
        )
    }

    @Test
    fun clockMovedBack_nothingToDo() {
        assertEquals(emptyList<Triple<Int, Int, Int>>(), datesToCheck("2026-12-10", today))
    }
}
