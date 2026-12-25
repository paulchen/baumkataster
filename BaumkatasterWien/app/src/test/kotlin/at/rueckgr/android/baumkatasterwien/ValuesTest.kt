package at.rueckgr.android.baumkatasterwien

import java.time.LocalDate
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test

class ValuesTest {
    @Test fun formatsBoundsWithoutRoundingOrFillingMissingValues() {
        val locale = Locale.forLanguageTag("de-AT")
        fun height(min: String?, max: String?) =
            measurement(min?.toBigDecimal(), max?.toBigDecimal(), "m", locale)
        assertNull(height(null, null))
        assertEquals("≤ 2,7\u00a0m", height(null, "2.7"))
        assertEquals("≥ 4,1\u00a0m", height("4.1", null))
        assertEquals("0\u00a0m", height("0", "0.0"))
        assertEquals("5,1–8\u00a0m", height("5.1", "8"))
        val exact = "125.500000000000001".toBigDecimal()
        assertEquals("125.500000000000001\u00a0cm", measurement(exact, exact, "cm", Locale.US))
        assertNotEquals(LocalDate.of(2026, 12, 4).display(locale), LocalDate.of(2026, 12, 4).display(Locale.US))
    }

    @Test fun viewportRowsSortByDistanceWithoutLocation() {
        val center = MapCamera(48.0, 16.0, 16.0)
        val far = TreeMarker(7, "WIEN", 16.0, 48.001)
        val near = far.copy(id = 8, latitude = 48.0)
        val rows = nearby(listOf(far, near), center)
        assertEquals(listOf(8L, 7L), rows.map { it.tree.id })
        assertEquals(listOf(0, 111), rows.map { it.metres })
    }
}
