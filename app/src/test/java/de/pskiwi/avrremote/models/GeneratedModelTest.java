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
package de.pskiwi.avrremote.models;

import static org.junit.Assert.assertArrayEquals;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertSame;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

import de.pskiwi.avrremote.core.OptionType;
import de.pskiwi.avrremote.core.ZoneState.LevelType;

/**
 * Die Modelle, die generate_java.py aus avr-remote-specs erzeugt. Die Regeln
 * selbst stehen dort in APP_MAPPING.md; hier wird geprüft, dass ihr Ergebnis
 * in der App ankommt - an Modellen, bei denen die Regel einen Unterschied zum
 * AbstractModel-Default macht.
 */
public final class GeneratedModelTest {

	private static final String MARKER = "// Originally generated";

	/** Ein Modell ohne Eingänge wäre in keiner Region bedienbar. */
	@Test
	public void everyGeneratedModelHasInputsInEveryArea() throws Exception {
		final List<IAVRModel> models = generatedModels();
		assertEquals(98, models.size());
		for (IAVRModel model : models) {
			for (ModelArea area : ModelArea.values()) {
				assertFalse(model.getName() + " hat keine Eingänge in " + area,
						model.getInputSelection(area).isEmpty());
			}
		}
	}

	/** getName() ist der Listeneintrag ohne "(experimental)". */
	@Test
	public void nameMatchesClass() throws Exception {
		for (IAVRModel model : generatedModels()) {
			assertEquals(model.getClass().getSimpleName(),
					model.getName().replace("-", ""));
		}
	}

	/** Eine Zone, wo der Default true sagt (so auch NR1506 und NR1504). */
	@Test
	public void s650hHasNoZones() {
		final IAVRModel model = new AVRS650H();
		assertEquals(1, model.getZoneCount());
		assertFalse(model.hasZones());
	}

	@Test
	public void x3700hFollowsTheFy21Document() {
		final IAVRModel model = new AVRX3700H();
		// Stilles Ende bei 00, nicht bei 99: keine Korrektur
		assertFalse(model.needVolumeAdjust());
		assertSame(DynamicEQOnOff.DYN_EQ, model.getDynamicEQOnOff());
		assertSame(DynamicEQMode.DYN_VOL_HEV, model.getDynamicEQMode());
		assertEquals("030", model.getSleepTransformer().convert("30"));
		assertEquals("0", model.getTunerPresetPrefix());
		assertEquals("PSDELAY", model.getDelayCommand());
		// Steht für kein Modell im Dokument; all() hätte es behauptet
		assertFalse(model.getSupportedOptions().contains(OptionType.NightMode));
		assertTrue(model.getSupportedOptions().contains(OptionType.DRCSetting));
		assertTrue(model.getSupportedLevels().contains(LevelType.SB));
		// DAB-Dialekt der neuen Geräte spricht die App nicht, siehe
		// APP_MAPPING.md in avr-remote-specs
		assertFalse(model.supportsDAB());
	}

	/**
	 * Das Marantz-Dokument beschreibt zwei Generationen in einem Block: die
	 * älteren Geräte (SR6006 und Zeitgenossen) mit Presets A1-G8, ab 2012
	 * 01-56. Stilles Ende bei 00, wie im Protokollblatt des Dokuments, nicht
	 * bei 99, wie eine liegengebliebene Zeile seines MV-Blocks sagt.
	 */
	@Test
	public void marantzTunerPresetsFollowTheGeneration() {
		assertEquals("A", new SR6006().getTunerPresetPrefix());
		assertEquals("0", new SR7010().getTunerPresetPrefix());
		assertFalse(new SR7010().needVolumeAdjust());
		assertFalse(new SR6006().needVolumeAdjust());
	}

	/**
	 * Die drei Geräte von 2010 stellen Dynamic Volume mit NGT, EVE und DAY
	 * ein, alle späteren mit HEV, MED und LIT.
	 */
	@Test
	public void marantzOf2010HasItsOwnDynamicVolumeLevels() {
		for (IAVRModel model : new IAVRModel[] { new AV7005(), new SR7005(),
				new SR6005() }) {
			assertSame(model.getName(), DynamicEQOnOff.DYN_EQ,
					model.getDynamicEQOnOff());
			assertSame(model.getName(), DynamicEQMode.DYN_VOL,
					model.getDynamicEQMode());
		}
		assertSame(DynamicEQMode.DYN_VOL_HEV,
				new SR6006().getDynamicEQMode());
	}

	/**
	 * Der Audio Restorer kennt je nach Generation andere Stufen und heißt bei
	 * Marantz ab 2011 M-DAX. MODE1-3 verstehen nur die AVR-3310-Familie und
	 * der AVR-4520.
	 */
	@Test
	public void audioRestorerFollowsTheGeneration() throws Exception {
		assertRestorer(new AVR3310(), "PSRSTR ", "OFF", "MODE1", "MODE2",
				"MODE3");
		assertRestorer(new AVR4520(), "PSRSTR ", "OFF", "MODE1", "MODE2",
				"MODE3");
		assertRestorer(new AVRX1100W(), "PSRSTR ", "OFF", "LOW", "MED", "HI");
		assertRestorer(new AVRX3800H(), "PSRSTR ", "OFF", "LOW", "MED", "HI");
		assertRestorer(new SR6005(), "PSRSTR ", "OFF", "LOW", "MID", "HI");
		assertRestorer(new SR6008(), "PSMDAX ", "OFF", "LOW", "MID", "HI");
		assertRestorer(new SR7010(), "PSMDAX ", "OFF", "LOW", "MID", "HI");
	}

	private static void assertRestorer(IAVRModel model, String command,
			String... values) {
		assertTrue(model.getName(), model.getSupportedOptions().contains(
				OptionType.AudioRestorer));
		assertEquals(model.getName(), command, model.getAudioRestorerMode()
				.getCommand());
		assertArrayEquals(model.getName(), values, model
				.getAudioRestorerMode().getValues());
	}

	/**
	 * Marantz führte Cinema EQ bis 2013 als HT-EQ, mit eigenem Kommando; die
	 * drei Geräte von 2010 haben laut Dokument keins von beiden.
	 */
	@Test
	public void marantzCinemaEqFollowsTheGeneration() {
		assertEquals("HTEQ ", new SR6008().getCinemaEQPrefix());
		assertTrue(new SR6008().getSupportedOptions().contains(
				OptionType.CinemaEQMode));
		assertEquals("CINEMA EQ.", new SR7010().getCinemaEQPrefix());
		assertTrue(new SR7010().getSupportedOptions().contains(
				OptionType.CinemaEQMode));
		assertFalse(new SR6005().getSupportedOptions().contains(
				OptionType.CinemaEQMode));
	}

	/**
	 * Herstellerangaben und Dokument sind sich einig: SR6007 und SR6008 haben
	 * zwei Zonen, der NR1504 eine. Die früheren handgeschriebenen Klassen
	 * boten je eine zu viel an.
	 */
	@Test
	public void marantzZonesFollowTheSpecification() {
		assertEquals(2, new SR6007().getZoneCount());
		assertEquals(2, new SR6008().getZoneCount());
		assertEquals(1, new NR1504().getZoneCount());
		assertEquals(3, new SR7007().getZoneCount());
	}

	/**
	 * In Nordamerika heißt der Tuner HDRADIO, überall sonst TUNER; Zone 4
	 * fehlte der früheren handgeschriebenen Klasse.
	 */
	@Test
	public void avr4520TunerFollowsTheArea() {
		final IAVRModel model = new AVR4520();
		assertEquals(4, model.getZoneCount());
		for (ModelArea area : ModelArea.values()) {
			final boolean northAmerica = area == ModelArea.NorthAmerica;
			final List<String> inputs = Arrays.asList(model.getInputSelection(
					area).getValues());
			assertEquals("TUNER in " + area, !northAmerica,
					inputs.contains("TUNER"));
			assertEquals("HDRADIO in " + area, northAmerica,
					inputs.contains("HDRADIO"));
		}
	}

	/** Ohne Raumkorrektur und ohne Dynamic EQ: der Stereo-Receiver. */
	@Test
	public void dra800hHasNoDynamicEq() {
		final IAVRModel model = new DRA800H();
		assertSame(DynamicEQOnOff.UNAVAILABLE, model.getDynamicEQOnOff());
		assertSame(DynamicEQMode.UNAVAILABLE, model.getDynamicEQMode());
		assertFalse(model.getSupportedOptions().contains(OptionType.MultiEQ));
	}

	/**
	 * Die Klassen in models/ mit der Markierung, die generate_java.py
	 * schreibt - auch die, die seitdem von Hand angepasst wurden.
	 */
	static List<IAVRModel> generatedModels() throws Exception {
		final List<IAVRModel> models = new ArrayList<IAVRModel>();
		for (File f : ModelConfiguratorTest.modelSources()) {
			final String name = f.getName();
			if (name.endsWith(".java") && new String(Files.readAllBytes(
					f.toPath()), StandardCharsets.UTF_8).contains(MARKER)) {
				models.add((IAVRModel) Class.forName(
						"de.pskiwi.avrremote.models."
								+ name.substring(0, name.length() - 5))
						.getDeclaredConstructor().newInstance());
			}
		}
		return models;
	}
}
