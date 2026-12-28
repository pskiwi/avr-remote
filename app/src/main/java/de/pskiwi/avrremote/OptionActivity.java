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
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import android.app.Activity;
import android.app.Dialog;
import android.app.ExpandableListActivity;
import android.os.Bundle;
import android.view.MotionEvent;
import android.view.View;
import android.widget.ExpandableListAdapter;
import android.widget.ExpandableListView;
import android.widget.SimpleExpandableListAdapter;
import android.widget.TextView;
import de.pskiwi.avrremote.core.IAVRState;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.ZoneState.OptionGroup;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.menu.ExtrasMenu;

public final class OptionActivity extends ExpandableListActivity implements
		ExtrasMenu.IBaseMenuActivity {

	public AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	public List<String> getValues(ZoneState.OptionGroup optionGroup, int nr) {

		final List<String> values = new ArrayList<String>();
		final List<IAVRState> manualStates = extrasMenu
				.getStatesForGroup(optionGroup);
		int c = 0;
		for (IAVRState s : manualStates) {
			values.add(getString(s.getDisplayId()));
			map.put(nr + "_" + c, s);
			c++;
		}

		return values;
	}

	@Override
	public void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		setContentView(R.layout.options);
		((TextView) findViewById(R.id.dialogTitle)).setText(R.string.Options);
		final View close = findViewById(R.id.btnDialogClose);
		close.setVisibility(View.VISIBLE);
		close.setOnClickListener(v -> finish());
		setFinishOnTouchOutside(true);

		extrasMenu = new ExtrasMenu(this);

		final List<Map<String, String>> groupData = new ArrayList<Map<String, String>>();
		final List<List<Map<String, String>>> childData = new ArrayList<List<Map<String, String>>>();
		int i = 0;
		for (final OptionGroup ot : ZoneState.OptionGroup.values()) {
			final List<Map<String, String>> children = new ArrayList<Map<String, String>>();
			for (String s : getValues(ot, i)) {
				final Map<String, String> curChildMap = new HashMap<String, String>();
				children.add(curChildMap);
				curChildMap.put(NAME, s);
			}
			if (ot == OptionGroup.MISC && AVRSettings.isDevelopMode(this)) {
				final Map<String, String> curChildMap = new HashMap<String, String>();
				manualKey = i + "_" + children.size();
				children.add(curChildMap);
				curChildMap.put(NAME, "Direct command");
			}

			if (children.isEmpty()) {
				continue;
			}
			final Map<String, String> curGroupMap = new HashMap<String, String>();
			curGroupMap.put(NAME, getString(ot.getTitle()));
			groupData.add(curGroupMap);
			childData.add(children);
			i++;

		}

		final String[] from = { NAME };
		final int[] to = { android.R.id.text1 };
		mAdapter = new SimpleExpandableListAdapter(this, groupData,
				R.layout.option_group, from, to, childData,
				R.layout.option_item, from, to);
		setListAdapter(mAdapter);

		// Die Gruppen sind nur Ueberschriften: alles offen, nichts zum Zuklappen
		final ExpandableListView list = getExpandableListView();
		list.setGroupIndicator(null);
		list.setDivider(null);
		// Abstand zwischen dem Titel und dem Band der ersten Ueberschrift
		list.setPadding(0, getResources().getDimensionPixelSize(
				R.dimen.option_list_top), 0, 0);
		list.setOnGroupClickListener(new ExpandableListView.OnGroupClickListener() {
			public boolean onGroupClick(ExpandableListView parent, View v,
					int groupPosition, long id) {
				return true;
			}
		});
		for (int group = 0; group < groupData.size(); group++) {
			list.expandGroup(group);
		}
	}

	@Override
	public boolean onChildClick(ExpandableListView parent, View v,
			int groupPosition, int childPosition, long id) {
		String key = groupPosition + "_" + childPosition;
		if (key.equals(manualKey)) {
			extrasMenu.showCommandMenu();
			return true;
		} else {
			IAVRState state = map.get(key);
			if (state != null) {
				Logger.info("[[" + state + "]]");
				extrasMenu.showMenu(state);
				return true;
			}
		}
		return super.onChildClick(parent, v, groupPosition, childPosition, id);
	}

	/**
	 * Der Rand um die sichtbare Flaeche (dialog_background) gehoert schon zum
	 * Fenster, fuer die Plattform ist ein Tipp dorthin nicht daneben. Neben
	 * dieser Liste ist aber kaum mehr Platz als dieser Rand.
	 */
	@Override
	public boolean onTouchEvent(MotionEvent event) {
		final View content = findViewById(android.R.id.content);
		final int[] at = new int[2];
		content.getLocationInWindow(at);
		final float x = event.getX() - at[0];
		final float y = event.getY() - at[1];
		if (event.getAction() == MotionEvent.ACTION_UP
				&& (x < 0 || y < 0 || x > content.getWidth() || y > content
						.getHeight())) {
			finish();
			return true;
		}
		return super.onTouchEvent(event);
	}

	@Override
	protected Dialog onCreateDialog(int id, Bundle args) {
		if (id == RestorableDialog.COMMAND) {
			return extrasMenu.createCommandDialog();
		}
		if (id == RestorableDialog.OPTION) {
			return extrasMenu.createOptionDialog(args);
		}
		return super.onCreateDialog(id, args);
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
	}

	public Activity getActivity() {
		return this;
	}

	private static final String NAME = "NAME";

	private ExpandableListAdapter mAdapter;
	private ExtrasMenu extrasMenu;
	private final Map<String, IAVRState> map = new HashMap<String, IAVRState>();
	private String manualKey = "";
}