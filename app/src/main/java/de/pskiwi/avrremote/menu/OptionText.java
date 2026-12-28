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
package de.pskiwi.avrremote.menu;

import android.content.Context;
import de.pskiwi.avrremote.R;

/**
 * Uebersetzt die Werte einer Option fuer die Anzeige. Die Werte kommen aus den
 * Modellen und den Antworten des Receivers und sind englisch; was nicht in der
 * Liste steht, ist ein Name ("AUDYSSEY", "PL2X CINEMA") und bleibt.
 */
final class OptionText {

	private OptionText() {
	}

	static String[] translate(Context ctx, String[] texts) {
		final String[] ret = new String[texts.length];
		for (int i = 0; i < texts.length; i++) {
			ret[i] = translate(ctx, texts[i]);
		}
		return ret;
	}

	static String translate(Context ctx, String text) {
		final String[] values = ctx.getResources().getStringArray(
				R.array.optionValues);
		for (int i = 0; i < values.length; i++) {
			if (values[i].equals(text)) {
				return ctx.getResources().getStringArray(
						R.array.optionValueNames)[i];
			}
		}
		return text;
	}
}
