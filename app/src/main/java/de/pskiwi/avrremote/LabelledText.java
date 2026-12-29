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
package de.pskiwi.avrremote;

import android.text.SpannableStringBuilder;
import android.text.Spanned;
import android.text.TextPaint;
import android.text.style.CharacterStyle;
import android.text.style.RelativeSizeSpan;
import android.text.style.TypefaceSpan;

/** Wert mit einer kleineren, zurueckgenommenen Beschriftung in eigener Zeile. */
public final class LabelledText {

	/**
	 * Nimmt die Schriftfarbe der View zurueck, statt eine eigene zu setzen:
	 * eine feste bliebe auf einem abgeschalteten Knopf heller als der Wert.
	 */
	private static final class DimSpan extends CharacterStyle {
		@Override
		public void updateDrawState(TextPaint tp) {
			tp.setAlpha(tp.getAlpha() * 3 / 4);
		}
	}

	private LabelledText() {
	}

	/** Fuer Knoepfe: Bezeichnung oben, Wert groesser darunter. */
	public static CharSequence labelAbove(String label, String value) {
		final SpannableStringBuilder ret = new SpannableStringBuilder();
		append(ret, label, new RelativeSizeSpan(0.87f), new DimSpan());
		ret.append("\n");
		append(ret, value, new RelativeSizeSpan(1.2f), new TypefaceSpan(
				"sans-serif-medium"));
		return ret;
	}

	/** Fuer die Lautstaerke: "-38.0 dB" mit der Einheit klein darunter. */
	public static CharSequence unitBelow(String text) {
		final int unit = text.indexOf(' ');
		final SpannableStringBuilder ret = new SpannableStringBuilder();
		append(ret, unit < 0 ? text : text.substring(0, unit),
				new TypefaceSpan("sans-serif-medium"));
		if (unit >= 0) {
			ret.append("\n");
			append(ret, text.substring(unit + 1), new RelativeSizeSpan(0.5f),
					new DimSpan());
		}
		return ret;
	}

	private static void append(SpannableStringBuilder ret, String text,
			Object... spans) {
		final int start = ret.length();
		ret.append(text);
		for (Object span : spans) {
			ret.setSpan(span, start, ret.length(),
					Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
		}
	}

}
