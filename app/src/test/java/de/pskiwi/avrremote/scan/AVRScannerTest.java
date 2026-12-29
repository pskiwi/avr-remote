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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.ConnectException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.net.URL;
import java.net.URLConnection;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.content.Context;
import android.net.ConnectivityManager;
import android.net.LinkAddress;
import android.net.LinkProperties;
import android.net.Network;
import android.os.AsyncTask;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.Implementation;
import org.robolectric.annotation.Implements;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;
import org.robolectric.shadows.ShadowNetwork;
import org.robolectric.util.ReflectionHelpers;
import org.robolectric.util.ReflectionHelpers.ClassParameter;

import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.scan.AVRScanner.ScanResult;

/**
 * Die Suche vom Start bis zur gespeicherten Adresse, wie der Assistent sie
 * aufruft. Ersetzt ist, was ein echtes Netz braucht: die SSDP-Frage, die
 * Prüfung einer Adresse und HTTP über das simulierte WLAN, wo niemand
 * antwortet. Der Receiver auf localhost liegt außerhalb dieses WLANs, seine
 * Beschreibung kommt wirklich über HTTP und ist die eines echten AVR-3310.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35, shadows = { AVRScannerTest.FakeDiscovery.class,
		AVRScannerTest.FakeTester.class, AVRScannerTest.DeadNetwork.class })
public final class AVRScannerTest {

	/** Wer auf die SSDP-Frage antwortet. */
	@Implements(SSDPDiscovery.class)
	public static final class FakeDiscovery {

		@Implementation
		protected static Map<InetAddress, List<String>> search() {
			return answers;
		}

		private static final Map<InetAddress, List<String>> answers = new ConcurrentHashMap<>();
	}

	/** Welche Adressen Receiver sind. */
	@Implements(AVRTargetTester.class)
	public static final class FakeTester {

		@Implementation
		protected static boolean testCandidate(InetAddress address) {
			asked.add(address.getHostAddress());
			return receivers.contains(address.getHostAddress());
		}

		private static final List<String> asked = Collections
				.synchronizedList(new ArrayList<>());
		private static final Set<String> receivers = ConcurrentHashMap
				.newKeySet();
	}

	/** Im simulierten WLAN gibt niemand eine Beschreibung heraus. */
	@Implements(Network.class)
	public static final class DeadNetwork extends ShadowNetwork {

		@Implementation
		protected URLConnection openConnection(URL url) throws IOException {
			descriptions.add(url.toString());
			throw new ConnectException("nobody there");
		}

		private static final List<String> descriptions = Collections
				.synchronizedList(new ArrayList<>());
	}

	@Before
	public void openScreen() {
		FakeDiscovery.answers.clear();
		FakeTester.asked.clear();
		FakeTester.receivers.clear();
		DeadNetwork.descriptions.clear();
		controller = Robolectric.buildActivity(Activity.class).setup();
		activity = controller.get();
	}

	@After
	public void leaveWiFi() {
		if (network != null) {
			callback().onLost(network);
		}
	}

	@Test
	public void withoutWiFiTheSearchSaysSo() {
		scan();
		assertError("WiFi not connected");
		assertTrue(FakeTester.asked.isEmpty());
	}

	/** Von der Antwort im Netz bis zur gespeicherten Adresse. */
	@Test
	public void aReceiverThatAnswersIsOfferedAndStored() throws Exception {
		joinWiFi("192.0.2.5", 24);
		try (ServerSocket server = new ServerSocket(0, 5,
				InetAddress.getByName("127.0.0.1"))) {
			serveDescription(server);
			FakeDiscovery.answers.put(
					InetAddress.getByName("127.0.0.1"),
					Collections.singletonList("http://127.0.0.1:"
							+ server.getLocalPort() + "/description.xml"));
			// ein Drucker, der auch auf SSDP antwortet
			FakeDiscovery.answers.put(InetAddress.getByName("192.0.2.77"),
					Collections.<String> emptyList());
			FakeTester.receivers.add("127.0.0.1");
			scan();
			final AlertDialog dialog = waitForResult();
			assertEquals(activity.getString(R.string.SelectAVRIP), title(dialog));
			assertEquals(1, dialog.getListView().getCount());
			assertEquals("DENON AVR-3310 \u2013 127.0.0.1  (SSDP)", dialog
					.getListView().getAdapter().getItem(0));
			// woran zu sehen ist, dass die App sich neu einrichtet
			AVRSettings.setAVRModel(activity, "AVR-3310", 0);
			select(dialog, 0);
		}
		assertEquals("AVR3310", app().getModelConfigurator().getModel()
				.getClass().getSimpleName());
		assertEquals("127.0.0.1", AVRSettings.getAVRIP(activity, 1));
		assertEquals("other receivers stay as they are", "",
				AVRSettings.getAVRIP(activity, 0));
		assertEquals("AVR-3310", selected.getSuggestedModel());
		assertEquals(Arrays.asList("finished", "selected"), events);
		assertEquals("no sweep after an answer", 2, FakeTester.asked.size());
	}

	/** Antwortet niemand, wird jede Adresse des Netzes einmal geprüft. */
	@Test
	public void withoutAnAnswerEveryAddressIsTried() throws Exception {
		joinWiFi("192.0.2.5", 28);
		FakeTester.receivers.add("192.0.2.14");
		scan();
		final AlertDialog dialog = waitForResult();
		final String entry = (String) dialog.getListView().getAdapter()
				.getItem(0);
		assertTrue(entry, entry.startsWith("192.0.2.14 / "));
		assertTrue(entry, entry.endsWith("(Scan)"));
		final List<String> expected = new ArrayList<>();
		for (int i = 1; i <= 14; i++) {
			expected.add("192.0.2." + i);
		}
		final List<String> asked = new ArrayList<>(FakeTester.asked);
		Collections.sort(expected);
		Collections.sort(asked);
		assertEquals(expected, asked);
		assertEquals(
				Collections.singletonList("http://192.0.2.14:8080/description.xml"),
				DeadNetwork.descriptions);
		select(dialog, 0);
		assertEquals("192.0.2.14", AVRSettings.getAVRIP(activity, 1));
		assertNull(selected.getSuggestedModel());
	}

	@Test
	public void nothingFoundIsReported() throws Exception {
		joinWiFi("192.0.2.5", 29);
		scan();
		waitForResult();
		assertError(activity.getString(R.string.NoIpFound));
	}

	/** In einem großen Netz wird nur gefragt, nicht abgesucht. */
	@Test
	public void aLargeNetworkIsNotSwept() throws Exception {
		joinWiFi("192.0.2.5", 16);
		scan();
		waitForResult();
		assertTrue(FakeTester.asked.isEmpty());
		assertError(activity.getString(R.string.AutoScanNotSupported));
	}

	/** Ohne das bliebe der Einrichtungs-Assistent für immer stumm. */
	@Test
	public void cancellingTheListEndsTheSearch() throws Exception {
		joinWiFi("192.0.2.5", 29);
		FakeTester.receivers.add("192.0.2.3");
		scan();
		waitForResult().cancel();
		ShadowLooper.idleMainLooper();
		assertEquals(Collections.singletonList("finished"), events);
		assertEquals("", AVRSettings.getAVRIP(activity, 1));
	}

	@Test
	public void cancellingTheErrorEndsTheSearch() {
		scan();
		((AlertDialog) ShadowDialog.getLatestDialog()).cancel();
		ShadowLooper.idleMainLooper();
		assertEquals(Collections.singletonList("finished"), events);
	}

	/** Wer den Bildschirm während der Suche verlässt, bekommt nichts mehr. */
	@Test
	public void aClosedScreenGetsNoResult() throws Exception {
		joinWiFi("192.0.2.5", 29);
		FakeTester.receivers.add("192.0.2.3");
		scan();
		controller.pause().stop().destroy();
		// AsyncTask arbeitet der Reihe nach: Danach ist die Suche fertig
		final CountDownLatch done = new CountDownLatch(1);
		AsyncTask.SERIAL_EXECUTOR.execute(done::countDown);
		assertTrue(done.await(TIMEOUT, TimeUnit.MILLISECONDS));
		ShadowLooper.idleMainLooper();
		assertEquals(6, FakeTester.asked.size());
		assertEquals(progress, ShadowDialog.getLatestDialog());
		assertTrue(events.isEmpty());
	}

	private void scan() {
		AVRScanner.scanIP(activity, app(), () -> events.add("finished"), 1,
				result -> {
					events.add("selected");
					selected = result;
				});
		progress = ShadowDialog.getLatestDialog();
	}

	private AlertDialog waitForResult() throws Exception {
		final long end = System.currentTimeMillis() + TIMEOUT;
		while (System.currentTimeMillis() < end) {
			ShadowLooper.idleMainLooper();
			final Dialog dialog = ShadowDialog.getLatestDialog();
			if (dialog != null && !(dialog instanceof ProgressDialog)) {
				assertFalse("still says please wait", progress.isShowing());
				return (AlertDialog) dialog;
			}
			Thread.sleep(10);
		}
		throw new AssertionError("no result");
	}

	private void select(AlertDialog dialog, int position) {
		dialog.getListView().performItemClick(
				dialog.getListView().getAdapter()
						.getView(position, null, dialog.getListView()),
				position, position);
		ShadowLooper.idleMainLooper();
	}

	private void assertError(String message) {
		final AlertDialog dialog = (AlertDialog) ShadowDialog
				.getLatestDialog();
		assertEquals(activity.getString(R.string.ScanFailed), title(dialog));
		assertEquals(message, String.valueOf(Shadows.shadowOf(dialog)
				.getMessage()));
		dialog.getButton(AlertDialog.BUTTON_NEUTRAL).performClick();
		ShadowLooper.idleMainLooper();
		assertEquals(Collections.singletonList("finished"), events);
	}

	private static String title(AlertDialog dialog) {
		return String.valueOf(Shadows.shadowOf(dialog).getTitle());
	}

	/** Ein Abruf der Beschreibung, dann ist Schluss. */
	private static void serveDescription(ServerSocket server) {
		final Thread thread = new Thread(() -> {
			try (Socket socket = server.accept();
					InputStream description = AVRScannerTest.class
							.getResourceAsStream("/de/pskiwi/avrremote/http/avr3310-description.xml")) {
				socket.getInputStream().read(new byte[2048]);
				final byte[] body = description.readAllBytes();
				final OutputStream out = socket.getOutputStream();
				out.write(("HTTP/1.1 200 OK\r\nContent-Length: "
						+ body.length + "\r\nConnection: close\r\n\r\n")
						.getBytes("US-ASCII"));
				out.write(body);
				out.flush();
			} catch (Exception x) {
				// dann fehlt der Name im Ergebnis, und der Test sagt es
			}
		});
		thread.setDaemon(true);
		thread.start();
	}

	/** Meldet der App ein WLAN, wie Android es täte. */
	private void joinWiFi(String ip, int prefixLength) throws Exception {
		network = ShadowNetwork.newInstance(17);
		callback().onAvailable(network);
		final LinkProperties properties = new LinkProperties();
		// Konstruktor und addLinkAddress() stehen nicht im SDK
		ReflectionHelpers.callInstanceMethod(properties, "addLinkAddress",
				ClassParameter.from(LinkAddress.class, ReflectionHelpers
						.callConstructor(LinkAddress.class, ClassParameter
								.from(InetAddress.class,
										InetAddress.getByName(ip)),
								ClassParameter.from(int.class, prefixLength))));
		callback().onLinkPropertiesChanged(network, properties);
		assertNotNull(app().getLocalNetwork().getIPv4());
	}

	private static ConnectivityManager.NetworkCallback callback() {
		final ConnectivityManager connectivity = (ConnectivityManager) app()
				.getSystemService(Context.CONNECTIVITY_SERVICE);
		return Shadows.shadowOf(connectivity).getNetworkCallbacks()
				.iterator().next();
	}

	private static AVRApplication app() {
		return (AVRApplication) RuntimeEnvironment.getApplication();
	}

	private static final int TIMEOUT = 20000;

	private final List<String> events = new ArrayList<>();
	private ScanResult selected;
	private Dialog progress;
	private Network network;
	private ActivityController<Activity> controller;
	private Activity activity;
}
