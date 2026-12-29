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

import java.io.Closeable;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;

/**
 * Ein Receiver auf localhost, der antwortet, was ein echter geantwortet hat:
 * dieselben Bytes, in denselben Paketen, mit demselben Zeitabstand.
 *
 * Er weiß nur, was in seiner {@link Recording} steht. Auf alles andere schweigt
 * er und merkt es sich in {@link #getUnknown()}; ein Test sieht dort nach, statt
 * sich auf eine erfundene Antwort zu verlassen. Hier etwas zu ergänzen, das kein
 * Receiver gesagt hat, nähme dem Ganzen den Sinn. Deshalb verwendet er auch
 * nichts aus der App und kennt weder deren Modelle noch ihre Kommandos.
 *
 * Befehle kennt er nur in der Reihenfolge des Mitschnitts: was ein Befehl
 * bewirkt, hängt am Stand davor, und ausprobiert wurde er in genau einem. Ein
 * Test beginnt deshalb mit {@link #startBefore} dort, wo sein Befehl fiel.
 *
 * Nicht aufgenommen und deshalb vereinfacht:
 * <ul>
 * <li>Er beantwortet alles streng nacheinander. Der echte schickt nach einer
 * langen Antwort die aufgelaufenen auf einmal und zieht dabei auch eine vor. Was
 * er auf eine Frage sagt, solange er einen Befehl noch ausführt, ist unbekannt.
 * <li>Nach einem Befehl gilt sofort der Stand, den der echte erst nach 1,5
 * Sekunden Stille zeigte, nach dem Einschalten nach 5. Dazwischen kann er anders
 * antworten.
 * <li>Mehrere Verbindungen zugleich: ob der echte sie zulässt, und dass eine
 * dann die Meldungen der anderen bekäme.
 * </ul>
 */
public final class ReceiverSimulator implements Closeable {

	public ReceiverSimulator(Recording recording) throws IOException {
		this.recording = recording;
		server = new ServerSocket();
		server.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),
				0));
		start("simulator", this::accept);
	}

	public int getPort() {
		return server.getLocalPort();
	}

	/** Stellt den Stand her, in dem dieser Befehl kam, und zwar nur einmal. */
	public void startBefore(String command) {
		final List<Integer> found = find(command);
		if (found.size() != 1) {
			throw new IllegalArgumentException(command + " is recorded "
					+ found.size() + " times");
		}
		setPosition(found.get(0) - 1);
	}

	/** Wie oben, für einen mehrfach aufgenommenen Befehl, ab 1 gezählt. */
	public void startBefore(String command, int occurrence) {
		setPosition(find(command).get(occurrence - 1) - 1);
	}

	private List<Integer> find(String command) {
		final List<Integer> ret = new ArrayList<>();
		for (int i = 1; i < recording.getSteps().size(); i++) {
			if (recording.getSteps().get(i).command.query.equals(command)) {
				ret.add(i);
			}
		}
		return ret;
	}

	private synchronized void setPosition(int newPosition) {
		position = newPosition;
	}

	/** Alles, was ankam, in der Reihenfolge. */
	public List<String> getReceived() {
		return received;
	}

	/** Was ankam, ohne dass der Mitschnitt es an dieser Stelle kennt. */
	public List<String> getUnknown() {
		return unknown;
	}

	/** Die nächste Antwort auf diese Frage geht verloren. */
	public void loseNextAnswer(String query) {
		if (current().find(query) == null) {
			throw new IllegalArgumentException("not recorded: " + query);
		}
		lost.add(query);
	}

	/** Jede Antwort kommt um so viel später als vom echten Receiver. */
	public void setExtraDelay(int millis) {
		extraDelay = millis;
	}

	public void hangUp() throws IOException {
		for (Socket s : open) {
			s.close();
		}
	}

	@Override
	public void close() throws IOException {
		server.close();
		hangUp();
	}

	private synchronized Recording.Step current() {
		return recording.getSteps().get(position);
	}

	/** Was jetzt zu antworten ist, null wenn nicht belegt. */
	private synchronized Recording.Exchange next(String query) {
		if (Recording.isQuery(query)) {
			return current().find(query);
		}
		if (position + 1 < recording.getSteps().size()) {
			final Recording.Exchange command = recording.getSteps().get(
					position + 1).command;
			if (command.query.equals(query)) {
				position++;
				return command;
			}
		}
		return null;
	}

	private void accept() {
		while (true) {
			final Socket socket;
			try {
				socket = server.accept();
				socket.setTcpNoDelay(true);
			} catch (IOException x) {
				if (server.isClosed()) {
					return;
				}
				continue;
			}
			open.add(socket);
			final BlockingQueue<List<Recording.Packet>> answers = new LinkedBlockingQueue<>();
			start("simulator-read", () -> read(socket, answers));
			start("simulator-answer", () -> answer(socket, answers));
			if (server.isClosed()) {
				// close() lief schon und kannte diese Verbindung noch nicht
				try {
					socket.close();
				} catch (IOException x) {
					return;
				}
			}
		}
	}

	private void read(Socket socket,
			BlockingQueue<List<Recording.Packet>> answers) {
		final StringBuilder line = new StringBuilder();
		try (socket) {
			final InputStream in = socket.getInputStream();
			int ch;
			while ((ch = in.read()) != -1) {
				if (ch != '\r') {
					line.append((char) ch);
					continue;
				}
				final String query = line.toString();
				line.setLength(0);
				// schon hier und nicht erst beim Antworten, sonst bliebe
				// unbemerkt, was beim Auflegen noch ansteht
				final Recording.Exchange exchange = next(query);
				if (exchange == null) {
					unknown.add(query);
				} else if (!lost.remove(query)) {
					answers.add(exchange.packets);
				}
				received.add(query);
			}
		} catch (IOException x) {
			// aufgelegt, von welcher Seite auch immer
		} finally {
			open.remove(socket);
			answers.add(END);
		}
	}

	private void answer(Socket socket,
			BlockingQueue<List<Recording.Packet>> answers) {
		try {
			final OutputStream out = socket.getOutputStream();
			List<Recording.Packet> packets;
			while ((packets = answers.take()) != END) {
				int elapsed = -extraDelay;
				for (Recording.Packet p : packets) {
					Thread.sleep(p.delay - elapsed);
					elapsed = p.delay;
					out.write(p.data);
					out.flush();
				}
			}
		} catch (IOException | InterruptedException x) {
			// aufgelegt, von welcher Seite auch immer
		}
	}

	private static void start(String name, Runnable r) {
		final Thread thread = new Thread(r, name);
		thread.setDaemon(true);
		thread.start();
	}

	// nur als Objekt verglichen, eine leere Antwort ist etwas anderes
	private static final List<Recording.Packet> END = new ArrayList<>();

	private final Recording recording;
	private final ServerSocket server;
	private final List<Socket> open = new CopyOnWriteArrayList<>();
	private final List<String> received = new CopyOnWriteArrayList<>();
	private final List<String> unknown = new CopyOnWriteArrayList<>();
	private final Set<String> lost = ConcurrentHashMap.newKeySet();
	private int position;
	private volatile int extraDelay;
}
