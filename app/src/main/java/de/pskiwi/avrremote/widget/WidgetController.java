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
package de.pskiwi.avrremote.widget;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import android.os.Handler;
import android.os.Looper;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.EnableManager.IStatusListener;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.ReceiverStatus;
import de.pskiwi.avrremote.VolumeDisplay;
import de.pskiwi.avrremote.core.Macro;
import de.pskiwi.avrremote.core.RenameService.RenameCategory;
import de.pskiwi.avrremote.core.RenameService.RenameResult;
import de.pskiwi.avrremote.core.Selection;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.ZoneState.AbstractSwitch;
import de.pskiwi.avrremote.core.ZoneState.InputSelect;
import de.pskiwi.avrremote.core.ZoneState.MuteState;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.http.MediaRenderer;
import de.pskiwi.avrremote.log.Logger;

/**
 * Keeps the home screen widgets up to date, from the same connection and state
 * the app uses. Main thread only.
 */
public final class WidgetController {

	/** What is known about one zone. */
	private final class ZoneView {
		ZoneView(Zone zone) {
			this.zone = zone;
			values = new WidgetValues(app, zone);
		}

		void update(boolean connected) {
			if (values.setReceiver(app.getModelConfigurator()
					.getConnectionConfig()
					+ "/"
					+ app.getModelConfigurator().getModel().getName())) {
				// what was live was the other one
				live = false;
			}
			final AbstractSwitch power = WidgetSession.getPower(app, zone);
			if (connected) {
				readValues(power);
				// a requery after switching on forgets the state for a moment
				reported |= power.isDefined();
			} else {
				reported = false;
			}
			// After leaving the app the connection stays open for a while, but if
			// the process is killed then, nobody could take back a "connected".
			final boolean wasLive = live;
			live = connected && reported && app.getActiveHandler().isInUse();
			if (wasLive && !live && !inputRead) {
				// from an earlier connection, it must not get the new time
				values.setInput("");
			}
			if (!connected) {
				inputRead = false;
			}
			values.commit(System.currentTimeMillis(), wasLive && !live, !live);
		}

		/** The receiver does not have this zone, another one may have had it. */
		void leave() {
			values.commit(System.currentTimeMillis(), live, true);
			live = false;
			reported = false;
			inputRead = false;
		}

		/** A live one has to be from this connection. */
		String getInputName() {
			return values.getInput().isEmpty() || live && !inputRead ? ""
					: inputNames.get(values.getInput());
		}

		private void readValues(AbstractSwitch power) {
			final ZoneState state = app.getAvrState().getZone(zone);
			if (power.isDefined()) {
				values.setPower(power.isOn());
			}
			final MuteState mute = state.getState(MuteState.class);
			if (mute.isDefined()) {
				values.setMute(mute.isOn());
			}
			final Volume volume = state.getState(Volume.class);
			if (volume.isDefined()) {
				values.setVolume(volume.getPrintableVolume(
						VolumeDisplay.Relative, false), volume
						.getPrintableVolume(VolumeDisplay.Absolute, false));
			}
			if (WidgetSession.isInputKnown(app, zone)
					&& (session == null || session.isInputAsked(zone))) {
				values.setReceiverPlays(app.getDisplayManager().getPlayer(
						zone) != null);
				InputSelect input = state.getState(InputSelect.class);
				if (input.isSource()) {
					// the zone follows the main zone
					input = app.getAvrState().getState(Zone.Main,
							InputSelect.class);
				}
				values.setInput(input.getSelected());
				inputRead = true;
			}
		}

		private final Zone zone;
		private final WidgetValues values;
		/** The receiver has answered on this connection. */
		private boolean reported;
		/** Also the input, which is asked for last. */
		private boolean inputRead;
		private boolean live;
	}

	public WidgetController(AVRApplication app) {
		this.app = app;
		inputNames = new InputNames(app);
		for (Zone zone : Zone.values()) {
			views.put(zone, new ZoneView(zone));
			app.getAvrState().getZone(zone).setObserver(this::refresh);
		}
		app.getEnableManager().setClassListener(new IStatusListener() {
			public void statusChanged(ReceiverStatus currentStatus) {
				refresh();
			}
		});
	}

	/**
	 * A key was tapped.
	 *
	 * @param onEnd
	 *            called when the connection is no longer needed, maybe at once
	 */
	void tap(WidgetAction action, int widgetId, Runnable onEnd) {
		Logger.info("widget: tap " + action);
		final WidgetConfig config = WidgetConfig.load(app, widgetId);
		final MediaKey media = WidgetCommand.getMedia(action, config);
		if (media != null && !isReceiverPlaying(config.zone)) {
			// drawn before that was known
			media.send(app, config.musicApp);
			refreshNow(true);
			if (session == null) {
				onEnd.run();
			}
			return;
		}
		if (isSetupMissing() || !hasZone(config.zone)) {
			// an outdated widget, drawn anew its keys open the app
			endSession();
			refreshNow(false);
			onEnd.run();
			return;
		}
		if (failure != null) {
			failure = null;
			WidgetFailureJob.cancel(app);
		}
		if (session == null) {
			session = new WidgetSession(app, getZones(config.zone), renderer,
					result -> {
						session = null;
						setFailure(result);
						refresh();
						onEnd.run();
					});
		}
		session.tap(WidgetCommand.create(action, config));
		refreshNow(false);
	}

	private void setFailure(WidgetStatus result) {
		if (result == WidgetStatus.Disconnected) {
			failure = null;
			return;
		}
		failure = result;
		WidgetFailureJob.schedule(app, result);
		if (result != WidgetStatus.Busy) {
			// Out of reach the keys for music are for this device again
			for (ZoneView view : views.values()) {
				view.values.forgetReceiverPlays();
			}
		}
	}

	/** Shown long enough. The process may have been started for this. */
	void forgetFailure() {
		failure = null;
		refreshNow(true);
	}

	/** Those of all widgets, the given one first. */
	private List<Zone> getZones(Zone first) {
		final List<Zone> ret = new ArrayList<Zone>();
		ret.add(first);
		for (int id : WidgetRenderer.getIds(app)) {
			final Zone zone = WidgetConfig.load(app, id).zone;
			if (hasZone(zone) && !ret.contains(zone)) {
				ret.add(zone);
			}
		}
		return ret;
	}

	/** The system wants the service gone. */
	void endSession() {
		if (session != null) {
			session.end(WidgetStatus.Disconnected);
		}
	}

	/** Soon, and only once for everything that changes together. */
	public void refresh() {
		if (!refreshScheduled) {
			refreshScheduled = true;
			handler.postDelayed(refreshRunnable, REFRESH_DELAY);
		}
	}

	/**
	 * @param force
	 *            even without a change: the system asks for it
	 */
	void refreshNow(boolean force) {
		handler.removeCallbacks(refreshRunnable);
		refreshScheduled = false;
		final boolean connected = app.getEnableManager().getCurrentStatus()
				.is(StatusFlag.Connected)
				// A new address takes effect when the settings are closed. Until
				// then the values are still those of the old receiver.
				&& app.getConnector().isUsing(
						app.getModelConfigurator().getConnectionConfig());
		for (ZoneView view : views.values()) {
			if (hasZone(view.zone)) {
				view.update(connected);
				if (view.live) {
					failure = null;
				}
			} else {
				view.leave();
			}
		}

		inputNames.update(app.getModelConfigurator().getConnectionConfig()
				.toString(), getInputs(), app.getModelConfigurator()
				.hasXMLInfo());

		final Map<Integer, WidgetContent> last = new HashMap<Integer, WidgetContent>(
				shown);
		shown.clear();
		for (int id : WidgetRenderer.getIds(app)) {
			final WidgetContent content = getContent(updateNames(id,
					WidgetConfig.load(app, id)));
			shown.put(id, content);
			if (force || !content.equals(last.get(id))) {
				WidgetRenderer.show(app, id, content);
			}
		}
	}

	/** Keeps the names of the inputs for the time they are not known. */
	private WidgetConfig updateNames(int id, WidgetConfig config) {
		WidgetConfig ret = config;
		for (int i = 0; i < config.keys.length; i++) {
			final WidgetConfig.Key key = config.keys[i];
			final String name = getName(key);
			if (key.isInput() && !name.equals(key.name)) {
				ret = ret.withKey(i, WidgetConfig.Key.ofInput(key.input, name));
			}
		}
		if (ret != config) {
			ret.save(app, id);
		}
		return ret;
	}

	/** For the tests. */
	void setRenderer(MediaRenderer renderer) {
		this.renderer = renderer;
	}

	/** What the widget shows, for the tests. */
	WidgetContent getShown(int widgetId) {
		return shown.get(widgetId);
	}

	/** Also for the preview of a choice that is not saved yet. */
	WidgetContent getContent(WidgetConfig config) {
		final ZoneView view = views.get(config.zone);
		final WidgetValues values = view.values;
		final List<String> keys = new ArrayList<String>();
		final List<Boolean> usable = new ArrayList<Boolean>();
		final List<MediaKey> mediaKeys = new ArrayList<MediaKey>();
		for (WidgetConfig.Key key : config.keys) {
			final String name = getName(key);
			keys.add(name != null ? name : "F" + key.macroNr);
			usable.add(name != null);
			mediaKeys.add(key.getMedia());
		}
		return new WidgetContent(getStatus(view), app.getModelConfigurator()
				.getModel().getName(), config.zone, config.zone == Zone.Main ? null
				: getZoneName(config.zone), values.isPowerKnown(),
				values.isPower(), values.isMute(), values.getVolume(AVRSettings
						.getVolumeDisplay(app) == VolumeDisplay.Absolute), view.getInputName(),
				view.live ? 0 : values.getTime(), keys, usable, mediaKeys, config.music,
				isReceiverPlaying(config.zone),
				AVRSettings.getKeyStyle(app));
	}

	/**
	 * As far as it was known last. A wrong yes is noticed by the
	 * {@link WidgetSession}, which asks before it sends anything.
	 */
	private boolean isReceiverPlaying(Zone zone) {
		final WidgetValues values = views.get(zone).values;
		return values.isReceiverPlays()
				&& (values.isPower() || !values.isPowerKnown())
				&& !isSetupMissing() && hasZone(zone);
	}

	private WidgetStatus getStatus(ZoneView view) {
		if (isSetupMissing()) {
			return WidgetStatus.Setup;
		}
		if (!hasZone(view.zone)) {
			return WidgetStatus.NoZone;
		}
		if (view.live) {
			return view.values.isPower() && view.values.isMute() ? WidgetStatus.Muted
					: WidgetStatus.Connected;
		}
		if (session != null) {
			return WidgetStatus.Connecting;
		}
		return failure != null ? failure : WidgetStatus.Disconnected;
	}

	private boolean isSetupMissing() {
		return !app.getModelConfigurator().getConnectionConfig().isDefined()
				|| AVRSettings.isLocalNetworkBlocked(app);
	}

	private boolean hasZone(Zone zone) {
		return zone.getZoneNumber() < getZoneCount();
	}

	/** The main zone is always there. */
	int getZoneCount() {
		return Math.max(1, app.getModelConfigurator().getZoneCount());
	}

	String getZoneName(Zone zone) {
		return app.getRenameService().getZoneName(zone).toString();
	}

	/** @return null for one of F1 to F3 without a macro */
	String getName(WidgetConfig.Key key) {
		if (key.getMedia() != null) {
			return app.getString(key.getMedia().shortName);
		}
		if (key.macroNr > 0) {
			final Macro macro = app.getMacroManager().getMacro(
					AVRSettings.getMacro(app, key.macroNr));
			return macro == null || macro.isEmpty() ? null : macro.getName();
		}
		for (RenameResult input : getInputs()) {
			// without a name of its own, it is not known at the moment
			if (input.getKey().equals(key.input)
					&& !input.getValue().equals(key.input)) {
				return input.getValue();
			}
		}
		return key.name;
	}

	/** As in the app, with the names the user has given and without hidden ones. */
	List<RenameResult> getInputs() {
		final Selection inputs = app.getAvrState().getZone(Zone.Main)
				.getState(InputSelect.class).getSelection();
		return app.getRenameService().adapt(inputs, RenameCategory.SOURCE);
	}

	private final AVRApplication app;
	private final InputNames inputNames;
	private final Map<Zone, ZoneView> views = new EnumMap<Zone, ZoneView>(
			Zone.class);
	private final Map<Integer, WidgetContent> shown = new HashMap<Integer, WidgetContent>();
	private final Handler handler = new Handler(Looper.getMainLooper());
	private final Runnable refreshRunnable = () -> refreshNow(false);
	private boolean refreshScheduled;
	private MediaRenderer renderer = new MediaRenderer();
	private WidgetSession session;
	/** Why the last tap failed, until something else happens. */
	private WidgetStatus failure;

	private static final long REFRESH_DELAY = 150;
}
