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

/** The keys of the widget that send something to the receiver. */
public enum WidgetAction {
	Power, Mute, VolumeUp, VolumeDown, Previous, PlayPause, Next, Key1, Key2, Key3;

	/** The prefix makes it an intent action, so that every key gets its own. */
	String toIntentAction() {
		return PREFIX + name();
	}

	/** @return null if it is none of ours */
	static WidgetAction fromIntentAction(String action) {
		for (WidgetAction a : values()) {
			if (a.toIntentAction().equals(action)) {
				return a;
			}
		}
		return null;
	}

	/** 0 to 2 for the keys that can be chosen, otherwise -1. */
	int getKeyIndex() {
		return Math.max(-1, ordinal() - Key1.ordinal());
	}

	/** null for all others */
	MediaKey getMedia() {
		return this == Previous ? MediaKey.Previous
				: this == PlayPause ? MediaKey.PlayPause
						: this == Next ? MediaKey.Next : null;
	}

	private static final String PREFIX = "de.pskiwi.avrremote.widget.";
}
