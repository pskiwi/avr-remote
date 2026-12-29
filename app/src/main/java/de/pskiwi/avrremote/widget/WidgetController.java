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
import java.util.List;

import android.os.Handler;
import android.os.Looper;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.EnableManager.IStatusListener;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.ReceiverStatus;
import de.pskiwi.avrremote.VolumeDisplay;
import de.pskiwi.avrremote.core.Macro;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.ZoneState.AbstractSwitch;
import de.pskiwi.avrremote.core.ZoneState.MuteState;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.log.Logger;

/**
 * Keeps the home screen widgets up to date, from the same connection and state
 * the app uses. Main thread only.
 */
public final class WidgetController {

	public WidgetController(AVRApplication app) {
		this.app = app;
		values = new WidgetValues(app);
		WidgetSession.getMainZone(app).setObserver(this::refresh);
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
	void tap(WidgetAction action, Runnable onEnd) {
		Logger.info("widget: tap " + action);
		if (isSetupMissing()) {
			endSession();
			refreshNow(false);
			onEnd.run();
			return;
		}
		failure = null;
		if (session == null) {
			session = new WidgetSession(app, result -> {
				session = null;
				failure = result == WidgetStatus.Disconnected ? null : result;
				refresh();
				onEnd.run();
			});
		}
		session.tap(action);
		refreshNow(false);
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
		final WidgetContent content = update();
		if (force || !content.equals(shown)) {
			shown = content;
			WidgetRenderer.show(app, content);
		}
	}

	/** What the widgets show, for the tests. */
	WidgetContent getShown() {
		return shown;
	}

	private WidgetContent update() {
		values.setReceiver(app.getModelConfigurator().getConnectionConfig()
				+ "/" + app.getModelConfigurator().getModel().getName());

		final AbstractSwitch power = WidgetSession.getPower(app);
		final boolean connected = app.getEnableManager().getCurrentStatus()
				.is(StatusFlag.Connected)
				// A new address takes effect when the settings are closed. Until
				// then the values are still those of the old receiver.
				&& app.getConnector().isUsing(
						app.getModelConfigurator().getConnectionConfig());
		if (connected) {
			readValues(power);
			// a requery after switching on forgets the state for a moment
			reported |= power.isDefined();
		} else {
			reported = false;
		}
		// After leaving the app the connection stays open for a while, but if the
		// process is killed then, nobody could take back a "connected".
		final boolean live = connected && reported
				&& app.getActiveHandler().isInUse();
		values.commit(System.currentTimeMillis(), wasLive && !live, !live);
		wasLive = live;
		if (live) {
			failure = null;
		}

		final WidgetStatus status = getStatus(live);
		return new WidgetContent(status, app.getModelConfigurator().getModel()
				.getName(), values.isPowerKnown(), values.isPower(),
				values.isMute(), values.getVolume(AVRSettings
						.getVolumeDisplay(app) == VolumeDisplay.Absolute),
				live ? 0 : values.getTime(), getMacroNames(),
				AVRSettings.getKeyStyle(app));
	}

	private void readValues(AbstractSwitch power) {
		final ZoneState zone = WidgetSession.getMainZone(app);
		if (power.isDefined()) {
			values.setPower(power.isOn());
		}
		final MuteState mute = zone.getState(MuteState.class);
		if (mute.isDefined()) {
			values.setMute(mute.isOn());
		}
		final Volume volume = zone.getState(Volume.class);
		if (volume.isDefined()) {
			values.setVolume(
					volume.getPrintableVolume(VolumeDisplay.Relative, false),
					volume.getPrintableVolume(VolumeDisplay.Absolute, false));
		}
	}

	private WidgetStatus getStatus(boolean live) {
		if (isSetupMissing()) {
			return WidgetStatus.Setup;
		}
		if (live) {
			return values.isPower() && values.isMute() ? WidgetStatus.Muted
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

	private List<String> getMacroNames() {
		final List<String> ret = new ArrayList<String>();
		for (int nr = 1; nr <= WidgetRenderer.MACROS; nr++) {
			final Macro macro = app.getMacroManager().getMacro(
					AVRSettings.getMacro(app, nr));
			ret.add(macro == null || macro.isEmpty() ? null : macro.getName());
		}
		return ret;
	}

	private final AVRApplication app;
	private final WidgetValues values;
	private final Handler handler = new Handler(Looper.getMainLooper());
	private final Runnable refreshRunnable = () -> refreshNow(false);
	private boolean refreshScheduled;
	private WidgetSession session;
	/** Why the last tap failed, until something else happens. */
	private WidgetStatus failure;
	/** The receiver has answered on this connection. */
	private boolean reported;
	private boolean wasLive;
	private WidgetContent shown;

	private static final long REFRESH_DELAY = 150;
}
