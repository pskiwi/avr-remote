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

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;

import org.junit.Test;

import de.pskiwi.avrremote.core.OptionType;
import de.pskiwi.avrremote.core.ZoneState.LevelType;

/**
 * Der AVR-3310 ist das einzige generierte Modell, das am Gerät geprüft ist
 * (EU-Modell, Oktober 2026). Bis 1.8.0 gab es daneben eine handgeschriebene
 * Klasse, und dieser Test verglich beide; seitdem hält er die Werte selbst
 * fest. Ändert sich eine Regel im Generator, wird es hier rot statt still in
 * allen generierten Modellen.
 */
public final class GeneratedAVR3310Test {

	private final IAVRModel model = new AVR3310();

	/** TUNER fehlt in Nordamerika, wo das Gerät HDRADIO hat. */
	@Test
	public void inputsFollowTheArea() {
		assertArrayEquals(new String[] { "PHONO", "CD", "TUNER", "DVD", "HDP",
				"TV", "SAT/CBL", "VCR", "DVR", "V.AUX", "IPOD", "NET/USB",
				"NAPSTER", "IRADIO", "SERVER", "FAVORITES", "USB DIRECT",
				"USB" }, model.getInputSelection(ModelArea.Europe).getValues());
		final List<String> northAmerica = Arrays.asList(model
				.getInputSelection(ModelArea.NorthAmerica).getValues());
		assertFalse(northAmerica.contains("TUNER"));
		assertTrue(northAmerica.containsAll(Arrays.asList("SIRIUS", "HDRADIO",
				"RHAPSODY")));
	}

	/** Am Gerät bestätigt: nimmt VIDEO GAME an und meldet SB unter CV?. */
	@Test
	public void confirmedOnTheReceiver() {
		assertTrue(Arrays.asList(
				model.getSurroundSelection(ModelArea.Europe).getValues())
				.contains("VIDEO GAME"));
		final EnumSet<LevelType> levels = EnumSet
				.copyOf(AbstractModel.TYPE_7CH);
		levels.add(LevelType.SB);
		assertEquals(levels, model.getSupportedLevels());
		// VSMONI beantwortet das Gerät nicht
		assertFalse(model.getSupportedOptions().contains(
				OptionType.HDMIMonitor));
	}

	/** Eine andere Generation als die übrigen generierten: andere Befehle. */
	@Test
	public void commandsAreThoseOfThe2009Generation() {
		assertEquals("AVR-3310", model.getName());
		assertEquals(3, model.getZoneCount());
		assertTrue(model.hasQuick());
		assertTrue(model.hasPgUpDown());
		assertTrue(model.needVolumeAdjust());
		assertEquals("30", model.getSleepTransformer().convert("30"));
		assertEquals("A", model.getTunerPresetPrefix());
		assertEquals("MEM", model.getTunerMemory());
		assertEquals("MULTEQ:", model.getEqPrefix());
		assertEquals("PSDELAY", model.getDelayCommand());
		assertSame(DynamicEQOnOff.DYN_VOL, model.getDynamicEQOnOff());
		assertSame(DynamicEQMode.DYN_SET, model.getDynamicEQMode());
	}

	/**
	 * Der AVR-990 steht im selben Dokument, das ihn aus allen
	 * Zone-3-Kommandos herausnimmt ("Z3 COMMAND: Invalid at AVR-990"): der
	 * 3310 mit einer Zone weniger.
	 */
	@Test
	public void avr990IsThe3310WithTwoZones() {
		final IAVRModel avr990 = new AVR990();
		assertEquals("AVR-990", avr990.getName());
		assertEquals(2, avr990.getZoneCount());
		for (ModelArea area : ModelArea.values()) {
			assertArrayEquals(model.getInputSelection(area).getValues(), avr990
					.getInputSelection(area).getValues());
			assertArrayEquals(model.getSurroundSelection(area).getValues(),
					avr990.getSurroundSelection(area).getValues());
			assertArrayEquals(model.getVideoSelection(area).getValues(), avr990
					.getVideoSelection(area).getValues());
		}
		assertEquals(model.getSupportedLevels(), avr990.getSupportedLevels());
		assertEquals(model.getSupportedOptions(), avr990.getSupportedOptions());
		assertEquals(model.getDynamicEQOnOff(), avr990.getDynamicEQOnOff());
		assertEquals(model.getDynamicEQMode(), avr990.getDynamicEQMode());
		assertEquals(model.getDelayCommand(), avr990.getDelayCommand());
	}
}
