package de.pskiwi.avrremote.core;

import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/**
 * Bis 1.9.0 stand "Main Zone" auch auf deutschen Geraeten in der Datei der
 * Umbenennungen, ohne dass es jemand eingegeben haette. Nur dieser Name darf der
 * Uebersetzung weichen.
 */
public class ZoneNameTest {

	@Test
	public void defaultNamesAreUntouched() {
		assertTrue(RenameService.isUntouchedZoneName(Zone.Main, "Main Zone"));
		assertTrue(RenameService.isUntouchedZoneName(Zone.Main, "Hauptzone"));
	}

	@Test
	public void ownNamesStay() {
		assertFalse(RenameService.isUntouchedZoneName(Zone.Main, "Kino"));
		assertFalse(RenameService.isUntouchedZoneName(Zone.Main, "MAIN ZONE"));
		assertFalse(RenameService.isUntouchedZoneName(Zone.Z2, "Main Zone"));
	}
}
