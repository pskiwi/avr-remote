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

import de.pskiwi.avrremote.core.Zone;

/** What a tapped key means, resolved with the {@link WidgetConfig}. */
final class WidgetCommand {

	enum Kind {
		Power, Mute, VolumeUp, VolumeDown, Refresh, Macro, Input, Media
	}

	static WidgetCommand create(WidgetAction action, WidgetConfig config) {
		final MediaKey media = getMedia(action, config);
		if (media != null) {
			return new WidgetCommand(Kind.Media, config.zone, 0, "", media,
					config.musicApp);
		}
		if (action.getKeyIndex() < 0) {
			return new WidgetCommand(Kind.valueOf(action.name()), config.zone,
					0, "", null, "");
		}
		final WidgetConfig.Key key = config.keys[action.getKeyIndex()];
		return new WidgetCommand(key.macroNr > 0 ? Kind.Macro : Kind.Input,
				config.zone, key.macroNr, key.input, null, "");
	}

	/** null if the tapped key is none for music */
	static MediaKey getMedia(WidgetAction action, WidgetConfig config) {
		return action.getKeyIndex() < 0 ? action.getMedia()
				: config.keys[action.getKeyIndex()].getMedia();
	}

	private WidgetCommand(Kind kind, Zone zone, int macroNr, String input,
			MediaKey media, String musicApp) {
		this.kind = kind;
		this.zone = zone;
		this.macroNr = macroNr;
		this.input = input;
		this.media = media;
		this.musicApp = musicApp;
	}

	/** Tapped twice, these should still happen only once. */
	boolean isRepetitionOf(WidgetCommand other) {
		return kind == other.kind && kind == Kind.Macro
				&& macroNr == other.macroNr || kind == other.kind
				&& kind == Kind.Input && zone == other.zone
				&& input.equals(other.input);
	}

	@Override
	public String toString() {
		return kind + " " + zone;
	}

	final Kind kind;
	final Zone zone;
	final int macroNr;
	final String input;
	/** null for the other kinds */
	final MediaKey media;
	/** see {@link WidgetConfig#musicApp} */
	final String musicApp;
}
