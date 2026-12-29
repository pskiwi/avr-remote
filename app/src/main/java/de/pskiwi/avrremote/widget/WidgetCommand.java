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
		Power, Mute, VolumeUp, VolumeDown, Macro, Input
	}

	static WidgetCommand create(WidgetAction action, WidgetConfig config) {
		if (action.getKeyIndex() < 0) {
			return new WidgetCommand(Kind.valueOf(action.name()), config.zone,
					0, "");
		}
		final WidgetConfig.Key key = config.keys[action.getKeyIndex()];
		return new WidgetCommand(key.macroNr > 0 ? Kind.Macro : Kind.Input,
				config.zone, key.macroNr, key.input);
	}

	private WidgetCommand(Kind kind, Zone zone, int macroNr, String input) {
		this.kind = kind;
		this.zone = zone;
		this.macroNr = macroNr;
		this.input = input;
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
}
