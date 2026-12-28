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

import java.io.File;
import java.io.IOException;
import java.net.UnknownHostException;
import java.util.HashMap;
import java.util.Map;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.SharedPreferences;
import android.content.SharedPreferences.OnSharedPreferenceChangeListener;
import android.content.pm.PackageManager;
import android.content.pm.PackageManager.NameNotFoundException;
import android.net.Uri;
import android.os.AsyncTask;
import android.os.Build;
import android.os.Bundle;
import android.preference.EditTextPreference;
import android.preference.ListPreference;
import android.preference.Preference;
import android.preference.Preference.OnPreferenceClickListener;
import android.preference.PreferenceActivity;
import android.preference.PreferenceGroup;
import android.preference.PreferenceManager;
import android.preference.PreferenceScreen;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import de.pskiwi.avrremote.core.ConnectionConfiguration;
import de.pskiwi.avrremote.log.LogMode;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.Privacy;
import de.pskiwi.avrremote.models.ModelArea;

public final class AVRSettings extends PreferenceActivity implements
		OnSharedPreferenceChangeListener {

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		addPreferencesFromResource(R.xml.settings);
		addTitle(findViewById(android.R.id.content),
				getString(R.string.Settings), this::finish);
		EdgeToEdge.apply(this);

		getPreferenceScreen().getSharedPreferences()
				.registerOnSharedPreferenceChangeListener(this);

		// vor dem SummaryUpdater, der die Einträge liest
		initRegions();
		summaryUpdater = new PreferenceSummaryUpdater(this);

		Preference customPref = (Preference) findPreference("customBackground");
		customPref
				.setOnPreferenceClickListener(new OnPreferenceClickListener() {

					public boolean onPreferenceClick(Preference preference) {

						AVRSettings.this
								.startActivityForResult(
										new Intent(
												Intent.ACTION_PICK,
												android.provider.MediaStore.Images.Media.INTERNAL_CONTENT_URI),
										SELECT_IMAGE);

						return true;
					}

				});
		findPreference("rename").setOnPreferenceClickListener(
				new OnPreferenceClickListener() {
					public boolean onPreferenceClick(Preference preference) {
						showRename();
						return true;
					}
				});
		updateEnablement();
	}

	/**
	 * Die Liste nennt die Eingaenge und Modi des Modells. Ein eben erst
	 * gewaehltes uebernimmt sonst erst onStop(), und das laeuft, nachdem der
	 * naechste Bildschirm seine Liste schon aufgebaut hat.
	 */
	private void showRename() {
		if (changed) {
			getApp().reconfigure();
			changed = false;
		}
		startActivity(new Intent(this, RenameActivity.class));
	}

	/**
	 * Vor den festen Regionen steht "Automatisch" mit dem leeren Wert, den auch
	 * eine nie angefasste Einstellung hat. Im Code statt in {@code lists.xml},
	 * weil der Eintrag die erkannte Region nennt.
	 */
	private void initRegions() {
		final ListPreference pref = (ListPreference) findPreference(MODEL_AREA);
		final String[] regions = getResources().getStringArray(R.array.regions);
		final String[] names = getResources().getStringArray(
				R.array.regionNames);
		final String automatic = getApp().getModelConfigurator()
				.getAutomaticArea().name();
		final String[] entries = new String[regions.length + 1];
		final String[] values = new String[regions.length + 1];
		values[0] = "";
		for (int i = 0; i < regions.length; i++) {
			entries[i + 1] = names[i];
			values[i + 1] = regions[i];
			// "North America" -> "NorthAmerica"
			if (regions[i].replace(" ", "").equals(automatic)) {
				entries[0] = getString(R.string.RegionAutomatic, names[i]);
			}
		}
		pref.setEntries(entries);
		pref.setEntryValues(values);
	}

	@Override
	public boolean onPreferenceTreeClick(PreferenceScreen screen,
			Preference preference) {
		final boolean ret = super.onPreferenceTreeClick(screen, preference);
		// Der Dialog ist hier schon offen: performClick() zeigt ihn vorher.
		preparePages();
		keepInput(getPreferenceScreen());
		return ret;
	}

	@Override
	protected void onRestoreInstanceState(Bundle state) {
		super.onRestoreInstanceState(state);
		// nach einer Drehung öffnet das Framework Unterseite und Eingabefeld
		// von selbst
		preparePages();
		keepInput(getPreferenceScreen());
	}

	/**
	 * Eine Unterseite ist ein Dialog mit eigenem Fenster über den ganzen
	 * Bildschirm. {@link EdgeToEdge} der Activity erreicht ihn nicht, und das
	 * Theme zeigt keinen Titel - beides bekommt er hier.
	 */
	private void preparePages() {
		for (String key : PAGES) {
			final PreferenceScreen page = (PreferenceScreen) findPreference(key);
			final Dialog dialog = page.getDialog();
			if (dialog == null || !dialog.isShowing()) {
				continue;
			}
			final ViewGroup content = dialog.findViewById(android.R.id.content);
			if (content == null || content.getChildCount() != 1
					|| content.findViewById(R.id.screenTitle) != null) {
				continue;
			}
			addTitle(content, page.getTitle(), dialog::dismiss);
			EdgeToEdge.apply(content);
		}
	}

	/** Setzt die Titelzeile über die Liste, die das Framework gebaut hat. */
	private void addTitle(ViewGroup content, CharSequence title, Runnable back) {
		final View list = content.getChildAt(0);
		content.removeView(list);
		final ViewGroup titled = (ViewGroup) getLayoutInflater().inflate(
				R.layout.settings_page, content, false);
		ScreenTitle.init(titled, title, back);
		titled.addView(list, new LinearLayout.LayoutParams(
				ViewGroup.LayoutParams.MATCH_PARENT, 0, 1));
		content.addView(titled);
	}

	/** Ein Tipp neben ein offenes Eingabefeld verwürfe das Getippte. */
	private static void keepInput(PreferenceGroup group) {
		for (int i = 0; i < group.getPreferenceCount(); i++) {
			final Preference p = group.getPreference(i);
			if (p instanceof PreferenceGroup) {
				keepInput((PreferenceGroup) p);
			} else if (p instanceof EditTextPreference) {
				final Dialog dialog = ((EditTextPreference) p).getDialog();
				if (dialog != null) {
					dialog.setCanceledOnTouchOutside(false);
				}
			}
		}
	}

	private void updateEnablement() {
		boolean enable = getBackgroundTheme(this) == BackgroundTheme.Custom;
		Preference customPref = (Preference) findPreference("customBackground");
		customPref.setEnabled(enable);
		Preference colorPref = (Preference) findPreference("AVRTextColor");
		colorPref.setEnabled(enable);
	}

	public void onActivityResult(int requestCode, int resultCode, Intent data) {
		super.onActivityResult(requestCode, resultCode, data);
		if (requestCode == SELECT_IMAGE)
			if (resultCode == Activity.RESULT_OK) {
				Uri selectedImage = data.getData();
				Logger.info("set background: own image");
				AVRSettings.setCustomBackground(this, selectedImage.toString());
			}
	}

	public void onSharedPreferenceChanged(SharedPreferences sharedPreferences,
			String key) {
		changed = true;
		updateEnablement();
		// Meldet eine neue Adresse bei Privacy an, bevor die nächste Zeile sie
		// protokolliert: einen Hostnamen erkennt sie sonst nicht.
		for (int i = 0; i < MAX_RECEIVERS; i++) {
			getAVRIP(this, i);
		}
		summaryUpdater.updateSummaryForKey(key);
		checkIPSetting();
		getApp().getAvrTheme().update();
		if (NOTIFICATION_KEY.equals(key)) {
			// Der Nutzer hat die Benachrichtigung gerade eingeschaltet - die
			// Permission genau hier anfragen. Beim Verlassen der Settings postet
			// reconfigure() die Benachrichtigung, das braucht sie bis dahin.
			requestNotificationPermission(this);
		}
	}

	/**
	 * Fragt POST_NOTIFICATIONS an, wenn die Benachrichtigung aktiviert ist und
	 * die Permission noch fehlt. Ohne sie verwirft Android ab targetSdk 33 die
	 * Benachrichtigung kommentarlos.
	 *
	 * @return true, wenn angefragt wurde - die Antwort kommt dann asynchron in
	 *         onRequestPermissionsResult. Ob Android dabei wirklich einen
	 *         Dialog zeigt, steht hier nicht fest, eine Antwort kommt aber so
	 *         oder so.
	 */
	public static boolean requestNotificationPermission(Activity activity) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) {
			return false;
		}
		if (!isShowNotification(activity)) {
			return false;
		}
		if (activity.checkSelfPermission(android.Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
			activity.requestPermissions(
					new String[] { android.Manifest.permission.POST_NOTIFICATIONS },
					REQUEST_POST_NOTIFICATIONS);
			return true;
		}
		return false;
	}

	/**
	 * Fragt ACCESS_LOCAL_NETWORK an. Ab Android 17 (targetSdk 37) haelt Local
	 * Network Protection ohne sie jeden Socket ins lokale Netz auf - also auch
	 * Telnet 23 und das HTTP-Scraping, nicht nur den Suchlauf. Deshalb sitzt der
	 * Aufruf beim Start der App und nicht erst am Scan.
	 *
	 * Die Begruendung kommt nur, wenn Android sie verlangt - also nach einer
	 * vorherigen Ablehnung. Beim ersten Mal ist der System-Dialog selbst die
	 * Frage.
	 *
	 * @return true, wenn gerade ein System-Dialog aufgegangen ist. Die Antwort
	 *         darauf kommt asynchron in onRequestPermissionsResult, und bis
	 *         dahin weist Android jede zweite Anfrage ab - wer hier true
	 *         bekommt, darf weder selbst weiterfragen noch das Ergebnis schon
	 *         auswerten. Fehlende Permission allein genuegt dafuer nicht: nach
	 *         einer endgueltigen Ablehnung zeigt requestPermissions() nichts
	 *         mehr an, und dann ist hier nichts aufgegangen, worauf zu warten
	 *         waere.
	 */
	public static boolean requestLocalNetworkPermission(Activity activity) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) {
			return false;
		}
		// Dieselbe Bedingung wie in isLocalNetworkBlocked(), und aus demselben
		// Grund: solange das Paket targetSdk 36 hat, ist die Permission
		// folgenlos. Danach zu fragen ist nicht nur ueberfluessig - Android
		// merkt sich die Ablehnung, und die zweite kostet die Frage endgueltig.
		// Sie waere also verbraucht, bevor sie etwas bewirken kann. Der Tag, an
		// dem build.gradle auf 37 geht, schaltet sie von allein scharf.
		if (activity.getApplicationInfo().targetSdkVersion < Build.VERSION_CODES.CINNAMON_BUN) {
			return false;
		}
		// Erst hinter der Versionsabfrage lesen: der Compiler setzt die
		// Konstante zwar ein, aber sonst meldet Lint sie als InlinedApi.
		final String permission = android.Manifest.permission.ACCESS_LOCAL_NETWORK;
		if (activity.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED) {
			// Merkmal zuruecknehmen, solange wir sie haben: Android entzieht
			// ungenutzten Apps ihre Berechtigungen von selbst und raeumt dabei
			// auch die Ablehnung weg, auf die sich die Pruefung unten stuetzt.
			// Bliebe das Merkmal stehen, waere danach beides wahr - "schon
			// gefragt" und "keine Begruendung noetig" - und die App fragte nie
			// wieder, obwohl der Dialog laengst wieder aufginge.
			setLocalNetworkPermissionAsked(activity, false);
			localNetworkDenial = null;
			Logger.info("local network permission: granted");
			return false;
		}
		// Endgueltig abgelehnt - ab Android 11 nach der zweiten Ablehnung, und
		// die Zurueck-Taste auf dem System-Dialog zaehlt als eine (auf einem
		// Pixel 8 mit Android 17 nachgestellt, von frischem Zustand aus: erste
		// Ablehnung "will ask again", zweite USER_FIXED). requestPermissions()
		// zeigt dann nichts mehr an und
		// liefert sofort "denied". Wer hier true bekaeme, wartete auf eine
		// Antwort, die schon da ist: der Suchlauf braeche ab, ohne dass der
		// Anwender irgendetwas zu sehen bekommt, und der Hinweis, der genau
		// diesen Fall erklaert, wuerde nie erreicht.
		//
		// shouldShowRequestPermissionRationale() alleine trennt die beiden
		// Faelle nicht: vor der allerersten Frage ist es ebenfalls false.
		// Deshalb das Merkmal daneben - gefragt und trotzdem keine Begruendung
		// erlaubt heisst endgueltig abgelehnt.
		if (isLocalNetworkPermissionAsked(activity)
				&& !activity.shouldShowRequestPermissionRationale(permission)) {
			localNetworkDenial = DENIED_FOR_GOOD;
			Logger.info("local network permission: denied for good -> not asking");
			return false;
		}
		// Kein eigener Begruendungs-Dialog vorweg, obwohl
		// shouldShowRequestPermissionRationale() ihn nahelegt: er kommt aus
		// onCreate und landet damit unter dem Verbindungs-Fortschritt und dem
		// ConfigurationAssistant, die Sekunden spaeter aufgehen - auf einem
		// Pixel 8 nachgestellt, der Anwender sieht ihn nie. Die Begruendung
		// steht stattdessen dort, wo die Folge auftritt: bei der Ablehnung
		// (AVRRemote.onRequestPermissionsResult), beim Scan und im
		// ConfigurationAssistant. Dasselbe Muster wie bei POST_NOTIFICATIONS
		// oben, das auch direkt fragt.
		Logger.info("local network permission: requesting");
		activity.requestPermissions(new String[] { permission },
				REQUEST_ACCESS_LOCAL_NETWORK);
		return true;
	}

	/**
	 * Was aus der Frage geworden ist - aus onRequestPermissionsResult zu
	 * melden, von jeder Activity, die fragen kann.
	 *
	 * Das Merkmal wird hier gesetzt und nicht schon beim Fragen. Die Abfrage
	 * kann naemlich abgebrochen werden, ohne dass Android sich etwas merkt -
	 * etwa wenn der Prozess stirbt, waehrend der Dialog steht -, und dann
	 * kommen leere Ergebnisse zurueck: keine Ablehnung, also auch keine
	 * Begruendung noetig. Die Zurueck-Taste ist dagegen kein solcher Abbruch:
	 * auf Android 17 kommt sie als Ablehnung an und zaehlt auch als eine
	 * (Pixel 8 nachgestellt). Stuende das Merkmal da schon, waere
	 * die Frage fuer immer erledigt, ohne dass sie je beantwortet wurde. Unter
	 * Local Network Protection heisst das: die App kommt nicht mehr ins lokale
	 * Netz, und aus der App heraus fuehrt kein Weg zurueck.
	 */
	public static void localNetworkPermissionResult(Activity activity,
			int[] grantResults) {
		if (grantResults.length == 0) {
			// abgebrochen - beim naechsten Mal wieder fragen
			Logger.info("local network permission request was interrupted");
			return;
		}
		final boolean granted = grantResults[0] == PackageManager.PERMISSION_GRANTED;
		// Nicht "vom Anwender abgelehnt": ist die Ablehnung schon endgueltig,
		// antwortet Android selbst, ohne Dialog und binnen Millisekunden. Ob
		// Android noch einmal fragt, ist das, was ein Leser wissen muss - danach
		// fuehrt nur noch die App-Info zurueck.
		final String result;
		if (granted) {
			localNetworkDenial = null;
			result = "granted";
		} else if (activity.shouldShowRequestPermissionRationale(
				android.Manifest.permission.ACCESS_LOCAL_NETWORK)) {
			localNetworkDenial = DENIED_ASK_AGAIN;
			result = "denied, Android will ask again";
		} else {
			localNetworkDenial = DENIED_FOR_GOOD;
			result = "denied for good - only the app settings can grant it now";
		}
		Logger.info("local network permission result: " + result);
		setLocalNetworkPermissionAsked(activity, !granted);
	}

	/**
	 * Stand von Local Network Protection fuer den Feedback-Bericht. Im
	 * Standard-Logmodus ist der Bericht das Einzige, was ankommt, und ein
	 * blockiertes lokales Netz sieht sonst aus wie ein ausgeschalteter
	 * Receiver: jeder Socket laeuft still in den Timeout.
	 */
	public static String describeLocalNetworkPermission(Context ctx) {
		final int target = ctx.getApplicationInfo().targetSdkVersion;
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN
				|| target < Build.VERSION_CODES.CINNAMON_BUN) {
			return "not enforced (SDK " + Build.VERSION.SDK_INT + ", target "
					+ target + ")";
		}
		if (!isLocalNetworkBlocked(ctx)) {
			return "granted asked:" + isLocalNetworkPermissionAsked(ctx);
		}
		final String denial = localNetworkDenial;
		return "BLOCKED asked:" + isLocalNetworkPermissionAsked(ctx)
				+ " denied:" + (denial == null ? "unknown" : denial);
	}

	/**
	 * Ob eine Ablehnung endgueltig ist, weiss nur
	 * shouldShowRequestPermissionRationale(), und das braucht eine Activity -
	 * der Feedback-Bericht hat keine sicher, der Crash-Bericht nie. Deshalb
	 * gemerkt, wo eine da ist: in requestLocalNetworkPermission() bei jedem
	 * AVRRemote.onCreate ohne gespeicherten Zustand und beim ersten eines
	 * Prozesses - auch einem wiederhergestellten nach einem Prozess-Tod -, in
	 * noteLocalNetworkDenial() bei jedem wiederhergestellten danach im selben
	 * Prozess, etwa nach einer Drehung, und bei jeder Antwort in
	 * localNetworkPermissionResult(). Aendert der Anwender die Permission in
	 * den Einstellungen, waehrend die App laeuft, bleibt der Wert bis zum
	 * naechsten Aufruf alt; BLOCKED/granted daneben wird immer frisch gelesen.
	 * null nach einem Prozessstart, bevor eine Activity gefragt hat - der
	 * Bericht sagt dann "unknown".
	 */
	private static volatile String localNetworkDenial;

	/**
	 * Nur den Stand fuer den Bericht erheben, ohne zu fragen - fuer eine
	 * Activity, die mit gespeichertem Zustand neu entsteht und deshalb nicht
	 * fragen darf (sie wird bei jeder Drehung neu gebaut, und in diesem Prozess
	 * wurde schon gefragt, siehe AVRRemote.onCreate).
	 * shouldShowRequestPermissionRationale() hat keine Nebenwirkung.
	 */
	public static void noteLocalNetworkDenial(Activity activity) {
		if (!isLocalNetworkBlocked(activity)) {
			localNetworkDenial = null;
			return;
		}
		if (!isLocalNetworkPermissionAsked(activity)) {
			// noch nie abgelehnt - dann gibt es auch nichts zu melden
			return;
		}
		// isLocalNetworkBlocked() hat SDK und targetSdk schon geprueft
		localNetworkDenial = activity.shouldShowRequestPermissionRationale(
				android.Manifest.permission.ACCESS_LOCAL_NETWORK)
						? DENIED_ASK_AGAIN : DENIED_FOR_GOOD;
	}
	private static final String DENIED_FOR_GOOD = "for good";
	private static final String DENIED_ASK_AGAIN = "will ask again";

	/**
	 * Bewusst eine Datei in getNoBackupFilesDir() und keine Einstellung: die
	 * Default-Preferences wandern mit der Sicherung, das Manifest erlaubt sie
	 * (allowBackup, ohne Ausschlussregel - siehe TODO.md). Auf einem neuen
	 * Geraet waere dann beides wahr, "schon gefragt" aus der Sicherung und
	 * "keine Begruendung noetig" mangels Ablehnung dort - und die App fragte nie.
	 * Das Merkmal gilt fuer diese Installation auf diesem Geraet, und genau das
	 * ist dieses Verzeichnis.
	 */
	private static boolean isLocalNetworkPermissionAsked(Context ctx) {
		return new File(ctx.getNoBackupFilesDir(), LOCAL_NETWORK_ASKED).exists();
	}

	private static void setLocalNetworkPermissionAsked(Context ctx, boolean asked) {
		final File marker = new File(ctx.getNoBackupFilesDir(),
				LOCAL_NETWORK_ASKED);
		try {
			if (asked) {
				marker.createNewFile();
			} else {
				marker.delete();
			}
		} catch (IOException x) {
			// Schlimmstenfalls wird einmal zu oft gefragt
			Logger.info("marker [" + marker + "] failed: " + x);
		}
	}

	/**
	 * Die App-Info dieser App in den System-Einstellungen. Dort stehen die
	 * Berechtigungen, und nach einer endgueltigen Ablehnung ist das der
	 * einzige Weg zurueck: Android zeigt dann keinen Dialog mehr. Die
	 * Permission fuer das lokale Netz heisst dort "Geraete in der Naehe"
	 * (Pixel 8, Android 17).
	 */
	public static void openAppSettings(Activity activity) {
		try {
			activity.startActivity(new Intent(
					android.provider.Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
					Uri.fromParts("package", activity.getPackageName(), null)));
		} catch (ActivityNotFoundException x) {
			// Ein ROM ohne App-Info-Seite: dann passiert eben nichts, statt dass
			// der Tipp die App beendet. Wie beim Mail-Intent im FeedbackReporter.
			Logger.error("no app settings activity", x);
		}
	}

	/**
	 * Haelt Local Network Protection uns gerade vom lokalen Netz ab ?
	 *
	 * Die Frage ist nicht "fehlt die Permission" - solange targetSdk 36 ist,
	 * fehlt sie folgenlos, und ein Hinweis darauf waere schlicht falsch. LNP
	 * greift erst, wenn beides zutrifft: das Geraet ist Android 17 und das
	 * Paket zielt auch darauf. Deshalb wird targetSdk hier aus dem laufenden
	 * Paket gelesen statt gegen eine Konstante geprueft - der Tag, an dem
	 * build.gradle auf 37 geht, schaltet das hier von allein scharf.
	 *
	 * Nicht erfasst ist der Testfall "am compat enable RESTRICT_LOCAL_NETWORK"
	 * bei targetSdk 36: das ist ein Werkzeug, kein Nutzerzustand.
	 */
	public static boolean isLocalNetworkBlocked(Context ctx) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.CINNAMON_BUN) {
			return false;
		}
		if (ctx.getApplicationInfo().targetSdkVersion < Build.VERSION_CODES.CINNAMON_BUN) {
			return false;
		}
		return ctx.checkSelfPermission(android.Manifest.permission.ACCESS_LOCAL_NETWORK) != PackageManager.PERMISSION_GRANTED;
	}

	@Override
	protected void onResume() {
		super.onResume();
		visible = true;
		getApp().activityResumed(this);
	}

	@Override
	protected void onStop() {
		super.onStop();
		getApp().reconfigure();
		changed = false;
		Logger.info("stop preferences");
	}

	private void checkIPSetting() {
		final ConnectionConfiguration cc = new ConnectionConfiguration(
				getAVRIP(this, 0));
		if (cc.isDefined()) {
			final AsyncTask<String, String, String> asyncTask = new AsyncTask<String, String, String>() {

				@Override
				protected String doInBackground(String... params) {
					String error = null;
					try {
						boolean checked = cc.checkAddress(true);
						if (!checked) {
							error = "[" + cc + "] "
									+ getString(R.string.SeemsNotValid);
						}

					} catch (UnknownHostException e) {
						error = "[" + cc + "] "
								+ getString(R.string.CouldNotResolve) + " ("
								+ e.getMessage() + ")";
					}

					return error;
				}

				@Override
				protected void onPostExecute(String error) {
					Logger.debug("check [" + cc + "] [" + error + "] visible:"
							+ visible);
					if (error != null && visible) {
						final AlertDialog.Builder builder = new AlertDialog.Builder(
								AVRSettings.this);
						builder.setTitle(R.string.AVRIPInvalid);
						builder.setMessage(error);
						builder.setInverseBackgroundForced(true);
						builder.setNeutralButton(R.string.OK,
								new DialogInterface.OnClickListener() {
									public void onClick(DialogInterface dialog,
											int which) {
									}
								}).create().show();
					}
				}

			};
			asyncTask.execute();

		}
	}

	@Override
	protected void onPause() {
		super.onPause();
		visible = false;
		getApp().activityPaused(this);
	}

	private AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	public static void resetSettings(Context ctx) {
		Logger.info("reset all settings ...");
		// nur 1. IP behalten
		final String avrip = getAVRIP(ctx, 0);
		PreferenceManager.getDefaultSharedPreferences(ctx).edit().clear()
				.commit();
		setAVRIP(ctx, avrip, 0);
		Logger.info("reset all settings ok.");
	}

	public static String getAVRIP(Context ctx, int receiverNr) {
		final String host = PreferenceManager.getDefaultSharedPreferences(ctx)
				.getString(AVRIP + receiverSuffix(receiverNr), "").trim();
		// Hier und nicht beim Setzen: jeder, der die Adresse benutzt und damit
		// protokollieren kann, holt sie an dieser Stelle.
		final String before = Privacy.get().receiver(receiverNr, host);
		if (before != null) {
			Logger.info(before + " is " + host);
		}
		return host;
	}

	public static String getMacro(Context ctx, int nr) {
		return PreferenceManager.getDefaultSharedPreferences(ctx)
				.getString(AVRMACRO + nr, "").trim();
	}

	public static void setMacro(Context ctx, int nr, String macro) {
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putString(AVRMACRO + nr, macro).commit();
	}

	private static String receiverSuffix(int receiverNr) {
		if (receiverNr == 0) {
			return "";
		}
		return "_" + (receiverNr + 1);
	}

	public static String getAVRModel(Context ctx, int receiverNr) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getString(
				"AVRModel" + receiverSuffix(receiverNr), "");
	}

	public static String getAVRModelArea(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getString(
				MODEL_AREA, "");
	}

	/**
	 * Die Region, die der Receiver zuletzt von sich gemeldet hat, oder null.
	 * Sie zählt nur für die Adresse, von der sie kam: hinter einer geänderten
	 * steht womöglich ein anderes Gerät.
	 */
	public static ModelArea getReportedArea(Context ctx, int receiverNr) {
		final SharedPreferences prefs = PreferenceManager
				.getDefaultSharedPreferences(ctx);
		final String suffix = receiverSuffix(receiverNr);
		final String name = prefs.getString(REPORTED_AREA + suffix, "");
		if (name.length() == 0
				|| !getAVRIP(ctx, receiverNr).equals(
						prefs.getString(REPORTED_AREA_IP + suffix, ""))) {
			return null;
		}
		return ModelArea.valueOf(name);
	}

	public static void setReportedArea(Context ctx, ModelArea area,
			int receiverNr, String ip) {
		final String suffix = receiverSuffix(receiverNr);
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putString(REPORTED_AREA + suffix, area.name())
				.putString(REPORTED_AREA_IP + suffix, ip).commit();
	}

	public static String getIPodInput(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getString(
				"AVRIpodInput", "");
	}

	public static VolumeDisplay getVolumeDisplay(Context ctx) {
		return VolumeDisplay.fromString(PreferenceManager
				.getDefaultSharedPreferences(ctx).getString("AVRVolumeDisplay",
						""));
	}

	public static int getDisconnectTimeout(Context ctx) {
		String value = PreferenceManager.getDefaultSharedPreferences(ctx)
				.getString("AVRDisconnectTimeout", "10");
		try {
			return Integer.parseInt(value);
		} catch (Exception x) {
			Logger.error("parse DisconnectTimeout [" + value + "] failed", x);
			return 10;
		}
	}

	public static ColorType getTextColor(Context ctx) {
		return ColorType
				.fromString(PreferenceManager.getDefaultSharedPreferences(ctx)
						.getString("AVRTextColor", ""));
	}

	/** Wurde das Aussehen schon gewaehlt, siehe KeyStyleActivity */
	public static boolean isLookChosen(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(
				LOOK_CHOSEN, false);
	}

	public static void setLook(Context ctx, KeyStyle style,
			BackgroundTheme background) {
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putString(KEY_STYLE, style.name())
				.putString(BACKGROUND_THEME, background.name())
				.putBoolean(LOOK_CHOSEN, true).apply();
	}

	public static KeyStyle getKeyStyle(Context ctx) {
		return KeyStyle.fromString(PreferenceManager
				.getDefaultSharedPreferences(ctx).getString(KEY_STYLE, ""));
	}

	public static BackgroundTheme getBackgroundTheme(Context ctx) {
		return BackgroundTheme.fromString(PreferenceManager
				.getDefaultSharedPreferences(ctx).getString(
						BACKGROUND_THEME, ""));
	}

	public static boolean isDevelopMode(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(
				"AVRDevelop", false);
	}

	/**
	 * Ohne WLAN ueberhaupt einen Verbindungsversuch wagen ? Ab Werk nicht: der
	 * Socket geht dann ueber die Default-Route, und das ist neben aktivem
	 * Mobilfunk das Mobilfunknetz - auf eine lokale Adresse zahlt jede
	 * Reconnect-Runde dort den vollen Timeout, ohne je ankommen zu koennen.
	 * Gelesen wird der Wert in {@link de.pskiwi.avrremote.scan.LocalNetwork}.
	 */
	public static boolean isUseMobileNetwork(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(
				"AVRUseMobileNetwork", false);
	}

	public static boolean isUseReceiverSettings(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(
				"AVRUseReceiverSettings", true);
	}

	public static boolean isShowChangeLog(Context ctx) {
		final int versionCode;
		try {
			versionCode = ctx.getPackageManager().getPackageInfo(
					ctx.getPackageName(), 0).versionCode;
		} catch (NameNotFoundException e) {
			Logger.error("failed to get info", e);
			return false;
		}
		int lastCode = PreferenceManager.getDefaultSharedPreferences(ctx)
				.getInt(LAST_VERSION, 0);
		if (lastCode == versionCode) {
			return false;
		}
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putInt(PREVIOUS_VERSION, lastCode)
				.putInt(LAST_VERSION, versionCode).commit();
		return true;
	}

	/**
	 * Lief hier schon eine aeltere Version ? Gemerkt wird sie erst mit dem
	 * Changelog, also mit eingerichtetem Receiver. Eine Neuinstallation hat bei
	 * der Frage nach dem Tastenstil noch nichts gespeichert.
	 */
	static boolean isUpdated(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getInt(
				LAST_VERSION, 0) > 0;
	}

	/** versionCode vor dem letzten Update, 0 nach einer Neuinstallation. */
	public static int getPreviousVersion(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getInt(
				PREVIOUS_VERSION, 0);
	}

	public static boolean isShowNotification(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getBoolean(
				NOTIFICATION_KEY, false);
	}

	public static int getAVRIndex(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getInt(
				AVR_INDEX, 0);
	}

	public static void setAVRIndex(Context ctx, int index) {
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putInt(AVR_INDEX, index).commit();
	}

	private static void setCustomBackground(Context ctx, String uri) {
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putString(AVR_BACKGROUND, uri).commit();
	}

	public static String getCustomBackground(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getString(
				AVR_BACKGROUND, "");
	}

	public static boolean isShowHelp(Context ctx, HelpType help) {
		final String settingsKey = "AVRHelpShown";
		String settings = PreferenceManager.getDefaultSharedPreferences(ctx)
				.getString(settingsKey, "");

		if (settings.contains("" + help)) {
			return false;
		}
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putString(settingsKey, settings + " " + help).commit();
		return true;

	}

	public static String getAVRZoneCount(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getString(
				"AVRZoneCount", "");
	}

	public static void setAVRIP(Context ctx, String ip, int receiverNr) {
		PreferenceManager.getDefaultSharedPreferences(ctx).edit()
				.putString(AVRIP + receiverSuffix(receiverNr), ip.trim())
				.commit();
	}

	public static void setAVRModel(Context ctx, String model, int receiverNr) {
		PreferenceManager
				.getDefaultSharedPreferences(ctx)
				.edit()
				.putString("AVRModel" + receiverSuffix(receiverNr),
						model.trim()).commit();
	}

	public static void setLevelPreset(Context ctx,
			Map<String, Integer> presets, int receiverNr, int presetNr) {
		StringBuilder b = new StringBuilder();
		for (Map.Entry<String, Integer> e : presets.entrySet()) {
			if (b.length() > 0) {
				b.append(",");
			}
			b.append(e.getKey() + ":" + e.getValue());
		}
		PreferenceManager
				.getDefaultSharedPreferences(ctx)
				.edit()
				.putString(
						LEVEL_PRESET + presetNr + receiverSuffix(receiverNr),
						b.toString()).commit();
	}

	public static Map<String, Integer> getLevelPresets(Context ctx,
			int receiverNr, int presetNr) {
		final String v = PreferenceManager
				.getDefaultSharedPreferences(ctx)
				.getString(
						LEVEL_PRESET + presetNr + receiverSuffix(receiverNr),
						"").trim();
		final HashMap<String, Integer> ret = new HashMap<String, Integer>();
		for (String s : v.split(",")) {
			String[] entry = s.split(":");
			if (entry.length == 2) {
				ret.put(entry[0], Integer.parseInt(entry[1]));
			}
		}
		return ret;
	}

	public static String getPDAWeb(Context ctx) {
		return PreferenceManager.getDefaultSharedPreferences(ctx).getString(
				"pdaweb", "");
	}

	public static String getAll(Context ctx) {
		try {
			final StringBuilder ret = new StringBuilder();
			ret.append("All settings:\n");
			ret.append("-------------\n");
			final Map<String, ?> all = PreferenceManager
					.getDefaultSharedPreferences(ctx).getAll();
			for (Map.Entry<String, ?> e : all.entrySet()) {
				ret.append("[" + e.getKey() + "]=["
						+ e.getValue().getClass().getSimpleName() + ":"
						+ Privacy.get().setting(e.getKey(), e.getValue())
						+ "]\n");
			}
			ret.append("-------------\n");
			return ret.toString();
		} catch (Throwable x) {
			return "Settings failed:" + x;
		}
	}

	public static LogMode getDebugMode(Context ctx) {
		return LogMode
				.fromString(PreferenceManager.getDefaultSharedPreferences(ctx)
						.getString("debugMode", DEFAULT_DEBUG_MODE));

	}

	/** Seit dem letzten reconfigure() etwas geaendert? */
	private boolean changed;
	private PreferenceSummaryUpdater summaryUpdater;
	static final String DEFAULT_DEBUG_MODE = "adb";
	private static final String[] PAGES = { "pageReceivers", "pageBackground",
			"pageAdvanced" };
	private static final String MODEL_AREA = "AVRModelArea";
	private static final String REPORTED_AREA = "AVRReportedArea";
	private static final String REPORTED_AREA_IP = "AVRReportedAreaIP";
	private boolean visible;
	private static final String AVR_INDEX = "AVRIndex";
	private static final String AVR_BACKGROUND = "AVRBackground";
	private static final String LEVEL_PRESET = "LevelPreset";
	private final static String AVRIP = "avrip";
	private final static String KEY_STYLE = "AVRKeyStyle";
	private final static String AVRMACRO = "avrmacro_";
	private final static String BACKGROUND_THEME = "AVRBackgroundTheme";
	private final static String LOOK_CHOSEN = "AVRLookChosen";
	private final static String LAST_VERSION = "AVRLastVersionCode";
	private final static String PREVIOUS_VERSION = "AVRPreviousVersionCode";
	private final static String NOTIFICATION_KEY = "AVRNotification";
	private final static String LOCAL_NETWORK_ASKED = "local-network-asked";
	protected static final int SELECT_IMAGE = 6789;
	public static final int REQUEST_POST_NOTIFICATIONS = 1;
	public static final int REQUEST_ACCESS_LOCAL_NETWORK = 2;
	
	public static final int MAX_RECEIVERS = 3;

}
