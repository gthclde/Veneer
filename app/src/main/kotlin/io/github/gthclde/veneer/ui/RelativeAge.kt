package io.github.gthclde.veneer.ui

import android.icu.text.DateFormat
import android.icu.text.DisplayContext
import android.icu.text.RelativeDateTimeFormatter
import android.icu.util.ULocale
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import io.github.gthclde.veneer.R
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Date
import kotlin.math.abs

/** How long ago something was, in the steps YouTube uses (issue #53). */
enum class AgeUnit { NOW, MINUTES, HOURS, DAYS, WEEKS, MONTHS, YEARS }

/** [future]: "in 2 hours" instead of "2 hours ago" (a scheduled stream). */
data class Age(val unit: AgeUnit, val amount: Int, val future: Boolean = false)

/**
 * The step for [thenMs] seen from [nowMs]: under a minute either way is "now", then minutes,
 * hours, days up to a week, weeks up to a month, months up to a year, years.
 */
fun ageOf(thenMs: Long, nowMs: Long): Age {
    val future = thenMs - nowMs >= 60_000
    val seconds = abs(nowMs - thenMs) / 1000
    val days = seconds / 86_400
    val age = when {
        seconds < 60 -> Age(AgeUnit.NOW, 0)
        seconds < 3_600 -> Age(AgeUnit.MINUTES, (seconds / 60).toInt())
        seconds < 86_400 -> Age(AgeUnit.HOURS, (seconds / 3_600).toInt())
        days < 7 -> Age(AgeUnit.DAYS, days.toInt())
        days < 30 -> Age(AgeUnit.WEEKS, (days / 7).toInt())
        days < 365 -> Age(AgeUnit.MONTHS, (days / 30).toInt().coerceIn(1, 11))
        else -> Age(AgeUnit.YEARS, (days / 365).toInt())
    }
    return if (future && age.unit != AgeUnit.NOW) age.copy(future = true) else age
}

/**
 * "2 hr. ago" ("vor 2 Std."), "in 2 hr." or "just now", in the app's text language, not the
 * device's, and written for the middle of a line ("Gesehen vor 2 Std.", not "Vor"). The short
 * style keeps "268.000 Aufrufe · vor 20 Std." on one line in German, which has no short form
 * for thousands; YouTube's own list texts are short too ("8mo ago").
 */
@Composable
fun relativeAge(epochMillis: Long): String {
    val age = ageOf(epochMillis, System.currentTimeMillis())
    if (age.unit == AgeUnit.NOW) return stringResource(R.string.age_just_now)
    val locale = textLocale()
    val formatter = remember(locale) {
        RelativeDateTimeFormatter.getInstance(
            ULocale.forLocale(locale),
            null,
            RelativeDateTimeFormatter.Style.SHORT,
            DisplayContext.CAPITALIZATION_FOR_MIDDLE_OF_SENTENCE,
        )
    }
    val unit = when (age.unit) {
        AgeUnit.MINUTES -> RelativeDateTimeFormatter.RelativeUnit.MINUTES
        AgeUnit.HOURS -> RelativeDateTimeFormatter.RelativeUnit.HOURS
        AgeUnit.DAYS -> RelativeDateTimeFormatter.RelativeUnit.DAYS
        AgeUnit.WEEKS -> RelativeDateTimeFormatter.RelativeUnit.WEEKS
        AgeUnit.MONTHS -> RelativeDateTimeFormatter.RelativeUnit.MONTHS
        else -> RelativeDateTimeFormatter.RelativeUnit.YEARS
    }
    val direction = if (age.future) RelativeDateTimeFormatter.Direction.NEXT else RelativeDateTimeFormatter.Direction.LAST
    return formatter.format(age.amount.toDouble(), direction, unit)
}

/** A date and time ("Sat, Nov 29, 4:25 PM"; "Sa., 29. Nov., 16:25") in the app's text language. */
@Composable
fun dateTimeText(epochMillis: Long): String {
    val locale = textLocale()
    val format = remember(locale) { DateFormat.getInstanceForSkeleton("EEEMMMdjmm", locale) }
    return format.format(Date(epochMillis))
}

/** A date ("Dec 3, 2026"; "03.12.2026") in the app's text language. */
@Composable
fun dateText(date: LocalDate): String {
    val locale = textLocale()
    val format = remember(locale) { DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale) }
    return date.format(format)
}
