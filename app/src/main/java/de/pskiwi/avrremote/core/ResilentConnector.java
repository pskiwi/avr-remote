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

import java.io.IOException;
import java.net.SocketTimeoutException;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.BooleanSupplier;

import android.content.Context;
import android.os.SystemClock;
import de.pskiwi.avrremote.EnableManager;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.scan.LocalNetwork;

/** Hält die Verbindung zum AVR. */
public final class ResilentConnector implements ISender {

	// Verwaltung des Verbindungsthreads.
	// Paketprivat statt private, damit ThreadHandlerTest drankommt: der
	// ResilentConnector selbst ist nur mit Robolectric zu bauen
	// (EnableManager, ModelConfigurator, Context), diese Klasse dagegen kennt
	// nur Thread und Logger. Gleiches Muster wie ModelConfigurator.createModel().
	final static class ThreadHandler {

		// isAlive(), nicht nur "!= null": ein gestorbener Thread wuerde
		// reconfigure() sonst glauben machen, es laufe noch ein Reconnect-Loop,
		// und der Kurzschluss dort startet dann nie einen neuen. Der regulaere
		// Weg ist trotzdem, dass das Feld genullt wird - durch stop() oder,
		// wenn der Loop von selbst aufhoert, durch retire(). isAlive() faengt
		// nur ab, was an beiden vorbei stirbt; die Fehlerklasse ist genau die,
		// die den Reconnect schon einmal stillschweigend beerdigt hat.
		public synchronized boolean isDefined() {
			return thread != null && thread.isAlive();
		}

		public synchronized void stop() {
			if (thread != null) {
				Logger.info("stop connector");
				thread.interrupt();
				// Bewusst kein join: der Aufrufer ist ueber forceReconnect()
				// der UI-Thread, und der Thread, auf den zu warten waere,
				// steckt typischerweise in checkAddress() - isReachable() und
				// Socket-Connects reagieren nicht auf interrupt(). Das Warten
				// liefe also verlaesslich in seinen Timeout und der Code machte
				// danach ohnehin weiter, ohne dass der Thread gestorben waere.
				// Ueber generation ist er bereits entwertet, kann nichts mehr
				// publizieren und beendet sich beim naechsten isCurrent().
				// "detached", nicht "stopped": der Thread laeuft u.U. noch
				// Sekunden weiter und loggt dabei. Name mitgeben, sonst ist im
				// Log nicht zu unterscheiden, wer da noch schreibt.
				Logger.info("Reconnector:connector detached ("
						+ thread.getName() + ")");
				thread = null;
			}
		}

		/**
		 * Der laufende Loop fragt, ob er aufhoeren soll, und traegt sich dann
		 * selbst aus - unter demselben Monitor wie isDefined(). Getrennt
		 * entschieden und ausgetragen, gaebe es ein Fenster, in dem der Thread
		 * schon beschlossen hat zu gehen, isAlive() aber noch true sagt: ein
		 * reconfigure() genau dann haelt ihn fuer lebendig, startet keinen
		 * neuen, und danach ist gar keiner mehr da. So entscheidet, wer den
		 * Monitor zuerst hat: der Thread geht und isDefined() sagt danach false,
		 * oder reconfigure() war vorher dran - dann hat contextResumed() die
		 * Activity schon als aktiv gemeldet, und der Thread bleibt.
		 *
		 * Ein schon abgeloester Thread traegt nichts aus, er ist nicht mehr der
		 * gefuehrte.
		 *
		 * @return true, wenn der aufrufende Thread aufhoeren soll
		 */
		public synchronized boolean retire(BooleanSupplier stillWanted) {
			if (stillWanted.getAsBoolean()) {
				return false;
			}
			if (thread == Thread.currentThread()) {
				thread = null;
			}
			return true;
		}

		public synchronized void start(Runnable runner, int epoch) {
			// Epoche im Namen: nach einem stop() koennen kurzzeitig mehrere
			// Threads leben und ins selbe Log schreiben
			thread = new Thread(runner, "ResilentThreadHandler-" + epoch);
			thread.setDaemon(true);
			thread.start();
		}

		private Thread thread;
	}

	private class Reconnector implements Runnable {

		Reconnector(int epoch, boolean quick) {
			this.epoch = epoch;
			this.quick = quick;
		}

		/**
		 * A quick round retries by itself: right after a connection was closed
		 * the receiver refuses the next one, and accepts it 0.2 s later
		 * (AVR-3310). No answer at all is not final either: a few seconds after
		 * the phone was woken the packets may get lost although the Wi-Fi is up
		 * (Pixel 8). That has already cost the whole timeout, so the next attempt
		 * follows at once.
		 */
		private IConnector connect(ConnectionConfiguration config)
				throws Exception {
			if (!quick) {
				return new Connector(config, SEND_DELAY, eventListener);
			}
			for (int attempt = 0;; attempt++) {
				try {
					return Connector.createQuick(config, SEND_DELAY,
							eventListener);
				} catch (IOException x) {
					if (attempt >= QUICK_RETRY_DELAY.length || !isCurrent()) {
						throw x;
					}
					final int delay = x instanceof SocketTimeoutException ? 0
							: QUICK_RETRY_DELAY[attempt];
					Logger.info("Reconnector:quick connect failed, retry in "
							+ delay + "ms: " + x);
					Thread.sleep(delay);
				}
			}
		}

		/** Only the first round is quick, whatever became of it. */
		private void endQuickRound() {
			quick = false;
			if (isCurrent()) {
				connectingQuickly = false;
			}
		}

		// Ein Thread, der z.B. in einem blockierenden Connect/Ping haengt,
		// reagiert nicht auf interrupt(). Damit so ein "Zombie"-Thread nach
		// einem stop()/reconfigure() nicht spaeter doch noch den geteilten
		// "connector" Status ueberschreibt, darf er nur publizieren, solange
		// seine Generation noch aktuell ist.
		private boolean isCurrent() {
			return generation.get() == epoch;
		}

		/**
		 * Der Receiver antwortet, nur seinen Steuerport bekommen wir nicht:
		 * dann ist die eine Sitzung, die er zulaesst, vergeben - von einer
		 * anderen App, einem anderen Geraet oder aus einer, die nie
		 * geschlossen wurde. Das ist ein anderer Fehler als "Receiver reagiert
		 * nicht", und nur er laesst sich durch Stromlosmachen beheben. Weil
		 * der Logmodus ab Werk nur nach logcat schreibt, ist der Dialog im
		 * ConfigurationAssistant die einzige Stelle, an der ein Nutzer das je
		 * erfaehrt.
		 *
		 * reachable deckt den Fall schon ab, wenn es true ist: der Test
		 * dahinter verlangt Port 80. Ist es false, kann es genauso an
		 * den UPnP-Ports gelegen haben - erst dann lohnt die engere Nachfrage.
		 * Sie kostet rund eine Sekunde und laeuft nur in einem Durchlauf, der
		 * ohnehin schon gescheitert ist.
		 */
		private boolean checkControlPortBusy(boolean reachable) {
			if (!connectionConfig.isProbing()) {
				// Bei erweiterter Konfiguration ist reachable kein Befund:
				// checkAddress() liefert dort unbesehen true, ohne das Geraet
				// anzusprechen. Wir wissen also nicht, ob es antwortet - und
				// duerfen dem Nutzer nicht sagen, es tue das.
				return false;
			}
			if (reachable) {
				return true;
			}
			try {
				return connectionConfig.checkAddress(true);
			} catch (Exception x) {
				// Der Aufrufer ist gerade dabei, seine eigene Ursache zu
				// werfen - die darf diese hier nicht verdraengen.
				Logger.debug("control port check failed " + x);
				return false;
			}
		}

		public void run() {
			while (!Thread.currentThread().isInterrupted() && isCurrent()) {
				try {
					if (!publishConnector(epoch, IConnector.NULL_CONNECTOR)) {
						// sonst laeuft ein laengst abgeloester Thread noch durch
						// checkAddress() - gut 2sec Ping- und Port-Timeouts
						return;
					}
					if (quick) {
						LocalNetwork.awaitNetwork(QUICK_NETWORK_WAIT);
					}
					if (!LocalNetwork.mayConnect(connectionConfig.getIP())) {
						// Die Adresse liegt in keinem Subnetz, an dem dieses
						// Geraet haengt, und "Mobilfunk nutzen" ist aus: die
						// Runde hat keine Chance, sie zahlte nur den vollen
						// Connect-Timeout. Auch checkAddress() bleibt deshalb
						// aus, das sind nochmal rund zwei Sekunden Ping- und
						// Port-Timeout.
						Logger.info("Reconnector:" + connectionConfig
								+ " is in no local subnet ["
								+ LocalNetwork.getLocalAddresses()
								+ "] and mobile is disabled -> no attempt");
						history.add("no attempt, " + connectionConfig
								+ " is in no local subnet", -1);
						endQuickRound();
						if (isCurrent()) {
							outsideLocalNetwork = true;
							// Reachable=false definiert per Fallthrough auch
							// Connected, und genau daran haengt, ob der
							// ConfigurationAssistant seinen Hinweis zeigt -
							// beim Start ohne WLAN setzt es sonst niemand.
							enableManager.setStatus(StatusFlag.Reachable, false);
						}
						if (!waitBeforeRetry()) {
							return;
						}
						continue;
					}
					Logger.info("Reconnector:build new connection to ["
							+ connectionConfig + "]");
					outsideLocalNetwork = false;
					// not in a quick round, the connect itself will tell
					boolean reachable = !quick
							&& connectionConfig.checkAddress(false);
					Logger.debug("Reconnector:reachable " + connectionConfig
							+ " : " + reachable);
					// reachable nicht direkt in Status setzen, um mehrfache
					// Updates zu vermeiden

					if (!isCurrent()) {
						return;
					}

					// Auf jeden Fall versuchen, u.U. ist der Test auf manchen
					// Modellen nicht eindeutig.
					IConnector newConnector;
					// festhalten: das Feld kann bis zum Ende der Verbindung
					// laengst eine andere Adresse tragen
					final ConnectionConfiguration config = connectionConfig;
					final long started = SystemClock.elapsedRealtime();
					try {
						newConnector = connect(config);
					} catch (Throwable x) {
						final long millis = SystemClock.elapsedRealtime()
								- started;
						// Bei Fehler Reachable setzen, sonst wird Reachable
						// über "Connected" mit gesetzt
						if (isCurrent()) {
							// Erst pruefen, dann setzen, auch wenn das Reachable
							// um bis zu eine Sekunde verzoegert: setStatus macht
							// per Fallthrough "Connected" *definiert*, und genau
							// daran haengt, ob ConnectionProgressMonitor den
							// Dialog aufmacht - der das Flag dann liest.
							// Andersherum stuende dort eine Sekunde lang der Wert
							// des vorigen Durchlaufs.
							final boolean busy = checkControlPortBusy(reachable);
							if (quick) {
								reachable = busy || !connectionConfig.isProbing();
							}
							endQuickRound();
							// Der Befund entscheidet, welchen Dialog der
							// ConfigurationAssistant zeigt - ohne diese Zeile
							// waere das aus dem Log nicht nachzuvollziehen.
							Logger.info("Reconnector:connect failed, reachable:"
									+ reachable + " controlPortBusy:" + busy
									+ (connectionConfig.isProbing() ? ""
											: " (extended config, not probed)"));
							history.add("failed, " + connectionConfig
									+ " reachable:" + reachable
									+ " controlPortBusy:" + busy + " "
									+ ConnectionHistory.describe(x), millis);
							// Nochmal pruefen: checkControlPortBusy blockiert
							// rund eine Sekunde, in der ein neuer Thread laengst
							// verbunden haben und das Flag geloescht haben kann.
							if (isCurrent()) {
								controlPortBusy = busy;
								if (!busy) {
									unansweredAt = SystemClock
											.elapsedRealtime();
								}
								enableManager.setStatus(StatusFlag.Reachable,
										reachable);
							}
						}
						throw x;
					}

					if (!publishConnector(epoch, newConnector)) {
						// wurde waehrend des (nicht unterbrechbaren) Connects
						// bereits gestoppt/neu gestartet -> verwerfen
						Logger.info("Reconnector:superseded while connecting -> discard ["
								+ connectionConfig + "]");
						newConnector.close();
						return;
					}

					history.add("connected to " + connectionConfig,
							SystemClock.elapsedRealtime() - started);
					final long connected = SystemClock.elapsedRealtime();
					reconnectDelayIndex = 0;
					Logger.info("Reconnector:connection to ["
							+ connectionConfig + "] established");
					// ab hier newConnector statt des geteilten Feldes: das kann
					// ein anderer Thread laengst wieder geleert haben, und
					// NULL_CONNECTOR.waitUntilClosed() kehrt sofort zurueck -
					// wir wuerden eine zweite Verbindung aufbauen und diese
					// hier offen stehen lassen.
					if (isCurrent()) {
						// die einzige Stelle, an der ein abgeloester Thread
						// "Connected" *setzen* wuerde: nach dem reset() in
						// clearState() bliebe das Flag stehen, ohne Verbindung
						// und ohne Reconnect-Loop dahinter. Wie die Wache unten
						// verengt auch diese das Fenster nur.
						controlPortBusy = false;
						endQuickRound();
						fireConnected(newConnector, true);
					}
					try {
						newConnector.waitUntilClosed();
					} finally {
						// auch wenn stop() diesen Thread dabei unterbricht
						lostAt = SystemClock.elapsedRealtime();
						lostConfig = config;
						history.add(isCurrent() ? "connection lost"
								: "connection closed by the app",
								SystemClock.elapsedRealtime() - connected);
					}
					Logger.info("Reconnector:connection to ["
							+ connectionConfig + "] closed");

					if (!isCurrent()) {
						return;
					}

					// Reachable-Status direkt aktualisieren, nicht erst 15sec
					// warten (schnelleres Feedback)
					reachable = connectionConfig.checkAddress(true);
					Logger.debug("Reconnector:reachable [" + connectionConfig
							+ "] : " + reachable);
					// Nochmal pruefen: checkAddress blockiert hier rund 1sec
					// (500ms Ping + 500ms Port 80, nicht unterbrechbar). In der
					// Zeit kann laengst ein neuer Thread verbunden haben, und
					// dessen Verbindung wuerden die drei Zeilen hier abraeumen
					// - setStatus(Reachable,false) loescht per Fallthrough
					// Connected, Power und alle Zonen gleich mit. Die Wache
					// verengt das Fenster auf Mikrosekunden, sie schliesst es
					// nicht; dicht ist nur der gefaehrliche Teil, weil
					// publishConnector() unter dem Monitor nochmal prueft und
					// eine lebende Verbindung so nicht mehr ersetzt werden kann.
					if (isCurrent()) {
						if (!reachable) {
							unansweredAt = SystemClock.elapsedRealtime();
						}
						// falls !reachable, wird connected direkt gelöscht
						enableManager.setStatus(StatusFlag.Reachable, reachable);
						fireConnected(newConnector, false);
						publishConnector(epoch, IConnector.NULL_CONNECTOR);
					}

				} catch (InterruptedException x) {
					Logger.info("Reconnector:connector interrupted -> return ["
							+ connectionConfig + "]");
					return;
				} catch (IOException x) {
					Logger.error("Reconnector:IOException [" + connectionConfig
							+ "]", x);
					if (isCurrent()) {
						enableManager.setStatus(StatusFlag.Connected, false);
					}
				} catch (Throwable x) {
					Logger.error("Reconnector:connection failed", x);
				}
				if (!isCurrent()) {
					return;
				}
				if (!waitBeforeRetry()) {
					return;
				}
			}
		}

		/**
		 * Backoff-Pause vor der naechsten Runde. false: unterbrochen oder im
		 * Hintergrund, der Thread ist fertig.
		 *
		 * Im Hintergrund wird nicht weiter versucht: Android sperrt einer App
		 * dort nach wenigen Sekunden das Netz (Pixel 8, Android 17: Firewall-
		 * Regel APP_BACKGROUND 6 s nach onPause, der Socket bricht sofort ab),
		 * und jede weitere Runde liefe bis zum Ablauf der Trennzeit gegen
		 * diese Sperre. Gefragt wird vor und nach der Pause: wer in eine 16-s-
		 * Pause im Vordergrund geht, ist danach oft im Hintergrund. Der Loop
		 * traegt sich dabei selbst aus (ThreadHandler.retire()), so dass das
		 * naechste contextResumed() einen neuen startet - reconfigure() ueber
		 * isDefined(), forceReconnect() ohnehin.
		 */
		private boolean waitBeforeRetry() {
			if (retireInBackground()) {
				return false;
			}
			try {
				if (reconnectDelayIndex < RECONNECT_DELAY.length - 1) {
					reconnectDelayIndex++;
				}
				Logger.info("Reconnector:wait "
						+ RECONNECT_DELAY[reconnectDelayIndex]
						+ " sec. for reconnect");
				Thread.sleep(RECONNECT_DELAY[reconnectDelayIndex] * 1000);
				return !retireInBackground();
			} catch (InterruptedException e) {
				Logger.info("Reconnector:connector interrupted -> return");
				return false;
			}
		}

		private boolean retireInBackground() {
			if (!threadHandler.retire(foreground)) {
				return false;
			}
			Logger.info("Reconnector:in background -> no further attempt");
			return true;
		}

		private int reconnectDelayIndex = 0;
		// only touched by the thread itself
		private boolean quick;
		private final int epoch;

	}

	public ResilentConnector(EnableManager enableManager,
			IEventListener eventListener, ModelConfigurator modelConfigurator) {
		this.enableManager = enableManager;
		this.eventListener = eventListener;
		this.modelConfigurator = modelConfigurator;
	}

	public void reconfigure(Context ctx) {
		final ConnectionConfiguration newConfig = modelConfigurator
				.getConnectionConfig();
		Logger.info("Connector reconfigure ip: [" + connectionConfig + ":"
				+ "]");
		if (!threadHandler.isDefined() || !newConfig.equals(connectionConfig)) {
			clearState();
			connectionConfig = newConfig;

			stopConnector();
			if (newConfig.isDefined()) {
				startConnector();
			}
		}

	}

	/**
	 * Wie {@link #reconfigure(Context)}, aber ohne die "laeuft schon /
	 * Config unveraendert" Kurzschluss-Pruefung. Wird beim Resume einer
	 * Activity benutzt: dort ist "isRunning()" nicht vertrauenswuerdig, da
	 * Android den Socket/Timer waehrend des Hintergrundbetriebs (Doze,
	 * Netzwechsel) einfrieren oder stillschweigend kappen kann, ohne dass
	 * unser Code das mitbekommt.
	 */
	public void forceReconnect() {
		final ConnectionConfiguration newConfig = modelConfigurator
				.getConnectionConfig();
		Logger.info("Connector forceReconnect ip: [" + newConfig + "]");
		clearState();
		connectionConfig = newConfig;
		stopConnector();
		if (newConfig.isDefined()) {
			startConnector();
		}
	}

	/**
	 * For a tap on the home screen widget: connects without probing the address
	 * first and without the pause in Connector. If that fails, the loop goes on
	 * as usual.
	 */
	public void quickConnect() {
		final ConnectionConfiguration newConfig = modelConfigurator
				.getConnectionConfig();
		Logger.info("Connector quickConnect ip: [" + newConfig + "]");
		connectionConfig = newConfig;
		stopConnector();
		if (newConfig.isDefined()) {
			connectingQuickly = true;
			// or a timeout of the caller would report the one of an earlier round
			controlPortBusy = false;
			startConnector(true);
		}
	}

	/** Whether the round started by {@link #quickConnect()} is still running. */
	public boolean isConnectingQuickly() {
		return connectingQuickly;
	}

	/** Whether this is the address of the current connection. */
	public boolean isUsing(ConnectionConfiguration config) {
		return config.equals(connectionConfig);
	}

	private void startConnector() {
		startConnector(false);
	}

	private void startConnector(boolean quick) {
		Logger.info("Reconnector:start new connector " + connectionConfig);
		if (connectionConfig.isDefined()) {
			final int epoch = generation.incrementAndGet();
			threadHandler.start(new Reconnector(epoch, quick), epoch);
		} else {
			Logger.info("startConnector ignored: " + connectionConfig);
		}
	}

	private void stopConnector() {
		// invalidiert einen evtl. noch laufenden "Zombie"-Thread (z.B. in
		// einem nicht unterbrechbaren Connect/Ping haengend), so dass dieser
		// keine Werte mehr publizieren darf. threadHandler.stop() wartet nicht
		// auf ihn: die Entwertung muss allein tragen, deshalb konsultiert
		// Reconnector.run() sie vor jedem Schreibzugriff auf geteilten Zustand
		// und publishConnector() macht Pruefung und Zuweisung atomar.
		generation.incrementAndGet();
		connectingQuickly = false;
		try {
			threadHandler.stop();
		} finally {
			closeCurrentConnection();
		}
	}

	public void triggerReconnect() {
		stopConnector();
		startConnector();
	}

	public boolean isConnnected() {
		return connector.isConnected();
	}

	public void query(Zone zone, IAVRState s) {
		connector.query(zone, s);
	}

	public void send(String command) {
		connector.send(command);
	}

	public void setConnectorListener(IConnectorListener l) {
		connector.setConnectorListener(l);
	}

	public boolean isQueueEmpty() {
		return connector.isQueueEmpty();
	}

	public void sendCommand(Zone zone, IAVRState s, String cmd) {
		connector.sendCommand(zone, s, cmd);
	}

	public void addListener(IConnectionListener l) {
		listener.add(l);
		initListener(l);
	}

	private void initListener(IConnectionListener l) {
		if (isConnnected()) {
			l.openedConnection(connector);
		} else {
			l.closedConnection(connector);
		}
	}

	public void addListenerFirst(IConnectionListener l) {
		listener.add(0, l);
		initListener(l);
	}

	public void removeListener(IConnectionListener l) {
		listener.remove(l);
	}

	private void fireConnected(IConnector con, boolean connected) {
		enableManager.setStatus(StatusFlag.Connected, connected);
		for (IConnectionListener cl : listener) {
			if (connected) {
				cl.openedConnection(con);
			} else {
				cl.closedConnection(con);
			}
		}
	}

	/**
	 * Setzt das geteilte Feld nur, solange die Generation des Aufrufers noch
	 * aktuell ist - und zwar atomar gegen {@link #closeAndClearConnector()}.
	 * Ein blosses "if (isCurrent()) connector = ..." reicht nicht: faellt das
	 * Entwerten genau zwischen Pruefung und Zuweisung, haengt ein abgeloester
	 * Thread noch eine <em>lebende</em> Verbindung ins Feld, nachdem der
	 * Aufraeumer schon durch ist. Die schliesst dann niemand mehr, und
	 * isRunning() haelt sie fuer die aktuelle.
	 *
	 * @return false, wenn der Aufrufer abgeloest wurde und selbst aufraeumen muss
	 */
	private synchronized boolean publishConnector(int epoch, IConnector c) {
		if (generation.get() != epoch) {
			return false;
		}
		connector = c;
		return true;
	}

	private void closeCurrentConnection() {
		clearState();
		closeAndClearConnector();
	}

	// Der Monitor deckt nur den Zugriff auf das Feld ab, nicht clearState():
	// gebraucht wird er allein gegen publishConnector(), und je kleiner der
	// Abschnitt, desto weniger laesst sich damit anstellen.
	private synchronized void closeAndClearConnector() {
		try {
			connector.close();
		} finally {
			connector = IConnector.NULL_CONNECTOR;
		}
	}

	public void stop() {
		clearState();
		fireConnected(connector, false);
		stopConnector();
	}

	public void reconnect() {
		closeCurrentConnection();
	}

	/**
	 * Ob der letzte Verbindungsversuch an einem belegten Steuerport
	 * gescheitert ist - siehe Reconnector.checkControlPortBusy().
	 */
	public boolean isControlPortBusy() {
		return controlPortBusy;
	}

	/**
	 * Whether the last round was not even tried because the receiver is in none
	 * of the networks this device is attached to.
	 */
	public boolean isOutsideLocalNetwork() {
		return outsideLocalNetwork;
	}

	/**
	 * Ob der Receiver nur gerade weg ist, etwa stromlos oder beim Hochfahren:
	 * mit dieser Adresse stand bis eben eine Verbindung, und seitdem war er
	 * stumm. Dann stimmt die Adresse, und ein Hinweis auf eine falsche schickte
	 * den Nutzer in einen Suchlauf, waehrend der Loop sich von selbst wieder
	 * verbindet.
	 *
	 * Beides laeuft ab. RETURN_WAIT, weil der Receiver nach einem Stromausfall
	 * per DHCP auch eine andere Adresse bekommen kann, und dann ist der Suchlauf
	 * richtig. BOOT_WAIT, weil beim Hochfahren Port 80 vor Port 23 antworten
	 * kann, was wie ein belegter Steuerport aussieht. Hat er dagegen die ganze
	 * Zeit geantwortet, ist der Steuerport wirklich belegt, und der Hinweis
	 * darauf kommt sofort. Steht der Port mit in der Adresse, fragt die App
	 * nicht nach und haelt jeden Fehlschlag fuer stumm.
	 */
	public boolean isExpectedBack() {
		final long now = SystemClock.elapsedRealtime();
		return connectionConfig.equals(lostConfig)
				&& now - lostAt < RETURN_WAIT && unansweredAt != 0
				&& now - unansweredAt < BOOT_WAIT;
	}

	/** Die letzten Verbindungsversuche, für den Bericht. */
	public ConnectionHistory getHistory() {
		return history;
	}

	/**
	 * Ob die App gerade Netz haben darf, siehe Reconnector.waitBeforeRetry().
	 * Muss true sein, bevor ein contextResumed() reconfigure() ruft - darauf
	 * stuetzt sich ThreadHandler.retire().
	 */
	public void setForeground(BooleanSupplier foreground) {
		this.foreground = foreground;
	}

	public boolean isRunning() {
		return connector != IConnector.NULL_CONNECTOR && isConnnected();
	}

	private void clearState() {
		// sonst ueberlebt der Befund einen IP-Wechsel oder ein stop(), und der
		// naechste Dialog raet zum Netzstecker fuer eine Adresse, mit der wir
		// nie gesprochen haben. Im Fehlerpfad von Reconnector.run() wird
		// clearState() nicht aufgerufen - das frisch gesetzte Flag ueberlebt
		// den Durchlauf, in dem es entsteht.
		controlPortBusy = false;
		outsideLocalNetwork = false;
		enableManager.reset();
	}

	private final ConnectionHistory history = new ConnectionHistory();
	private final IEventListener eventListener;
	private final EnableManager enableManager;
	private final ModelConfigurator modelConfigurator;
	private final List<IConnectionListener> listener = new CopyOnWriteArrayList<IConnectionListener>();;
	// volatile fuer die vielen ungesicherten Leser (send, query, isRunning,
	// ...), der Monitor nur fuer die beiden Schreiber publishConnector() und
	// closeAndClearConnector() - die muessen gegeneinander atomar sein,
	// Sichtbarkeit allein reicht dort nicht.
	private volatile IConnector connector = IConnector.NULL_CONNECTOR;
	// volatile: geschrieben auf dem UI-Thread (reconfigure/forceReconnect),
	// gelesen von jedem laufenden Reconnect-Thread. Ohne das kann ein Thread
	// nach einem IP-Wechsel weiter die alte Adresse anwählen, bis er von selbst
	// endet.
	private volatile ConnectionConfiguration connectionConfig = ConnectionConfiguration.UNDEFINED;
	// volatile: geschrieben vom Reconnect-Thread, gelesen auf dem UI-Thread
	// (ConfigurationAssistant.checkReset)
	private volatile boolean controlPortBusy;
	// volatile like controlPortBusy, written and read by the same threads
	private volatile boolean outsideLocalNetwork;
	private volatile boolean connectingQuickly;
	// siehe isExpectedBack(), geschrieben vom Reconnect-Thread. lostConfig als
	// letztes, damit lostAt dazu passt
	private volatile long lostAt;
	private volatile ConnectionConfiguration lostConfig;
	private volatile long unansweredAt;
	private final ThreadHandler threadHandler = new ThreadHandler();
	// volatile: einmal auf dem UI-Thread gesetzt, gelesen vom Reconnect-Thread.
	// Ohne Setzen gilt "immer im Vordergrund", wie bisher.
	private volatile BooleanSupplier foreground = () -> true;
	private final AtomicInteger generation = new AtomicInteger();
	private static int[] RECONNECT_DELAY = { 1, 2, 4, 8, 16 };
	// totale Wartezeit für einen Connect-Test
	public final static int RECONNECT_WAIT_TIME;
	static {
		int sum = 0;
		for (int i = 0; i < RECONNECT_DELAY.length; i++) {
			sum += RECONNECT_DELAY[i];
		}
		RECONNECT_WAIT_TIME = (sum + 2) * 1000;
	}
	private static final int SEND_DELAY = 100;
	private static final int[] QUICK_RETRY_DELAY = { 250, 1000 };
	// after a cold start the Wi-Fi is reported a moment later
	private static final int QUICK_NETWORK_WAIT = 500;
	static final int RETURN_WAIT = 180 * 1000;
	static final int BOOT_WAIT = 60 * 1000;

}
