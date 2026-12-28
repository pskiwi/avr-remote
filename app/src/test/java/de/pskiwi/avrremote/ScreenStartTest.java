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

import static org.junit.Assert.assertFalse;

import android.app.Activity;
import android.content.Context;
import android.content.pm.ActivityInfo;
import android.content.pm.PackageManager;
import android.preference.PreferenceManager;

import org.junit.Rule;
import org.junit.Test;
import org.junit.rules.ErrorCollector;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

/**
 * Öffnet jeden Bildschirm aus dem Manifest in einem simulierten Android, baut
 * ihn wie beim Drehen neu auf und schließt ihn wieder. Findet Abstürze, mehr
 * nicht: ob etwas richtig aussieht oder tut, was es soll, prüft hier niemand.
 *
 * 24 ist minSdk. 35 ist das neueste, was Robolectric mit dem JDK 17 des
 * CI-Builds kann, 36 verlangt JDK 21.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 })
public final class ScreenStartTest {

	@Rule
	public final ErrorCollector errors = new ErrorCollector();

	/** Frisch installiert: kein Modell, keine Adresse. */
	@Test
	public void everyScreenStartsAfterInstallation() throws Exception {
		startEveryScreen();
	}

	@Test
	public void everyScreenStartsWithAReceiver() throws Exception {
		final AVRApplication app = getApp();
		// Port 1 für Telnet und HTTP: auf dem Rechner, der testet, darf nichts
		// antworten
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putString("AVRModel", "AVR-3310")
				.putString("avrip", "127.0.0.1:1:1").commit();
		app.getModelConfigurator().update();
		startEveryScreen();
	}

	private void startEveryScreen() throws Exception {
		final Context ctx = getApp();
		final ActivityInfo[] activities = ctx.getPackageManager()
				.getPackageInfo(ctx.getPackageName(),
						PackageManager.GET_ACTIVITIES).activities;
		for (ActivityInfo info : activities) {
			// Robolectric bringt eigene Activities mit
			if (!info.name.startsWith("de.pskiwi.")) {
				continue;
			}
			try {
				start(Class.forName(info.name).asSubclass(Activity.class));
			} catch (Throwable x) {
				errors.addError(new AssertionError(info.name, x));
			}
		}
	}

	private static void start(Class<? extends Activity> screen) {
		final ActivityController<? extends Activity> controller = Robolectric
				.buildActivity(screen).setup();
		ShadowLooper.idleMainLooper();
		assertFalse("closed itself", controller.get().isFinishing());
		controller.recreate();
		ShadowLooper.idleMainLooper();
		controller.pause().stop().destroy();
	}

	private static AVRApplication getApp() {
		return (AVRApplication) RuntimeEnvironment.getApplication();
	}
}
