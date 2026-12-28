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

/**
 * Der Ausschnitt des eigenen Bildes: welche Stelle in der Mitte steht (0 bis 1,
 * bezogen auf Breite und Hoehe des Bildes) und wie stark es vergroessert ist.
 * Bei 1 fuellt es die Flaeche gerade.
 *
 * Kein fester Zuschnitt, denn derselbe Wert gilt hoch, quer und aufgeklappt.
 * Erst beim Zeichnen wird die Mitte so weit verschoben, dass kein Rand leer
 * bleibt ({@link #visibleCenter}).
 */
final class ImageCrop {

	static final ImageCrop CENTER = new ImageCrop(0.5f, 0.5f, 1);

	ImageCrop(float x, float y, float zoom) {
		this.x = limit(x, 0, 1);
		this.y = limit(y, 0, 1);
		this.zoom = limit(zoom, 1, MAX_ZOOM);
	}

	/** Das Gegenstueck zu toString(), alles andere ergibt die Mitte. */
	static ImageCrop fromString(String text) {
		if (text == null || text.length() == 0) {
			return CENTER;
		}
		final String[] parts = text.split(",");
		if (parts.length != 3) {
			return CENTER;
		}
		try {
			return new ImageCrop(Float.parseFloat(parts[0]),
					Float.parseFloat(parts[1]), Float.parseFloat(parts[2]));
		} catch (NumberFormatException e) {
			return CENTER;
		}
	}

	/** Bildpunkte je Punkt der Flaeche. */
	float getScale(float imageWidth, float imageHeight, float width,
			float height) {
		return zoom * Math.max(width / imageWidth, height / imageHeight);
	}

	float getX(float imageWidth, float width, float scale) {
		return visibleCenter(x, width / (imageWidth * scale));
	}

	float getY(float imageHeight, float height, float scale) {
		return visibleCenter(y, height / (imageHeight * scale));
	}

	/**
	 * Um dx, dy verschoben und um factor vergroessert, die Stelle unter dem
	 * Punkt focusX, focusY (von der Mitte der Flaeche aus) bleibt dabei liegen.
	 */
	ImageCrop transform(float dx, float dy, float factor, float focusX,
			float focusY, float imageWidth, float imageHeight, float width,
			float height) {
		final float before = getScale(imageWidth, imageHeight, width, height);
		final ImageCrop zoomed = new ImageCrop(x, y, zoom * factor);
		final float after = zoomed.getScale(imageWidth, imageHeight, width,
				height);
		return new ImageCrop(move(x, dx, focusX, imageWidth, width, before,
				after), move(y, dy, focusY, imageHeight, height, before, after),
				zoomed.zoom);
	}

	private static float move(float center, float delta, float focus,
			float image, float size, float before, float after) {
		final float shown = size / (image * after);
		if (shown >= FULL) {
			// Hier ist das Bild ganz zu sehen und nichts zu verschieben. Die
			// Mitte bleibt gemerkt, im anderen Format zaehlt sie.
			return center;
		}
		final float from = visibleCenter(center, size / (image * before));
		return visibleCenter(from + focus / (image * before)
				- (focus + delta) / (image * after), shown);
	}

	/** @param shown sichtbarer Anteil des Bildes in dieser Richtung */
	static float visibleCenter(float center, float shown) {
		return shown >= FULL ? 0.5f : limit(center, shown / 2, 1 - shown / 2);
	}

	/** Auch gegen NaN, das alle Vergleiche verneint. */
	private static float limit(float value, float min, float max) {
		return value >= min ? Math.min(value, max) : min;
	}

	/** Die Form, in der er in den Einstellungen steht */
	@Override
	public String toString() {
		return x + "," + y + "," + zoom;
	}

	private static final float MAX_ZOOM = 5;
	/** 1, bis auf die Rundung */
	private static final float FULL = 0.9999f;

	private final float x;
	private final float y;
	private final float zoom;
}
