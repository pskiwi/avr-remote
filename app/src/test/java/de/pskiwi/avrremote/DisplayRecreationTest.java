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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.content.Intent;
import android.os.Bundle;
import android.preference.PreferenceManager;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import de.pskiwi.avrremote.core.InData;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState.InputSelect;

/**
 * The display screen is recreated by folding, unfolding and rotating, possibly
 * after the connection was closed and the input forgotten with it. It has to
 * stay the screen it was.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 })
public final class DisplayRecreationTest {

	private final AVRApplication app = (AVRApplication) RuntimeEnvironment
			.getApplication();
	private InputSelect input;

	@Before
	public void selectNetwork() {
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putString("AVRModel", "AVR-3310").commit();
		app.getModelConfigurator().update();
		input = app.getAvrState().getState(Zone.Main, InputSelect.class);
		input.update(new InData("NET/USB"));
	}

	/**
	 * Only whether the screen can still build the dialog the platform asks it
	 * for: Robolectric replaces showDialog() and restores nothing.
	 */
	@Test
	public void searchCanBeRestoredAfterADisconnect() {
		final ActivityController<OnScreenDisplayActivity> controller = open();

		input.reset();
		controller.recreate();

		assertNotNull(controller.get().onCreateDialog(
				RestorableDialog.CLASSIC_SEARCH, new Bundle()));
	}

	/** The second recreation must not forget what the first one restored. */
	@Test
	public void keysWorkAfterTwoRecreationsWithoutConnection() {
		final ActivityController<OnScreenDisplayActivity> controller = open();

		input.reset();
		controller.recreate();
		controller.recreate();

		assertTrue(controller.get().findViewById(R.id.btnSearch)
				.hasOnClickListeners());
	}

	/** Once the receiver has answered, its input counts and not the old one. */
	@Test
	public void newInputWinsOverTheSavedDisplay() {
		final ActivityController<OnScreenDisplayActivity> controller = open();

		input.update(new InData("CD"));
		controller.recreate();

		assertFalse(controller.get().findViewById(R.id.btnSearch)
				.hasOnClickListeners());
	}

	private ActivityController<OnScreenDisplayActivity> open() {
		final ActivityController<OnScreenDisplayActivity> controller = Robolectric
				.buildActivity(OnScreenDisplayActivity.class,
						new Intent(app, OnScreenDisplayActivity.class))
				.setup();
		ShadowLooper.idleMainLooper();
		return controller;
	}
}
