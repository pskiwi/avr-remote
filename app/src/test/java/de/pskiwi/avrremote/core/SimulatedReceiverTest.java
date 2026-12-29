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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Collections;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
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

import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.EnableManager;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.VolumeDisplay;
import de.pskiwi.avrremote.core.ZoneState.AbstractLevel;
import de.pskiwi.avrremote.core.ZoneState.AbstractManualSelect;
import de.pskiwi.avrremote.core.ZoneState.ChannelVolume;
import de.pskiwi.avrremote.core.ZoneState.CinemaEQMode;
import de.pskiwi.avrremote.core.ZoneState.InputSelect;
import de.pskiwi.avrremote.core.ZoneState.LevelType;
import de.pskiwi.avrremote.core.ZoneState.MultEQMode;
import de.pskiwi.avrremote.core.ZoneState.MuteState;
import de.pskiwi.avrremote.core.ZoneState.PowerState;
import de.pskiwi.avrremote.core.ZoneState.SurroundMode;
import de.pskiwi.avrremote.core.ZoneState.ToneControl;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.core.ZoneState.ZoneMode;
import de.pskiwi.avrremote.core.display.DisplayManager;
import de.pskiwi.avrremote.models.AVR3310;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.models.TestModelConfigurator;
import de.pskiwi.avrremote.simulator.ReceiverSimulator;
import de.pskiwi.avrremote.simulator.Recording;

/**
 * Verbindung, Zustände und Status der App zusammen, gegen einen AVR-3310, der
 * antwortet wie der echte, siehe {@link ReceiverSimulator}. Was die App fragt,
 * muss im Mitschnitt stehen, sonst sagt der Test nichts über den Receiver aus;
 * das prüft jeder Test am Ende.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class SimulatedReceiverTest {

	private final Context ctx = RuntimeEnvironment.getApplication();
	private final ExecutorService gui = Executors.newSingleThreadExecutor();
	private final EnableManager enableManager = new EnableManager(gui::execute);
	private ReceiverSimulator receiver;
	private ResilentConnector connector;
	private AVRState state;

	@Before
	public void start() throws Exception {
		use("avr-3310-standby.txt");
	}

	private void use(String recording) throws Exception {
		if (receiver != null) {
			receiver.close();
		}
		receiver = new ReceiverSimulator(Recording.load(recording));
		AVRSettings.setAVRIP(ctx, "127.0.0.1:" + receiver.getPort(), 0);
		// Loopback zählt nicht als eigenes Netz, siehe LocalNetwork.mayConnect()
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putBoolean("AVRUseMobileNetwork", true).commit();
		final ModelConfigurator configurator = new ModelConfigurator(ctx,
				new RenameService(ctx));
		TestModelConfigurator.setModel(configurator, new AVR3310());
		final SenderBridge sender = new SenderBridge();
		state = new AVRState(sender, enableManager, gui::execute,
				new DisplayManager(), configurator);
		state.setActiveZoneCount(configurator.getZoneCount());
		connector = new ResilentConnector(enableManager, state, configurator);
		connector.setForeground(() -> true);
		sender.setDelegate(connector);
	}

	@After
	public void stop() throws Exception {
		// was die App noch fragen will, soll der Simulator auch noch sehen
		for (int i = 0; i < 300 && !connector.isQueueEmpty(); i++) {
			Thread.sleep(10);
		}
		Thread.sleep(50);
		connector.stop();
		receiver.close();
		gui.shutdown();
		assertEquals("nicht im Mitschnitt", Collections.emptyList(),
				receiver.getUnknown());
	}

	/** Alles, was die App von sich aus fragt, kommt am richtigen Ort an. */
	@Test
	public void readsTheStateAfterConnecting() throws Exception {
		connector.reconfigure(ctx);
		awaitState();
		assertFalse(is(StatusFlag.Power));
		assertFalse(is(StatusFlag.Zone1));
		assertFalse(is(StatusFlag.Zone2));
		assertFalse(is(StatusFlag.Zone3));
		assertFalse(get(Zone.Main, MuteState.class).isOn());
		assertEquals("DVD", get(Zone.Main, InputSelect.class).getSelected());
		assertEquals("DIRECT", get(Zone.Main, SurroundMode.class)
				.getSelected());
		// der Receiver zeigt zu diesem Stand -25.0 dB an
		assertEquals("-25.0 dB", volume(Zone.Main));
		assertEquals("-44.0 dB", volume(Zone.Z2));
		assertEquals("-40.0 dB", volume(Zone.Z3));
		assertEquals("DVD", get(Zone.Z2, InputSelect.class).getSelected());
		assertTrue(get(Zone.Z3, InputSelect.class).isSource());
	}

	/** Jede Option des Modells: gefragt wie im Menü, beantwortet oder nicht. */
	@Test
	public void readsEveryOptionOfTheModel() throws Exception {
		connector.reconfigure(ctx);
		awaitState();
		awaitQuiet();
		final StringBuilder options = new StringBuilder();
		for (IAVRState s : state.getZone(Zone.Main).getManualStates()) {
			if (s instanceof AbstractManualSelect
					&& new AVR3310().getSupportedOptions().contains(
							((AbstractManualSelect) s).getOptionType())) {
				connector.query(Zone.Main, s);
				if (s instanceof ToneControl) {
					awaitQuiet();
				} else {
					await("keine Antwort auf " + s.getCommandPrefix(),
							s::isDefined);
				}
				options.append(((AbstractManualSelect) s).getOptionType())
						.append("=")
						.append(((AbstractManualSelect) s).getSelected()
								.trim()).append("\n");
			}
		}
		assertEquals("VideoSelect=SOURCE\nVideoMode=FUL\n"
				+ "VideoResolution=AUTO\nHDMIVideoResolution=AUTO\n"
				+ "HDMIAudioOutputMode=AMP\nSleepSetting=OFF\n"
				+ "AudioMode=CINEMA\nCinemaEQMode=OFF\nMultiEQ=OFF\n"
				// "PSDYNVOL " ohne Wert, im Standby
				+ "DynamicVolume=\nDynamicVolumeSetting=NGT\n"
				+ "ReferenceLevelOffset=0\nFrontSpeakerSetting=SPA\n"
				+ "SurroundBackSPMode=OFF\n"
				// auf "PSTONE CTRL ?" schwieg er
				+ "ToneControl=n/d\nAudioRestorer=OFF\nDCOSetting=OFF\n"
				+ "DRCSetting=AUTO\n", options.toString());
	}

	@Test
	public void readsTheChannelLevels() throws Exception {
		connector.reconfigure(ctx);
		awaitState();
		final ChannelVolume levels = get(Zone.Main, ChannelVolume.class);
		levels.update(LevelType.C);
		await("Pegel fehlen", () -> levels.getValues().size() == 11);
		// "CVFL 425" sind 42,5, die App kennt nur ganze Schritte
		assertEquals("42 42 41 54", level(levels, LevelType.FL) + " "
				+ level(levels, LevelType.FR) + " "
				+ level(levels, LevelType.C) + " "
				+ level(levels, LevelType.SW));
		// "MVMAX 98" am Ende der Liste ist kein Pegel und keine Lautstärke
		assertEquals("-25.0 dB", volume(Zone.Main));
	}

	/** Geht eine Antwort verloren, fragt die App noch einmal. */
	@Test
	public void asksAgainWhenAnAnswerIsLost() throws Exception {
		receiver.loseNextAnswer("MV?");
		receiver.loseNextAnswer("Z2MU?");
		connector.reconfigure(ctx);
		awaitState();
		assertTrue(Collections.frequency(receiver.getReceived(), "MV?") > 1);
		assertTrue(Collections.frequency(receiver.getReceived(), "Z2MU?") > 1);
	}

	/** Ein träger Receiver: die Antworten kommen erst nach der zweiten Frage. */
	@Test
	public void lateAnswersStillArrive() throws Exception {
		receiver.setExtraDelay(200);
		connector.reconfigure(ctx);
		awaitState();
		assertTrue(Collections.frequency(receiver.getReceived(), "Z3MU?") > 1);
		assertEquals("-25.0 dB", volume(Zone.Main));
		assertEquals("-40.0 dB", volume(Zone.Z3));
	}

	@Test
	public void forgetsTheStateWithTheConnectionAndReadsItAgain()
			throws Exception {
		connector.reconfigure(ctx);
		awaitState();
		receiver.hangUp();
		await("Zustand blieb stehen", () -> !get(Zone.Main, Volume.class)
				.isDefined());
		assertEquals("--", volume(Zone.Main));
		awaitState();
		assertEquals("-25.0 dB", volume(Zone.Main));
	}

	/** Einschalten, und die App liest alles neu. */
	@Test
	public void switchesTheReceiverOnAndOff() throws Exception {
		connectBefore("PWON");
		assertFalse(is(StatusFlag.Power));
		final int before = Collections.frequency(receiver.getReceived(), "MV?");
		get(Zone.Main, PowerState.class).switchState();
		await("nicht eingeschaltet", () -> is(StatusFlag.Power)
				&& is(StatusFlag.Zone1));
		awaitQuiet();
		assertTrue("nicht neu gelesen", Collections.frequency(
				receiver.getReceived(), "MV?") > before);
		assertTrue(is(StatusFlag.Zone1));
		assertFalse(is(StatusFlag.Zone2));
		assertEquals("-25.0 dB", volume(Zone.Main));

		receiver.startBefore("PWSTANDBY");
		get(Zone.Main, PowerState.class).switchState();
		await("nicht ausgeschaltet", () -> !is(StatusFlag.Power));
		awaitQuiet();
		assertFalse(is(StatusFlag.Zone1));
		assertTrue(is(StatusFlag.Connected));
	}

	/** Leiser stellen hebt die Stummschaltung auf, das sagt der Receiver. */
	@Test
	public void volumeEndsTheMute() throws Exception {
		use("avr-3310-switching.txt");
		receiver.startBefore("MUON", 1);
		connectAndRead();
		final MuteState mute = get(Zone.Main, MuteState.class);
		mute.switchState();
		await("nicht stumm", mute::isOn);
		awaitQuiet();
		get(Zone.Main, Volume.class).down();
		await("Lautstärke unverändert", () -> "-25.5 dB".equals(
				volume(Zone.Main)));
		await("noch stumm", () -> !mute.isOn());
		awaitQuiet();
		get(Zone.Main, Volume.class).up();
		await("Lautstärke unverändert", () -> "-25.0 dB".equals(
				volume(Zone.Main)));
	}

	@Test
	public void selectsAnotherInput() throws Exception {
		connectBefore("SITV");
		final InputSelect input = get(Zone.Main, InputSelect.class);
		input.select("TV");
		assertEquals("DVD", input.getSelected());
		await("Eingang unverändert", () -> "TV".equals(input.getSelected()));
		awaitQuiet();
		assertEquals("DIRECT", get(Zone.Main, SurroundMode.class)
				.getSelected());
		input.select("DVD");
		await("Eingang unverändert", () -> "DVD".equals(input.getSelected()));
	}

	/** Auf "Standard" nennt der Receiver das Verfahren, das er dann nimmt. */
	@Test
	public void selectsAnotherSurroundMode() throws Exception {
		connectBefore("MSSTEREO");
		final SurroundMode mode = get(Zone.Main, SurroundMode.class);
		mode.select("STEREO");
		// erst der Receiver macht es wahr, nach einer Sekunde
		assertEquals("DIRECT", mode.getSelected());
		await("Modus unverändert", () -> "STEREO".equals(mode.getSelected()));
		awaitQuiet();
		mode.select("STANDARD");
		await("Modus unverändert", () -> "DOLBY PL2 C".equals(mode
				.getSelected()));
	}

	/**
	 * Nach einem Moduswechsel hört der Receiver rund eine Sekunde lang nicht zu.
	 * Eine Option, die in dieser Zeit geöffnet wird, bekommt ihren Wert trotzdem.
	 */
	@Test
	public void anOptionOpenedDuringASwitchStillGetsItsValue()
			throws Exception {
		connectBefore("MSSTEREO");
		final MultEQMode eq = get(Zone.Main, MultEQMode.class);
		get(Zone.Main, SurroundMode.class).select("STEREO");
		assertEquals("AUDYSSEY", query(eq).trim());
		assertTrue(receiver.getIgnored().contains("PSMULTEQ: ?"));
	}

	@Test
	public void anAnsweredOptionIsAskedOnce() throws Exception {
		connector.reconfigure(ctx);
		awaitState();
		awaitQuiet();
		assertEquals("OFF", query(get(Zone.Main, MultEQMode.class)).trim());
		// länger als bis zur zweiten Frage
		Thread.sleep(1200);
		assertEquals(1, Collections.frequency(receiver.getReceived(),
				"PSMULTEQ: ?"));
	}

	/**
	 * Im Standby schweigt der Receiver auf die Klangregelung, wie einer, der
	 * eine Option nicht kennt. Das Warten endet, und die Fragen auch.
	 */
	@Test
	public void givesUpOnAnOptionThatIsNeverAnswered() throws Exception {
		connector.reconfigure(ctx);
		awaitState();
		awaitQuiet();
		final long start = System.nanoTime();
		assertNull(query(get(Zone.Main, ToneControl.class)));
		final long millis = (System.nanoTime() - start) / 1000000L;
		assertTrue(millis + " ms", millis >= 2900 && millis < 10000);
		Thread.sleep(1200);
		assertEquals(StateQuery.ATTEMPTS, Collections.frequency(
				receiver.getReceived(), "PSTONE CTRL ?"));
	}

	/** Wie das Optionsmenü. */
	private String query(AbstractManualSelect option) {
		return new StateQuery(state.getZone(Zone.Main), option).await();
	}

	@Test
	public void changesALevel() throws Exception {
		connectBefore("CVC 40");
		final ChannelVolume levels = get(Zone.Main, ChannelVolume.class);
		levels.update(LevelType.C);
		await("Pegel fehlen", () -> levels.getValues().size() == 11);
		assertTrue(levels.setLevel(LevelType.C, 40));
		await("Pegel unverändert", () -> level(levels, LevelType.C) == 40);
		awaitQuiet();
		assertTrue(levels.setLevel(LevelType.C, 41));
		await("Pegel unverändert", () -> level(levels, LevelType.C) == 41);
	}

	@Test
	public void changesOptions() throws Exception {
		connectBefore("PSMULTEQ:FLAT");
		final MultEQMode eq = get(Zone.Main, MultEQMode.class);
		readOption(eq, "AUDYSSEY");
		eq.select("FLAT");
		await("Option unverändert", () -> "FLAT".equals(eq.getSelected()
				.trim()));

		receiver.startBefore("PSCINEMA EQ.ON");
		final CinemaEQMode cinema = get(Zone.Main, CinemaEQMode.class);
		readOption(cinema, "OFF");
		cinema.select("ON");
		await("Option unverändert", () -> "ON".equals(cinema.getSelected()
				.trim()));
		awaitQuiet();
		cinema.select("OFF");
		await("Option unverändert", () -> "OFF".equals(cinema.getSelected()));
	}

	/** Lehnt der Receiver ab, schweigt er, und die App behauptet nichts. */
	@Test
	public void keepsAnOptionTheReceiverRefuses() throws Exception {
		connectBefore("PSTONE CTRL ON");
		final ToneControl tone = get(Zone.Main, ToneControl.class);
		readOption(tone, "OFF");
		tone.select("ON");
		awaitQuiet();
		assertEquals("OFF", tone.getSelected());
		connector.query(Zone.Main, tone);
		awaitQuiet();
		assertTrue(receiver.getReceived().contains("PSTONE CTRL ON"));
		assertEquals("OFF", tone.getSelected());
	}

	@Test
	public void switchesASecondZone() throws Exception {
		connectBefore("Z2ON");
		final ZoneMode zone = get(Zone.Z2, ZoneMode.class);
		assertTrue(get(Zone.Z2, MuteState.class).isOn());
		zone.switchState();
		await("Zone nicht an", () -> is(StatusFlag.Zone2));
		awaitQuiet();
		assertTrue(is(StatusFlag.Zone1));

		receiver.startBefore("Z2OFF");
		zone.switchState();
		await("Zone nicht aus", () -> !is(StatusFlag.Zone2));
		awaitQuiet();
		assertTrue(is(StatusFlag.Zone1));
	}

	/** Verbunden und alles gelesen, im Stand vor diesem Befehl. */
	private void connectBefore(String command) throws Exception {
		use("avr-3310-switching.txt");
		receiver.startBefore(command);
		connectAndRead();
	}

	private void connectAndRead() throws Exception {
		connector.reconfigure(ctx);
		awaitState();
		awaitQuiet();
	}

	/** Wie im Menü: verwerfen und neu fragen. */
	private void readOption(AbstractManualSelect option, String expected)
			throws Exception {
		option.reset();
		connector.query(Zone.Main, option);
		await("Option nicht gelesen", option::isDefined);
		assertEquals(expected, option.getSelected().trim());
	}

	/** Die App fragt nichts mehr, und die letzte Antwort ist da. */
	private void awaitQuiet() throws Exception {
		int count;
		do {
			count = receiver.getReceived().size();
			// länger als die 250 ms, nach denen AVRState noch einmal nachfragt,
			// aber kürzer als die Sekunde, die der Receiver für MS, SI,
			// PSMULTEQ und PSDYNEQ braucht: darauf vorher selbst warten
			Thread.sleep(700);
		} while (count != receiver.getReceived().size()
				|| !connector.isQueueEmpty());
	}

	private void awaitState() throws Exception {
		await("Zustand unvollständig",
				() -> {
					for (Zone z : new Zone[] { Zone.Main, Zone.Z2, Zone.Z3 }) {
						if (!get(z, Volume.class).isDefined()
								|| !get(z, MuteState.class).isDefined()
								|| !get(z, ZoneMode.class).isDefined()
								|| !get(z, InputSelect.class).isDefined()) {
							return false;
						}
					}
					return get(Zone.Main, SurroundMode.class).isDefined();
				});
	}

	private String volume(Zone zone) {
		return get(zone, Volume.class).getPrintableVolume(
				VolumeDisplay.Relative, false);
	}

	private static int level(AbstractLevel levels, LevelType type) {
		final Map<LevelType, Integer> values = levels.getValues();
		return values.get(type);
	}

	private <T extends IAVRState> T get(Zone zone, Class<T> cl) {
		return state.getState(zone, cl);
	}

	private boolean is(StatusFlag flag) {
		return enableManager.getCurrentStatus().is(flag);
	}

	private void await(String message, BooleanSupplier condition)
			throws Exception {
		final long end = System.nanoTime() + TimeUnit.SECONDS.toNanos(20);
		while (!condition.getAsBoolean()) {
			assertTrue(message + "\n" + receiver.getReceived(),
					System.nanoTime() < end);
			Thread.sleep(10);
		}
	}
}
