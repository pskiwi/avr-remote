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
package de.pskiwi.avrremote.http;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

import de.pskiwi.avrremote.core.Selection;
import de.pskiwi.avrremote.models.AVR3312;
import de.pskiwi.avrremote.models.ModelArea;

/**
 * Die Eingangsliste des Receivers, ergänzt um die Netzwerkquellen des Modells.
 * Die Listen sind ausgedacht; dass ein Receiver nur den Sammeleingang nennt,
 * belegt der Mitschnitt in {@link Series08ParserTest}.
 */
public final class AVRXMLInfoTest {

	@Test
	public void networkSourcesOfTheModelAreAdded() {
		final AVRXMLInfo info = new AVRXMLInfo();
		input(info, "BD", "Player", "USE");
		input(info, "NET/USB", "", "USE");

		assertEquals("BD=Player, NET/USB=NET/USB, IRADIO=IRADIO, "
				+ "SERVER=SERVER, FAVORITES=FAVORITES", format(merged(info)));
	}

	@Test
	public void listedSourcesKeepNameAndVisibility() {
		final AVRXMLInfo info = new AVRXMLInfo();
		input(info, "NET/USB", "", "USE");
		input(info, "SERVER", "NAS", "USE");
		input(info, "IRADIO", "", "DEL");

		assertEquals("NET/USB=NET/USB, SERVER=NAS, FAVORITES=FAVORITES",
				format(merged(info)));
	}

	@Test
	public void hiddenOrMissingNetworkInputAddsNothing() {
		final AVRXMLInfo hidden = new AVRXMLInfo();
		input(hidden, "BD", "", "USE");
		input(hidden, "NET/USB", "", "DEL");
		assertEquals("BD=BD", format(merged(hidden)));

		final AVRXMLInfo missing = new AVRXMLInfo();
		input(missing, "BD", "", "USE");
		assertEquals("BD=BD", format(merged(missing)));
	}

	/** Leer muss leer bleiben: Selection.update() behält dann die alte Liste. */
	@Test
	public void noListStaysEmpty() {
		assertTrue(merged(new AVRXMLInfo()).isEmpty());
	}

	private static Selection merged(AVRXMLInfo info) {
		return info.getInputSelection(new AVR3312()
				.getInputSelection(ModelArea.Europe));
	}

	/** Nicht über toString(): das kürzt umbenannte Eingänge für das Log. */
	private static String format(Selection selection) {
		final List<String> ret = new ArrayList<String>();
		for (int i = 0; i < selection.getValues().length; i++) {
			ret.add(selection.getValues()[i] + "="
					+ selection.getDisplayValues()[i]);
		}
		final String list = ret.toString();
		return list.substring(1, list.length() - 1);
	}

	private static void input(AVRXMLInfo info, String name, String rename,
			String use) {
		info.add("InputFuncList", name);
		info.add("RenameSource", rename);
		info.add("SourceDelete", use);
	}
}
