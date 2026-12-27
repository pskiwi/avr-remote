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
package de.pskiwi.avrremote.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import de.pskiwi.avrremote.EnableManager;
import de.pskiwi.avrremote.VolumeDisplay;
import de.pskiwi.avrremote.core.ZoneState.AbstractLevel;
import de.pskiwi.avrremote.core.ZoneState.AbstractManualSelect;
import de.pskiwi.avrremote.core.ZoneState.AudioRestorer;
import de.pskiwi.avrremote.core.ZoneState.BassLevel;
import de.pskiwi.avrremote.core.ZoneState.CinemaEQMode;
import de.pskiwi.avrremote.core.ZoneState.DynamicEQ;
import de.pskiwi.avrremote.core.ZoneState.LevelType;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.core.display.DisplayManager;
import de.pskiwi.avrremote.models.AVRGeneric;
import de.pskiwi.avrremote.models.DRA800H;
import de.pskiwi.avrremote.models.IAVRModel;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.models.SR6008;
import de.pskiwi.avrremote.models.TestModelConfigurator;

/**
 * Die States werden einmal beim Start der App gebaut, das Modell wechselt
 * danach: mit den Einstellungen, dem Receiver und mit der Ersteinrichtung.
 * Früher behielten sie dabei die Kommandos des Modells vom Start.
 */
public final class AVRStateModelChangeTest {

	/** Nach dem Wechsel ist alles so, als wäre die App mit dem Modell gestartet. */
	@Test
	public void changedStateEqualsAFreshOneForEveryModel() throws Exception {
		final ModelConfigurator configurator = TestModelConfigurator
				.create(new AVRGeneric());
		final AVRState changed = createState(configurator);
		for (IAVRModel model : TestModelConfigurator.allModels()) {
			TestModelConfigurator.setModel(configurator, model);
			changed.modelUpdated();
			final AVRState fresh = createState(TestModelConfigurator
					.create(model));
			assertEquals(model.getName(), describe(fresh), describe(changed));
		}
	}

	/** Der Balken misst an der gemeldeten Grenze, sonst am Ende der Skala. */
	@Test
	public void volumeFractionUsesTheReportedMaximum() {
		final AVRState state = createState(TestModelConfigurator
				.create(new SR6008()));
		final Volume volume = state.getState(Zone.Main, Volume.class);
		assertEquals(0f, volume.getFraction(), 0.001f);
		state.received(new InData("MV49"));
		assertEquals(0.5f, volume.getFraction(), 0.001f);
		state.received(new InData("MVMAX 70"));
		assertEquals(0.7f, volume.getFraction(), 0.001f);
		state.received(new InData("MVMAX 495"));
		state.received(new InData("MV495"));
		assertEquals(1f, volume.getFraction(), 0.001f);
		assertEquals("49.5", volume.getPrintableVolume(VolumeDisplay.Absolute,
				true));
	}

	/** Antworten kommen unter dem neuen Prefix an, unter dem alten nicht mehr. */
	@Test
	public void repliesAreRoutedByTheNewPrefix() {
		final ModelConfigurator configurator = TestModelConfigurator
				.create(new AVRGeneric());
		final AVRState state = createState(configurator);
		final AudioRestorer restorer = state.getState(Zone.Main,
				AudioRestorer.class);
		final String oldPrefix = restorer.getCommandPrefix();

		changeTo(state, configurator, new SR6008());

		assertNotEquals(oldPrefix, restorer.getCommandPrefix());
		state.received(new InData(oldPrefix + "MODE1"));
		assertFalse(restorer.isDefined());
		state.received(new InData("PSMDAX LOW"));
		assertEquals("LOW", restorer.getSelected());
		state.received(new InData("PSHTEQ ON"));
		assertEquals("ON", state.getState(Zone.Main, CinemaEQMode.class)
				.getSelected());
	}

	/** Ein Modell ohne Dynamic EQ darf das nächste nicht darum bringen. */
	@Test
	public void unavailableStateComesBack() {
		final ModelConfigurator configurator = TestModelConfigurator
				.create(new DRA800H());
		final AVRState state = createState(configurator);
		assertFalse(hasManualState(state, DynamicEQ.class));

		changeTo(state, configurator, new SR6008());
		assertTrue(hasManualState(state, DynamicEQ.class));

		changeTo(state, configurator, new DRA800H());
		assertFalse(hasManualState(state, DynamicEQ.class));
	}

	/** update() baut auch ohne Wechsel eine neue Instanz. */
	@Test
	public void valuesSurviveOnlyWithoutAChange() {
		final ModelConfigurator configurator = TestModelConfigurator
				.create(new SR6008());
		final AVRState state = createState(configurator);
		state.received(new InData("PSMDAX LOW"));
		state.received(new InData("PSBAS 52"));
		final AudioRestorer restorer = state.getState(Zone.Main,
				AudioRestorer.class);
		final BassLevel bass = state.getState(Zone.Main, BassLevel.class);

		changeTo(state, configurator, new SR6008());
		assertEquals("LOW", restorer.getSelected());
		assertEquals(52, bass.getValue());

		changeTo(state, configurator, new AVRGeneric());
		assertFalse(restorer.isDefined());
		assertFalse(bass.isDefined());
	}

	/** Die Lautstärke bleibt, gelesen wird sie nach dem neuen Modell. */
	@Test
	public void volumeIsReadByTheNewModel() throws Exception {
		IAVRModel adjusted = null;
		IAVRModel plain = null;
		for (IAVRModel model : TestModelConfigurator.allModels()) {
			if (model.needVolumeAdjust()) {
				adjusted = model;
			} else {
				plain = model;
			}
		}
		final ModelConfigurator configurator = TestModelConfigurator
				.create(plain);
		final AVRState state = createState(configurator);
		for (Zone zone : Zone.values()) {
			state.received(new InData(zone == Zone.Main ? "MV505" : "Z"
					+ (zone.getZoneNumber() + 1) + "505"));
			assertEquals("50.5", volume(state, zone));
		}
		changeTo(state, configurator, adjusted);
		for (Zone zone : Zone.values()) {
			assertEquals("51.5", volume(state, zone));
		}
	}

	private static String volume(AVRState state, Zone zone) {
		return state.getState(zone, Volume.class).getPrintableVolume(
				VolumeDisplay.Absolute, true);
	}

	private static void changeTo(AVRState state,
			ModelConfigurator configurator, IAVRModel model) {
		TestModelConfigurator.setModel(configurator, model);
		state.modelUpdated();
	}

	private static boolean hasManualState(AVRState state, Class<?> cl) {
		for (IAVRState s : state.getZone(Zone.Main).getManualStates()) {
			if (cl.isInstance(s)) {
				return true;
			}
		}
		return false;
	}

	private static List<String> describe(AVRState state) {
		final List<String> ret = new ArrayList<>();
		for (IAVRState s : state.getZone(Zone.Main).getManualStates()) {
			final String head = s.getClass().getSimpleName() + " ["
					+ s.getCommandPrefix() + "] " + s.getDisplayId() + " ";
			if (s instanceof AbstractManualSelect) {
				final AbstractManualSelect select = (AbstractManualSelect) s;
				ret.add(head + Arrays.toString(select.getValues())
						+ Arrays.toString(select.getDisplayValues()));
			} else if (s instanceof AbstractLevel) {
				final LevelType type = ((AbstractLevel) s).getSingleType();
				ret.add(head + (type == null ? "" : type.getId()));
			}
		}
		return ret;
	}

	private static AVRState createState(ModelConfigurator configurator) {
		return new AVRState(ISender.NULL_SENDER, new EnableManager(r -> {
			// kein Verbindungsstatus in diesen Tests
		}), Runnable::run, new DisplayManager(), configurator);
	}
}
