package io.github.namecallfilter.gpui.examples

import android.accessibilityservice.AccessibilityServiceInfo
import android.os.Build
import android.os.Bundle
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeInfo.RangeInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.SeekBar
import androidx.core.view.accessibility.AccessibilityEventCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.widget.NestedScrollView
import androidx.test.core.app.ActivityScenario
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import io.github.namecallfilter.gpui.GpuiActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AccessibilityTest {
	@Test
	fun theCheckboxTellsItsStateAndAServicesClickChecksIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startUnchecked(scenario)
			val unchecked = onActivity(scenario) { element(it, "Remember me").createAccessibilityNodeInfo() }
			assertEquals(CheckBox::class.java.name, unchecked.className)
			assertTrue(unchecked.isCheckable)
			assertFalse(isChecked(unchecked))

			scenario.onActivity { click(it, "Remember me") }
			shown(scenario, "Status: Remember me on")
			assertTrue(isChecked(onActivity(scenario) { element(it, "Remember me").createAccessibilityNodeInfo() }))
		}
	}

	@Test
	fun turningTheLastNotificationOffTellsServicesThatTheCheckboxForAllOfThemChanged() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startNotificationsOn(scenario)
			scenario.onActivity { click(it, "Email") }
			shown(scenario, "Status: Email off")
			servicesOn(scenario)
			// Android tells services of a change up to a tenth of a second late, so this waits until it
			// has told them of the last one.
			automation.waitForIdle(500, 5_000)

			// Android itself tells services that a view changed when its frame or its background does,
			// and those of Notifications do not change: it goes from checked in part to unchecked.
			automation.executeAndWaitForEvent(
				{ scenario.onActivity { click(it, "Push") } },
				{ event ->
					val source = event.source
					event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
						source != null && holds(source, "Notifications")
				},
				5_000,
			)
		}
	}

	@Test
	fun theNotificationsTellWhetherAllSomeOrNoneOfThemAreOn() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startNotificationsOn(scenario)
			scenario.onActivity { click(it, "Email") }
			shown(scenario, "Status: Email off")
			val some = onActivity(scenario) { element(it, "Notifications").createAccessibilityNodeInfo() }
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
				assertEquals(AccessibilityNodeInfo.CHECKED_STATE_PARTIAL, some.checked)
			} else {
				assertFalse(isChecked(some))
			}

			scenario.onActivity { click(it, "Notifications") }
			shown(scenario, "Status: Notifications on")
			assertTrue(isChecked(onActivity(scenario) { element(it, "Notifications").createAccessibilityNodeInfo() }))
			assertTrue(isChecked(onActivity(scenario) { element(it, "Email").createAccessibilityNodeInfo() }))

			scenario.onActivity { click(it, "Notifications") }
			shown(scenario, "Status: Notifications off")
			val none = onActivity(scenario) { element(it, "Notifications").createAccessibilityNodeInfo() }
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
				assertEquals(AccessibilityNodeInfo.CHECKED_STATE_FALSE, none.checked)
			} else {
				assertFalse(isChecked(none))
			}
			assertFalse(isChecked(onActivity(scenario) { element(it, "Email").createAccessibilityNodeInfo() }))
		}
	}

	@Test
	fun theSliderTellsItsRangeAndAServiceSetsItsValueInTheApp() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startAtHalf(scenario)
			val slider = onActivity(scenario) { volume(it).createAccessibilityNodeInfo() }
			assertEquals(SeekBar::class.java.name, slider.className)
			assertRange(50f, slider)
			assertTrue(AccessibilityAction.ACTION_SET_PROGRESS in slider.actionList)

			assertTrue(onActivity(scenario) { setValue(volume(it), 72.4f) })
			// The app rounds what it is given.
			shown(scenario, "Volume: 72")
			assertRange(72f, onActivity(scenario) { volume(it).createAccessibilityNodeInfo() })
		}
	}

	@Test
	fun aServiceStepsTheSliderAndIsOfferedNoStepPastItsEnd() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startAtHalf(scenario)
			assertTrue(onActivity(scenario) { volume(it).performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null) })
			shown(scenario, "Volume: 55")
			repeat(2) {
				assertTrue(onActivity(scenario) { volume(it).performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD, null) })
			}
			shown(scenario, "Volume: 45")

			// What is not a value is refused.
			assertFalse(onActivity(scenario) { setValue(volume(it), Float.NaN) })
			val set = AccessibilityAction.ACTION_SET_PROGRESS.id
			assertFalse(onActivity(scenario) { volume(it).performAccessibilityAction(set, null) })
			val notAFloat = Bundle()
			notAFloat.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, 80)
			assertFalse(onActivity(scenario) { volume(it).performAccessibilityAction(set, notAFloat) })

			// A value past the end is set as the end.
			assertTrue(onActivity(scenario) { setValue(volume(it), 250f) })
			shown(scenario, "Volume: 100")
			val atEnd = onActivity(scenario) { volume(it).createAccessibilityNodeInfo() }
			assertFalse(AccessibilityAction.ACTION_SCROLL_FORWARD in atEnd.actionList)
			assertTrue(AccessibilityAction.ACTION_SCROLL_BACKWARD in atEnd.actionList)
			assertFalse(onActivity(scenario) { volume(it).performAccessibilityAction(AccessibilityNodeInfo.ACTION_SCROLL_FORWARD, null) })
		}
	}

	@Test
	fun theSliderIsToldAsMutedOrFullAtItsEndsAndServicesAreToldOfEachChange() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startAtHalf(scenario)
			assertEquals(null, onActivity(scenario) { stateDescription(volume(it)) })
			servicesOn(scenario)
			automation.waitForIdle(500, 5_000)

			for ((value, level) in listOf(0f to "Muted", 100f to "Full", 50f to null)) {
				automation.executeAndWaitForEvent(
					{ scenario.onActivity { assertTrue(setValue(volume(it), value)) } },
					// The text in the slider changes too, and a change that Android merged with it would come from
					// the views around the slider.
					{ event ->
						event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
							event.contentChangeTypes == AccessibilityEventCompat.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION &&
							event.source?.contentDescription?.toString() == "Volume"
					},
					5_000,
				)
				assertEquals(level, onActivity(scenario) { stateDescription(volume(it)) })
			}
		}
	}

	@Test
	fun aLineGivenOnlyAStateDescriptionTellsItAndIsOneStopForAScreenReader() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			shown(scenario, "Settings")
			assertEquals("Almost full", onActivity(scenario) { stateDescription(element(it, "Storage")) })
			assertTrue(onActivity(scenario) { element(it, "Storage").createAccessibilityNodeInfo().isScreenReaderFocusable })
		}
	}

	@Test
	fun aSliderThatScrollsIsOfferedStepsOfItsRangeInPlaceOfScrollsForwardAndBackward() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			shown(scenario, "Settings")
			assertTrue(onActivity(scenario) { setValue(textSize(it), 24f) })
			shown(scenario, "Status: Text size 24")
			scenario.onActivity { textSize(it).scrollTo(0, 0) }
			val atLargest = onActivity(scenario) { textSize(it).createAccessibilityNodeInfo() }
			assertEquals(SeekBar::class.java.name, atLargest.className)
			assertEquals(
				setOf(AccessibilityAction.ACTION_SET_PROGRESS, AccessibilityAction.ACTION_SCROLL_BACKWARD, AccessibilityAction.ACTION_SCROLL_DOWN),
				moves(atLargest),
			)

			assertTrue(onActivity(scenario) { setValue(textSize(it), 12f) })
			shown(scenario, "Status: Text size 12")
			scenario.onActivity { textSize(it).run { scrollTo(0, getChildAt(0).height) } }
			val atSmallest = onActivity(scenario) { textSize(it).createAccessibilityNodeInfo() }
			assertEquals(
				setOf(AccessibilityAction.ACTION_SET_PROGRESS, AccessibilityAction.ACTION_SCROLL_FORWARD, AccessibilityAction.ACTION_SCROLL_UP),
				moves(atSmallest),
			)
		}
	}

	@Test
	fun theSectionTellsWhetherItIsExpandedAndAServiceExpandsIt() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startCollapsed(scenario)
			val collapsed = onActivity(scenario) { element(it, "Advanced").createAccessibilityNodeInfo() }
			assertTrue(AccessibilityAction.ACTION_EXPAND in collapsed.actionList)
			assertFalse(AccessibilityAction.ACTION_COLLAPSE in collapsed.actionList)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
				assertEquals(AccessibilityNodeInfo.EXPANDED_STATE_COLLAPSED, collapsed.expandedState)
			}
			assertFalse(onActivity(scenario) { element(it, "Advanced").performAccessibilityAction(AccessibilityNodeInfo.ACTION_COLLAPSE, null) })

			assertTrue(onActivity(scenario) { element(it, "Advanced").performAccessibilityAction(AccessibilityNodeInfo.ACTION_EXPAND, null) })
			shown(scenario, "Developer options")
			val expanded = onActivity(scenario) { element(it, "Advanced").createAccessibilityNodeInfo() }
			assertTrue(AccessibilityAction.ACTION_COLLAPSE in expanded.actionList)
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
				assertEquals(AccessibilityNodeInfo.EXPANDED_STATE_FULL, expanded.expandedState)
			}
			assertFalse(onActivity(scenario) { element(it, "Advanced").performAccessibilityAction(AccessibilityNodeInfo.ACTION_EXPAND, null) })
		}
	}

	@Test
	fun theHeadingTheDisabledButtonAndTheChosenUnitTellWhatTheyAre() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startMetric(scenario)
			val heading = onActivity(scenario) { element(it, "Settings").createAccessibilityNodeInfo() }
			assertTrue(heading.isHeading)
			// A screen reader stops at the heading and the button, which are neither clickable nor
			// labelled, and not only at their texts.
			assertTrue(heading.isScreenReaderFocusable)
			val delete = onActivity(scenario) { element(it, "Delete account").createAccessibilityNodeInfo() }
			assertTrue(delete.isScreenReaderFocusable)
			assertEquals(Button::class.java.name, delete.className)
			assertFalse(delete.isEnabled)
			// It cannot be clicked, so a service is not offered to expand it.
			assertFalse(AccessibilityAction.ACTION_EXPAND in delete.actionList)
			assertEquals(listOf(true, false), onActivity(scenario) { units(it) })

			scenario.onActivity { click(it, "Imperial") }
			shown(scenario, "Status: Units Imperial")
			assertEquals(listOf(false, true), onActivity(scenario) { units(it) })
			// A unit that is no longer chosen tells nothing of itself, and Android decides again whether it
			// is told of.
			assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_AUTO, onActivity(scenario) { element(it, "Metric").importantForAccessibility })
			assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_YES, onActivity(scenario) { element(it, "Imperial").importantForAccessibility })
		}
	}

	@Test
	fun theChosenTabIsSelectedAndOffersNoClickWhereTheOtherOffersOne() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startGeneral(scenario)
			assertTabs(scenario, chosen = "General", other = "Privacy")

			assertTrue(onActivity(scenario) { element(it, "Privacy").performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK, null) })
			shown(scenario, "Status: Tab Privacy")
			assertTabs(scenario, chosen = "Privacy", other = "General")
		}
	}

	@Test
	fun aTabThatBecomesChosenTellsServicesItWasSelected() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startGeneral(scenario)
			servicesOn(scenario)
			automation.waitForIdle(500, 5_000)

			automation.executeAndWaitForEvent(
				{ scenario.onActivity { click(it, "Privacy") } },
				{ event ->
					val source = event.source
					event.eventType == AccessibilityEvent.TYPE_VIEW_SELECTED && source != null && shows(source, "Privacy")
				},
				5_000,
			)
		}
	}

	@Test
	fun theStatusLineIsALiveRegionThatTellsServicesWhenItsTextChanges() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startUnchecked(scenario)
			val status = onActivity(scenario) { element(it, "Status: Remember me off") }
			assertEquals(View.ACCESSIBILITY_LIVE_REGION_POLITE, onActivity(scenario) { status.accessibilityLiveRegion })
			servicesOn(scenario)

			val event = automation.executeAndWaitForEvent(
				{ scenario.onActivity { click(it, "Remember me") } },
				{ event ->
					val source = event.source
					event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
						source != null &&
						source.childCount == 1 &&
						source.getChild(0)?.text?.toString() == "Status: Remember me on"
				},
				5_000,
			)
			assertTrue(event.contentChangeTypes and AccessibilityEvent.CONTENT_CHANGE_TYPE_SUBTREE != 0)
		}
	}

	@Test
	fun theNameInputIsKnownByItsLabelBeforeItsHintAndAfterTheTypedText() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startName(scenario, required = false, name = "")
			val empty = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
			assertEquals(
				listOf("Name, First and last", "Name, First and last", "true", null),
				listOf(empty.text?.toString(), empty.hintText?.toString(), empty.isShowingHintText.toString(), empty.contentDescription),
			)
			assertEquals(null, onActivity(scenario) { nameInput(it).contentDescription })

			startName(scenario, required = false, name = "Ada")
			val typed = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
			assertEquals(
				listOf("Ada, Name", null, "false", null),
				listOf(typed.text?.toString(), typed.hintText?.toString(), typed.isShowingHintText.toString(), typed.contentDescription),
			)
			assertFalse(typed.isContentInvalid)
		}
	}

	@Test
	fun aSelectionThatAServiceSetsIsInTheTypedTextOfALabelledInput() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startName(scenario, required = false, name = "Ada Lovelace")
			val arguments = Bundle()
			arguments.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_START_INT, 4)
			arguments.putInt(AccessibilityNodeInfo.ACTION_ARGUMENT_SELECTION_END_INT, 12)
			assertTrue(onActivity(scenario) { nameInput(it).performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_SELECTION, arguments) })

			assertEquals(listOf(4, 12), onActivity(scenario) { listOf(nameInput(it).selectionStart, nameInput(it).selectionEnd) })
			val input = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
			val text = checkNotNull(input.text) { "the input tells no text" }
			assertEquals("Lovelace", text.substring(input.textSelectionStart, input.textSelectionEnd))
		}
	}

	@Test
	fun aTextThatAServiceSetsInALabelledInputIsTheNameAlone() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startName(scenario, required = true, name = "")
			val arguments = Bundle()
			arguments.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, "Grace")
			assertTrue(onActivity(scenario) { nameInput(it).performAccessibilityAction(AccessibilityNodeInfo.ACTION_SET_TEXT, arguments) })

			assertEquals("Grace", onActivity(scenario) { nameInput(it).text.toString() })
			// The app hears the name: it is no longer missing, nor too long, as it would be with the label in it.
			await("the app to hear the name") {
				val input = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
				!input.isContentInvalid && input.text?.toString() == "Grace, Name (required)"
			}
		}
	}

	@Test
	fun aHiddenNameIsKnownByItsLabelAndItsTextIsNotTold() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startName(scenario, required = false, name = "Ada", hidden = true)
			val input = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
			assertTrue(input.isPassword)
			assertEquals("Name", input.contentDescription?.toString())
			assertFalse("the node tells the name in ${input.text}", input.text?.contains("Ada") == true)
			assertFalse("the node tells the label in ${input.text}", input.text?.contains("Name") == true)
			assertEquals(null, onActivity(scenario) { nameInput(it).contentDescription })
		}
	}

	@Test
	fun aChangeOfOnlyTheNameInputsLabelIsToldToServices() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startName(scenario, required = false, name = "Ada")
			servicesOn(scenario)
			// Android holds a change back for a moment and gives the views that change meanwhile one source,
			// the view that holds them all, so the change of the typed text is let go first. The checkbox
			// beside the input changes too, and a change of its own would have only the checkbox as its source.
			automation.waitForIdle(500, 10_000)

			automation.executeAndWaitForEvent(
				{ scenario.onActivity { click(it, "Require name") } },
				{ event ->
					val source = event.source
					event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
						source != null &&
						holdsText(source, "Ada, Name (required)")
				},
				5_000,
			)
			assertFalse(onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo().isContentInvalid })
		}
	}

	@Test
	fun aRequiredNameThatIsEmptiedIsInErrorAndTheInputTellsServicesSoItself() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startName(scenario, required = true, name = "Ada")
			servicesOn(scenario)

			val event = automation.executeAndWaitForEvent(
				{ scenario.onActivity { nameInput(it).setText("") } },
				{ event ->
					event.eventType == AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED &&
						event.contentChangeTypes and AccessibilityEventCompat.CONTENT_CHANGE_TYPE_ERROR != 0
				},
				5_000,
			)
			// The input sends the change itself. Merged with other changes, its source could be a view around the input,
			// and a service reads the error of the source, which that view has none of.
			assertEquals(
				AccessibilityEventCompat.CONTENT_CHANGE_TYPE_ERROR or AccessibilityEventCompat.CONTENT_CHANGE_TYPE_CONTENT_INVALID,
				event.contentChangeTypes,
			)
			assertEquals("Name (required), First and last", event.source?.text?.toString())
			val input = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
			assertTrue(input.isContentInvalid)
			assertEquals("Enter a name", input.error?.toString())
		}
	}

	@Test
	fun aNameTooLongIsNotValidAndHasNoErrorText() {
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startName(scenario, required = false, name = "Ada Augusta King, Countess of Lovelace")
			val input = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
			assertTrue(input.isContentInvalid)
			assertEquals(null, input.error)
		}
	}

	@Test
	fun theCardPreviewAndTheButtonInItAreNotSeenByServices() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			shown(scenario, "Card preview")
			val preview = onActivity(scenario) { element(it, "Card preview") }
			val button = onActivity(scenario) { element(it, "Try it") }
			// The preview is hidden and tells nothing else, and its button is hidden too, and labelled.
			assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, onActivity(scenario) { preview.importantForAccessibility })
			assertEquals(View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS, onActivity(scenario) { button.importantForAccessibility })
			assertFalse(onActivity(scenario) { button.isScreenReaderFocusable })
			servicesOn(scenario)

			// A screen reader sees only the views that are important for accessibility.
			val info = automation.serviceInfo
			val flags = info.flags
			info.flags = flags and AccessibilityServiceInfo.FLAG_INCLUDE_NOT_IMPORTANT_VIEWS.inv()
			automation.serviceInfo = info
			try {
				val seen = accessibleTexts()
				assertTrue("a service finds the texts around the preview in $seen", "Require name" in seen)
				assertFalse("a service finds the preview in $seen", "Card preview" in seen || "Try it" in seen)
			} finally {
				info.flags = flags
				automation.serviceInfo = info
			}
		}
	}

	@Test
	fun theExpandedSectionIsAPaneThatTellsServicesWhenItAppearsAndGoes() {
		val automation = InstrumentationRegistry.getInstrumentation().uiAutomation
		ActivityScenario.launch(GpuiActivity::class.java).use { scenario ->
			startCollapsed(scenario)
			servicesOn(scenario)

			val appeared = automation.executeAndWaitForEvent(
				{ scenario.onActivity { click(it, "Advanced") } },
				{ paneChanged(it, AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_APPEARED) },
				5_000,
			)
			assertEquals("Advanced settings", appeared.source?.paneTitle?.toString())
			automation.executeAndWaitForEvent(
				{ scenario.onActivity { click(it, "Advanced") } },
				{ paneChanged(it, AccessibilityEvent.CONTENT_CHANGE_TYPE_PANE_DISAPPEARED) },
				5_000,
			)
		}
	}

	/** Waits until the app shows [text]. */
	private fun shown(scenario: ActivityScenario<GpuiActivity>, text: String) {
		texts(scenario) { texts -> texts.any { it.text == text } }
	}

	// The app's state outlasts an activity, so each test starts by putting what it reads in a known
	// state, as a service would.

	/** Leaves Remember me unchecked, by the clicks that the status line then tells of. */
	private fun startUnchecked(scenario: ActivityScenario<GpuiActivity>) {
		shown(scenario, "Settings")
		if (!isChecked(onActivity(scenario) { element(it, "Remember me").createAccessibilityNodeInfo() })) {
			scenario.onActivity { click(it, "Remember me") }
			shown(scenario, "Status: Remember me on")
		}
		scenario.onActivity { click(it, "Remember me") }
		shown(scenario, "Status: Remember me off")
	}

	/** Turns every notification on, by a click on the checkbox for all of them unless they are. */
	private fun startNotificationsOn(scenario: ActivityScenario<GpuiActivity>) {
		shown(scenario, "Settings")
		if (isChecked(onActivity(scenario) { element(it, "Notifications").createAccessibilityNodeInfo() })) return
		scenario.onActivity { click(it, "Notifications") }
		shown(scenario, "Status: Notifications on")
	}

	private fun startAtHalf(scenario: ActivityScenario<GpuiActivity>) {
		shown(scenario, "Settings")
		assertTrue(onActivity(scenario) { setValue(volume(it), 50f) })
		shown(scenario, "Volume: 50")
	}

	private fun startCollapsed(scenario: ActivityScenario<GpuiActivity>) {
		shown(scenario, "Settings")
		val advanced = onActivity(scenario) { element(it, "Advanced").createAccessibilityNodeInfo() }
		if (AccessibilityAction.ACTION_COLLAPSE !in advanced.actionList) return
		assertTrue(onActivity(scenario) { element(it, "Advanced").performAccessibilityAction(AccessibilityNodeInfo.ACTION_COLLAPSE, null) })
		texts(scenario) { texts -> texts.none { it.text == "Developer options" } }
	}

	private fun startGeneral(scenario: ActivityScenario<GpuiActivity>) {
		shown(scenario, "Settings")
		scenario.onActivity { click(it, "General") }
		shown(scenario, "Status: Tab General")
	}

	private fun startMetric(scenario: ActivityScenario<GpuiActivity>) {
		shown(scenario, "Settings")
		scenario.onActivity { click(it, "Metric") }
		shown(scenario, "Status: Units Metric")
	}

	/**
	 * Requires a name or not, as [required] says, and hides it or not, as [hidden] says, by clicks on the checkboxes,
	 * and gives the input [name], as the user would type it, and waits until the app has shown them all.
	 */
	private fun startName(scenario: ActivityScenario<GpuiActivity>, required: Boolean, name: String, hidden: Boolean = false) {
		shown(scenario, "Require name")
		setCheckbox(scenario, "Require name", required, "Name required")
		setCheckbox(scenario, "Hide name", hidden, "Name hidden")
		scenario.onActivity { nameInput(it).setText(name) }
		val label = if (required) "Name (required)" else "Name"
		val invalid = required && name.isEmpty() || name.length > 20
		await("the name input as the app has it") {
			val input = onActivity(scenario) { nameInput(it).createAccessibilityNodeInfo() }
			val named = when {
				hidden -> input.isPassword && input.contentDescription?.toString() == label
				name.isEmpty() -> input.text?.toString() == "$label, First and last"
				else -> input.text?.toString() == "$name, $label"
			}
			named && input.isContentInvalid == invalid
		}
	}

	/** Checks the checkbox [label] or not, as [on] says, by a click that the status line then tells of as [status]. */
	private fun setCheckbox(scenario: ActivityScenario<GpuiActivity>, label: String, on: Boolean, status: String) {
		if (isChecked(onActivity(scenario) { element(it, label).createAccessibilityNodeInfo() }) == on) return
		scenario.onActivity { click(it, label) }
		shown(scenario, "Status: $status ${if (on) "on" else "off"}")
	}

	/** The view of the input of a name, the app's only text input. */
	private fun nameInput(activity: GpuiActivity): EditText =
		checkNotNull(firstInput(activity.findViewById(android.R.id.content))) { "the app shows no text input" }

	private fun firstInput(view: View): EditText? {
		if (view is EditText) return view
		if (view !is ViewGroup) return null
		return (0 until view.childCount).firstNotNullOfOrNull { firstInput(view.getChildAt(it)) }
	}

	/** Whether [node], or a node under it, has the text [text]. */
	private fun holdsText(node: AccessibilityNodeInfo, text: String): Boolean =
		node.text?.toString() == text ||
			(0 until node.childCount).any { index -> node.getChild(index)?.let { holdsText(it, text) } == true }

	/** Waits until the app's process hears that an accessibility service is on, as the tests' own is. */
	private fun servicesOn(scenario: ActivityScenario<GpuiActivity>) {
		val deadline = SystemClock.uptimeMillis() + 10_000
		while (!onActivity(scenario) { it.getSystemService(AccessibilityManager::class.java).isEnabled }) {
			check(SystemClock.uptimeMillis() < deadline) { "the app never heard that a service is on" }
			SystemClock.sleep(16)
		}
	}

	/** Whether [event] tells that the pane titled Advanced settings changed as [change] says. */
	private fun paneChanged(event: AccessibilityEvent, change: Int): Boolean =
		event.eventType == AccessibilityEvent.TYPE_WINDOW_STATE_CHANGED &&
			event.contentChangeTypes and change != 0 &&
			event.text.map { it.toString() } == listOf("Advanced settings")

	/** Whether [node], or a node under it, is the element whose only child is the text [label]. */
	private fun holds(node: AccessibilityNodeInfo, label: String): Boolean =
		shows(node, label) || (0 until node.childCount).any { index -> node.getChild(index)?.let { holds(it, label) } == true }

	/** Whether [node] is the element whose only child is the text [label]. */
	private fun shows(node: AccessibilityNodeInfo, label: String): Boolean =
		node.childCount == 1 && node.getChild(0)?.text?.toString() == label

	/** The view of the slider, which is labelled rather than given a text of its own. */
	private fun volume(activity: GpuiActivity): View =
		checkNotNull(labelled(activity.findViewById(android.R.id.content), "Volume")) { "nothing is labelled Volume" }

	private fun labelled(view: View, label: String): View? {
		if (view.contentDescription?.toString() == label) return view
		if (view !is ViewGroup) return null
		return (0 until view.childCount).firstNotNullOfOrNull { labelled(view.getChildAt(it), label) }
	}

	/** What [view] tells services as its state in place of what they would make of it, if it tells anything. */
	private fun stateDescription(view: View): String? =
		AccessibilityNodeInfoCompat.wrap(view.createAccessibilityNodeInfo()).stateDescription?.toString()

	/** The view of the box of sample text, which scrolls and is a slider of the text's size. */
	private fun textSize(activity: GpuiActivity): NestedScrollView =
		checkNotNull(labelled(activity.findViewById(android.R.id.content), "Text size")) { "nothing is labelled Text size" } as NestedScrollView

	/** Has a service set the value of [slider] to [value], and returns whether the slider took the action. */
	private fun setValue(slider: View, value: Float): Boolean {
		val arguments = Bundle()
		arguments.putFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, value)
		return slider.performAccessibilityAction(AccessibilityAction.ACTION_SET_PROGRESS.id, arguments)
	}

	/** The actions that [info] offers to set its value, step it or scroll it up or down. */
	private fun moves(info: AccessibilityNodeInfo): Set<AccessibilityAction> =
		info.actionList.intersect(
			setOf(
				AccessibilityAction.ACTION_SET_PROGRESS,
				AccessibilityAction.ACTION_SCROLL_FORWARD,
				AccessibilityAction.ACTION_SCROLL_BACKWARD,
				AccessibilityAction.ACTION_SCROLL_UP,
				AccessibilityAction.ACTION_SCROLL_DOWN,
			),
		)

	/** Whether each of the metric and the imperial units is told as the one chosen. */
	private fun units(activity: GpuiActivity): List<Boolean> =
		listOf("Metric", "Imperial").map { element(activity, it).createAccessibilityNodeInfo().isSelected }

	/** Checks that the tab [chosen] is told as selected and offers no click, and the tab [other] as not and offers one. */
	private fun assertTabs(scenario: ActivityScenario<GpuiActivity>, chosen: String, other: String) {
		for ((tab, selected) in listOf(chosen to true, other to false)) {
			val info = onActivity(scenario) { element(it, tab).createAccessibilityNodeInfo() }
			assertEquals(
				"$tab is selected, clickable and offers a click",
				listOf(selected, !selected, !selected),
				listOf(info.isSelected, info.isClickable, AccessibilityAction.ACTION_CLICK in info.actionList),
			)
			assertFalse("$tab is told as selected and not as checked", info.isCheckable)
		}
	}

	private fun assertRange(value: Float, info: AccessibilityNodeInfo) {
		val range = checkNotNull(info.rangeInfo) { "the slider tells no range" }
		assertEquals(RangeInfo.RANGE_TYPE_FLOAT, range.type)
		assertEquals(0f, range.min)
		assertEquals(100f, range.max)
		assertEquals(value, range.current)
	}

	/** Whether [info] is checked, as Android tells it from API 36 on, and before. */
	private fun isChecked(info: AccessibilityNodeInfo): Boolean =
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
			info.checked == AccessibilityNodeInfo.CHECKED_STATE_TRUE
		} else {
			@Suppress("DEPRECATION")
			info.isChecked
		}
}
