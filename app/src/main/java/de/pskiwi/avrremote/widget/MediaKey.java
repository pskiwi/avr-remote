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
import android.content.Context;
import android.content.Intent;
import android.media.AudioManager;
import android.os.SystemClock;
import android.view.KeyEvent;
import de.pskiwi.avrremote.log.Logger;

/**
 * "Next title" for the music app of this device, like the key of a headset. The
 * receiver has nothing to do with it, so there is neither a connection nor a
 * service. Android decides which app gets it: the one that plays or has played
 * last.
 */
public final class MediaKey {

	private MediaKey() {
	}

	static PendingIntent createNextIntent(Context ctx) {
		return PendingIntent.getBroadcast(ctx, 0, new Intent(ctx,
				WidgetProvider.class).setAction(ACTION_NEXT),
				PendingIntent.FLAG_IMMUTABLE);
	}

	public static void sendNext(Context ctx) {
		Logger.info("next title");
		final AudioManager manager = ctx.getSystemService(AudioManager.class);
		final long now = SystemClock.uptimeMillis();
		for (int action : new int[] { KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP }) {
			manager.dispatchMediaKeyEvent(new KeyEvent(now, now, action,
					KeyEvent.KEYCODE_MEDIA_NEXT, 0));
		}
	}

	static final String ACTION_NEXT = "de.pskiwi.avrremote.widget.NextTitle";
}
