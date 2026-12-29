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
package de.pskiwi.avrremote.core.display;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Locale;
import java.util.concurrent.atomic.AtomicBoolean;

import android.app.Activity;
import android.view.View;
import android.widget.Button;
import android.widget.TableRow;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import de.pskiwi.avrremote.EnableManager;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.core.AVRState;
import de.pskiwi.avrremote.core.IAVRState;
import de.pskiwi.avrremote.core.InData;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.display.IDisplay.Operations;
import de.pskiwi.avrremote.models.AVR4308;
import de.pskiwi.avrremote.models.AVRGeneric;
import de.pskiwi.avrremote.models.MCR603;
import de.pskiwi.avrremote.models.IAVRModel;
import de.pskiwi.avrremote.models.TestModelConfigurator;

/**
 * Was die Tuner-Anzeigen aus den Meldungen machen und was ihre Tasten
 * schicken. Für UKW ist die Folge eines echten AVR-3310 dabei; für DAB, HD
 * Radio, XM und Sirius gibt es keinen Mitschnitt, dort sind die Meldungen nach
 * dem zusammengesetzt, was {@link HDInfoParser} liest.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class TunerScreenTest {

	@Before
	public void fixDecimalSeparator() {
		Locale.setDefault(Locale.US);
	}

	@After
	public void restoreLocale() {
		Locale.setDefault(locale);
	}

	/** Die Antwort eines AVR-3310 auf TMAN?, siehe die Mitschnitte. */
	@Test
	public void fmShowsPresetFrequencyAndMode() {
		create(TunerDisplay.createFM(TestModelConfigurator.create(MODEL),
				sender));
		assertEquals(Arrays.asList("Preset : n/a", "", "Mode : n/a"), open());
		receive("TMANFM", "TPANA5", "TFAN009010", "TMANAUTO");
		assertEquals(Arrays.asList("Preset : A5", "FM : 90.10 MHz",
				"Mode : AUTO"), lines());
		assertEquals("FM/AM Tuner", status().getTitle());
		assertEquals("FM : 90.10 MHz", status().getPlayInfo());
	}

	@Test
	public void hdRadioShowsStationTitleAndSubchannel() {
		create(TunerDisplay.createHD(TestModelConfigurator.create(MODEL),
				sender));
		open();
		receive("TPHDA1", "TMHDAUTOHD", "TFHD009010", "HDST NAME WTST",
				"HDSIG LEV 6", "HDMLT CURRCH 1", "HDMLT CAST CH 3",
				"HDMODE DIGITAL", "HDPTY ROCK", "HDGENRE Pop",
				"HDTITLE Some Title", "HDARTIST Some Artist");
		assertEquals(Arrays.asList("Preset : A1 Mode : AUTOHD",
				"FM : 90.10 MHz M-Ch :  1/3", "Station : WTST",
				"Artist : Some Artist", "Title : Some Title", "Genre : Pop",
				"Type : ROCK", "Level :  6"), lines());
		assertEquals("HD Tuner DIGITAL", status().getTitle());
		assertEquals("WTST Some Artist Some Title", status().getPlayInfo());
	}

	@Test
	public void dabShowsStationAndSignal() {
		create(TunerDisplay.createDAB(TestModelConfigurator.create(MODEL),
				sender));
		open();
		receive("TPDAA2", "TMDAAUTO", "TFDA11C", "DAST NAME Test FM",
				"DACHANNEL 11C", "DASIGNAL 80", "DAPTY News",
				"DAGENRE Talk", "DAMODE DAB+");
		assertEquals(Arrays.asList("Preset : A2 Mode : AUTO", "DAB 11C 11C",
				"Station : Test FM", "Genre : Talk", "Type : News",
				"Level :  80"), lines());
		assertEquals("DAB Tuner DAB+", status().getTitle());

		receive("TFDACMP");
		assertEquals("end of a search is no frequency", "DAB 11C 11C", lines()
				.get(1));
	}

	@Test
	public void xmShowsChannelAndTitle() {
		create(TunerDisplay.createXM(TestModelConfigurator.create(MODEL),
				sender));
		open();
		receive("TPXMA3", "TMXMAUTO", "XMCHANNEL 12", "XMCH NAME Test",
				"XMXMID 1234", "XMARTIST Some Artist", "XMTITLE Some Title",
				"XMSIGNAL GOOD");
		assertEquals(Arrays.asList("Preset : A3 Mode : AUTO", " 12",
				"Channel : Test", "1234", "Artist : Some Artist",
				"Title : Some Title", "Signal : GOOD"), lines());
		assertEquals("XM Tuner", status().getTitle());
	}

	/** Bis 1.9.1 stand hier "null" statt des Kanals. */
	@Test
	public void siriusShowsTheChannelNumber() {
		create(TunerDisplay.createSirius(TestModelConfigurator.create(MODEL),
				sender));
		open();
		receive("TPSTA4", "TFST123", "TMSTAUTO", "STCH NAME Test",
				"STARTIST Some Artist", "STTITLE Some Title",
				"STSIGNAL GOOD");
		assertEquals(Arrays.asList("Preset : A4", "123", "Mode : AUTO",
				"Channel : Test", "Artist : Some Artist",
				"Title : Some Title", "Signal : GOOD"), lines());
		assertEquals("123", status().getPlayInfo());
		assertEquals("Sirius", status().getTitle());
	}

	/** Ein Gerät mit UKW und DAB an einem Eingang meldet, was gerade läuft. */
	@Test
	public void theCombinedTunerFollowsTheBand() {
		create(TunerDisplay.createFMDAB(TestModelConfigurator.create(MODEL),
				sender));
		open();
		sender.take();
		assertFalse("nothing to ask before the band is known", tuner
				.getStates().iterator().next().isAutoUpdate());

		receive("TMANFM", "TFAN009010", "TPANA5");
		assertEquals(queries("AN"), sender.take());
		assertEquals("FM/AM Tuner", status().getTitle());
		assertEquals(Arrays.asList("Preset : A5", "FM : 90.10 MHz",
				"Mode : FM"), lines());

		receive("TMDA");
		assertEquals(queries("DA"), sender.take());
		receive("TFDA11C");
		assertEquals("DAB Tuner", status().getTitle());
		assertEquals("DAB 11C", lines().get(1));
		ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(5));
		assertEquals("asked again, the receiver needs a while",
				queries("DA"), sender.take());

		receive("TMDA");
		assertEquals("same band", Collections.emptyList(), sender.take());
	}

	@Test
	public void openingAsksForEverything() {
		create(TunerDisplay.createHD(TestModelConfigurator.create(MODEL),
				sender));
		open();
		assertEquals(Arrays.asList("TFHD?", "TPHD?", "TMHD?", "HD?"),
				sender.take());
		for (IAVRState s : tuner.getStates()) {
			assertTrue(s.isAutoUpdate());
		}
		tuner.clearListener();
		for (IAVRState s : tuner.getStates()) {
			assertFalse(s.isAutoUpdate());
		}
	}

	@Test
	public void resetForgetsEverything() {
		create(TunerDisplay.createHD(TestModelConfigurator.create(MODEL),
				sender));
		receive("TPHDA1", "TMHDAUTO", "TFHD009010", "HDGENRE Pop");
		for (IAVRState s : tuner.getStates()) {
			assertTrue(s.getReceivePrefix(), s.isDefined());
			s.reset();
			assertFalse(s.getReceivePrefix(), s.isDefined());
		}
	}

	@Test
	public void theButtonsSendTheirCommands() {
		create(TunerDisplay.createFM(TestModelConfigurator.create(MODEL),
				sender));
		tuner.skipPlus();
		tuner.skipMinus();
		assertEquals(Arrays.asList("TFANUP", "TFANDOWN"), sender.take());
		tuner.pageDown();
		assertEquals("TPANUP", sender.take().get(0));
		tuner.pageUp();
		assertEquals("TPANDOWN", sender.take().get(0));
		tuner.reset();
		assertEquals(Arrays.asList("TMDA?", "TMAN?"), sender.take());
		assertFalse(tuner.getSupportedOperations().contains(Operations.Stop));
		assertTrue(tuner.getSupportedOperations().contains(Operations.Pause));
	}

	/** Die MCR603 meldet eine neue Frequenz nicht von selbst. */
	@Test
	public void someModelsAreAskedAfterASkip() {
		create(TunerDisplay.createFM(
				TestModelConfigurator.create(new MCR603()), sender));
		tuner.skipPlus();
		assertEquals(Arrays.asList("TFANUP", "TFAN?", "TMAN?", "TPAN?"),
				sender.take());
	}

	/** Der Tuner kann nicht anhalten, die Pause-Taste schaltet stumm. */
	@Test
	public void pauseMutes() {
		create(TunerDisplay.createFM(TestModelConfigurator.create(MODEL),
				sender));
		tuner.pause();
		assertEquals("no zone yet", Collections.emptyList(), sender.take());

		final AVRState state = new AVRState(sender, new EnableManager(r -> {
		}), Runnable::run, new DisplayManager(),
				TestModelConfigurator.create(MODEL));
		tuner.setActiveZoneState(state.getZone(Zone.Main));
		sender.take();
		tuner.pause();
		assertEquals("MUON", sender.take().get(0));
		state.received(new InData("MUON"));
		sender.take();
		tuner.pause();
		assertEquals("MUOFF", sender.take().get(0));
	}

	@Test
	public void thePresetButtonsRecallAndStore() {
		// der 4308 speichert mit einem anderen Kommando als die übrigen
		create(TunerDisplay.createFM(
				TestModelConfigurator.create(new AVR4308()), sender));
		final TableRow row = extendView();
		assertEquals(6, row.getChildCount());
		final Button third = (Button) row.getChildAt(2);
		assertEquals("A3", third.getText().toString());
		third.performClick();
		assertEquals(Collections.singletonList("TPANA3"), sender.take());
		third.performLongClick();
		assertEquals(Arrays.asList("TPANMEMORY", "TPANA3"), sender.take());
	}

	/** Nur so viele Tasten, wie der Sender Unterkanäle hat. */
	@Test
	public void theSubchannelButtonsFollowTheStation() {
		create(TunerDisplay.createHD(TestModelConfigurator.create(MODEL),
				sender));
		final TableRow row = extendView();
		open();
		sender.take();
		assertEquals("label and buttons", 6, row.getChildCount());
		for (int i = 1; i < 6; i++) {
			assertTrue(row.getChildAt(i).isEnabled());
		}
		receive("HDMLT CAST CH 1");
		assertTrue(row.getChildAt(1).isEnabled());
		assertTrue(row.getChildAt(2).isEnabled());
		assertFalse(row.getChildAt(3).isEnabled());
		row.getChildAt(2).performClick();
		assertEquals(Collections.singletonList("TFHDMC1"), sender.take());
	}

	private TableRow extendView() {
		final Activity activity = Robolectric.buildActivity(Activity.class)
				.setup().get();
		activity.setContentView(tuner.getLayoutResource());
		tuner.extendView(activity, new IStatusComponentHandler() {
			@Override
			public void addView(View v) {
			}

			@Override
			public void addView(View v, AtomicBoolean enable) {
			}
		});
		return activity.findViewById(R.id.mcast_layout);
	}

	private void create(TunerDisplay display) {
		tuner = display;
	}

	/** Die Anzeige aufmachen, zurück kommt ihr erster Stand. */
	private List<String> open() {
		tuner.setListener(screen);
		ShadowLooper.idleMainLooper();
		return lines();
	}

	/** Verteilt wie AVRState: an den State mit dem längsten passenden Prefix. */
	private void receive(String... messages) {
		for (String message : messages) {
			IAVRState match = null;
			for (IAVRState s : tuner.getStates()) {
				if (message.startsWith(s.getReceivePrefix())
						&& (match == null || s.getReceivePrefix().length() > match
								.getReceivePrefix().length())) {
					match = s;
				}
			}
			match.update(new InData(message.substring(match
					.getReceivePrefix().length())));
		}
		ShadowLooper.idleMainLooper();
	}

	private static List<String> queries(String prefix) {
		return Arrays.asList("TF" + prefix + "?", "TM" + prefix + "?", "TP"
				+ prefix + "?");
	}

	private List<String> lines() {
		return RecordingListener.lines(status());
	}

	private IDisplayStatus status() {
		return screen.getLast();
	}

	private static final IAVRModel MODEL = new AVRGeneric();

	private final Locale locale = Locale.getDefault();
	private final RecordingSender sender = new RecordingSender();
	private final RecordingListener screen = new RecordingListener();
	private TunerDisplay tuner;
}
