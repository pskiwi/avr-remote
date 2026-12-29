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
package de.pskiwi.avrremote.simulator;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import org.junit.Test;

/** Der Simulator gegen den Mitschnitt, noch ganz ohne die App. */
public final class ReceiverSimulatorTest {

	/** Sonst wäre die erste Antwort Zufall und taugte nicht als Vorbild. */
	@Test
	public void theReceiverRepeatsItsAnswers() throws Exception {
		final Recording recording = Recording.load("avr-3310-standby.txt");
		final List<Recording.Exchange> second = recording
				.getSection(Recording.SECOND_PASS);
		assertEquals(34, second.size());
		for (Recording.Exchange e : second) {
			assertEquals(e.query, recording.getSteps().get(0).find(e.query)
					.getText(),
					e.getText());
		}
	}

	/**
	 * Der schnelle Durchgang ist nicht die Vorlage der Antworten, also die
	 * Probe darauf: im selben Takt gefragt, muss dasselbe herauskommen. Nur die
	 * Reihenfolge nicht, der echte beantwortet PSDELAY vor PSLFE.
	 */
	@Test
	public void answersAQuickSeriesLikeTheReceiver() throws Exception {
		final Recording recording = Recording.load("avr-3310-standby.txt");
		final List<Recording.Exchange> burst = recording
				.getSection(Recording.BURST);
		assertEquals(34, burst.size());
		final StringBuilder expected = new StringBuilder();
		for (Recording.Exchange e : burst) {
			expected.append(e.getText());
		}
		try (ReceiverSimulator simulator = new ReceiverSimulator(recording);
				Socket socket = connect(simulator)) {
			final StringBuilder actual = new StringBuilder();
			final long start = System.nanoTime();
			for (Recording.Exchange e : burst) {
				socket.getOutputStream().write(
						(e.query + "\r").getBytes(StandardCharsets.US_ASCII));
				final long due = start + (e.time - burst.get(0).time + 100)
						* 1000000L;
				read(socket, actual, due);
			}
			read(socket, actual, System.nanoTime() + 1000000000L);
			assertEquals(lines(expected), lines(actual));
			assertEquals(Collections.emptyList(), simulator.getUnknown());
		}
	}

	/**
	 * Fragen ohne Pause nach einem Befehl, wie die App sie stellt. Abweichen darf
	 * der Simulator nur in dem, was hier steht: Antworten auf ein bis drei
	 * Fragen, die der echte beim Umschalten doch noch hörte. Verglichen wird, was
	 * kommt, nicht in welcher Reihenfolge.
	 */
	@Test
	public void answersRightAfterACommandLikeTheReceiver() throws Exception {
		assertQuick("PWSTANDBY", "", "");
		assertQuick("PWON", "", "");
		assertQuick("SITV", "Z3MUOFF", "");
		assertQuick("SIDVD", "Z3MUOFF", "");
		assertQuick("MSSTEREO", "PWON SVSOURCE Z2MUOFF Z340 Z3MUOFF Z3MUOFF"
				+ " Z3OFF Z3SOURCE", "");
		assertQuick("MSDIRECT", "Z3MUOFF", "");
	}

	/**
	 * Spielt den letzten schnellen Durchgang mit diesem Befehl nach; vor dem
	 * ersten PWSTANDBY war Zone 2 an, das ist ein anderer Stand. Ob eine Frage
	 * noch ins Umschalten fällt, darf nicht an der Uhr des Rechners hängen: die
	 * davor kommen deshalb sofort, die danach erst nach dem letzten Paket.
	 */
	private static void assertQuick(String command, String onlyReceiver,
			String onlySimulator) throws Exception {
		List<Recording.Exchange> quick = new ArrayList<>();
		for (Recording.Exchange e : Recording.load("avr-3310-quick.txt")
				.getSection(Recording.QUICK + command)) {
			if (e.query.equals(command)) {
				quick = new ArrayList<>();
			}
			quick.add(e);
		}
		final StringBuilder expected = new StringBuilder();
		for (Recording.Exchange e : quick) {
			expected.append(e.getText());
		}
		try (ReceiverSimulator simulator = new ReceiverSimulator(
				Recording.load("avr-3310-switching.txt"));
				Socket socket = connect(simulator)) {
			simulator.startBefore(command);
			final Recording.Exchange own = commandOf(command);
			final int end = own.packets.get(own.packets.size() - 1).delay;
			final StringBuilder actual = new StringBuilder();
			final long start = System.nanoTime();
			for (Recording.Exchange e : quick) {
				final int time = e.time - quick.get(0).time;
				if (time < end) {
					socket.getOutputStream().write(
							(e.query + "\r").getBytes(StandardCharsets.US_ASCII));
					continue;
				}
				final long limit = System.nanoTime() + 5000000000L;
				while (actual.length() < own.getText().length()
						&& System.nanoTime() < limit) {
					read(socket, actual, System.nanoTime() + 20000000L);
				}
				socket.getOutputStream().write(
						(e.query + "\r").getBytes(StandardCharsets.US_ASCII));
				read(socket, actual, start + (time + 100) * 1000000L);
			}
			read(socket, actual, System.nanoTime() + 1000000000L);
			assertEquals(command, onlyReceiver, minus(expected, actual));
			assertEquals(command, onlySimulator, minus(actual, expected));
			assertEquals(Collections.emptyList(), simulator.getUnknown());
		}
	}

	private static Recording.Exchange commandOf(String command)
			throws IOException {
		for (Recording.Step step : Recording.load("avr-3310-switching.txt")
				.getSteps()) {
			if (step.command != null && step.command.query.equals(command)) {
				return step.command;
			}
		}
		throw new IOException("not recorded: " + command);
	}

	private static String minus(CharSequence a, CharSequence b) {
		final List<String> ret = lines(a);
		for (String line : lines(b)) {
			ret.remove(line);
		}
		return String.join(" ", ret);
	}

	/** Schweigen ist belegt oder nicht, und beides ist zu unterscheiden. */
	@Test
	public void staysSilentAndReportsWhatIsNotRecorded() throws Exception {
		try (ReceiverSimulator simulator = new ReceiverSimulator(
				Recording.load("avr-3310-standby.txt"));
				Socket socket = connect(simulator)) {
			socket.getOutputStream().write(
					"VSMONI ?\rMV50\rPW?\r".getBytes(StandardCharsets.US_ASCII));
			final StringBuilder actual = new StringBuilder();
			read(socket, actual, System.nanoTime() + 500000000L);
			assertEquals("PWSTANDBY\r", actual.toString());
			assertEquals(Arrays.asList("VSMONI ?", "MV50", "PW?"),
					simulator.getReceived());
			assertEquals(Arrays.asList("MV50"), simulator.getUnknown());
		}
	}

	/** Ein Befehl gilt nur dort, wo er aufgenommen wurde. */
	@Test
	public void followsTheRecordedCommands() throws Exception {
		try (ReceiverSimulator simulator = new ReceiverSimulator(
				Recording.load("avr-3310-switching.txt"));
				Socket socket = connect(simulator)) {
			simulator.startBefore("MUON", 1);
			socket.getOutputStream().write(
					"MU?\rMVUP\rMUON\rMU?\rMVDOWN\rMU?\r"
							.getBytes(StandardCharsets.US_ASCII));
			final StringBuilder actual = new StringBuilder();
			read(socket, actual, System.nanoTime() + 700000000L);
			assertEquals("MUOFF\rMUON\rMUON\rMV545\rMVMAX 98\rMUOFF\rMUOFF\r",
					actual.toString());
			assertEquals(Arrays.asList("MVUP"), simulator.getUnknown());
		}
	}

	/**
	 * Kein Byte früher als beim echten und nicht in mehr Stücken. Später und
	 * zusammengefasst darf es sein, das macht auch ein träger Rechner.
	 */
	@Test
	public void keepsDelaysAndPackets() throws Exception {
		final Recording recording = Recording.load("avr-3310-switching.txt");
		try (ReceiverSimulator simulator = new ReceiverSimulator(recording);
				Socket socket = connect(simulator)) {
			simulator.startBefore("MSSTEREO");
			for (Recording.Step step : recording.getSteps()) {
				if (step.command == null
						|| !"MSSTEREO".equals(step.command.query)) {
					continue;
				}
				assertDelivered(socket, step.command);
				assertDelivered(socket, step.find("CV?"));
			}
			assertEquals(Arrays.asList("MSSTEREO", "CV?"),
					simulator.getReceived());
		}
	}

	private static void assertDelivered(Socket socket,
			Recording.Exchange exchange) throws IOException {
		final int length = exchange.getText().length();
		final byte[] buffer = new byte[4096];
		int count = 0;
		int reads = 0;
		socket.setSoTimeout(5000);
		final long start = System.nanoTime();
		socket.getOutputStream().write(
				(exchange.query + "\r").getBytes(StandardCharsets.US_ASCII));
		while (count < length) {
			final int read = socket.getInputStream().read(buffer);
			assertTrue("aufgelegt", read > 0);
			count += read;
			reads++;
			final long millis = (System.nanoTime() - start) / 1000000L;
			int sent = 0;
			int due = 0;
			for (Recording.Packet p : exchange.packets) {
				if (sent < count) {
					due = p.delay;
				}
				sent += p.data.length;
			}
			assertTrue(count + " Bytes nach " + millis + " statt " + due
					+ " ms", millis >= due);
		}
		assertEquals(length, count);
		assertTrue(reads + " Stücke", reads <= exchange.packets.size());
	}

	/** Ohne vollständige Abfrage danach gilt vom Stand davor nichts weiter. */
	@Test
	public void inheritsOnlyWhatWasListed() throws Exception {
		final Recording recording = Recording.load("avr-3310-switching.txt");
		int bare = 0;
		for (Recording.Step step : recording.getSteps()) {
			if (step.find("PW?") == null) {
				bare++;
				assertTrue(step.command.section.startsWith("app style"));
				assertEquals(step.command.query, step.find("MU?").getText()
						.trim());
			} else {
				assertNotNull(step.find("Z3MU?"));
			}
		}
		assertEquals(2, bare);
	}

	private static Socket connect(ReceiverSimulator simulator)
			throws IOException {
		final Socket socket = new Socket();
		socket.setTcpNoDelay(true);
		socket.connect(new InetSocketAddress("127.0.0.1", simulator.getPort()),
				2000);
		return socket;
	}

	private static void read(Socket socket, StringBuilder to, long due)
			throws IOException {
		final InputStream in = socket.getInputStream();
		final byte[] buffer = new byte[4096];
		long left;
		while ((left = (due - System.nanoTime()) / 1000000L) > 0) {
			socket.setSoTimeout((int) left);
			try {
				final int count = in.read(buffer);
				assertTrue("aufgelegt", count > 0);
				to.append(new String(buffer, 0, count,
						StandardCharsets.ISO_8859_1));
			} catch (SocketTimeoutException x) {
				return;
			}
		}
	}

	private static List<String> lines(CharSequence s) {
		final List<String> ret = new ArrayList<>(Arrays.asList(s.toString()
				.split("\r")));
		Collections.sort(ret);
		return ret;
	}
}
