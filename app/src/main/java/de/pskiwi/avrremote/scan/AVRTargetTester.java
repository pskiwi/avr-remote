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

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.Socket;

import de.pskiwi.avrremote.log.Logger;

/** Testet, ob das Ziel ein Denon AVR sein könnte */
public final class AVRTargetTester {

	private AVRTargetTester() {
	}

	/** Ping und Port-Tests, austauschbar fuer AVRTargetTesterTest. */
	interface IProbe {
		boolean ping(int timeout) throws IOException;

		boolean port(int port) throws IOException;
	}

	/**
	 * Fuer den Suchlauf: der Ping ist ein schneller Negativfilter vor den
	 * TCP-Tests, sonst kostete jede leere Adresse zusaetzlich deren Timeout.
	 */
	public static boolean testCandidate(InetAddress address) {
		return test(address, probe(address), true, false);
	}

	/**
	 * Fuer die eingetragene Adresse: hier entscheidet Port 80, nicht der Ping.
	 * Ein Handy, das gerade aufwacht, ein Netz ohne ICMP oder ein Ping ueber die
	 * falsche Schnittstelle liess den Assistenten sonst an der IP zweifeln,
	 * obwohl der Receiver antwortet.
	 *
	 * @param cfgTest nur Port 80, ohne die UPnP-Ports, und mit laengerem Ping
	 */
	public static boolean testConfigured(InetAddress address, boolean cfgTest) {
		return test(address, probe(address), false, cfgTest);
	}

	static boolean test(Object address, IProbe probe, boolean pingRequired,
			boolean cfgTest) {
		try {
			if (!ping(address, probe, cfgTest ? PING_TIMEOUT * 2 : PING_TIMEOUT)
					&& pingRequired) {
				return false;
			}
			// HTTP
			if (!probe.port(80)) {
				Logger.debug("port 80 failed " + address);
				return false;
			}
			if (cfgTest) {
				return true;
			}
			// UPNP
			if (!probe.port(5000)) {
				Logger.debug("port 5000 failed " + address);
				if (probe.port(8080) && probe.port(111)) {
					Logger.debug("Newer amp detected on port 111 and 8080");
					// Newer amps - 2016+
					return true;
				}
				else {
					return false;
				}
			}
			// UPNP
			if (!probe.port(6666)) {
				Logger.debug("port 6666 failed " + address);
				return false;
			}
			return true;

		} catch (IOException e) {
			Logger.error("testAddress failed " + address, e);
		}
		return false;
	}

	// Laesst sich als einziger Schritt hier nicht an ein Network binden -
	// isReachable() bietet dafuer keinen Weg, und bindProcessToNetwork() waere
	// die falsche Loesung, weil es prozessweit wirkt und auch den
	// Verbindungs-Thread traefe. Der Ping kann also neben aktivem Mobilfunk
	// ueber die falsche Schnittstelle gehen.
	// Mit Dauer: ob PING_TIMEOUT nach dem Aufwachen zu knapp ist, laesst sich
	// nur aus Berichten ablesen - am Ladekabel tritt der Stromsparmodus nicht
	// auf, siehe CONNECTION.md
	private static boolean ping(Object address, IProbe probe, int timeout) {
		final long start = System.nanoTime();
		try {
			final boolean reachable = probe.ping(timeout);
			final long pingMs = (System.nanoTime() - start) / 1000000;
			Logger.debug(reachable ? "ping " + address + " " + pingMs + " ms"
					: "ping failed " + address + " after " + pingMs
							+ " ms (timeout " + timeout + ")");
			return reachable;
		} catch (IOException e) {
			// wie ein ausgebliebener Ping: ob das reicht, entscheidet test()
			Logger.error("testAddress failed " + address + " (ping)", e);
			return false;
		}
	}

	private static IProbe probe(final InetAddress address) {
		return new IProbe() {
			public boolean ping(int timeout) throws IOException {
				return address.isReachable(timeout);
			}

			public boolean port(int port) throws IOException {
				return testPort(address, port);
			}
		};
	}

	/**
	 * Nur ein gescheitertes connect() heisst "Port zu". Eine abgelehnte Bindung
	 * geht an test() weiter und steht dort samt errno im Log - sonst
	 * saehe sie aus wie "port 80 failed", und ein Suchlauf, den sie komplett
	 * leerlaufen laesst, waere aus dem Log nicht zu erklaeren.
	 */
	private static boolean testPort(InetAddress ia, int port)
			throws IOException {
		try (Socket socket = new Socket()) {
			LocalNetwork.bind(socket, ia);
			try {
				socket.connect(new InetSocketAddress(ia, port),
						CONNECT_TIMEOUT);
				return true;
			} catch (IOException e) {
				return false;
			}
		}
	}

	private final static int PING_TIMEOUT = 250;
	private final static int CONNECT_TIMEOUT = 500;
}
