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

import android.app.AlertDialog;
import android.content.Context;
import android.preference.ListPreference;
import android.util.AttributeSet;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

/**
 * Die Modellliste der Einstellungen, mit einem Hinweis über den Einträgen. Die
 * meisten Modelle hat nie jemand an einem Gerät geprüft; das steht einmal hier
 * statt an jedem Eintrag.
 */
public final class ModelListPreference extends ListPreference {

	public ModelListPreference(Context context, AttributeSet attrs) {
		super(context, attrs);
	}

	@Override
	protected void onPrepareDialogBuilder(AlertDialog.Builder builder) {
		super.onPrepareDialogBuilder(builder);
		setTitleWithHint(builder, getDialogTitle());
	}

	/**
	 * Als eigener Titel, weil ein Dialog mit setMessage() keine Liste mehr
	 * zeigt. Auch für die Liste der Ersteinrichtung.
	 */
	static View setTitleWithHint(AlertDialog.Builder builder,
			CharSequence title) {
		// Context des Builders: nur er trägt das Dialog-Theme
		final View view = LayoutInflater.from(builder.getContext()).inflate(
				R.layout.model_list_title, null);
		((TextView) view.findViewById(R.id.dialogTitle)).setText(title);
		builder.setCustomTitle(view);
		return view;
	}
}
