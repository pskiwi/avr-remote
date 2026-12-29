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
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import javax.xml.parsers.DocumentBuilderFactory;

import org.junit.Test;
import org.w3c.dom.NodeList;

/**
 * Die Hilfe nennt Tasten und Menuepunkte beim Namen. Wird einer umbenannt,
 * schickt sie den Leser sonst still an eine Stelle, die es nicht mehr gibt.
 * Verschobene Punkte erkennt das nicht, nur ihre Namen.
 */
public final class HelpPagesTest {

	/** Im Code oder im Layout vergeben, nicht in strings.xml. */
	private static final Set<String> FIXED = new HashSet<String>(
			Arrays.asList("F1", "F2", "F3", "P1", "P2"));
	private static final Pattern RELEASE = Pattern.compile(
			"<b>([0-9.]+)</b>\\s*<ul>(.*?)</ul>", Pattern.DOTALL);
	private static final Pattern LABEL = Pattern.compile("<b>([^<]*)</b>");

	@Test
	public void everyLabelExistsInTheApp() throws Exception {
		final Set<String> english = texts("values");
		final Set<String> german = new HashSet<String>(english);
		german.addAll(texts("values-de"));
		for (String page : new String[] { "features", "faq", "moved" }) {
			checkLabels(page + ".html", english);
			checkLabels(page + "-de.html", german);
		}
	}

	@Test
	public void bothLanguagesHaveTheSameTopics() throws Exception {
		for (String page : new String[] { "features", "faq" }) {
			final String english = page(page + ".html");
			final String german = page(page + "-de.html");
			for (String tag : new String[] { "<details>", "</details>", "<li>" }) {
				assertTrue(page, count(english, tag) > 0);
				assertEquals(page + " " + tag, count(english, tag),
						count(german, tag));
			}
		}
	}

	/** Beide Listen bekommen jede neue Version, siehe RELEASE.md. */
	@Test
	public void releaseNotesAreCompleteInBothLanguages() throws Exception {
		assertEquals(releases("whatsnew.html"), releases("whatsnew-de.html"));
	}

	/** Je Version ihre Nummer und die Zahl der Eintraege. */
	private static List<String> releases(String name) throws Exception {
		final List<String> ret = new ArrayList<String>();
		final Matcher m = RELEASE.matcher(page(name));
		while (m.find()) {
			ret.add(m.group(1) + ": " + count(m.group(2), "<li>"));
		}
		assertTrue(name, ret.size() > 0);
		return ret;
	}

	private static void checkLabels(String page, Set<String> known)
			throws Exception {
		final Set<String> unknown = new TreeSet<String>();
		final Matcher m = LABEL.matcher(page(page));
		while (m.find()) {
			if (!known.contains(m.group(1)) && !FIXED.contains(m.group(1))) {
				unknown.add(m.group(1));
			}
		}
		assertEquals(page, new TreeSet<String>(), unknown);
	}

	private static int count(String text, String part) {
		return text.split(Pattern.quote(part), -1).length - 1;
	}

	private static String page(String name) throws Exception {
		return new String(Files.readAllBytes(file("assets/" + name).toPath()),
				StandardCharsets.UTF_8);
	}

	private static Set<String> texts(String folder) throws Exception {
		final Set<String> ret = new HashSet<String>();
		for (String name : new String[] { "strings", "lists" }) {
			final NodeList all = DocumentBuilderFactory.newInstance()
					.newDocumentBuilder().parse(
							file("res/" + folder + "/" + name + ".xml"))
					.getElementsByTagName("strings".equals(name) ? "string"
							: "item");
			for (int i = 0; i < all.getLength(); i++) {
				ret.add(all.item(i).getTextContent().trim().replace("\\'", "'"));
			}
		}
		return ret;
	}

	private static File file(String path) {
		final File module = new File("src/main", path);
		// gestartet aus dem Wurzelverzeichnis statt aus dem Modul
		return module.exists() ? module : new File("app/src/main", path);
	}
}
