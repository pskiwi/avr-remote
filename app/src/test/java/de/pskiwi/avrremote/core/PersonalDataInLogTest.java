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
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import java.io.BufferedReader;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;

import de.pskiwi.avrremote.EnableManager;
import de.pskiwi.avrremote.core.display.DisplayManager;
import de.pskiwi.avrremote.core.display.DisplayManager.DisplayType;
import de.pskiwi.avrremote.core.display.IDisplay;
import de.pskiwi.avrremote.core.display.IDisplayListener;
import de.pskiwi.avrremote.core.display.IDisplayStatus;
import de.pskiwi.avrremote.core.display.NetDisplay;
import de.pskiwi.avrremote.core.display.TestDisplays;
import de.pskiwi.avrremote.http.AVRXMLInfo;
import de.pskiwi.avrremote.http.DeviceDescription;
import de.pskiwi.avrremote.http.Series08Reader;
import de.pskiwi.avrremote.log.TestPrivacy;
import de.pskiwi.avrremote.models.AVR3808;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.models.TestModelConfigurator;

/**
 * Schickt erfundene Titel und Namen den Weg, den echte nehmen, und sieht nach,
 * dass keiner davon im Log steht - auch nicht als Hex. Findet Log-Zeilen, die
 * vergessen haben, ihren Text durch {@link de.pskiwi.avrremote.log.Privacy} zu
 * schicken.
 *
 * Gesehen wird nur, was hier durchläuft: eine neue Anzeige oder ein neuer
 * Parser braucht eine eigene Zeile. Nicht erreichbar ist auf der JVM alles, was
 * einen Context verlangt - Makrodatei, Umbenennungen, Einstellungen, Suche und
 * der Kopf des Berichts.
 */
public final class PersonalDataInLogTest {

	/** Steckt in jedem Text, der nicht ins Log darf. */
	private static final String SECRET = "Quarkbaer";

	@Before
	public void replaceLikeInARelease() {
		log = new TestPrivacy();
	}

	@After
	public void restore() {
		log.close();
	}

	/** Was über Telnet kommt, durch den echten Connector in die States. */
	@Test
	public void messagesFromTheReceiver() throws Exception {
		final AVRState state = createState(new DisplayManager());
		final CountDownLatch done = new CountDownLatch(1);
		try (ServerSocket server = new ServerSocket(0, 1,
				InetAddress.getByName("127.0.0.1"))) {
			final Connector connector = new Connector(
					new ConnectionConfiguration("127.0.0.1:"
							+ server.getLocalPort()), 0, data -> {
						final boolean last = "PWON".equals(data.toString());
						state.received(data);
						if (last) {
							done.countDown();
						}
					});
			try (Socket receiver = server.accept()) {
				final OutputStream out = receiver.getOutputStream();
				for (String message : MESSAGES) {
					out.write((message + "\r").getBytes("ISO-8859-1"));
				}
				out.write("PWON\r".getBytes("ISO-8859-1"));
				out.flush();
				assertTrue("not all messages arrived",
						done.await(10, TimeUnit.SECONDS));
			} finally {
				connector.close();
			}
		}
		assertLogged("RECEIVED [NSE1");
		assertLogged("Main?(");
		assertNothingPersonal();
	}

	/** Was die App selbst sendet: der Suchbegriff geht als Befehl hinaus. */
	@Test
	public void searchTermsSentToTheReceiver() throws Exception {
		try (ServerSocket server = new ServerSocket(0, 1,
				InetAddress.getByName("127.0.0.1"))) {
			final Connector connector = new Connector(
					new ConnectionConfiguration("127.0.0.1:"
							+ server.getLocalPort()), 0, data -> {
						// geantwortet wird nicht
					});
			try (Socket receiver = server.accept()) {
				receiver.setSoTimeout(5000);
				connector.send("NSD" + SECRET);
				connector.send("IPD" + UPPER);
				connector.send("PWON");
				final BufferedReader in = new BufferedReader(
						new InputStreamReader(receiver.getInputStream(),
								"US-ASCII"));
				// auf dem Draht steht er natürlich
				assertEquals("NSD" + SECRET, in.readLine());
				assertEquals("IPD" + UPPER, in.readLine());
				assertEquals("PWON", in.readLine());
				// die Zeile folgt erst nach dem Senden
				for (int i = 0; i < 100 && !isLogged("SEND [PWON]"); i++) {
					Thread.sleep(20);
				}
			} finally {
				connector.close();
			}
		}
		assertLogged("SEND [NSD<");
		assertLogged("SEND [IPD<");
		assertLogged("SEND [PWON]");
		assertNothingPersonal();
	}

	/** Die Anzeigen protokollieren ihren Inhalt, sobald ein Bildschirm zuhört. */
	@Test
	public void displaysWithAListener() {
		for (DisplayType type : new DisplayType[] { DisplayType.NETWORK,
				DisplayType.IPOD, DisplayType.TUNER, DisplayType.HD,
				DisplayType.XM, DisplayType.SIRIUS }) {
			final DisplayManager displays = new DisplayManager();
			final AVRState state = createState(displays);
			final IDisplay display = TestDisplays.get(displays, type);
			withoutHandler(() -> display.setListener(SCREEN));
			for (String message : MESSAGES) {
				withoutHandler(() -> state.received(new InData(message)));
			}
			if (display instanceof NetDisplay) {
				withoutHandler(((NetDisplay) display)::enter);
			}
		}
		assertLogged("[title:<");
		assertLogged("selected [<");
		assertLogged("Tuner.HDRadio[");
		assertNothingPersonal();
	}

	/** Die Weboberfläche der Modelle von 2008. */
	@Test
	public void namesFromTheWebPages() throws Exception {
		final Map<String, String> pages = new LinkedHashMap<>();
		pages.put("d_inputsetup.asp", INPUT_PAGE);
		pages.put("d_zonerename.asp", ZONE_PAGE);
		pages.put("r_option1.asp", "ok");
		pages.put("d_option1.asp", QUICK_PAGE);
		pages.put("description.xml", "<root><device><friendlyName>" + SECRET
				+ "</friendlyName><manufacturer>Denon</manufacturer>"
				+ "<modelName>AVR-3808</modelName></device></root>");
		try (WebServer web = new WebServer(pages)) {
			final AVRXMLInfo info = new Series08Reader(web.url())
					.readSeries08Info();
			// sonst prüfte der Test nichts: die Namen müssen angekommen sein
			assertEquals(SECRET, info.getZoneRenames().get(0));
			assertTrue(info.getInfo(), info.getInfo().contains("RenameSource"));
			assertNothingPersonal(info.getInfo());

			assertEquals("AVR-3808",
					DeviceDescription.read(web.url() + "description.xml")
							.getModelName());
		}
		assertLogged("Series08Rename [");
		assertLogged("QuickSelectName0]->[");
		assertLogged("UPnP description: Denon");
		assertNothingPersonal();
	}

	/** Eingänge unter ihrem neuen Namen. */
	@Test
	public void renamedInputs() {
		assertNothingPersonal(new Selection(new String[] { "DVD", "TV" },
				new String[] { SECRET, "TV" }).toString());
	}

	private static AVRState createState(DisplayManager displays) {
		final ModelConfigurator configurator = TestModelConfigurator
				.create(new AVR3808());
		return new AVRState(ISender.NULL_SENDER, new EnableManager(r -> {
			// kein Verbindungsstatus in diesen Tests
		}), Runnable::run, displays, configurator);
	}

	/**
	 * Hinter der Log-Zeile geht es über einen Handler weiter, und den gibt es
	 * auf der JVM nicht. Jede andere Exception ist echt.
	 */
	private static void withoutHandler(Runnable r) {
		try {
			r.run();
		} catch (RuntimeException x) {
			if (x.getMessage() == null
					|| !x.getMessage().contains("not mocked")) {
				throw x;
			}
		}
	}

	private boolean isLogged(String part) {
		for (String line : log.getLines()) {
			if (line.contains(part)) {
				return true;
			}
		}
		return false;
	}

	private void assertLogged(String part) {
		if (isLogged(part)) {
			return;
		}
		fail("no line with \"" + part + "\" in " + log.getLines());
	}

	private void assertNothingPersonal() {
		for (String line : log.getLines()) {
			assertNothingPersonal(line);
		}
	}

	private static void assertNothingPersonal(String line) {
		final String lower = line.toLowerCase(Locale.ROOT);
		assertTrue(line, !lower.contains(SECRET.toLowerCase(Locale.ROOT))
				&& !lower.contains(hex(SECRET))
				&& !lower.contains(hex(SECRET.toUpperCase(Locale.ROOT))));
	}

	private static String hex(String s) {
		final StringBuilder ret = new StringBuilder();
		for (char ch : s.toCharArray()) {
			ret.append(ret.length() > 0 ? "," : "").append(
					Integer.toHexString(ch));
		}
		return ret.toString();
	}

	/** Beantwortet jede Anfrage mit der Seite, deren Name in der URL steht. */
	private static final class WebServer implements AutoCloseable {

		WebServer(Map<String, String> pages) throws IOException {
			server = new ServerSocket(0, 5, InetAddress.getByName("127.0.0.1"));
			final Thread thread = new Thread("test-web") {
				@Override
				public void run() {
					while (!server.isClosed()) {
						try (Socket socket = server.accept()) {
							answer(socket, pages);
						} catch (IOException x) {
							// close(), oder der Client meldet den Fehler selbst
						}
					}
				}
			};
			thread.setDaemon(true);
			thread.start();
		}

		private static void answer(Socket socket, Map<String, String> pages)
				throws IOException {
			socket.setSoTimeout(5000);
			final BufferedReader in = new BufferedReader(new InputStreamReader(
					socket.getInputStream(), "US-ASCII"));
			final String request = in.readLine();
			String line = request;
			while (line != null && !line.isEmpty()) {
				line = in.readLine();
			}
			String body = "";
			for (Map.Entry<String, String> e : pages.entrySet()) {
				if (request != null && request.contains("/" + e.getKey())) {
					body = e.getValue();
				}
			}
			final OutputStream out = socket.getOutputStream();
			out.write(("HTTP/1.0 200 OK\r\nContent-Length: " + body.length()
					+ "\r\n\r\n" + body).getBytes("US-ASCII"));
			out.flush();
		}

		String url() {
			return "http://127.0.0.1:" + server.getLocalPort() + "/";
		}

		@Override
		public void close() throws IOException {
			server.close();
		}

		private final ServerSocket server;
	}

	private static final IDisplayListener SCREEN = new IDisplayListener() {
		public void displayChanged(IDisplayStatus display) {
		}

		public void displayInfo(String text) {
		}

		public void displayInfo(int resId) {
		}
	};

	private static final String UPPER = SECRET.toUpperCase(Locale.ROOT);

	/**
	 * Ab Zeile 1 ist das erste Zeichen ein Flag-Byte und gehört nicht zum Text;
	 * ohne eines davor fehlte SECRET der Anfang, und der Test sähe es nicht.
	 * Die 8 steht für die Zeile mit dem Cursor.
	 */
	private static final String[] MESSAGES = {
			"NSE0" + SECRET + " Radio", "NSE1\u0008" + SECRET + " Song",
			"NSE2\u0001" + UPPER, "NSE3 " + SECRET, "NSE4 " + SECRET,
			"NSE5 " + SECRET, "NSE6 " + SECRET, "NSE7 " + SECRET,
			"NSE8 " + SECRET, "NSE0" + SECRET,
			"NSE8  [  1/ 26 ] " + SECRET, "NSA1 " + UPPER, "NSFRN " + UPPER,
			"NSH01" + UPPER, "IPE0" + SECRET, "IPE1\u0008" + UPPER,
			"IPE2 " + SECRET, "IPE3 " + SECRET, "IPE4 " + SECRET,
			"IPE5 " + SECRET, "IPE6 " + SECRET, "IPE7 " + SECRET,
			"IPE8 " + SECRET, "SSFUNDVD " + UPPER, "R1" + UPPER, "R2" + SECRET,
			"TFANNAME" + UPPER, "HDST NAME " + UPPER, "HDARTIST " + UPPER,
			"HDTITLE " + SECRET, "HDALBUM " + UPPER, "HDGENRE " + UPPER,
			"XMCH NAME " + UPPER, "XMARTIST " + UPPER, "XMTITLE " + SECRET,
			"STCH NAME " + UPPER, "STARTIST " + UPPER, "STTITLE " + SECRET,
			"QQNEU " + SECRET };

	private static final String INPUT_PAGE = "<select name='listInputFunction'>"
			+ "<option value='DVD'>" + SECRET + "</option>"
			+ "<option value='TUNER' selected>TUNER</option></select>\n";
	private static final String ZONE_PAGE = "<input name='Main' value=\"" + SECRET
			+ "\" />\n";
	private static final String QUICK_PAGE = "<input name='textQuickSelectNameSelect1' value=\""
			+ SECRET + "\" />\n";

	private TestPrivacy log;
}
