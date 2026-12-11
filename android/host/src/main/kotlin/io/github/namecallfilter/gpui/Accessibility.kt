package io.github.namecallfilter.gpui

import android.graphics.PointF
import android.graphics.Rect
import android.os.Build
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityManager
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityNodeInfo.AccessibilityAction
import android.view.accessibility.AccessibilityNodeInfo.RangeInfo
import android.widget.Button
import android.widget.CheckBox
import android.widget.ImageView
import android.widget.ProgressBar
import android.widget.RadioButton
import android.widget.SeekBar
import android.widget.Switch
import androidx.core.view.AccessibilityDelegateCompat
import androidx.core.view.ViewCompat
import androidx.core.view.accessibility.AccessibilityEventCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.CollectionInfoCompat
import androidx.core.view.accessibility.AccessibilityNodeInfoCompat.CollectionItemInfoCompat
import kotlin.math.abs

/**
 * What the view of a node tells accessibility services of itself, as the node's props say, beside
 * what Android tells of the view. A list takes only the label and the pane title: it tells services
 * of itself. A vertical scroll container has a delegate of its own, which tells them of its
 * scrolls, and this tells them what that does, and more.
 */
internal class NodeAccessibility(private val gpui: GpuiView) : View.AccessibilityDelegate() {
	var clickable = false
	var label = ""
	var role: Int? = null
	var checked: Int? = null
	var selected: Boolean? = null
	var expanded: Boolean? = null
	var disabled = false
	var range: Wire.ValueRange? = null
	var stateDescription = ""
	var adjustable = false
	var dismissable = false
	var paneTitle = ""
	var selectableGroup = false

	/** Why the node's value is not valid, if it is not, which is empty if the app does not say. */
	var error: String? = null
	var hidden = false

	/** The resource name of the view's node, which UI Automator's `By.res` matches, if it is not empty. */
	var testTag = ""

	/** The labels of the click and the long click that services are offered, if they are not empty. */
	var clickLabel = ""
	var longPressLabel = ""

	/** Whether this tells services nothing that Android does not tell of a view. */
	val isEmpty: Boolean
		get() = !describes && !clickable && !adjustable && !dismissable && paneTitle.isEmpty() && !hidden &&
			!selectableGroup && selected == null

	/** Whether the view needs this as its delegate: while it tells services anything, or has a [testTag] or a label of an action. */
	val isUsed: Boolean
		get() = !isEmpty || testTag.isNotEmpty() || clickLabel.isNotEmpty() || longPressLabel.isNotEmpty()

	private val describes: Boolean
		get() = label.isNotEmpty() || role != null || toggled != null || expanded != null || disabled || range != null ||
			stateDescription.isNotEmpty() || error != null

	/**
	 * Whether the node is told as checked: a node that can be selected and is not a tab is checkable, checked while
	 * it is selected, whatever [checked] says, as Compose's `AndroidComposeViewAccessibilityDelegateCompat` tells
	 * `Selected`, where only a tab is told as selected, as Android's own tabs are.
	 */
	private val toggled: Int?
		get() = selected?.takeIf { role != Wire.Role.TAB }?.let { if (it) Wire.Toggled.TRUE else Wire.Toggled.FALSE } ?: checked

	/**
	 * The string that services read as the node's state where the app gives it none, if it has one: the state that
	 * Compose's `AndroidComposeViewAccessibilityDelegateCompat` gives such a node.
	 */
	val ownState: Int?
		get() {
			val selected = selected
			return when {
				stateDescription.isNotEmpty() -> null
				selected != null && role != Wire.Role.TAB -> if (selected) R.string.gpui_selected else R.string.gpui_not_selected
				checked == Wire.Toggled.MIXED -> R.string.gpui_partially_checked
				role == Wire.Role.SWITCH && checked == Wire.Toggled.TRUE -> R.string.gpui_on
				role == Wire.Role.SWITCH && checked == Wire.Toggled.FALSE -> R.string.gpui_off
				role == Wire.Role.PROGRESS_INDICATOR && range == null -> R.string.gpui_in_progress
				else -> null
			}
		}

	/** Makes [view] tell services what this says, and tells them that it changed in the way [changeType] says. */
	fun applyTo(view: View, changeType: Int) {
		// A text input's label is in its node, as nameInput puts it.
		val description = label.ifEmpty { null }?.takeIf { view !is TextInputView }
		val relabelled = view.contentDescription?.toString() != description
		// Android tells services of a new content description.
		if (relabelled) view.contentDescription = description
		// Android tells services that a pane appeared or went as its view is attached, detached,
		// shown or hidden, or given or cleared its title.
		view.accessibilityPaneTitle = paneTitle.ifEmpty { null }
		if (view is ListView) return
		val own = own(view)
		when {
			isUsed -> view.accessibilityDelegate = this
			own != null -> ViewCompat.setAccessibilityDelegate(view, own)
			else -> view.accessibilityDelegate = null
		}
		// A view that Android would leave out of what it tells services is told of if it describes
		// itself, as one with a content description is. A pane is too, as Android makes it, so that
		// the event of its title being cleared, sent above, still reaches services, and so are a
		// selectable group, which services read the count of its items from, and a view that they
		// can dismiss: from API 29 to 34 Android leaves out a view whose only claim is its delegate,
		// as theirs is.
		view.importantForAccessibility = when {
			hidden -> View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
			describes || paneTitle.isNotEmpty() || selectableGroup || dismissable -> View.IMPORTANT_FOR_ACCESSIBILITY_YES
			else -> View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
		}
		// A screen reader would otherwise stop at the texts in a view that is neither clickable nor
		// labelled, and not tell what the view is.
		view.isScreenReaderFocusable = describes && !hidden
		if (!relabelled) notifyAccessibilityChange(view, changeType)
	}

	override fun onInitializeAccessibilityNodeInfo(host: View, info: AccessibilityNodeInfo) {
		val own = own(host)
		if (own == null) super.onInitializeAccessibilityNodeInfo(host, info)
		else own.onInitializeAccessibilityNodeInfo(host, AccessibilityNodeInfoCompat.wrap(info))
		touchBox(host)?.let { widen(host, info, it) }
		if (testTag.isNotEmpty()) info.viewIdResourceName = testTag
		when (role) {
			Wire.Role.BUTTON -> info.className = Button::class.java.name
			Wire.Role.CHECKBOX -> info.className = CheckBox::class.java.name
			Wire.Role.SWITCH -> info.className = Switch::class.java.name
			Wire.Role.RADIO_BUTTON -> info.className = RadioButton::class.java.name
			Wire.Role.SLIDER -> info.className = SeekBar::class.java.name
			Wire.Role.PROGRESS_INDICATOR -> info.className = ProgressBar::class.java.name
			Wire.Role.IMAGE -> info.className = ImageView::class.java.name
			Wire.Role.HEADING -> info.isHeading = true
			Wire.Role.TAB -> AccessibilityNodeInfoCompat.wrap(info).roleDescription = gpui.resources.getString(R.string.gpui_tab)
		}
		toggled?.let { checked ->
			info.isCheckable = true
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
				info.checked = when (checked) {
					Wire.Toggled.TRUE -> AccessibilityNodeInfo.CHECKED_STATE_TRUE
					Wire.Toggled.MIXED -> AccessibilityNodeInfo.CHECKED_STATE_PARTIAL
					else -> AccessibilityNodeInfo.CHECKED_STATE_FALSE
				}
			} else {
				@Suppress("DEPRECATION") // Its replacement, which can be in part, came in API 36.
				info.isChecked = checked == Wire.Toggled.TRUE
			}
		}
		if (role == Wire.Role.TAB && selected == true) info.isSelected = true
		// A chosen tab or radio button cannot be chosen again, so Compose offers no click on it.
		if ((role == Wire.Role.TAB || role == Wire.Role.RADIO_BUTTON) && selected == true) {
			info.isClickable = false
			info.removeAction(AccessibilityAction.ACTION_CLICK)
		}
		labelAction(info, AccessibilityAction.ACTION_CLICK, clickLabel)
		labelAction(info, AccessibilityAction.ACTION_LONG_CLICK, longPressLabel)
		if (selectableGroup) tellGroup(host, info)
		selected?.let { tellItem(host, info, it) }
		expanded?.let { expanded ->
			if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.BAKLAVA) {
				info.expandedState =
					if (expanded) AccessibilityNodeInfo.EXPANDED_STATE_FULL else AccessibilityNodeInfo.EXPANDED_STATE_COLLAPSED
			}
			if (clickable) info.addAction(if (expanded) AccessibilityAction.ACTION_COLLAPSE else AccessibilityAction.ACTION_EXPAND)
		}
		if (dismissable) info.addAction(AccessibilityAction.ACTION_DISMISS)
		if (disabled) info.isEnabled = false
		if (host is TextInputView && label.isNotEmpty()) nameInput(host, info)
		error?.let { error ->
			info.isContentInvalid = true
			info.error = error.ifEmpty { gpui.resources.getString(R.string.gpui_invalid_input) }
		}
		// Before API 30, which has no state description, the compat node puts it in the node's extras,
		// as Compose's does.
		val state = stateDescription.ifEmpty { ownState?.let(gpui.resources::getString) }
		if (state != null) AccessibilityNodeInfoCompat.wrap(info).stateDescription = state
		range?.let { range ->
			info.rangeInfo = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
				RangeInfo(RangeInfo.RANGE_TYPE_FLOAT, range.min, range.max, range.value)
			} else {
				@Suppress("DEPRECATION") // Its replacement, a constructor, came in API 30.
				RangeInfo.obtain(RangeInfo.RANGE_TYPE_FLOAT, range.min, range.max, range.value)
			}
			if (adjustable) {
				// What Android's seek bar offers, in place of the scrolls forward and backward of a view
				// that scrolls. Its scrolls up and down, or left and right, still scroll it, as Compose's do.
				info.removeAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
				info.removeAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
				info.addAction(AccessibilityAction.ACTION_SET_PROGRESS)
				if (range.value < range.max) info.addAction(AccessibilityAction.ACTION_SCROLL_FORWARD)
				if (range.value > range.min) info.addAction(AccessibilityAction.ACTION_SCROLL_BACKWARD)
			}
		}
	}

	override fun performAccessibilityAction(host: View, action: Int, args: Bundle?): Boolean {
		val node = (host as NodeView).node
		val range = range
		if (adjustable && range != null) {
			when (action) {
				AccessibilityAction.ACTION_SET_PROGRESS.id -> {
					// A value that is missing or not a float is read as NaN.
					val value = args?.getFloat(AccessibilityNodeInfo.ACTION_ARGUMENT_PROGRESS_VALUE, Float.NaN)
					if (value == null || value.isNaN()) return false
					gpui.rangeAction(node, Wire.AccessibilityAction.SET_VALUE, value.coerceIn(range.min, range.max))
					return true
				}
				// A view that scrolls is not scrolled by these: they are steps of its range.
				AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> {
					if (range.value >= range.max) return false
					gpui.rangeAction(node, Wire.AccessibilityAction.INCREMENT, 0f)
					return true
				}
				AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> {
					if (range.value <= range.min) return false
					gpui.rangeAction(node, Wire.AccessibilityAction.DECREMENT, 0f)
					return true
				}
			}
		}
		if (dismissable && action == AccessibilityNodeInfo.ACTION_DISMISS) {
			gpui.dismissAction(node)
			return true
		}
		val expanded = expanded
		if (clickable && expanded != null) {
			when (action) {
				AccessibilityNodeInfo.ACTION_EXPAND -> return !expanded && gpui.accessibilityAction { host.performClick() }
				AccessibilityNodeInfo.ACTION_COLLAPSE -> return expanded && gpui.accessibilityAction { host.performClick() }
			}
		}
		return gpui.accessibilityAction {
			own(host)?.performAccessibilityAction(host, action, args) ?: super.performAccessibilityAction(host, action, args)
		}
	}

	/**
	 * Tells the label of a [TextInputView] with text in its input focus event. TalkBack reads that event by its content
	 * description, or its text if it has none, and not by the node, and that is all it tells of an input that the app moves
	 * focus to. The event keeps the text as its text, where a service takes it from, and has the text and the label as its
	 * content description, or the label alone for a password, whose text is not told. Only the view that sends an event
	 * initializes it, where the views inside one populate it too.
	 */
	override fun onInitializeAccessibilityEvent(host: View, event: AccessibilityEvent) {
		val own = own(host)
		if (own == null) super.onInitializeAccessibilityEvent(host, event) else own.onInitializeAccessibilityEvent(host, event)
		if (event.eventType == AccessibilityEvent.TYPE_VIEW_FOCUSED &&
			host is TextInputView &&
			label.isNotEmpty() &&
			host.text.isNotEmpty()
		) {
			event.contentDescription = if (event.isPassword) label else "${host.text}, $label"
		}
	}

	/**
	 * Tells the label of an empty [TextInputView] in the events it populates, its own and those of a view around it, by
	 * its label and hint in place of the hint that the input itself tells.
	 */
	override fun onPopulateAccessibilityEvent(host: View, event: AccessibilityEvent) {
		val told = event.text.size
		val own = own(host)
		if (own == null) super.onPopulateAccessibilityEvent(host, event) else own.onPopulateAccessibilityEvent(host, event)
		if (host !is TextInputView || label.isEmpty() || host.text.isNotEmpty()) return
		event.text.subList(told, event.text.size).clear()
		event.text.add(inputHint(host))
	}

	/**
	 * Names [input] by the label, and leaves the node's text exactly what the input holds: a screen reader measures an edit
	 * box by its node's text to select all of it, move the cursor to its end and insert into it. TalkBack reads the hint
	 * text of an edit box that is empty and does not show its hint as its text, and the tooltip text of any node, so the
	 * label is the hint text, before the input's own hint, while the input is empty, and the tooltip text once it has
	 * text. The view has no tooltip, so none shows on a long press or a hover. TalkBack reads a password as its content
	 * description and a count of its characters, so a password's label is its content description.
	 */
	private fun nameInput(input: TextInputView, info: AccessibilityNodeInfo) {
		when {
			info.isPassword -> info.contentDescription = label
			input.text.isEmpty() -> {
				info.text = ""
				info.hintText = inputHint(input)
				info.isShowingHintText = false
			}
			else -> info.tooltipText = label
		}
	}

	/** What an empty [input] tells in place of its hint: the label, then the hint. */
	private fun inputHint(input: TextInputView): String =
		listOfNotNull(label, input.hint?.toString()?.ifEmpty { null }).joinToString(", ")

	/** Labels [action] with [text], if it is not empty and [info] offers the action: an action that is added again replaces it. */
	private fun labelAction(info: AccessibilityNodeInfo, action: AccessibilityAction, text: String) {
		if (text.isNotEmpty() && action in info.actionList) info.addAction(AccessibilityAction(action.id, text))
	}

	/** The delegate that [view] has of its own, which this tells services what it does beside. */
	private fun own(view: View): AccessibilityDelegateCompat? = (view as? ScrollYView)?.scrollAccessibility

	/** Tells services that [host], a selectable group, is one row or one column of its items, as Compose does. */
	private fun tellGroup(host: View, info: AccessibilityNodeInfo) {
		val items = items(host as? ParentView ?: return)
		if (items.isEmpty()) return
		val row = isRow(items)
		val count = items.size
		AccessibilityNodeInfoCompat.wrap(info).setCollectionInfo(
			CollectionInfoCompat.obtain(if (row) 1 else count, if (row) count else 1, false, CollectionInfoCompat.SELECTION_MODE_NONE),
		)
	}

	/** Tells services the place of [host], which can be [selected], among the items of the selectable group it is in. */
	private fun tellItem(host: View, info: AccessibilityNodeInfo, selected: Boolean) {
		val group = groupOf(host) ?: return
		val items = items(group)
		val index = items.indexOf(host)
		if (index < 0) return
		val row = isRow(items)
		AccessibilityNodeInfoCompat.wrap(info).setCollectionItemInfo(
			CollectionItemInfoCompat.obtain(if (row) 0 else index, 1, if (row) index else 0, 1, false, selected),
		)
	}

	/**
	 * Tells services that [host]'s bounds are its [box] for touches, in its coordinates, cut where its parent ends, as
	 * Compose tells them a control's box.
	 */
	private fun widen(host: View, info: AccessibilityNodeInfo, box: Rect) {
		val parent = host.parent as? View ?: return
		val inWindow = IntArray(2)
		host.getLocationInWindow(inWindow)
		box.offset(inWindow[0], inWindow[1])
		val shown = Rect()
		if (!parent.getGlobalVisibleRect(shown) || !box.intersect(shown)) return
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) info.setBoundsInWindow(box)
		val onScreen = IntArray(2)
		host.getLocationOnScreen(onScreen)
		box.offset(onScreen[0] - inWindow[0], onScreen[1] - inWindow[1])
		info.setBoundsInScreen(box)
	}
}

/** The view of the nearest node above [view] that tells services anything, if that node is a selectable group. */
private fun groupOf(view: View): ParentView? {
	var parent = view.parent
	while (parent is View) {
		if (tells(parent)) return (parent as? ParentView)?.takeIf { it.accessibility?.selectableGroup == true }
		parent = parent.parent
	}
	return null
}

/**
 * The items of the selectable group [group]: the nearest nodes under it that tell services anything and can be selected,
 * in order.
 */
private fun items(group: ParentView): List<View> =
	told(group.content).filter { (it as? InteractiveView)?.accessibility?.selected != null }

/**
 * The views of the nearest nodes under the views that [content] holds that tell services anything, in order, as
 * Compose's semantics have them: a node that tells nothing is passed through.
 */
private fun told(content: ViewGroup): List<View> =
	(0 until content.childCount).map(content::getChildAt).flatMap { child ->
		if (child is ParentView && !tells(child)) told(child.content) else listOf(child)
	}

/**
 * Whether [view] tells services anything of itself, as a node of Compose's semantics does: what its element tells them,
 * that it scrolls or is a list, or that it is a live region.
 */
private fun tells(view: View): Boolean =
	(view as? InteractiveView)?.accessibility?.isEmpty == false || view is ScrollNode || view is ListView ||
		view.accessibilityLiveRegion != View.ACCESSIBILITY_LIVE_REGION_NONE

/**
 * Whether [items] lie along a row rather than down a column: whether their middles are farther apart across than down,
 * added up from each item to the next, as Compose decides it.
 */
private fun isRow(items: List<View>): Boolean {
	var across = 0f
	var down = 0f
	// Items can be under boxes that tell services nothing, at different depths, so their middles are compared in the window.
	val middles = items.map { item ->
		val inWindow = IntArray(2).also(item::getLocationInWindow)
		PointF(inWindow[0] + item.width / 2f, inWindow[1] + item.height / 2f)
	}
	for ((middle, next) in middles.zipWithNext()) {
		across += abs(next.x - middle.x)
		down += abs(next.y - middle.y)
	}
	return items.size < 2 || down < across
}

/**
 * Tells accessibility services that what [view] tells them of itself changed in the way
 * [changeType], an `AccessibilityEvent.CONTENT_CHANGE_TYPE_`, says, as Android's own views do with
 * a method that it keeps to itself: a view that is a live region tells of the change itself, and
 * any other has the views around it do so. A view tells of a change of its state description or
 * its error itself, as `View.setStateDescription` does, so that the change is not merged with the
 * others in the window and keeps the view as its source.
 */
internal fun notifyAccessibilityChange(view: View, changeType: Int) {
	if (!view.context.getSystemService(AccessibilityManager::class.java).isEnabled) return
	if (view.accessibilityLiveRegion == View.ACCESSIBILITY_LIVE_REGION_NONE &&
		changeType != AccessibilityEventCompat.CONTENT_CHANGE_TYPE_STATE_DESCRIPTION &&
		changeType != ERROR_CHANGE
	) {
		view.parent?.notifySubtreeAccessibilityStateChanged(view, view, changeType)
	} else {
		@Suppress("DEPRECATION") // Its replacement, a constructor, came in API 30.
		val event = AccessibilityEvent.obtain(AccessibilityEvent.TYPE_WINDOW_CONTENT_CHANGED)
		event.contentChangeTypes = changeType
		view.sendAccessibilityEventUnchecked(event)
	}
}

/** The change of a node's error, which is also one of whether its value is valid. */
internal const val ERROR_CHANGE =
	AccessibilityEventCompat.CONTENT_CHANGE_TYPE_ERROR or AccessibilityEventCompat.CONTENT_CHANGE_TYPE_CONTENT_INVALID
