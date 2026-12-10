package io.github.namecallfilter.gpui.examples

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import io.github.namecallfilter.gpui.GpuiActivity

/** Shows the app in [locales], or in the user's if it has none, as an app does that lets the user pick its language. */
class LocaleActivity : GpuiActivity() {
	override fun attachBaseContext(base: Context) {
		super.attachBaseContext(base)
		locales?.let { applyOverrideConfiguration(Configuration().apply { setLocales(it) }) }
	}

	companion object {
		/** What an activity made from now on shows the app in. */
		var locales: LocaleList? = null
	}
}
