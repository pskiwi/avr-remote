package de.pskiwi.avrremote.core;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.IOException;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import android.content.Context;
import android.preference.PreferenceManager;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.ActiveHandler;
import de.pskiwi.avrremote.EnableManager;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.models.ModelConfigurator;

/**
 * Der Reconnect-Loop gegen einen Receiver, der auflegt, ausgeschaltet ist oder
 * die Adresse wechselt.
 *
 * Mit den echten Wartezeiten, also mindestens eine Sekunde je Verbindung
 * (Connector) und zwei bis zur nächsten Runde. Der Port steht mit in der
 * Adresse, checkAddress() fragt das Gerät dann nicht: was die App über
 * Erreichbarkeit und belegten Steuerport sagt, prüft hier nichts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class ResilentConnectorTest {

	/** Nimmt Verbindungen an und merkt sich alle, bis einer auflegt. */
	private static final class FakeReceiver {

		FakeReceiver(int port) throws IOException {
			server = new ServerSocket();
			server.setReuseAddress(true);
			server.bind(new InetSocketAddress(
					InetAddress.getByName("127.0.0.1"), port));
			start("fake-receiver", this::accept);
		}

		private void accept() {
			while (true) {
				final Socket socket;
				try {
					socket = server.accept();
				} catch (IOException x) {
					return;
				}
				accepted.incrementAndGet();
				open.add(socket);
				start("fake-receiver-read", () -> read(socket));
			}
		}

		private void read(Socket socket) {
			final StringBuilder line = new StringBuilder();
			try (socket) {
				final InputStream in = socket.getInputStream();
				int ch;
				while ((ch = in.read()) != -1) {
					if (ch == '\r') {
						commands.add(line.toString());
						line.setLength(0);
					} else {
						line.append((char) ch);
					}
				}
			} catch (IOException x) {
				// aufgelegt, von welcher Seite auch immer
			} finally {
				open.remove(socket);
			}
		}

		void hangUp() throws IOException {
			for (Socket s : open) {
				s.close();
			}
		}

		void switchOff() throws IOException {
			server.close();
			hangUp();
		}

		String getAddress() {
			return "127.0.0.1:" + getPort();
		}

		int getPort() {
			return server.getLocalPort();
		}

		private static void start(String name, Runnable r) {
			final Thread thread = new Thread(r, name);
			thread.setDaemon(true);
			thread.start();
		}

		private final ServerSocket server;
		private final AtomicInteger accepted = new AtomicInteger();
		private final List<Socket> open = new CopyOnWriteArrayList<Socket>();
		private final BlockingQueue<String> commands = new LinkedBlockingQueue<String>();
	}

	private final Context ctx = RuntimeEnvironment.getApplication();
	private final EnableManager enableManager = new EnableManager(Runnable::run);
	private final List<String> events = new CopyOnWriteArrayList<String>();
	private FakeReceiver receiver;
	private ResilentConnector connector;
	private volatile boolean foreground = true;

	@Before
	public void start() throws Exception {
		receiver = new FakeReceiver(0);
		AVRSettings.setAVRIP(ctx, receiver.getAddress(), 0);
		// Loopback zählt nicht als eigenes Netz, siehe LocalNetwork.mayConnect()
		setMobileNetwork(true);
		connector = new ResilentConnector(enableManager, s -> {
		}, new ModelConfigurator(ctx, new RenameService(ctx)));
		connector.setForeground(() -> foreground);
		connector.addListener(new IConnectionListener() {
			public void openedConnection(IConnector con) {
				events.add("opened");
			}

			public void closedConnection(IConnector con) {
				events.add("closed");
			}
		});
		events.clear();
	}

	@After
	public void stop() throws Exception {
		connector.stop();
		receiver.switchOff();
	}

	@Test
	public void connectsAgainAfterTheReceiverHungUp() throws Exception {
		connector.reconfigure(ctx);
		awaitConnection(1);
		receiver.hangUp();
		await("Abbruch nicht gemeldet", () -> events.contains("closed"));
		assertFalse(isConnected());
		// er war nie stumm, also fährt er auch nicht hoch
		assertFalse(connector.isExpectedBack());

		awaitConnection(2);
		assertEquals("[opened, closed, opened]", events.toString());
		// und Kommandos gehen an die neue Verbindung
		receiver.commands.clear();
		connector.send("PWON");
		assertEquals("PWON", receiver.commands.poll(5, TimeUnit.SECONDS));
	}

	/**
	 * Solange der Receiver aus ist, wächst die Pause zwischen den Versuchen.
	 * Nach einer geglückten Verbindung fängt sie wieder klein an.
	 */
	@Test
	public void keepsTryingWhileTheReceiverIsOff() throws Exception {
		receiver.switchOff();
		connector.reconfigure(ctx);
		// Versuche nach 0 und 2 s, der nächste erst nach weiteren 4 s
		await("kein zweiter Versuch", () -> connector.getHistory().toString()
				.contains("(2x) failed"));
		assertFalse(isConnected());
		receiver = new FakeReceiver(receiver.getPort());
		awaitConnection(1);

		receiver.hangUp();
		final long start = System.nanoTime();
		awaitConnection(2);
		final long millis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime()
				- start);
		// 2 s Pause und 1 s im Connector, ohne Zurücksetzen wären es 8 s Pause
		assertTrue("erst nach " + millis + " ms", millis < 7000);
	}

	/** Stromlos: die Adresse stimmt noch, nur für eine Weile. */
	@Test
	public void expectsAReceiverBackThatJustWentAway() throws Exception {
		connector.reconfigure(ctx);
		awaitConnection(1);
		assertFalse(connector.isExpectedBack());
		receiver.switchOff();
		await("nicht erwartet", connector::isExpectedBack);
		// auch nach dem Zurückkehren in die App
		connector.forceReconnect();
		assertTrue(connector.isExpectedBack());

		// solange er stumm bleibt, wird weiter gewartet ...
		final Duration half = Duration.ofMillis(
				ResilentConnector.RETURN_WAIT / 2);
		ShadowSystemClock.advanceBy(half);
		await("nicht mehr erwartet", connector::isExpectedBack);
		// ... aber nicht für immer, auch nach einem neuen Versuch nicht
		ShadowSystemClock.advanceBy(half);
		final String before = connector.getHistory().toString();
		await("kein neuer Versuch", () -> !connector.getHistory().toString()
				.equals(before));
		Thread.sleep(200);
		assertFalse(connector.isExpectedBack());
	}

	@Test
	public void doesNotExpectAReceiverThatNeverAnswered() throws Exception {
		receiver.switchOff();
		connector.reconfigure(ctx);
		await("kein Versuch", () -> connector.getHistory().toString()
				.contains("failed"));
		assertFalse(connector.isExpectedBack());
	}

	/** Die Erfahrung mit der alten Adresse sagt nichts über die neue. */
	@Test
	public void aChangedAddressIsNotExpectedBack() throws Exception {
		connector.reconfigure(ctx);
		awaitConnection(1);
		receiver.switchOff();
		await("nicht erwartet", connector::isExpectedBack);
		AVRSettings.setAVRIP(ctx, "127.0.0.1:1", 0);
		connector.reconfigure(ctx);
		assertFalse(connector.isExpectedBack());
	}

	/**
	 * Jeder Neustart lässt den alten Thread stehen, wo er gerade ist. Am Ende
	 * darf trotzdem nur eine Verbindung offen sein, denn mehr als eine lässt
	 * der Receiver nicht zu.
	 */
	@Test
	public void repeatedReconnectsLeaveOneConnection() throws Exception {
		// vor, während und nach der Sekunde, die der Connector wartet
		for (int millis : new int[] { 0, 5, 300, 1000, 1010, 1020, 1200 }) {
			connector.forceReconnect();
			Thread.sleep(millis);
		}
		connector.forceReconnect();
		await("keine Verbindung", this::isConnected);
		await("mehr als eine Verbindung offen",
				() -> receiver.open.size() == 1);
		// auch kein abgelöster Thread baut später noch eine auf oder räumt ab
		final int accepted = receiver.accepted.get();
		Thread.sleep(2500);
		assertEquals(accepted, receiver.accepted.get());
		assertEquals(1, receiver.open.size());
		assertTrue(isConnected());
		assertTrue(connector.isRunning());
	}

	@Test
	public void stopEndsTheConnectionAndTheAttempts() throws Exception {
		connector.reconfigure(ctx);
		awaitConnection(1);
		connector.stop();
		await("Verbindung blieb offen", () -> receiver.open.isEmpty());
		assertFalse(isConnected());
		assertFalse(connector.isRunning());
		assertNoFurtherConnection(1);
	}

	/** Im Hintergrund sperrt Android das Netz, dort lohnt kein Versuch. */
	@Test
	public void noAttemptsInTheBackgroundUntilTheAppReturns() throws Exception {
		connector.reconfigure(ctx);
		awaitConnection(1);
		foreground = false;
		receiver.hangUp();
		await("Abbruch nicht gemeldet", () -> events.contains("closed"));
		assertNoFurtherConnection(1);

		foreground = true;
		connector.reconfigure(ctx);
		awaitConnection(2);
	}

	@Test
	public void changedAddressMovesTheConnection() throws Exception {
		connector.reconfigure(ctx);
		awaitConnection(1);
		// unverändert: die Verbindung bleibt
		connector.reconfigure(ctx);
		assertTrue(isConnected());
		assertEquals(1, receiver.open.size());

		final FakeReceiver old = receiver;
		receiver = new FakeReceiver(0);
		try {
			AVRSettings.setAVRIP(ctx, receiver.getAddress(), 0);
			connector.reconfigure(ctx);
			awaitConnection(1);
			await("alte Verbindung blieb offen", () -> old.open.isEmpty());
			assertEquals(1, old.accepted.get());
		} finally {
			old.switchOff();
		}
	}

	/** Ohne WLAN wählt die App nicht ins Mobilfunknetz, außer erlaubt. */
	@Test
	public void noAttemptOutsideTheLocalNetwork() throws Exception {
		setMobileNetwork(false);
		connector.reconfigure(ctx);
		await("nicht vermerkt", () -> connector.getHistory().toString()
				.contains("is in no local subnet"));
		assertEquals(0, receiver.accepted.get());
		// der Loop läuft weiter und merkt, wenn es wieder geht
		setMobileNetwork(true);
		awaitConnection(1);
	}

	/** Drehen, Dialoge, Tab-Wechsel: die Verbindung bleibt stehen. */
	@Test
	public void quickReturnKeepsTheConnection() throws Exception {
		final ActiveHandler handler = new ActiveHandler(connector);
		handler.contextResumed(ctx);
		awaitConnection(1);
		handler.contextPaused(ctx);
		handler.contextResumed(ctx);
		assertTrue(isConnected());
		assertNoFurtherConnection(1);

		// nach einem WLAN-Wechsel im Hintergrund ist ihr nicht mehr zu trauen
		handler.contextPaused(ctx);
		handler.distrustConnection();
		handler.contextResumed(ctx);
		awaitConnection(2);
	}

	@Test
	public void leavingTheAppHangsUpAfterTheDisconnectTime() throws Exception {
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putString("AVRDisconnectTimeout", "1").commit();
		final ActiveHandler handler = new ActiveHandler(connector);
		handler.contextResumed(ctx);
		awaitConnection(1);
		handler.contextPaused(ctx);
		assertEquals(1, receiver.open.size());
		await("Verbindung blieb offen", () -> receiver.open.isEmpty());
		assertNoFurtherConnection(1);

		handler.contextResumed(ctx);
		awaitConnection(2);
	}

	/** Die {@code count}-te angenommene Verbindung steht, und nur sie. */
	private void awaitConnection(int count) throws Exception {
		await("keine Verbindung " + count,
				() -> receiver.accepted.get() == count && isConnected());
		assertEquals(1, receiver.open.size());
	}

	/** Länger als die kürzeste Pause zwischen zwei Versuchen. */
	private void assertNoFurtherConnection(int count) throws Exception {
		Thread.sleep(2500);
		assertEquals(count, receiver.accepted.get());
	}

	private boolean isConnected() {
		return enableManager.getCurrentStatus().is(StatusFlag.Connected);
	}

	private void setMobileNetwork(boolean use) {
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putBoolean("AVRUseMobileNetwork", use).commit();
	}

	private void await(String message, BooleanSupplier condition)
			throws Exception {
		final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
		while (!condition.getAsBoolean()) {
			assertTrue(message + "\n" + connector.getHistory(),
					System.nanoTime() < end);
			Thread.sleep(10);
		}
	}
}
