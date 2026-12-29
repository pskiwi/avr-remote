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

import java.lang.Thread.UncaughtExceptionHandler;
import java.net.CookieHandler;
import java.net.CookieManager;
import java.util.concurrent.atomic.AtomicBoolean;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.Application;
import android.app.ProgressDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.content.DialogInterface.OnCancelListener;
import android.content.DialogInterface.OnDismissListener;
import android.os.Handler;
import android.util.Log;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.core.AVRState;
import de.pskiwi.avrremote.core.IGUIExecutor;
import de.pskiwi.avrremote.core.MacroManager;
import de.pskiwi.avrremote.core.RenameService;
import de.pskiwi.avrremote.core.ResilentConnector;
import de.pskiwi.avrremote.core.SenderBridge;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState.MuteState;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.core.display.DisplayManager;
import de.pskiwi.avrremote.http.AVRHTTPClient;
import de.pskiwi.avrremote.log.ADBLogger;
import de.pskiwi.avrremote.log.FeedbackReporter;
import de.pskiwi.avrremote.log.ILogger;
import de.pskiwi.avrremote.log.LogMode;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.SDLogger;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.scan.LocalNetwork;
import de.pskiwi.avrremote.widget.WidgetController;

/** Global State */
public final class AVRApplication extends Application {

	private final LocalNetwork.IWiFiListener wifiListener = new LocalNetwork.IWiFiListener() {

		public void wifiChanged(boolean newConnected) {
			enableManager.setStatus(StatusFlag.WLAN, newConnected);
			Logger.info("AVRApplication.Wifi connected:" + newConnected + " "
					+ activeHandler + " " + enableManager);

			// Den Stand immer nachfuehren, den Reconnect nur ausloesen, wenn
			// aktiv. Frueher lief beides nur im aktiven Zustand: fiel das WLAN
			// im Hintergrund weg, blieb connected auf true, und kam es danach
			// im Vordergrund zurueck, sah das hier wie "keine Aenderung" aus -
			// der Reconnect wartete dann den Backoff ab, bis zu 16 s. Im
			// Hintergrund reicht onResume - aber nur, wenn ActiveHandler dem
			// alten Socket dort nicht glaubt, und das taete er bei schneller
			// Rueckkehr. Also vormerken, wie in wifiSwitched() - in beide
			// Richtungen: auch nach einem Verlust haengt der Socket an einem
			// Netz, das es nicht mehr gibt, und zeigte bis zum Watchdog
			// "verbunden".
			if (newConnected != connected) {
				connected = newConnected;
				Logger.info("Wifi-Connection State changed:" + newConnected);
				if (!activeHandler.isActive()) {
					activeHandler.distrustConnection();
				} else if (connected) {
					connector.triggerReconnect();
				}
			}
		}

		// Ohne das wartete die Verbindung ueber das verlorene WLAN, bis ihr
		// eigener Socket scheitert, und danach den Backoff - wifiChanged()
		// sieht keinen Wechsel und loest nichts aus.
		// Im Hintergrund reicht onResume nicht: kehrt der Anwender innerhalb
		// des Quick-Return-Fensters zurueck, glaubt ActiveHandler dem alten
		// Socket - also dort vormerken, dass er neu aufbauen muss.
		public void wifiSwitched() {
			Logger.info("Wifi switched, active:" + activeHandler.isActive());
			if (activeHandler.isActive()) {
				connector.triggerReconnect();
			} else {
				activeHandler.distrustConnection();
				if (activeHandler.isInUse()) {
					connector.quickConnect();
				}
			}
		}

		private boolean connected;
	};

	@Override
	public void onCreate() {
		super.onCreate();

		Logger.setDelegate(ADBLogger.INSTANCE);
		KeyStyle.install(this);

		// Der frühere DefaultHttpClient brachte einen Cookie-Store mit, so dass
		// aufeinander folgende Requests eine Sitzung teilten. HttpURLConnection
		// tut das nur mit einem gesetzten CookieHandler. Series08Reader ist
		// darauf angewiesen: dort holt ein r_option1.asp erst den Zustand, den
		// das folgende d_option1.asp ausliest.
		CookieHandler.setDefault(new CookieManager());

		final Handler handler = new Handler();
		final UncaughtExceptionHandler defaultUncaughtExceptionHandler = Thread
				.getDefaultUncaughtExceptionHandler();
		Thread.setDefaultUncaughtExceptionHandler(new UncaughtExceptionHandler() {

			public void uncaughtException(final Thread thread,
					final Throwable ex) {
				Logger.error(
						"caught unexpected exception in Thread "
								+ thread.getId() + "/" + thread.getName(), ex);
				new FeedbackReporter(AVRApplication.this, thread, ex)
						.saveCrash();
				if (defaultUncaughtExceptionHandler != null) {
					defaultUncaughtExceptionHandler.uncaughtException(thread,
							ex);
				}
			}
		});

		// Vor der ersten Zeile mit einer Adresse: so heißt der Receiver von
		// Anfang an so und nicht erst host-n
		for (int i = 0; i < AVRSettings.MAX_RECEIVERS; i++) {
			AVRSettings.getAVRIP(this, i);
		}

		localNetwork = new LocalNetwork(this);
		Logger.info("init handler ...");

		updateDebugMode();

		Logger.info(AVRSettings.getAll(this));

		avrTheme = new AVRTheme(this);

		renameService = new RenameService(this);

		modelConfigurator = new ModelConfigurator(this, renameService);

		macroManager = new MacroManager(this);
		macroGUI = new MacroGUI(macroManager);

		final SenderBridge senderBridge = new SenderBridge();
		Logger.info("init state ...");
		displayManager = new DisplayManager();
		avrState = new AVRState(senderBridge, enableManager,
				new IGUIExecutor() {
					public void execute(Runnable r) {
						handler.post(r);
					}
				}, displayManager, modelConfigurator);
		avrState.setActiveZoneCount(getModelConfigurator().getZoneCount());

		connector = new ResilentConnector(enableManager, avrState,
				modelConfigurator);
		senderBridge.setDelegate(connector);
		displayManager.setAvrState(avrState);

		activeHandler = new ActiveHandler(connector);
		// Aktive Activity oder sichtbarer Prozess: isActive() allein ist auch
		// hinter einem Systemdialog, einem Chooser oder im nicht fokussierten
		// Split-Screen-Fenster false, und dort hat die App ihr Netz noch - die
		// Sperre haengt am Prozesszustand, nicht an onPause. isActive() muss
		// trotzdem mit hinein: contextResumed() setzt es vor reconfigure(), und
		// darauf baut ThreadHandler.retire().
		connector.setForeground(() -> activeHandler.isInUse()
				|| isProcessVisible());

		localNetwork.register(handler, wifiListener);

		statusbarManager = new StatusbarManager(this);

		widgetController = new WidgetController(this);

		// nach Init
		renameService.checkDefaults(this);

		Logger.info("init gui ...");
	}

	private void updateDebugMode() {
		LogMode oldMode = debugMode;
		debugMode = AVRSettings.getDebugMode(this);
		if (oldMode != debugMode) {
			Log.i(ADBLogger.TAG, "set logger from " + oldMode + " to "
					+ debugMode);
			switch (debugMode) {
			case ADB:
				enableManager.setStatus(StatusFlag.Logging, false);
				Logger.setDelegate(ADBLogger.INSTANCE);
				break;
			case LogFile:
				enableManager.setStatus(StatusFlag.Logging, true);
				Logger.setDelegate(new SDLogger(this));
				break;
			default:
				enableManager.setStatus(StatusFlag.Logging, false);
				Logger.setDelegate(ILogger.NULL_LOGGER);
			}
		}
	}

	public AVRState getAvrState() {
		return avrState;
	}

	public ResilentConnector getConnector() {
		return connector;
	}

	public LocalNetwork getLocalNetwork() {
		return localNetwork;
	}

	public void reconfigure() {
		Logger.info("reconfigure ...");
		modelConfigurator.update();
		// vor dem Connector: der fragt über die States neu ab
		avrState.modelUpdated();
		avrState.setActiveZoneCount(modelConfigurator.getZoneCount());
		connector.reconfigure(this);
		enableManager.reinitListener();
		
		renameService.checkDefaults(this);
		statusbarManager.update();

		avrState.updateAll();
		
		updateDebugMode();
		widgetController.refresh();
		if (reconfigureListener != null) {
			reconfigureListener.run();
		}
		Logger.info("reconfigure ...");
	}

	/**
	 * Wird nach jedem {@link #reconfigure()} gerufen. Die Einstellungen rufen
	 * es erst in onStop, also nach dem onResume des Bildschirms darunter - der
	 * saehe dort noch den alten Stand.
	 */
	void setReconfigureListener(Runnable listener) {
		reconfigureListener = listener;
	}

	/** Nur den eigenen: eine neue Activity kann sich schon angemeldet haben. */
	void clearReconfigureListener(Runnable listener) {
		if (reconfigureListener == listener) {
			reconfigureListener = null;
		}
	}

	public void activityResumed(Context context) {
		// before contextResumed(), it may take over the widget's connection
		avrState.setReduced(false);
		activeHandler.contextResumed(context);
		widgetController.refresh();
	}

	/**
	 * Sichtbar oder im Vordergrund, so wie das System den Prozess einstuft -
	 * danach richtet sich, ob es ihm das Netz sperrt. Vom Reconnect-Thread
	 * gerufen; getMyMemoryState() ist statisch und braucht keinen Context.
	 */
	private static boolean isProcessVisible() {
		final ActivityManager.RunningAppProcessInfo info = new ActivityManager.RunningAppProcessInfo();
		ActivityManager.getMyMemoryState(info);
		return info.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE;
	}

	public ActiveHandler getActiveHandler() {
		return activeHandler;
	}

	public void activityPaused(Context context) {
		activeHandler.contextPaused(context);
		// settings, key style and macro names may have changed as well
		widgetController.refresh();
	}

	public EnableManager getEnableManager() {
		return enableManager;
	}

	public void toggleMute() {
		final int zoneCount = modelConfigurator.getZoneCount();
		for (Zone z : Zone.values()) {
			final int zoneNumber = z.getZoneNumber();
			if (zoneNumber < zoneCount) {
				MuteState state = avrState.getState(z, MuteState.class);
				Logger.info("toggle mute :" + state);
				state.switchState();
			}
		}
	}

	public void adjustVolume(boolean plus) {
		final int zoneCount = modelConfigurator.getZoneCount();
		for (Zone z : Zone.values()) {
			final int zoneNumber = z.getZoneNumber();
			if (zoneNumber < zoneCount) {
				Volume state = avrState.getState(z, Volume.class);
				Logger.info("toggle mute :" + state);
				if (plus) {
					state.up();
				} else {
					state.down();
				}
			}
		}
	}

	public void resetAVR(final Activity activity, final Runnable runnable) {
		final ProgressDialog progress = ProgressDialog.show(activity,
				getString(R.string.PleaseWait),
				getString(R.string.ResettingReceiver), true, true);

		final AtomicBoolean canceled = new AtomicBoolean();
		progress.setOnCancelListener(new OnCancelListener() {
			public void onCancel(DialogInterface dialog) {
				canceled.set(true);
				// Auch der Abbruch muss den Aufrufer erreichen: der Assistent
				// haelt darin fest, dass wieder kein Dialog sichtbar ist - wie
				// beim Fehlerdialog in AVRScanner.scanIP
				runnable.run();
			}
		});
		progress.setOnDismissListener(new OnDismissListener() {
			public void onDismiss(DialogInterface dialog) {
				canceled.set(true);
			}
		});
		final Handler handler = new Handler();
		Logger.setLocation("resetAVR-1");
		final Runnable runReconfigure = new Runnable() {
			public void run() {
				Logger.setLocation("resetAVR-2");
				if (!canceled.get()) {
					Logger.setLocation("resetAVR-3");
					// Wie in AVRScanner: nicht "angezeigt", sondern "Fenster
					// noch da". Im Hintergrund fertig geworden blieb sonst der
					// Fortschritt stehen.
					if (!activity.isDestroyed()) {
						Logger.setLocation("resetAVR-4");
						progress.dismiss();
					}
					// Im Hintergrund nicht neu verbinden: der Reset dauert mit
					// HTTP-Timeouts bis gut 20 s, laenger als die Default-
					// Trennzeit, und hat StopConnectorTask den Loop schon
					// beendet, startete reconfigure() ihn neu, ohne dass ihn
					// noch jemand stoppt - die einzige Telnet-Sitzung des
					// Receivers bliebe belegt. Den Neuaufbau macht dann onResume.
					if (activeHandler.isActive()) {
						reconfigure();
					} else {
						activeHandler.distrustConnection();
					}
					runnable.run();
				}
			}
		};
		new AVRHTTPClient(modelConfigurator).doBackgroundReset(new Runnable() {
			public void run() {
				handler.post(runReconfigure);
			}
		});
	}

	public ModelConfigurator getModelConfigurator() {
		return modelConfigurator;
	}

	public RenameService getRenameService() {
		return renameService;
	}

	public DisplayManager getDisplayManager() {
		return displayManager;
	}

	public StatusbarManager getStatusbarManager() {
		return statusbarManager;
	}

	public AVRTheme getAvrTheme() {
		return avrTheme;
	}

	public WidgetController getWidgetController() {
		return widgetController;
	}

	public MacroManager getMacroManager() {
		return macroManager;
	}

	public MacroGUI getMacroGUI() {
		return macroGUI;
	}

	private WidgetController widgetController;
	private MacroManager macroManager;
	private MacroGUI macroGUI;
	private AVRTheme avrTheme;
	private StatusbarManager statusbarManager;
	private DisplayManager displayManager;
	private RenameService renameService;
	private LogMode debugMode;
	private EnableManager enableManager = new EnableManager();
	private ActiveHandler activeHandler;
	private AVRState avrState;
	private LocalNetwork localNetwork;
	private ResilentConnector connector;
	private Runnable reconfigureListener;
	private ModelConfigurator modelConfigurator;

}
