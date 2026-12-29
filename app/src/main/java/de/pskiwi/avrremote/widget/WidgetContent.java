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

import de.pskiwi.avrremote.KeyStyle;

/** Everything a widget shows, to be compared with what it already shows. */
final class WidgetContent {

	WidgetContent(WidgetStatus status, String model, boolean powerKnown,
			boolean power, boolean mute, String volume, long time,
			List<String> macros, KeyStyle keyStyle) {
		this.status = status;
		this.model = model;
		this.powerKnown = powerKnown;
		this.power = power;
		this.mute = mute;
		this.volume = volume;
		this.time = time;
		this.macros = macros;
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
		return Arrays.asList(status, model, powerKnown, power, mute, volume,
				time, macros, keyStyle);
	}

	final WidgetStatus status;
	final String model;
	final boolean powerKnown;
	final boolean power;
	final boolean mute;
	final String volume;
	/** 0 while connected or if nothing is known, then no time is shown */
	final long time;
	/** F1 to F3, null if nothing is recorded */
	final List<String> macros;
	final KeyStyle keyStyle;
}
