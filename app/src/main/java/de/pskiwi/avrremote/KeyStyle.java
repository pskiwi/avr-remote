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

import java.util.Map;
import java.util.WeakHashMap;

import android.app.Activity;
import android.app.Application;
import android.app.Application.ActivityLifecycleCallbacks;
import android.content.res.Resources.Theme;
import android.os.Bundle;
import de.pskiwi.avrremote.log.Logger;

/**
 * Das Aussehen der Tasten. Flach ist, was AVRTheme mitbringt; die anderen
 * Stile legen sich als Style darueber und tauschen nur die Flaechen aus, die
 * Anordnung ist in allen dieselbe.
 */
public enum KeyStyle {
	Flat(0), Raised(R.style.KeysRaised), Classic(R.style.KeysClassic);

	private KeyStyle(int overlay) {
		this.overlay = overlay;
	}

	public static KeyStyle fromString(String s) {
		if (s == null || s.length() == 0) {
			return Flat;
		}
		try {
			return valueOf(s);
		} catch (IllegalArgumentException x) {
			Logger.error("illegal argument:" + s, x);
			return Flat;
		}
	}

	void applyTo(Theme theme) {
		if (overlay != 0) {
			theme.applyStyle(overlay, true);
		}
	}

	/**
	 * Versorgt jede Activity mit dem eingestellten Stil: onActivityCreated
	 * kommt aus super.onCreate(), also vor setContentView. Wer mit einem
	 * anderen Stil gebaut wurde und wieder nach vorn kommt, wird neu gebaut.
	 */
	public static void install(Application application) {
		application.registerActivityLifecycleCallbacks(new Applier());
	}

	private static final class Applier implements ActivityLifecycleCallbacks {

		@Override
		public void onActivityCreated(Activity activity, Bundle state) {
			final KeyStyle style = AVRSettings.getKeyStyle(activity);
			applied.put(activity, style);
			style.applyTo(activity.getTheme());
		}

		@Override
		public void onActivityResumed(Activity activity) {
			if (applied.get(activity) != AVRSettings.getKeyStyle(activity)) {
				activity.recreate();
			}
		}

		@Override
		public void onActivityStarted(Activity activity) {
		}

		@Override
		public void onActivityPaused(Activity activity) {
		}

		@Override
		public void onActivityStopped(Activity activity) {
		}

		@Override
		public void onActivitySaveInstanceState(Activity activity, Bundle state) {
		}

		@Override
		public void onActivityDestroyed(Activity activity) {
			applied.remove(activity);
		}

		private final Map<Activity, KeyStyle> applied = new WeakHashMap<Activity, KeyStyle>();
	}

	private final int overlay;
}
