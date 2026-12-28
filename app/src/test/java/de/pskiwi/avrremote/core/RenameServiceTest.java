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
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.List;

import android.content.Context;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import de.pskiwi.avrremote.core.RenameService.RenameCategory;
import de.pskiwi.avrremote.core.RenameService.RenameEntry;
import de.pskiwi.avrremote.core.RenameService.RenameResult;

/** Was der Nutzer umbenannt hat, heißt nach einem Neustart noch so. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 })
public final class RenameServiceTest {

	private final Context ctx = RuntimeEnvironment.getApplication();

	@Test
	public void namesSurviveARestart() {
		final String[] names = { "Küche", "Kino & \"Film\" <1>", "'Bad'",
				"Garten \ud83c\udf33", "50 $ \\1", "zwei\nZeilen" };
		final RenameService service = new RenameService(ctx);
		for (String name : names) {
			rename(service, "key " + name, name);
		}
		final RenameService restarted = restart(service);
		for (String name : names) {
			assertEquals(name, restarted.rename("key " + name, "Standard",
					RenameCategory.SOURCE));
		}
	}

	@Test
	public void hiddenInputsStayHidden() {
		final RenameService service = new RenameService(ctx);
		service.check("CD", "CD", RenameCategory.SOURCE).setDelete(true);
		service.markDirty();
		final String[] inputs = { "CD", "DVD" };
		final List<RenameResult> shown = restart(service).adapt(inputs, inputs,
				RenameCategory.SOURCE);
		assertEquals(1, shown.size());
		assertEquals("DVD", shown.get(0).getKey());
	}

	@Test
	public void zoneAndQuickNamesSurviveARestart() {
		final RenameService service = new RenameService(ctx);
		service.setZoneName(Zone.Main, "Wohnzimmer");
		service.setZoneName(Zone.Z2, "Terrasse");
		service.setQuickName(Zone.Main, Arrays.asList("Abend", "", "Kino"));
		final RenameService restarted = restart(service);
		assertEquals("Wohnzimmer", restarted.getZoneName(Zone.Main));
		assertEquals("Terrasse", restarted.getZoneName(Zone.Z2));
		final String[] quick = restarted.getQuickSelect(Zone.Main).getValues();
		assertEquals("Abend", quick[0]);
		assertEquals("Kino", quick[2]);
	}

	/** Ein geleerter Name heißt: wieder der von der App. */
	@Test
	public void emptiedNameFallsBackToTheDefault() {
		final RenameService service = new RenameService(ctx);
		rename(service, "DVD", "");
		assertEquals("DVD player", restart(service).rename("DVD",
				"DVD player", RenameCategory.SOURCE));
	}

	/**
	 * Ein Steuerzeichen darf in XML nicht vorkommen. Bis 1.9.1 brach das
	 * Speichern daran ab, mitten in der schon geleerten Datei, und nach dem
	 * Neustart waren alle Umbenennungen weg.
	 */
	@Test
	public void controlCharacterCostsNoNames() {
		final RenameService service = new RenameService(ctx);
		rename(service, "DVD", "Kino");
		rename(service, "TV", "Fern\u0002sehen\ud83c");
		rename(service, "CD", "Platten");
		final RenameService restarted = restart(service);
		assertEquals("Kino", get(restarted, "DVD"));
		assertEquals("Fernsehen", get(restarted, "TV"));
		assertEquals("Platten", get(restarted, "CD"));
	}

	/** Scheitert das Speichern doch einmal, bleibt der letzte Stand liegen. */
	@Test
	public void failedSaveLeavesTheOldFile() {
		final RenameService service = new RenameService(ctx);
		rename(service, "DVD", "Kino");
		service.doSave();
		// daran scheitert das Schreiben, ein Name ist sonst nie null
		rename(service, "TV", null);
		assertEquals("Kino", get(restart(service), "DVD"));
		// und danach geht das Speichern wieder
		rename(service, "TV", "Fernsehen");
		assertEquals("Fernsehen", get(restart(service), "TV"));
	}

	@Test
	public void resetSurvivesARestart() {
		final RenameService service = new RenameService(ctx);
		rename(service, "DVD", "Kino");
		final RenameService renamed = restart(service);
		assertTrue(isRenamed(renamed, "DVD"));
		// reset() speichert auf einem eigenen Thread, restart() wartet auf ihn
		renamed.reset();
		assertFalse(isRenamed(restart(renamed), "DVD"));
	}

	private static void rename(RenameService service, String key, String name) {
		service.check(key, key, RenameCategory.SOURCE).setTarget(name);
		service.markDirty();
	}

	private static String get(RenameService service, String key) {
		return service.rename(key, "Standard", RenameCategory.SOURCE);
	}

	private static boolean isRenamed(RenameService service, String key) {
		for (RenameEntry e : service.getAll(RenameCategory.SOURCE)) {
			if (e.getSource().equals(key)) {
				return e.isRenamed();
			}
		}
		return false;
	}

	/** Speichert und liest die Datei neu, wie beim nächsten Start der App. */
	private RenameService restart(RenameService service) {
		service.doSave();
		return new RenameService(ctx);
	}
}
