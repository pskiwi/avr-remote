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
import android.app.ListActivity;
import android.content.DialogInterface;
import android.os.Bundle;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.AdapterView;
import android.widget.ArrayAdapter;
import android.widget.CheckBox;
import android.widget.EditText;
import android.widget.ListView;
import android.widget.Spinner;
import android.widget.TextView;
import android.widget.AdapterView.OnItemSelectedListener;
import de.pskiwi.avrremote.core.RenameService;
import de.pskiwi.avrremote.core.RenameService.RenameCategory;
import de.pskiwi.avrremote.core.RenameService.RenameEntry;

public final class RenameActivity extends ListActivity {

	private AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		renameService = getApp().getRenameService();
		setContentView(R.layout.rename);
		ScreenTitle.init(getWindow().getDecorView(),
				getString(R.string.Rename), this::finish);
		EdgeToEdge.apply(this);
		if (savedInstanceState != null) {
			renameCategory = RenameCategory.valueOf(savedInstanceState
					.getString(CATEGORY, RenameCategory.ALL.name()));
		}
		updateModel();
		Spinner spinner = (Spinner) findViewById(R.id.categorySpinner);
		spinner.setOnItemSelectedListener(new OnItemSelectedListener() {

			public void onItemSelected(AdapterView<?> v, View arg1,
					int position, long id) {
				final RenameCategory selected = CATEGORIES[position];
				// Der Spinner meldet sich auch ohne Zutun des Anwenders, nach
				// jedem Layout einer neuen Activity. Ein neuer Adapter setzte
				// die Liste dann an den Anfang zurueck - nach jedem Drehen
				// oder Aufklappen.
				if (selected == renameCategory) {
					return;
				}
				renameCategory = selected;
				updateModel();
			}

			public void onNothingSelected(AdapterView<?> arg0) {
			}
		});
	}

	private void updateModel() {
		arrayAdapter = new ArrayAdapter<RenameEntry>(this,
				R.layout.rename_row, android.R.id.text1, renameService
						.getAll(renameCategory)) {
			@Override
			public View getView(int position, View convertView,
					ViewGroup parent) {
				final View ret = super.getView(position, convertView, parent);
				show(ret, getItem(position));
				return ret;
			}
		};
		setListAdapter(arrayAdapter);
	}

	/** Oben der Name in der App, darunter das Original, wenn es abweicht. */
	private void show(View row, RenameEntry entry) {
		final TextView name = (TextView) row.findViewById(android.R.id.text1);
		final TextView details = (TextView) row
				.findViewById(android.R.id.text2);
		name.setText(entry.getTarget());
		final StringBuilder text = new StringBuilder();
		if (!entry.getSource().equals(entry.getTarget())) {
			text.append(entry.getSource());
		}
		if (entry.isDelete()) {
			text.append(text.length() > 0 ? " \u2013 " : "").append(
					getString(R.string.categoryDeleted));
		}
		details.setText(text);
		details.setVisibility(text.length() > 0 ? View.VISIBLE : View.GONE);
	}

	@Override
	protected void onResume() {
		super.onResume();
		getApp().activityResumed(this);

	}

	@Override
	protected void onPause() {
		super.onPause();
		getApp().activityPaused(this);
		getApp().getRenameService().save();
	}

	@Override
	protected void onStop() {
		super.onStop();
		getApp().reconfigure();
	}

	@Override
	protected void onListItemClick(ListView l, View v, int position, long id) {
		super.onListItemClick(l, v, position, id);
		final Bundle args = new Bundle();
		args.putString(ENTRY, arrayAdapter.getItem(position).getSource());
		RestorableDialog.show(this, RestorableDialog.RENAME, args);
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		outState.putString(CATEGORY, renameCategory.name());
	}

	@Override
	protected Dialog onCreateDialog(int id, Bundle args) {
		if (id != RestorableDialog.RENAME) {
			return super.onCreateDialog(id, args);
		}
		final RenameEntry item = renameService.getEntry(args.getString(ENTRY));
		if (item == null) {
			return null;
		}
		LayoutInflater factory = LayoutInflater.from(this);
		final View textEntryView = factory.inflate(R.layout.rename_edit, null);
		final EditText text = (EditText) textEntryView
				.findViewById(R.id.rename);
		text.setText(item.getTarget());
		final CheckBox delete = (CheckBox) textEntryView
				.findViewById(R.id.delete);
		delete.setChecked(item.isDelete());
		return RestorableDialog.create(this, id, new AlertDialog.Builder(this).setTitle(
				getString(R.string.renameItem) + " " + item.getSource())
				.setView(textEntryView).setPositiveButton(R.string.OK,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int whichButton) {
								item.setTarget(text.getText().toString());
								item.setDelete(delete.isChecked());
								renameService.markDirty();
								updateModel();
							}
						}).setNegativeButton(R.string.Cancel, null));

	}

	private static final String CATEGORY = "CATEGORY";
	private static final String ENTRY = "ENTRY";
	/** In der Reihenfolge von R.array.renameCategory, das ist uebersetzt. */
	private static final RenameCategory[] CATEGORIES = { RenameCategory.ALL,
			RenameCategory.SOURCE, RenameCategory.ZONE, RenameCategory.MODE,
			RenameCategory.QUICK };

	private RenameCategory renameCategory = RenameCategory.ALL;
	private ArrayAdapter<RenameEntry> arrayAdapter;
	private RenameService renameService;

}
