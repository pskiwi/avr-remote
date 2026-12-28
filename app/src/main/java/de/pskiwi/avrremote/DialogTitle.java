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
import android.app.Dialog;
import android.view.LayoutInflater;
import android.view.View;
import android.widget.TextView;

/**
 * Titelzeile mit einem X fuer Dialoge, die nur aus einer Liste bestehen: ohne
 * Knoepfe schloesse sie sonst nur die Zurueck-Geste oder ein Tipp daneben, und
 * eine lange Liste laesst daneben kaum Platz.
 */
public final class DialogTitle {
	private DialogTitle() {
	}

	/** Statt setTitle() und create() des Builders. */
	public static AlertDialog create(AlertDialog.Builder builder,
			CharSequence title) {
		// Context des Builders: nur er traegt das Dialog-Theme
		final View view = LayoutInflater.from(builder.getContext()).inflate(
				R.layout.dialog_title, null);
		((TextView) view.findViewById(R.id.dialogTitle)).setText(title);
		builder.setCustomTitle(view);
		final AlertDialog dialog = builder.create();
		// den Namen des Fensters liest TalkBack vor
		dialog.setTitle(title);
		connect(view, dialog);
		return dialog;
	}

	/** Das X bricht ab wie die Zurueck-Geste, onCancel() laeuft also mit. */
	static void connect(View titleView, Dialog dialog) {
		final View close = titleView.findViewById(R.id.btnDialogClose);
		close.setVisibility(View.VISIBLE);
		close.setOnClickListener(v -> dialog.cancel());
	}
}
