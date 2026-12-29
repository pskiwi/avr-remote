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

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowLooper;

import de.pskiwi.avrremote.core.IAVRState;
import de.pskiwi.avrremote.core.InData;
import de.pskiwi.avrremote.core.display.IDisplay.Operations;

/**
 * Die Anzeige des eingebauten Blu-ray-/CD-Spielers und seine Tasten. Die
 * Meldungen sind nach dem Aufbau zusammengesetzt, den {@link BDDisplay} liest,
 * nicht mitgeschnitten: Es gibt keine Aufzeichnung eines solchen Geräts.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class BDDisplayTest {

	@Test
	public void aStatusBecomesFourLines() {
		receive(status('C', '1', "0000007", '1', "010203"));
		assertEquals(Arrays.asList("Play", "Normal Play", "Track : 0000007",
				"Time : 01:02:03 Elapsed"), lines());
	}

	@Test
	public void everyDriveModeHasItsName() {
		final String codes = "ABCDEFGHIJ0134";
		final String[] names = { "No Disc", "Stop", "Play", "Pause",
				"Scan Play", "Slow Search Play", "Setup", "Playback Control",
				"DVD Resume Stop", "DVD Menu", "Stand-by", "Check CD",
				"Tray Open", "Tray Closing" };
		for (int i = 0; i < names.length; i++) {
			receive(status(codes.charAt(i), '1', "0000001", '1', "000000"));
			assertEquals(names[i], lines().get(0));
		}
	}

	@Test
	public void everyPlayModeHasItsName() {
		final String[] names = { "Normal Play", "Program", "Random Play",
				"Track Repeat", "Random Play & CD Repeat", "CD Repeat" };
		for (int i = 0; i < names.length; i++) {
			receive(status('C', (char) ('1' + i), "0000001", '1', "000000"));
			assertEquals(names[i], lines().get(1));
		}
	}

	@Test
	public void everyTimeModeHasItsName() {
		final String[] names = { "Elapsed", "Remain", "Total", "CD Remaining",
				"Chapter Elapsed", "Chapter Remain", "Title Elapsed",
				"Title Remain", "Track", "Track Remaining", "Group Elapsed",
				"Group Remain" };
		for (int i = 0; i < names.length; i++) {
			receive(status('C', '1', "0000001", (char) ('1' + i), "000000"));
			assertEquals("Time : 00:00:00 " + names[i], lines().get(3));
		}
	}

	/** Ein neueres Gerät darf Werte schicken, die hier niemand kennt. */
	@Test
	public void unknownCodesStayEmpty() {
		receive(status('Z', 'Z', "0000001", 'Z', "000000"));
		assertEquals(Arrays.asList("", "", "Track : 0000001",
				"Time : 00:00:00 "), lines());
	}

	@Test
	public void anythingElseIsShownAsItCame() {
		receive("NO DISC");
		assertEquals(Collections.singletonList("NO DISC"), lines());
	}

	@Test
	public void theScreenIsToldOnlyAboutChanges() {
		final RecordingListener screen = new RecordingListener();
		display.setListener(screen);
		assertEquals("current state on opening", 1, screen.getChanges());
		assertTrue(state().isAutoUpdate());

		final String playing = status('C', '1', "0000001", '1', "000001");
		assertTrue(state().update(new InData(playing)));
		assertFalse(state().update(new InData(playing + " ")));
		assertEquals(2, screen.getChanges());
		assertEquals("Play", screen.getLast().getDisplayLine(0).getLine());

		display.clearListener();
		receive(status('D', '1', "0000001", '1', "000001"));
		assertEquals(2, screen.getChanges());
		assertFalse(state().isAutoUpdate());
		assertEquals("Pause", lines().get(0));
	}

	/** Nach einem Verbindungsabbruch zählt dieselbe Meldung wieder als neu. */
	@Test
	public void resetForgetsTheLastMessage() {
		final String playing = status('C', '1', "0000001", '1', "000001");
		assertFalse(state().isDefined());
		receive(playing);
		assertTrue(state().isDefined());
		state().reset();
		assertFalse(state().isDefined());
		assertTrue(state().update(new InData(playing)));
	}

	@Test
	public void theButtonsSendTheirCommands() {
		display.play();
		display.pause();
		display.pageUp();
		display.pageDown();
		display.returnLevel();
		display.home();
		assertEquals(Arrays.asList("BDPLAY", "BDPAUSE", "BDMANUAL SEARCH +",
				"BDMANUAL SEARCH -", "BDRETURN", "BDTOP MENU"), sender.take());
	}

	/** Der neue Titel wird erst nach einer Sekunde abgefragt. */
	@Test
	public void skipAndStopAskForTheStatusLater() {
		checkAsksLater(display::skipPlus, "BDSKIP +");
		checkAsksLater(display::skipMinus, "BDSKIP -");
		checkAsksLater(display::stop, "BDSTOP");
		checkAsksLater(display::reset);
	}

	@Test
	public void onlyTheSearchIsMissing() {
		assertFalse(display.getSupportedOperations().contains(
				Operations.Search));
		assertEquals(Operations.values().length - 1, display
				.getSupportedOperations().size());
	}

	private void checkAsksLater(Runnable button, String... commands) {
		button.run();
		ShadowLooper.idleMainLooper();
		assertEquals(Arrays.asList(commands), sender.take());
		ShadowLooper.shadowMainLooper().idleFor(Duration.ofSeconds(1));
		assertEquals(Collections.singletonList("BDSTATUS?"), sender.take());
	}

	private static String status(char drive, char play, String track,
			char time, String clock) {
		return "xx2000" + drive + play + track + time + clock;
	}

	private void receive(String text) {
		state().update(new InData(text));
	}

	private List<String> lines() {
		return RecordingListener.lines(display.getDisplayStatus());
	}

	private IAVRState state() {
		return display.getState();
	}

	private final RecordingSender sender = new RecordingSender();
	private final BDDisplay display = new BDDisplay(sender);
}
