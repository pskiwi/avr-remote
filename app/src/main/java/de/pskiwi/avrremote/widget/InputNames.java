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

import java.util.List;

import android.content.Context;
import android.content.SharedPreferences;
import de.pskiwi.avrremote.core.RenameService.RenameResult;

/**
 * The names of the inputs, for the time they are not known: the receiver tells
 * its own on its web page, and only the main screen of the app reads that.
 */
final class InputNames {

	InputNames(Context ctx) {
		// a file of its own: the settings end up in every report
		prefs = ctx.getSharedPreferences("widget_inputs", Context.MODE_PRIVATE);
	}

	/**
	 * @param complete
	 *            the receiver has told its names, a missing one has none
	 */
	void update(String receiver, List<RenameResult> inputs, boolean complete) {
		final SharedPreferences.Editor editor = prefs.edit();
		boolean changed = false;
		final boolean other = !receiver.equals(prefs.getString(RECEIVER, ""));
		if (other) {
			editor.clear().putString(RECEIVER, receiver);
			changed = true;
		}
		for (RenameResult input : inputs) {
			final String key = PREFIX + input.getKey();
			final String known = other ? null : prefs.getString(key, null);
			if (hasName(input)) {
				if (!input.getValue().equals(known)) {
					editor.putString(key, input.getValue());
					changed = true;
				}
			} else if (complete && known != null) {
				editor.remove(key);
				changed = true;
			}
		}
		if (changed) {
			editor.apply();
		}
	}

	/** @return the code itself if there is no better one */
	String get(String input) {
		return prefs.getString(PREFIX + input, input);
	}

	private static boolean hasName(RenameResult input) {
		return !input.getValue().equals(input.getKey());
	}

	private final SharedPreferences prefs;

	private static final String RECEIVER = "receiver";
	private static final String PREFIX = "input_";
}
