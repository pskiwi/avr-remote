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

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNull;

import java.util.Arrays;

import org.junit.Test;

/**
 * Was der Hinweis vor dem Senden als "nicht enthalten" zusagt. Jeder Test baut
 * sich eine eigene {@link Privacy}: die gemeinsame ist im Debug-Build, in dem
 * die Tests laufen, abgeschaltet.
 */
public class PrivacyTest {

	private final Privacy privacy = TestPrivacy.active();

	@Test
	public void addressesKeepTheirRole() {
		privacy.receiver(0, "192.168.10.30");
		privacy.phone("192.168.10.12");
		assertEquals(
				"failed to connect to /receiver-1 (port 23) from /phone (port 43148) after 2500ms",
				privacy.addresses("failed to connect to /192.168.10.30 (port 23) from /192.168.10.12 (port 43148) after 2500ms"));
		assertEquals("GET [http://receiver-1:8080/description.xml]",
				privacy.addresses("GET [http://192.168.10.30:8080/description.xml]"));
	}

	@Test
	public void sameUnknownAddressSameNumber() {
		assertEquals("host-1 host-2 host-1",
				privacy.addresses("10.0.0.5 10.0.0.6 10.0.0.5"));
	}

	@Test
	public void scannedAddressBecomingTheReceiverIsReported() {
		privacy.addresses("10.0.0.5");
		assertEquals("host-1", privacy.receiver(0, "10.0.0.5"));
		assertNull(privacy.receiver(0, "10.0.0.5"));
		// dieselbe Adresse beim zweiten Receiver ändert die Bezeichnung nicht
		assertNull(privacy.receiver(1, "10.0.0.5"));
		assertEquals("receiver-1", privacy.addresses("10.0.0.5"));
	}

	@Test
	public void hostNamesOfReceivers() {
		privacy.receiver(0, "denon.fritz.box");
		privacy.receiver(1, "avr:23:80:web.home");
		assertEquals("[receiver-1] avrremote [receiver-2:23] http://receiver-2/",
				privacy.addresses("[Denon.fritz.box] avrremote [avr:23] http://web.home/"));
	}

	/** Eine nur aus Doppelpunkten bestehende Einstellung stoppte jeden Start. */
	@Test
	public void receiverSettingWithoutHost() {
		for (String setting : new String[] { "", ":", "::", ":::", "::::" }) {
			assertNull(setting, privacy.receiver(0, setting));
		}
		assertEquals("a:b 10.0.0", privacy.addresses("a:b 10.0.0"));
	}

	@Test
	public void hardwareAddresses() {
		assertEquals("a <mac> b", privacy.addresses("a 00:05:cd:12:34:56 b"));
		assertEquals("uuid:<uuid>::upnp", privacy.addresses(
				"uuid:5f9ec1b3-ff59-19bb-8530-0005cd123456::upnp")
				.replaceAll("(<uuid>).*", "$1::upnp"));
		assertEquals("/host-1 /host-2",
				privacy.addresses("/fe80::1c2d:3e%wlan0 /2001:db8:0:1:2:3:4:5"));
	}

	@Test
	public void whatIsNoAddressStays() {
		final String line = "2026-08-04  20:22:07.667 #0 - INFO : [main] 1.8.0 OS3.0.303.0 "
				+ "0.0.0.0 127.0.0.1 239.255.255.250:1900 255.255.255.0 :: "
				+ "(4e,53,45,30) FWR:62,SBR:62 java.lang.Foo.bar(Foo.java:12)";
		assertEquals(line, privacy.addresses(line));
	}

	@Test
	public void textKeepsItsLength() {
		assertEquals("<14 chars>", privacy.text("Some Song Name\0\0  "));
		assertEquals("Now Playing", privacy.text("Now Playing  "));
		assertEquals("[    1/26   ]", privacy.text("   [    1/26   ]"));
		assertEquals("", privacy.text("   "));
		assertNull(privacy.text(null));
	}

	@Test
	public void factoryNamesStayReadable() {
		assertEquals(
				"[TV/CBL, Z2 Quick Select 1, MAIN ZONE, Quick Main 0, Zone 2, , USE, -42.0, <7 chars>]",
				privacy.names(Arrays.asList("TV/CBL", "Z2 Quick Select 1",
						"MAIN ZONE", "Quick Main 0", "Zone 2", "", "USE",
						"-42.0", "ANNA'S*")));
	}

	@Test
	public void macrosAreNumbered() {
		assertEquals("NAME:macro-1", privacy.macroLine("NAME:Anna abends"));
		assertEquals("CMD:Z3MUON", privacy.macroLine("CMD:Z3MUON"));
		assertEquals("macro-1",
				privacy.setting("avrmacro_1", "Anna abends"));
	}

	@Test
	public void searchTermsInCommandsAreReplaced() {
		assertEquals("NSD<9 chars>", privacy.command("NSDSome Song"));
		// großgeschrieben sieht der Begriff aus wie ein Befehl
		assertEquals("IPD<4 chars>", privacy.command("IPDSONG"));
		assertEquals("CMD:NSD<9 chars>",
				privacy.macroLine("CMD:NSDSome Song"));
		assertEquals("<11 chars>", privacy.macroLine("second line"));
		assertNull(privacy.command(null));
	}

	/** Von Hand eingetippt; der Dialog macht Großbuchstaben daraus. */
	@Test
	public void namesInCommandsAreReplaced() {
		assertEquals("NSFRN<12 chars>", privacy.command("NSFRNANNAS KELLER"));
		assertEquals("NSFRN<12 chars>", privacy.command("NSFRN ANNAS KELLER"));
		assertEquals("SSFUNDVD <10 chars>",
				privacy.command("SSFUNDVD ANNAS FILM"));
		assertEquals("NSPANPAS<6 chars>", privacy.command("NSPANPASGEHEIM"));
		assertEquals("OPTPN01<8 chars>", privacy.command("OPTPN01ANNAS FM"));
	}

	/** Sonst sagt das Log nicht mehr, was gesendet wurde. */
	@Test
	public void otherCommandsStayReadable() {
		for (String cmd : new String[] { "PW?", "MV45", "SIDVD", "R1CD",
				"NSE", "NS9D", "NSH01", "SSFUN ?", "NSFRN ?", "NSFRN?", "OPTPN?", "PSFRONT?", "IP94",
				"VSASP ?" }) {
			assertEquals(cmd, privacy.command(cmd));
		}
		assertEquals("DELAY:10", privacy.macroLine("DELAY:10"));
		assertEquals("# saved : Mon", privacy.macroLine("# saved : Mon"));
	}

	@Test
	public void settings() {
		privacy.receiver(0, "10.0.0.5");
		assertEquals("receiver-1", privacy.setting("avrip", "10.0.0.5"));
		assertEquals("<own image>", privacy.setting("AVRBackground",
				"content://media/external/images/4711"));
		assertEquals("AVR-3313", privacy.setting("AVRModel", "AVR-3313"));
		assertEquals("true", privacy.setting("AVRDevelop", true));
	}

	@Test
	public void iPodInputIsAName() {
		assertEquals("<11 chars>",
				privacy.setting("AVRIpodInput", "Annas Musik"));
		assertEquals("TV/CBL", privacy.setting("AVRIpodInput", "TV/CBL"));
		assertEquals("", privacy.setting("AVRIpodInput", ""));
	}

	/** Die Adresse zur gemeldeten Region überlebt einen Wechsel des Receivers. */
	@Test
	public void addressOfAFormerReceiver() {
		privacy.receiver(0, "denon.fritz.box");
		assertEquals("receiver-1",
				privacy.setting("AVRReportedAreaIP", "denon.fritz.box"));
		assertEquals("<other host>",
				privacy.setting("AVRReportedAreaIP_2", "annas-avr.home"));
		assertEquals("host-1:23:80:<other host>",
				privacy.setting("AVRReportedAreaIP", "10.0.0.5:23:80:web.home"));
		assertEquals("127.0.0.1",
				privacy.setting("AVRReportedAreaIP", "127.0.0.1"));
	}

	@Test
	public void debugBuildsShowEverything() {
		final Privacy off = new Privacy(false);
		off.receiver(0, "10.0.0.5");
		assertEquals("10.0.0.5", off.addresses("10.0.0.5"));
		assertEquals("Some Song", off.text("Some Song"));
		assertEquals("Anna", off.name("Anna"));
		assertFalse(off.isActive());
	}
}
