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
package de.pskiwi.avrremote.core.display;

import java.util.ArrayList;
import java.util.List;

/** Der Bildschirm, der eine Anzeige zeigt: merkt sich den letzten Stand. */
final class RecordingListener implements IDisplayListener {

	@Override
	public void displayChanged(IDisplayStatus display) {
		last = display;
		changes++;
	}

	@Override
	public void displayInfo(String text) {
	}

	@Override
	public void displayInfo(int resId) {
	}

	int getChanges() {
		return changes;
	}

	IDisplayStatus getLast() {
		return last;
	}

	static List<String> lines(IDisplayStatus status) {
		final List<String> ret = new ArrayList<>();
		for (int i = 0; i < status.getDisplayCount(); i++) {
			ret.add(status.getDisplayLine(i).getLine());
		}
		return ret;
	}

	private IDisplayStatus last;
	private int changes;
}
