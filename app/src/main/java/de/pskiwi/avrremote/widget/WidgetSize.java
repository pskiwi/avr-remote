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
package de.pskiwi.avrremote.widget;

import de.pskiwi.avrremote.R;

/** The arrangements of both widgets, which one is drawn depends on the space. */
enum WidgetSize {
	/** One row, without keys */
	Small(R.layout.widget_small, 180, 40, 0, true, true),
	/** The only one with a status line */
	Large(R.layout.widget_large, 180, 140, WidgetConfig.KEYS, true, true),
	/** Two columns, two rows: power and the key */
	Compact(R.layout.widget_compact, 100, 40, 1, false, false),
	/** The same with room for refreshing beside the value */
	CompactLow(R.layout.widget_compact, 135, 40, 1, false, false),
	/** The next one without mute and next title, where the keys would be too narrow */
	CompactNarrow(R.layout.widget_compact_tall, 100, 170, 1, true, false),
	/** Two columns and high enough for three rows */
	CompactTall(R.layout.widget_compact_tall, 135, 170, 1, true, true),
	/** Three columns, four on a narrow phone */
	CompactWide(R.layout.widget_compact_wide, 215, 110, 1, true, true),
	/** The same with room for a row of music keys */
	CompactWideTall(R.layout.widget_compact_wide, 215, 160, 1, true, true);

	private WidgetSize(int layout, int minWidth, int minHeight, int keys,
			boolean hasVolumeKeys, boolean hasMute) {
		this.layout = layout;
		this.minWidth = minWidth;
		this.minHeight = minHeight;
		this.keys = keys;
		this.hasVolumeKeys = hasVolumeKeys;
		this.hasMute = hasMute;
	}

	static WidgetSize[] of(boolean compact) {
		return compact ? new WidgetSize[] { Compact, CompactLow,
				CompactNarrow,
				CompactTall, CompactWide, CompactWideTall }
				: new WidgetSize[] { Small, Large };
	}

	/**
	 * The one that fits and is closest, as Android 12 and newer choose from
	 * {@link #of}; without one that fits the first, which is the smallest.
	 */
	static WidgetSize find(boolean compact, int width, int height) {
		final WidgetSize[] sizes = of(compact);
		WidgetSize ret = sizes[0];
		int best = Integer.MAX_VALUE;
		for (WidgetSize s : sizes) {
			final int dx = width - s.minWidth;
			final int dy = height - s.minHeight;
			if (dx >= 0 && dy >= 0 && dx * dx + dy * dy < best) {
				best = dx * dx + dy * dy;
				ret = s;
			}
		}
		return ret;
	}

	/** The music keys take a row, which needs a flatter one of its own here. */
	int getLayout(boolean musicRow) {
		return musicRow && this == CompactTall ? R.layout.widget_compact_music
				: layout;
	}

	boolean hasStatusLine() {
		return this == Large;
	}

	/** Room for a {@link MediaKey} beside the other key */
	boolean hasMusicKey() {
		return hasMusicRow() || this == Compact || this == CompactLow
				|| this == CompactWide;
	}

	/** Room for more than one, in a row of their own */
	boolean hasMusicRow() {
		return this == CompactTall || this == CompactWideTall;
	}

	/** Zone and time below each other */
	boolean hasTwoLinesBelowValue() {
		return minHeight > 40 && !hasStatusLine();
	}

	/** The others are too narrow for it. */
	boolean hasRefreshKey() {
		return this != Small && this != Compact && this != CompactNarrow;
	}

	/** Otherwise it has a place of its own. */
	boolean isRefreshBesideValue() {
		return this == Compact || this == CompactLow || this == CompactNarrow
				|| this == CompactTall;
	}

	private final int layout;
	/** dp */
	final int minWidth;
	/** dp */
	final int minHeight;
	/** How many of the chosen keys it has */
	final int keys;
	final boolean hasVolumeKeys;
	final boolean hasMute;
}
