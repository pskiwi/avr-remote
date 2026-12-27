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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import java.util.Locale;

import org.junit.After;
import org.junit.Test;

import de.pskiwi.avrremote.http.AVRXMLInfo;

/** Reihenfolge und Quellen der Region: Auswahl, Receiver, Telefon. */
public final class ModelAreaTest {

	private final Locale defaultLocale = Locale.getDefault();

	@After
	public void restoreLocale() {
		Locale.setDefault(defaultLocale);
	}

	@Test
	public void selectionWinsOverReceiverAndPhone() {
		Locale.setDefault(Locale.GERMANY);
		assertEquals(ModelArea.NorthAmerica,
				ModelArea.resolve("North America", ModelArea.Europe));
	}

	@Test
	public void receiverWinsOverPhone() {
		// der Anlass: Telefon auf "English (US)", Receiver in Europa gekauft
		Locale.setDefault(Locale.US);
		assertEquals(ModelArea.Europe,
				ModelArea.resolve("", ModelArea.Europe));
	}

	@Test
	public void phoneDecidesWithoutTheOthers() {
		Locale.setDefault(Locale.US);
		assertEquals(ModelArea.NorthAmerica, ModelArea.resolve("", null));
		Locale.setDefault(Locale.GERMANY);
		assertEquals(ModelArea.Europe, ModelArea.resolve("", null));
	}

	@Test
	public void localeWithoutCountryIsNotNorthAmerica() {
		// "us|ca".contains("") war true
		Locale.setDefault(Locale.ENGLISH);
		assertEquals(ModelArea.Other, ModelArea.resolve("", null));
	}

	@Test
	public void countries() {
		assertEquals(ModelArea.NorthAmerica, ModelArea.fromCountry("CA"));
		assertEquals(ModelArea.Europe, ModelArea.fromCountry("IE"));
		assertEquals(ModelArea.Europe, ModelArea.fromCountry("GB"));
		assertEquals(ModelArea.Japan, ModelArea.fromCountry("JP"));
		assertEquals(ModelArea.China, ModelArea.fromCountry("CN"));
		assertEquals(ModelArea.Other, ModelArea.fromCountry("AU"));
	}

	@Test
	public void countryDoesNotDependOnTheLanguage() {
		// im Türkischen ist "IT".toLowerCase() nicht "it"
		Locale.setDefault(new Locale("tr", "TR"));
		assertEquals(ModelArea.Europe, ModelArea.fromCountry("IT"));
	}

	@Test
	public void salesArea() {
		assertEquals(ModelArea.NorthAmerica, ModelArea.fromSalesArea("0"));
		assertEquals(ModelArea.Europe, ModelArea.fromSalesArea("1 "));
		// gesehen, aber nicht sicher zugeordnet
		assertNull(ModelArea.fromSalesArea("4"));
		assertNull(ModelArea.fromSalesArea("6"));
	}

	@Test
	public void salesAreaFromStatusPage() {
		final AVRXMLInfo info = new AVRXMLInfo();
		assertNull(ModelArea.fromSalesArea(info.getSalesArea()));
		info.add("SalesArea", "1");
		assertEquals(ModelArea.Europe,
				ModelArea.fromSalesArea(info.getSalesArea()));
	}
}
