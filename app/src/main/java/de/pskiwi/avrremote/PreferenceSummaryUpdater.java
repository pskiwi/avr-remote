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

import java.util.Arrays;
import java.util.HashMap;
import java.util.Map;

import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.widget.BaseAdapter;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.Privacy;

public final class PreferenceSummaryUpdater {

	public PreferenceSummaryUpdater(PreferenceActivity activity) {
		this.activity = activity;
		initPreferenceGroup(activity.getPreferenceScreen());
	}

	private void initPreferenceGroup(PreferenceGroup ps) {
		for (int i = 0; i < ps.getPreferenceCount(); i++) {
			final Preference preference = ps.getPreference(i);
			// Kategorien und Unterseiten, beides sind Gruppen
			if (preference instanceof PreferenceGroup) {
				initPreferenceGroup((PreferenceGroup) preference);
			} else {
				updateSummaryForKey(preference.getKey());
			}
		}
	}

	public void updateSummaryForKey(String key) {
		final Preference preference = activity.findPreference(key);
		if (preference instanceof EditTextPreference
				|| preference instanceof ListPreference) {

			String summary = keyToSummary.get(key);
			if (summary == null) {
				final CharSequence rawSummary = preference.getSummary();
				summary = rawSummary != null ? rawSummary.toString() : "";
				keyToSummary.put(key, summary);
			}
			final String value = preference.getSharedPreferences().getString(
					key, "");
			Logger.info("setting [" + key + "]=["
					+ Privacy.get().setting(key, value) + "]");

			// replace() statt replaceAll(): ein "$" im Wert ist dort eine
			// Gruppenreferenz und wirft
			preference.setSummary(summary.replace("$value$",
					displayValue(preference, value)));
		}
		updatePageSummaries();
	}

	/** Der Wert, wie er in der Auswahl heißt; ohne einen, was dann gilt. */
	private String displayValue(Preference preference, String stored) {
		final String value = stored.length() == 0 ? defaultValue(preference
				.getKey()) : stored;
		if (preference instanceof ListPreference) {
			final ListPreference list = (ListPreference) preference;
			final int index = list.findIndexOfValue(value);
			if (index >= 0) {
				return list.getEntries()[index].toString();
			}
		}
		return value.length() == 0 ? activity.getString(R.string.SettingUnset)
				: value;
	}

	/**
	 * Was die App ohne gespeicherten Wert nimmt. Hier und nicht als
	 * android:defaultValue: das schriebe die Voreinstellung beim Öffnen der
	 * Einstellungen fest.
	 */
	private String defaultValue(String key) {
		switch (key) {
		case "AVRVolumeDisplay":
			return AVRSettings.getVolumeDisplay(activity).name();
		case "AVRDisconnectTimeout":
			return String.valueOf(AVRSettings.getDisconnectTimeout(activity));
		case "debugMode":
			return AVRSettings.DEFAULT_DEBUG_MODE;
		case "AVRZoneCount":
			return "Default";
		default:
			return "";
		}
	}

	/** Die Zeilen, hinter denen eine Unterseite liegt, nennen deren Inhalt. */
	private void updatePageSummaries() {
		final StringBuilder receivers = new StringBuilder();
		for (int i = 1; i < AVRSettings.MAX_RECEIVERS; i++) {
			final String ip = AVRSettings.getAVRIP(activity, i);
			if (ip.length() > 0) {
				final String model = AVRSettings.getAVRModel(activity, i);
				receivers.append(receivers.length() > 0 ? ", " : "").append(
						model.length() > 0 ? model : ip);
			}
		}
		activity.findPreference("pageReceivers").setSummary(
				receivers.length() > 0 ? receivers.toString() : activity
						.getString(R.string.MoreReceiversNone));
		activity.findPreference("look").setSummary(
				name(R.array.keyStyleValues, R.array.keyStyleNames, AVRSettings
						.getKeyStyle(activity).name())
						+ ", "
						+ name(R.array.backgroundTheme,
								R.array.backgroundThemeNames, AVRSettings
										.getBackgroundTheme(activity).name()));
		// Eine einmal geoeffnete Unterseite meldet Aenderungen nur noch ihrem
		// eigenen Adapter, ihre Zeile auf der Hauptseite bliebe stehen
		((BaseAdapter) activity.getPreferenceScreen().getRootAdapter())
				.notifyDataSetChanged();
	}

	/** Der Wert einer Liste, wie der Nutzer ihn liest. */
	private String name(int values, int names, String value) {
		return activity.getResources().getStringArray(names)[Arrays.asList(
				activity.getResources().getStringArray(values)).indexOf(value)];
	}

	private final PreferenceActivity activity;
	private final Map<String, String> keyToSummary = new HashMap<String, String>();
}
