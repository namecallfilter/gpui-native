package io.github.namecallfilter.gpui.examples

import android.content.Intent
import android.graphics.Rect
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.filters.SdkSuppress
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

/**
 * Three tabs, the inbox, the contacts and the notes, each keep a stack of screens while another is shown. Links open a
 * message, a reply or a contact in its tab with the screens under it, and the app keeps the tabs for the process that
 * Android starts again. The app outlives each test's activity, so each test first opens every tab at its first screen.
 */
@RunWith(AndroidJUnit4::class)
class NavigationTest {
	private val instrumentation = InstrumentationRegistry.getInstrumentation()
	private val context = instrumentation.targetContext

	@Test
	fun aLinkOpensTheScreenItNamesInItsTabWithTheScreensUnderItThatBackGoesThrough() {
		ActivityScenario.launch(GpuiActivity::class.java).use(::reset)
		// A link that starts the activity.
		ActivityScenario.launch<GpuiActivity>(link("contacts/3")).use { scenario ->
			awaitTop(scenario, "Contact 3")
			back()
			awaitTop(scenario, "People")
			// Back at the first screen of another tab than the first shows the first tab.
			back()
			awaitTop(scenario, "Messages")

			// A link that comes to the activity.
			open("inbox/7/reply")
			awaitTop(scenario, "Reply to message 7")
			back()
			awaitTop(scenario, "Message 7")
			back()
			awaitTop(scenario, "Messages")
		}
	}

	// Android shows a gesture's progress to a callback from Android 14 on.
	@SdkSuppress(minSdkVersion = Build.VERSION_CODES.UPSIDE_DOWN_CAKE)
	@Test
	fun aBackGestureMovesTheScreenThatALinkOpenedOutOverTheScreenUnderIt() = byGestures { scenario ->
		reset(scenario)
		withAnimators(scenario) {
			open("inbox/7")
			awaitTop(scenario, "Message 7")
			EdgeFinger(scenario, fromRight = false).use { finger ->
				finger.moveTo(1 / 3f)
				until(scenario, "the gesture to scale message 7 down over the inbox") { activity ->
					screen(activity, "Message 7").scaleX < 0.95f && shown(activity, "Messages")
				}
			}
			awaitTop(scenario, "Messages")
		}
	}

	@Test
	fun eachTabKeepsItsScreensAsTheyWereScrolledAndWhatTheirFieldsHoldWhileAnotherIsShown() = launch { scenario ->
		scenario.onActivity { rows(it).scrollTo(0, 0) }
		instrumentation.waitForIdleSync()
		scenario.onActivity { rows(it).scrollTo(0, ROWS_SCROLLED) }
		val scrolled = onActivity(scenario) { rows(it).scrollY }
		check(scrolled > 0) { "the inbox did not scroll" }
		val row = texts(scenario) { texts -> texts.any { it.text.startsWith("Open message") } }
			.filter { it.text.startsWith("Open message") }
			.let { rows -> rows[rows.size / 2] }
		val message = row.text.removePrefix("Open message ")
		tap(row)
		awaitTop(scenario, "Message $message")

		tap(tab(scenario, "Notes"))
		awaitTop(scenario, "Your notes")
		val typed = "kept ${SystemClock.uptimeMillis() % 1000}"
		val note = field(scenario, "Note")
		scenario.onActivity { note(it).setText("") }
		tap(onScreen(scenario, note))
		until(scenario, "the note to take focus") { note(it).isFocused }
		scenario.onActivity { type(it, typed) }
		until(scenario, "the note to hold \"$typed\"") { note(it).text.toString() == typed }

		tap(tab(scenario, "Inbox"))
		awaitTop(scenario, "Message $message")
		awaitKeyboardGone(scenario)
		back()
		awaitTop(scenario, "Messages")
		assertEquals("the inbox kept how far it was scrolled", scrolled, onActivity(scenario) { rows(it).scrollY })

		tap(tab(scenario, "Notes"))
		awaitTop(scenario, "Your notes")
		assertEquals(typed, onActivity(scenario) { note(it).text.toString() })
	}

	@Test
	fun aReplyReturnsItsTextToTheMessageThatOpenedIt() = launch { scenario ->
		open("inbox/3")
		awaitTop(scenario, "Message 3")
		awaitShown(scenario, "No reply yet")

		tap(shownText(scenario, "Reply"))
		awaitTop(scenario, "Reply to message 3")
		val reply = field(scenario, "Reply")
		tap(onScreen(scenario, reply))
		until(scenario, "the reply to take focus") { reply(it).isFocused }
		scenario.onActivity { type(it, "on my way") }
		until(scenario, "the reply to hold its text") { reply(it).text.toString() == "on my way" }

		tap(shownText(scenario, "Send"))
		awaitTop(scenario, "Message 3")
		awaitShown(scenario, "Replied: on my way")
	}

	@Test
	fun theActivitySavesTheSelectedTabAndTheStackOfEachTabAsTheAppKeepsThem() = launch { scenario ->
		open("inbox/7/reply")
		awaitTop(scenario, "Reply to message 7")
		open("contacts/2")
		awaitTop(scenario, "Contact 2")
		awaitSaved(scenario, """{"tab":1,"stacks":[["Inbox",{"Message":7},{"Reply":7}],["Contacts",{"Contact":2}],["Notes"]]}""")
	}

	/** Runs [test] in an activity with every tab at its first screen and the inbox shown. */
	private fun launch(test: (ActivityScenario<GpuiActivity>) -> Unit) {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			reset(scenario)
			test(scenario)
		}
	}

	/**
	 * Opens every tab at its first screen and shows the inbox. A link that the app was given before can still be on its
	 * way, so this waits for a contact first and then for the state that only the links after it leave.
	 */
	private fun reset(scenario: ActivityScenario<GpuiActivity>) {
		open("contacts/1")
		awaitTop(scenario, "Contact 1")
		for (tab in listOf("notes", "contacts", "inbox")) open(tab)
		awaitSaved(scenario, """{"tab":0,"stacks":[["Inbox"],["Contacts"],["Notes"]]}""")
		awaitTop(scenario, "Messages")
	}

	private fun link(path: String) = Intent(Intent.ACTION_VIEW, Uri.parse("gpui-navigation://$path")).setPackage(context.packageName)

	/** Gives the activity that the app has the link to [path], as a link that comes while the app runs is given. */
	private fun open(path: String) = context.startActivity(link(path).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

	private fun back() = instrumentation.sendKeyDownUpSync(KeyEvent.KEYCODE_BACK)

	/** Waits until the screen titled [title] is the only screen shown, of any tab. */
	private fun awaitTop(scenario: ActivityScenario<GpuiActivity>, title: String) {
		var titles = emptyList<String>()
		until(scenario, "\"$title\" to be the only screen shown, where $titles are") { activity ->
			titles = textViews(activity).filter { it.isShown }.mapNotNull(::textOf).filter(TITLE::matches)
			titles == listOf(title) && screen(activity, title).run { scaleX == 1f && alpha == 1f }
		}
	}

	private fun awaitShown(scenario: ActivityScenario<GpuiActivity>, text: String) =
		until(scenario, "\"$text\" to be shown") { shown(it, text) }

	/** Waits until the activity saves [state] as the app's state, as Android has it do when it stops. */
	private fun awaitSaved(scenario: ActivityScenario<GpuiActivity>, state: String) {
		var saved: String? = null
		until(scenario, "the activity to save $state, where it saves $saved") { activity ->
			val bundle = Bundle()
			instrumentation.callActivityOnSaveInstanceState(activity, bundle)
			saved = bundle.getString("io.github.namecallfilter.gpui.SAVED_STATE")
			saved == state
		}
	}

	/** Where on the screen the shown text [text] is. */
	private fun shownText(scenario: ActivityScenario<GpuiActivity>, text: String): Text {
		awaitShown(scenario, text)
		return onActivity(scenario) { activity ->
			val view = textViews(activity).first { it.isShown && textOf(it) == text }
			Text(text, Rect().also { view.getGlobalVisibleRect(it) })
		}
	}

	/** Where on the screen the tab [name] of the row of tabs is. */
	private fun tab(scenario: ActivityScenario<GpuiActivity>, name: String): Text = shownText(scenario, name)

	private fun onScreen(scenario: ActivityScenario<GpuiActivity>, view: (GpuiActivity) -> View): Text =
		onActivity(scenario) { activity -> Text("", Rect().also { view(activity).getGlobalVisibleRect(it) }) }

	/** The field whose hint is [hint], once it is shown. */
	private fun field(scenario: ActivityScenario<GpuiActivity>, hint: String): (GpuiActivity) -> EditText {
		val find = { activity: GpuiActivity ->
			views(activity.findViewById(android.R.id.content)).filterIsInstance<EditText>().single { it.hint?.toString() == hint }
		}
		until(scenario, "the field \"$hint\" to be shown") { find(it).isShown }
		return find
	}

	private fun shown(activity: GpuiActivity, text: String): Boolean = textViews(activity).any { it.isShown && textOf(it) == text }

	/** What the navigator scales and fades of the screen titled [title], which holds the element that its title is in. */
	private fun screen(activity: GpuiActivity, title: String): View =
		textViews(activity).single { textOf(it) == title }.parent.parent as View

	/** The list of the inbox, which scrolls. */
	private fun rows(activity: GpuiActivity): NestedScrollView =
		generateSequence(textViews(activity).single { textOf(it) == "Open message 1" }.parent) { it.parent }
			.filterIsInstance<NestedScrollView>()
			.first()

	/** The views of the app's texts, and not of its fields. */
	private fun textViews(activity: GpuiActivity): List<View> =
		views(activity.findViewById(android.R.id.content)).filter { it !is ViewGroup && it !is EditText && textOf(it) != null }

	/** The text that [view] shows, which the host tells accessibility services, as a text view of its own does not. */
	private fun textOf(view: View): String? = view.createAccessibilityNodeInfo().text?.toString()

	private fun views(view: View): List<View> =
		if (view is ViewGroup) (0 until view.childCount).flatMap { views(view.getChildAt(it)) } + view else listOf(view)

	/** Waits until [condition] holds of the activity, which is [what]. */
	private fun until(scenario: ActivityScenario<GpuiActivity>, what: String, condition: (GpuiActivity) -> Boolean) =
		await(what) { onActivity(scenario, condition) }

	private companion object {
		/** The titles of the screens. */
		val TITLE = Regex("""Messages|People|Your notes|Message \d+|Reply to message \d+|Contact \d+""")

		/** How far the test scrolls the inbox, in pixels: less than its rows are tall past the screen. */
		const val ROWS_SCROLLED = 600
	}
}
