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

import de.pskiwi.avrremote.core.IAVRState;
import de.pskiwi.avrremote.core.ISender;
import de.pskiwi.avrremote.core.Zone;

/** Merkt sich, was die Anzeige an den Receiver schickt. */
final class RecordingSender implements ISender {

	@Override
	public void sendCommand(Zone zone, IAVRState s, String command) {
		sent.add(s.getCommandPrefix() + command);
	}

	@Override
	public void send(String command) {
		sent.add(command);
	}

	@Override
	public void query(Zone zone, IAVRState s) {
		sent.add(s.getCommandPrefix() + "?");
	}

	@Override
	public boolean isQueueEmpty() {
		return true;
	}

	/** Alles seit dem letzten Aufruf. */
	List<String> take() {
		final List<String> ret = new ArrayList<>(sent);
		sent.clear();
		return ret;
	}

	private final List<String> sent = new ArrayList<>();
}
