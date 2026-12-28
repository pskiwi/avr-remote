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

import java.io.BufferedReader;
import java.io.PrintWriter;
import java.io.StringReader;
import java.io.StringWriter;
import java.util.ArrayList;
import java.util.List;

import org.junit.Test;

/** Was in macros.txt steht, kommt nach einem Neustart wieder heraus. */
public final class MacroManagerTest {

	/**
	 * Bis 1.9.1 fiel "NAME:Film: laut" beim Lesen heraus, und die Befehle
	 * darunter landeten beim Makro davor.
	 */
	@Test
	public void nameWithColonSurvivesARestart() throws Exception {
		final String file = "NAME:Radio\nCMD:SITUNER\n"
				+ "NAME:Film: laut\nCMD:MV60\nDELAY:5\n"
				+ "NAME:Ende:\nCMD:PWSTANDBY\n";
		final List<Macro> macros = parse(file);
		assertEquals("Film: laut", macros.get(1).getName());
		assertEquals(file, save(macros));
	}

	/** So hat jede Version bisher geschrieben, mit Kopfzeile. */
	@Test
	public void filesOfOlderVersionsStayReadable() throws Exception {
		final String file = "NAME:F1\nCMD:PWON\nDELAY:10\nCMD:SIDVD\n"
				+ "NAME:Radio\nCMD:SITUNER\n";
		assertEquals(file, save(parse(
				"# saved : Sun Dec 27 12:00:00 GMT+01:00 2026\n" + file)));
	}

	@Test
	public void linesWithoutKeyOrValueAreSkipped() throws Exception {
		assertEquals("NAME:Radio\nCMD:SITUNER\n", save(parse(
				"CMD:PWON\nNAME:Radio\nquatsch\nCMD:\n\nCMD:SITUNER\n")));
	}

	private static List<Macro> parse(String file) throws Exception {
		final List<Macro> macros = new ArrayList<Macro>();
		MacroManager.parse(new BufferedReader(new StringReader(file)), macros);
		return macros;
	}

	private static String save(List<Macro> macros) {
		final StringWriter ret = new StringWriter();
		try (PrintWriter out = new PrintWriter(ret)) {
			for (Macro m : macros) {
				m.save(out);
			}
		}
		return ret.toString().replace(System.lineSeparator(), "\n");
	}
}
