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
package de.pskiwi.avrremote.http;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.time.Duration;
import java.util.Arrays;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowSystemClock;

import de.pskiwi.avrremote.http.MediaRenderer.Result;

@RunWith(RobolectricTestRunner.class)
@Config(sdk = 35)
public final class MediaRendererTest {

	private UPnPReceiver receiver;
	private MediaRenderer renderer;

	@Before
	public void start() throws Exception {
		receiver = new UPnPReceiver();
		renderer = new MediaRenderer(receiver.getPort());
	}

	@After
	public void stop() throws Exception {
		receiver.close();
	}

	@Test
	public void pausesAndResumes() {
		assertEquals(Result.Done, toggle());
		assertEquals("PAUSED_PLAYBACK", receiver.state);
		assertTrue(receiver.lastCall, receiver.lastCall
				.contains("<InstanceID>0</InstanceID></u:Pause>"));
		assertEquals(Result.Done, toggle());
		assertEquals("PLAYING", receiver.state);
		assertTrue(receiver.lastCall, receiver.lastCall
				.contains("<InstanceID>0</InstanceID><Speed>1</Speed></u:Play>"));
		assertEquals(Arrays.asList("description", "GetTransportInfo", "Pause",
				"GetTransportInfo", "Play"), receiver.requests);
	}

	/** Maybe it plays from a source that is not reported here. */
	@Test
	public void leavesEveryOtherStateAlone() {
		for (String state : Arrays.asList("STOPPED", "NO_MEDIA_PRESENT",
				"TRANSITIONING")) {
			receiver.state = state;
			assertEquals(state, Result.NotPossible, toggle());
			assertEquals(state, receiver.state);
		}
		receiver.state = "PLAYING";
		assertEquals("asked every time", Result.Done, toggle());
	}

	@Test
	public void doesNotAskAReceiverWithoutItOnEveryTap() {
		final String description = receiver.description;
		receiver.description = null;
		assertEquals(Result.NotPossible, toggle());
		receiver.description = description;
		assertEquals(Result.NotPossible, toggle());
		assertEquals(1, receiver.requests.size());
		ShadowSystemClock.advanceBy(Duration.ofMinutes(11));
		assertEquals(Result.Done, toggle());
	}

	@Test
	public void survivesAReceiverThatDoesNotListen() throws Exception {
		receiver.close();
		assertEquals(Result.NotPossible, toggle());
	}

	@Test
	public void refusedIsNotLost() {
		receiver.refused = "Pause";
		assertEquals(Result.NotPossible, toggle());
		receiver.refused = null;
		ShadowSystemClock.advanceBy(Duration.ofSeconds(11));
		receiver.unanswered = "Pause";
		assertEquals(Result.Unknown, toggle());
	}

	/** For example a radio station that cannot be paused this way. */
	@Test
	public void triesTheOldWayWhenPauseHadNoEffect() {
		receiver.ignoring = true;
		assertEquals(Result.Done, toggle());
		assertEquals(Result.NotPossible, toggle());
		assertEquals(Result.Done, toggle());
		// later somebody else may have resumed it
		ShadowSystemClock.advanceBy(Duration.ofSeconds(11));
		assertEquals(Result.Done, toggle());
	}

	/** Otherwise one slow answer would bring Enter back for ten minutes. */
	@Test
	public void oneSlowAnswerIsForgiven() {
		assertEquals(Result.Done, toggle());
		receiver.silentFor = 3000;
		final long start = System.nanoTime();
		assertEquals(Result.NotPossible, toggle());
		final long millis = (System.nanoTime() - start) / 1000000;
		assertTrue("gave up after " + millis + " ms", millis < 2900);
		receiver.silentFor = 0;
		assertEquals(Result.Done, toggle());
	}

	@Test
	public void theAddressHasToBeOnTheReceiver() throws Exception {
		assertEquals("http://10.0.0.1:8080/AVTransport/ctrl",
				find(receiver.description));
		assertEquals("http://10.0.0.1:99/x", find(receiver.description.replace(
				"/AVTransport/ctrl", "http://10.0.0.1:99/x")));
		assertNull(find(receiver.description.replace("/AVTransport/ctrl",
				"http://example.org/x")));
		assertNull(find("Site or Page Not Found"));
	}

	private static String find(String description) throws Exception {
		return MediaRenderer.findControlURL(
				"http://10.0.0.1:8080/description.xml", description);
	}

	private Result toggle() {
		return renderer.togglePause("127.0.0.1");
	}
}
