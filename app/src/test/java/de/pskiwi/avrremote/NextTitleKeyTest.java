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

import java.util.Collections;
import java.util.concurrent.TimeUnit;

import android.app.Activity;
import android.media.AudioAttributes;
import android.media.AudioManager;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.View;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowLooper;

/** The key beside the input is there only while music plays on the device. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 })
public final class NextTitleKeyTest {

	private final AVRApplication app = (AVRApplication) RuntimeEnvironment
			.getApplication();
	private final ShadowAudioManager audio = Shadows.shadowOf(app
			.getSystemService(AudioManager.class));

	@Test
	public void isThereOnlyWhileMusicPlays() {
		PreferenceManager.getDefaultSharedPreferences(app).edit().putBoolean(
				"AVRLookChosen", true).commit();
		final ActivityController<AVRRemote> main = Robolectric.buildActivity(
				AVRRemote.class).setup();
		assertEquals(View.GONE, key(main.get()).getVisibility());

		main.pause();
		audio.setIsMusicActive(true);
		main.resume();
		assertEquals(View.VISIBLE, key(main.get()).getVisibility());

		key(main.get()).performClick();
		assertEquals(2, audio.getDispatchedMediaKeyEvents().size());
		assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, audio
				.getDispatchedMediaKeyEvents().get(0).getKeyCode());

		main.pause();
		audio.setIsMusicActive(false);
		main.resume();
		assertEquals(View.GONE, key(main.get()).getVisibility());
	}

	/** Android 7 looks only when the screen comes to the front. */
	@Test
	@Config(sdk = 35)
	public void comesAndGoesWhileTheScreenIsShown() {
		PreferenceManager.getDefaultSharedPreferences(app).edit().putBoolean(
				"AVRLookChosen", true).commit();
		final Activity main = Robolectric.buildActivity(AVRRemote.class)
				.setup().get();
		play(true);
		assertEquals(View.VISIBLE, key(main).getVisibility());
		play(false);
		assertEquals(View.GONE, key(main).getVisibility());
	}

	@Test
	@Config(sdk = 35, qualifiers = "w280dp-h600dp")
	public void leavesTheInputItsSpaceInANarrowWindow() {
		audio.setIsMusicActive(true);
		PreferenceManager.getDefaultSharedPreferences(app).edit().putBoolean(
				"AVRLookChosen", true).commit();
		assertEquals(View.GONE, key(Robolectric.buildActivity(AVRRemote.class)
				.setup().get()).getVisibility());
	}

	private void play(boolean active) {
		audio.setActivePlaybackConfigurationsFor(active ? Collections
				.singletonList(new AudioAttributes.Builder().setUsage(
						AudioAttributes.USAGE_MEDIA).build()) : Collections
				.<AudioAttributes> emptyList(), true);
		// the answer to the question follows the callback
		audio.setIsMusicActive(active);
		ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS);
	}

	private static View key(Activity main) {
		return main.findViewById(R.id.btnNextTitle);
	}
}
