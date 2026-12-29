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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import de.pskiwi.avrremote.EnableManager;
import de.pskiwi.avrremote.ReceiverStatus;
import de.pskiwi.avrremote.EnableManager.IStatusListener;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.core.ZoneState.MuteState;
import de.pskiwi.avrremote.core.ZoneState.PowerState;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.core.ZoneState.ZoneMode;
import de.pskiwi.avrremote.core.display.DisplayManager;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.models.IAVRModel;
import de.pskiwi.avrremote.models.ModelConfigurator;

public final class AVRState implements IEventListener {

	public AVRState(final ISender sender, EnableManager enableManager,
			IGUIExecutor guiExecutor, DisplayManager displayManager,
			ModelConfigurator modelConfigurator) {

		this.sender = sender;
		this.modelConfigurator = modelConfigurator;
		configuredModel = modelConfigurator.getModel().getClass();
		ZoneState mainZone = new ZoneState(sender, Zone.Main, enableManager,
				guiExecutor, displayManager, modelConfigurator);
		zoneState.put(Zone.Main, mainZone);
		zoneState.put(Zone.Z2, new ZoneState(sender, Zone.Z2, enableManager,
				guiExecutor, displayManager, modelConfigurator));
		zoneState.put(Zone.Z3, new ZoneState(sender, Zone.Z3, enableManager,
				guiExecutor, displayManager, modelConfigurator));
		zoneState.put(Zone.Z4, new ZoneState(sender, Zone.Z4, enableManager,
				guiExecutor, displayManager, modelConfigurator));
		activeZoneCount = zoneState.size();

		enableManager.setClassListener(new IStatusListener() {
			public void statusChanged(ReceiverStatus currentStatus) {
				Logger.info("AVRState:zone state update ..." + currentStatus
						+ " stateFilter:" + stateFilter);

				// Nicht verbunden, alles zurücksetzen ...
				if (!currentStatus.is(StatusFlag.Connected)) {
					Logger.info("AVRState:zone state reset");
					// The displays would ask again a second later, right
					// between the taps. endReduced() covers the rest.
					final IStateFilter filter = reducedZones != null ? REDUCED_FILTER
							: stateFilter;
					for (ZoneState zs : allActive()) {
						zs.resetState(filter);
					}
					lastConnected = false;
					lastPower = false;
					powerReported = false;
					return;
				}

				// Nur falls Verbindung oder Power sich geändert hat, alles neu
				// anfragen.
				final boolean newConnection = !lastConnected;
				final boolean power = currentStatus.is(StatusFlag.Power);
				final boolean powerChanged = lastPower != power;
				// The first answer after connecting changes nothing on the
				// receiver. The widget is waiting for the others and should not
				// have to wait for a second round of questions.
				final boolean firstReport = !powerReported;
				powerReported = currentStatus.defined(StatusFlag.Power);
				lastConnected = true;
				lastPower = power;
				if (newConnection || powerChanged && !(reducedZones != null && firstReport)) {

					Logger.info("AVRState:zone state update");

					final List<Zone> zones = reducedZones;
					if (zones != null) {
						for (Zone z : zones) {
							zoneState.get(z).initState(REDUCED_FILTER);
						}
					} else {
						for (ZoneState zs : allActive()) {
							zs.initState(stateFilter);
						}
					}
					startCheckThread();
				}
			}
		});
	}

	private void startCheckThread() {
		if (checkThread != null && checkThread.isAlive()) {
			checkThread.interrupt();
		}

		checkThread = new Thread("StateCheckThread") {
			public void run() {
				// nochmal checken ob alle Antworten da sind...
				if (!waitForReplies()) {
					return;
				}
				// und ein drittes und letztes Mal ..
				waitForReplies();

			};
		};
		checkThread.start();
	}

	private boolean waitForReplies() {
		// max. 5sec warten
		int count = 0;
		while (!sender.isQueueEmpty() && count < 20
				&& !Thread.currentThread().isInterrupted()) {
			try {
				Thread.sleep(250);
			} catch (InterruptedException e) {
				Logger.info("interrupted state checkthread");
				return false;
			}
			count++;
			Logger.info("wait for empty queue " + count + " empty:"
					+ sender.isQueueEmpty());
		}
		if (Thread.currentThread().isInterrupted()) {
			return false;
		}
		// Auf letzte Antworten warten
		try {
			Thread.sleep(250);
		} catch (InterruptedException e) {
			Logger.info("interrupted state checkthread");
			return false;
		}
		// Alle checken,ob Antwort da
		final List<Zone> zones = reducedZones;
		if (zones != null) {
			for (Zone z : zones) {
				zoneState.get(z).checkDefined(REDUCED_FILTER);
			}
		} else {
			for (ZoneState zs : allActive()) {
				zs.checkDefined(stateFilter);
			}
		}
		return true;
	}

	/**
	 * Only what the home screen widgets show is asked for from now on, or their
	 * command would wait behind some thirty questions. Main thread.
	 *
	 * @param zones
	 *            the zones they show, in the order they are asked for
	 */
	public void setReduced(List<Zone> zones) {
		Logger.info("AVRState:reduced to " + zones);
		reducedZones = new ArrayList<Zone>(zones);
	}

	/**
	 * Back to normal. On a live connection the rest is asked for right away: that
	 * is the app taking over the connection of the widget. Main thread.
	 */
	public void endReduced() {
		final List<Zone> zones = reducedZones;
		if (zones == null) {
			return;
		}
		Logger.info("AVRState:no longer reduced");
		reducedZones = null;
		if (!lastConnected) {
			// left out while reduced, see statusChanged()
			for (ZoneState zs : allActive()) {
				zs.resetState(stateFilter);
			}
			return;
		}
		for (ZoneState zs : allActive()) {
			zs.initState(zones.contains(zs.getZone()) ? (IStateFilter) c -> !REDUCED_FILTER
					.accept(c) && stateFilter.accept(c) : stateFilter);
		}
		startCheckThread();
	}

	/** Liefert alle aktiven Zonen */
	private Iterable<ZoneState> allActive() {
		final List<ZoneState> ret = new ArrayList<ZoneState>(activeZoneCount);
		for (ZoneState z : zoneState.values()) {
			ret.add(z);
			if (ret.size() >= activeZoneCount) {
				return ret;
			}
		}
		return ret;
	}

	/** Setzt die Anzahl aktiver Zonen */
	public void setActiveZoneCount(int count) {
		activeZoneCount = count;
	}

	/**
	 * Nach jedem {@link ModelConfigurator#update()} zu rufen, sonst senden die
	 * States weiter die Kommandos des vorigen Modells. update() baut immer eine
	 * neue Instanz, auch ohne Wechsel; verglichen wird deshalb die Klasse, damit
	 * ein bloßes Verlassen der Einstellungen keine Werte verwirft.
	 */
	public void modelUpdated() {
		final IAVRModel model = modelConfigurator.getModel();
		if (model.getClass() == configuredModel) {
			return;
		}
		Logger.info("AVRState:model changed " + configuredModel.getSimpleName()
				+ " -> " + model.getClass().getSimpleName());
		configuredModel = model.getClass();
		// alle, nicht nur die aktiven: ihre Zahl kann mit dem Modell steigen
		for (ZoneState zs : zoneState.values()) {
			zs.modelChanged(model);
		}
	}

	/** Was in keinem State ankam, mit Anzahl. Für den Bericht. */
	public String describeUnknownMessages() {
		final StringBuilder ret = new StringBuilder();
		for (ZoneState zs : allActive()) {
			if (!zs.getUnknownMessages().isEmpty()) {
				ret.append("[").append(zs.getZone()).append("] ")
						.append(zs.getUnknownMessages()).append(" ");
			}
		}
		return ret.length() == 0 ? "none" : ret.toString().trim();
	}

	public void received(InData inData) {

		final Zone zone;
		if (inData.charAt(0) == 'Z' && inData.length() > 1
				&& Character.isDigit(inData.charAt(1))) {
			{
				zone = getZone(inData);

				inData.setOffset(2);
				String cmd = null;
				String event = inData.toString();
				if (inData.isNumber()) {
					cmd = "MV" + event;
				} else if ("ON".equals(event) || "OFF".equals(event)) {
					cmd = "ZM" + event;
				} else if (event.startsWith("QUICK")) {
					cmd = "ZM" + event;
				} else {
					// "Z3SOURCE": die Zone folgt dem Eingang der Hauptzone
					if ("SOURCE".equals(event)
							|| modelConfigurator.isInput(event)) {
						cmd = "SI" + event;
					} else {
						cmd = event;
					}
				}
				if (cmd != null) {
					inData = new InData(cmd);
				}
			}
		} else {
			zone = Zone.Main;
		}
		final ZoneState zs = zoneState.get(zone);
		if (zs == null) {
			throw new RuntimeException("zone not found " + zone);
		}
		zs.update(inData);
	}

	private Zone getZone(InData s) {
		char zoneChar = s.charAt(1);
		switch (zoneChar) {
		case '2':
			return Zone.Z2;
		case '3':
			return Zone.Z3;
		case '4':
			return Zone.Z4;
		}
		throw new IllegalArgumentException(s.toString());
	}

	public <T extends IAVRState> T getState(Zone z, Class<T> cl) {
		final ZoneState zz = zoneState.get(z);
		if (zz == null) {
			throw new IllegalArgumentException("" + z);
		}
		return zz.getState(cl);

	}

	public ZoneState getZone(Zone z) {
		return zoneState.get(z);
	}

	public void clearStateAndListener() {
		// alle: eine gerade abgewaehlte Zone hielte sonst ihre alte Ansicht
		for (ZoneState zs : zoneState.values()) {
			zs.clearStateAndListener();
		}
	}

	public void updateAll() {
		for (ZoneState zs : allActive()) {
			zs.notifyListener();
		}
	}

	public ModelConfigurator getModelConfigurator() {
		return modelConfigurator;
	}

	public void setStateFilter(IStateFilter stateFilter) {
		this.stateFilter = stateFilter;
	}

	private static final IStateFilter REDUCED_FILTER = new StateFilter(
			PowerState.class, ZoneMode.class, Volume.class, MuteState.class);
	private IStateFilter stateFilter = IStateFilter.DEFAULT_FILTER;
	// null: everything. Set on the main thread, also read by the
	// StateCheckThread, never changed in place
	private volatile List<Zone> reducedZones;
	// the last status, main thread only
	private boolean lastConnected;
	private boolean lastPower;
	private boolean powerReported;
	private Thread checkThread;
	private final ISender sender;
	// LinkedHashMap, damit die Zonen nach Priorität(MAIN=höchste) upgedated
	// werden.
	private int activeZoneCount;
	private Class<? extends IAVRModel> configuredModel;
	private final ModelConfigurator modelConfigurator;
	private final Map<Zone, ZoneState> zoneState = new LinkedHashMap<Zone, ZoneState>();

}
