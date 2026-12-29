/*
 * Copyright the original author or authors.
 *
 * This program is free software: you can redistribute it and/or modify
 * it under the terms of the GNU General Public License as published by
 * the Free Software Foundation, either version 3 of the License, or
 * (at your option) any later version.
 *
 * This program is distributed in the hope that it will be useful,
 * but WITHOUT ANY WARRANTY; without even the implied warranty of
 * MERCHANTABILITY or FITNESS FOR A PARTICULAR PURPOSE.  See the
 * GNU General Public License for more details.
 *
 * You should have received a copy of the GNU General Public License
 * along with this program.  If not, see <https://www.gnu.org/licenses/>.
 */
package de.pskiwi.avrremote;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.graphics.Rect;
import android.preference.PreferenceManager;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

/**
 * F1 bis F3 bleiben stehen, waehrend auf einer von ihnen "Stopp" steht, und in
 * einer Reihe, wenn ein langer Makroname umbricht. NATIVE, weil Robolectric
 * sonst Text ohne echte Breite misst und nichts umbricht.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
public final class MacroKeysTest {

	private static final int[] KEYS = { R.id.btnMacro1, R.id.btnMacro2,
			R.id.btnMacro3 };

	@Test
	public void nothingMovesWhileRecording() {
		for (String size : new String[] { "de-w360dp-h640dp-port-xhdpi",
				"de-w412dp-h915dp-port-xhdpi", "en-w412dp-h915dp-port-xhdpi",
				"de-w640dp-h360dp-land-xhdpi", "de-w915dp-h412dp-land-xhdpi",
				"de-w1205dp-h753dp-xlarge-land-xhdpi" }) {
			RuntimeEnvironment.setQualifiers(size);
			for (KeyStyle style : KeyStyle.values()) {
				final Activity main = openMain(style);
				final Rect[] before = places(main);
				for (int key : KEYS) {
					final Button button = main.findViewById(key);
					final CharSequence name = button.getText();
					setText(main, button, main
							.getString(R.string.StopRecording));
					assertArrayEquals(size + " " + style, before, places(main));
					setText(main, button, name);
				}
			}
		}
	}

	@Test
	public void longNamesKeepTheRowInLine() {
		for (String size : new String[] { "de-w360dp-h640dp-port-xhdpi",
				"de-w412dp-h915dp-port-xhdpi" }) {
			RuntimeEnvironment.setQualifiers(size);
			for (KeyStyle style : KeyStyle.values()) {
				final Activity main = openMain(style);
				for (int key : KEYS) {
					checkRow(main, key, "Ein ziemlich langer Name für ein Makro",
							size + " " + style);
				}
			}
		}
	}

	private static void checkRow(Activity main, int key, String text,
			String where) {
		final Button button = main.findViewById(key);
		final CharSequence name = button.getText();
		setText(main, button, text);
		assertTrue(where + ": does not wrap, checks nothing", button
				.getLineCount() > 1);
		final Rect[] now = places(main);
		for (Rect place : now) {
			assertEquals(where + " top, " + text, now[0].top, place.top);
			assertEquals(where + " bottom, " + text, now[0].bottom,
					place.bottom);
		}
		setText(main, button, name);
	}

	private static Rect[] places(Activity main) {
		final Rect[] places = new Rect[KEYS.length];
		for (int i = 0; i < KEYS.length; i++) {
			final View key = main.findViewById(KEYS[i]);
			places[i] = new Rect(0, 0, key.getWidth(), key.getHeight());
			((ViewGroup) main.getWindow().getDecorView())
					.offsetDescendantRectToMyCoords(key, places[i]);
		}
		return places;
	}

	private static void setText(Activity main, Button button,
			CharSequence text) {
		button.setText(text);
		ShadowLooper.idleMainLooper();
		final View root = main.getWindow().getDecorView();
		root.measure(View.MeasureSpec.makeMeasureSpec(root.getWidth(),
				View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(
				root.getHeight(), View.MeasureSpec.EXACTLY));
		root.layout(0, 0, root.getWidth(), root.getHeight());
	}

	private static Activity openMain(KeyStyle style) {
		PreferenceManager.getDefaultSharedPreferences(
				RuntimeEnvironment.getApplication()).edit().putBoolean(
				"AVRLookChosen", true).putString("AVRKeyStyle", style.name())
				.commit();
		final Activity main = Robolectric.buildActivity(AVRRemote.class)
				.setup().get();
		ShadowLooper.idleMainLooper();
		return main;
	}
}
