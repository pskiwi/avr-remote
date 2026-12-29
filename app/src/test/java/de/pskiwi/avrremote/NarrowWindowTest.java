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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

/** A third of an unfolded foldable in split screen is less than 280 dp wide. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 })
public final class NarrowWindowTest {

	private static final int[] TOP_KEYS = { R.id.btnClose, R.id.btnHome,
			R.id.btnBack, R.id.btnVolDown, R.id.btnVolUp };

	@Test
	@Config(qualifiers = "w278dp-h700dp")
	public void topKeysFitIntoAThird() {
		checkTopKeys();
	}

	/** From here on the arrow gets what the keys beside it leave. */
	@Test
	@Config(qualifiers = "w330dp-h700dp")
	public void topKeysKeepTheirSizeFrom330dp() {
		final Activity activity = Robolectric
				.setupActivity(OnScreenDisplayActivity.class);
		assertEquals(getNaturalWidth(activity.findViewById(R.id.btnClose)),
				activity.findViewById(R.id.btnClose).getWidth());
	}

	private static int getNaturalWidth(View view) {
		view.measure(View.MeasureSpec.UNSPECIFIED, View.MeasureSpec.UNSPECIFIED);
		return view.getMeasuredWidth();
	}

	private static void checkTopKeys() {
		final Activity activity = Robolectric
				.setupActivity(OnScreenDisplayActivity.class);
		final float density = activity.getResources().getDisplayMetrics().density;
		for (int id : TOP_KEYS) {
			final View key = activity.findViewById(id);
			final float width = key.getWidth() / density;
			assertTrue(activity.getResources().getResourceEntryName(id) + ": "
					+ width + " dp", width >= 32);
		}
	}
}
