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
package de.pskiwi.avrremote.widget;

import java.io.IOException;
import java.io.InputStream;
import java.net.BindException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.SocketTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Just enough of a receiver to switch it with the widget. Its answers are
 * invented, what a real one says is in the recordings of ReceiverSimulator; but
 * those know a command only at the place where it was recorded.
 */
final class SwitchableReceiver {

	SwitchableReceiver() throws IOException {
		listen(0);
	}

	private void listen(int port) throws IOException {
		final ServerSocket s = bind(port, 0);
		server = s;
		start(() -> accept(s));
	}

	/** The one closed before keeps the port until its thread has noticed. */
	private static ServerSocket bind(int port, int queue) throws IOException {
		final InetSocketAddress address = new InetSocketAddress(
				InetAddress.getByName("127.0.0.1"), port);
		for (int i = 0;; i++) {
			final ServerSocket s = new ServerSocket();
			try {
				s.setReuseAddress(true);
				s.bind(address, queue);
				return s;
			} catch (BindException x) {
				s.close();
				if (i == 100) {
					throw x;
				}
				try {
					Thread.sleep(10);
				} catch (InterruptedException e) {
					throw x;
				}
			}
		}
	}

	String getAddress() {
		return "127.0.0.1:" + server.getLocalPort();
	}

	/** Refuses connections, for {@code millis} or until {@link #close()}. */
	void refuse(int millis) throws IOException {
		final int port = server.getLocalPort();
		server.close();
		if (millis > 0) {
			start(() -> {
				try {
					Thread.sleep(millis);
					listen(port);
				} catch (Exception x) {
					throw new IllegalStateException(x);
				}
			});
		}
	}

	/**
	 * Does not answer at all for {@code millis}, like a network that loses the
	 * packets: Linux drops them once the queue of a server is full.
	 */
	void ignore(int millis) throws IOException {
		final int port = server.getLocalPort();
		server.close();
		final ServerSocket s = bind(port, 1);
		server = s;
		final List<Socket> queue = new CopyOnWriteArrayList<Socket>();
		boolean full = false;
		while (!full && queue.size() < 10) {
			final Socket socket = new Socket();
			queue.add(socket);
			try {
				socket.connect(s.getLocalSocketAddress(), 200);
			} catch (SocketTimeoutException x) {
				full = true;
			}
		}
		if (!full) {
			throw new IllegalStateException("still answers");
		}
		start(() -> {
			try {
				Thread.sleep(millis);
				for (Socket socket : queue) {
					socket.close();
				}
			} catch (Exception x) {
				throw new IllegalStateException(x);
			}
			accept(s);
		});
	}

	void hangUp() throws IOException {
		for (Socket s : open) {
			s.close();
		}
	}

	void close() throws IOException {
		server.close();
		hangUp();
	}

	private void accept(ServerSocket s) {
		while (true) {
			final Socket socket;
			try {
				socket = s.accept();
			} catch (IOException x) {
				return;
			}
			accepted.incrementAndGet();
			open.add(socket);
			start(() -> read(socket));
		}
	}

	private void read(Socket socket) {
		final StringBuilder line = new StringBuilder();
		try (socket) {
			final InputStream in = socket.getInputStream();
			int ch;
			while ((ch = in.read()) != -1) {
				if (ch != '\r') {
					line.append((char) ch);
					continue;
				}
				final String answer = answer(line.toString());
				received.add(line.toString());
				line.setLength(0);
				if (answer != null) {
					socket.getOutputStream().write(
							(answer + "\r").getBytes(StandardCharsets.US_ASCII));
				}
			}
		} catch (IOException x) {
			// hung up, by either side
		} finally {
			open.remove(socket);
		}
	}

	private String answer(String command) {
		if (silent) {
			return null;
		}
		switch (command) {
		case "PW?":
			return power ? "PWON" : "PWSTANDBY";
		case "ZM?":
			return power ? "ZMON" : "ZMOFF";
		case "Z2?":
			return zone2 ? "Z2ON\rZ2" + input2 : "Z2OFF";
		case "Z2ON":
		case "Z2OFF":
			zone2 = command.equals("Z2ON");
			return command;
		case "Z2MU?":
			return "Z2MUOFF";
		case "SI?":
			if (inputUnanswered > 0) {
				inputUnanswered--;
				return null;
			}
			return "SI" + input;
		case "MV?":
			return "MV" + volume;
		case "MU?":
			return mute ? "MUON" : "MUOFF";
		case "ZMON":
			power = true;
			return "PWON\rZMON";
		case "ZMOFF":
			power = false;
			return "ZMOFF\rPWSTANDBY";
		case "MVUP":
			return "MV" + ++volume;
		case "MVDOWN":
			return "MV" + --volume;
		case "MUON":
			mute = true;
			return "MUON";
		case "MUOFF":
			mute = false;
			return "MUOFF";
		default:
			return null;
		}
	}

	/** Everything that was not a question. */
	List<String> getCommands() {
		final List<String> ret = new CopyOnWriteArrayList<String>(received);
		ret.removeIf(s -> s.endsWith("?") || s.equals("NSE")
				|| s.equals("IPE"));
		return ret;
	}

	private static void start(Runnable r) {
		final Thread thread = new Thread(r, "switchable-receiver");
		thread.setDaemon(true);
		thread.start();
	}

	volatile String input = "DVD";
	volatile String input2 = "DVD";
	volatile int inputUnanswered;
	volatile boolean power = true;
	/** Takes the connection and says nothing, as in the seconds after a start */
	volatile boolean silent;
	volatile boolean zone2;
	volatile boolean mute;
	volatile int volume = 42;
	final AtomicInteger accepted = new AtomicInteger();
	final List<Socket> open = new CopyOnWriteArrayList<Socket>();
	final List<String> received = new CopyOnWriteArrayList<String>();
	private volatile ServerSocket server;
}
