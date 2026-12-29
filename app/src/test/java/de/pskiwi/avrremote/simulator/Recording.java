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
package de.pskiwi.avrremote.simulator;

import java.io.BufferedReader;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Was ein echter Receiver auf der Steuerverbindung geantwortet hat. Jede Zeile
 * trägt die Millisekunden seit dem Verbinden, die Richtung (&gt; an den
 * Receiver, &lt; von ihm) und die Bytes, wie sie in einem Paket ankamen.
 *
 * Eine Frage ändert nichts am Receiver, alles andere ist ein Befehl und beginnt
 * einen neuen {@link Step}. Im Abschnitt "state" danach stehen nur die Fragen,
 * auf die er anders antwortete als beim letzten Mal, und in "unchanged" die Zahl
 * der übrigen. Ohne diesen Abschnitt ist nach dem Befehl nur belegt, was dort
 * gefragt wurde, vom Stand davor gilt nichts weiter.
 *
 * In den Abschnitten "burst", "single, second pass" und "quick" stehen Proben
 * auf die Antworten, keine Vorlagen dafür.
 *
 * Unter einer Frage steht alles, was bis zur nächsten kam, auch eine Meldung, die
 * der Receiver von sich aus schickte.
 *
 * Absichtlich ohne jede Klasse der App: läse der Mitschnitt sich mit deren
 * Augen, bestätigte ein Fehler dort sich selbst.
 */
public final class Recording {

	/** Ein Paket des Receivers und wann es nach der Frage kam. */
	static final class Packet {
		Packet(int delay, byte[] data) {
			this.delay = delay;
			this.data = data;
		}

		final int delay;
		final byte[] data;
	}

	/** Eine Frage oder ein Befehl mit allem, was bis zum nächsten kam. */
	static final class Exchange {
		Exchange(String section, String query, int time) {
			this.section = section;
			this.query = query;
			this.time = time;
		}

		String getText() {
			final StringBuilder ret = new StringBuilder();
			for (Packet p : packets) {
				ret.append(new String(p.data, StandardCharsets.ISO_8859_1));
			}
			return ret.toString();
		}

		final String section;
		final String query;
		final int time;
		final List<Packet> packets = new ArrayList<>();
	}

	/** Der Stand nach einem Befehl, oder am Anfang. */
	static final class Step {
		Step(Exchange command) {
			this.command = command;
		}

		/** null, wenn die Frage nicht belegt ist, ohne Pakete schwieg er. */
		Exchange find(String query) {
			return answers.get(query);
		}

		/** null am Anfang */
		final Exchange command;
		private final Map<String, Exchange> answers = new HashMap<>();
	}

	public static Recording load(String name) throws IOException {
		try (InputStream in = Recording.class.getResourceAsStream(name)) {
			if (in == null) {
				throw new IOException("no recording " + name);
			}
			return new Recording(new BufferedReader(new InputStreamReader(in,
					// anders als mit dem Charset selbst scheitert er an
					// allem, was kein ASCII ist, statt es zu ersetzen
					StandardCharsets.US_ASCII.newDecoder())));
		}
	}

	private Recording(BufferedReader reader) throws IOException {
		// die letzte Antwort auf jede Frage, wie sie der Aufnehmende kannte
		final Map<String, Exchange> listed = new HashMap<>();
		Step step = new Step(null);
		steps.add(step);
		String section = "";
		Exchange current = null;
		int changed = 0;
		String line;
		while ((line = reader.readLine()) != null) {
			if (line.startsWith(UNCHANGED)) {
				final int count = Integer.parseInt(line.substring(
						UNCHANGED.length()).trim());
				if (changed + count != listed.size()) {
					throw new IOException("incomplete section " + section);
				}
				step.answers.putAll(listed);
				continue;
			}
			if (line.startsWith("#")) {
				section = line.substring(1).trim();
				changed = 0;
				continue;
			}
			final Matcher m = LINE.matcher(line);
			if (!m.matches()) {
				throw new IOException("unreadable line: " + line);
			}
			final int time = Integer.parseInt(m.group(1));
			final byte[] data = unescape(m.group(3));
			if ("<".equals(m.group(2))) {
				if (current == null) {
					throw new IOException("answer without query: " + line);
				}
				current.packets.add(new Packet(time - current.time, data));
				continue;
			}
			final String query = new String(data, StandardCharsets.ISO_8859_1);
			if (!query.endsWith("\r")) {
				throw new IOException("query without end: " + line);
			}
			current = new Exchange(section, query.substring(0,
					query.length() - 1), time);
			exchanges.add(current);
			if (!isQuery(current.query)) {
				step = new Step(current);
				steps.add(step);
			} else if (section.startsWith(STATE)) {
				listed.put(current.query, current);
				changed++;
			} else if (!section.startsWith(BURST)
					&& !section.startsWith(QUICK)
					&& !section.startsWith(SECOND_PASS)) {
				// im schnellen Durchgang laufen die Antworten ineinander, dort
				// steht unter einer Frage auch der Rest der vorigen
				step.answers.put(current.query, current);
			}
		}
		if (!END.equals(section)) {
			throw new IOException("recording breaks off in " + section);
		}
	}

	/** NSE und NSA fragen die Anzeige ab, als einzige ohne Fragezeichen. */
	static boolean isQuery(String command) {
		return command.endsWith("?") || "NSE".equals(command)
				|| "NSA".equals(command);
	}

	List<Step> getSteps() {
		return Collections.unmodifiableList(steps);
	}

	List<Exchange> getSection(String prefix) {
		final List<Exchange> ret = new ArrayList<>();
		for (Exchange e : exchanges) {
			if (e.section.startsWith(prefix)) {
				ret.add(e);
			}
		}
		return ret;
	}

	private static byte[] unescape(String s) throws IOException {
		final ByteArrayOutputStream ret = new ByteArrayOutputStream();
		for (int i = 0; i < s.length(); i++) {
			char ch = s.charAt(i);
			if (ch == '\\') {
				ch = s.charAt(++i);
				switch (ch) {
				case 'r':
					ch = '\r';
					break;
				case 'n':
					ch = '\n';
					break;
				case 't':
					ch = '\t';
					break;
				case 'x':
					ch = (char) Integer.parseInt(s.substring(i + 1, i + 3), 16);
					i += 2;
					break;
				case '\\':
				case '\'':
					break;
				default:
					throw new IOException("unknown escape \\" + ch);
				}
			}
			ret.write(ch);
		}
		return ret.toByteArray();
	}

	private static final String STATE = "state";
	private static final String UNCHANGED = "# unchanged";
	private static final String END = "end";
	static final String BURST = "burst";
	/** Fragen im Takt der App, ohne den Befehl davor abzuwarten. */
	static final String QUICK = "quick ";
	static final String SECOND_PASS = "single, second pass";
	private static final Pattern LINE = Pattern
			.compile(" *(\\d+) ([<>]) (?:'(?=.*'$)|\"(?=.*\"$))(.*)['\"]");

	private final List<Exchange> exchanges = new ArrayList<>();
	private final List<Step> steps = new ArrayList<>();
}
