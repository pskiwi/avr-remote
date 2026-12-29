package de.pskiwi.avrremote;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertTrue;

import android.app.AlertDialog;
import android.app.Dialog;
import android.app.ProgressDialog;
import android.preference.PreferenceManager;
import android.widget.TextView;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.shadows.ShadowLooper;

import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.core.ResilentConnector;

/**
 * Wann der Hauptbildschirm sagt, dass etwas mit der Verbindung nicht stimmt.
 * Die Uhr der App läuft hier nur, wenn der Test sie weiterstellt, die Pausen
 * des Reconnect-Loops sind echt.
 *
 * Der Port steht in der Adresse, die App prüft die Erreichbarkeit dann nicht
 * und nennt immer "Verbindungsproblem", nie die falsche Adresse. Ob überhaupt
 * ein Hinweis kommt, wird für beide an derselben Stelle entschieden.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class ConnectionHintTest {

	private final AVRApplication app = (AVRApplication) RuntimeEnvironment
			.getApplication();
	private final List<Socket> open = new CopyOnWriteArrayList<Socket>();
	private ServerSocket server;
	private ActivityController<AVRRemote> screen;

	@Before
	public void start() throws Exception {
		switchOn(0);
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putBoolean("AVRLookChosen", true)
				.putString("AVRModel", "AVR-3310")
				.putString("avrip", "127.0.0.1:" + server.getLocalPort())
				// Loopback zählt nicht als eigenes Netz
				.putBoolean("AVRUseMobileNetwork", true).commit();
		app.getModelConfigurator().update();
	}

	@After
	public void stop() throws Exception {
		screen.pause().stop().destroy();
		app.getConnector().stop();
		switchOff();
	}

	/** Stromlos: weiter versuchen, erst nach einer Weile ein Hinweis. */
	@Test
	public void aReceiverThatWentAwayGetsTimeToReturn() throws Exception {
		openConnected();
		loseTheReceiver();
		waitForTheHint();
		assertFalse("Hinweis, während der Receiver neu startet", hasHint());
		assertTrue(ShadowDialog.getLatestDialog() instanceof ProgressDialog);
		assertTrue(ShadowDialog.getLatestDialog().isShowing());

		idle(180);
		waitForTheHint();
		assertTrue("Hinweis fehlt", hasHint());

		// und er verschwindet, sobald die Verbindung wieder steht
		switchOn(server.getLocalPort());
		await("nicht verbunden", this::isConnected);
		assertFalse("Hinweis blieb stehen", hasHint());
		assertFalse(screen.get().getConfigurationAssistant().isVisible());
	}

	@Test
	public void aDismissedProgressStillLeadsToTheHint() throws Exception {
		openConnected();
		loseTheReceiver();
		ShadowDialog.getLatestDialog().cancel();
		ShadowLooper.idleMainLooper();
		assertFalse(hasHint());
		// ein Statuswechsel, etwa beim Hochfahren, holt ihn nicht zurück
		final boolean reachable = app.getEnableManager().getCurrentStatus()
				.is(StatusFlag.Reachable);
		app.getEnableManager().setStatus(StatusFlag.Reachable, !reachable);
		ShadowLooper.idleMainLooper();
		assertFalse("wieder da", ShadowDialog.getLatestDialog().isShowing());
		app.getEnableManager().setStatus(StatusFlag.Reachable, reachable);

		idle(180);
		waitForTheHint();
		assertTrue("Hinweis fehlt", hasHint());
	}

	@Test
	public void aReceiverThatNeverAnsweredGetsTheHintAtOnce()
			throws Exception {
		switchOff();
		openScreen();
		await("kein Versuch", () -> app.getConnector().getHistory()
				.toString().contains("failed"));
		waitForTheHint();
		assertTrue("Hinweis fehlt", hasHint());
	}

	private void openScreen() {
		screen = Robolectric.buildActivity(AVRRemote.class).setup();
		// das simulierte Telefon hat keins und meldet das nach einer Weile
		idle(10);
		app.getEnableManager().setStatus(StatusFlag.WLAN, true);
	}

	private void openConnected() throws Exception {
		openScreen();
		await("nicht verbunden", this::isConnected);
		assertFalse(hasHint());
	}

	private void loseTheReceiver() throws Exception {
		switchOff();
		await("Abbruch nicht bemerkt", () -> !isConnected()
				&& app.getConnector().isExpectedBack());
		ShadowLooper.idleMainLooper();
		assertNotNull(ShadowDialog.getLatestDialog());
	}

	private static void waitForTheHint() {
		idle(ResilentConnector.RECONNECT_WAIT_TIME / 1000 + 1);
	}

	private static void idle(int seconds) {
		ShadowLooper.idleMainLooper(seconds, TimeUnit.SECONDS);
	}

	private boolean isConnected() {
		return app.getEnableManager().getCurrentStatus().is(
				StatusFlag.Connected);
	}

	private boolean hasHint() {
		ShadowLooper.idleMainLooper();
		for (Dialog d : ShadowDialog.getShownDialogs()) {
			if (d instanceof AlertDialog && !(d instanceof ProgressDialog)
					&& d.isShowing()) {
				// der andere mögliche Hinweis wäre "WLAN nicht aktiv"
				assertEquals(app.getText(R.string.AVRReset).toString(),
						((TextView) d.findViewById(android.R.id.message))
								.getText().toString());
				return true;
			}
		}
		return false;
	}

	private static void await(String message, BooleanSupplier condition)
			throws Exception {
		final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(25);
		while (!condition.getAsBoolean()) {
			assertTrue(message, System.nanoTime() < end);
			ShadowLooper.idleMainLooper();
			Thread.sleep(10);
		}
		ShadowLooper.idleMainLooper();
	}

	private void switchOn(int port) throws IOException {
		final ServerSocket s = new ServerSocket();
		s.setReuseAddress(true);
		s.bind(new InetSocketAddress(InetAddress.getByName("127.0.0.1"),
				port));
		server = s;
		final Thread thread = new Thread(() -> {
			try {
				while (true) {
					open.add(s.accept());
				}
			} catch (IOException x) {
				// ausgeschaltet
			}
		}, "fake-receiver");
		thread.setDaemon(true);
		thread.start();
	}

	private void switchOff() throws IOException {
		server.close();
		for (Socket s : open) {
			s.close();
		}
		open.clear();
	}
}
