package io.github.namecallfilter.gpui

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.text.format.DateFormat
import java.time.DayOfWeek
import java.time.Month
import java.time.chrono.Chronology
import java.time.format.DateTimeFormatterBuilder
import java.time.format.DecimalStyle
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.util.Locale

/**
 * How [locale] names the months and the days of the week and writes dates and digits, in the order of the fields of
 * the app's `HostCalendar`, as Compose's `CalendarModelImpl` and `formatWithSkeleton` read them. The patterns of the
 * skeletons are those of the Gregorian calendar, which the app's dates are in, whatever calendar the locale prefers.
 */
internal fun calendarNames(locale: Locale): List<String> {
	val gregorian = Locale.Builder().setLocale(locale).setUnicodeLocaleKeyword("ca", "gregory").build()
	val months = { style: TextStyle -> Month.entries.map { it.getDisplayName(style, locale) } }
	val days = { style: TextStyle -> DayOfWeek.entries.map { it.getDisplayName(style, locale) } }
	val patterns = listOf(
		DateTimeFormatterBuilder.getLocalizedDateTimePattern(FormatStyle.SHORT, null, Chronology.ofLocale(locale), locale),
		DateFormat.getBestDateTimePattern(gregorian, "yMMMM"),
		DateFormat.getBestDateTimePattern(gregorian, "yMMMd"),
		DateFormat.getBestDateTimePattern(gregorian, "yMMMMEEEEd"),
		DecimalStyle.of(locale).zeroDigit.toString(),
	)
	return months(TextStyle.FULL) + months(TextStyle.FULL_STANDALONE) + months(TextStyle.SHORT) +
		days(TextStyle.FULL) + days(TextStyle.FULL_STANDALONE) + days(TextStyle.NARROW_STANDALONE) + patterns
}

/**
 * Calls [changed] on the main thread each time the date, the clock or the time zone changes, until the watch this
 * returns is closed.
 */
internal fun watchDate(context: Context, changed: () -> Unit): AutoCloseable {
	val app = context.applicationContext
	val receiver = object : BroadcastReceiver() {
		override fun onReceive(context: Context, intent: Intent) = changed()
	}
	val filter = IntentFilter().apply {
		addAction(Intent.ACTION_DATE_CHANGED)
		addAction(Intent.ACTION_TIME_CHANGED)
		addAction(Intent.ACTION_TIMEZONE_CHANGED)
	}
	app.registerReceiver(receiver, filter)
	return AutoCloseable { app.unregisterReceiver(receiver) }
}
