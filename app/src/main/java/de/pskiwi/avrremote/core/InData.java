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
package de.pskiwi.avrremote.core;

import de.pskiwi.avrremote.EmulationDetector;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.Privacy;

/** Eine gelesene Daten-Zeile */
public final class InData {

	public InData(char[] data, int count) {
		this.data = data;
		this.count = count;
	}

	public InData(String cmd) {
		this.data = cmd.toCharArray();
		count = cmd.length();
	}

	private static boolean isNumber(String s) {
		final int length = s.length();
		if (length == 0) {
			return false;
		}
		for (int i = 0; i < length; i++) {
			char ch = s.charAt(i);
			if (!Character.isDigit(ch)) {
				return false;
			}
		}
		return true;
	}

	@Override
	public String toString() {
		return new String(data, offset, count - offset);
	}

	public boolean isNumber() {
		return isNumber(toString());
	}

	public boolean isEmpty() {
		return count == 0;
	}

	public int asNumber() {
		try {
			String s = toString().trim();
			if ("OFF".equals(s)) {
				return -1;
			}
			return Integer.parseInt(s);
		} catch (NumberFormatException x) {
			// ohne x: dessen Meldung wiederholt den Text
			Logger.error("Illegal number [" + toDebugString() + "]", null);
			return -1;
		}
	}

	public char charAt(int i) {
		return data[i + offset];
	}

	public int length() {
		return count;
	}

	public void setOffset(int start) {
		this.offset = start;
	}

	public String extractLine(int toAdd) {
		try {
			final int start = offset + toAdd;
			final byte[] raw = new byte[data.length - start];
			int count = 0;
			for (int i = start; i < data.length; i++) {
				// Der Receiver schickt Bytes, die hier je in einem char
				// stehen. Die Verengung auf byte nimmt die unteren acht Bit -
				// genau das, was ein früheres "data[i] > 127 ? data[i] - 256"
				// von Hand tat, denn -256 lässt eben diese Bits unberührt.
				raw[i - start] = (byte) data[i];
				if (data[i] != 0) {
					count++;
				} else {
					break;
				}
			}
			return new String(raw, 0, count, "UTF-8");
		} catch (Exception x) {
			throw new RuntimeException(x);
		}
	}

	private String toHexDebug(int max) {
		StringBuilder ret = new StringBuilder("(");
		int maxIndex = count > max ? max : count;
		for (int i = 0; i < maxIndex; i++) {
			if (ret.length() > 1) {
				ret.append(",");
			}
			ret.append(Integer.toHexString(data[i]));
		}
		ret.append(")");
		return ret.toString();
	}

	/** Der Anfang der ganzen Nachricht, höchstens bis zum ersten Text. */
	String getCommandHead(int max) {
		final String message = new String(data, 0, count);
		final int textStart = Privacy.get().textStart(message);
		return escape(message.substring(0, Math.min(max,
				textStart >= 0 ? textStart : count)));
	}

	public String toDebugString() {
		return toDebugString(Privacy.get());
	}

	/** Mit eigener Privacy nur für InDataTest. */
	String toDebugString(Privacy privacy) {
		// Ab hier stehen Titel, Sender oder selbst vergebene Namen. Auch die
		// Hex-Ausgabe hört davor auf, sie wäre sonst dasselbe in lesbar.
		final int textStart = privacy.textStart(new String(data, 0, count));
		if (textStart >= offset) {
			return escape(new String(data, offset, textStart - offset))
					+ privacy.text(new String(data, textStart, count
							- textStart)) + toHexDebug(textStart);
		}
		if (textStart >= 0) {
			return privacy.text(toString()) + toHexDebug(textStart);
		}
		// Erst hier abgefragt, nicht in einem Klassenfeld: EmulationDetector
		// liest android.os.Build, und das ist auf einer nackten JVM null. Als
		// static-Initialisierer hätte InData sich damit aus jedem Unit-Test
		// ausgesperrt, für eine reine Debug-Ausgabe. EmulationDetector rechnet
		// selbst nur einmal, das hier ist ein Feldzugriff.
		final boolean extendedDebug = EmulationDetector.isEmulator();
		final int max = extendedDebug ? count : (count > MAX_DEBUG ? MAX_DEBUG
				: count);
		return toBaseDebug() + toHexDebug(max);
	}

	private String toBaseDebug() {
		String ret = toString();
		if (ret.length() > MAX_DEBUG) {
			ret = ret.substring(0, MAX_DEBUG) + "...";
		}
		return escape(ret);
	}

	private static String escape(String s) {
		final char[] chars = s.toCharArray();
		final StringBuilder r = new StringBuilder();
		for (int i = 0; i < chars.length; i++) {
			final char ch = chars[i];
			if (ch < 32 || ch > 127) {
				r.append("{" + Integer.toHexString(ch) + "}");
			} else {
				r.append(ch);
			}
		}
		return r.toString();
	}

	public int getDisplayLineNumber() {
		return charAt(0) - '0';
	}

	private int offset;
	private final char[] data;
	private final int count;
	private final static int MAX_DEBUG = 15;

}
