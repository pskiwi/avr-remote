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
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.Arrays;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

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
		expected.put("rename", "Preference");
		expected.put("pageReceivers", "PreferenceScreen");
		expected.put("pageBackground", "PreferenceScreen");
		expected.put("pageAdvanced", "PreferenceScreen");

		assertEquals(expected, readKeys());
	}

	/**
	 * Eine Liste wird uebersetzt gezeigt und unuebersetzt gespeichert, die
	 * Zuordnung ist die Reihenfolge: ein fehlender Eintrag verschoebe alle
	 * folgenden. Die Werte selbst duerfen nicht in values-de stehen, sonst
	 * verstuende die App eine deutsch gespeicherte Einstellung nicht mehr.
	 */
	@Test
	public void translatedListsMatchTheirValues() throws Exception {
		final Map<String, Integer> all = readListSizes("values");
		final Map<String, Integer> german = readListSizes("values-de");
		final String[][] pairs = { { "volumeDisplay", "volumeDisplayNames" },
				{ "timeoutValues", "timeoutDisplay" },
				{ "keyStyleValues", "keyStyleNames" },
				{ "backgroundTheme", "backgroundThemeNames" },
				{ "regions", "regionNames" },
				{ "debugModeList", "debugModeNames" },
				{ "zoneCount", "zoneCountNames" },
				{ "colorList", "colorNames" },
				{ "optionValues", "optionValueNames" } };
		for (String[] pair : pairs) {
			assertEquals(pair[1], all.get(pair[0]), all.get(pair[1]));
			assertEquals(pair[0] + " uebersetzt", null, german.get(pair[0]));
		}
		for (Map.Entry<String, Integer> e : german.entrySet()) {
			assertEquals(e.getKey(), all.get(e.getKey()), e.getValue());
		}
	}

	/**
	 * Der Wert aus der Liste wird mit BackgroundTheme.valueOf gelesen, ein
	 * unbekannter faellt still auf den Standard zurueck. Die ersten sechs gab es
	 * bis 1.9.0, sie stehen in gespeicherten Einstellungen.
	 */
	@Test
	public void everyBackgroundIsOffered() throws Exception {
		final Set<String> offered = new TreeSet<String>();
		final NodeList arrays = read("src/main/res/values/lists.xml",
				"string-array");
		for (int i = 0; i < arrays.getLength(); i++) {
			final Element e = (Element) arrays.item(i);
			if ("backgroundTheme".equals(e.getAttribute("name"))) {
				final NodeList items = e.getElementsByTagName("item");
				for (int j = 0; j < items.getLength(); j++) {
					offered.add(items.item(j).getTextContent());
				}
			}
		}
		final Set<String> known = new TreeSet<String>();
		for (BackgroundTheme theme : BackgroundTheme.values()) {
			known.add(theme.name());
		}
		assertEquals(known, offered);
		assertTrue(offered.containsAll(Arrays.asList("Default", "Black", "Gray",
				"Red", "Water", "Custom")));
	}

	private static Map<String, Integer> readListSizes(String folder)
			throws Exception {
		final NodeList arrays = read("src/main/res/" + folder + "/lists.xml",
				"string-array");
		final Map<String, Integer> ret = new TreeMap<String, Integer>();
		for (int i = 0; i < arrays.getLength(); i++) {
			final Element e = (Element) arrays.item(i);
			ret.put(e.getAttribute("name"), e.getElementsByTagName("item")
					.getLength());
		}
		return ret;
	}

	private static NodeList read(String path, String tag) throws Exception {
		File file = new File(path);
		if (!file.exists()) {
			// gestartet aus dem Wurzelverzeichnis statt aus dem Modul
			file = new File("app", path);
		}
		return DocumentBuilderFactory.newInstance().newDocumentBuilder()
				.parse(file).getElementsByTagName(tag);
	}

	private static Map<String, String> readKeys() throws Exception {
		final NodeList all = read("src/main/res/xml/settings.xml", "*");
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
