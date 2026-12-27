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

import java.util.HashMap;
import java.util.Map;

import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceActivity;
import android.preference.PreferenceCategory;
import android.preference.PreferenceGroup;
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
			if (preference instanceof PreferenceCategory) {
				initPreferenceGroup((PreferenceCategory) preference);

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
			String value = preference.getSharedPreferences().getString(key,
					activity.getString(R.string.Undefined));
			if (value.length() == 0 && preference instanceof ListPreference) {
				// ein Eintrag mit leerem Wert, z.B. die Region "Automatisch"
				final CharSequence entry = ((ListPreference) preference)
						.getEntry();
				if (entry != null) {
					value = entry.toString();
				}
			}

			final String replaced = summary.replaceAll("\\$value\\$", value);
			Logger.info("setting [" + key + "]=["
					+ Privacy.get().setting(key, value) + "]");

			preference.setSummary(replaced);
		}
	}

	private final PreferenceActivity activity;
	private final Map<String, String> keyToSummary = new HashMap<String, String>();
}
