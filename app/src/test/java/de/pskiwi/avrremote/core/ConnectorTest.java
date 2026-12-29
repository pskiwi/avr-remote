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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

/**
 * Prüft den {@link Connector} gegen einen Fake-Receiver auf einem lokalen
 * ServerSocket - kein Gerät nötig. Der Connector kennt nur java.net, InData
 * und den Logger (der per Default an ILogger.NULL_LOGGER delegiert), deshalb
 * lässt er sich als eine der wenigen Klassen hier überhaupt auf der JVM bauen.
 *
 * Der Fake-Receiver spricht das Nötigste vom Telnet-Protokoll: Kommandos
 * enden mit CR, Antworten ebenso.
 */
public final class ConnectorTest {

	@Before
	public void startServer() throws IOException {
		server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
		serverThread = new Thread("test-receiver") {
			@Override
			public void run() {
				serveOneConnection();
			}
		};
		serverThread.start();
	}

	@After
	public void stopServer() throws Exception {
		// erst schließen, dann warten: scheitert ein Test vor dem Connect,
		// hängt der Server-Thread sonst bis zum Timeout in accept()
		stopping = true;
		if (connector != null) {
			connector.close();
		}
		if (server == null) {
			return;
		}
		server.close();
		serverThread.join(5000);
		if (failure != null) {
			throw failure;
		}
	}

	/**
	 * Der Fall, den es ohne Lese-Timeout gar nicht gäbe: die Verbindung steht
	 * noch als Socket, aber es bedient sie niemand mehr. Vorher blieb der
	 * Receiver-Thread dafür für immer in read() stehen.
	 */
	@Test
	public void aConnectionThatGoesSilentIsGivenUp() throws Exception {
		// nach dem Gruß antwortet der Receiver auf nichts, auch nicht auf die
		// Probe
		greeting = "PWON\r";
		reply = null;
		connector = connect();

		final long start = System.currentTimeMillis();
		// begrenzt, damit ein Fehler den Build nicht hängen lässt
		final boolean stillOpen = stillOpenAfter(10000);
		final long waited = System.currentTimeMillis() - start;

		assertFalse("Verbindung blieb stehen", stillOpen);
		// nicht vor der Probe aufgeben, sonst wäre eine bloß ruhige
		// Verbindung nicht von einer toten zu unterscheiden
		assertTrue("gab schon nach " + waited + "ms auf", waited >= IDLE_PROBE);
		assertTrue("gab erst nach " + waited + "ms auf",
				waited < IDLE_PROBE + FIRST_ANSWER_GRACE);
		// die Probe muss die Power-Abfrage sein: sie ist die einzige, die auch
		// ein Receiver im Standby beantwortet
		assertEquals("PW?", received.poll(5, TimeUnit.SECONDS));
	}

	/**
	 * Ein AVR-3310 nahm nach einem Stromausfall die Verbindung an und antwortete
	 * erst 15 s später. So einer bekommt mehr Zeit, aber nicht unbegrenzt.
	 */
	@Test
	public void aReceiverThatStillBootsGetsMoreTime() throws Exception {
		reply = null;
		connector = connect();

		assertTrue("zu früh aufgegeben", stillOpenAfter(IDLE_PROBE
				+ PROBE_GRACE + 200));
		assertFalse("Verbindung blieb stehen", stillOpenAfter(10000));
	}

	/**
	 * Die Gegenprobe, und der Grund für PROBE_GRACE: eine ruhige Verbindung
	 * ist keine tote. Antwortet der Receiver auf die Probe, muss sie stehen
	 * bleiben - sonst flattert jede Verbindung im Takt von IDLE_PROBE.
	 */
	@Test
	public void aConnectionThatAnswersTheProbeStaysOpen() throws Exception {
		reply = "PWSTANDBY";
		connector = connect();

		assertTrue("Watchdog hat sie abgeräumt",
				stillOpenAfter(2 * (IDLE_PROBE + PROBE_GRACE)));
		assertTrue(connector.isConnected());
		// und die Antwort darauf ist beim Hörer angekommen
		assertEquals("PWSTANDBY",
				events.poll(5, TimeUnit.SECONDS).toString());
	}

	/**
	 * Der AVR-3310 überhört nach einem Eingangs- oder Moduswechsel eine Weile
	 * jede Frage. Eine verpasste Antwort darf die Verbindung nicht kosten.
	 */
	@Test
	public void oneMissedAnswerDoesNotEndTheConnection() throws Exception {
		greeting = "MUOFF\r";
		reply = "PWON";
		unanswered = 1;
		connector = connect();

		assertTrue("Watchdog hat sie abgeräumt",
				stillOpenAfter(2 * (IDLE_PROBE + PROBE_GRACE)));
		assertEquals("MUOFF", events.poll(5, TimeUnit.SECONDS).toString());
		assertEquals("PWON", events.poll(5, TimeUnit.SECONDS).toString());
		assertEquals("PW?", received.poll());
		assertEquals("PW?", received.poll());
	}

	/**
	 * Stirbt die Verbindung mitten in einer Zeile, darf das den Watchdog nicht
	 * abschalten - sonst hinge der Receiver-Thread für immer im Lese-Timeout.
	 */
	@Test
	public void aConnectionThatDiesMidLineIsGivenUpToo() throws Exception {
		reply = null;
		connector = connect();
		// eine Zeile ohne abschließendes CR, danach Stille
		sendRaw("MV5");

		assertFalse("Verbindung blieb stehen", stillOpenAfter(10000));
	}

	/**
	 * Ein TCP-Reset statt eines ordentlichen Endes, etwa von einem Receiver, der
	 * stromlos war und von der Verbindung nichts mehr weiß. Jedes weitere read()
	 * wirft dann sofort dieselbe Exception: der Thread lief im Leerlauf, und der
	 * Reconnect-Loop wartete für immer.
	 */
	@Test
	public void aConnectionThatIsResetIsGivenUp() throws Exception {
		reply = "PWON";
		connector = connect();
		// der Server-Thread liest noch, sein Fehler danach ist gewollt
		stopping = true;
		accepted.setSoLinger(true, 0);
		accepted.close();

		assertFalse("Verbindung blieb stehen", stillOpenAfter(5000));
	}

	/**
	 * Ein Receiver, der annimmt und sofort auflegt, hat abgelehnt. Als
	 * aufgebaute Verbindung gemeldet, setzte das den Reconnect-Loop in jeder
	 * Runde zurueck, und der Hinweis auf den belegten Steuerport kam nie.
	 */
	@Test
	public void aConnectionClosedRightAfterAcceptIsAFailedConnect()
			throws Exception {
		hangUpAtOnce = true;
		try {
			connector = connect();
		} catch (IOException expected) {
			return;
		}
		fail("galt als aufgebaut");
	}

	/**
	 * Die Gegenprobe: was der Receiver schon vor der Pruefung geschickt hat,
	 * darf sie nicht verschlucken.
	 */
	@Test
	public void dataSentBeforeTheCheckIsNotLost() throws Exception {
		greeting = "PWON\r";
		connector = connect();

		final InData first = events.poll(5, TimeUnit.SECONDS);
		assertNotNull("nichts angekommen", first);
		assertEquals("PWON", first.toString());
	}

	/**
	 * @return true, wenn die Verbindung nach der Wartezeit noch offen ist
	 */
	private boolean stillOpenAfter(int millis) throws InterruptedException {
		final Thread waiter = new Thread("waitUntilClosed") {
			@Override
			public void run() {
				try {
					connector.waitUntilClosed();
				} catch (InterruptedException x) {
					Thread.currentThread().interrupt();
				}
			}
		};
		waiter.setDaemon(true);
		waiter.start();
		waiter.join(millis);
		return waiter.isAlive();
	}

	/** Schiebt dem Connector Bytes unterhalb des Protokolls unter. */
	private void sendRaw(String data) throws IOException {
		final OutputStream out = accepted.getOutputStream();
		out.write(data.getBytes("US-ASCII"));
		out.flush();
	}

	private Connector connect() throws Exception {
		return new Connector(new ConnectionConfiguration("127.0.0.1:"
				+ server.getLocalPort()), SEND_DELAY, new IEventListener() {
			public void received(InData s) {
				events.add(s);
			}
		}, READ_TIMEOUT, IDLE_PROBE, PROBE_GRACE, FIRST_ANSWER_GRACE);
	}

	/**
	 * Nimmt genau eine Verbindung an, liest CR-terminierte Kommandos und
	 * antwortet - falls {@link #reply} gesetzt ist - auf jedes davon.
	 */
	private void serveOneConnection() {
		final Socket socket;
		try {
			socket = server.accept();
		} catch (IOException x) {
			// einzige Stelle, an der beim Abbau eine Exception erwartet ist
			if (!stopping) {
				failure = x;
			}
			return;
		}
		accepted = socket;
		try {
			final InputStream in = socket.getInputStream();
			final OutputStream out = socket.getOutputStream();
			if (hangUpAtOnce) {
				return;
			}
			if (greeting != null) {
				sendRaw(greeting);
			}
			final StringBuilder line = new StringBuilder();
			int ch;
			while ((ch = in.read()) != -1) {
				if (ch == '\r') {
					received.add(line.toString());
					line.setLength(0);
					final String answer = reply;
					if (unanswered > 0) {
						unanswered--;
					} else if (answer != null) {
						out.write((answer + "\r").getBytes("US-ASCII"));
						out.flush();
					}
				} else {
					line.append((char) ch);
				}
			}
		} catch (IOException x) {
			// beim Abbau schließt der Test den Socket unter dem read() weg
			if (!stopping) {
				failure = x;
			}
		} finally {
			try {
				socket.close();
			} catch (IOException ignore) {
				// beim Schließen nicht mehr interessant
			}
		}
	}

	private ServerSocket server;
	private Thread serverThread;
	private volatile boolean stopping;
	private volatile IOException failure;
	private volatile String reply;
	/** So viele Kommandos bleiben zuerst ohne Antwort. */
	private volatile int unanswered;
	private volatile boolean hangUpAtOnce;
	private volatile String greeting;
	private volatile Socket accepted;
	private Connector connector;
	private final BlockingQueue<String> received = new LinkedBlockingQueue<String>();
	private final BlockingQueue<InData> events = new LinkedBlockingQueue<InData>();
	private static final int SEND_DELAY = 10;
	private static final int READ_TIMEOUT = 100;
	private static final int IDLE_PROBE = 300;
	private static final int PROBE_GRACE = 400;
	private static final int FIRST_ANSWER_GRACE = 1500;
}
