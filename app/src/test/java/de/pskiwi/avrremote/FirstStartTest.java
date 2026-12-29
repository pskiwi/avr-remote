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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import android.app.Activity;
import android.content.Intent;
import android.content.SharedPreferences;
import android.preference.PreferenceManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;

/**
 * Der erste Start: nach einem Update erst die Neuigkeiten, dann das Aussehen,
 * dann der Hauptbildschirm. Nach einer Neuinstallation nur das Aussehen.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 })
public final class FirstStartTest {

	@Test
	public void updateShowsTheNewsAndThenTheLook() {
		setLastVersion(130);
		final Intent toNews = startApp();
		assertOpens(NewsActivity.class, toNews);

		// die App vorher beenden: die Seiten kommen noch einmal
		assertOpens(NewsActivity.class, startApp());

		final Activity news = open(NewsActivity.class, toNews);
		news.findViewById(R.id.btnDialogClose).performClick();
		final Intent toLook = Shadows.shadowOf(news).getNextStartedActivity();
		assertOpens(KeyStyleActivity.class, toLook);
		assertFalse("Zurück führt wieder hierher", news.isFinishing());

		// danach nicht noch einmal
		assertOpens(KeyStyleActivity.class, startApp());
		chooseLook(toLook);
	}

	@Test
	public void backFromTheLookReturnsToTheNews() {
		final Activity look = open(KeyStyleActivity.class, KeyStyleActivity
				.createAfterNewsIntent(RuntimeEnvironment.getApplication()));
		look.onBackPressed();
		assertTrue(look.isFinishing());
		assertNull(Shadows.shadowOf(look).getNextStartedActivity());
		assertFalse(AVRSettings.isLookChosen(look));
	}

	@Test
	public void installationAsksForTheLookOnly() {
		final Intent toLook = startApp();
		assertOpens(KeyStyleActivity.class, toLook);
		chooseLook(toLook);
	}

	@Test
	public void newsOpenedLaterJustClose() {
		final Activity news = open(NewsActivity.class, NewsActivity
				.createIntent(RuntimeEnvironment.getApplication()));
		news.findViewById(R.id.btnDialogClose).performClick();
		assertTrue(news.isFinishing());
		assertNull(Shadows.shadowOf(news).getNextStartedActivity());
	}

	private static void chooseLook(Intent intent) {
		final Activity look = open(KeyStyleActivity.class, intent);
		look.findViewById(R.id.btnLookDone).performClick();
		assertOpens(AVRRemote.class, Shadows.shadowOf(look)
				.getNextStartedActivity());
		assertTrue(look.isFinishing());
		assertTrue(AVRSettings.isLookChosen(look));
	}

	/** Startet den Hauptbildschirm, der ohne Aussehen gleich weitergibt. */
	private static Intent startApp() {
		final Activity main = Robolectric.buildActivity(AVRRemote.class)
				.create().get();
		assertTrue(main.isFinishing());
		return Shadows.shadowOf(main).getNextStartedActivity();
	}

	private static Activity open(Class<? extends Activity> screen,
			Intent intent) {
		return Robolectric.buildActivity(screen, intent).setup().get();
	}

	private static void assertOpens(Class<? extends Activity> screen,
			Intent intent) {
		assertEquals(screen.getName(), intent.getComponent().getClassName());
	}

	private static void setLastVersion(int versionCode) {
		final SharedPreferences prefs = PreferenceManager
				.getDefaultSharedPreferences(RuntimeEnvironment
						.getApplication());
		prefs.edit().putInt("AVRLastVersionCode", versionCode).commit();
	}
}
