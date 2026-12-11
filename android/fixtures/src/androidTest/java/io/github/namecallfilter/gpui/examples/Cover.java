package io.github.namecallfilter.gpui.examples;

import android.app.Activity;
import android.content.Intent;

/**
 * An activity of the test package's own process, which covers the app's and finishes when it is started again. It is
 * Java, as that process has only the test APK's classes, and the APK leaves Kotlin's library to the app's.
 */
public final class Cover extends Activity {
	@Override
	protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		finish();
	}
}
