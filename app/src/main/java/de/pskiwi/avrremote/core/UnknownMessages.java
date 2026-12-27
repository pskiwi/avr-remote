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
package de.pskiwi.avrremote.core;

import java.util.Map;
import java.util.TreeMap;

/**
 * Zählt Nachrichten, mit denen kein State etwas anfangen kann. Manche Receiver
 * schicken davon hunderte am Stück, und jede einzeln protokolliert verdrängte
 * den Rest des Ringpuffers. Welche es waren, steht trotzdem im Bericht.
 */
final class UnknownMessages {

	/** @return true, wenn eine dieser Art zum ersten Mal kommt */
	synchronized boolean add(InData data) {
		final String command = data.getCommandHead(COMMAND_LENGTH);
		final Integer count = counts.get(command);
		if (count == null && counts.size() >= MAX_COMMANDS) {
			return false;
		}
		counts.put(command, count == null ? 1 : count + 1);
		return count == null;
	}

	synchronized boolean isEmpty() {
		return counts.isEmpty();
	}

	/** Etwa "SSFUN:12 SSTPN:56". */
	@Override
	public synchronized String toString() {
		final StringBuilder ret = new StringBuilder();
		for (Map.Entry<String, Integer> e : counts.entrySet()) {
			ret.append(ret.length() > 0 ? " " : "").append(e.getKey())
					.append(":").append(e.getValue());
		}
		return ret.toString();
	}

	private final Map<String, Integer> counts = new TreeMap<String, Integer>();

	// Befehl und Unterbefehl, "SSFUN" oder "PSDYN"
	private static final int COMMAND_LENGTH = 5;
	private static final int MAX_COMMANDS = 100;
}
