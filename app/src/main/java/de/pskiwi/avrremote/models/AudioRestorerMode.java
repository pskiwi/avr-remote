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

/**
 * Wie der Audio Restorer angesprochen wird. Die Stufen heißen je nach
 * Generation anders, bei Marantz heißt auch die Funktion anders (M-DAX).
 */
public enum AudioRestorerMode {
	/** DEFAULT, bis etwa 2013 */
	RSTR_MODE("PSRSTR ", new String[] { "OFF", "MODE1", "MODE2", "MODE3" },
			new String[] { "OFF", "Restorer 64", "Restorer 96", "Restorer HQ" }),
	/** Denon ab 2014 */
	RSTR_MED("PSRSTR ", new String[] { "OFF", "LOW", "MED", "HI" },
			new String[] { "OFF", "Low", "Medium", "High" }),
	/** Marantz 2010: MID statt MED */
	RSTR_MID("PSRSTR ", new String[] { "OFF", "LOW", "MID", "HI" },
			new String[] { "OFF", "Low", "Medium", "High" }),
	/** Marantz ab 2011 */
	MDAX("PSMDAX ", new String[] { "OFF", "LOW", "MID", "HI" },
			new String[] { "OFF", "Low", "Medium", "High" });

	private AudioRestorerMode(String command, String[] values, String[] desc) {
		this.command = command;
		this.values = values;
		this.desc = desc;
	}

	public String getCommand() {
		return command;
	}

	public String[] getValues() {
		return values;
	}

	public String[] getDesc() {
		return desc;
	}

	private final String command;
	private final String[] values;
	private final String[] desc;
}
