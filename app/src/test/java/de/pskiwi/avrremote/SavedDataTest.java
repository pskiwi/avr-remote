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
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.io.File;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import android.content.Context;
import android.content.SharedPreferences;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.PreferenceManager;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;

import de.pskiwi.avrremote.core.ConnectionConfiguration;
import de.pskiwi.avrremote.core.Macro;
import de.pskiwi.avrremote.core.MacroManager;
import de.pskiwi.avrremote.core.RenameService;
import de.pskiwi.avrremote.core.RenameService.RenameCategory;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.log.LogMode;
import de.pskiwi.avrremote.models.AVR3310;
import de.pskiwi.avrremote.models.AVRX2200W;
import de.pskiwi.avrremote.models.ModelArea;
import de.pskiwi.avrremote.models.ModelConfigurator;

/**
 * Einstellungen, Umbenennungen und Makros überstehen Neustart und Update.
 *
 * Die Dateien unter {@code src/test/resources/.../saved/<Version>} hat der Code
 * der jeweiligen Version geschrieben, in Robolectric und mit erfundenen Daten.
 * Nicht von Hand ändern, sonst belegen sie nichts mehr. Kommt eine Version
 * dazu, die etwas anders speichert, gehört ein Ordner von ihr daneben.
 */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 })
public final class SavedDataTest {

	private final AVRApplication app = (AVRApplication) RuntimeEnvironment
			.getApplication();

	@Test
	public void updateFrom180KeepsEverything() throws Exception {
		install("1.8.0");
		checkSavedData();
		// gab es noch nicht
		assertNull(AVRSettings.getReportedArea(app, 0));
	}

	@Test
	public void updateFrom191KeepsEverything() throws Exception {
		install("1.9.1");
		checkSavedData();
		assertEquals(ModelArea.Europe, AVRSettings.getReportedArea(app, 0));
	}

	private void checkSavedData() {
		// liest und bereinigt die Modellnamen, wie beim Start
		final ModelConfigurator configurator = new ModelConfigurator(app,
				app.getRenameService());
		assertEquals(AVR3310.class, configurator.getModel().getClass());
		assertEquals(ModelArea.NorthAmerica, configurator.getArea());
		assertEquals(2, configurator.getZoneCount());
		final ConnectionConfiguration connection = configurator
				.getConnectionConfig();
		assertEquals("192.0.2.11", connection.getIP());
		assertEquals(23, connection.getPort());
		assertEquals("http://192.0.2.11:8080/", connection.getBaseURL());

		assertEquals("192.0.2.10", AVRSettings.getAVRIP(app, 0));
		assertEquals("", AVRSettings.getAVRIP(app, 2));
		// 1.8.0 hat "AVR-X2200W (experimental)" gespeichert
		assertEquals("AVR-X2200W", AVRSettings.getAVRModel(app, 0));
		assertEquals("AVR-3310", AVRSettings.getAVRModel(app, 1));
		AVRSettings.setAVRIndex(app, 0);
		assertEquals(AVRX2200W.class, new ModelConfigurator(app,
				app.getRenameService()).getModel().getClass());

		assertEquals(VolumeDisplay.Absolute, AVRSettings.getVolumeDisplay(app));
		assertEquals(30, AVRSettings.getDisconnectTimeout(app));
		assertEquals(LogMode.LogFile, AVRSettings.getDebugMode(app));
		assertEquals(BackgroundTheme.Water, AVRSettings.getBackgroundTheme(app));
		assertEquals("/IPHONE/top.asp", AVRSettings.getPDAWeb(app));
		assertEquals("iPod", AVRSettings.getIPodInput(app));
		assertTrue(AVRSettings.isUseMobileNetwork(app));
		assertFalse(AVRSettings.isUseReceiverSettings(app));
		assertTrue(AVRSettings.isShowNotification(app));
		assertTrue(AVRSettings.isDevelopMode(app));
		final Map<String, Integer> levels = new HashMap<String, Integer>();
		levels.put("FL", 52);
		levels.put("SW", 40);
		assertEquals(levels, AVRSettings.getLevelPresets(app, 0, 1));

		final RenameService renames = new RenameService(app);
		assertEquals("Kino & \"Film\" <1>", renames.rename("DVD", "",
				RenameCategory.SOURCE));
		assertEquals("Küche \ud83d\udcfa", renames.rename("TV", "",
				RenameCategory.SOURCE));
		assertTrue(renames.check("CD", "", RenameCategory.SOURCE).isDelete());
		assertEquals("Wohnzimmer", renames.getZoneName(Zone.Main));
		assertEquals("Terrasse", renames.getZoneName(Zone.Z2));
		assertEquals("Abend", renames.getQuickSelect(Zone.Main).getValues()[0]);

		final Macro macro = new MacroManager(app).getMacro(AVRSettings
				.getMacro(app, 1));
		assertNotNull(macro);
		final StringWriter commands = new StringWriter();
		macro.save(new PrintWriter(commands));
		assertEquals("NAME:Kino|CMD:SIDVD|DELAY:10|CMD:MV45", commands
				.toString().trim().replaceAll("\\R", "|"));

		checkSettingsScreen();
	}

	/**
	 * Die Einstellungen lassen sich mit den alten Werten öffnen, ändern dabei
	 * keinen davon und bieten jeden noch an.
	 */
	@SuppressWarnings("deprecation")
	private void checkSettingsScreen() {
		final Map<String, ?> before = new HashMap<String, Object>(getPrefs()
				.getAll());
		final AVRSettings screen = Robolectric.buildActivity(AVRSettings.class)
				.create().get();
		assertEquals(before, getPrefs().getAll());
		for (String key : new String[] { "AVRModel", "AVRModel_2",
				"AVRModelArea", "AVRZoneCount", "AVRVolumeDisplay",
				"AVRDisconnectTimeout", "debugMode" }) {
			final Preference preference = screen.findPreference(key);
			assertNotNull(key, preference);
			assertNotNull(key + " nicht mehr in der Liste",
					((ListPreference) preference).getEntry());
		}
	}

	@Test
	public void receiversDoNotShareSettings() {
		for (int i = 0; i < AVRSettings.MAX_RECEIVERS; i++) {
			AVRSettings.setAVRIP(app, " 192.0.2." + i + " ", i);
			AVRSettings.setAVRModel(app, "AVR-" + i, i);
			for (int preset = 1; preset <= 3; preset++) {
				AVRSettings.setLevelPreset(app, level(10 * i + preset), i,
						preset);
			}
		}
		for (int i = 0; i < AVRSettings.MAX_RECEIVERS; i++) {
			assertEquals("192.0.2." + i, AVRSettings.getAVRIP(app, i));
			assertEquals("AVR-" + i, AVRSettings.getAVRModel(app, i));
			for (int preset = 1; preset <= 3; preset++) {
				assertEquals(level(10 * i + preset),
						AVRSettings.getLevelPresets(app, i, preset));
			}
		}
	}

	/** Die gemeldete Region gehört zu dem Gerät, das unter der Adresse stand. */
	@Test
	public void reportedAreaIsForgottenWithTheAddress() {
		AVRSettings.setAVRIP(app, "192.0.2.1", 1);
		AVRSettings.setReportedArea(app, ModelArea.Japan, 1, "192.0.2.1");
		assertEquals(ModelArea.Japan, AVRSettings.getReportedArea(app, 1));
		assertNull(AVRSettings.getReportedArea(app, 0));
		AVRSettings.setAVRIP(app, "192.0.2.2", 1);
		assertNull(AVRSettings.getReportedArea(app, 1));
	}

	@Test
	public void resetKeepsOnlyTheFirstAddress() throws Exception {
		install("1.9.1");
		AVRSettings.resetSettings(app);
		assertEquals("192.0.2.10", AVRSettings.getAVRIP(app, 0));
		assertEquals("", AVRSettings.getAVRIP(app, 1));
		assertEquals("", AVRSettings.getAVRModel(app, 0));
		assertEquals("", AVRSettings.getMacro(app, 1));
		assertTrue(AVRSettings.getLevelPresets(app, 0, 1).isEmpty());
	}

	private static Map<String, Integer> level(int value) {
		final Map<String, Integer> ret = new HashMap<String, Integer>();
		ret.put("FL", value);
		return ret;
	}

	private SharedPreferences getPrefs() {
		return PreferenceManager.getDefaultSharedPreferences(app);
	}

	/** Legt der App hin, was {@code version} hinterlassen hat. */
	@SuppressWarnings("unchecked")
	private void install(String version) throws Exception {
		copy(version, "avrrenames.xml", app.getFilesDir());
		copy(version, "macros.txt", app.getFilesDir());
		// Die eigentliche Datei hält Android schon im Speicher, deshalb unter
		// anderem Namen lesen lassen und übertragen
		copy(version, "preferences.xml", new File(app.getDataDir(),
				"shared_prefs"));
		final SharedPreferences.Editor editor = getPrefs().edit().clear();
		final Map<String, ?> saved = app.getSharedPreferences("preferences",
				Context.MODE_PRIVATE).getAll();
		assertFalse(saved.isEmpty());
		for (Map.Entry<String, ?> e : saved.entrySet()) {
			final Object value = e.getValue();
			if (value instanceof Boolean) {
				editor.putBoolean(e.getKey(), (Boolean) value);
			} else if (value instanceof Integer) {
				editor.putInt(e.getKey(), (Integer) value);
			} else if (value instanceof Set) {
				editor.putStringSet(e.getKey(), (Set<String>) value);
			} else {
				editor.putString(e.getKey(), (String) value);
			}
		}
		editor.commit();
	}

	private static void copy(String version, String name, File dir)
			throws Exception {
		dir.mkdirs();
		try (InputStream in = SavedDataTest.class.getResourceAsStream("saved/"
				+ version + "/" + name)) {
			Files.copy(in, new File(dir, name).toPath(),
					StandardCopyOption.REPLACE_EXISTING);
		}
	}
}
