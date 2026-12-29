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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

/** Nur das Rechnen; Bitmaps und Canvas gibt es auf der JVM nicht. */
public final class DrawableLoaderTest {

	/** Auch beschnitten soll das Bild nicht vergroessert werden muessen. */
	@Test
	public void shortSideStillCoversTheScreen() {
		assertEquals(1, DrawableLoader.sampleSize(4080, 3072, 2400));
		assertEquals(2, DrawableLoader.sampleSize(8160, 6144, 2400));
		assertEquals(1, DrawableLoader.sampleSize(800, 600, 2400));
		assertEquals(1, DrawableLoader.sampleSize(6000, 2000, 2400));
	}

	/** Ein Canvas nimmt Bitmaps ab rund 100 MB nicht mehr an. */
	@Test
	public void bitmapStaysDrawable() {
		for (int w = 1000; w <= 20000; w += 500) {
			for (int h = 1000; h <= 20000; h += 500) {
				final long s = DrawableLoader.sampleSize(w, h, 2400);
				assertTrue(w + "x" + h, (w / s) * (h / s) * 4 < 100000000);
			}
		}
	}

	@Test
	public void onlyBrightImagesAreDimmed() {
		assertEquals(0, OwnImageDrawable.dim(0));
		assertEquals(0, OwnImageDrawable.dim(130));
		for (int brightness = 131; brightness < 256; brightness++) {
			final int left = brightness
					* (255 - OwnImageDrawable.dim(brightness)) / 255;
			assertTrue("" + brightness, left >= 128 && left <= 130);
		}
	}
}
