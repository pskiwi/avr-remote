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

import java.util.Arrays;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.stream.IntStream;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.RelativeSizeSpan;
import android.util.SizeF;
import android.view.View;
import android.widget.RemoteViews;
import de.pskiwi.avrremote.AVRRemote;
import de.pskiwi.avrremote.KeyStyle;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.widget.WidgetSize.Refresh;

/** Draws a {@link WidgetContent} in one of the arrangements of {@link WidgetSize}. */
final class WidgetRenderer {

	private WidgetRenderer() {
	}

	/** The widgets on the home screen. */
	static int[] getIds(Context ctx) {
		// null on devices without widgets
		final AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
		if (manager != null) {
			try {
				return IntStream.concat(Arrays.stream(manager
						.getAppWidgetIds(new ComponentName(ctx,
								WidgetProvider.class))), Arrays.stream(manager
						.getAppWidgetIds(new ComponentName(ctx,
								SmallWidgetProvider.class)))).toArray();
			} catch (RuntimeException x) {
				// the other side is a system service, that must not stop the app
				Logger.error("widget: no ids", x);
			}
		}
		return new int[0];
	}

	/** Whether it is the small widget with a single key. */
	static boolean isCompact(AppWidgetManager manager, int id) {
		final AppWidgetProviderInfo info = manager.getAppWidgetInfo(id);
		return info != null && SmallWidgetProvider.class.getName().equals(
				info.provider.getClassName());
	}

	static void show(Context ctx, int id, WidgetContent content) {
		final AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
		try {
			manager.updateAppWidget(id,
					create(ctx, id, content, isCompact(manager,
							id), manager.getAppWidgetOptions(id)));
		} catch (RuntimeException x) {
			// the other side is the launcher, that must not stop the app
			Logger.error("widget: update failed", x);
		}
	}

	private static RemoteViews create(Context ctx, int id,
			WidgetContent content, boolean compact, Bundle options) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			final Map<SizeF, RemoteViews> sizes = new HashMap<SizeF, RemoteViews>();
			for (WidgetSize size : WidgetSize.of(compact)) {
				sizes.put(new SizeF(size.minWidth, size.minHeight),
						create(ctx, id, content, size));
			}
			return new RemoteViews(sizes);
		}
		// The launcher reports both orientations at once: the lower height and
		// the greater width are those in landscape
		return new RemoteViews(create(ctx, id, content, find(compact, options,
				AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH,
				AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)), create(ctx,
				id, content, find(compact, options,
						AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH,
						AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)));
	}

	private static WidgetSize find(boolean compact, Bundle options,
			String width, String height) {
		// not reported yet: the size it is added in
		return WidgetSize.find(compact, options.getInt(width, compact ? 110
				: 250), options.getInt(height, 180));
	}

	static RemoteViews create(Context ctx, int widgetId, WidgetContent c,
			WidgetSize size) {
		final RemoteViews views = new RemoteViews(ctx.getPackageName(),
				size.getLayout(hasMusicRow(c.music, size)));
		final KeyIntents intents = new KeyIntents(ctx, views, widgetId,
				createAppIntent(ctx, c.zone), c.status.isUnusable());
		final boolean live = c.status.isLive();

		setStyle(views, c.keyStyle, size, ctx.getResources()
				.getDimensionPixelSize(R.dimen.widget_key_padding));
		setBackground(views, android.R.id.background, c.status.isFailure()
				? R.drawable.widget_background_failed
				: R.drawable.widget_background);
		showPower(ctx, views, c);
		// An old "off" may be wrong by now, a tap then finds out
		final boolean enabled = !live || !c.isOff();
		if (size.hasMute) {
			views.setImageViewResource(R.id.widgetMute,
					c.mute && !c.isOff() ? R.drawable.volume_muted
							: R.drawable.volume_mute);
			views.setBoolean(R.id.widgetMute, "setEnabled", enabled);
			intents.set(R.id.widgetMute, WidgetAction.Mute);
			// the launcher keeps the view when only the size has changed
			views.setViewVisibility(R.id.widgetMute, View.VISIBLE);
		} else {
			// CompactNarrow shares its layout with a wider one
			views.setViewVisibility(R.id.widgetMute, View.GONE);
		}
		if (size.hasVolumeKeys) {
			for (int id : new int[] { R.id.widgetVolume,
					R.id.widgetVolumeDown, R.id.widgetVolumeUp }) {
				views.setBoolean(id, "setEnabled", enabled);
			}
			intents.set(R.id.widgetVolumeUp, WidgetAction.VolumeUp);
			intents.set(R.id.widgetVolumeDown, WidgetAction.VolumeDown);
		}

		views.setTextViewText(R.id.widgetValue,
				c.isOff() ? ctx.getString(R.string.WidgetOff)
						: unitSmall(c.volume));
		views.setTextColor(R.id.widgetValue, ctx.getColor(live
				? R.color.textPrimary : R.color.textSecondary));
		final String below = getTextBelowValue(ctx, c, size);
		views.setTextViewText(R.id.widgetTime, below);
		views.setViewVisibility(R.id.widgetTime,
				below.isEmpty() ? View.GONE : View.VISIBLE);

		intents.set(R.id.widgetPower, WidgetAction.Power);
		// Without a receiver there is nothing to ask for. Always set, as for
		// mute; not all layouts have both.
		final Refresh place = c.status.isUnusable() ? Refresh.None
				: size.refresh;
		views.setViewVisibility(R.id.widgetRefresh, place == Refresh.Top
				? View.VISIBLE : View.GONE);
		views.setViewVisibility(R.id.widgetRefreshBelow,
				place == Refresh.Below ? View.VISIBLE : View.GONE);
		if (size.isRefreshBesideValue()) {
			views.setViewPadding(R.id.widgetValue, 0, 0, place == Refresh.Top ? ctx
					.getResources().getDimensionPixelSize(
							R.dimen.widget_refresh_width) : 0, 0);
		}
		intents.set(R.id.widgetRefresh, WidgetAction.Refresh);
		intents.set(R.id.widgetRefreshBelow, WidgetAction.Refresh);
		final PendingIntent app = createAppIntent(ctx, c.zone);
		views.setOnClickPendingIntent(R.id.widgetValueArea, app);

		for (int i = 0; i < size.keys; i++) {
			views.setTextViewText(KEY_IDS[i], c.keys.get(i));
			views.setBoolean(KEY_IDS[i], "setEnabled", c.usable.get(i));
			final MediaKey media = c.mediaKeys.get(i);
			if (media != null) {
				views.setOnClickPendingIntent(KEY_IDS[i], createIntent(ctx,
						media, widgetId, c));
			} else {
				intents.set(KEY_IDS[i], KEY_ACTIONS[i]);
			}
			views.setContentDescription(KEY_IDS[i], media != null ? ctx
					.getString(media.name) : c.keys.get(i));
		}
		showMusicKeys(ctx, views, widgetId, c, size);
		if (size.hasStatusLine()) {
			final String status = getStatusLine(ctx, c);
			views.setTextViewText(R.id.widgetStatusText, status);
			// the dot is not read out
			views.setContentDescription(R.id.widgetStatusText,
					c.status == WidgetStatus.Connected && hasInput(c) ? status
							+ ", " + ctx.getString(R.string.WidgetConnected)
							: status);
			views.setViewVisibility(R.id.widgetStatusDot,
					c.status.dot == 0 ? View.GONE : View.VISIBLE);
			if (c.status.dot != 0) {
				views.setTextColor(R.id.widgetStatusDot,
						ctx.getColor(c.status.dot));
			}
			views.setOnClickPendingIntent(R.id.widgetStatus, app);
		}
		return views;
	}

	/** One is shown beside the other key, more get a row where there is room. */
	private static void showMusicKeys(Context ctx, RemoteViews views,
			int widgetId, WidgetContent c, WidgetSize size) {
		final Set<MediaKey> music = c.music;
		final boolean row = hasMusicRow(music, size);
		// Not all layouts have these views. Always set: the launcher keeps the
		// view when only the size has changed
		for (MediaKey key : MediaKey.values()) {
			views.setViewVisibility(getId(key), music.contains(key)
					? View.VISIBLE : View.GONE);
			views.setOnClickPendingIntent(getId(key), createIntent(ctx, key,
					widgetId, c));
		}

		final boolean single = size.hasMusicKey() && !row && !music.isEmpty();
		views.setViewVisibility(R.id.widgetMusicKey, single ? View.VISIBLE
				: View.GONE);
		if (single) {
			// without room for all of them the most useful one
			final MediaKey key = music.contains(MediaKey.Next) ? MediaKey.Next
					: music.contains(MediaKey.PlayPause) ? MediaKey.PlayPause
							: MediaKey.Previous;
			views.setImageViewResource(R.id.widgetMusicKey, key.icon);
			views.setContentDescription(R.id.widgetMusicKey, ctx
					.getString(key.name));
			views.setOnClickPendingIntent(R.id.widgetMusicKey, createIntent(ctx,
					key, widgetId, c));
		}
	}

	/** For the music app it works without a receiver as well. */
	private static PendingIntent createIntent(Context ctx, MediaKey key,
			int widgetId, WidgetContent c) {
		return c.receiverPlays ? WidgetService.createIntent(ctx, WidgetAction
				.valueOf(key.name()), widgetId) : key.createIntent(ctx,
				widgetId);
	}

	private static boolean hasMusicRow(Set<MediaKey> music, WidgetSize size) {
		return size.hasMusicRow() && music.size() > 1;
	}

	private static int getId(MediaKey key) {
		return key == MediaKey.Previous ? R.id.widgetPrevious
				: key == MediaKey.PlayPause ? R.id.widgetPlayPause
						: R.id.widgetNext;
	}

	private static void setStyle(RemoteViews views, KeyStyle style,
			WidgetSize size, int keyPadding) {
		final int key;
		final int roundKey;
		final int panel;
		final int rocker;
		if (style == KeyStyle.Classic) {
			key = R.drawable.key_classic;
			roundKey = R.drawable.key_classic;
			panel = R.drawable.volume_panel_classic;
			rocker = R.drawable.rocker_classic;
		} else if (style == KeyStyle.Raised) {
			key = R.drawable.key_raised;
			roundKey = R.drawable.round_key_raised;
			panel = R.drawable.volume_panel_raised;
			rocker = R.drawable.rocker_button;
		} else {
			key = R.drawable.custom_button;
			roundKey = R.drawable.round_button;
			panel = R.drawable.volume_panel;
			rocker = R.drawable.rocker_button;
		}
		setBackground(views, R.id.widgetPower, roundKey);
		if (size.hasMute) {
			setBackground(views, R.id.widgetMute, roundKey);
		}
		if (size.hasVolumeKeys) {
			setBackground(views, R.id.widgetVolume, panel);
			setBackground(views, R.id.widgetVolumeUp, rocker);
			setBackground(views, R.id.widgetVolumeDown, rocker);
		}
		if (size.hasMusicKey()) {
			setMusicBackground(views, R.id.widgetMusicKey, key);
		}
		if (size.hasMusicRow()) {
			for (MediaKey media : MediaKey.values()) {
				setMusicBackground(views, getId(media), key);
			}
		}
		for (int i = 0; i < size.keys; i++) {
			setBackground(views, KEY_IDS[i], key);
			// the padding of the key is made for higher ones
			views.setViewPadding(KEY_IDS[i], keyPadding, 0, keyPadding, 0);
		}
		views.setImageViewResource(R.id.widgetPowerRing,
				style == KeyStyle.Raised ? R.drawable.power_ring_raised
						: R.drawable.power_ring);
	}

	private static void setMusicBackground(RemoteViews views, int id, int drawable) {
		setBackground(views, id, drawable);
		views.setViewPadding(id, 0, 0, 0, 0);
	}

	private static void setBackground(RemoteViews views, int id, int drawable) {
		views.setInt(id, "setBackgroundResource", drawable);
	}

	/** The colours of the main screen, see SwitchImageButtonExtender. */
	private static void showPower(Context ctx, RemoteViews views,
			WidgetContent c) {
		final boolean classic = c.keyStyle == KeyStyle.Classic;
		final boolean on = c.powerKnown && c.power;
		views.setInt(R.id.widgetPower, "setColorFilter", ctx
				.getColor(on || classic ? R.color.accentBright
						: c.powerKnown ? R.color.textSecondary
								: R.color.textDisabled));
		views.setViewVisibility(R.id.widgetPowerRing,
				on && !classic ? View.VISIBLE : View.GONE);
		final String power = ctx.getString(R.string.Power);
		views.setContentDescription(R.id.widgetPower, c.powerKnown ? power
				+ ", " + ctx.getString(on ? R.string.WidgetOn : R.string.WidgetOff)
				: power);
	}

	private static final class KeyIntents {
		KeyIntents(Context ctx, RemoteViews views, int widgetId,
				PendingIntent app, boolean opensApp) {
			this.ctx = ctx;
			this.views = views;
			this.widgetId = widgetId;
			this.app = app;
			this.opensApp = opensApp;
		}

		void set(int id, WidgetAction action) {
			views.setOnClickPendingIntent(id, opensApp ? app
					: WidgetService.createIntent(ctx, action, widgetId));
		}

		private final Context ctx;
		private final RemoteViews views;
		private final int widgetId;
		private final PendingIntent app;
		private final boolean opensApp;
	}

	/** Opens the app in this zone, null leaves it in the one it shows. */
	static PendingIntent createAppIntent(Context ctx, Zone zone) {
		// Extras do not tell two of them apart, the request code does
		final int requestCode = zone == null ? 1 : 2 + zone.getZoneNumber();
		final Intent intent = zone == null ? new Intent(ctx, AVRRemote.class)
				: AVRRemote.createIntent(ctx, zone);
		// The same as from the icon, or tapping that later would put a second
		// main screen on top of this one
		intent.setAction(Intent.ACTION_MAIN)
				.addCategory(Intent.CATEGORY_LAUNCHER);
		return PendingIntent.getActivity(ctx, requestCode, intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
				| Intent.FLAG_ACTIVITY_CLEAR_TOP
				| Intent.FLAG_ACTIVITY_SINGLE_TOP),
				PendingIntent.FLAG_IMMUTABLE);
	}

	private static String getStatusLine(Context ctx, WidgetContent c) {
		final boolean input = hasInput(c)
				&& (c.status.text == 0 || c.status == WidgetStatus.Connected);
		if (input) {
			// the dot already says that it is connected
			return (c.zoneName == null ? c.model : c.zoneName) + SEPARATOR
					+ c.input;
		}
		if (c.status.text == 0) {
			return c.zoneName == null ? c.model : c.model + SEPARATOR + c.zoneName;
		}
		final String status = ctx.getString(c.status.text);
		// not all three, there is too little space
		final String name = c.zoneName == null ? c.model : c.zoneName;
		return c.status.withModel ? name + SEPARATOR + status : status;
	}

	/** Without a status line, a failure has to be told here. */
	private static String getTextBelowValue(Context ctx, WidgetContent c,
			WidgetSize size) {
		if (!size.hasStatusLine() && c.status.shortText != 0) {
			return ctx.getString(c.status.shortText);
		}
		final String time = c.time == 0 ? "" : formatTime(ctx, c.time);
		if (size.hasStatusLine()) {
			return time;
		}
		// beside the time there is no room for the input
		final boolean input = hasInput(c)
				&& (time.isEmpty() || size.hasTwoLinesBelowValue());
		if (input && time.isEmpty() && c.zoneName != null
				&& size.hasTwoLinesBelowValue()) {
			// in one line it would break at the separator
			return c.zoneName + "\n" + shorten(c.input, MAX_NAME);
		}
		final String name = getZoneAndInput(c.zoneName, input ? c.input : "");
		if (name.isEmpty() || time.isEmpty()) {
			return name + time;
		}
		return name + (size.hasTwoLinesBelowValue() ? "\n" : SEPARATOR) + time;
	}

	private static boolean hasInput(WidgetContent c) {
		return !c.input.isEmpty() && !c.isOff();
	}

	/** Not longer than the time below it, or both would get tiny. */
	private static String getZoneAndInput(String zone, String input) {
		if (zone == null || input.isEmpty()) {
			return zone == null ? shorten(input, MAX_NAME) : zone;
		}
		final int left = MAX_NAME - zone.length() - SEPARATOR.length();
		// a rest of two letters says nothing
		return left < MIN_NAME && input.length() > left ? zone : zone
				+ SEPARATOR + shorten(input, left);
	}

	private static String shorten(String s, int length) {
		if (s.length() <= length) {
			return s;
		}
		// not in the middle of an emoji
		final int end = Character.isHighSurrogate(s.charAt(length - 2))
				? length - 2 : length - 1;
		return s.substring(0, end).trim() + "\u2026";
	}

	/**
	 * Always with the date: nobody draws the widget again at midnight, a mere
	 * "20:14" would look like today the next morning.
	 */
	static String formatTime(Context ctx, long time) {
		final String pattern = DateFormat.getBestDateTimePattern(ctx
				.getResources().getConfiguration().getLocales().get(0),
				DateFormat.is24HourFormat(ctx) ? "dMHm" : "dMhm");
		return DateFormat.format(pattern, new Date(time)).toString();
	}

	/** "-38.0 dB" with a small unit */
	private static CharSequence unitSmall(String volume) {
		final int unit = volume.indexOf(' ');
		if (unit < 0) {
			return volume;
		}
		final SpannableString ret = new SpannableString(volume);
		ret.setSpan(new RelativeSizeSpan(0.6f), unit, volume.length(),
				Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
		return ret;
	}

	private static final int[] KEY_IDS = { R.id.widgetKey1,
			R.id.widgetKey2, R.id.widgetKey3 };
	private static final WidgetAction[] KEY_ACTIONS = { WidgetAction.Key1,
			WidgetAction.Key2, WidgetAction.Key3 };
	private static final int MAX_NAME = 20;
	private static final int MIN_NAME = 5;
	private static final String SEPARATOR = " \u00B7 ";
}
