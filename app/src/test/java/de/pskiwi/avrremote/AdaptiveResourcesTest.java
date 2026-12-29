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
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.Test;
import org.w3c.dom.Element;
import org.w3c.dom.NodeList;

/**
 * Der Teil von Google Plays Stufe "Adaptive ready", der sich an Manifest und
 * Layouts ablesen laesst. Ob Dialoge und Eingaben das Aufklappen ueberstehen,
 * zeigt nur ein Geraet - dafuer gibt es hier keine Android-Laufzeit.
 */
public final class AdaptiveResourcesTest {

	private static final String LAND = "-w550dp-land";

	/** Eine angesteckte Tastatur oder Maus darf keine Activity neu starten. */
	@Test
	public void noActivityRestartsForAKeyboardOrMouse() throws Exception {
		for (Element activity : elements(file("AndroidManifest.xml"),
				"activity")) {
			final List<String> handled = Arrays.asList(activity.getAttribute(
					"android:configChanges").split("\\|"));
			for (String change : new String[] { "keyboard", "keyboardHidden",
					"navigation", "touchscreen" }) {
				assertTrue(activity.getAttribute("android:name")
						+ " startet neu bei " + change,
						handled.contains(change));
			}
		}
	}

	/** Feste Ausrichtung oder Groesse hiesse Letterboxing. */
	@Test
	public void noActivityRestrictsOrientationOrSize() throws Exception {
		final File manifest = file("AndroidManifest.xml");
		final List<Element> all = elements(manifest, "activity");
		all.addAll(elements(manifest, "application"));
		for (Element e : all) {
			for (String attribute : new String[] { "screenOrientation",
					"resizeableActivity", "maxAspectRatio", "minAspectRatio" }) {
				assertFalse(e.getAttribute("android:name") + " setzt "
						+ attribute, e.hasAttribute("android:" + attribute));
			}
		}
	}

	/**
	 * Jeder Knopf des Hauptbildschirms muss in beiden Ausrichtungen da sein.
	 * Der Menue-Knopf, der einzige Weg zu den Einstellungen, fehlte im
	 * Querformat einmal; er steht jetzt neben den Reitern, und tab_panel darf
	 * deshalb keine eigene Fassung je Ausrichtung bekommen, die ihn auslaesst.
	 */
	@Test
	public void landscapeOffersEveryButtonOfPortrait() throws Exception {
		final Set<String> portrait = ids("layout");
		final Set<String> landscape = ids("layout" + LAND);
		assertTrue(portrait.contains("@+id/btnMacro1"));
		portrait.removeAll(landscape);
		assertEquals("fehlt im Querformat", new TreeSet<String>(), portrait);

		for (File directory : file("res").listFiles()) {
			final File tabPanel = new File(directory, "tab_panel.xml");
			if (tabPanel.exists()) {
				assertTrue("Menue-Knopf fehlt in " + directory.getName(),
						ids(tabPanel).contains("@+id/btnMenu"));
			}
		}
	}

	/** Auf Tablets standen F1 bis F3 im Querformat bis 1.9.1 doppelt da. */
	@Test
	public void landscapeShowsMacroButtonsOnce() throws Exception {
		assertTrue(ids(file("res/layout" + LAND + "/remote.xml")).contains(
				"@+id/btnMacro1"));
		for (File directory : file("res").listFiles()) {
			final File macros = new File(directory, "macro_panel.xml");
			if (directory.getName().endsWith("-land") && macros.exists()) {
				assertFalse(directory.getName(), ids(macros).contains(
						"@+id/btnMacro1"));
			}
		}
	}

	/** Ohne Id sichert Android die Scroll-Position nicht. */
	@Test
	public void everyScrollViewHasAnId() throws Exception {
		for (File layout : file("res/layout").listFiles()) {
			for (Element scroll : elements(layout, "ScrollView")) {
				assertTrue("ScrollView ohne Id in " + layout.getName(),
						scroll.hasAttribute("android:id"));
			}
		}
	}

	/**
	 * "w550dp" schlaegt "xlarge": was values-w550dp-land setzt, muss die Kopie
	 * fuer Tablets auf den Wert aus values-xlarge zuruecksetzen.
	 */
	@Test
	public void tabletsKeepTheirDimensionsInLandscape() throws Exception {
		final Map<String, String> tablet = dimensions("values-xlarge");
		final Map<String, String> copy = dimensions("values-w550dp-xlarge-land");
		assertEquals(dimensions("values" + LAND).keySet(), copy.keySet());
		for (Map.Entry<String, String> e : copy.entrySet()) {
			assertEquals(e.getKey(), tablet.get(e.getKey()), e.getValue());
		}
	}

	private static Set<String> ids(String directory) throws Exception {
		final Set<String> ids = new TreeSet<String>();
		for (String name : new String[] { "remote.xml", "macro_panel.xml" }) {
			ids.addAll(ids(file("res/" + directory + "/" + name)));
		}
		return ids;
	}

	private static Set<String> ids(File layout) throws Exception {
		final Set<String> ids = new TreeSet<String>();
		for (Element e : elements(layout, "*")) {
			if (e.hasAttribute("android:id")) {
				ids.add(e.getAttribute("android:id"));
			}
		}
		return ids;
	}

	private static Map<String, String> dimensions(String directory)
			throws Exception {
		final Map<String, String> result = new TreeMap<String, String>();
		for (Element e : elements(file("res/" + directory + "/dimension.xml"),
				"dimen")) {
			result.put(e.getAttribute("name"), e.getTextContent().trim());
		}
		return result;
	}

	private static List<Element> elements(File xml, String tag)
			throws Exception {
		final NodeList nodes = DocumentBuilderFactory.newInstance()
				.newDocumentBuilder().parse(xml).getElementsByTagName(tag);
		final List<Element> result = new ArrayList<Element>();
		for (int i = 0; i < nodes.getLength(); i++) {
			result.add((Element) nodes.item(i));
		}
		return result;
	}

	/** Der Test-Runner startet je nach Aufruf im Modul- oder im Wurzelordner. */
	private static File file(String relativePath) {
		final String path = "src/main/" + relativePath;
		final File inModule = new File(path);
		final File f = inModule.exists() ? inModule : new File("app", path);
		assertTrue(path + " nicht gefunden", f.exists());
		return f;
	}
}
