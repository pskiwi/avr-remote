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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Collections;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;

import android.appwidget.AppWidgetManager;
import android.app.job.JobInfo;
import android.app.job.JobScheduler;
import android.media.AudioManager;
import android.preference.PreferenceManager;
import android.view.KeyEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAudioManager;
import org.robolectric.shadows.ShadowLooper;

import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.core.Macro;
import de.pskiwi.avrremote.core.Selection;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.http.MediaRenderer;
import de.pskiwi.avrremote.http.UPnPReceiver;
import de.pskiwi.avrremote.simulator.ReceiverSimulator;
import de.pskiwi.avrremote.simulator.Recording;

/**
 * Taps on the widget through the connection and the state of the whole app, up
 * to a receiver on localhost. What Android does to the network of a process in
 * the background is not simulated, that needs a device.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class WidgetSessionTest {

	private final AVRApplication app = (AVRApplication) RuntimeEnvironment
			.getApplication();
	private final WidgetController widget = app.getWidgetController();
	private SwitchableReceiver receiver;
	private UPnPReceiver upnp;
	private int widgetId;
	private int ended;

	@Before
	public void start() throws Exception {
		receiver = new SwitchableReceiver();
		upnp = new UPnPReceiver();
		upnp.description = null;
		widget.setRenderer(new MediaRenderer(upnp.getPort()));
		widgetId = addWidget();
		use(receiver.getAddress());
		// the displays ask once more, a second after the app has started
		passTime(2000);
	}

	private int addWidget() {
		return Shadows.shadowOf(AppWidgetManager.getInstance(app))
				.createWidget(WidgetProvider.class, R.layout.widget_large);
	}

	private void use(String address) {
		// Loopback is no network of its own, see LocalNetwork.mayConnect()
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putString("AVRModel", "AVR-3310")
				.putBoolean("AVRUseMobileNetwork", true).commit();
		AVRSettings.setAVRIP(app, address, 0);
		app.getModelConfigurator().update();
		app.getAvrState().modelUpdated();
		app.getAvrState().setActiveZoneCount(
				app.getModelConfigurator().getZoneCount());
	}

	@After
	public void stop() throws Exception {
		widget.endSession();
		app.getConnector().stop();
		upnp.close();
		receiver.close();
	}

	@Test
	public void connectsSendsAndHangsUp() throws Exception {
		tap(WidgetAction.VolumeUp);
		assertEquals(WidgetStatus.Connecting, shown().status);
		await("not sent", () -> receiver.getCommands().contains("MVUP"));
		await("not shown", () -> "-37.0 dB".equals(shown().volume)
				&& shown().status == WidgetStatus.Connected);
		assertEquals("no time while connected", 0, shown().time);
		assertEquals(1, receiver.open.size());
		assertEquals(0, ended);

		passTime(WidgetSession.HANG_UP_AFTER);
		await("not hung up", () -> receiver.open.isEmpty());
		assertEquals(1, ended);
		assertEquals(WidgetStatus.Disconnected, shown().status);
		assertEquals("-37.0 dB", shown().volume);
		assertTrue(shown().time > 0);
		assertEquals(Arrays.asList("MVUP"), receiver.getCommands());
		assertFalse(app.getConnector().isRunning());
	}

	@Test
	public void refreshesWithoutSwitchingAnything() throws Exception {
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> "-37.0 dB".equals(shown().volume));
		hangUp();
		receiver.volume = 50;
		tap(WidgetAction.Refresh);
		await("still the old value", () -> "-30.0 dB".equals(shown().volume)
				&& shown().status == WidgetStatus.Connected);
		hangUp();
		assertEquals("-30.0 dB", shown().volume);
		assertEquals(Arrays.asList("MVUP"), receiver.getCommands());

		// switched off with the remote control
		receiver.power = false;
		tap(WidgetAction.Refresh);
		await("not off", () -> shown().isOff());
		hangUp();
		assertEquals(Arrays.asList("MVUP"), receiver.getCommands());
	}

	@Test
	public void saysWhenThereIsNothingToRefreshWith() throws Exception {
		receiver.silent = true;
		tap(WidgetAction.Refresh);
		await("not connected", () -> !receiver.received.isEmpty());
		passTime(WidgetSession.MAX_WAIT_FOR_STATE);
		await("no failure", () -> shown().status == WidgetStatus.NoAnswer);
		assertEquals(1, ended);
	}

	/** Behind the questions for all zones and displays the tap would wait. */
	@Test
	public void asksOnlyForWhatItShows() throws Exception {
		tap(WidgetAction.VolumeUp);
		await("not sent", () -> receiver.getCommands().contains("MVUP"));
		passTime(1500);
		Thread.sleep(600);
		for (String s : receiver.received) {
			assertTrue(s, Arrays.asList("PW?", "ZM?", "MV?", "MU?", "SI?",
					"MVUP")
					.contains(s));
		}
		assertTrue(receiver.received.toString(),
				receiver.received.indexOf("MVUP") <= 4);
	}

	@Test
	public void everyTapCounts() throws Exception {
		for (int i = 0; i < 4; i++) {
			tap(WidgetAction.VolumeUp);
		}
		tap(WidgetAction.VolumeDown);
		await("lost a tap", () -> receiver.getCommands().size() == 5);
		await("not shown", () -> "-35.0 dB".equals(shown().volume));
		// and later ones go through the open connection
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> "-34.0 dB".equals(shown().volume));
		assertEquals(1, receiver.accepted.get());
	}

	/** Every tap starts the time until hanging up again. */
	@Test
	public void staysConnectedWhileTapping() throws Exception {
		for (int i = 1; i <= 3; i++) {
			final int count = i;
			tap(WidgetAction.VolumeUp);
			await("not sent", () -> receiver.getCommands().size() == count);
			passTime(WidgetSession.HANG_UP_AFTER * 3 / 4);
			assertEquals(1, receiver.open.size());
		}
		assertEquals(1, receiver.accepted.get());
		assertEquals(0, ended);
	}

	@Test
	public void switchesByWhatTheReceiverSaysNotByWhatIsShown()
			throws Exception {
		tap(WidgetAction.Power);
		await("not off", () -> !receiver.power && shown().isOff());
		hangUp();

		// somebody used the remote control in the meantime
		receiver.power = true;
		assertTrue(shown().isOff());
		tap(WidgetAction.Power);
		await("not off again", () -> !receiver.power);
		assertEquals(Arrays.asList("ZMOFF", "ZMOFF"), receiver.getCommands());
	}

	@Test
	public void doesNotTouchTheVolumeOfAReceiverThatIsOff() throws Exception {
		receiver.power = false;
		tap(WidgetAction.VolumeUp);
		tap(WidgetAction.Mute);
		await("not shown", () -> shown().isOff());
		tap(WidgetAction.Power);
		await("not switched on", () -> receiver.power && !shown().isOff());
		assertEquals(Arrays.asList("ZMON"), receiver.getCommands());
	}

	@Test
	public void mutes() throws Exception {
		tap(WidgetAction.Mute);
		await("not muted", () -> shown().status == WidgetStatus.Muted);
		assertTrue(receiver.mute);
		tap(WidgetAction.Mute);
		await("still muted", () -> shown().status == WidgetStatus.Connected);
		assertFalse(receiver.mute);
	}

	/** Against the answers of a real AVR-3310. */
	@Test
	public void operatesARecordedReceiver() throws Exception {
		try (ReceiverSimulator real = new ReceiverSimulator(
				Recording.load("avr-3310-switching.txt"))) {
			use("127.0.0.1:" + real.getPort());
			real.startBefore("MUON", 1);
			tap(WidgetAction.Mute);
			await("not muted", () -> shown().status == WidgetStatus.Muted);
			assertEquals("-25.0 dB", shown().volume);
			tap(WidgetAction.VolumeDown);
			await("not shown", () -> "-25.5 dB".equals(shown().volume)
					&& shown().status == WidgetStatus.Connected);
			hangUp();
			assertEquals(Collections.emptyList(), real.getUnknown());
		}
	}

	@Test
	public void sendsAWholeMacroBeforeHangingUp() throws Exception {
		final Macro macro = new Macro("Film");
		macro.add("CMD", "SIDVD");
		macro.add("DELAY", "10");
		macro.add("CMD", "MSSTEREO");
		app.getMacroManager().add(macro);
		AVRSettings.setMacro(app, 2, "Film");
		// works with the receiver switched off, it may be what switches it on
		receiver.power = false;
		tap(WidgetAction.Key2);
		assertEquals(Arrays.asList("F1", "Film", "F3"), shown().keys);
		await("not started", () -> receiver.getCommands().contains("SIDVD"));
		// the pause is over in real time only
		passTime(WidgetSession.HANG_UP_AFTER);
		assertEquals("hung up in the middle", 1, receiver.open.size());
		await("not finished",
				() -> receiver.getCommands().contains("MSSTEREO"));
	}

	/** The queue sends ten commands a second, these take longer than the wait. */
	@Test
	public void sendsALongMacroOnceAndCompletely() throws Exception {
		final Macro macro = new Macro("Long");
		for (int i = 0; i < 30; i++) {
			macro.add("CMD", "SITEST" + i);
		}
		app.getMacroManager().add(macro);
		AVRSettings.setMacro(app, 1, "Long");
		tap(WidgetAction.Key1);
		tap(WidgetAction.Key1);
		await("not started", () -> receiver.getCommands().contains("SITEST0"));
		passTime(WidgetSession.HANG_UP_AFTER);
		await("not finished",
				() -> receiver.getCommands().contains("SITEST29"));
		Thread.sleep(300);
		assertEquals(30, receiver.getCommands().size());
		hangUp();
	}

	/** Switching on makes the state unknown for a moment. */
	@Test
	public void mutesRightAfterSwitchingOnALongOpenConnection()
			throws Exception {
		receiver.power = false;
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> shown().isOff());
		passTime(4500);
		tap(WidgetAction.Power);
		await("not switched on", () -> receiver.power);
		await("not reset", () -> !muteKnown());
		tap(WidgetAction.Mute);
		await("not muted", () -> receiver.mute);
	}

	private boolean muteKnown() {
		return app.getAvrState().getZone(Zone.Main)
				.getState(de.pskiwi.avrremote.core.ZoneState.MuteState.class)
				.isDefined();
	}

	/** Zone 2 with an input, beside a widget for the main zone. */
	@Test
	public void operatesTheChosenZone() throws Exception {
		receiver.power = false;
		final int zone2 = addWidget();
		new WidgetConfig(Zone.Z2, WidgetConfig.Key.ofInput("TUNER", "Radio"),
				WidgetConfig.Key.ofMacro(2), WidgetConfig.Key.ofMacro(3))
				.save(app, zone2);

		tap(WidgetAction.Key1, zone2);
		assertEquals(Arrays.asList("Radio", "F2", "F3"),
				widget.getShown(zone2).keys);
		await("not selected", () -> receiver.getCommands().contains("Z2TUNER"));
		assertEquals("switched on first", Arrays.asList("Z2ON", "Z2TUNER"),
				receiver.getCommands());
		assertEquals("its own zone first", "Z2?", receiver.received.get(0));
		await("not shown", () -> widget.getShown(zone2).power
				&& widget.getShown(zone2).status == WidgetStatus.Connected);
		await("the other one is not shown", () -> shown().isOff()
				&& shown().status == WidgetStatus.Connected);

		// on already: at once, and the volume of this zone
		tap(WidgetAction.Key1, zone2);
		tap(WidgetAction.VolumeUp, zone2);
		tap(WidgetAction.Power, zone2);
		await("not off", () -> !receiver.zone2);
		assertEquals(Arrays.asList("Z2ON", "Z2TUNER", "Z2TUNER", "Z2UP",
				"Z2OFF"), receiver.getCommands());
		assertFalse(receiver.power);
		assertEquals(1, receiver.accepted.get());
	}

	/** The receiver needs a moment, and the state is unknown meanwhile. */
	@Test
	public void anInputRightAfterThePowerKeyWaits() throws Exception {
		receiver.power = false;
		new WidgetConfig(Zone.Main, WidgetConfig.Key.ofInput("TUNER", "Radio"),
				WidgetConfig.Key.ofMacro(2), WidgetConfig.Key.ofMacro(3))
				.save(app, widgetId);
		tap(WidgetAction.Power);
		tap(WidgetAction.Key1);
		await("not on", () -> receiver.getCommands().contains("ZMON"));
		Thread.sleep(300);
		assertEquals(Arrays.asList("ZMON"), receiver.getCommands());
		await("not selected", () -> receiver.getCommands().contains("SITUNER"));
		assertEquals(Arrays.asList("ZMON", "SITUNER"), receiver.getCommands());
	}

	/** A receiver without zone 2 in between, that is no new value. */
	@Test
	public void keepsTheTimeOfAZoneThatWasNotThere() throws Exception {
		new WidgetConfig(Zone.Z2, WidgetConfig.load(app, widgetId).keys).save(
				app, widgetId);
		tap(WidgetAction.VolumeUp);
		await("not connected", () -> shown().status == WidgetStatus.Connected);
		final long before = System.currentTimeMillis();
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putString("AVRZoneCount", "1").commit();
		widget.refreshNow(false);
		assertEquals(WidgetStatus.NoZone, shown().status);
		final long time = shown().time;
		assertTrue(time >= before);
		widget.endSession();
		Thread.sleep(20);
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.remove("AVRZoneCount").commit();
		passTime(500);
		await("not shown", () -> shown().status == WidgetStatus.Disconnected);
		assertEquals(time, shown().time);
	}

	/** The choice stays, there may be another receiver again tomorrow. */
	@Test
	public void aZoneTheReceiverDoesNotHaveIsNotOperated() throws Exception {
		new WidgetConfig(Zone.Z4, WidgetConfig.load(app, widgetId).keys).save(
				app, widgetId);
		tap(WidgetAction.Power);
		assertEquals(WidgetStatus.NoZone, shown().status);
		assertEquals(1, ended);
		assertEquals(0, receiver.accepted.get());
	}

	/** Right after hanging up the AVR-3310 refuses once. */
	@Test
	public void triesAgainWhenRefused() throws Exception {
		receiver.refuse(100);
		tap(WidgetAction.VolumeUp);
		await("not sent", () -> receiver.getCommands().contains("MVUP"));
		assertEquals(0, ended);
	}

	/** Longer than one connect waits, seen on a phone that was just woken. */
	@Test
	public void triesAgainWithoutAnAnswer() throws Exception {
		receiver.ignore(3500);
		tap(WidgetAction.VolumeDown);
		await("not sent", () -> receiver.getCommands().contains("MVDOWN"));
		assertEquals(0, ended);
	}

	@Test
	public void saysWhenTheReceiverDoesNotAnswer() throws Exception {
		receiver.refuse(0);
		tap(WidgetAction.VolumeUp);
		await("no failure", () -> ended == 1);
		await("not shown", () -> shown().status == WidgetStatus.NoAnswer);
		assertFalse(app.getActiveHandler().isInUse());
		// and it does not go on trying
		assertFalse(app.getConnector().isRunning());
	}

	@Test
	public void saysWhenTheReceiverIsInAnotherNetwork() throws Exception {
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putBoolean("AVRUseMobileNetwork", false).commit();
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> shown().status == WidgetStatus.OtherNetwork);
		assertEquals(1, ended);
		assertEquals(0, receiver.accepted.get());
	}

	@Test
	public void withoutAnAddressNothingIsTried() {
		use("");
		tap(WidgetAction.VolumeUp);
		assertEquals(1, ended);
		assertEquals(WidgetStatus.Setup, shown().status);
		assertFalse(app.getActiveHandler().isInUse());
	}

	@Test
	public void notTrustedWhenTheReceiverHangsUp() throws Exception {
		tap(WidgetAction.VolumeUp);
		await("not connected", () -> shown().status == WidgetStatus.Connected);
		receiver.hangUp();
		await("not noticed", () -> ended == 1);
		await("still connected",
				() -> shown().status == WidgetStatus.Disconnected);
		assertTrue(shown().time > 0);
	}

	/** The receiver allows one connection, so it must not be opened twice. */
	@Test
	public void theAppTakesOverTheOpenConnection() throws Exception {
		tap(WidgetAction.VolumeUp);
		await("not sent", () -> receiver.getCommands().contains("MVUP"));
		assertFalse(receiver.received.contains("SI?"));
		app.activityResumed(app);
		// the app needs more than the widget has asked for
		await("not read", () -> receiver.received.contains("SI?")
				&& receiver.received.contains("Z2?"));
		passTime(2 * WidgetSession.HANG_UP_AFTER);
		assertEquals(1, ended);
		Thread.sleep(300);
		assertEquals(1, receiver.accepted.get());
		assertEquals(1, receiver.open.size());
		assertEquals("the app goes on updating the widget",
				WidgetStatus.Connected, shown().status);
		app.getAvrState().getZone(Zone.Main)
				.getState(de.pskiwi.avrremote.core.ZoneState.Volume.class)
				.step(false);
		await("not updated", () -> "-38.0 dB".equals(shown().volume));
	}

	@Test
	public void theAppTakesOverWhileTheWidgetConnects() throws Exception {
		receiver.refuse(100);
		tap(WidgetAction.VolumeUp);
		app.activityResumed(app);
		await("not sent", () -> receiver.getCommands().contains("MVUP"));
		await("not read", () -> receiver.received.contains("SI?"));
		assertEquals(1, receiver.accepted.get());
	}

	/** Leaving the app during a session leaves hanging up to the app. */
	@Test
	public void usesTheConnectionOfTheApp() throws Exception {
		app.activityResumed(app);
		await("not connected", () -> shown() != null
				&& shown().status == WidgetStatus.Connected);
		tap(WidgetAction.VolumeUp);
		await("not sent", () -> receiver.getCommands().contains("MVUP"));
		passTime(WidgetSession.HANG_UP_AFTER);
		assertEquals(1, ended);
		assertEquals(1, receiver.open.size());

		app.activityPaused(app);
		passTime(1000);
		// nobody could take it back if the process was killed now
		assertEquals(WidgetStatus.Disconnected, shown().status);
		tap(WidgetAction.VolumeUp);
		await("not sent", () -> receiver.getCommands().size() == 2);
		assertEquals(1, receiver.accepted.get());
	}

	/** By then Android has cut the old one, and nobody would notice. */
	@Test
	public void connectsAnewSomeSecondsAfterLeavingTheApp() throws Exception {
		app.activityResumed(app);
		await("not connected", () -> app.getEnableManager()
				.getCurrentStatus().is(StatusFlag.Connected));
		app.activityPaused(app);
		passTime(5000);
		tap(WidgetAction.VolumeUp);
		await("not sent", () -> receiver.getCommands().contains("MVUP"));
		assertEquals(2, receiver.accepted.get());
		hangUp();
	}

	@Test
	public void remembersTheValuesOfThisReceiverOnly() throws Exception {
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> "-37.0 dB".equals(shown().volume));
		hangUp();
		final long time = shown().time;

		final WidgetController restarted = new WidgetController(app);
		restarted.refreshNow(false);
		assertEquals("-37.0 dB", restarted.getShown(widgetId).volume);
		assertTrue(restarted.getShown(widgetId).power);
		assertEquals(time, restarted.getShown(widgetId).time);

		AVRSettings.setAVRIP(app, "127.0.0.1:1", 0);
		restarted.refreshNow(false);
		assertEquals(WidgetValues.NO_VOLUME, restarted.getShown(widgetId).volume);
		assertFalse(restarted.getShown(widgetId).powerKnown);
		assertEquals(0, restarted.getShown(widgetId).time);
		assertNotEquals(shown(), restarted.getShown(widgetId));
	}

	/** Learnt from any tap, asked again before it matters. */
	@Test
	public void theMusicKeysFollowTheSource() throws Exception {
		tap(WidgetAction.Next);
		assertEquals("another source", KeyEvent.KEYCODE_MEDIA_NEXT,
				takeMediaKey());
		assertEquals(0, receiver.accepted.get());
		assertEquals(1, ended);

		receiver.input = "NET/USB";
		tap(WidgetAction.VolumeUp);
		await("not learnt", () -> shown().receiverPlays);
		hangUp();
		assertTrue(shown().receiverPlays);
		tap(WidgetAction.Next);
		tap(WidgetAction.Previous);
		tap(WidgetAction.PlayPause);
		await("not sent", () -> receiver.getCommands().contains("NS94"));
		assertEquals(Arrays.asList("MVUP", "NS9D", "NS9E", "NS94"), receiver
				.getCommands());
		assertEquals(0, takeMediaKey());
		hangUp();

		// somebody used the remote control in the meantime
		receiver.input = "DVD";
		tap(WidgetAction.Previous);
		await("not learnt", () -> !shown().receiverPlays);
		await("not for the music app", () -> takeMediaKey()
				== KeyEvent.KEYCODE_MEDIA_PREVIOUS);
		assertEquals(4, receiver.getCommands().size());
	}

	/** On the control port the command would be Enter, too. */
	@Test
	public void pausesOverUPnPWhereThereIsOne() throws Exception {
		playItself();
		tap(WidgetAction.PlayPause);
		tap(WidgetAction.PlayPause);
		tap(WidgetAction.Next);
		await("not sent", () -> receiver.getCommands().contains("NS9D"));
		assertEquals(Arrays.asList("description", "GetTransportInfo", "Pause",
				"GetTransportInfo", "Play"), upnp.requests);
		assertEquals(Arrays.asList("MVUP", "NS9D"), receiver.getCommands());
		hangUp();
	}

	/** As Enter it would hit the new source. */
	@Test
	public void theOldCommandForPauseIsNotOvertaken() throws Exception {
		playItself();
		upnp.state = "STOPPED";
		new WidgetConfig(Zone.Main, WidgetConfig.Key.ofInput("TUNER", "Radio"),
				WidgetConfig.Key.ofMacro(2), WidgetConfig.Key.ofMacro(3))
				.save(app, widgetId);
		tap(WidgetAction.PlayPause);
		tap(WidgetAction.Key1);
		await("not sent", () -> receiver.getCommands().contains("SITUNER"));
		assertEquals(Arrays.asList("MVUP", "NS94", "SITUNER"), receiver
				.getCommands());
	}

	/** It would take back a pause that has arrived. */
	@Test
	public void doesNotSendASecondCommandWhenTheAnswerIsLost()
			throws Exception {
		playItself();
		upnp.unanswered = "Pause";
		tap(WidgetAction.PlayPause);
		tap(WidgetAction.Next);
		await("not sent", () -> receiver.getCommands().contains("NS9D"));
		assertEquals("PAUSED_PLAYBACK", upnp.state);
		assertFalse(receiver.getCommands().contains("NS94"));
	}

	private void playItself() throws Exception {
		upnp.close();
		upnp = new UPnPReceiver();
		widget.setRenderer(new MediaRenderer(upnp.getPort()));
		receiver.input = "NET/USB";
		tap(WidgetAction.VolumeUp);
		await("not learnt", () -> shown().receiverPlays);
		hangUp();
	}

	/** The receiver tells its names to the main screen of the app only. */
	@Test
	public void showsTheInputWithTheNameItHadInTheApp() throws Exception {
		receiver.zone2 = true;
		receiver.input2 = "SOURCE";
		receiver.input = "DVD";
		final int zone2 = addWidget();
		new WidgetConfig(Zone.Z2, WidgetConfig.load(app, widgetId).keys).save(
				app, zone2);
		assertEquals("", shown().input);
		final Selection model = app.getModelConfigurator().getInputSelection();
		final Selection before = new Selection(model.getValues(), model
				.getDisplayValues());
		final String[] names = before.getValues().clone();
		names[Arrays.asList(names).indexOf("DVD")] = "Kitchen";
		model.update(new Selection(before.getValues(), names));
		widget.refreshNow(false);
		// another process
		model.update(before);

		tap(WidgetAction.VolumeUp);
		await("not shown", () -> "Kitchen".equals(shown().input));
		await("does not follow the main zone", () -> "Kitchen".equals(widget
				.getShown(zone2).input));
		hangUp();
		assertEquals("Kitchen", shown().input);
		assertEquals("not stored", "DVD", new WidgetValues(app, Zone.Main)
				.getInput());
	}

	/** It would be the one from yesterday with the green dot of today. */
	@Test
	public void anOldInputIsNotShownAsCurrent() throws Exception {
		receiver.input = "TUNER";
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> !shown().input.isEmpty());
		hangUp();
		assertFalse(shown().input.isEmpty());

		receiver.inputUnanswered = 100;
		tap(WidgetAction.VolumeUp);
		await("not connected", () -> shown().status == WidgetStatus.Connected);
		assertEquals("", shown().input);
		hangUp();
		assertEquals("", shown().input);
	}

	@Test
	public void theMusicKeysFollowTheMainZoneToo() throws Exception {
		new WidgetConfig(Zone.Z2, WidgetConfig.Key.ofMacro(1),
				WidgetConfig.Key.ofMacro(2), WidgetConfig.Key.ofMacro(3))
				.save(app, widgetId);
		receiver.zone2 = true;
		receiver.input2 = "SOURCE";
		receiver.input = "NET/USB";
		tap(WidgetAction.Mute);
		await("not learnt", () -> shown().receiverPlays);
		hangUp();

		receiver.input = "DVD";
		tap(WidgetAction.Next);
		await("not for the music app", () -> takeMediaKey()
				== KeyEvent.KEYCODE_MEDIA_NEXT);
		assertFalse(receiver.getCommands().contains("NS9D"));
		await("not shown", () -> !shown().receiverPlays);
	}

	/** The AVR-3310 does not answer everything right after a change. */
	@Test
	public void asksForTheSourceAgain() throws Exception {
		receiver.input = "NET/USB";
		receiver.inputUnanswered = 1;
		tap(WidgetAction.VolumeUp);
		await("not learnt", () -> shown().receiverPlays);
	}

	/** On the road the music on the phone must still be operable. */
	@Test
	public void theMusicKeysWorkInAnotherNetwork() throws Exception {
		receiver.input = "NET/USB";
		tap(WidgetAction.VolumeUp);
		await("not learnt", () -> shown().receiverPlays);
		hangUp();
		final long time = shown().time;

		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putBoolean("AVRUseMobileNetwork", false).commit();
		tap(WidgetAction.Next);
		await("not for the music app", () -> takeMediaKey()
				== KeyEvent.KEYCODE_MEDIA_NEXT);
		await("not shown", () -> shown().status == WidgetStatus.OtherNetwork
				&& !shown().receiverPlays);
		assertEquals("the values are no newer", time, shown().time);
		tap(WidgetAction.Next);
		assertEquals("at once from now on", KeyEvent.KEYCODE_MEDIA_NEXT,
				takeMediaKey());
	}

	@Test
	public void aFailureDisappearsByItself() throws Exception {
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putBoolean("AVRUseMobileNetwork", false).commit();
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> shown().status == WidgetStatus.OtherNetwork);
		final JobScheduler jobs = app.getSystemService(JobScheduler.class);
		assertEquals(1, jobs.getAllPendingJobs().size());
		assertEquals("waits for a Wi-Fi", JobInfo.NETWORK_TYPE_UNMETERED, jobs
				.getAllPendingJobs().get(0).getNetworkType());

		assertFalse(Robolectric.buildService(WidgetFailureJob.class).create()
				.get().onStartJob(null));
		assertEquals(WidgetStatus.Disconnected, shown().status);

		tap(WidgetAction.VolumeUp);
		await("not shown", () -> shown().status == WidgetStatus.OtherNetwork);
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putBoolean("AVRUseMobileNetwork", true).commit();
		tap(WidgetAction.VolumeUp);
		assertEquals("no longer needed", 0, jobs.getAllPendingJobs().size());
	}

	/** @return its code, 0 without one */
	private int takeMediaKey() {
		final ShadowAudioManager audio = Shadows.shadowOf(app
				.getSystemService(AudioManager.class));
		final List<KeyEvent> events = audio.getDispatchedMediaKeyEvents();
		final int ret = events.isEmpty() ? 0 : events.get(0).getKeyCode();
		audio.clearDispatchedMediaKeyEvents();
		return ret;
	}

	/** The connection changes only when the settings are closed. */
	@Test
	public void doesNotTakeTheOldReceiverForTheNewOne() throws Exception {
		tap(WidgetAction.VolumeUp);
		await("not shown", () -> "-37.0 dB".equals(shown().volume));
		AVRSettings.setAVRIP(app, "127.0.0.1:1", 0);
		widget.refreshNow(false);
		assertEquals(1, receiver.open.size());
		assertEquals(WidgetValues.NO_VOLUME, shown().volume);
		assertFalse(shown().powerKnown);
	}

	private void tap(WidgetAction action) {
		tap(action, widgetId);
	}

	private void tap(WidgetAction action, int id) {
		widget.tap(action, id, () -> ended++);
	}

	private WidgetContent shown() {
		return widget.getShown(widgetId);
	}

	private void hangUp() throws Exception {
		passTime(WidgetSession.HANG_UP_AFTER);
		await("not hung up", () -> receiver.open.isEmpty()
				&& shown().status == WidgetStatus.Disconnected);
	}

	/** For the main thread and its clock, the connection has real time. */
	private static void passTime(long millis) {
		for (long i = 0; i < millis; i += 100) {
			ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(100));
		}
		ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(200));
	}

	private void await(String message, BooleanSupplier condition)
			throws Exception {
		final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(15);
		while (!condition.getAsBoolean()) {
			assertTrue(message + "\n" + receiver.received + "\n"
					+ app.getConnector().getHistory(), System.nanoTime() < end);
			Thread.sleep(10);
			ShadowLooper.shadowMainLooper().idleFor(Duration.ofMillis(10));
		}
	}
}
