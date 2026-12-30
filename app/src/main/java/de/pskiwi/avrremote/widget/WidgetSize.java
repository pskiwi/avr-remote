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
	Small(R.layout.widget_small, 180, 40, 0, true, true, Refresh.None),
	/** The same with room for refreshing at the end of the row */
	SmallWide(R.layout.widget_small, 290, 40, 0, true, true, Refresh.Top),
	/** With a status line */
	Large(R.layout.widget_large, 180, 140, WidgetConfig.KEYS, true, true,
			Refresh.Below),
	/** The same with refreshing at the end of the first row */
	LargeWide(R.layout.widget_large, 290, 140, WidgetConfig.KEYS, true, true,
			Refresh.Top),
	/** Two columns, two rows: power and the key */
	Compact(R.layout.widget_compact, 100, 40, 1, false, false, Refresh.None),
	/** The same with room for refreshing beside the value */
	CompactLow(R.layout.widget_compact, 135, 40, 1, false, false,
			Refresh.Top),
	/** The next one without mute and next title, where the keys would be too narrow */
	CompactNarrow(R.layout.widget_compact_tall, 100, 170, 1, true, false,
			Refresh.None),
	/** Two columns and high enough for three rows */
	CompactTall(R.layout.widget_compact_tall, 135, 170, 1, true, true,
			Refresh.Top),
	/** Three columns, four on a narrow phone, and too low for the others */
	CompactWide(R.layout.widget_compact_wide, 215, 110, 1, true, true,
			Refresh.Below),
	/** The same with refreshing at the end of the first row */
	CompactWider(R.layout.widget_compact_wide, 245, 110, 1, true, true,
			Refresh.Top),
	/** As CompactTall, or a high one would be closer to CompactWide ... */
	CompactWideTall(R.layout.widget_compact_tall, 215, 170, 1, true, true,
			Refresh.Top),
	/** ... or to CompactWider, see {@link #find} */
	CompactWiderTall(R.layout.widget_compact_tall, 245, 170, 1, true, true,
			Refresh.Top);

	/** At the top right wherever there is room for it */
	enum Refresh {
		None, Top, Below
	}

	private WidgetSize(int layout, int minWidth, int minHeight, int keys,
			boolean hasVolumeKeys, boolean hasMute, Refresh refresh) {
		this.layout = layout;
		this.minWidth = minWidth;
		this.minHeight = minHeight;
		this.keys = keys;
		this.hasVolumeKeys = hasVolumeKeys;
		this.hasMute = hasMute;
		this.refresh = refresh;
	}

	static WidgetSize[] of(boolean compact) {
		return compact ? new WidgetSize[] { Compact, CompactLow,
				CompactNarrow,
				CompactTall, CompactWide, CompactWider,
				CompactWideTall, CompactWiderTall }
				: new WidgetSize[] { Small, SmallWide, Large, LargeWide };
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
		return musicRow ? R.layout.widget_compact_music
				: layout;
	}

	boolean hasStatusLine() {
		return this == Large || this == LargeWide;
	}

	/** Room for a {@link MediaKey} beside the other key */
	boolean hasMusicKey() {
		return hasMusicRow() || this == Compact || this == CompactLow
				|| this == CompactWide || this == CompactWider;
	}

	/** Room for more than one, in a row of their own */
	boolean hasMusicRow() {
		return this == CompactTall || this == CompactWideTall
				|| this == CompactWiderTall;
	}

	/** Zone and time below each other */
	boolean hasTwoLinesBelowValue() {
		return minHeight > 40 && !hasStatusLine();
	}

	/** Otherwise it has a place of its own. */
	boolean isRefreshBesideValue() {
		return this == Compact || this == CompactLow || this == CompactNarrow
				|| hasMusicRow();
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
	final Refresh refresh;
}
