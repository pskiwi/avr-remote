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

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.ReceiverStatus;
import de.pskiwi.avrremote.core.Macro;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.ZoneState.AbstractSwitch;
import de.pskiwi.avrremote.core.ZoneState.InputSelect;
import de.pskiwi.avrremote.core.ZoneState.MuteState;
import de.pskiwi.avrremote.core.ZoneState.PowerState;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.core.ZoneState.ZoneMode;
import de.pskiwi.avrremote.core.display.NetDisplay;
import de.pskiwi.avrremote.http.MediaRenderer;
import de.pskiwi.avrremote.http.MediaRenderer.Result;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.widget.WidgetCommand.Kind;

/**
 * From the first tap until the connection is closed again, some seconds after
 * the last one. What was tapped waits here until the receiver has told its
 * state: on and off depend on it, and the volume of a receiver that is switched
 * off cannot be changed. Main thread only.
 */
final class WidgetSession {

	/**
	 * @param zones
	 *            what the widgets show, the zone of the first tap in front
	 * @param onEnd
	 *            gets why it failed, or {@link WidgetStatus#Disconnected}
	 */
	WidgetSession(AVRApplication app, List<Zone> zones,
			MediaRenderer renderer, Consumer<WidgetStatus> onEnd) {
		this.app = app;
		this.renderer = renderer;
		this.zones = zones;
		this.onEnd = onEnd;
	}

	void tap(WidgetCommand command) {
		if (ended) {
			return;
		}
		lastActivity = SystemClock.elapsedRealtime();
		if (pending.isEmpty()) {
			waitingSince = lastActivity;
		}
		// tapped again out of impatience, a macro should not run twice
		final boolean repeated = pending.stream().anyMatch(
				command::isRepetitionOf);
		if (pending.size() < MAX_PENDING && !repeated) {
			pending.add(command);
		}
		if (!started) {
			started = true;
			disconnectedSince = lastActivity;
			if (app.getActiveHandler().widgetStarted()) {
				ownConnection = true;
				app.getAvrState().setReduced(zones);
				app.getConnector().quickConnect();
			}
		}
		check();
	}

	private void check() {
		handler.removeCallbacks(checkRunnable);
		if (ended) {
			return;
		}
		final long now = SystemClock.elapsedRealtime();
		final ReceiverStatus status = app.getEnableManager()
				.getCurrentStatus();
		if (status.is(StatusFlag.Connected)) {
			if (connectedSince < 0) {
				connectedSince = now;
			}
			runPending(now);
			if (ended) {
				return;
			}
			if (pending.isEmpty()) {
				// for the next tap on a key for music, nothing waits for it
				zones.forEach(this::isInputUpToDate);
			}
			if (isMacroRunning() || pausing) {
				// also its last command has to get out before hanging up
				lastActivity = now;
			}
			if (pending.isEmpty() && now - lastActivity >= HANG_UP_AFTER) {
				end(WidgetStatus.Disconnected);
				return;
			}
		} else {
			if (connectedSince >= 0) {
				connectedSince = -1;
				disconnectedSince = now;
				lost = true;
				inputAsked.clear();
			}
			if (lost && pending.isEmpty() && !isMacroRunning()) {
				end(WidgetStatus.Disconnected);
				return;
			}
			// defined and not set: the first round has failed
			final boolean failed = ownConnection && !lost
					&& status.defined(StatusFlag.Connected);
			if (failed || now - disconnectedSince >= CONNECT_TIMEOUT) {
				end(getFailure());
				return;
			}
		}
		handler.postDelayed(checkRunnable, CHECK_INTERVAL);
	}

	private WidgetStatus getFailure() {
		if (app.getConnector().isOutsideLocalNetwork()) {
			return WidgetStatus.OtherNetwork;
		}
		return app.getConnector().isControlPortBusy() ? WidgetStatus.Busy
				: WidgetStatus.NoAnswer;
	}

	private void runPending(long now) {
		while (!pending.isEmpty()) {
			// Not every receiver answers every question, do not wait forever
			if (!getPower(app, pending.peek().zone).isDefined()
					&& now - connectedSince < MAX_WAIT_FOR_POWER) {
				return;
			}
			if (pending.peek().kind == Kind.Macro && isMacroRunning()) {
				// one after the other, or their commands get mixed up
				return;
			}
			if (pausing && pending.peek().kind != Kind.Mute
					&& pending.peek().kind != Kind.VolumeUp
					&& pending.peek().kind != Kind.VolumeDown) {
				// The old command for pause may still follow, and that is meant
				// for the present source
				return;
			}
			if (!run(pending.peek(), now)) {
				// The state is also missing for a moment after switching on
				if (now - Math.max(connectedSince, waitingSince) < MAX_WAIT_FOR_STATE) {
					return;
				}
				Logger.error("widget: no state for " + pending.peek(), null);
				if (pending.peek().kind == Kind.Refresh) {
					// all it was for
					end(WidgetStatus.NoAnswer);
					return;
				}
			}
			pending.remove();
			lastActivity = now;
			waitingSince = now;
			switchedOnForInput = false;
		}
	}

	/** @return false if the state it depends on is still missing */
	private boolean run(WidgetCommand command, long now) {
		final ZoneState zone = app.getAvrState().getZone(command.zone);
		final AbstractSwitch power = getPower(app, command.zone);
		if (command.kind == Kind.Input) {
			return selectInput(zone, power, command.input, now);
		}
		if (command.kind == Kind.Macro) {
			final Macro macro = app.getMacroManager().getMacro(
					AVRSettings.getMacro(app, command.macroNr));
			if (macro != null && !macro.isEmpty()) {
				macroThread = app.getMacroManager().run(macro);
			}
			return true;
		}
		if (command.kind == Kind.Power) {
			if (power.isDefined() && !power.isOn()) {
				switchedOn.put(command.zone, now);
			}
			return toggle(power);
		}
		if (command.kind == Kind.Media) {
			return sendMedia(command, power);
		}
		if (command.kind == Kind.Refresh) {
			// connecting has asked for everything, nothing is switched
			return power.isDefined();
		}
		if (power.isDefined() && !power.isOn()) {
			Logger.info("widget: switched off, no " + command);
			return true;
		}
		if (command.kind == Kind.Mute) {
			return toggle(zone.getState(MuteState.class));
		}
		zone.getState(Volume.class).step(command.kind == Kind.VolumeUp);
		return true;
	}

	/** Switches the zone on first, the receiver then needs a moment. */
	private boolean selectInput(ZoneState zone, AbstractSwitch power,
			String input, long now) {
		final Long before = switchedOn.get(zone.getZone());
		if (before != null && now - before < AFTER_SWITCHING_ON) {
			return false;
		}
		if (!switchedOnForInput) {
			if (!power.isDefined()
					&& now - Math.max(connectedSince, waitingSince) < MAX_WAIT_FOR_POWER) {
				// asked again after something else was switched on
				return false;
			}
			if (power.isDefined() && !power.isOn()) {
				power.setState(true);
				switchedOnForInput = true;
				switchedOn.put(zone.getZone(), now);
				lastActivity = now;
				return false;
			}
		}
		zone.getState(InputSelect.class).selectAlways(input);
		return true;
	}

	/** The source may have changed since the widget was drawn. */
	private boolean sendMedia(WidgetCommand command, AbstractSwitch power) {
		final boolean on = !power.isDefined() || power.isOn();
		if (on) {
			if (!isInputUpToDate(command.zone)) {
				return false;
			}
		}
		final NetDisplay player = on ? app.getDisplayManager().getPlayer(
				command.zone) : null;
		if (player == null) {
			command.media.send(app, command.musicApp);
		} else if (command.media == MediaKey.Previous) {
			player.skipMinus();
		} else if (command.media == MediaKey.Next) {
			player.skipPlus();
		} else if (player.isNetwork()) {
			pause(player);
		} else {
			player.pause();
		}
		return true;
	}

	/** Not on the control port, if the receiver knows another way. */
	private void pause(NetDisplay player) {
		pausing = true;
		final String ip = app.getModelConfigurator().getConnectionConfig()
				.getIP();
		final Thread thread = new Thread(() -> {
			final Result result = renderer.togglePause(ip);
			handler.post(() -> {
				pausing = false;
				if (ended) {
					return;
				}
				if (result == Result.NotPossible) {
					player.pause();
				}
				lastActivity = SystemClock.elapsedRealtime();
				check();
			});
		}, "widget-pause");
		thread.setDaemon(true);
		thread.start();
	}

	/** Otherwise asks for it. Another zone can follow the main zone. */
	private boolean isInputUpToDate(Zone zone) {
		return askInput(zone) && (!app.getAvrState().getState(zone,
				InputSelect.class).isSource() || askInput(Zone.Main));
	}

	/** @return whether the answer is there */
	private boolean askInput(Zone zone) {
		final long now = SystemClock.elapsedRealtime();
		final ZoneState state = app.getAvrState().getZone(zone);
		final InputSelect input = state.getState(InputSelect.class);
		final Long asked = inputAsked.get(zone);
		if (asked == null) {
			inputAsked.put(zone, now);
			// Nobody resets it when the widget hangs up. On the connection of
			// the app it is up to date.
			if (ownConnection) {
				input.reset();
			}
			if (!input.isDefined()) {
				state.updateState(InputSelect.class);
			}
		} else if (!input.isDefined() && now - asked > ASK_AGAIN_AFTER) {
			// many a question gets no answer right after switching something
			inputAsked.put(zone, now);
			state.updateState(InputSelect.class);
		}
		return input.isDefined();
	}

	/** Until then the state may be from an earlier connection. */
	boolean isInputAsked(Zone zone) {
		return inputAsked.containsKey(zone) && (!app.getAvrState().getState(
				zone, InputSelect.class).isSource() || inputAsked
				.containsKey(Zone.Main));
	}

	static boolean isInputKnown(AVRApplication app, Zone zone) {
		final InputSelect input = app.getAvrState().getState(zone,
				InputSelect.class);
		return input.isDefined() && (!input.isSource() || app.getAvrState()
				.getState(Zone.Main, InputSelect.class).isDefined());
	}

	private static boolean toggle(AbstractSwitch state) {
		if (!state.isDefined()) {
			return false;
		}
		state.switchState();
		return true;
	}

	/** Its thread only fills the queue, which sends ten commands a second. */
	private boolean isMacroRunning() {
		if (macroThread != null && !macroThread.isAlive()
				&& app.getConnector().isQueueEmpty()) {
			macroThread = null;
		}
		return macroThread != null;
	}

	void end(WidgetStatus result) {
		if (ended) {
			return;
		}
		ended = true;
		handler.removeCallbacks(checkRunnable);
		Logger.info("widget: end " + result);
		if (result == WidgetStatus.OtherNetwork) {
			// away from the receiver they can only be meant for this device
			pending.stream().filter(c -> c.kind == Kind.Media).forEach(
					c -> c.media.send(app, c.musicApp));
		}
		// before hanging up, the listeners should already see the session gone
		onEnd.accept(result);
		// The state stays reduced until the app is opened: asking for the rest
		// now would only fill the queue of a closed connection.
		app.getActiveHandler().widgetStopped(app);
	}

	/** The same choice as the power key of the main screen. */
	static AbstractSwitch getPower(AVRApplication app, Zone zone) {
		final ZoneState state = app.getAvrState().getZone(zone);
		return zone != Zone.Main
				|| app.getModelConfigurator().getModel().hasZones() ? state
				.getState(ZoneMode.class) : state.getState(PowerState.class);
	}

	private final AVRApplication app;
	private final List<Zone> zones;
	private final MediaRenderer renderer;
	private final Consumer<WidgetStatus> onEnd;
	private final Deque<WidgetCommand> pending = new ArrayDeque<WidgetCommand>();
	private final Handler handler = new Handler(Looper.getMainLooper());
	private final Runnable checkRunnable = this::check;
	private boolean started;
	private boolean ended;
	private boolean ownConnection;
	private boolean lost;
	private long lastActivity;
	// since when the first one in pending could not run
	private long waitingSince;
	private long connectedSince = -1;
	private long disconnectedSince;
	/** When the source of a zone was asked for last. */
	private final Map<Zone, Long> inputAsked = new EnumMap<Zone, Long>(
			Zone.class);
	private Thread macroThread;
	/** The receiver is being asked whether it plays. */
	private boolean pausing;
	/** When this session has switched a zone on. */
	private final Map<Zone, Long> switchedOn = new EnumMap<Zone, Long>(
			Zone.class);
	// for the first one in pending
	private boolean switchedOnForInput;

	static final long HANG_UP_AFTER = 5000;
	// longer than ResilentConnector.quickConnect() takes at most: 0.5 s for the
	// Wi-Fi, three attempts of 2.5 s and 1 s to find out why
	static final long CONNECT_TIMEOUT = 10500;
	private static final long CHECK_INTERVAL = 50;
	private static final long MAX_WAIT_FOR_POWER = 1500;
	static final long MAX_WAIT_FOR_STATE = 4000;
	// a receiver that was just switched on may miss a command
	private static final long AFTER_SWITCHING_ON = 1000;
	private static final long ASK_AGAIN_AFTER = 1500;
	private static final int MAX_PENDING = 20;
}
