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

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import de.pskiwi.avrremote.core.ZoneState.AbstractManualSelect;
import de.pskiwi.avrremote.log.Logger;

/**
 * Fragt den aktuellen Wert einer Option und wartet darauf.
 *
 * Kommt nichts, fragt sie nach: während ein Receiver Eingang oder
 * Surround-Modus wechselt, überhört er Fragen, ein AVR-3310 rund 1,5 Sekunden
 * lang. Ein Receiver, der die Option nicht kennt, antwortet nie. Deshalb ist
 * nach {@link #ATTEMPTS} Fragen Schluss, zusammen drei Sekunden.
 */
public final class StateQuery {

	/** Verwirft den bekannten Wert und stellt die erste Frage. */
	public StateQuery(ZoneState zone, AbstractManualSelect state) {
		this.zone = zone;
		this.state = state;
		state.reset();
		// fragt selbst, weil der Wert jetzt fehlt
		zone.<AbstractManualSelect> setListener(s -> {
			// wird im GUI-Thread aufgerufen.
			Logger.info("got result :" + s.getSelected());
			result = s.getSelected();
			latch.countDown();
		}, state.getClass(), false);
	}

	/**
	 * Blockiert, also nicht im GUI-Thread. null, wenn keine Antwort kam, "n/d",
	 * wenn dabei die Verbindung abriss.
	 */
	public String await() {
		try {
			for (int i = 1; !latch.await(INTERVAL, TimeUnit.MILLISECONDS)
					&& i < ATTEMPTS; i++) {
				Logger.info("no answer, query again :" + state);
				zone.updateState(state.getClass());
			}
		} catch (InterruptedException e) {
			// dann ohne Antwort
		} finally {
			zone.removeListener(state.getClass());
		}
		return result;
	}

	static final int ATTEMPTS = 3;
	private static final int INTERVAL = 1000;

	private final ZoneState zone;
	private final AbstractManualSelect state;
	private final CountDownLatch latch = new CountDownLatch(1);
	private volatile String result;
}
