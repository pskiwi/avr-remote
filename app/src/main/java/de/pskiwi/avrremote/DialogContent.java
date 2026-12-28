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

import android.view.View;
import android.widget.CompoundButton;
import android.widget.FrameLayout;

/**
 * Rueckt eine eigene View im AlertDialog auf die Flucht von Titel und Text:
 * {@code setView()} allein setzt sie an den Rand des Dialogs.
 */
public final class DialogContent {
	private DialogContent() {
	}

	public static View inset(View view) {
		final FrameLayout frame = new FrameLayout(view.getContext());
		final int side = frame.getResources().getDimensionPixelSize(
				R.dimen.dialog_side);
		// der Kasten eines Hakens hat eigenen Rand
		final int start = view instanceof CompoundButton ? frame.getResources()
				.getDimensionPixelSize(R.dimen.dialog_checkbox_side) : side;
		frame.setPadding(start, frame.getResources().getDimensionPixelSize(
				R.dimen.dialog_content_top), side, 0);
		frame.addView(view);
		return frame;
	}
}
