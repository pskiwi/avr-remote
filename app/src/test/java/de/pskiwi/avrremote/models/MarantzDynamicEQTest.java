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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/**
 * Issue #7: die handgeschriebenen Marantz-Klassen erbten den Default aus
 * {@link AbstractModel}, "Dynamic EQ" schaltete deshalb Dynamic Volume.
 */
public final class MarantzDynamicEQTest {

	/** Ohne die drei, die es nicht als generierte Variante gibt. */
	private static final List<String> WITH_VARIANT = Arrays.asList("AV7701",
			"AV8801", "SR7008", "SR7007", "SR6006", "SR6007", "SR6008",
			"SR5006", "SR5007", "SR5008", "NR1602", "NR1603", "NR1604",
			"NR1504");
	private static final List<String> WITHOUT_VARIANT = Arrays.asList("AV7005",
			"SR7005", "SR6005");

	@Test
	public void dynamicEqSwitchesDynamicEq() {
		final List<String> all = new ArrayList<String>(WITH_VARIANT);
		all.addAll(WITHOUT_VARIANT);
		// Kommt ein Modell dazu, muss es hier auch stehen
		assertEquals(AbstractMarantzAV.AVModel.values().length, all.size());
		for (String name : all) {
			final IAVRModel model = marantz(name);
			assertEquals(name, "PSDYNEQ ",
					model.getDynamicEQOnOff().getCommand());
			assertEquals(name, Arrays.asList("ON", "OFF"),
					Arrays.asList(model.getDynamicEQOnOff().getValues()));
		}
	}

	/** Die Stufen aus Issue #7: Heavy, Medium, Light und Off. */
	@Test
	public void dynamicVolumeHasItsLevels() {
		for (String name : WITH_VARIANT) {
			final DynamicEQMode mode = marantz(name).getDynamicEQMode();
			assertEquals(name, "PSDYNVOL ", mode.getCommand());
			assertEquals(name, Arrays.asList("HEV", "MED", "LIT", "OFF"),
					Arrays.asList(mode.getValues()));
		}
	}

	/** Dieselben Stufen heißen bei den Geräten von 2010 anders. */
	@Test
	public void dynamicVolumeOfThe2010Models() {
		for (String name : WITHOUT_VARIANT) {
			final DynamicEQMode mode = marantz(name).getDynamicEQMode();
			assertEquals(name, "PSDYNVOL ", mode.getCommand());
			assertEquals(name, Arrays.asList("NGT", "EVE", "DAY", "OFF"),
					Arrays.asList(mode.getValues()));
		}
	}

	@Test
	public void agreesWithTheGeneratedVariant() {
		for (String name : WITH_VARIANT) {
			final IAVRModel generated = ModelConfigurator
					.createModel(name + "-G");
			assertEquals(name + "G", generated.getClass().getSimpleName());
			final IAVRModel hand = marantz(name);
			assertSame(name, generated.getDynamicEQOnOff(),
					hand.getDynamicEQOnOff());
			assertSame(name, generated.getDynamicEQMode(),
					hand.getDynamicEQMode());
		}
	}

	/** createModel fällt bei einem Tippfehler still auf AVRGeneric zurück. */
	private static IAVRModel marantz(String name) {
		final IAVRModel model = ModelConfigurator.createModel(name);
		assertEquals(name, model.getClass().getSimpleName());
		return model;
	}
}
