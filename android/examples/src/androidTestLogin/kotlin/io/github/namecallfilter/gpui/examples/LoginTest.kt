package io.github.namecallfilter.gpui.examples

import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Android's autofill services hear what each input of the sign-in form holds. */
@RunWith(AndroidJUnit4::class)
class LoginTest {
	@Test
	fun eachInputHasTheAutofillHintsOfWhatItHolds() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			texts(scenario) { texts -> texts.any { it.text == "Sign in" } }
			scenario.onActivity {
				val username = input(it, "Email address")
				val password = input(it, "Password")
				assertArrayEquals(arrayOf(View.AUTOFILL_HINT_USERNAME, View.AUTOFILL_HINT_EMAIL_ADDRESS), username.autofillHints)
				// On Android 15 and later a TextView of a password adds a hint of its own to those it is given.
				assertEquals(listOf(View.AUTOFILL_HINT_PASSWORD), password.autofillHints?.filter { it != "passwordAuto" })
				assertTrue(username.isImportantForAutofill && password.isImportantForAutofill)
			}
		}
	}

	/** The input whose hint is [hint]. */
	private fun input(activity: GpuiActivity, hint: String): EditText =
		checkNotNull(find(activity.findViewById(android.R.id.content), hint)) { "the app shows no input with the hint $hint" }

	private fun find(view: View, hint: String): EditText? = when (view) {
		is EditText -> view.takeIf { it.hint?.toString() == hint }
		is ViewGroup -> (0 until view.childCount).firstNotNullOfOrNull { find(view.getChildAt(it), hint) }
		else -> null
	}
}
