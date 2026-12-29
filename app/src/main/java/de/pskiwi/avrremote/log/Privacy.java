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
package de.pskiwi.avrremote.log;

import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import de.pskiwi.avrremote.BuildConfig;

/**
 * Ersetzt, was über den Anwender etwas verrät, bevor es ins Log oder in einen
 * Bericht kommt: Netzadressen, Titel, Suchbegriffe und selbst vergebene Namen.
 * Die Hinweise vor dem Senden (R.string.FeedbackNotice und CrashNotice) sagen
 * das zu - wer hier etwas wegnimmt, muss sie ändern.
 *
 * Adressen ersetzt {@link Logger} zentral in jeder Zeile, an ihnen ist die Form
 * zu erkennen. Bei Texten geht das nicht: ein Titel sieht aus wie jede andere
 * Zeichenkette. Die muss der Aufrufer durch {@link #text}, {@link #name} oder
 * {@link #macro} schicken. Eine neue Log-Zeile mit Text vom Receiver oder vom
 * Anwender braucht das also auch.
 *
 * Statt eines Textes bleibt seine Länge stehen. Das reicht, um zu sehen, ob
 * etwas ankam und ob es abgeschnitten wurde.
 *
 * Debug-Builds ersetzen nichts.
 */
public final class Privacy {

	Privacy(boolean active) {
		this.active = active;
	}

	/** Die für Log und Berichte dieses Prozesses. */
	public static Privacy get() {
		return instance;
	}

	public boolean isActive() {
		return active;
	}

	/** Freier Text: Titel, Suchbegriffe, Zeilen der Receiver-Anzeige. */
	public String text(String s) {
		if (!active || s == null) {
			return s;
		}
		final String trimmed = trim(s);
		if (trimmed.isEmpty() || STANDARD_SCREENS.contains(normalize(trimmed))
				|| POSITION.matcher(trimmed).matches()) {
			return trimmed;
		}
		return length(trimmed);
	}

	/**
	 * Bezeichnung einer Zone, eines Eingangs oder einer Schnellwahl. Die ab Werk
	 * bleiben lesbar, denn daran hängt die Zuordnung der Eingänge - nur eine
	 * selbst vergebene wird ersetzt.
	 */
	public String name(String s) {
		if (!active || s == null) {
			return s;
		}
		final String trimmed = trim(s);
		final String normalized = normalize(trimmed);
		if (trimmed.isEmpty() || STANDARD_NAMES.contains(normalized)
				|| NUMBERED_NAME.matcher(normalized).matches()
				|| VALUE.matcher(trimmed).matches()) {
			return trimmed;
		}
		return length(trimmed);
	}

	public String names(List<String> list) {
		final StringBuilder ret = new StringBuilder("[");
		for (String s : list) {
			ret.append(ret.length() > 1 ? ", " : "").append(name(s));
		}
		return ret.append("]").toString();
	}

	/** Derselbe Makroname bekommt im ganzen Prozess dieselbe Nummer. */
	public String macro(String name) {
		if (!active || name == null || name.isEmpty()) {
			return name;
		}
		synchronized (macros) {
			String alias = macros.get(name);
			if (alias == null) {
				alias = "macro-" + (macros.size() + 1);
				macros.put(name, alias);
			}
			return alias;
		}
	}

	/**
	 * Eine Zeile der Makrodatei: Befehle bleiben, der Name und ein Suchbegriff
	 * nicht.
	 */
	public String macroLine(String line) {
		if (!active) {
			return line;
		}
		final String upper = line.toUpperCase(Locale.ROOT);
		if (upper.startsWith(MACRO_NAME)) {
			return MACRO_NAME + macro(line.substring(MACRO_NAME.length()));
		}
		if (upper.startsWith(MACRO_CMD)) {
			return MACRO_CMD + command(line.substring(MACRO_CMD.length()));
		}
		if (line.startsWith("#") || upper.startsWith(MACRO_DELAY)) {
			return line;
		}
		// die zweite Zeile eines mehrzeiligen Suchbegriffs
		return text(line);
	}

	/**
	 * Ein Befehl an den Receiver, ohne das, was der Anwender darin eingetippt
	 * hat. Nicht über {@link #TEXT_COMMAND}: das beschreibt Meldungen, und ein
	 * gesendetes "R1CD" ist kein Text.
	 */
	public String command(String cmd) {
		if (!active || cmd == null) {
			return cmd;
		}
		final Matcher known = SENT_TEXT.matcher(cmd);
		final int start = known.lookingAt() ? known.end() : foreignText(cmd);
		return start < 0 ? cmd : cmd.substring(0, start)
				+ text(cmd.substring(start));
	}

	/** Wert einer Einstellung, so wie er im Bericht stehen darf. */
	public String setting(String key, Object value) {
		final String s = String.valueOf(value);
		if (!active || s.isEmpty() || !(value instanceof String)) {
			return s;
		}
		if (key.startsWith("avrmacro_")) {
			return macro(s);
		}
		if (key.equals("AVRBackground")) {
			return "<own image>";
		}
		if (key.equals("AVRIpodInput")) {
			// selbst vergebener Name eines Eingangs
			return name(s);
		}
		if (key.startsWith("AVRReportedAreaIP")) {
			return storedAddress(s);
		}
		return addresses(s);
	}

	/**
	 * Eine gemerkte Adresse muss keinem eingestellten Receiver mehr gehören, und
	 * einen Hostnamen, den {@link #receiver} nie gesehen hat, erkennt
	 * {@link #addresses} nicht.
	 */
	private String storedAddress(String config) {
		// Aufbau wie in receiver()
		final String[] parts = config.split(":", -1);
		final StringBuilder ret = new StringBuilder();
		for (int i = 0; i < parts.length; i++) {
			String part = parts[i];
			if (i % 3 == 0) {
				part = addresses(part);
				if (part.equals(parts[i]) && !part.isEmpty()
						&& !IPV4.matcher(part).matches()) {
					part = "<other host>";
				}
			}
			// kein String.join(): das gibt es erst ab API 26
			ret.append(i > 0 ? ":" : "").append(part);
		}
		return ret.toString();
	}

	/**
	 * Hinter welchem Zeichen in einer Nachricht des Receivers Text steht, den
	 * niemand außer dem Anwender kennen muss, oder -1. Zuerst die bekannten
	 * Befehle, danach die Form: das Protokoll selbst kennt nur Großbuchstaben,
	 * Ziffern und Satzzeichen.
	 */
	public int textStart(String message) {
		if (!active) {
			return -1;
		}
		final Matcher known = TEXT_COMMAND.matcher(message);
		if (known.lookingAt()) {
			return known.end();
		}
		return foreignText(message);
	}

	/** Was nicht nach Protokoll aussieht, ist Text; -1, wenn alles so aussieht. */
	private static int foreignText(String message) {
		for (int i = 0; i < message.length(); i++) {
			final char ch = message.charAt(i);
			if (ch < ' ' || ch > '~' || Character.isLowerCase(ch)) {
				return Math.min(i, UNKNOWN_COMMAND_LENGTH);
			}
		}
		return -1;
	}

	/**
	 * Adresse oder Hostname eines eingestellten Receivers. Hostnamen sind sonst
	 * nicht zu erkennen, und die Nummer sagt, welcher gemeint ist.
	 *
	 * @return unter welcher Bezeichnung das Gerät bisher im Log stand, oder null
	 */
	public String receiver(int nr, String host) {
		// IP[:controlport[:httpport[:httpip]]], siehe ConnectionConfiguration
		// -1: ohne das Limit wird aus ":" ein leeres Array, und der Aufruf kommt
		// aus AVRApplication.onCreate - die App startete nie wieder
		final String[] parts = host.split(":", -1);
		final String before = own(parts[0], "receiver-" + (nr + 1));
		if (parts.length > 3) {
			own(parts[3], "receiver-" + (nr + 1));
		}
		return before;
	}

	/** Eine Adresse dieses Geräts. */
	public void phone(String address) {
		own(address, "phone");
	}

	private String own(String host, String label) {
		final String key = host.trim();
		if (!active || key.isEmpty()) {
			return null;
		}
		synchronized (hosts) {
			final String before = hosts.get(key);
			// Der erste Receiver behält seine Nummer: steht dieselbe Adresse
			// noch bei einem zweiten, sprängen die Bezeichnungen sonst hin und
			// her.
			if (before != null && !before.startsWith("host-")) {
				return null;
			}
			hosts.put(key, label);
			if (!IPV4.matcher(key).matches()) {
				hostNames.put(Pattern.compile("(?<![\\w.-])"
						+ Pattern.quote(key) + "(?![\\w-])",
						Pattern.CASE_INSENSITIVE), label);
			}
			return before;
		}
	}

	/** IP-, MAC- und UUID-Angaben ersetzen, wo immer sie in der Zeile stehen. */
	public String addresses(String s) {
		if (!active || s == null) {
			return s;
		}
		String ret = UUID.matcher(s).replaceAll("<uuid>");
		ret = replace(ret, IPV4);
		if (ret.indexOf(':') >= 0) {
			ret = replace(ret, COLONS);
		}
		synchronized (hosts) {
			for (Map.Entry<Pattern, String> e : hostNames.entrySet()) {
				ret = e.getKey().matcher(ret).replaceAll(e.getValue());
			}
		}
		return ret;
	}

	private String replace(String s, Pattern pattern) {
		final Matcher m = pattern.matcher(s);
		if (!m.find()) {
			return s;
		}
		final StringBuffer ret = new StringBuffer();
		do {
			m.appendReplacement(ret,
					Matcher.quoteReplacement(pattern == IPV4 ? ipv4(m.group())
							: colons(m.group())));
		} while (m.find());
		m.appendTail(ret);
		return ret.toString();
	}

	private String ipv4(String address) {
		// Netzmasken, Multicast, Loopback und "alle" sagen nichts über das Netz
		// des Anwenders, für die Diagnose aber schon etwas
		for (String part : address.split("\\.")) {
			if (Integer.parseInt(part) > 255) {
				return address;
			}
		}
		final int first = Integer.parseInt(address.substring(0,
				address.indexOf('.')));
		if (first == 0 || first == 127 || first >= 224) {
			return address;
		}
		return host(address);
	}

	private String colons(String token) {
		int count = 0;
		for (int i = 0; i < token.length(); i++) {
			if (token.charAt(i) == ':') {
				count++;
			}
		}
		if (MAC.matcher(token).matches()) {
			return "<mac>";
		}
		// Eine Uhrzeit hat zwei Doppelpunkte, "::" allein ist "alle Adressen"
		final boolean ipv6 = count == 7
				|| (token.contains("::") && token.length() > 2 && !token
						.equals("::1"));
		return ipv6 ? host(token) : token;
	}

	private String host(String address) {
		synchronized (hosts) {
			String label = hosts.get(address);
			if (label == null) {
				if (hosts.size() >= MAX_HOSTS) {
					return "<ip>";
				}
				label = "host-" + (++hostCount);
				hosts.put(address, label);
			}
			return label;
		}
	}

	private static String length(String s) {
		return "<" + s.length() + " chars>";
	}

	/** Der Receiver füllt mit Leerzeichen und 0-Bytes auf. */
	private static String trim(String s) {
		int end = s.length();
		while (end > 0 && s.charAt(end - 1) <= ' ') {
			end--;
		}
		int start = 0;
		while (start < end && s.charAt(start) <= ' ') {
			start++;
		}
		return s.substring(start, end);
	}

	private static String normalize(String s) {
		return NOT_ALNUM.matcher(s.toUpperCase(Locale.ROOT)).replaceAll("");
	}

	private static Set<String> set(String... values) {
		return new HashSet<String>(Arrays.asList(values));
	}

	private final boolean active;
	private final Map<String, String> macros = new HashMap<String, String>();
	private final Map<String, String> hosts = new HashMap<String, String>();
	private final Map<Pattern, String> hostNames = new HashMap<Pattern, String>();
	private int hostCount;

	private static final String MACRO_NAME = "NAME:";
	private static final String MACRO_CMD = "CMD:";
	private static final String MACRO_DELAY = "DELAY:";
	private static final int UNKNOWN_COMMAND_LENGTH = 5;
	// ein Suchlauf fragt über tausend Adressen ab
	private static final int MAX_HOSTS = 2000;

	/**
	 * Befehle, hinter denen Text steht: die Anzeige für Netzwerk und iPod samt
	 * Steuerzeichen, die Suche darin, Zugangsdaten der Musikdienste (NSPANUSN,
	 * NSPANPAS), Name im Netz, Vorwahl- und Eingangsnamen, Zonennamen, Sender
	 * und Titel der Tuner.
	 */
	private static final Pattern TEXT_COMMAND = Pattern
			.compile("(?:NS|IP)[AE]\\d[\\x00-\\x1f]?|NS[A-Z]{3}(?:USN|PAS)|(?:NS|IP)D|NSFRN|NSH\\d{0,2}|OPTPN\\d{0,2}|SSFUN(?:[A-Z0-9/.]+ )?|SSQSN[A-Z0-9]*|SS[A-Z]{1,2}PN[A-G]\\d|R[1-4](?=[^0-9])|TFANNAME|DA(?:STN|ENL|PTY|INF)|(?:HD|XM|ST|SR)(?:ST NAME|CH NAME|ARTIST|TITLE|ALBUM|GENRE|PTY|CHNAME|CAT)");

	/**
	 * Gesendete Befehle mit Text: die Suche in Netzwerk und iPod, siehe
	 * NetDisplay.search(), und was sich unter "Denon protocol command" von Hand
	 * eintippen lässt - Zugangsdaten, Name im Netz, Vorwahl- und Eingangsnamen.
	 * Abfragen bleiben lesbar.
	 */
	private static final Pattern SENT_TEXT = Pattern
			.compile("(?:NS|IP)D|(?:NSFRN|NS[A-Z]{3}(?:USN|PAS)|OPTPN\\d{0,2}|SS(?:FUN|QSN)[A-Z0-9/.]+ )(?! ?\\?)");

	/** Seitenzähler und Spielzeit der Anzeige: "[ 1/26 ]", "1:13 100%". */
	private static final Pattern POSITION = Pattern
			.compile("[\\[\\]\\s\\d/:%]*[/:%][\\[\\]\\s\\d/:%]*");
	private static final Pattern VALUE = Pattern
			.compile("[-+.\\d]+|ON|OFF|TRUE|FALSE|USE|DEL|on|off");
	private static final Pattern NUMBERED_NAME = Pattern
			.compile("(?:(?:Z\\d)?(?:QUICK|SMART)(?:SELECT)?(?:MAIN|Z\\d)?|ZONE|GAME|HDMI|AUX|OPTICAL|COAXIAL|ANALOG|DIGITAL)\\d");
	private static final Pattern NOT_ALNUM = Pattern.compile("[^\\p{L}\\p{N}]");
	private static final Pattern IPV4 = Pattern
			.compile("(?<![\\d.])\\d{1,3}(?:\\.\\d{1,3}){3}(?![\\d]|\\.\\d)");
	private static final Pattern COLONS = Pattern
			.compile("(?<![\\w:.])[0-9a-fA-F]{0,4}(?::[0-9a-fA-F]{0,4}){2,7}(?:%\\w+)?(?![\\w:])");
	private static final Pattern MAC = Pattern
			.compile("[0-9a-fA-F]{2}(?::[0-9a-fA-F]{2}){5}");
	private static final Pattern UUID = Pattern
			.compile("(?i)(?<=uuid:)[^\\s:\\]]+|[0-9a-f]{8}(?:-[0-9a-f]{4}){3}-[0-9a-f]{12}");

	private static final Set<String> STANDARD_SCREENS = set("NOWPLAYING",
			"PLEASEWAIT", "AUTHENTICATING", "NETWORK", "NETUSB",
			"INTERNETRADIO", "ONLINEMUSIC", "FAVORITES", "MEDIASERVER",
			"SERVER", "USB", "IPOD", "USBIPOD", "EMPTY", "NOTCONNECTED");

	private static final Set<String> STANDARD_NAMES = set("MAINZONE", "MAIN",
			"SOURCE", "TUNER", "PHONO", "CD", "CDR", "CDRTAPE", "CDRTAPE1",
			"DVD", "DVDBLURAY", "BD", "BLURAY", "HDP", "HDRADIO", "TV",
			"TVAUDIO", "TVCBL", "CBLSAT", "SATCBL", "SAT", "VCR", "VCR1",
			"VCR2", "DVR", "DVR1", "DVR2", "MPLAY", "MEDIAPLAYER", "GAME",
			"DOCK", "VAUX", "AUX", "XM", "SIRIUS", "SIRIUSXM", "DAB", "TAPE",
			"IPOD", "USB", "USBIPOD", "NET", "NETUSB", "NETWORK", "SERVER",
			"IRADIO", "INTERNETRADIO", "ONLINEMUSIC", "FAVORITES", "PANDORA",
			"SPOTIFY", "NAPSTER", "RHAPSODY", "LASTFM", "FLICKR", "BT",
			"BLUETOOTH", "MXPORT", "8KINPUT", "ALLZONESTEREO", "QUICK");

	// Nur TestPrivacy tauscht sie aus: die Tests laufen im Debug-Build, in dem
	// sonst nichts ersetzt würde
	static volatile Privacy instance = new Privacy(!BuildConfig.DEBUG);
}
