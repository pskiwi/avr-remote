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
package de.pskiwi.avrremote.http;

import java.io.IOException;
import java.net.ConnectException;
import java.net.URL;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import android.os.SystemClock;
import de.pskiwi.avrremote.log.Logger;

/**
 * Pauses and resumes over UPnP what the receiver plays itself. On the control
 * port the command for pause is also Enter: with a list on the display it may
 * start the marked entry.
 *
 * Only the AVTransport service is asked. On an AVR-3310 a question to one of
 * Denon's own services stayed without an answer, and the web server was stuck
 * for a while afterwards.
 */
public final class MediaRenderer {

	/** What has become of a tap. */
	public enum Result {
		Done,
		/** Nothing was changed, another way may be tried. */
		NotPossible,
		/** It may have arrived, a second command could take it back. */
		Unknown
	}

	public MediaRenderer() {
		this(UPNP_PORT);
	}

	/** For the tests. */
	public MediaRenderer(int port) {
		this.port = port;
	}

	/** Blocks for some seconds at most, not for the main thread. */
	public synchronized Result togglePause(String ip) {
		final String description = "http://" + ip + ":" + port
				+ "/description.xml";
		if (!description.equals(descriptionURL)) {
			descriptionURL = description;
			controlURL = null;
			failedAt = NEVER;
			works = false;
			lastState = null;
		}
		if (failedAt != NEVER
				&& SystemClock.elapsedRealtime() - failedAt < TRY_AGAIN_AFTER) {
			return Result.NotPossible;
		}
		final String state;
		try {
			if (controlURL == null) {
				controlURL = findControlURL(description, new String(
						HTTPSupport.get(description, MAX_LENGTH, TIMEOUT),
						"UTF-8"));
			}
			state = controlURL != null ? getState() : null;
		} catch (IOException | RuntimeException x) {
			// the address comes from the receiver, see DeviceDescription.read()
			Logger.info("no UPnP state: " + x);
			if (!works) {
				giveUpForNow();
			}
			return Result.NotPossible;
		}
		if (state == null) {
			Logger.info("no UPnP transport");
			giveUpForNow();
			return Result.NotPossible;
		}
		Logger.info("UPnP state: " + state);
		works = true;
		final long now = SystemClock.elapsedRealtime();
		// The last one had no effect, maybe this source cannot be paused here
		final boolean ignored = state.equals(lastState)
				&& now - lastChange < IGNORED_WITHIN;
		lastState = state;
		lastChange = now;
		if (ignored) {
			lastState = null;
			return Result.NotPossible;
		}
		if (state.equals(PLAYING)) {
			return change("Pause", "");
		}
		if (state.equals(PAUSED)) {
			return change("Play", "<Speed>1</Speed>");
		}
		// It is not known whether every source is reported here
		return Result.NotPossible;
	}

	private String getState() throws IOException {
		final byte[] answer = call("GetTransportInfo", "");
		if (answer == null) {
			return null;
		}
		final Matcher m = STATE.matcher(new String(answer, "UTF-8"));
		return m.find() ? m.group(1) : null;
	}

	private Result change(String action, String arguments) {
		try {
			return call(action, arguments) != null ? Result.Done
					: Result.NotPossible;
		} catch (ConnectException x) {
			Logger.info("UPnP " + action + " not sent: " + x);
			return Result.NotPossible;
		} catch (IOException | RuntimeException x) {
			Logger.info("no answer to UPnP " + action + ": " + x);
			return Result.Unknown;
		}
	}

	private byte[] call(String action, String arguments) throws IOException {
		return HTTPSupport.callAction(controlURL, SERVICE + "#" + action,
				"<?xml version=\"1.0\" encoding=\"utf-8\"?>\r\n"
						+ "<s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\""
						+ " s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\">"
						+ "<s:Body><u:" + action + " xmlns:u=\"" + SERVICE
						+ "\"><InstanceID>0</InstanceID>" + arguments + "</u:"
						+ action + "></s:Body></s:Envelope>", MAX_LENGTH,
				TIMEOUT);
	}

	private void giveUpForNow() {
		controlURL = null;
		failedAt = SystemClock.elapsedRealtime();
	}

	/** @return null if there is none, or if it is on another device */
	static String findControlURL(String descriptionURL, String description)
			throws IOException {
		for (String service : description.split("</service\\s*>")) {
			final Matcher url = CONTROL_URL.matcher(service);
			if (service.contains(">" + SERVICE + "<") && url.find()) {
				final URL base = new URL(descriptionURL);
				final URL ret = new URL(base, url.group(1).trim());
				return ret.getProtocol().equals("http")
						&& ret.getHost().equals(base.getHost()) ? ret
						.toString() : null;
			}
		}
		return null;
	}

	private final int port;
	private String descriptionURL;
	private String controlURL;
	private long failedAt = NEVER;
	/** Has told its state before, a single lost answer means nothing then. */
	private boolean works;
	/** Before the last command. */
	private String lastState;
	private long lastChange;

	private static final long NEVER = -1;
	private static final int UPNP_PORT = 8080;
	/** The user waits for every single request. */
	private static final int TIMEOUT = 2000;
	/** A receiver without it should not cost the time on every tap. */
	private static final long TRY_AGAIN_AFTER = 10 * 60 * 1000;
	/** An impatient second tap, not one after somebody else resumed. */
	private static final long IGNORED_WITHIN = 10 * 1000;
	private static final int MAX_LENGTH = 64 * 1024;
	private static final String SERVICE = "urn:schemas-upnp-org:service:AVTransport:1";
	private static final String PLAYING = "PLAYING";
	private static final String PAUSED = "PAUSED_PLAYBACK";
	private static final Pattern CONTROL_URL = Pattern
			.compile("<controlURL\\s*>([^<]*)</controlURL");
	private static final Pattern STATE = Pattern
			.compile("<CurrentTransportState[^>]*>\\s*([A-Z_]+)\\s*<");
}
