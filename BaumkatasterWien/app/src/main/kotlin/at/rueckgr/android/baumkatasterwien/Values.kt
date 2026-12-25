package at.rueckgr.android.baumkatasterwien

import androidx.compose.runtime.Composable
import androidx.compose.ui.platform.LocalConfiguration
import androidx.core.os.ConfigurationCompat
import java.math.BigDecimal
import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

@Composable
internal fun displayLocale(): Locale =
    ConfigurationCompat.getLocales(LocalConfiguration.current)[0] ?: Locale.getDefault()

internal fun LocalDate.display(locale: Locale): String =
    DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale).format(this)

internal fun Instant.display(locale: Locale): String =
    DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
        .withLocale(locale).withZone(ZoneId.systemDefault()).format(this)

internal fun measurement(min: BigDecimal?, max: BigDecimal?, unit: String, locale: Locale): String? {
    if (min == null && max == null) return null
    val numbers = NumberFormat.getNumberInstance(locale).apply {
        maximumFractionDigits = maxOf(0, min?.scale() ?: 0, max?.scale() ?: 0)
    }
    val value = when {
        min == null -> "≤ ${numbers.format(max)}"
        max == null -> "≥ ${numbers.format(min)}"
        min.compareTo(max) == 0 -> numbers.format(min)
        else -> "${numbers.format(min)}–${numbers.format(max)}"
    }
    return "$value\u00a0$unit"
}
