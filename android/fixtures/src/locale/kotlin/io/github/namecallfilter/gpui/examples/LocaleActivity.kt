package io.github.namecallfilter.gpui.examples

import android.content.Context
import android.content.res.Configuration
import android.os.LocaleList
import io.github.namecallfilter.gpui.GpuiActivity

class LocaleActivity : GpuiActivity() {
	override fun attachBaseContext(base: Context) {
		super.attachBaseContext(base)
		locales?.let { applyOverrideConfiguration(Configuration().apply { setLocales(it) }) }
	}

	companion object {
		var locales: LocaleList? = null
	}
}
