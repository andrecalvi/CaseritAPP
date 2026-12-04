package bo.caserit.nativeapp

import org.junit.Assert.*
import org.junit.Test

class UiFormattingTest {
    @Test fun editingAnAmountKeepsEveryCent() {
        listOf(1L, 49L, 1050L, 1099L, 99999L).forEach { value ->
            assertEquals(value, cents(decimalAmount(value)))
        }
        assertEquals("10.50", decimalAmount(1050))
    }

    @Test fun oddPhotoDimensionsNeverExceedTheServerLimit() {
        listOf(3201 to 2401, 1601 to 1200, 3024 to 4032, 128 to 128, 1600 to 1600).forEach { (width, height) ->
            val sample = photoSampleSize(width, height)
            assertTrue((width - 1) / sample + 1 <= 1600)
            assertTrue((height - 1) / sample + 1 <= 1600)
        }
        assertEquals(1, photoSampleSize(1600, 1600))
    }
}
