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
package de.pskiwi.avrremote;

import java.util.ArrayList;
import java.util.List;

import android.content.Context;
import android.media.AudioManager;
import android.media.AudioPlaybackConfiguration;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.view.View;
import de.pskiwi.avrremote.widget.MediaKey;

/**
 * The small key beside the input: the next title in the music app of this
 * device. It is there only while music plays on the device. Music that an app
 * streams to another one by itself (Cast) cannot be seen from here without
 * access to all notifications of the user.
 */
final class NextTitleKey {

	NextTitleKey(Context ctx) {
		manager = ctx.getSystemService(AudioManager.class);
		hasSpace = ctx.getResources().getConfiguration().screenWidthDp >= MIN_WIDTH;
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			callback = new AudioManager.AudioPlaybackCallback() {
				@Override
				public void onPlaybackConfigChanged(
						List<AudioPlaybackConfiguration> configs) {
					// isMusicActive() follows a moment later
					update();
					handler.removeCallbacks(updateRunnable);
					handler.postDelayed(updateRunnable, SETTLE_TIME);
				}
			};
		} else {
			callback = null;
		}
	}

	/** One for each zone. */
	void add(View key) {
		key.setOnClickListener(v -> MediaKey.Next.send(v.getContext()));
		keys.add(key);
	}

	void resume() {
		update();
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			manager.registerAudioPlaybackCallback(
					(AudioManager.AudioPlaybackCallback) callback, handler);
		}
	}

	void pause() {
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			manager.unregisterAudioPlaybackCallback(
					(AudioManager.AudioPlaybackCallback) callback);
		}
		handler.removeCallbacks(updateRunnable);
	}

	private void update() {
		final int visibility = hasSpace && manager.isMusicActive() ? View.VISIBLE
				: View.GONE;
		for (View key : keys) {
			key.setVisibility(visibility);
		}
	}

	private final AudioManager manager;
	private final Handler handler = new Handler(Looper.getMainLooper());
	private final Runnable updateRunnable = this::update;
	private final List<View> keys = new ArrayList<View>();
	/** An AudioPlaybackCallback, a class Android 7 does not have. */
	private final Object callback;

	/** In a narrower split screen hardly anything of the input would be left. */
	private final boolean hasSpace;

	/** dp */
	private static final int MIN_WIDTH = 320;
	private static final long SETTLE_TIME = 500;
}
