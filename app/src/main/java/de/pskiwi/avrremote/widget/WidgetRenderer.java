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

import java.util.Date;
import java.util.HashMap;
import java.util.Map;

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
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

/** Draws a {@link WidgetContent} in one of two heights. */
final class WidgetRenderer {

	private WidgetRenderer() {
	}

	/** The widgets on the home screen. */
	static int[] getIds(Context ctx) {
		// null on devices without widgets
		final AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
		if (manager != null) {
			try {
				return manager.getAppWidgetIds(new ComponentName(ctx,
						WidgetProvider.class));
			} catch (RuntimeException x) {
				// the other side is a system service, that must not stop the app
				Logger.error("widget: no ids", x);
			}
		}
		return new int[0];
	}

	static void show(Context ctx, int id, WidgetContent content) {
		final AppWidgetManager manager = AppWidgetManager.getInstance(ctx);
		try {
			manager.updateAppWidget(id,
					create(ctx, id, content, manager.getAppWidgetOptions(id)));
		} catch (RuntimeException x) {
			// the other side is the launcher, that must not stop the app
			Logger.error("widget: update failed", x);
		}
	}

	private static RemoteViews create(Context ctx, int id,
			WidgetContent content, Bundle options) {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			final Map<SizeF, RemoteViews> sizes = new HashMap<SizeF, RemoteViews>();
			sizes.put(new SizeF(MIN_WIDTH, MIN_HEIGHT),
					create(ctx, id, content, false));
			sizes.put(new SizeF(MIN_WIDTH, LARGE_HEIGHT),
					create(ctx, id, content, true));
			return new RemoteViews(sizes);
		}
		// The launcher reports both orientations at once: the lower height is
		// the one in landscape
		return new RemoteViews(create(ctx, id, content, isLarge(options,
				AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT)), create(ctx,
				id, content, isLarge(options,
						AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT)));
	}

	private static boolean isLarge(Bundle options, String key) {
		// not reported yet: it is added in the large size
		return options.getInt(key, LARGE_HEIGHT) >= LARGE_HEIGHT;
	}

	static RemoteViews create(Context ctx, int widgetId, WidgetContent c,
			boolean large) {
		final RemoteViews views = new RemoteViews(ctx.getPackageName(),
				large ? R.layout.widget_large : R.layout.widget_small);
		final KeyIntents intents = new KeyIntents(ctx, views, widgetId,
				createAppIntent(ctx, c.zone), c.status.isUnusable());
		final boolean live = c.status.isLive();

		setStyle(views, c.keyStyle, large, ctx.getResources()
				.getDimensionPixelSize(R.dimen.button_margin));
		showPower(ctx, views, c);
		views.setImageViewResource(R.id.widgetMute,
				c.mute && !c.isOff() ? R.drawable.volume_muted
						: R.drawable.volume_mute);
		for (int id : new int[] { R.id.widgetVolume, R.id.widgetVolumeDown,
				R.id.widgetVolumeUp, R.id.widgetMute }) {
			// An old "off" may be wrong by now, a tap then finds out
			views.setBoolean(id, "setEnabled", !live || !c.isOff());
		}

		views.setTextViewText(R.id.widgetValue,
				c.isOff() ? ctx.getString(R.string.WidgetOff)
						: unitSmall(c.volume));
		views.setTextColor(R.id.widgetValue, ctx.getColor(live
				? R.color.textPrimary : R.color.textSecondary));
		final String below = getTextBelowValue(ctx, c, large);
		views.setTextViewText(R.id.widgetTime, below);
		views.setViewVisibility(R.id.widgetTime,
				below.isEmpty() ? View.GONE : View.VISIBLE);

		intents.set(R.id.widgetPower, WidgetAction.Power);
		intents.set(R.id.widgetMute, WidgetAction.Mute);
		intents.set(R.id.widgetVolumeUp, WidgetAction.VolumeUp);
		intents.set(R.id.widgetVolumeDown, WidgetAction.VolumeDown);
		final PendingIntent app = createAppIntent(ctx, c.zone);
		views.setOnClickPendingIntent(R.id.widgetValueArea, app);

		if (large) {
			for (int i = 0; i < WidgetConfig.KEYS; i++) {
				views.setTextViewText(KEY_IDS[i], c.keys.get(i));
				views.setBoolean(KEY_IDS[i], "setEnabled", c.usable.get(i));
				intents.set(KEY_IDS[i], KEY_ACTIONS[i]);
			}
			views.setTextViewText(R.id.widgetStatusText, getStatusLine(ctx, c));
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

	private static void setStyle(RemoteViews views, KeyStyle style,
			boolean large, int keyPadding) {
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
		setBackground(views, R.id.widgetMute, roundKey);
		setBackground(views, R.id.widgetVolume, panel);
		setBackground(views, R.id.widgetVolumeUp, rocker);
		setBackground(views, R.id.widgetVolumeDown, rocker);
		if (large) {
			for (int id : KEY_IDS) {
				setBackground(views, id, key);
				// the padding of the key is made for higher ones
				views.setViewPadding(id, keyPadding, 0, keyPadding, 0);
			}
		}
		views.setImageViewResource(R.id.widgetPowerRing,
				style == KeyStyle.Raised ? R.drawable.power_ring_raised
						: R.drawable.power_ring);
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
		return PendingIntent.getActivity(ctx, requestCode, intent.setFlags(Intent.FLAG_ACTIVITY_NEW_TASK
				| Intent.FLAG_ACTIVITY_CLEAR_TOP
				| Intent.FLAG_ACTIVITY_SINGLE_TOP),
				PendingIntent.FLAG_IMMUTABLE);
	}

	private static String getStatusLine(Context ctx, WidgetContent c) {
		if (c.status.text == 0) {
			return c.zoneName == null ? c.model : c.model + SEPARATOR + c.zoneName;
		}
		final String status = ctx.getString(c.status.text);
		// not all three, there is too little space
		final String name = c.zoneName == null ? c.model : c.zoneName;
		return c.status.withModel ? name + SEPARATOR + status : status;
	}

	/** Without a status line, the small one has to tell a failure here. */
	private static String getTextBelowValue(Context ctx, WidgetContent c,
			boolean large) {
		if (!large && c.status.shortText != 0) {
			return ctx.getString(c.status.shortText);
		}
		final String time = c.time == 0 ? "" : formatTime(ctx, c.time);
		if (large || c.zoneName == null) {
			return time;
		}
		return time.isEmpty() ? c.zoneName : c.zoneName + SEPARATOR + time;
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
	private static final String SEPARATOR = " \u00B7 ";
	// dp, see xml/widget_info
	private static final int MIN_WIDTH = 180;
	private static final int MIN_HEIGHT = 40;
	static final int LARGE_HEIGHT = 140;
}
