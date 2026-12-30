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

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.DialogInterface;
import android.content.DialogInterface.OnDismissListener;
import android.os.Bundle;

/**
 * Dialoge, die eine Neuerzeugung der Activity ueberstehen - beim Drehen, beim
 * Auf- und Zuklappen eines Foldables und beim Ziehen am Split-Screen. Ein mit
 * AlertDialog.Builder.show() geoeffneter Dialog verschwindet dabei samt
 * eingegebenem Text.
 *
 * Dahinter stecken die Managed Dialogs der Plattform: showDialog(int, Bundle)
 * merkt sich Id und Argumente, Activity.onCreateDialog() baut den Dialog nach
 * der Neuerzeugung wieder auf, und das Framework spielt den View-Zustand
 * zurueck. Letzteres nur fuer Views mit einer Id - ein im Code erzeugtes
 * Eingabefeld braucht also setId(). Deprecated wie die uebrigen UI-Basen hier,
 * der Ersatz (DialogFragment) kaeme mit AndroidX.
 */
public final class RestorableDialog {

	/** Name fuer ein aufgenommenes Makro ({@link MacroGUI}). */
	static final int MACRO_NAME = 1;
	/** Modellliste der Einrichtung ({@link ConfigurationAssistant}). */
	static final int MODEL_LIST = 2;
	/** Eingang oder Modus waehlen (SelectButtonExtender). */
	public static final int SELECT = 3;
	/** Eintrag umbenennen ({@link RenameActivity}). */
	static final int RENAME = 4;
	/** NET-Suche ueber HTTP ({@link ScreenMenu}). */
	static final int SEARCH = 5;
	/** Suche ueber das Steuerprotokoll ({@link ScreenMenu}). */
	static final int CLASSIC_SEARCH = 6;
	/** Direkter Befehl im Entwicklermodus (ExtrasMenu). */
	public static final int COMMAND = 7;
	/** Quick Select abrufen oder belegen (QuickMenu). */
	public static final int QUICK = 8;
	/** Wert einer Option waehlen (ExtrasMenu). */
	public static final int OPTION = 9;
	/** Einen der eingerichteten Receiver waehlen ({@link StatusAreaManager}). */
	static final int RECEIVER = 10;
	/** Soll F1 bis F3 aufgenommen werden ? ({@link MacroGUI}) */
	static final int MACRO_RECORD = 11;
	/** Hinweis vor dem Feedback (OptionsMenu). */
	public static final int FEEDBACK = 12;
	/** Alle Einstellungen zuruecksetzen ? (OptionsMenu) */
	public static final int RESET_SETTINGS = 13;
	/** Buchstabe, zu dem die Liste springt ({@link ScreenMenu}). */
	static final int JUMP_TO = 14;
	// Die Menues der Anzeige, siehe IScreenMenu. Jedes hat eine eigene Id: aus
	// einem Dialog heraus laesst sich nur ein anderer oeffnen, siehe show().
	public static final int DISPLAY_MENU = 15;
	public static final int DISPLAY_EXTRA_MENU = 16;
	public static final int DAB_MODE = 17;
	public static final int PRESETS = 18;
	/** Zone and keys of a home screen widget (WidgetSettingsActivity). */
	public static final int WIDGET_ZONE = 19;
	public static final int WIDGET_KEY = 20;
	public static final int WIDGET_MUSIC = 21;
	public static final int WIDGET_MUSIC_APP = 22;
	public static final int WIDGET_MUSIC_APP_MORE = 23;

	/**
	 * Oeffnet den Dialog, den onCreateDialog(id, args) der Activity baut.
	 *
	 * Steht er schon - zweimal schnell getippt -, bleibt er einfach stehen.
	 * Kein removeDialog() davor: dessen Dismiss-Meldung kommt erst nach dem
	 * showDialog() an, und der Listener aus create() verwuerfe damit den neuen
	 * Dialog statt des alten.
	 */
	public static void show(Activity activity, int id, Bundle args) {
		activity.showDialog(id, args);
	}

	/**
	 * Fuer onCreateDialog(), ein Dialog mit Eingabefeld und Knoepfen. Ein Tipp
	 * daneben schliesst ihn nicht, das Getippte waere verloren.
	 */
	public static Dialog create(Activity activity, int id,
			AlertDialog.Builder builder) {
		final Dialog dialog = createQuestion(activity, id, builder);
		dialog.setCanceledOnTouchOutside(false);
		return dialog;
	}

	/** Fuer onCreateDialog(), ein Dialog mit Knoepfen ohne Eingabefeld. */
	public static Dialog createQuestion(Activity activity, int id,
			AlertDialog.Builder builder) {
		discardOnDismiss(activity, id, builder);
		return builder.create();
	}

	/** Fuer onCreateDialog(), eine Auswahlliste mit X im Titel. */
	public static Dialog createList(Activity activity, int id,
			AlertDialog.Builder builder, CharSequence title) {
		discardOnDismiss(activity, id, builder);
		return DialogTitle.create(builder, title);
	}

	/**
	 * Ein geschlossener Dialog wird verworfen: die Plattform hielte ihn sonst
	 * vor und zeigte beim naechsten Mal den alten Inhalt.
	 */
	static void discardOnDismiss(final Activity activity, final int id,
			AlertDialog.Builder builder) {
		builder.setOnDismissListener(new OnDismissListener() {
			public void onDismiss(DialogInterface dialog) {
				activity.removeDialog(id);
			}
		});
	}

	private RestorableDialog() {
	}

}
