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
 * Vereinfacht ist die Reihenfolge: er beantwortet Fragen streng nacheinander.
 * Der echte tut das auch, zieht nach einer langen Antwort aber gelegentlich eine
 * Frage vor. Wie viele Verbindungen der echte zulässt, bildet er nicht nach.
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

	/** Stellt den Stand her, in dem der Befehl zum ersten Mal kam. */
	public void startBefore(String command) {
		for (int i = 1; i < recording.getSteps().size(); i++) {
			if (recording.getSteps().get(i).command.query.equals(command)) {
				position = i - 1;
				return;
			}
		}
		throw new IllegalArgumentException("not recorded: " + command);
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

	private Recording.Step current() {
		return recording.getSteps().get(position);
	}

	/** Was jetzt zu antworten ist, null wenn nicht belegt. */
	private Recording.Exchange next(String query) {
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
			final BlockingQueue<String> queries = new LinkedBlockingQueue<>();
			start("simulator-read", () -> read(socket, queries));
			start("simulator-answer", () -> answer(socket, queries));
		}
	}

	private void read(Socket socket, BlockingQueue<String> queries) {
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
				received.add(query);
				queries.add(query);
			}
		} catch (IOException x) {
			// aufgelegt, von welcher Seite auch immer
		} finally {
			open.remove(socket);
			queries.add(END);
		}
	}

	private void answer(Socket socket, BlockingQueue<String> queries) {
		try {
			final OutputStream out = socket.getOutputStream();
			String query;
			while (!(query = queries.take()).equals(END)) {
				final Recording.Exchange exchange = next(query);
				if (exchange == null) {
					unknown.add(query);
					continue;
				}
				if (lost.remove(query)) {
					continue;
				}
				int elapsed = -extraDelay;
				for (Recording.Packet p : exchange.packets) {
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

	// ein Zeilenende steht in keiner Frage
	private static final String END = "\r";

	private final Recording recording;
	private final ServerSocket server;
	private final List<Socket> open = new CopyOnWriteArrayList<>();
	private final List<String> received = new CopyOnWriteArrayList<>();
	private final List<String> unknown = new CopyOnWriteArrayList<>();
	private final Set<String> lost = ConcurrentHashMap.newKeySet();
	private volatile int position;
	private volatile int extraDelay;
}
