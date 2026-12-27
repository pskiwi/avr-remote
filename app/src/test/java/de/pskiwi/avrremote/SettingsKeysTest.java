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

import static org.junit.Assert.assertEquals;

import java.io.File;
import java.util.Map;
import java.util.TreeMap;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Die Schlüssel in {@code res/xml/settings.xml} sind die Namen, unter denen die
 * Werte der Nutzer gespeichert sind. Ein umbenannter Schlüssel fällt beim Bauen
 * nicht auf, der Nutzer verliert aber still seine Einstellung; eine andere Art
 * von Eintrag kann den alten Wert nicht lesen und stürzt ab. Eine Einstellung
 * wegzunehmen heißt deshalb, diese Liste bewusst zu ändern.
 */
public final class SettingsKeysTest {

	@Test
	public void everyStoredSettingKeepsItsKeyAndType() throws Exception {
		final Map<String, String> expected = new TreeMap<String, String>();
		for (String key : new String[] { "avrip", "avrip_2", "avrip_3",
				"pdaweb", "AVRIpodInput" }) {
			expected.put(key, "EditTextPreference");
		}
		for (String key : new String[] { "AVRModel", "AVRModel_2",
				"AVRModel_3" }) {
			// eine ListPreference, die nur ihre Einträge anders zeigt
			expected.put(key, ModelListPreference.class.getName());
		}
		for (String key : new String[] { "AVRModelArea", "AVRZoneCount",
				"AVRVolumeDisplay", "AVRKeyStyle", "AVRBackgroundTheme", "AVRTextColor",
				"AVRDisconnectTimeout", "debugMode" }) {
			expected.put(key, "ListPreference");
		}
		for (String key : new String[] { "AVRUseMobileNetwork",
				"AVRUseReceiverSettings", "AVRNotification",
				"AVRDevelop" }) {
			expected.put(key, "CheckBoxPreference");
		}
		expected.put("customBackground", "Preference");
		expected.put("pageReceivers", "PreferenceScreen");
		expected.put("pageBackground", "PreferenceScreen");
		expected.put("pageAdvanced", "PreferenceScreen");

		assertEquals(expected, readKeys());
	}

	private static Map<String, String> readKeys() throws Exception {
		final String path = "src/main/res/xml/settings.xml";
		File file = new File(path);
		if (!file.exists()) {
			// gestartet aus dem Wurzelverzeichnis statt aus dem Modul
			file = new File("app", path);
		}
		final NodeList all = DocumentBuilderFactory.newInstance()
				.newDocumentBuilder().parse(file).getElementsByTagName("*");
		final Map<String, String> ret = new TreeMap<String, String>();
		for (int i = 0; i < all.getLength(); i++) {
			final Element e = (Element) all.item(i);
			final String key = e.getAttribute("android:key");
			if (!key.isEmpty()) {
				assertEquals("doppelt: " + key, null,
						ret.put(key, e.getTagName()));
			}
		}
		return ret;
	}
}
