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
package de.pskiwi.avrremote.models;

import java.util.Locale;

/**
 * Welcher Eintrag aus {@code @array/modelNames} passt zu dem, was der Receiver
 * in seiner UPnP-Beschreibung als {@code modelName} meldet ?
 *
 * Nur ein Vorschlag: der Anwender bestätigt ihn. Verglichen wird so, wie
 * {@link ModelConfigurator#createModel(String)} den Namen ohnehin behandelt -
 * Bindestriche und Anmerkung in Klammern zählen nicht -, dazu ohne Groß/Klein
 * und Leerzeichen. AVR-3310 und AVR-3808 melden wörtlich ihren Listeneintrag,
 * AVR-3313 und NR1605 stellen einen Stern davor ("*AVR-3313"); der fällt weg.
 * Weitere Regeln (Präfixe, regionale Varianten) erst, wenn ein Bericht sie
 * zeigt.
 */
public final class ModelSuggestion {

	private ModelSuggestion() {
	}

	/** Der passende Listeneintrag, oder null. */
	public static String match(String reportedModelName, String[] modelNames) {
		if (reportedModelName == null) {
			return null;
		}
		final String wanted = normalize(withoutStar(reportedModelName));
		if (wanted.length() == 0) {
			return null;
		}
		for (String name : modelNames) {
			if (wanted.equals(normalize(name))) {
				return name;
			}
		}
		return null;
	}

	/**
	 * Der Listeneintrag für das gemeldete Modell, wenn er ein anderer ist als
	 * der eingestellte, sonst null. Ohne Treffer in der Liste gibt es nichts zu
	 * empfehlen, das ist also ebenfalls null.
	 */
	public static String other(String reportedModelName, String selected,
			String[] modelNames) {
		final String match = match(reportedModelName, modelNames);
		return match == null || normalize(match).equals(normalize(selected)) ? null
				: match;
	}

	/** "*AVR-3313" -> "AVR-3313". Nur am gemeldeten Namen, die Liste hat keinen. */
	private static String withoutStar(String reported) {
		final String name = reported.trim();
		return name.startsWith("*") ? name.substring(1) : name;
	}

	/** "ASD-51 (experimental)" -> "ASD51" */
	static String normalize(String name) {
		final int p = name.indexOf('(');
		final String withoutRemark = p == -1 ? name : name.substring(0, p);
		return withoutRemark.replace("-", "").replace(" ", "").trim()
				.toUpperCase(Locale.US);
	}
}
