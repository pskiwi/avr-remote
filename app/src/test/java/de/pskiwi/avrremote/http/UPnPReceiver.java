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
package de.pskiwi.avrremote.http;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * The media renderer of an AVR-3310: its real description, and the envelope it
 * answered GetTransportInfo with on 2026-12-29. The answers to Pause and Play
 * and the refusal were not captured, they are invented.
 */
public final class UPnPReceiver implements AutoCloseable {

	public UPnPReceiver() throws IOException {
		try (InputStream in = UPnPReceiver.class
				.getResourceAsStream("avr3310-description.xml")) {
			description = new String(readAll(in), StandardCharsets.UTF_8);
		}
		server = new ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"));
		final Thread thread = new Thread(this::serve, "upnp-receiver");
		thread.setDaemon(true);
		thread.start();
	}

	public int getPort() {
		return server.getLocalPort();
	}

	@Override
	public void close() throws IOException {
		server.close();
	}

	private void serve() {
		while (true) {
			try (Socket socket = server.accept()) {
				socket.setSoTimeout(5000);
				answer(socket);
			} catch (IOException x) {
				if (server.isClosed()) {
					return;
				}
			}
		}
	}

	private void answer(Socket socket) throws IOException {
		final String request = readRequest(socket.getInputStream());
		if (request.startsWith("GET /description.xml ")) {
			requests.add("description");
			send(socket, description != null ? "200 OK" : "404 Not Found",
					description != null ? description : "Not Found");
			return;
		}
		lastCall = request;
		final String soapAction = "SOAPACTION: \"urn:schemas-upnp-org:service:AVTransport:1#";
		final int start = request.indexOf(soapAction);
		if (!request.startsWith("POST /AVTransport/ctrl ") || start < 0) {
			requests.add("unexpected");
			send(socket, "404 Not Found", "");
			return;
		}
		final int from = start + soapAction.length();
		final String action = request.substring(from, request.indexOf('"', from));
		requests.add(action);
		if (action.equals(refused)) {
			send(socket, "500 Internal Server Error", "<s:Fault/>");
			return;
		}
		if (silentFor > 0) {
			try {
				Thread.sleep(silentFor);
			} catch (InterruptedException x) {
				return;
			}
		}
		String content = "";
		if (action.equals("GetTransportInfo")) {
			content = "\r\n\t\t\t<CurrentTransportState>" + state
					+ "</CurrentTransportState>\r\n\t\t\t<CurrentTransportStatus>OK</CurrentTransportStatus>"
					+ "\r\n\t\t\t<CurrentSpeed>1</CurrentSpeed>\r\n\t\t";
		} else if (!ignoring) {
			state = action.equals("Pause") ? "PAUSED_PLAYBACK" : "PLAYING";
		}
		if (action.equals(unanswered)) {
			return;
		}
		send(socket, "200 OK",
				"<s:Envelope\r\n\t\txmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\"\r\n"
						+ "\t\ts:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">\r\n"
						+ "\t<s:Body>\r\n\t\t<u:" + action
						+ "Response xmlns:u=\"urn:schemas-upnp-org:service:AVTransport:1\">"
						+ content + "</u:" + action
						+ "Response>\r\n\t</s:Body>\r\n</s:Envelope>");
	}

	private static void send(Socket socket, String status, String body)
			throws IOException {
		final byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
		socket.getOutputStream().write(
				("HTTP/1.1 " + status + "\r\nCONTENT-LENGTH: " + bytes.length
						+ "\r\nCONTENT-TYPE: text/xml; charset=\"utf-8\"\r\nEXT:\r\n"
						+ "Connection: close\r\n\r\n")
						.getBytes(StandardCharsets.US_ASCII));
		socket.getOutputStream().write(bytes);
	}

	private static String readRequest(InputStream in) throws IOException {
		final StringBuilder ret = new StringBuilder();
		int ch;
		while (ret.indexOf("\r\n\r\n") < 0 && (ch = in.read()) != -1) {
			ret.append((char) ch);
		}
		int length = 0;
		for (String line : ret.toString().split("\r\n")) {
			if (line.toLowerCase(java.util.Locale.ROOT).startsWith("content-length:")) {
				length = Integer.parseInt(line.substring(15).trim());
			}
		}
		for (int i = 0; i < length && (ch = in.read()) != -1; i++) {
			ret.append((char) ch);
		}
		return ret.toString();
	}

	private static byte[] readAll(InputStream in) throws IOException {
		final ByteArrayOutputStream ret = new ByteArrayOutputStream();
		int ch;
		while ((ch = in.read()) != -1) {
			ret.write(ch);
		}
		return ret.toByteArray();
	}

	/** null: does not offer one */
	public volatile String description;
	public volatile String state = "PLAYING";
	/** This action is refused. */
	public volatile String refused;
	/** This action is carried out, but the answer gets lost. */
	public volatile String unanswered;
	/** Accepts the call and stays silent for this long. */
	volatile int silentFor;
	/** Answers Pause and Play, but goes on as before. */
	volatile boolean ignoring;
	/** The actions called, and "description". */
	public final List<String> requests = new CopyOnWriteArrayList<String>();
	volatile String lastCall;
	private final ServerSocket server;
}
