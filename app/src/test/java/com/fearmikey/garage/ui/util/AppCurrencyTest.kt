package com.fearmikey.garage.ui.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AppCurrencyTest {

    @Test
    fun `IDR is in the picker list with the Rp symbol`() {
        val idr = AppCurrency.SUPPORTED_CURRENCIES.single { it.code == "IDR" }
        assertEquals("Rp", idr.symbol)
        assertEquals("Indonesian Rupiah", idr.name)
    }

    @Test
    fun `fromCode resolves IDR to the curated entry`() {
        assertEquals(AppCurrency.IDR, AppCurrency.fromCode("idr"))
    }

    @Test
    fun `picker codes are unique`() {
        val codes = AppCurrency.SUPPORTED_CURRENCIES.map { it.code }
        assertTrue(codes.size == codes.toSet().size)
    }
}
