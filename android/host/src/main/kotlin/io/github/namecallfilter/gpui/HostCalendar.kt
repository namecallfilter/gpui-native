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

// Order must match Rust HostCalendar fields; force Gregorian skeletons since the app uses Gregorian dates.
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
