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

import java.util.ArrayList;
import java.util.List;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.AlertDialog.Builder;
import android.app.Dialog;
import android.content.DialogInterface;

/**
 * Eine Auswahlliste aus Texten und dem, was sie ausloesen. Gebaut wird sie in
 * Activity.onCreateDialog(), damit sie das Drehen uebersteht, siehe
 * {@link RestorableDialog}.
 */
public final class MenuBuilder {

	private final class MenuEntry {

		public MenuEntry(String text, Runnable r) {
			this.text = text;
			this.r = r;
		}

		private final String text;
		private final Runnable r;

	}

	public MenuBuilder(Activity activity, String title) {
		this.activity = activity;
		this.title = title;
	}

	public void add(String text, Runnable r) {
		entries.add(new MenuEntry(text, r));
	}

	/** @param id die, unter der die Activity ihn oeffnet */
	public Dialog create(int id) {
		final String[] texts = new String[entries.size()];
		int c = 0;
		for (MenuEntry e : entries) {
			texts[c] = e.text;
			c++;
		}

		Builder builder = new AlertDialog.Builder(activity)
				.setItems(texts, new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						if (which >= 0) {
							MenuEntry menuEntry = entries.get(which);
							menuEntry.r.run();
						}
					}
				});
		return RestorableDialog.createList(activity, id, builder, title);
	}

	private final Activity activity;
	private final String title;
	private final List<MenuEntry> entries = new ArrayList<MenuEntry>();
}
