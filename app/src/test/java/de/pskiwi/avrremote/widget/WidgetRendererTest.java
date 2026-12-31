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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Intent;
import android.media.AudioManager;
import android.os.Build;
import android.preference.PreferenceManager;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.android.controller.ServiceController;
import org.robolectric.annotation.Config;
import org.robolectric.annotation.GraphicsMode;
import org.robolectric.shadows.ShadowLooper;

import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRRemote;
import de.pskiwi.avrremote.KeyStyle;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.core.Zone;

/**
 * Builds the widget the way a launcher does: RemoteViews refuses views and
 * methods that are not allowed there only when they are applied.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 }, qualifiers = "en-rGB")
public final class WidgetRendererTest {

	private static final List<MediaKey> NO_MEDIA = Arrays.asList(null, null,
			null);

	private final AVRApplication app = (AVRApplication) RuntimeEnvironment
			.getApplication();

	@Test
	public void everyStateInEveryStyleAndSizeCanBeApplied() {
		for (WidgetStatus status : WidgetStatus.values()) {
			for (KeyStyle style : KeyStyle.values()) {
				for (WidgetSize size : WidgetSize.values()) {
					for (boolean on : new boolean[] { false, true }) {
						final View view = apply(content(status, true, on,
								style), size);
						if (size.hasVolumeKeys) {
							assertEquals(on || !status.isLive(), view
									.findViewById(R.id.widgetVolumeUp)
									.isEnabled());
						}
						final View mute = view.findViewById(R.id.widgetMute);
						assertEquals(size.hasMute, mute != null
								&& mute.getVisibility() == View.VISIBLE);
						assertEquals(on && style != KeyStyle.Classic ? View.VISIBLE
								: View.GONE,
								view.findViewById(R.id.widgetPowerRing)
										.getVisibility());
					}
				}
			}
		}
	}

	@Test
	public void showsTheAgeOfTheValueOnlyWhenNotConnected() {
		final View rest = apply(content(WidgetStatus.Disconnected, true, true,
				KeyStyle.Flat), true);
		assertEquals("-38.0 dB", text(rest, R.id.widgetValue));
		assertEquals(View.VISIBLE, rest.findViewById(R.id.widgetTime)
				.getVisibility());
		// at rest is no fault
		assertEquals("AVR-3310", text(rest, R.id.widgetStatusText));
		assertEquals(View.GONE, rest.findViewById(R.id.widgetStatusDot)
				.getVisibility());

		final View live = apply(new WidgetContent(WidgetStatus.Connected,
				"AVR-3310", Zone.Main, null, true, true, false, "-38.0 dB", input, 0,
				Arrays.asList("F1", "F2", "F3"), Arrays.asList(false, false,
						false), NO_MEDIA, EnumSet.of(MediaKey.Next), false, KeyStyle.Flat), true);
		assertEquals(View.GONE, live.findViewById(R.id.widgetTime)
				.getVisibility());
		assertEquals("AVR-3310 \u00B7 connected",
				text(live, R.id.widgetStatusText));
		assertEquals(View.VISIBLE, live.findViewById(R.id.widgetStatusDot)
				.getVisibility());
		assertEquals(app.getColor(R.color.textPrimary),
				((TextView) live.findViewById(R.id.widgetValue))
						.getCurrentTextColor());
	}

	/** The small one has no status line. */
	@Test
	public void theSmallOneTellsAFailureInsteadOfTheAge() {
		assertEquals("In use", text(apply(content(WidgetStatus.Busy, true,
				true, KeyStyle.Flat), false), R.id.widgetTime));
		assertFalse("In use".equals(text(apply(content(WidgetStatus.Busy,
				true, true, KeyStyle.Flat), true), R.id.widgetTime)));
	}

	@Test
	public void switchedOffShowsOffAndUnassignedKeysAreGrey() {
		final View view = apply(content(WidgetStatus.Disconnected, true,
				false, KeyStyle.Flat), true);
		assertEquals("Off", text(view, R.id.widgetValue));
		// maybe somebody has switched it on since
		assertTrue(view.findViewById(R.id.widgetMute).isEnabled());
		assertTrue(view.findViewById(R.id.widgetPower).isEnabled());
		assertEquals("Film", text(view, R.id.widgetKey1));
		assertTrue(view.findViewById(R.id.widgetKey1).isEnabled());
		assertEquals("F2", text(view, R.id.widgetKey2));
		assertFalse(view.findViewById(R.id.widgetKey2).isEnabled());
	}

	@Test
	public void anotherZoneIsNamed() {
		final WidgetContent rest = zone2(WidgetStatus.Disconnected, 1798571640000L);
		assertEquals("AVR-3310 \u00B7 Zone 2",
				text(apply(rest, true), R.id.widgetStatusText));
		// no status line there
		assertTrue(text(apply(rest, false), R.id.widgetTime).startsWith(
				"Zone 2 \u00B7 "));
		final WidgetContent live = zone2(WidgetStatus.Connected, 0);
		assertEquals("Zone 2 \u00B7 connected",
				text(apply(live, true), R.id.widgetStatusText));
		assertEquals("", text(apply(live, true), R.id.widgetTime));
		assertEquals("Zone 2", text(apply(live, false), R.id.widgetTime));
	}

	private WidgetContent zone2(WidgetStatus status, long time) {
		return new WidgetContent(status, "AVR-3310", Zone.Z2, "Zone 2", true, true,
				false, "-38.0 dB", input, time, Arrays.asList("A", "B", "C"),
				Arrays.asList(true, true, true), NO_MEDIA, EnumSet.of(MediaKey.Next), false, KeyStyle.Flat);
	}

	/** Empty where a test is not about it. */
	private String input = "";

	@Test
	public void showsTheCurrentInput() {
		input = "Chrome";
		final WidgetContent live = zone2(WidgetStatus.Connected, 0);
		final WidgetContent rest = zone2(WidgetStatus.Disconnected,
				1798571640000L);
		assertEquals("Zone 2\nChrome", text(apply(live,
				WidgetSize.CompactTall), R.id.widgetTime));
		assertEquals("Zone 2 \u00B7 Chrome", text(apply(live,
				WidgetSize.Compact), R.id.widgetTime));
		assertEquals("Zone 2 \u00B7 Chrome", text(apply(live, true),
				R.id.widgetStatusText));
		assertEquals("Zone 2 \u00B7 Chrome, connected", apply(live, true)
				.findViewById(R.id.widgetStatusText).getContentDescription()
				.toString());
		assertTrue(text(apply(rest, WidgetSize.CompactTall), R.id.widgetTime)
				.startsWith("Zone 2 \u00B7 Chrome\n"));
		assertFalse("no room", text(apply(rest, WidgetSize.Compact),
				R.id.widgetTime).contains("Chrome"));
		assertFalse("what is wrong counts more", text(apply(zone2(
				WidgetStatus.NoAnswer, 0), WidgetSize.CompactTall),
				R.id.widgetTime).contains("Chrome"));

		input = "Media Player links";
		assertTrue(text(apply(zone2(WidgetStatus.Disconnected, 1798571640000L),
				WidgetSize.CompactTall), R.id.widgetTime).startsWith(
				"Zone 2 \u00B7 Media Play\u2026\n"));
	}

	/** It would look as if it was still playing. */
	@Test
	public void noInputWhileSwitchedOff() {
		input = "Chrome";
		final WidgetContent off = content(WidgetStatus.Connected, true, false,
				KeyStyle.Flat);
		assertEquals("AVR-3310 \u00B7 connected", text(apply(off, true),
				R.id.widgetStatusText));
		assertFalse(text(apply(off, WidgetSize.CompactTall), R.id.widgetTime)
				.contains("Chrome"));
	}

	@Test
	public void theAgeAlwaysContainsTheDate() {
		final long time = new java.util.GregorianCalendar(2026, 11, 29, 20, 14)
				.getTimeInMillis();
		final String text = WidgetRenderer.formatTime(app, time);
		assertTrue(text, text.contains("29") && text.contains("12")
				&& text.contains("14"));
		RuntimeEnvironment.setQualifiers("de-rDE");
		android.provider.Settings.System.putString(app.getContentResolver(),
				android.provider.Settings.System.TIME_12_24, "24");
		// the simulated Android 7 has no patterns for the languages
		if (Build.VERSION.SDK_INT > 24) {
			assertEquals("29.12., 20:14", WidgetRenderer.formatTime(app, time));
		}
		assertEquals(Locale.GERMANY, app.getResources().getConfiguration()
				.getLocales().get(0));
	}

	/** Two equal PendingIntents would make one key do the work of another. */
	@Test
	public void everyKeyHasItsOwnIntent() {
		for (WidgetAction a : WidgetAction.values()) {
			assertEquals(a, WidgetAction.fromIntentAction(a.toIntentAction()));
			for (WidgetAction b : WidgetAction.values()) {
				assertEquals(a == b, WidgetService.createIntent(app, a, 1)
						.equals(WidgetService.createIntent(app, b, 1)));
			}
		}
		// another widget may be for another zone
		assertNotEquals(WidgetService.createIntent(app, WidgetAction.Power, 1),
				WidgetService.createIntent(app, WidgetAction.Power, 2));
		assertNull(WidgetAction.fromIntentAction(null));
		assertEquals(0, WidgetAction.Key1.getKeyIndex());
		assertEquals(2, WidgetAction.Key3.getKeyIndex());
		assertEquals(-1, WidgetAction.VolumeDown.getKeyIndex());
		assertEquals(-1, WidgetAction.Power.getKeyIndex());
	}

	@Test
	public void drawsAWidgetThatWasAdded() {
		final AppWidgetManager manager = AppWidgetManager.getInstance(app);
		final int id = Shadows.shadowOf(manager).createWidget(
				WidgetProvider.class, R.layout.widget_large);
		new WidgetProvider().onUpdate(app, manager, new int[] { id });
		final View view = Shadows.shadowOf(manager).getViewFor(id);
		assertNotNull(view.findViewById(R.id.widgetValue));
	}

	@Test
	public void theSmallWidgetHasOneKey() {
		for (WidgetSize size : WidgetSize.of(true)) {
			final View view = apply(zone2(WidgetStatus.Connected, 0), size);
			assertEquals("A", text(view, R.id.widgetKey1));
			assertNull(view.findViewById(R.id.widgetKey2));
			assertEquals("Zone 2", text(view, R.id.widgetTime));
		}
		assertTrue(text(apply(zone2(WidgetStatus.Disconnected, 1798571640000L),
				WidgetSize.CompactTall), R.id.widgetTime).startsWith("Zone 2\n"));
		assertEquals("In use", text(apply(content(WidgetStatus.Busy, true,
				true, KeyStyle.Flat), WidgetSize.Compact), R.id.widgetTime));
	}

	@Test
	public void onlyAFailureHasARedEdge() {
		for (WidgetStatus status : WidgetStatus.values()) {
			for (WidgetSize size : WidgetSize.values()) {
				final int background = Shadows.shadowOf(apply(content(status,
						true, true, KeyStyle.Flat), size).findViewById(
						android.R.id.background).getBackground())
						.getCreatedFromResId();
				assertEquals(status == WidgetStatus.Busy
						|| status == WidgetStatus.NoAnswer
						|| status == WidgetStatus.OtherNetwork
								? R.drawable.widget_background_failed
								: R.drawable.widget_background, background);
			}
		}
	}

	/** The launcher then applies the new one to the same views. */
	@Test
	public void pulledWiderItGetsMuteBack() {
		final WidgetContent content = zone2(WidgetStatus.Connected, 0);
		final View view = apply(content, WidgetSize.CompactNarrow);
		final View mute = view.findViewById(R.id.widgetMute);
		assertEquals(View.GONE, mute.getVisibility());
		WidgetRenderer.create(app, 1, content, WidgetSize.CompactTall).reapply(
				app, view);
		assertEquals(View.VISIBLE, mute.getVisibility());
	}

	@Test
	public void theSpaceDecidesOnTheArrangement() {
		assertEquals(WidgetSize.CompactTall, WidgetSize.find(true, 175, 190));
		assertEquals(WidgetSize.CompactLow, WidgetSize.find(true, 150, 110));
		assertEquals(WidgetSize.Compact, WidgetSize.find(true, 120, 110));
		assertEquals(WidgetSize.CompactWiderTall, WidgetSize.find(true, 270, 190));
		assertEquals(WidgetSize.CompactWide, WidgetSize.find(true, 220, 130));
		assertEquals(WidgetSize.CompactWider, WidgetSize.find(true, 270, 130));
		assertEquals("a Pixel 8", WidgetSize.CompactWideTall, WidgetSize.find(
				true, 218, 205));
		assertEquals(WidgetSize.CompactWiderTall, WidgetSize.find(true, 400,
				200));
		assertEquals(WidgetSize.CompactTall, WidgetSize.find(true, 175, 290));
		assertEquals(WidgetSize.CompactNarrow, WidgetSize.find(true, 125, 190));
		assertEquals(WidgetSize.CompactTall, WidgetSize.find(true, 148, 194));
		assertEquals(WidgetSize.CompactWideTall, WidgetSize.find(true, 222, 194));
		assertEquals(WidgetSize.Compact, WidgetSize.find(true, 90, 30));
		assertEquals(WidgetSize.LargeWide, WidgetSize.find(false, 364, 190));
		assertEquals(WidgetSize.Large, WidgetSize.find(false, 250, 190));
		assertEquals(WidgetSize.SmallWide, WidgetSize.find(false, 364, 80));
		assertEquals(WidgetSize.Small, WidgetSize.find(false, 250, 80));
	}

	@Test
	public void refreshesWhereThereIsRoomAndAReceiver() {
		final WidgetContent rest = content(WidgetStatus.Disconnected, true,
				true, KeyStyle.Flat);
		for (WidgetSize size : WidgetSize.values()) {
			final View view = apply(rest, size);
			assertEquals(size.name(), size.refresh == WidgetSize.Refresh.Top,
					isVisible(view, R.id.widgetRefresh));
			assertEquals(size.name(), size.refresh == WidgetSize.Refresh.Below,
					isVisible(view, R.id.widgetRefreshBelow));
		}
		assertEquals(View.GONE, apply(content(WidgetStatus.Setup, true, true,
				KeyStyle.Flat), WidgetSize.CompactTall).findViewById(
				R.id.widgetRefresh).getVisibility());

		// the launcher keeps the view when it is resized
		final View view = apply(rest, WidgetSize.CompactTall);
		assertTrue(view.findViewById(R.id.widgetValue).getPaddingRight() > 0);
		WidgetRenderer.create(app, 1, rest, WidgetSize.CompactNarrow).reapply(
				app, view);
		assertEquals(View.GONE, view.findViewById(R.id.widgetRefresh)
				.getVisibility());
		assertEquals(0, view.findViewById(R.id.widgetValue).getPaddingRight());

		final View large = apply(rest, WidgetSize.Large);
		for (WidgetSize size : new WidgetSize[] { WidgetSize.LargeWide,
				WidgetSize.Large }) {
			WidgetRenderer.create(app, 1, rest, size).reapply(app, large);
			final boolean top = size == WidgetSize.LargeWide;
			assertEquals(top, isVisible(large, R.id.widgetRefresh));
			assertEquals(!top, isVisible(large, R.id.widgetRefreshBelow));
		}

		assertRefreshes(apply(rest, WidgetSize.CompactTall).findViewById(
				R.id.widgetRefresh));
		assertRefreshes(large.findViewById(R.id.widgetRefreshBelow));
	}

	/** The launcher shows the plain layouts until the first drawing. */
	@Test
	public void theLayoutsHaveOneRefreshKey() {
		for (WidgetSize size : WidgetSize.values()) {
			final View view = LayoutInflater.from(app).inflate(size.layout, null);
			assertTrue(size.name(), view.findViewById(R.id.widgetRefreshBelow)
					== null || !isVisible(view, R.id.widgetRefreshBelow));
		}
	}

	private void assertRefreshes(View key) {
		key.performClick();
		ShadowLooper.idleMainLooper();
		assertEquals(WidgetAction.Refresh.toIntentAction(), Shadows.shadowOf(
				app).getNextStartedService().getAction());
	}

	/** Two columns, where the key shares its row with another one. */
	@Test
	@GraphicsMode(GraphicsMode.Mode.NATIVE)
	@Config(sdk = 35, qualifiers = "w1280dp-h800dp-xlarge-land-xhdpi")
	public void theInputFitsItsKeyOnATablet() {
		for (EnumSet<MediaKey> keys : Arrays.asList(EnumSet.of(MediaKey.Next),
				EnumSet.allOf(MediaKey.class))) {
			final View view = apply(new WidgetContent(WidgetStatus.Connected,
					"AVR-3310", Zone.Z2, "Zone 2", true, true, false,
					"-45.0 dB", input, 0, Arrays.asList("Chrome", "F2", "F3"),
					Arrays.asList(true, true, true), Arrays.asList(null, null,
							null), keys, false, KeyStyle.Flat),
					WidgetSize.CompactTall);
			view.measure(View.MeasureSpec.makeMeasureSpec(148 * 2,
					View.MeasureSpec.EXACTLY), View.MeasureSpec
					.makeMeasureSpec(194 * 2, View.MeasureSpec.EXACTLY));
			view.layout(0, 0, 148 * 2, 194 * 2);
			final TextView key = view.findViewById(R.id.widgetKey1);
			assertEquals(keys + ", " + key.getWidth(), 0, key.getLayout()
					.getEllipsisCount(0));
		}
	}

	/** Also without a receiver, where all other keys open the app. */
	@Test
	public void theNextTitleGoesToTheMusicApp() throws Exception {
		final View view = apply(new WidgetContent(WidgetStatus.Setup,
				"AVR-3310", Zone.Main, null, false, false, false, "--", input, 0,
				Arrays.asList("Next", "F2", "F3"), Arrays.asList(true, true,
						true), Arrays.asList(MediaKey.Next, null, null),
				EnumSet.of(MediaKey.Next), false, KeyStyle.Flat),
				WidgetSize.CompactTall);
		view.findViewById(R.id.widgetKey1).performClick();
		view.findViewById(R.id.widgetMusicKey).performClick();
		ShadowLooper.idleMainLooper();
		final Intent sent = Shadows.shadowOf(MediaKey.Next.createIntent(app,
				1))
				.getSavedIntent();
		assertEquals("one for each of the two keys", 2, Shadows.shadowOf(app)
				.getBroadcastIntents().stream().filter(sent::filterEquals)
				.count());
		assertNull("no service", Shadows.shadowOf(app)
				.getNextStartedService());

		Shadows.shadowOf(app.getSystemService(AudioManager.class))
				.clearDispatchedMediaKeyEvents();
		new WidgetProvider().onReceive(app, sent);
		final List<KeyEvent> events = Shadows.shadowOf(
				app.getSystemService(AudioManager.class))
				.getDispatchedMediaKeyEvents();
		assertEquals(2, events.size());
		assertEquals(KeyEvent.ACTION_DOWN, events.get(0).getAction());
		assertEquals(KeyEvent.ACTION_UP, events.get(1).getAction());
		assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, events.get(1).getKeyCode());
	}

	@Test
	public void severalMusicKeysGetARowWhereThereIsRoom() {
		final WidgetContent all = music(EnumSet.allOf(MediaKey.class));
		assertMusic(apply(all, WidgetSize.CompactTall), true, true, true);
		assertMusic(apply(all, WidgetSize.CompactWideTall), true, true, true);
		assertMusic(apply(music(EnumSet.of(MediaKey.PlayPause, MediaKey.Next)),
				WidgetSize.CompactTall), false, true, true);

		assertSingle(apply(music(EnumSet.of(MediaKey.PlayPause)),
				WidgetSize.CompactWideTall), R.string.WidgetPlayPause);
		assertSingle(apply(all, WidgetSize.Compact), R.string.WidgetNextTitle);
		assertSingle(apply(all, WidgetSize.CompactWide),
				R.string.WidgetNextTitle);
		assertFalse(isVisible(apply(all, WidgetSize.CompactNarrow),
				R.id.widgetMusicKey));
		assertFalse(isVisible(apply(music(EnumSet.noneOf(MediaKey.class)),
				WidgetSize.CompactTall), R.id.widgetMusicKey));
	}

	@Test
	public void everyMusicKeySendsItsOwn() {
		final View view = apply(music(EnumSet.allOf(MediaKey.class)),
				WidgetSize.CompactTall);
		final int[] ids = { R.id.widgetPrevious, R.id.widgetPlayPause,
				R.id.widgetNext };
		final int[] codes = { KeyEvent.KEYCODE_MEDIA_PREVIOUS,
				KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_MEDIA_NEXT };
		for (int i = 0; i < ids.length; i++) {
			Shadows.shadowOf(app).clearBroadcastIntents();
			view.findViewById(ids[i]).performClick();
			ShadowLooper.idleMainLooper();
			final List<Intent> sent = Shadows.shadowOf(app)
					.getBroadcastIntents();
			assertEquals(1, sent.size());
			Shadows.shadowOf(app.getSystemService(AudioManager.class))
					.clearDispatchedMediaKeyEvents();
			new WidgetProvider().onReceive(app, sent.get(0));
			assertEquals(codes[i], Shadows.shadowOf(
					app.getSystemService(AudioManager.class))
					.getDispatchedMediaKeyEvents().get(0).getKeyCode());
		}
	}

	/** Otherwise it has to work without a connection. */
	@Test
	public void theMusicKeysAreForAReceiverThatPlaysItself() {
		final View view = apply(music(EnumSet.allOf(MediaKey.class), true),
				WidgetSize.CompactTall);
		view.findViewById(R.id.widgetPlayPause).performClick();
		ShadowLooper.idleMainLooper();
		assertEquals(WidgetAction.PlayPause, WidgetAction.fromIntentAction(
				Shadows.shadowOf(app).getNextStartedService().getAction()));
	}

	private WidgetContent music(Set<MediaKey> music) {
		return music(music, false);
	}

	private WidgetContent music(Set<MediaKey> music,
			boolean receiverPlays) {
		return new WidgetContent(WidgetStatus.Connected, "AVR-3310", Zone.Z2,
				"Zone 2", true, true, false, "-38.0 dB", input, 0, Arrays.asList("A",
						"B", "C"), Arrays.asList(true, true, true), NO_MEDIA,
				music, receiverPlays, KeyStyle.Flat);
	}

	private void assertSingle(View view, int name) {
		assertTrue(isVisible(view, R.id.widgetMusicKey));
		assertEquals(app.getString(name), view.findViewById(
				R.id.widgetMusicKey).getContentDescription());
	}

	private static void assertMusic(View view, boolean previous,
			boolean playPause, boolean next) {
		assertEquals(previous, isVisible(view, R.id.widgetPrevious));
		assertEquals(playPause, isVisible(view, R.id.widgetPlayPause));
		assertEquals(next, isVisible(view, R.id.widgetNext));
	}

	private static boolean isVisible(View view, int id) {
		View found = view.findViewById(id);
		// isShown() wants a window
		while (found != null && found != view
				&& found.getVisibility() == View.VISIBLE) {
			found = (View) found.getParent();
		}
		return found == view;
	}

	/** Without a receiver there is nothing to do, not even for a moment. */
	@Test
	public void theServiceEndsAtOnceWithoutAReceiver() {
		final ServiceController<WidgetService> controller = startService();
		assertTrue(Shadows.shadowOf(controller.get()).isStoppedBySelf());
		assertTrue(Shadows.shadowOf(controller.get())
				.isForegroundStopped());
		controller.destroy();
	}

	@Test
	public void theServiceKeepsTheConnectionInUseUntilItEnds() {
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putString("avrip", "127.0.0.1:1:1")
				// or the round fails before the first look at the service
				.putBoolean("AVRUseMobileNetwork", true).commit();
		app.getModelConfigurator().update();
		final ServiceController<WidgetService> controller = startService();
		assertNotNull(Shadows.shadowOf(controller.get())
				.getLastForegroundNotification());
		assertFalse(Shadows.shadowOf(controller.get()).isStoppedBySelf());
		assertTrue(app.getActiveHandler().isInUse());
		if (Build.VERSION.SDK_INT > 24) {
			controller.get().onTimeout(1, 0);
			assertTrue(Shadows.shadowOf(controller.get()).isStoppedBySelf());
		} else {
			controller.destroy();
		}
		assertFalse(app.getActiveHandler().isInUse());
	}

	private ServiceController<WidgetService> startService() {
		return Robolectric
				.buildService(WidgetService.class,
						new Intent(app, WidgetService.class)
								.setAction(WidgetAction.Power.toIntentAction()))
				.create().startCommand(0, 1);
	}

	@Test
	public void theStatusOpensTheAppInItsZone() {
		showAVR3310();
		final Intent zone2 = open(Zone.Z2);
		assertTrue("not the one of the icon", zone2.filterEquals(new Intent(
				Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
				.setClass(app, AVRRemote.class)));
		final Intent main = open(Zone.Main);

		final ActivityController<AVRRemote> started = Robolectric
				.buildActivity(AVRRemote.class, zone2).setup();
		assertEquals(1, tab(started));
		started.newIntent(main);
		assertEquals("already open", 0, tab(started));
		started.newIntent(open(Zone.Z3));
		assertEquals(2, tab(started));

		started.newIntent(open(null));
		assertEquals("the notification moves nothing", 2, tab(started));
		started.newIntent(open(Zone.Z4));
		assertEquals("no such zone", 2, tab(started));
	}

	@Test
	public void rotatingKeepsTheZoneChosenLater() {
		showAVR3310();
		final ActivityController<AVRRemote> started = Robolectric
				.buildActivity(AVRRemote.class, open(Zone.Z2)).setup();
		started.get().getTabHost().setCurrentTab(2);
		assertEquals(2, tab(started.recreate()));
	}

	private void showAVR3310() {
		PreferenceManager.getDefaultSharedPreferences(app).edit().putBoolean(
				"AVRLookChosen", true).putString("AVRModel", "AVR-3310").commit();
		app.reconfigure();
		assertEquals(3, app.getModelConfigurator().getZoneCount());
	}

	private Intent open(Zone zone) {
		final PendingIntent pending = WidgetRenderer.createAppIntent(app, zone);
		assertEquals("one for each zone", pending, WidgetRenderer
				.createAppIntent(app, zone));
		return Shadows.shadowOf(pending).getSavedIntent();
	}

	private static int tab(ActivityController<AVRRemote> controller) {
		return controller.get().getTabHost().getCurrentTab();
	}

	private View apply(WidgetContent content, boolean large) {
		return apply(content, large ? WidgetSize.Large : WidgetSize.Small);
	}

	private View apply(WidgetContent content, WidgetSize size) {
		return WidgetRenderer.create(app, 1, content, size).apply(app,
				new FrameLayout(app));
	}

	private static String text(View view, int id) {
		return ((TextView) view.findViewById(id)).getText().toString();
	}

	private WidgetContent content(WidgetStatus status,
			boolean powerKnown, boolean power, KeyStyle style) {
		return new WidgetContent(status, "AVR-3310", Zone.Main, null, powerKnown, power,
				false, "-38.0 dB", input, 1798571640000L, Arrays.asList("Film",
						"F2", "Radio"), Arrays.asList(true, false, true), NO_MEDIA, EnumSet.of(MediaKey.Next), false, style);
	}
}
