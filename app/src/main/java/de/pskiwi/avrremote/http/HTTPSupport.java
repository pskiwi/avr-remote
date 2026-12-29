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
import java.io.OutputStream;
import java.io.UnsupportedEncodingException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.net.URLEncoder;
import java.util.Map;

import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.scan.LocalNetwork;

/**
 * GET und POST gegen den Receiver. Ersetzt den früheren Apache-HttpClient, der
 * nur noch als optionale Plattform-Bibliothek existierte. Dazu kommen
 * UPnP-Aufrufe ({@link #callAction}).
 */
public final class HTTPSupport {

	public static byte[] get(String url) throws IOException {
		return get(url, MAX_RESPONSE);
	}

	/** GET, dessen Antwort höchstens maxBytes lang sein darf. */
	public static byte[] get(String url, int maxBytes) throws IOException {
		return execute(url, null, maxBytes, CONNECT_TIMEOUT, READ_TIMEOUT, null);
	}

	/**
	 * Statuscode der URL, oder -1 wenn der Receiver nicht antwortet. Der Body
	 * wird nicht gelesen. Kein HEAD: die betagten Receiver-Webserver
	 * beantworten zuverlässig nur GET und POST.
	 *
	 * Ein unbekannter Pfad beantwortet der GoAhead-Webs der Receiver mit 404
	 * ("Site or Page Not Found"), nachgemessen an einem Receiver der 08er-
	 * Serie. Auf dem Server sitzt jede Generation, das Verhalten ist also
	 * nicht modellspezifisch.
	 *
	 * Umleitungen folgt die Verbindung von sich aus, wie überall sonst in
	 * dieser Klasse: zurück kommt dann der Code der Zielseite. Das ist auch
	 * die Absicht - leitet der Pfad auf etwas Gültiges weiter, tut der
	 * Browser hinterher dasselbe.
	 */
	public static int status(String url) {
		// vor dem Request loggen, aus demselben Grund wie in execute()
		Logger.debug("STATUS [" + url + "] ...");
		try {
			final HttpURLConnection connection = (HttpURLConnection) LocalNetwork
					.openConnection(new URL(url));
			try {
				connection.setConnectTimeout(CONNECT_TIMEOUT);
				connection.setReadTimeout(READ_TIMEOUT);
				connection.setRequestProperty("Accept-Encoding", "identity");
				final int code = connection.getResponseCode();
				Logger.debug("STATUS [" + url + "] code:" + code);
				return code;
			} finally {
				connection.disconnect();
			}
		} catch (IOException e) {
			// erwartet, sobald der Receiver aus ist - kein Logger.error, das
			// bläht nur die Logs auf, die Anwender einschicken
			Logger.debug("STATUS [" + url + "] failed: " + e);
			return NO_ANSWER;
		} catch (RuntimeException e) {
			// Der Pfad kommt aus den Einstellungen und ist frei eingebbar. Wirft
			// der HTTP-Stack fuer eine URL, die er nicht versteht, eine
			// ungepruefte Exception, liefe sie auf dem Hintergrund-Thread des
			// Aufrufers auf und beendete den Prozess. Kein Befund ueber die
			// Seite - der Aufrufer bleibt dann beim eingestellten Pfad.
			Logger.error("STATUS [" + url + "] failed", e);
			return NO_ANSWER;
		}
	}

	/** POST mit application/x-www-form-urlencoded-Body. */
	public static byte[] postForm(String url, Map<String, String> formParams)
			throws IOException {
		return execute(url, encodeForm(formParams).getBytes("US-ASCII"),
				MAX_RESPONSE, CONNECT_TIMEOUT, READ_TIMEOUT, null);
	}

	/** GET for something the user waits for: gives up after {@code timeout}. */
	static byte[] get(String url, int maxBytes, int timeout) throws IOException {
		return execute(url, null, maxBytes, timeout, timeout, null);
	}

	/**
	 * Calls a UPnP action.
	 *
	 * @return the answer, or null if the receiver refuses the call
	 * @throws IOException
	 *             also when it is not known whether the call has arrived
	 */
	static byte[] callAction(String url, String soapAction, String envelope,
			int maxBytes, int timeout) throws IOException {
		return execute(url, envelope.getBytes("UTF-8"), maxBytes, timeout,
				timeout, soapAction);
	}

	private static byte[] execute(String url, byte[] body, int maxBytes,
			int connectTimeout, int readTimeout, String soapAction)
			throws IOException {
		final String method = body != null ? "POST" : "GET";
		// vor dem Request loggen: bei Timeout oder Exception taucht die URL
		// sonst nirgends im Log auf, das FeedbackReporter verschickt
		Logger.debug(method + " [" + url + "] ...");
		final HttpURLConnection connection = (HttpURLConnection) LocalNetwork
				.openConnection(new URL(url));
		try {
			connection.setConnectTimeout(connectTimeout);
			connection.setReadTimeout(readTimeout);
			// HttpURLConnection fragt von sich aus gzip an, der Apache-Client
			// tat das nie. Für die betagten Receiver-Webserver abschalten.
			connection.setRequestProperty("Accept-Encoding", "identity");
			if (body != null) {
				connection.setRequestMethod("POST");
				connection.setDoOutput(true);
				connection.setRequestProperty("Content-Type",
						soapAction != null ? XML_CONTENT_TYPE : FORM_CONTENT_TYPE);
				if (soapAction != null) {
					connection.setRequestProperty("SOAPACTION", "\"" + soapAction
							+ "\"");
					// Android would reuse the connection, and the receiver may
					// already be closing it: the call would get lost
					connection.setRequestProperty("Connection", "close");
				}
				// ohne feste Länge wird chunked gesendet, das versteht der
				// Receiver nicht. Nebeneffekt: mit gestreamtem Body kann
				// getResponseCode() den Request nicht wiederholen und wirft bei
				// 3xx/401 eine HttpRetryException. Apache lieferte den Status
				// einfach zurück. Bisher an keinem Receiver beobachtet.
				connection.setFixedLengthStreamingMode(body.length);
				try (OutputStream out = connection.getOutputStream()) {
					out.write(body);
				}
			}
			final int code = connection.getResponseCode();
			final byte[] content = readAll(code >= HttpURLConnection.HTTP_BAD_REQUEST ? connection
					.getErrorStream() : connection.getInputStream(), maxBytes);
			Logger.debug(method + " [" + url + "] code:" + code + " bytes:"
					+ content.length);
			if (soapAction != null && code != HttpURLConnection.HTTP_OK) {
				Logger.info("refused [" + soapAction + "] code:" + code);
				return null;
			}
			return content;
		} finally {
			connection.disconnect();
		}
	}

	/**
	 * Mehr als maxBytes ist keine Antwort eines Receivers. Ohne die Grenze
	 * endete eine, die nicht aufhört, in einem OutOfMemoryError, und den fängt
	 * kein Aufrufer.
	 */
	private static byte[] readAll(InputStream in, int maxBytes)
			throws IOException {
		if (in == null) {
			return new byte[0];
		}
		try (InputStream stream = in) {
			final ByteArrayOutputStream ret = new ByteArrayOutputStream();
			final byte[] buffer = new byte[8192];
			int read;
			while ((read = stream.read(buffer)) != -1) {
				if (read > maxBytes - ret.size()) {
					throw new IOException("answer longer than " + maxBytes
							+ " bytes");
				}
				ret.write(buffer, 0, read);
			}
			return ret.toByteArray();
		}
	}

	private static String encodeForm(Map<String, String> formParams)
			throws UnsupportedEncodingException {
		final StringBuilder ret = new StringBuilder();
		for (Map.Entry<String, String> e : formParams.entrySet()) {
			if (ret.length() > 0) {
				ret.append('&');
			}
			ret.append(URLEncoder.encode(e.getKey(), "UTF-8"));
			ret.append('=');
			ret.append(URLEncoder.encode(e.getValue(), "UTF-8"));
		}
		return ret.toString();
	}

	private HTTPSupport() {
	}

	/**
	 * Rückgabe von status(), wenn gar keine Antwort kam. Denselben Wert
	 * liefert getResponseCode() von sich aus, wenn es die Statuszeile nicht
	 * lesen kann - beides heißt "keine brauchbare Antwort".
	 */
	public static final int NO_ANSWER = -1;

	private static final String FORM_CONTENT_TYPE = "application/x-www-form-urlencoded";

	private static final String XML_CONTENT_TYPE = "text/xml; charset=\"utf-8\"";

	// die größte Seite, die ein Receiver bisher geliefert hat, liegt weit darunter
	private static final int MAX_RESPONSE = 1024 * 1024;

	private static final int CONNECT_TIMEOUT = 5000;
	private static final int READ_TIMEOUT = 4000;
}
