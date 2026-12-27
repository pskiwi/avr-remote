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

import java.text.DateFormat;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.Date;
import java.util.Deque;
import java.util.Locale;

/**
 * Die letzten Verbindungsversuche für den Feedback-Bericht, getrennt vom
 * Ringpuffer des Logs: der reicht bei stehender Verbindung oft keine Minute
 * zurück, und dann ist gerade der Abbruch verdrängt, um den es geht.
 *
 * Gleiche Ergebnisse hintereinander werden gezählt statt wiederholt. Ein
 * ausgeschalteter Receiver ergibt alle paar Sekunden denselben Fehlversuch und
 * schöbe sonst alles davor hinaus.
 */
public final class ConnectionHistory {

	private static final class Entry {

		private Entry(String result, long time) {
			this.result = result;
			first = time;
		}

		private final String result;
		private final long first;
		private long last;
		private long millis;
		private int count;
	}

	/**
	 * @param millis
	 *            wie lange es gedauert hat, oder negativ
	 */
	public void add(String result, long millis) {
		add(result, millis, System.currentTimeMillis());
	}

	/** Mit eigener Zeit nur für ConnectionHistoryTest. */
	synchronized void add(String result, long millis, long time) {
		Entry e = entries.peekLast();
		if (e == null || !e.result.equals(result)) {
			e = new Entry(result, time);
			entries.addLast(e);
			if (entries.size() > MAX_ENTRIES) {
				entries.removeFirst();
			}
		}
		e.last = time;
		e.millis = millis;
		e.count++;
	}

	/**
	 * Typ und Meldung. Ohne die Portnummern: die eigene ist bei jedem Versuch
	 * eine andere, und zwei gleiche Fehler sähen verschieden aus.
	 */
	public static String describe(Throwable x) {
		return x.toString().replaceAll(" \\(port \\d+\\)", "");
	}

	/** Älteste zuerst, eine Zeile pro Eintrag. */
	@Override
	public synchronized String toString() {
		if (entries.isEmpty()) {
			return "none\n";
		}
		final DateFormat format = new SimpleDateFormat("MM-dd HH:mm:ss",
				Locale.US);
		final StringBuilder ret = new StringBuilder();
		for (Entry e : entries) {
			ret.append(format.format(new Date(e.first)));
			if (e.count > 1) {
				ret.append(" - ").append(format.format(new Date(e.last)))
						.append(" (").append(e.count).append("x)");
			}
			ret.append(" ").append(e.result);
			if (e.millis >= 0) {
				ret.append(" [").append(e.millis).append(" ms]");
			}
			ret.append("\n");
		}
		return ret.toString();
	}

	private final Deque<Entry> entries = new ArrayDeque<Entry>();

	static final int MAX_ENTRIES = 20;
}
