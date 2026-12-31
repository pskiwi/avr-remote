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

import android.content.Context;
import android.content.SharedPreferences;
import de.pskiwi.avrremote.core.Zone;

/**
 * What the receiver reported last about one zone. It outlives the process: the widget goes on
 * showing it, with the time, while nothing is connected.
 */
final class WidgetValues {

	WidgetValues(Context ctx, Zone zone) {
		// a file of its own: the settings end up in every report
		prefs = ctx.getSharedPreferences("widget_" + zone.getId(),
				Context.MODE_PRIVATE);
		receiver = prefs.getString("receiver", "");
		powerKnown = prefs.contains("power");
		power = prefs.getBoolean("power", false);
		mute = prefs.getBoolean("mute", false);
		relative = prefs.getString("relative", NO_VOLUME);
		absolute = prefs.getString("absolute", NO_VOLUME);
		receiverPlays = prefs.getBoolean("plays", false);
		input = prefs.getString("input", "");
		time = prefs.getLong("time", 0);
	}

	/**
	 * The values of another receiver say nothing about this one.
	 *
	 * @return whether it is another one
	 */
	boolean setReceiver(String newReceiver) {
		if (!receiver.equals(newReceiver)) {
			receiver = newReceiver;
			powerKnown = false;
			power = false;
			mute = false;
			relative = NO_VOLUME;
			absolute = NO_VOLUME;
			receiverPlays = false;
			input = "";
			time = 0;
			save();
			return true;
		}
		return false;
	}

	void setPower(boolean on) {
		changed |= !powerKnown || power != on;
		powerKnown = true;
		power = on;
	}

	void setMute(boolean on) {
		changed |= mute != on;
		mute = on;
	}

	void setReceiverPlays(boolean on) {
		changed |= receiverPlays != on;
		receiverPlays = on;
	}

	/** As the receiver calls it, empty if it is not known. */
	void setInput(String newInput) {
		changed |= !input.equals(newInput);
		input = newInput;
	}

	/** The other values stay as old as they are. */
	void forgetReceiverPlays() {
		if (receiverPlays) {
			receiverPlays = false;
			save();
		}
	}

	void setVolume(String newRelative, String newAbsolute) {
		changed |= !relative.equals(newRelative)
				|| !absolute.equals(newAbsolute);
		relative = newRelative;
		absolute = newAbsolute;
	}

	/**
	 * @param confirmed
	 *            the values were true until now, even if none has changed
	 * @param store
	 *            false while connected: they change with every volume step, and
	 *            the end of the connection stores them
	 */
	void commit(long now, boolean confirmed, boolean store) {
		if (changed || confirmed) {
			time = now;
			changed = false;
			unsaved = true;
		}
		if (unsaved && store) {
			save();
		}
	}

	private void save() {
		final SharedPreferences.Editor editor = prefs.edit().clear()
				.putString("receiver", receiver).putBoolean("mute", mute)
				.putString("relative", relative)
				.putString("absolute", absolute).putLong("time", time)
				.putBoolean("plays", receiverPlays)
				.putString("input", input);
		if (powerKnown) {
			editor.putBoolean("power", power);
		}
		editor.apply();
		unsaved = false;
	}

	boolean isPowerKnown() {
		return powerKnown;
	}

	boolean isPower() {
		return power;
	}

	/** The source is one the receiver plays itself, like its music server. */
	boolean isReceiverPlays() {
		return receiverPlays;
	}

	String getInput() {
		return input;
	}

	boolean isMute() {
		return mute;
	}

	String getVolume(boolean asAbsolute) {
		return asAbsolute ? absolute : relative;
	}

	/** 0 if nothing is known. */
	long getTime() {
		return time;
	}

	static final String NO_VOLUME = "--";

	private final SharedPreferences prefs;
	private String receiver;
	private boolean powerKnown;
	private boolean power;
	private boolean mute;
	private boolean receiverPlays;
	private String input;
	private String relative;
	private String absolute;
	private long time;
	private boolean changed;
	private boolean unsaved;
}
