package com.fearmikey.garage.ui.fuel

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class FuelRecordSaveValidationTest {

    @Test
    fun `records with a zero cost can be saved, so imported zero-cost fill-ups are editable`() {
        assertTrue(canSaveFuelRecord("88224", "11.210", "0.0"))
        assertTrue(canSaveFuelRecord("88224", "11.210", "0"))
    }

    @Test
    fun `total cost is optional`() {
        assertTrue(canSaveFuelRecord("88224", "11.210", ""))
        assertTrue(canSaveFuelRecord("88224", "11.210", "  "))
    }

    @Test
    fun `a typed cost is still accepted`() {
        assertTrue(canSaveFuelRecord("87791", "9.570", "37.31"))
        assertTrue(canSaveFuelRecord("87791", "9,570", "37,31"))
    }

    @Test
    fun `odometer and a positive volume are still required`() {
        assertFalse(canSaveFuelRecord("", "9.570", "37.31"))
        assertFalse(canSaveFuelRecord("87791", "", "37.31"))
        assertFalse(canSaveFuelRecord("87791", "0", "37.31"))
    }

    @Test
    fun `an unparseable cost blocks saving`() {
        assertFalse(canSaveFuelRecord("87791", "9.570", "."))
    }
}
