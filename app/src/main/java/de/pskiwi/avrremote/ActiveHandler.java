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
package de.pskiwi.avrremote;

import java.util.Timer;
import java.util.TimerTask;

import android.content.Context;
import android.os.SystemClock;
import de.pskiwi.avrremote.core.ResilentConnector;
import de.pskiwi.avrremote.log.Logger;

/** Wie lange bleibt die Verbindung zum AVR aktiv ? */
public final class ActiveHandler {

	private final class StopConnectorTask extends TimerTask {
		@Override
		public void run() {
			Logger.info("run stopConnectorRunnable");
			// Der Task kann durch Doze/App-Standby beliebig verzoegert werden
			// und dann erst feuern, wenn laengst wieder eine Activity im
			// Vordergrund ist - und wuerde die Verbindung abraeumen, die
			// contextResumed() gerade aufgebaut hat. cancelCurrentTask()
			// gewinnt dieses Rennen nur manchmal.
			if (isInUse()) {
				// if it is the widget, widgetStopped() hangs up
				Logger.info("stopConnectorRunnable: in use -> skip");
				return;
			}
			connector.stop();
			// Die Wache oben ist kein atomares Check-then-Act: genau zwischen
			// ihr und dem stop() kann ein contextResumed() gelaufen sein, dessen
			// frisch gestarteten Reconnect-Thread stop() gerade entwertet hat.
			// Dann selbst heilen, sonst bleibt gar kein Reconnect-Loop uebrig.
			if (isActive()) {
				Logger.info("stopConnectorRunnable: resume won the race -> reconnect");
				connector.forceReconnect();
			} else if (widgetActive) {
				connector.quickConnect();
			}
		}
	}

	public ActiveHandler(ResilentConnector connector) {
		this.connector = connector;
	}

	public void contextResumed(Context context) {
		Logger.info("ActiveHandler.activity resumed " + context);
		// vor cancelCurrentTask(): ein StopConnectorTask, der jetzt gerade
		// laeuft, sieht so auf jeden Fall isActive()
		activeContext = context;
		lastScreen = context.getClass().getSimpleName();
		// "task != null" allein reicht nicht: der Timer kann durch Doze/App-
		// Standby beliebig verzoegert werden, auch weit ueber disconnectTimeout
		// hinaus, ohne dass StopConnectorTask je gefeuert hat. Stattdessen die
		// tatsaechlich vergangene Zeit seit contextPaused() gegen den Timeout
		// pruefen. Gedeckelt, weil der Timeout bis zu 2h betragen darf, das
		// "isRunning()" unten aber nur Sekunden lang etwas wert ist: es haengt
		// an Socket.isConnected(), und das bleibt nach einem einmal geglueckten
		// Connect fuer immer true - auch bei einem Socket, den Doze laengst
		// gekappt hat. Der Shortcut ist fuer Rotation, Dialoge und Tab-Wechsel
		// gedacht.
		final long quickReturnTimeout = Math.min(
				AVRSettings.getDisconnectTimeout(context), MAX_QUICK_RETURN_SEC) * 1000L;
		final boolean quickReturn = pausedAtElapsedRealtime >= 0
				&& SystemClock.elapsedRealtime() - pausedAtElapsedRealtime < quickReturnTimeout;
		pausedAtElapsedRealtime = -1;
		cancelCurrentTask();
		if (widgetActive
				&& (connector.isRunning() || connector.isConnectingQuickly())) {
			// The connection of the widget is seconds old and the service kept
			// its network. Hanging up would only mean being refused by the
			// receiver when connecting again.
			Logger.info("ActiveHandler: taking over the widget's connection");
			widgetConnection = false;
			connector.reconfigure(context);
		} else if (quickReturn) {
			if (!connector.isRunning()) {
				connector.reconfigure(context);
			}
		} else {
			// Laenger im Hintergrund (oder der Task konnte durch Doze/App-
			// Standby verzoegert werden) -> "isRunning()" beruht evtl. auf
			// einem Socket, den Android stillschweigend gekappt hat. Statt
			// dem zu vertrauen, Verbindung immer frisch aufbauen.
			connector.forceReconnect();
		}
	}

	public void contextPaused(Context context) {
		Logger.info("ActiveHandler.activity paused " + context + " / "
				+ activeContext);
		if (context == activeContext) {
			Logger.info("schedule close");
			// doppelte vermeiden
			cancelCurrentTask();
			task = new StopConnectorTask();
			final int disconnectTimeout = AVRSettings
					.getDisconnectTimeout(context);
			Logger.debug("auto disconnect :" + disconnectTimeout + "sec");
			pausedAtElapsedRealtime = SystemClock.elapsedRealtime();
			timer.schedule(task, disconnectTimeout * 1000);
			activeContext = null;
		}
	}

	/**
	 * The service of the home screen widget runs and keeps the network of the
	 * process alive. Main thread, like everything here.
	 *
	 * @return true if the caller has to connect. An open connection of the app is
	 *         only used right after leaving it: some seconds later Android cuts
	 *         it off, and a command sent then would get lost.
	 */
	public boolean widgetStarted() {
		widgetActive = true;
		if (isActive()) {
			widgetConnection = false;
		} else {
			widgetConnection = !connector.isRunning()
					|| pausedAtElapsedRealtime < 0
					|| SystemClock.elapsedRealtime() - pausedAtElapsedRealtime > MAX_WIDGET_REUSE;
		}
		return widgetConnection;
	}

	/** Hangs up, unless the app uses the connection or hangs up by itself. */
	public void widgetStopped(Context context) {
		widgetActive = false;
		if (isActive()) {
			return;
		}
		final boolean closeScheduled = pausedAtElapsedRealtime >= 0
				&& SystemClock.elapsedRealtime() - pausedAtElapsedRealtime < AVRSettings
						.getDisconnectTimeout(context) * 1000L;
		if (widgetConnection || !closeScheduled) {
			connector.stop();
		}
	}

	/** Whether the app or the widget needs the connection. */
	public boolean isInUse() {
		return isActive() || widgetActive;
	}

	/**
	 * Der Verbindung beim naechsten contextResumed() nicht mehr glauben, auch
	 * bei schneller Rueckkehr - fuer einen WLAN-Wechsel, -Verlust oder ein
	 * zurueckgekehrtes WLAN im Hintergrund und einen dort beendeten Reset: ihr
	 * Socket haengt dann evtl. an einem verlorenen Netz, und isRunning() sieht
	 * das nicht. Ebenso nach erteilter ACCESS_LOCAL_NETWORK: der Loop davor
	 * waehlte ins Leere.
	 * Main-Thread, wie contextResumed() und contextPaused().
	 */
	public void distrustConnection() {
		pausedAtElapsedRealtime = -1;
	}

	/** Der zuletzt gezeigte Bildschirm, auch nach dem Verlassen der App. */
	public String getScreen() {
		return lastScreen + (isActive() ? "" : " (paused)");
	}

	// läuft gerade eine Activity
	public boolean isActive() {
		return activeContext != null;
	}

	private void cancelCurrentTask() {
		if (task != null) {
			task.cancel();
			task = null;
		}
	}

	@Override
	public String toString() {
		return "ActiveHandler " + connector + " " + activeContext;
	}

	// volatile: der Absturzbericht entsteht auf dem abgestürzten Thread
	private volatile String lastScreen = "none";
	// Die Variable task darf nur im EDT verändert werden !
	private TimerTask task;
	// -1 = kein Pause-Zeitpunkt gemerkt (z.B. allererstes contextResumed())
	// oder verworfen, siehe distrustConnection()
	private long pausedAtElapsedRealtime = -1;
	// volatile: wird vom Timer-Thread in StopConnectorTask gelesen
	private volatile Context activeContext;
	// volatile for the same reason
	private volatile boolean widgetActive;
	// the widget opened the connection, not the app
	private boolean widgetConnection;
	private final Timer timer = new Timer("StopConnector-Timer", true);
	private final ResilentConnector connector;
	// so lange darf contextResumed() der bestehenden Verbindung glauben
	private static final int MAX_QUICK_RETURN_SEC = 60;
	// Android cuts the network about 6 s after leaving the app, see CONNECTION.md
	private static final long MAX_WIDGET_REUSE = 4000;
}
