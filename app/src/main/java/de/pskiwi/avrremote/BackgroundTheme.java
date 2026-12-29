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

import android.content.Context;
import android.graphics.Matrix;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import de.pskiwi.avrremote.log.Logger;

public enum BackgroundTheme {
	Default(R.drawable.background_default), Black(R.drawable.background_black), Gray(
			R.drawable.background_gray), Red(R.drawable.background_red), Custom(
			R.drawable.background_black), Water(R.drawable.background_water), Metal(
			R.drawable.background_metal), MetalLight(
			R.drawable.background_metal_light), Fire(
			R.drawable.background_fire), Speaker(
			R.drawable.background_speaker);

	public int getResource() {
		return resource;
	}

	/**
	 * Die Bilder (Feuer, Lautsprecher) beschnitten: auf einem fast
	 * quadratischen Bildschirm, etwa aufgeklappt, waere der Lautsprecher sonst
	 * ein Ei. Verlaeufe duerfen sich dehnen.
	 */
	Drawable getDrawable(Context ctx) {
		final Drawable drawable = ctx.getDrawable(resource);
		if (!(drawable instanceof BitmapDrawable)) {
			return drawable;
		}
		return new OwnImageDrawable(((BitmapDrawable) drawable).getBitmap(),
				new Matrix()).copy(this == Fire ? BOTTOM : ImageCrop.CENTER);
	}

	private BackgroundTheme(int resource) {
		this.resource = resource;
	}

	public static BackgroundTheme fromString(String s) {
		return convertTheme(s);
	}

	private static BackgroundTheme convertTheme(String s) {
		if (s == null || s.length() == 0) {
			return Default;
		}
		try {
			return valueOf(s);
		} catch (IllegalArgumentException x) {
			Logger.error("illegal argument:" + s, x);
			return Default;
		}
	}

	/** Die Glut liegt am unteren Rand. */
	private static final ImageCrop BOTTOM = new ImageCrop(0.5f, 1, 1);

	private final int resource;
}
