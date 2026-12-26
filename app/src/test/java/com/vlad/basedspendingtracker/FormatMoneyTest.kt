package com.vlad.basedspendingtracker

import com.vlad.basedspendingtracker.ui.formatMoney
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import java.util.Locale

class FormatMoneyTest {
    private lateinit var saved: Locale

    @Before
    fun setUp() {
        saved = Locale.getDefault()
        Locale.setDefault(Locale.US)
    }

    @After
    fun tearDown() = Locale.setDefault(saved)

    @Test
    fun dollarsHaveCents() = assertEquals("$1,234.50", formatMoney("$", 1234.5))

    @Test
    fun yenHasNoDecimals() = assertEquals("¥1,000", formatMoney("¥", 1000.0))

    @Test
    fun codeAsSymbol() = assertEquals("KRW15,000", formatMoney("KRW", 15000.0))

    @Test
    fun negativeAmount() = assertEquals("-€10.00", formatMoney("€", -10.0))

    @Test
    fun tinyNegativeIsZero() = assertEquals("$0.00", formatMoney("$", -0.001))

    @Test
    fun unknownSymbolKeepsTwoDecimals() = assertEquals("??5.00", formatMoney("??", 5.0))
}
