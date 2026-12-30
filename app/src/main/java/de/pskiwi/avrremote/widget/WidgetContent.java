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
import java.util.List;
import java.util.Set;

import de.pskiwi.avrremote.KeyStyle;
import de.pskiwi.avrremote.core.Zone;

/** Everything a widget shows, to be compared with what it already shows. */
final class WidgetContent {

	WidgetContent(WidgetStatus status, String model, Zone zone,
			String zoneName,
			boolean powerKnown, boolean power, boolean mute, String volume,
			String input, long time,
			List<String> keys, List<Boolean> usable,
			List<MediaKey> mediaKeys, Set<MediaKey> music,
			boolean receiverPlays, KeyStyle keyStyle) {
		this.status = status;
		this.model = model;
		this.zone = zone;
		this.zoneName = zoneName;
		this.powerKnown = powerKnown;
		this.power = power;
		this.mute = mute;
		this.volume = volume;
		this.input = input;
		this.time = time;
		this.keys = keys;
		this.usable = usable;
		this.mediaKeys = mediaKeys;
		this.music = music;
		this.receiverPlays = receiverPlays;
		this.keyStyle = keyStyle;
	}

	/** Switched off, neither volume nor mute can be operated. */
	boolean isOff() {
		return powerKnown && !power;
	}

	@Override
	public boolean equals(Object o) {
		return o instanceof WidgetContent
				&& toList().equals(((WidgetContent) o).toList());
	}

	@Override
	public int hashCode() {
		return toList().hashCode();
	}

	private List<Object> toList() {
		return Arrays.asList(status, model, zone, zoneName, powerKnown, power, mute,
				volume, input, time, keys, usable, mediaKeys, music,
				receiverPlays, keyStyle);
	}

	final WidgetStatus status;
	final String model;
	final Zone zone;
	/** null for the main zone, its name would only take space */
	final String zoneName;
	final boolean powerKnown;
	final boolean power;
	final boolean mute;
	final String volume;
	/** The name of the current one, empty if it is not known */
	final String input;
	/** 0 while connected or if nothing is known, then no time is shown */
	final long time;
	/** The names of the three keys */
	final List<String> keys;
	/** false for one of F1 to F3 without a macro */
	final List<Boolean> usable;
	/** What the three keys do in the music app, null for the others */
	final List<MediaKey> mediaKeys;
	/** The small widget has keys of its own for these */
	final Set<MediaKey> music;
	/** The keys for music are then for the receiver and not for this device */
	final boolean receiverPlays;
	final KeyStyle keyStyle;
}
