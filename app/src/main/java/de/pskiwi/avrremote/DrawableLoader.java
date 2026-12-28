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
import android.graphics.Matrix;
import android.media.ExifInterface;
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
	OwnImageDrawable getDrawable(Context ctx, String uri, ImageCrop crop) {
		// passt der Cache ?
		if (uri != null && uri.equals(cachedURI) && cachedDrawable != null) {
			Logger.info("DrawableLoader:got own image from cache");
			return cachedDrawable.copy(crop);
		}
		// vorsorglich löschen, um nicht in einen falschen Status zu geraten
		clearCache();

		cachedDrawable = loadImageFromUri(ctx, uri);
		cachedURI = uri;
		return cachedDrawable == null ? null : cachedDrawable.copy(crop);
	}

	private static OwnImageDrawable loadImageFromUri(Context ctx, String uri) {
		try {
			Logger.info("DrawableLoader:load own image ...");
			final OwnImageDrawable drawable = decode(ctx, Uri.parse(uri));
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
	private static OwnImageDrawable decode(Context ctx, Uri uri) throws IOException {
		final BitmapFactory.Options options = new BitmapFactory.Options();
		options.inJustDecodeBounds = true;
		try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
			BitmapFactory.decodeStream(in, null, options);
		}
		final DisplayMetrics display = ctx.getResources().getDisplayMetrics();
		options.inSampleSize = sampleSize(
				options.outWidth, options.outHeight,
				Math.max(display.widthPixels, display.heightPixels));
		options.inJustDecodeBounds = false;
		final Matrix upright = "image/jpeg".equals(options.outMimeType) ? upright(
				ctx, uri) : new Matrix();
		try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
			final Bitmap bitmap = BitmapFactory.decodeStream(in, null, options);
			if (bitmap == null) {
				return null;
			}
			// fuer das kleine Feld in der Auswahl, sonst flimmern Kanten
			bitmap.setHasMipMap(true);
			return new OwnImageDrawable(bitmap, upright);
		}
	}

	/**
	 * Die Kamera speichert Fotos quer und schreibt die Drehung dazu, und
	 * BitmapFactory beachtet sie nur bei HEIF. Deshalb nur fuer JPEG, sonst
	 * wuerde doppelt gedreht.
	 */
	private static Matrix upright(Context ctx, Uri uri) {
		final Matrix ret = new Matrix();
		final int orientation;
		try (InputStream in = ctx.getContentResolver().openInputStream(uri)) {
			orientation = new ExifInterface(in).getAttributeInt(
					ExifInterface.TAG_ORIENTATION,
					ExifInterface.ORIENTATION_NORMAL);
		} catch (IOException | RuntimeException e) {
			// ohne die Meldung, darin steht der Pfad des Bildes
			Logger.error("DrawableLoader:no orientation "
					+ e.getClass().getName(), null);
			return ret;
		}
		if (orientation == ExifInterface.ORIENTATION_FLIP_HORIZONTAL) {
			ret.setScale(-1, 1);
		} else if (orientation == ExifInterface.ORIENTATION_ROTATE_180) {
			ret.setRotate(180);
		} else if (orientation == ExifInterface.ORIENTATION_FLIP_VERTICAL) {
			ret.setScale(1, -1);
		} else if (orientation == ExifInterface.ORIENTATION_TRANSPOSE) {
			ret.setRotate(90);
			ret.postScale(-1, 1);
		} else if (orientation == ExifInterface.ORIENTATION_ROTATE_90) {
			ret.setRotate(90);
		} else if (orientation == ExifInterface.ORIENTATION_TRANSVERSE) {
			ret.setRotate(-90);
			ret.postScale(-1, 1);
		} else if (orientation == ExifInterface.ORIENTATION_ROTATE_270) {
			ret.setRotate(-90);
		}
		return ret;
	}

	/**
	 * Zweierpotenz, mit der auch die kurze Seite nicht kleiner als der
	 * Bildschirm wird, es sei denn, das Bild waere dann zu gross zum Zeichnen.
	 */
	static int sampleSize(int width, int height, int screen) {
		int ret = 1;
		while (screen > 0 && Math.min(width, height) / (ret * 2) >= screen
				|| (long) (width / ret) * (height / ret) > MAX_PIXELS) {
			ret *= 2;
		}
		return ret;
	}

	/** 80 MB */
	private static final int MAX_PIXELS = 20000000;

	private String cachedURI;
	private OwnImageDrawable cachedDrawable;

}
