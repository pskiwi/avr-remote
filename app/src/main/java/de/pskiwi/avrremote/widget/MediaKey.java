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

import android.app.PendingIntent;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.log.Logger;

/**
 * Keys for the music app of this device, like those of a headset, without a
 * connection or a service. They go to the app chosen for the widget. Without a
 * choice Android decides: the one that last played sound on this device. While the receiver plays itself, the widget has them
 * go there instead, see {@link WidgetSession}.
 */
public enum MediaKey {
	Previous(KeyEvent.KEYCODE_MEDIA_PREVIOUS, -3, R.drawable.prev,
			R.string.WidgetPrevious, R.string.WidgetPreviousTitle),
	/** Whether it plays is not known, so it is one key for both. */
	PlayPause(KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, -2, R.drawable.play_pause,
			R.string.WidgetPause, R.string.WidgetPlayPause),
	Next(KeyEvent.KEYCODE_MEDIA_NEXT, -1, R.drawable.next, R.string.WidgetNext,
			R.string.WidgetNextTitle);

	private MediaKey(int keyCode, int number, int icon, int shortName, int name) {
		this.keyCode = keyCode;
		this.number = number;
		this.icon = icon;
		this.shortName = shortName;
		this.name = name;
	}

	PendingIntent createIntent(Context ctx, int widgetId) {
		// the extra alone would not tell two widgets apart
		return PendingIntent.getBroadcast(ctx, widgetId, new Intent(ctx,
				WidgetProvider.class).setAction(ACTION + name()).putExtra(
				AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
				PendingIntent.FLAG_IMMUTABLE);
	}

	/** @return null if the action is not for one of them */
	static MediaKey fromIntentAction(String action) {
		for (MediaKey key : values()) {
			if ((ACTION + key.name()).equals(action)) {
				return key;
			}
		}
		return null;
	}

	/** @return null if it is none of them */
	static MediaKey fromNumber(int number) {
		for (MediaKey key : values()) {
			if (key.number == number) {
				return key;
			}
		}
		return null;
	}

	public void send(Context ctx) {
		Logger.info("media key " + this);
		final AudioManager manager = ctx.getSystemService(AudioManager.class);
		for (KeyEvent event : createEvents()) {
			manager.dispatchMediaKeyEvent(event);
		}
	}

	/**
	 * @param packageName
	 *            of the app, empty or no longer installed: Android decides
	 */
	void send(Context ctx, String packageName) {
		final MusicApp app = MusicApp.find(ctx, packageName);
		if (app == null) {
			send(ctx);
			return;
		}
		Logger.info("media key " + this + " to the chosen app");
		for (KeyEvent event : createEvents()) {
			ctx.sendBroadcast(new Intent(Intent.ACTION_MEDIA_BUTTON)
					.setComponent(app.receiver)
					.addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
					.putExtra(Intent.EXTRA_KEY_EVENT, event));
		}
	}

	/** pressed and released */
	private KeyEvent[] createEvents() {
		final long now = SystemClock.uptimeMillis();
		return new KeyEvent[] {
				new KeyEvent(now, now, KeyEvent.ACTION_DOWN, keyCode, 0),
				new KeyEvent(now, now, KeyEvent.ACTION_UP, keyCode, 0) };
	}

	private final int keyCode;
	/** As it is stored, beside 1 to 3 for F1 to F3 */
	final int number;
	final int icon;
	/** Fits on a key */
	final int shortName;
	final int name;

	private static final String ACTION = "de.pskiwi.avrremote.widget.media.";
}
