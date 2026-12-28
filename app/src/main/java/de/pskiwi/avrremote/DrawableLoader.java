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

import java.io.IOException;
import java.io.InputStream;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.net.Uri;
import android.util.DisplayMetrics;
import de.pskiwi.avrremote.log.Logger;

/** Laden von Drawables über URI mit Cache für ein Element */
public final class DrawableLoader {

	public void clearCache() {
		cachedDrawable = null;
		cachedURI = null;
	}

	// Laden mit Cache
	public Drawable getDrawable(Context ctx, String uri) {
		// passt der Cache ?
		if (uri != null && uri.equals(cachedURI) && cachedDrawable != null) {
			Logger.info("DrawableLoader:got own image from cache");
			return cachedDrawable;
		}
		// vorsorglich löschen, um nicht in einen falschen Status zu geraten
		clearCache();

		cachedDrawable = loadImageFromUri(ctx, uri);
		cachedURI = uri;
		return cachedDrawable;
	}

	private static Drawable loadImageFromUri(Context ctx, String uri) {
		try {
			Logger.info("DrawableLoader:load own image ...");
			final Drawable drawable = decode(ctx, Uri.parse(uri));
			Logger.info("DrawableLoader:loaded own image : " + drawable);
			return drawable;

		} catch (Throwable e) {

			// nur der Typ: in der Meldung steht der Pfad des Bildes
			Logger.error("DrawableLoader:load own image failed "
					+ e.getClass().getName(), null);

			return null;
		}

	}

	/**
	 * Verkleinert auf etwa die Bildschirmgroesse: ein Canvas nimmt Bitmaps ab
	 * rund 100 MB nicht mehr an, und das Foto einer Handykamera kommt darueber.
	 */
	private static Drawable decode(Context ctx, Uri uri) throws IOException {
		final BitmapFactory.Options options = new BitmapFactory.Options();
		options.inJustDecodeBounds = true;
		try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
			BitmapFactory.decodeStream(in, null, options);
		}
		final DisplayMetrics display = ctx.getResources().getDisplayMetrics();
		options.inSampleSize = sampleSize(
				Math.max(options.outWidth, options.outHeight),
				Math.max(display.widthPixels, display.heightPixels));
		options.inJustDecodeBounds = false;
		try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
			final Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
			return bitmap == null ? null : new BitmapDrawable(
					ctx.getResources(), bitmap);
		}
	}

	/** Zweierpotenz, mit der das Bild nicht kleiner als der Bildschirm wird. */
	static int sampleSize(int image, int screen) {
		int ret = 1;
		while (screen > 0 && image / (ret * 2) >= screen) {
			ret *= 2;
		}
		return ret;
	}

	private String cachedURI;
	private Drawable cachedDrawable;

}
