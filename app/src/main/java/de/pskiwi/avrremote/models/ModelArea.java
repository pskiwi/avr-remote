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

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

public enum ModelArea {
	Europe, NorthAmerica, Japan, China, Other;

	/**
	 * Die Region, nach der sich die App richtet: die von Hand gewählte vor der,
	 * die der Receiver nennt, und erst dann das Land des Telefons.
	 *
	 * @param selected Eintrag aus {@code @array/regions}, leer für "Automatisch"
	 * @param reported was der Receiver gemeldet hat, oder null
	 */
	static ModelArea resolve(String selected, ModelArea reported) {
		// "North America" -> "NorthAmerica"
		final String name = selected.replace(" ", "").trim();
		if (name.length() > 0) {
			return valueOf(name);
		}
		return reported != null ? reported : autoDetect();
	}

	/**
	 * Übersetzt das Feld {@code SalesArea} aus
	 * {@code formMainZone_MainZoneXml.xml}, oder null, wenn es fehlt oder nichts
	 * Bekanntes enthält.
	 *
	 * Eine Beschreibung des Feldes gibt es nicht. 0 und 1 sind an Mitschnitten
	 * abgelesen, in denen daneben eine Region im Klartext steht ("USA", "EUR").
	 * Dort kommen auch 4 und 6 vor, je einmal neben "EUR". Das reicht nicht, um
	 * sie auf Europa festzulegen: es gilt dann weiter das Land des Telefons.
	 */
	public static ModelArea fromSalesArea(String salesArea) {
		final String value = salesArea.trim();
		if ("0".equals(value)) {
			return NorthAmerica;
		}
		if ("1".equals(value)) {
			return Europe;
		}
		return null;
	}

	private static ModelArea autoDetect() {
		return fromCountry(Locale.getDefault().getCountry());
	}

	/**
	 * @param country Ländercode nach ISO 3166. Leer, wenn die Spracheinstellung
	 *            kein Land nennt.
	 */
	static ModelArea fromCountry(String country) {
		// Locale.ROOT: im Türkischen würde aus "IT" sonst kein "it"
		final String c = country.toLowerCase(Locale.ROOT);
		if (NORTH_AMERICA.contains(c)) {
			return NorthAmerica;
		}
		if (EUROPE.contains(c)) {
			return Europe;
		}
		if ("jp".equals(c)) {
			return Japan;
		}
		if ("cn".equals(c)) {
			return China;
		}
		return Other;
	}

	private static Set<String> countries(String codes) {
		return Collections.unmodifiableSet(new HashSet<String>(Arrays
				.asList(codes.split(" "))));
	}

	private static final Set<String> NORTH_AMERICA = countries("us ca");
	private static final Set<String> EUROPE = countries(
			// EU
			"at be bg cy cz de dk ee es fi fr gr hr hu ie it lt lu lv mt nl pl"
					+ " pt ro se si sk"
					// EFTA, Großbritannien und die Kleinstaaten
					+ " ch is li no gb uk ad mc sm va"
					// übriges Südost- und Osteuropa
					+ " al ba md me mk rs ua xk");
}
