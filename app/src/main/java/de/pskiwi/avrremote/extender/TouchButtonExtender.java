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
package de.pskiwi.avrremote.extender;

import android.os.Handler;
import android.view.MotionEvent;
import android.view.View;
import android.view.View.OnTouchListener;
import android.view.ViewConfiguration;
import android.view.ViewParent;

/** Längerer Druck auf Button führt die Aktion mehrfach (alle 200ms) durch */
public final class TouchButtonExtender {
	private TouchButtonExtender() {
	}

	public static void extend(View button, String s, final Runnable r) {
		button.setOnTouchListener(new OnTouchListener() {

			private final Handler mHandler = new Handler();
			/** Der erste Schritt steht noch aus. */
			private boolean pending;
			private final Runnable down = new Runnable() {

				public void run() {
					pending = false;
					r.run();
					mHandler.postDelayed(this, 200);
				}
			};

			public boolean onTouch(View v, MotionEvent event) {
				if (event.getAction() == MotionEvent.ACTION_DOWN) {
					// In einem Fenster zum Schieben beginnt vielleicht gerade
					// das Schieben, dann folgt gleich ein ACTION_CANCEL
					pending = canScroll(v);
					mHandler.postDelayed(down, pending ? ViewConfiguration
							.getTapTimeout() : 0);
				}

				if (event.getAction() == MotionEvent.ACTION_UP
						|| event.getAction() == MotionEvent.ACTION_CANCEL) {
					mHandler.removeCallbacks(down);
					if (pending && event.getAction() == MotionEvent.ACTION_UP) {
						// kuerzer getippt, als gewartet wurde
						r.run();
					}
					pending = false;
				}
				return false;
			}
		});

	}

	private static boolean canScroll(View v) {
		for (ViewParent p = v.getParent(); p instanceof View; p = p.getParent()) {
			final View parent = (View) p;
			if (parent.canScrollVertically(1) || parent.canScrollVertically(-1)) {
				return true;
			}
		}
		return false;
	}

}
