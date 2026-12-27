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
package de.pskiwi.avrremote.scan;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import org.junit.Test;

/** Wann der Ping entscheidet und wann Port 80, ohne Netz. */
public final class AVRTargetTesterTest {

	private static final class FakeProbe implements AVRTargetTester.IProbe {

		FakeProbe(boolean ping, Integer... open) {
			this.ping = ping;
			this.open = Arrays.asList(open);
		}

		public boolean ping(int timeout) throws IOException {
			if (pingThrows) {
				throw new IOException("ping");
			}
			return ping;
		}

		public boolean port(int port) {
			asked.add(port);
			return open.contains(port);
		}

		private boolean pingThrows;
		private final boolean ping;
		private final List<Integer> open;
		private final List<Integer> asked = new ArrayList<Integer>();
	}

	/** Der Receiver ist da, nur der Ping kam nicht an: die IP stimmt. */
	@Test
	public void aConfiguredReceiverIsFoundWithoutThePing() {
		assertTrue(configured(new FakeProbe(false, 80), true));
		assertTrue(configured(new FakeProbe(false, 80, 5000, 6666), false));
	}

	@Test
	public void aPingThatThrowsCountsAsMissed() {
		final FakeProbe probe = new FakeProbe(false, 80);
		probe.pingThrows = true;
		assertTrue(configured(probe, true));
		assertFalse(candidate(probe));
	}

	/** Umgekehrt reicht der Ping allein nicht. */
	@Test
	public void aPingWithoutPort80IsNotReachable() {
		assertFalse(configured(new FakeProbe(true), true));
		assertFalse(configured(new FakeProbe(false), true));
	}

	/** Der Suchlauf darf fuer leere Adressen keinen Port-Timeout zahlen. */
	@Test
	public void theScanStopsAtAMissedPing() {
		final FakeProbe probe = new FakeProbe(false, 80, 5000, 6666);
		assertFalse(candidate(probe));
		assertEquals(0, probe.asked.size());
	}

	@Test
	public void theScanStillWantsTheUpnpPorts() {
		assertTrue(candidate(new FakeProbe(true, 80, 5000, 6666)));
		assertTrue(candidate(new FakeProbe(true, 80, 8080, 111)));
		assertFalse(candidate(new FakeProbe(true, 80)));
		assertFalse(candidate(new FakeProbe(true, 80, 5000)));
	}

	private static boolean configured(FakeProbe probe, boolean cfgTest) {
		return AVRTargetTester.test("test", probe, false, cfgTest);
	}

	private static boolean candidate(FakeProbe probe) {
		return AVRTargetTester.test("test", probe, true, false);
	}
}
