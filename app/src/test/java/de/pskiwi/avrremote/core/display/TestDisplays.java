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

import de.pskiwi.avrremote.core.display.DisplayManager.DisplayType;

/**
 * Eine Anzeige ohne Umweg über den gewählten Eingang, denn der fragt in den
 * Einstellungen nach und braucht dafür einen Context. Für Tests in anderen
 * Paketen; der Zugriff ist package-private.
 */
public final class TestDisplays {

	private TestDisplays() {
	}

	public static IDisplay get(DisplayManager manager, DisplayType type) {
		return manager.getDisplay(type);
	}
}
