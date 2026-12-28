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

import java.util.Arrays;

import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorFilter;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PixelFormat;
import android.graphics.Rect;
import android.graphics.RectF;
import android.graphics.drawable.Drawable;

/**
 * Ein Bild als Hintergrund, das eigene oder ein mitgeliefertes: es fuellt die Flaeche im richtigen
 * Seitenverhaeltnis, und welcher Teil zu sehen ist, sagt der ImageCrop. Ein
 * BitmapDrawable wuerde es auf die Flaeche verzerren.
 *
 * Helle Bilder werden abgedunkelt, denn die Schrift darauf ist immer weiss.
 */
final class OwnImageDrawable extends Drawable {

	/** @param upright richtet das Bild auf, siehe DrawableLoader */
	OwnImageDrawable(Bitmap bitmap, Matrix upright) {
		this(bitmap, upright, dim(brightness(bitmap)),
				ImageCrop.CENTER);
	}

	private OwnImageDrawable(Bitmap bitmap, Matrix upright, int dim,
			ImageCrop crop) {
		this.bitmap = bitmap;
		this.upright = upright;
		this.dim = dim;
		this.crop = crop;
		image = new RectF(0, 0, bitmap.getWidth(), bitmap.getHeight());
		upright.mapRect(image);
	}

	/** Dasselbe Bild fuer eine weitere Flaeche. */
	OwnImageDrawable copy(ImageCrop crop) {
		return new OwnImageDrawable(bitmap, upright, dim, crop);
	}

	ImageCrop getCrop() {
		return crop;
	}

	/** Siehe ImageCrop.transform() */
	void transform(float dx, float dy, float factor, float focusX,
			float focusY) {
		crop = crop.transform(dx, dy, factor, focusX, focusY, image.width(),
				image.height(), getBounds().width(), getBounds().height());
		onBoundsChange(getBounds());
		invalidateSelf();
	}

	@Override
	protected void onBoundsChange(Rect bounds) {
		final float scale = crop.getScale(image.width(), image.height(),
				bounds.width(), bounds.height());
		matrix.set(upright);
		matrix.postTranslate(-image.left - image.width()
				* crop.getX(image.width(), bounds.width(), scale), -image.top
				- image.height()
				* crop.getY(image.height(), bounds.height(), scale));
		matrix.postScale(scale, scale);
		matrix.postTranslate(bounds.exactCenterX(), bounds.exactCenterY());
	}

	@Override
	public void draw(Canvas canvas) {
		canvas.save();
		canvas.clipRect(getBounds());
		canvas.drawBitmap(bitmap, matrix, paint);
		canvas.drawColor(Color.argb(dim, 0, 0, 0));
		canvas.restore();
	}

	/**
	 * So viel Schwarz (0 bis 255), dass weisse Schrift rund den Kontrast 4:1
	 * hat. Den hat sie auf Grau bis TEXT_SAFE; dunkle Bilder bleiben, wie sie
	 * sind.
	 */
	static int dim(int brightness) {
		return brightness <= TEXT_SAFE ? 0 : 255 - 255 * TEXT_SAFE
				/ brightness;
	}

	/** Die hellen Stellen zaehlen, bis auf die hellsten fuenf Prozent. */
	private static int brightness(Bitmap bitmap) {
		final int size = 32;
		final Bitmap small = Bitmap.createScaledBitmap(bitmap, size, size, true);
		final int[] pixels = new int[size * size];
		small.getPixels(pixels, 0, size, 0, 0, size, size);
		for (int i = 0; i < pixels.length; i++) {
			final int p = pixels[i];
			pixels[i] = (Color.red(p) * 299 + Color.green(p) * 587
					+ Color.blue(p) * 114) / 1000;
		}
		Arrays.sort(pixels);
		return pixels[pixels.length * 19 / 20];
	}

	@Override
	public void setAlpha(int alpha) {
		paint.setAlpha(alpha);
	}

	@Override
	public void setColorFilter(ColorFilter filter) {
		paint.setColorFilter(filter);
	}

	@Override
	public int getOpacity() {
		return bitmap.hasAlpha() ? PixelFormat.TRANSLUCENT
				: PixelFormat.OPAQUE;
	}

	private static final int TEXT_SAFE = 130;

	private final Bitmap bitmap;
	private final Matrix upright;
	private final int dim;
	/** Masse des aufgerichteten Bildes */
	private final RectF image;
	private ImageCrop crop;
	private final Matrix matrix = new Matrix();
	private final Paint paint = new Paint(Paint.FILTER_BITMAP_FLAG
			| Paint.ANTI_ALIAS_FLAG);
}
