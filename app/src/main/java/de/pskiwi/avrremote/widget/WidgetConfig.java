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
import java.util.EnumSet;
import java.util.Set;

import android.content.Context;
import android.content.SharedPreferences;
import de.pskiwi.avrremote.core.Zone;

/** What was chosen for one widget: its zone and the three keys below. */
final class WidgetConfig {

	/** F1 to F3, an input of the zone, or {@link MediaKey}. */
	static final class Key {

		static Key ofMacro(int nr) {
			return new Key(nr, "", "");
		}

		/**
		 * @param name
		 *            as shown when it was chosen. A name the receiver has given is
		 *            only known again once the app has connected.
		 */
		static Key ofInput(String input, String name) {
			return new Key(0, input, name);
		}

		static Key ofMedia(MediaKey key) {
			return new Key(key.number, "", "");
		}

		/** null for F1 to F3 and inputs */
		MediaKey getMedia() {
			return MediaKey.fromNumber(macroNr);
		}

		boolean isInput() {
			return macroNr == 0;
		}

		private Key(int macroNr, String input, String name) {
			this.macroNr = macroNr;
			this.input = input;
			this.name = name;
		}

		/** 1 to 3, 0 for an input, negative for a {@link MediaKey} */
		final int macroNr;
		final String input;
		final String name;
	}

	WidgetConfig(Zone zone, Key... keys) {
		this(zone, EnumSet.of(MediaKey.Next), "", keys);
	}

	private WidgetConfig(Zone zone, Set<MediaKey> music, String musicApp,
			Key... keys) {
		this.zone = zone;
		this.music = music;
		this.musicApp = musicApp;
		this.keys = keys;
	}

	/** Also for a widget nobody has chosen anything for. */
	static WidgetConfig load(Context ctx, int widgetId) {
		final SharedPreferences prefs = getPrefs(ctx);
		final Key[] keys = new Key[KEYS];
		for (int i = 0; i < KEYS; i++) {
			final String input = prefs.getString(key(widgetId, INPUT + i), "");
			keys[i] = input.isEmpty() ? Key.ofMacro(prefs.getInt(
					key(widgetId, MACRO + i), i + 1)) : Key.ofInput(input,
					prefs.getString(key(widgetId, NAME + i), input));
		}
		return new WidgetConfig(Zone.fromNumber(prefs.getInt(
				key(widgetId, ZONE), 0)), toMusic(prefs.getInt(
				key(widgetId, MUSIC), toInt(EnumSet.of(MediaKey.Next)))),
				prefs.getString(key(widgetId, MUSIC_APP), ""), keys);
	}

	void save(Context ctx, int widgetId) {
		final SharedPreferences.Editor editor = getPrefs(ctx).edit();
		remove(editor, widgetId);
		editor.putInt(key(widgetId, ZONE), zone.getZoneNumber());
		editor.putInt(key(widgetId, MUSIC), toInt(music));
		editor.putString(key(widgetId, MUSIC_APP), musicApp);
		for (int i = 0; i < KEYS; i++) {
			if (!keys[i].isInput()) {
				editor.putInt(key(widgetId, MACRO + i), keys[i].macroNr);
			} else {
				editor.putString(key(widgetId, INPUT + i), keys[i].input);
				editor.putString(key(widgetId, NAME + i), keys[i].name);
			}
		}
		editor.apply();
	}

	static void delete(Context ctx, int widgetId) {
		final SharedPreferences.Editor editor = getPrefs(ctx).edit();
		remove(editor, widgetId);
		editor.apply();
	}

	/**
	 * Called once for each of our two providers. A new id of the one may be an
	 * old id of the other, whose turn is still to come: what is stored there
	 * waits under the negative id.
	 */
	static void move(Context ctx, int[] oldIds, int[] newIds) {
		final WidgetConfig[] configs = new WidgetConfig[oldIds.length];
		for (int i = 0; i < oldIds.length; i++) {
			final int id = isSaved(ctx, -oldIds[i]) ? -oldIds[i] : oldIds[i];
			configs[i] = load(ctx, id);
			delete(ctx, id);
		}
		for (int i = 0; i < newIds.length; i++) {
			if (isSaved(ctx, newIds[i])) {
				load(ctx, newIds[i]).save(ctx, -newIds[i]);
			}
			configs[i].save(ctx, newIds[i]);
		}
	}

	private static boolean isSaved(Context ctx, int widgetId) {
		return getPrefs(ctx).contains(key(widgetId, ZONE));
	}

	private static void remove(SharedPreferences.Editor editor, int widgetId) {
		editor.remove(key(widgetId, ZONE));
		editor.remove(key(widgetId, MUSIC));
		editor.remove(key(widgetId, MUSIC_APP));
		for (int i = 0; i < KEYS; i++) {
			for (String s : new String[] { MACRO, INPUT, NAME }) {
				editor.remove(key(widgetId, s + i));
			}
		}
	}

	WidgetConfig withZone(Zone newZone) {
		return new WidgetConfig(newZone, music, musicApp, keys);
	}

	WidgetConfig withMusic(Set<MediaKey> newMusic) {
		return new WidgetConfig(zone, newMusic, musicApp, keys);
	}

	WidgetConfig withMusicApp(String packageName) {
		return new WidgetConfig(zone, music, packageName, keys);
	}

	WidgetConfig withMusic(MediaKey key, boolean chosen) {
		final Set<MediaKey> ret = toMusic(toInt(music));
		if (chosen) {
			ret.add(key);
		} else {
			ret.remove(key);
		}
		return withMusic(ret);
	}

	/** To store it: a bit for each */
	static int toInt(Set<MediaKey> music) {
		int ret = 0;
		for (MediaKey key : music) {
			ret |= getBit(key);
		}
		return ret;
	}

	static Set<MediaKey> toMusic(int bits) {
		final Set<MediaKey> ret = EnumSet.noneOf(MediaKey.class);
		for (MediaKey key : MediaKey.values()) {
			if ((bits & getBit(key)) != 0) {
				ret.add(key);
			}
		}
		return ret;
	}

	private static int getBit(MediaKey key) {
		return 1 << -key.number;
	}

	WidgetConfig withKey(int index, Key key) {
		final Key[] ret = Arrays.copyOf(keys, KEYS);
		ret[index] = key;
		return new WidgetConfig(zone, music, musicApp, ret);
	}

	private static String key(int widgetId, String name) {
		return widgetId + "_" + name;
	}

	private static SharedPreferences getPrefs(Context ctx) {
		return ctx.getSharedPreferences("widget_config", Context.MODE_PRIVATE);
	}

	final Zone zone;
	/** Which of them the small widget has beside its key, in their order */
	final Set<MediaKey> music;
	/** Package that gets the music keys, empty: Android decides */
	final String musicApp;
	final Key[] keys;

	static final int KEYS = 3;
	private static final String ZONE = "zone";
	private static final String MUSIC = "music";
	private static final String MUSIC_APP = "musicApp";
	private static final String MACRO = "macro";
	private static final String INPUT = "input";
	private static final String NAME = "name";
}
