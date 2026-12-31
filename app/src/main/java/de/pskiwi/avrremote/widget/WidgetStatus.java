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

import de.pskiwi.avrremote.R;

/** What the status line says; the small widget has a short form of it. */
enum WidgetStatus {
	/**
	 * At rest. Hanging up is what it is meant to do, a "not connected" reads like
	 * a fault: only the receiver, and the time below the value.
	 */
	Disconnected(0, 0, 0, true),
	/** */
	Connecting(R.string.WidgetConnecting, R.string.WidgetConnecting,
			R.color.statusProblemDot, true),
	/** */
	Connected(R.string.WidgetConnected, 0, R.color.statusOnDot, true),
	/** */
	Muted(R.string.WidgetMuted, 0, R.color.statusOnDot, true),
	/** Something else holds the only connection the receiver allows. */
	Busy(R.string.WidgetBusy, R.string.WidgetBusyShort, R.color.statusOffDot,
			false),
	/** */
	NoAnswer(R.string.WidgetNoAnswer, R.string.WidgetNoAnswerShort,
			R.color.statusOffDot, false),
	/** */
	OtherNetwork(R.string.WidgetOtherNetwork, R.string.WidgetOtherNetworkShort,
			R.color.statusOffDot, false),
	/** No address or no permission. Every key opens the app. */
	Setup(R.string.WidgetSetup, R.string.WidgetSetupShort,
			R.color.statusOffDot, false),
	/** The widget is for a zone this receiver does not have. */
	NoZone(R.string.WidgetNoZone, R.string.WidgetNoZoneShort,
			R.color.statusOffDot, false);

	private WidgetStatus(int text, int shortText, int dot, boolean withModel) {
		this.text = text;
		this.shortText = shortText;
		this.dot = dot;
		this.withModel = withModel;
	}

	boolean isLive() {
		return this == Connected || this == Muted;
	}

	/** The last tap did not get through. */
	boolean isFailure() {
		return this == Busy || this == NoAnswer || this == OtherNetwork;
	}

	/** Nothing can be sent, every key opens the app. */
	boolean isUnusable() {
		return this == Setup || this == NoZone;
	}

	/** 0: none */
	final int text;
	/** 0: none */
	final int shortText;
	/** 0: none */
	final int dot;
	/** The name of the receiver stands in front of it. */
	final boolean withModel;
}
