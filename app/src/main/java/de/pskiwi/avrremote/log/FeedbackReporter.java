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

import java.io.BufferedReader;
import java.io.File;
import java.io.FileInputStream;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.util.Date;
import java.util.Locale;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.ActivityNotFoundException;
import android.content.ClipData;
import android.content.Context;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager.NameNotFoundException;
import android.net.Uri;
import android.os.Build;
import android.util.DisplayMetrics;
import android.widget.Toast;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.ScreenInfo;
import de.pskiwi.avrremote.core.ConnectionConfiguration;
import de.pskiwi.avrremote.core.MacroManager;
import de.pskiwi.avrremote.core.RenameService;
import de.pskiwi.avrremote.core.ResilentConnector;
import de.pskiwi.avrremote.http.DeviceDescription;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.scan.LocalNetwork;

public final class FeedbackReporter {

	public FeedbackReporter(Context ctx, Thread thread, Throwable xpt) {
		this.ctx = ctx;
		this.thread = thread;
		this.xpt = xpt;
	}

	public void saveCrash() {
		try {
			try (FileOutputStream trace = ctx.openFileOutput(STACK_TRACE,
					Context.MODE_PRIVATE)) {
				Logger.info("save crash data...");
				trace.write((createInfoString(ctx, CRASH_HEADER) + Privacy
						.get().addresses(createCrashInfo())).getBytes());
			}
			Logger.info("save crash data ok.");
		} catch (IOException x) {
			Logger.error("save crash failed", x);
		}
	}

	/**
	 * @param includeLog Log mitschicken: im Logmodus "file" die Datei als
	 *            Anhang, sonst die letzten Zeilen aus dem Ringpuffer im Text.
	 *            Beides zusammen nicht - die Datei enthaelt den Puffer ohnehin.
	 */
	public static void sendFeedback(Context ctx, AVRApplication avr,
			boolean includeLog) {
		final String xmlInfo = Privacy.get().addresses(
				avr.getModelConfigurator().getXMLInfo());
		final boolean attachFile = includeLog && Logger.getSDLogger() != null;
		String message = createQuestions(ctx)
				+ createInfoString(ctx, ctx.getString(R.string.FeedbackText))
				+ "\n" + xmlInfo;
		if (includeLog && !attachFile) {
			message += "\n-----------------------\nLast log entries:\n"
					+ Logger.getLastLogEntries();
		}
		sendMail(ctx, FEEDBACK_SUBJECT, message, attachFile);
	}

	/** Ganz oben, mit Platz für die Antworten: viele Berichte kamen ohne ein Wort. */
	private static String createQuestions(Context ctx) {
		final StringBuilder ret = new StringBuilder();
		for (int id : new int[] { R.string.ReportWhatHappened,
				R.string.ReportExpected, R.string.ReportEveryTime }) {
			ret.append(ctx.getString(id)).append("\n\n\n");
		}
		return ret.toString();
	}

	/** @return false ohne Mail-App */
	private static boolean sendMail(Context ctx, String subject, String message,
			boolean attachLogs) {
		final Intent emailIntent = new Intent(
				android.content.Intent.ACTION_SEND);
		// Nur Mail-Apps: der Hinweis davor spricht von einer E-Mail, und ohne
		// den Selector bietet Android jede App an, die Text annimmt. SENDTO
		// allein täte es auch, nähme aber keinen Anhang mit.
		// Kein setType(): Android sucht mit dem Selector, aber mit dem Typ des
		// äußeren Intents, und die mailto-Filter der Mail-Apps kennen keinen.
		// In 1.9.0 fand sich deshalb nie eine.
		emailIntent.setSelector(new Intent(Intent.ACTION_SENDTO, Uri
				.parse("mailto:")));
		emailIntent.putExtra(android.content.Intent.EXTRA_EMAIL,
				new String[] { EMAIL });
		emailIntent.putExtra(android.content.Intent.EXTRA_SUBJECT, subject);
		emailIntent.putExtra(android.content.Intent.EXTRA_TEXT, message);
		if (attachLogs) {
			final SDLogger sdLogger = Logger.getSDLogger();
			if (sdLogger != null) {
				Logger.info("attach files...");
				final Uri uri = sdLogger.getLogURI();
				if (uri != null) {
					emailIntent.putExtra(Intent.EXTRA_STREAM, uri);
					emailIntent.setClipData(ClipData.newRawUri("", uri));
					emailIntent
							.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION);
				}
			}

		}
		try {
			ctx.startActivity(emailIntent);
			return true;
		} catch (ActivityNotFoundException x) {
			Logger.error("No EMAIL-APP found", x);
			Toast.makeText(ctx, R.string.NoMailApp, Toast.LENGTH_LONG).show();
			return false;
		}
	}

	public static String getVersionInfo(Context ctx) {
		try {
			PackageInfo packageInfo = ctx.getPackageManager().getPackageInfo(
					ctx.getPackageName(), 0);
			return "Version : " + packageInfo.versionName + " ("
					+ packageInfo.versionCode + ")";

		} catch (NameNotFoundException e) {
			e.printStackTrace();
			return "Version info not found";
		}
	}

	private static String createInfoString(Context ctx, String header) {
		final String pmInfo = getVersionInfo(ctx);
		final StringWriter result = new StringWriter();
		final PrintWriter out = new PrintWriter(result);
		out.println("\n\n\n");
		out.println(header);
		out.println("-----------------------");
		out.println("Date    : " + new Date());
		out.println("-----------------------");
		out.println("Revision: " + pmInfo);
		out.println("Previous: " + AVRSettings.getPreviousVersion(ctx));
		final AVRApplication app = (AVRApplication) ctx
				.getApplicationContext();
		// Beim Absturz während AVRApplication.onCreate fehlt beides noch
		out.println("Screen  : " + (app.getActiveHandler() == null ? "none"
				: app.getActiveHandler().getScreen()));
		out.println("Unknown : " + (app.getAvrState() == null ? "none" : app
				.getAvrState().describeUnknownMessages()));

		final Runtime rt = Runtime.getRuntime();
		out.println("Memory  : max:" + mem(rt.maxMemory()) + "/free:"
				+ mem(rt.freeMemory()) + "/total:" + mem(rt.totalMemory()));

		out.println("Region  : " + AVRSettings.getAVRModelArea(ctx));
		try {
			// ohne Auswahl ist die Zeile darüber leer, wirksam ist diese
			out.println("Region *: "
					+ ((AVRApplication) ctx.getApplicationContext())
							.getModelConfigurator().getArea());
		} catch (Exception x) {
			out.println("Region *: not available [" + x.getMessage() + "]");
		}
		out.println("Zones   : " + AVRSettings.getAVRZoneCount(ctx));

		for (int i = 0; i < AVRSettings.MAX_RECEIVERS; i++) {
			final String host = AVRSettings.getAVRIP(ctx, i);
			out.println("IP-"
					+ i
					+ "    : ["
					+ host
					+ "]"
					+ (host.isEmpty() ? "" : " same subnet:"
							+ LocalNetwork
									.describeSubnet(new ConnectionConfiguration(
											host).getIP())));
			out.println("Model-" + i + " : " + AVRSettings.getAVRModel(ctx, i));
		}

		try {
			final LocalNetwork localNetwork = ((AVRApplication) ctx
					.getApplicationContext()).getLocalNetwork();
			out.println("IPv4    : " + LocalNetwork.getLocalAddresses());
			out.println("WiFi    : "
					+ (localNetwork.isConnected() ? "connected"
							: "not connected") + " ("
					+ localNetwork.getErrorCause() + ") " + localNetwork);
		} catch (Exception x) {
			out.println("Wifi Info not available [" + x.getMessage() + "]");
		}

		try {
			final ModelConfigurator configurator = app.getModelConfigurator();
			final DeviceDescription description = configurator
					.getDeviceDescription();
			// Sagt, welches Geraet wirklich antwortet - nicht nur, was in der
			// Liste ausgewaehlt wurde. Laufen die beiden auseinander, war das
			// bisher aus einem Bericht nicht zu sehen.
			out.println("UPnP    : "
					+ (description == null ? "not available ("
							+ configurator.getDeviceProblem() + ")"
							: description));
		} catch (Exception x) {
			out.println("UPnP    : not available [" + x.getMessage() + "]");
		}

		try {
			out.println("LocalNet: "
					+ AVRSettings.describeLocalNetworkPermission(ctx));
		} catch (Exception x) {
			out.println("LocalNet: not available [" + x.getMessage() + "]");
		}
		// Aus dem Stand, nicht aus dem Log: die eine Zeile dazu ist im
		// Ringpuffer nach ein paar Minuten Verbindung verdraengt
		out.println("Binding : " + LocalNetwork.describeBinding());
		// Der Befund aus dem letzten gescheiterten Verbindungsversuch - er
		// entscheidet, welchen Text der ConfigurationAssistant zeigt. Der
		// Connector kann fehlen: der Crash-Handler steht in
		// AVRApplication.onCreate vor ihm.
		final ResilentConnector connector = ((AVRApplication) ctx
				.getApplicationContext()).getConnector();
		out.println("CtrlPort: " + (connector == null ? "no connector"
				: connector.isControlPortBusy() ? "busy" : "not busy"));
		out.println("Connection history:");
		out.print(connector == null ? "no connector\n" : connector
				.getHistory());

		out.println("Log     : " + AVRSettings.getDebugMode(ctx));
		out.println("Theme   : " + AVRSettings.getBackgroundTheme(ctx));
		out.println("Rec.Set.: " + AVRSettings.isUseReceiverSettings(ctx));
		out.println("Volume  : " + AVRSettings.getVolumeDisplay(ctx));
		out.println("Napster : " + AVRSettings.isNapsterEnabled(ctx));
		out.println("Notification   : " + AVRSettings.isShowNotification(ctx));

		out.println("-----------------------");
		out.println("Model   : " + android.os.Build.MODEL);
		out.println("SDK     : " + Build.VERSION.SDK_INT);
		out.println("Version : " + android.os.Build.VERSION.RELEASE);

		final ScreenInfo screenInfo = new ScreenInfo(ctx);
		final DisplayMetrics metrics = screenInfo.getMetrics();

		out.println("Density : " + metrics.density + " font:"
				+ metrics.scaledDensity);
		out.println("ScreenInfo   : " + screenInfo);

		out.println("Locale  : " + Locale.getDefault());

		out.println("-----------------------");
		out.println(AVRSettings.getAll(ctx));
		out.println("-----------------------");
		dumpMacros(out, ctx);

		RenameService.dump(ctx, out);

		out.close();

		return Privacy.get().addresses(result.toString());
	}

	private static String mem(long m) {
		final long kb = m / 1024;
		final long mb = kb / 1024;
		return mb > 0 ? mb + "MB" : kb + "kB";
	}

	private static void dumpMacros(PrintWriter out, Context ctx) {
		out.println("Macros:");
		out.println("-------");
		try {
			try (BufferedReader r = new BufferedReader(new InputStreamReader(
					ctx.openFileInput(MacroManager.MACRO_FILE)))) {
				String l;
				int nr = 1;
				while ((l = r.readLine()) != null) {
					out.println(nr++ + ":[" + Privacy.get().macroLine(l) + "]");
				}
			}
		} catch (Exception e) {
			out.println("Macro file:" + e);
		}
		out.println("-------");
	}

	public String createCrashInfo() {
		final StringWriter result = new StringWriter();
		try (PrintWriter out = new PrintWriter(result)) {
			out.println("Thread id : " + thread.getId() + "/ name : "
					+ thread.getName());
			xpt.printStackTrace(out);
			Throwable cause = xpt.getCause();
			while (cause != null) {
				cause.printStackTrace(out);
				cause = cause.getCause();
			}

			out.println("-----------------------");
			out.println("Last log entries:");
			out.println(Logger.getLastLogEntries());
			out.println("-----------------------");
		}

		return result.toString();
	}

	/**
	 * Liegt ein Absturzbericht vor, fragen, ob er gesendet werden soll. Die
	 * Datei geht erst mit der Antwort weg: dreht der Anwender das Gerät, ist der
	 * Dialog verschwunden, und die neue Activity fragt noch einmal.
	 */
	public static void checkForCrash(final Activity activity) {
		new File(activity.getFilesDir(), OLD_STACK_TRACE).delete();
		final File file = new File(activity.getFilesDir(), STACK_TRACE);
		if (!file.exists()) {
			return;
		}
		Logger.info("found crash file");
		new AlertDialog.Builder(activity)
				.setTitle(R.string.CrashTitle)
				.setMessage(R.string.CrashNotice)
				.setCancelable(false)
				.setPositiveButton(R.string.OpenEmail,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int which) {
								sendCrash(activity, file);
							}
						})
				.setNegativeButton(R.string.DontSend,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int which) {
								delete(file);
							}
						}).show();
	}

	private static void sendCrash(Context ctx, File file) {
		final StringBuilder trace = new StringBuilder();
		try (BufferedReader reader = new BufferedReader(new InputStreamReader(
				new FileInputStream(file)))) {
			String line;
			while ((line = reader.readLine()) != null) {
				trace.append(line).append("\n");
			}
		} catch (IOException x) {
			Logger.error("read crash file failed", x);
		}
		// Ohne Mail-App bleibt der Bericht liegen, der nächste Start fragt wieder
		if (trace.length() == 0
				|| sendMail(ctx, CRASH_SUBJECT, trace.toString(), false)) {
			delete(file);
		}
	}

	private static void delete(File file) {
		if (!file.delete()) {
			Logger.error("could not delete crash file", null);
		}
	}

	private final Context ctx;

	private final Throwable xpt;
	private final Thread thread;

	private static final String STACK_TRACE = "crash.txt";

	// Vor Privacy geschrieben, mit Titeln und Adressen: nur noch löschen
	private static final String OLD_STACK_TRACE = "stack.trace";

	private static final String EMAIL = "andreas.pillath@gmail.com";
	private static final String FEEDBACK_SUBJECT = "AVR-Remote Feedback";
	private static final String CRASH_SUBJECT = "AVRRemote Crash Report";
	private static final String CRASH_HEADER = "** AVRRemote crash report - please send **";

}
