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

import java.net.ConnectException;

import org.junit.Test;

public final class ConnectionHistoryTest {

	private final ConnectionHistory history = new ConnectionHistory();

	@Test
	public void emptyHistorySaysSo() {
		assertEquals("none\n", history.toString());
	}

	@Test
	public void equalResultsAreCounted() {
		history.add("connected", 130, 0);
		for (int i = 1; i <= 100; i++) {
			history.add("failed", 2500, i * 1000);
		}
		final String[] lines = history.toString().split("\n");
		assertEquals(2, lines.length);
		// Uhrzeiten hängen an der Zeitzone des Rechners
		assertTrue(lines[0], lines[0].endsWith(" connected [130 ms]"));
		assertTrue(lines[1], lines[1].contains(" (100x) failed [2500 ms]"));
	}

	@Test
	public void oldestEntriesGoFirst() {
		for (int i = 0; i < ConnectionHistory.MAX_ENTRIES + 5; i++) {
			history.add("result-" + i + ".", -1, i);
		}
		final String s = history.toString();
		assertEquals(ConnectionHistory.MAX_ENTRIES, s.split("\n").length);
		assertFalse(s, s.contains("result-4."));
		assertTrue(s, s.contains("result-5."));
		assertTrue(s, s.contains("result-24."));
	}

	/** Sonst wäre jeder Versuch ein eigener Eintrag. */
	@Test
	public void portsDoNotMakeEqualErrorsDifferent() {
		assertEquals(
				ConnectionHistory.describe(new ConnectException(
						"failed to connect to /a (port 23) from /b (port 40001)")),
				ConnectionHistory.describe(new ConnectException(
						"failed to connect to /a (port 23) from /b (port 40002)")));
	}
}
