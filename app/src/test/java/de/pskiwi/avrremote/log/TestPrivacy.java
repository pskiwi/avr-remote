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
package de.pskiwi.avrremote.log;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * Schaltet das Ersetzen im Log auch im Debug-Build ein und schneidet mit, was
 * dabei herauskommt. Für Tests in anderen Paketen; der Schalter in
 * {@link Privacy} ist package-private.
 */
public final class TestPrivacy implements ILogger, AutoCloseable {

	/** Bis {@link #close()} gilt für alle Log-Zeilen dasselbe wie im Release. */
	public TestPrivacy() {
		previous = Privacy.instance;
		Privacy.instance = active();
		Logger.setDelegate(this);
	}

	/** Eine eigene, die ersetzt. */
	public static Privacy active() {
		return new Privacy(true);
	}

	public List<String> getLines() {
		synchronized (lines) {
			return new ArrayList<>(lines);
		}
	}

	@Override
	public void debug(String s) {
		lines.add(s);
	}

	@Override
	public void info(String s) {
		lines.add(s);
	}

	@Override
	public void error(String s, Throwable x) {
		// Ringpuffer und Datei nehmen die Meldung mit, ersetzen darin aber nur
		// Adressen
		lines.add(s + (x == null ? "" : " -> "
				+ Privacy.get().addresses(x.toString())));
	}

	/** Logger.setDelegate() schließt den bisherigen Logger, ruft also zurück. */
	@Override
	public void close() {
		if (!closed) {
			closed = true;
			Privacy.instance = previous;
			Logger.setDelegate(ILogger.NULL_LOGGER);
		}
	}

	private boolean closed;
	private final Privacy previous;
	private final List<String> lines = Collections
			.synchronizedList(new ArrayList<>());
}
