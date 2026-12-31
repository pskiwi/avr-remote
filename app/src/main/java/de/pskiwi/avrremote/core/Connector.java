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

import java.io.IOException;
import java.io.OutputStreamWriter;
import java.io.PushbackInputStream;
import java.io.Writer;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.CountDownLatch;

import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.Privacy;
import de.pskiwi.avrremote.scan.LocalNetwork;

public final class Connector implements ISender, IConnector {

	private final class Receiver implements Runnable {

		private boolean detectCR(final char[] data, final int count,
				final int ch) {
			// Bei NS[A|E][1-9] das nächste Zeichen ignorieren
			// Bei IP[A|E][1-9] das nächste Zeichen ignorieren
			if (count != 4) {
				return ch == CR;
			}
			if ((data[0] == 'N' && data[1] == 'S')
					|| (data[0] == 'I' && data[1] == 'P')) {
				final int nr = data[3] - '0';
				if (nr == 0) {
					return ch == CR;
				}
				// Steuerzeichen
				return false;

			}
			return ch == CR;

		}

		/**
		 * Liest ein Zeichen und überbrückt dabei den Lese-Timeout. Der ist
		 * nicht dazu da, eine Antwort zu erzwingen - von sich aus sendet ein
		 * Receiver nichts -, sondern damit Schweigen überhaupt auffällt: ohne
		 * ihn stünde read() für immer, auch auf einem Socket, den das Netz
		 * längst gekappt hat, ohne dass ein FIN angekommen wäre.
		 *
		 * Das gilt mitten in einer Zeile genauso wie am Zeilenanfang. Die halb
		 * gelesene Nachricht geht dabei verloren, und das ist richtig so: wenn
		 * die Verbindung aufgegeben wird, ist sie nicht mehr zu retten. Sie
		 * stehenzulassen hieße, den Watchdog für den Rest der Zeile
		 * abzuschalten - und eine Verbindung, die nach dem ersten Byte einer
		 * Zeile stirbt, hinge dann für immer.
		 *
		 * @return -1, wenn die Verbindung aufgegeben wird - wie ein Stream-Ende
		 */
		private int readChar() throws IOException {
			while (true) {
				try {
					final int ch = in.read();
					if (ch != -1) {
						// jedes Byte ist ein Lebenszeichen, nicht erst die
						// vollständige Zeile
						answered = true;
						idleMillis = 0;
						probeSentAt = NO_PROBE;
					}
					return ch;
				} catch (SocketTimeoutException x) {
					if (!stillAlive()) {
						return -1;
					}
				}
			}
		}

		/**
		 * Zählt die Stille und fragt nach, bevor die Verbindung aufgegeben
		 * wird: mit jedem Timeout noch einmal, bis PROBE_GRACE um ist. Eine
		 * Frage allein reicht nicht, der AVR-3310 überhört sie nach einem
		 * Eingangs- oder Moduswechsel gut eine Sekunde lang.
		 *
		 * Gezählt wird in Timeout-Schritten, nicht nach Uhr: gemeint ist "wir
		 * waren wach und haben nichts gehört", und ein eingefrorener Thread
		 * zählt dann gar nicht, während die Uhr weiterliefe.
		 *
		 * @return false, wenn alle Proben unbeantwortet blieben
		 */
		private boolean stillAlive() {
			idleMillis += readTimeout;
			if (idleMillis < idleProbe) {
				return true;
			}
			if (probeSentAt == NO_PROBE) {
				// ohne eigene Zeile, der Sender schreibt schon "SEND [PW?]"
				probeSentAt = idleMillis;
				doSend(ALIVE_PROBE);
				return true;
			}
			// Ein Receiver, der gerade hochfaehrt, nimmt die Verbindung schon
			// an, bevor er antwortet
			if (idleMillis - probeSentAt < (answered ? probeGrace
					: firstAnswerGrace)) {
				Logger.info("nothing received for " + idleMillis
						+ "ms -> probing again");
				doSend(ALIVE_PROBE);
				return true;
			}
			Logger.error("no answer to the probe after " + idleMillis
					+ "ms -> closing the connection", null);
			return false;
		}

		public InData read() throws IOException {
			final char[] line = new char[MAX_LINE];
			int ch = readChar();
			int count;
			do {
				count = 0;
				while (ch != -1 && !detectCR(line, count, ch)
						&& count < MAX_LINE) {
					line[count++] = (char) ch;
					ch = readChar();
				}
				if (count == MAX_LINE) {
					// read garbage
					// avr braucht restart ???
					while (ch != -1 && ch != CR) {
						ch = readChar();
					}
					Logger.error("max input size exeeded ! ["
							+ new InData(line, count).toDebugString() + "]",
							null);
				}
			} while (count == MAX_LINE && ch != -1);

			if (ch == -1) {
				Logger.info("Receiver stream closed bytes:" + count);
				return null;
			}

			return new InData(line, count);
		}

		public void run() {
			while (!Thread.currentThread().isInterrupted()
					&& !socket.isClosed()) {
				try {
					final InData val = read();
					if (val == null) {
						// close() statt socket.close(): sonst bleibt der
						// Sender-Thread in take() stehen und überlebt die
						// Verbindung, die er bedient hat
						Connector.this.close();
						closeSignal.countDown();
						Logger.info("receiver socket closed -> return");
						return;
					}
					Logger.debug("RECEIVED [" + val.toDebugString() + "] "
							+ (listener != null ? "" : "unregistered"));
					if (listener != null && val != null && !val.isEmpty()) {
						listener.received(val);
					}
				} catch (IOException e) {
					Logger.error(
							"read failed thread:"
									+ Thread.currentThread().isInterrupted()
									+ " con:" + socket.isConnected()
									+ " closed:" + socket.isClosed(), e);
					// Nicht noch einmal lesen: nach "Connection reset" wirft
					// jedes weitere read() dasselbe, der Thread liefe im
					// Leerlauf und waitUntilClosed() kehrte nie zurück. Ein
					// Timeout kommt hier nicht an, den behandelt readChar().
					Connector.this.close();
					closeSignal.countDown();
					return;
				} catch (Exception e) {
					// Wie im Sender, und aus demselben Grund: eine ungepruefte
					// Exception aus listener.received() nimmt sonst den Empfang
					// mit, und der Default-Handler den Prozess. AVRState.received
					// wirft IllegalArgumentException fuer jede Zeile "Z<Ziffer>",
					// deren Ziffer nicht 2/3/4 ist - von einem Receiver kommt die
					// nicht, von einem anderen Geraet auf Port 23 nach einer
					// falsch eingetragenen IP durchaus. Die naechste Zeile liest
					// der Thread danach normal weiter, das ist keine
					// Endlosschleife.
					Logger.error("received failed", e);
				}
			}
			if (socket.isClosed()) {
				closeSignal.countDown();
			}
		}

		// nur vom Receiver-Thread gelesen und geschrieben
		private boolean answered;
		private int idleMillis;
		private int probeSentAt = NO_PROBE;

		private static final int MAX_LINE = 256;
		private static final int NO_PROBE = -1;
	}

	private final class Sender implements Runnable {

		public void run() {
			while (!Thread.currentThread().isInterrupted()
					&& !socket.isClosed()) {
				try {
					final String take = sendQueue.take();
					out.write(take + CR);
					out.flush();
					Logger.info("SEND [" + Privacy.get().command(take) + "] ");
					Thread.sleep(sendDelay);

				} catch (InterruptedException x) {
					Logger.info("sender interrupted return");
					return;
				} catch (Exception e) {
					Logger.error(
							"Sender failed thread:"
									+ Thread.currentThread().isInterrupted()
									+ " con:" + socket.isConnected()
									+ " closed:" + socket.isClosed(), e);
				}
			}
			if (socket.isClosed()) {
				closeSignal.countDown();
			}
		}
	}

	public Connector(ConnectionConfiguration connectionConfiguration,
			int sendDelay, IEventListener eventListener) throws Exception {
		this(connectionConfiguration, sendDelay, eventListener, READ_TIMEOUT,
				IDLE_PROBE, PROBE_GRACE, FIRST_ANSWER_GRACE, SETTLE_TIME);
	}

	/**
	 * Without the pause after connecting, for a tap on the home screen widget:
	 * there the user waits for this one command.
	 */
	static Connector createQuick(
			ConnectionConfiguration connectionConfiguration, int sendDelay,
			IEventListener eventListener) throws Exception {
		return new Connector(connectionConfiguration, sendDelay, eventListener,
				READ_TIMEOUT, IDLE_PROBE, PROBE_GRACE, FIRST_ANSWER_GRACE, 0);
	}

	// Paketprivat mit expliziten Zeiten, damit ConnectorTest "die Verbindung
	// verstummt" in Millisekunden durchspielen kann statt in Sekunden.
	// Gleiches Muster wie ResilentConnector.ThreadHandler und
	// ModelConfigurator.createModel(String).
	Connector(ConnectionConfiguration connectionConfiguration, int sendDelay,
			IEventListener eventListener, int readTimeout, int idleProbe,
			int probeGrace, int firstAnswerGrace) throws Exception {
		this(connectionConfiguration, sendDelay, eventListener, readTimeout,
				idleProbe, probeGrace, firstAnswerGrace, SETTLE_TIME);
	}

	private Connector(ConnectionConfiguration connectionConfiguration,
			int sendDelay, IEventListener eventListener, int readTimeout,
			int idleProbe, int probeGrace, int firstAnswerGrace, int settleTime)
			throws Exception {
		this.connectionConfiguration = connectionConfiguration;
		this.sendDelay = sendDelay;
		this.readTimeout = readTimeout;
		this.idleProbe = idleProbe;
		this.probeGrace = probeGrace;
		this.firstAnswerGrace = firstAnswerGrace;
		listener = eventListener;
		socket = new Socket();

		boolean ok = false;
		try {
			// vor dem connect(), sonst geht Telnet 23 neben aktivem Mobilfunk
			// am WLAN vorbei. bindSocket() und nicht getSocketFactory(), damit
			// dieser Block die einzige Aufraeumstelle bleibt.
			//
			// Und deshalb steht er innerhalb des try: bindSocket() erzwingt
			// den Dateideskriptor (es liest eine Socket-Option, um ihn
			// anzulegen) und kann danach fehlschlagen - etwa wenn das WLAN
			// zwischen der Abfrage in LocalNetwork und diesem Aufruf
			// verschwindet, also genau dann, wenn der Reconnect-Loop laeuft.
			// Ein gescheitertes connect() raeumt seinen Deskriptor selbst ab
			// (nachgemessen: 12 fehlschlagende Versuche, fd-Zahl unveraendert),
			// bindSocket() tut das nicht.
			LocalNetwork.bind(socket, connectionConfiguration.getIP());
			socket.setTcpNoDelay(true);
			socket.setSoTimeout(readTimeout);
			socket.connect(connectionConfiguration.getSocketAddress(),
					AVR_CONNECT_TIMEOUT);

			in = new PushbackInputStream(socket.getInputStream());
			out = new OutputStreamWriter(socket.getOutputStream());
			Thread.sleep(settleTime);
			checkNotHungUp();
			// Beide Threads erst bauen, dann starten: der Receiver ruft beim
			// Aufgeben close() auf, und das fasst sendThread an. Startete er
			// vor dessen Zuweisung, liefe close() in eine NPE - und die
			// beendet auf Android den Prozess. Das Fenster ist winzig, aber
			// erreichbar: legt der Receiver gleich nach checkNotHungUp() auf,
			// steht das erste read() schon auf dem Stream-Ende.
			readThread = new Thread(new Receiver(), "receiver");
			readThread.setDaemon(true);
			sender = new Sender();
			sendThread = new Thread(sender, "sender");
			sendThread.setDaemon(true);
			readThread.start();
			sendThread.start();
			ok = true;
		} finally {
			if (!ok) {
				try {
					socket.close();
				} catch (Exception x) {
					Logger.error("init close failed", x);
				}
			}
		}
	}

	/**
	 * Annehmen und gleich wieder auflegen ist auch eine Absage. Ohne diese
	 * Pruefung galt so eine Verbindung kurz als aufgebaut: das loeschte den
	 * Befund "Steuerport belegt", setzte die Wartezeit zurueck und startete den
	 * Fortschrittsdialog samt 33-s-Timer neu - in jeder Runde, so dass der
	 * Hinweis des Assistenten nie kam. Als IOException laeuft sie jetzt in
	 * denselben Zweig wie ein ECONNREFUSED.
	 *
	 * Stille ist hier kein Fehler, von sich aus sendet ein Receiver nichts. Kam
	 * doch schon etwas, geht das Byte zurueck in den Strom.
	 */
	private void checkNotHungUp() throws IOException {
		socket.setSoTimeout(HANGUP_CHECK_TIMEOUT);
		try {
			final int ch = in.read();
			if (ch == -1) {
				throw new IOException(
						"receiver accepted the connection and closed it again");
			}
			in.unread(ch);
		} catch (SocketTimeoutException x) {
			// der Normalfall: offen und still
		}
		socket.setSoTimeout(readTimeout);
	}

	/*
	 * (non-Javadoc)
	 * 
	 * @see de.pskiwi.avrremote.core.IConnector#send(java.lang.String)
	 */
	public void send(String command) {
		connectorListener.sendData(command);
		doSend(command);
	}

	private void doSend(String cmd) {
		// offer() statt size()-Pruefung und add(): die Pruefung ist nicht atomar,
		// und add() wirft bei voller Queue eine IllegalStateException. Producer
		// sind der Main-Thread, die Refresh-Threads und seit der Alive-Probe auch
		// der Receiver-Thread - dort faengt run() nur IOException, eine
		// ungepruefte Exception nimmt also den Empfang mit und der
		// Default-Handler den Prozess.
		if (!sendQueue.offer(cmd)) {
			// hier stimmt was nicht ...
			Logger.error("Queue overflow. clear", null);
			sendQueue.clear();
		}
	}

	public void query(Zone zone, IAVRState s) {

		String prefix = zone.getCommandPrefix(s);
		if ((prefix.startsWith("VS") || prefix.startsWith("PS"))
				&& !prefix.endsWith(" ")) {
			prefix += " ";
		}
		// Ausnahmen (besser Methode)
		if (prefix.startsWith("PSFRONT")) {
			prefix = prefix.trim();
		}
		if (!prefix.equals("NSE")) {
			prefix += "?";
		}
		doSend(prefix);
	}

	public void sendCommand(Zone zone, IAVRState s, String cmd) {
		final String command = zone.getCommandPrefix(s) + cmd;
		send(command);
	}

	public void waitUntilClosed() throws InterruptedException {
		closeSignal.await();
	}

	public void close() {
		Logger.info("close socket ...");
		try {
			try (socket) {
				socket.shutdownInput();
				socket.shutdownOutput();
			}
			Logger.info("socket closed:" + socket.isClosed() + " connected:"
					+ socket.isConnected());
		} catch (IOException e) {
			Logger.debug("close socket failed " + e);
		}
		readThread.interrupt();
		sendThread.interrupt();
	}

	public boolean isConnected() {
		return socket.isConnected();
	}

	public void clearQueue() {
		sendQueue.clear();
	}

	public boolean isQueueEmpty() {
		return sendQueue.isEmpty();
	}

	@Override
	public String toString() {
		return "Connector " + connectionConfiguration + " connected:"
				+ socket.isConnected();
	}

	public void setConnectorListener(IConnectorListener l) {
		this.connectorListener = l;
	}

	private IConnectorListener connectorListener = IConnectorListener.NULL_LISTENER;
	private final IEventListener listener;
	private final PushbackInputStream in;
	private final Writer out;
	private final static char CR = '\r';
	private final Socket socket;
	private final Sender sender;
	private final Thread readThread;
	private final Thread sendThread;
	private final ConnectionConfiguration connectionConfiguration;
	private final int sendDelay;
	private final int readTimeout;
	private final int idleProbe;
	private final int probeGrace;
	private final int firstAnswerGrace;
	private final ArrayBlockingQueue<String> sendQueue = new ArrayBlockingQueue<String>(
			MAX_QUEUE_SIZE);
	private final CountDownLatch closeSignal = new CountDownLatch(1);
	private static final int AVR_CONNECT_TIMEOUT = 2500;
	private static final int SETTLE_TIME = 1000;
	// nur ein Blick, ob schon aufgelegt ist - gewartet wurde davor
	private static final int HANGUP_CHECK_TIMEOUT = 50;
	// Taktrate des Receiver-Threads, wenn nichts hereinkommt - nicht die
	// Zeit, nach der etwas passiert, das sind IDLE_PROBE und PROBE_GRACE.
	private static final int READ_TIMEOUT = 5000;
	// so lange darf es still sein, bevor nachgefragt wird ...
	private static final int IDLE_PROBE = 10000;
	// ... und so lange darf die Antwort darauf ausbleiben
	private static final int PROBE_GRACE = 10000;
	// solange auf dieser Verbindung noch nie etwas kam: ein AVR-3310 antwortete
	// nach einem Stromausfall erst 15 s nach dem Verbinden
	private static final int FIRST_ANSWER_GRACE = 60000;
	private static final String ALIVE_PROBE = "PW?";
	private final static int MAX_QUEUE_SIZE = 100;
}
