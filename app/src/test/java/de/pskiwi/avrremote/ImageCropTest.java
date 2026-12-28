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

import java.util.Random;

import org.junit.Test;

public final class ImageCropTest {

	@Test
	public void storedValueComesBack() {
		final ImageCrop crop = new ImageCrop(0.25f, 0.7f, 2.5f);
		assertEquals(crop.toString(), ImageCrop.fromString(crop.toString())
				.toString());
	}

	@Test
	public void anythingElseIsTheCenter() {
		for (String s : new String[] { null, "", "1", "a,b,c", "0.1,0.2" }) {
			assertEquals(ImageCrop.CENTER.toString(), ImageCrop.fromString(s)
					.toString());
		}
		assertEquals("0.0,1.0,1.0", ImageCrop.fromString("NaN,7,-3")
				.toString());
	}

	/** Leere Raender darf es nie geben, egal in welchem Format. */
	@Test
	public void imageAlwaysCoversTheScreen() {
		final Random random = new Random(1);
		final float[][] images = { { 4000, 3000 }, { 3000, 4000 },
				{ 9000, 1000 }, { 500, 500 } };
		final float[][] screens = { { 1080, 2400 }, { 2400, 1080 },
				{ 2000, 2100 } };
		for (float[] image : images) {
			ImageCrop crop = ImageCrop.CENTER;
			for (int i = 0; i < 2000; i++) {
				final float[] screen = screens[random.nextInt(3)];
				crop = crop.transform(random.nextInt(2001) - 1000,
						random.nextInt(2001) - 1000,
						0.5f + 1.5f * random.nextFloat(),
						random.nextInt(1000) - 500, random.nextInt(1000) - 500,
						image[0], image[1], screen[0], screen[1]);
				for (float[] s : screens) {
					final float scale = crop.getScale(image[0], image[1], s[0],
							s[1]);
					covers(crop.getX(image[0], s[0], scale), image[0] * scale,
							s[0]);
					covers(crop.getY(image[1], s[1], scale), image[1] * scale,
							s[1]);
				}
			}
		}
	}

	private static void covers(float center, float image, float screen) {
		assertTrue(center * image >= screen / 2 - 1);
		assertTrue((1 - center) * image >= screen / 2 - 1);
	}

	@Test
	public void dragFollowsTheFinger() {
		// 4000x3000 auf 1080x2400: Massstab 0,8, das Bild ist 3200 breit
		final ImageCrop crop = ImageCrop.CENTER.transform(320, 0, 1, 0, 0,
				4000, 3000, 1080, 2400);
		assertEquals(0.4f, crop.getX(4000, 1080, 0.8f), 0.001f);
		assertEquals(0.5f, crop.getY(3000, 2400, 0.8f), 0.001f);
	}

	@Test
	public void zoomKeepsThePointUnderTheFingers() {
		final ImageCrop crop = ImageCrop.CENTER.transform(0, 0, 2, 200, 300,
				4000, 3000, 1080, 2400);
		final float scale = crop.getScale(4000, 3000, 1080, 2400);
		assertEquals(1.6f, scale, 0.001f);
		assertEquals(0.5f + 200 / 3200f, crop.getX(4000, 1080, scale) + 200
				/ (4000 * scale), 0.001f);
		assertEquals(0.5f + 300 / 2400f, crop.getY(3000, 2400, scale) + 300
				/ (3000 * scale), 0.001f);
	}

	/** Hoch verschoben, quer verschoben: das eine nimmt das andere nicht weg. */
	@Test
	public void otherDirectionIsRemembered() {
		final ImageCrop crop = ImageCrop.CENTER.transform(320, 0, 1, 0, 0,
				4000, 3000, 1080, 2400).transform(0, 90, 1, 0, 0, 4000, 3000,
				2400, 1080);
		assertEquals(0.4f, crop.getX(4000, 1080, 0.8f), 0.001f);
		assertEquals(0.45f, crop.getY(3000, 1080, 0.6f), 0.001f);
	}
}
