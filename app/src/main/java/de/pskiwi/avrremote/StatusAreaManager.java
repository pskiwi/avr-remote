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

import android.app.Dialog;
import android.content.res.TypedArray;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.style.ForegroundColorSpan;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.Button;
import de.pskiwi.avrremote.EnableManager.IStatusListener;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.core.ConnectionConfiguration;
import de.pskiwi.avrremote.http.AVRHTTPClient;
import de.pskiwi.avrremote.http.DeviceDescription;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.http.AVRXMLInfo;
import de.pskiwi.avrremote.log.Logger;

public final class StatusAreaManager implements IStatusListener {

	public StatusAreaManager(Button infoView, final AVRRemote activity) {
		this.infoView = infoView;
		this.activity = activity;
		infoView.setOnClickListener(new OnClickListener() {

			public void onClick(View v) {
				RestorableDialog.show(activity, RestorableDialog.RECEIVER,
						new Bundle());
			}
		});
	}

	/** Fuer AVRRemote.onCreateDialog(). */
	Dialog createReceiverDialog() {
		MenuBuilder menuBuilder = new MenuBuilder(activity,
				activity.getString(R.string.SelectReceiver));
		for (int i = 0; i < AVRSettings.MAX_RECEIVERS; i++) {
			final String ip = AVRSettings.getAVRIP(activity, i);
			final String model = AVRSettings.getAVRModel(activity, i);
			final int currentIndex = i;
			if (ip.length() > 0) {
				menuBuilder.add(
						"[" + (i + 1) + "] " + model + " " + ip,
						new Runnable() {
							public void run() {
								// neu laden der Eingänge ermöglichen
								nextXMLUpdate = 0;
								xmlRetried = false;
								final AVRApplication app = activity
										.getApp();
								app.getModelConfigurator()
										.selectReceiver(currentIndex);
								app.reconfigure();
							}
						});
			}
		}
		return menuBuilder.create(RestorableDialog.RECEIVER);
	}

	public void statusChanged(ReceiverStatus currentStatus) {
		if (currentStatus.is(StatusFlag.Connected)) {
			handleConnected(currentStatus);
		} else {
			handleDisconnected(currentStatus);
		}

		final String text = activity.getApp().getModelConfigurator().getModel()
				.getName()
				+ " - "
				+ infoView.getText()
				+ (currentStatus.is(StatusFlag.Logging) ? " - "
						+ activity.getString(R.string.LoggingActive) : "");
		// ohne den Punkt, TalkBack liest ihn sonst vor
		infoView.setContentDescription(text);
		if (AVRSettings.getKeyStyle(activity) == KeyStyle.Classic) {
			// wie in 1.9.0, der Verlauf ist kraeftig genug
			infoView.setText(text);
			return;
		}
		final SpannableString withDot = new SpannableString("\u25CF  " + text);
		withDot.setSpan(
				new ForegroundColorSpan(activity.getColor(dotColor)), 0, 1,
				Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
		infoView.setText(withDot);
	}

	private Drawable themed(int attr) {
		final TypedArray a = activity.obtainStyledAttributes(new int[] { attr });
		final Drawable ret = a.getDrawable(0);
		a.recycle();
		return ret;
	}

	private void handleDisconnected(ReceiverStatus currentStatus) {
		Logger.info("handleDisconnected " + currentStatus);
		infoView.setBackground(themed(R.attr.statusProblemBackground));
		dotColor = R.color.statusProblemDot;
		if (currentStatus.is(StatusFlag.Reachable)) {
			infoView.setText(R.string.DisconnectedReachable);
			// Auch ohne Verbindung holen: erreichbar heisst, Port 80
			// antwortet, und genau aus diesem Zustand - Receiver da, Telnet
			// belegt oder stumm - kommen die Berichte, in denen die Angabe am
			// meisten wert ist. Die Stundenbremse in loadXMLStatus() gilt auch
			// hier.
			loadXMLStatus();
		} else {
			infoView.setText(R.string.DisconnectedUnreachable);
		}
	}

	private void handleConnected(ReceiverStatus currentStatus) {
		loadXMLStatus();

		if (currentStatus.is(StatusFlag.Power)) {
			infoView.setText(R.string.ConnectedPowerOn);
			infoView.setBackground(themed(R.attr.statusOnBackground));
			dotColor = R.color.statusOnDot;
		} else {
			infoView.setText(R.string.ConnectedPowerOff);
			infoView.setBackground(themed(R.attr.statusOffBackground));
			dotColor = R.color.statusOffDot;
		}
	}

	private void loadXMLStatus() {
		if (System.currentTimeMillis() < nextXMLUpdate) {
			return;
		}
		// vermeidet Mehrfachanfragen
		nextXMLUpdate = System.currentTimeMillis() + XML_UPDATE_DELAY;
		new Thread("LoadXMLStatus") {
			@Override
			public void run() {
				final ModelConfigurator configurator = activity.getApp()
						.getModelConfigurator();
				try {
					final int receiverNr = configurator.getCurrentReceiver();
					final String ip = AVRSettings.getAVRIP(activity,
							receiverNr);
					final AVRXMLInfo state = new AVRHTTPClient(configurator)
							.readState(configurator);
					if (state.isDefined()) {
						configurator.setXMLInfol(state, receiverNr, ip);
					} else {
						configurator.setXMLProblem("answer without usable data");
					}
					xmlRetried = false;
				} catch (Exception e) {
					// Ein gescheiterter Versuch darf die Stunde nicht
					// verbrauchen: beim Start meldet die App "erreichbar, nicht
					// verbunden", bevor die Verbindung steht, und wenn dieser
					// erste Versuch die Bremse anzieht, fehlen Zonen- und
					// Eingangsnamen danach eine volle Stunde.
					//
					// Aber nur ein einziges Mal. Ein Receiver, der auf Ping und
					// Port 80 antwortet und dessen Web-Oberflaeche trotzdem
					// nichts hergibt - im Standby bei etlichen Modellen so -,
					// steht stabil auf "erreichbar, nicht verbunden", und jede
					// Statusaenderung kommt hier heraus. Ohne die Grenze waere
					// das dauerhaft ein Versuch pro Minute statt einer pro
					// Stunde.
					if (xmlRetried) {
						Logger.info("XML retry failed, waiting the full hour");
					} else {
						xmlRetried = true;
						nextXMLUpdate = System.currentTimeMillis()
								+ XML_RETRY_DELAY;
					}
					Logger.error("Read state failed", e);
					configurator.setXMLProblem(e.toString());
				}
				// Eigener try, und erst danach. Eigener, weil readState()
				// wirft, sobald das Scraping scheitert - und der Zustand, aus
				// dem die Beschreibung am meisten wert ist, Receiver da und
				// Telnet belegt oder stumm, ist oft genau der. Erst danach,
				// weil Port 8080 fest verdrahtet ist und laengst nicht jeder
				// Receiver etwas darauf anbietet: wo er nicht ablehnt sondern
				// schluckt, stehen hier 5 s Connect-Timeout, und die duerfen
				// nicht vor den Zonen- und Eingangsnamen liegen, die der
				// Anwender zu sehen bekommt. Der Bericht hat es nicht eilig.
				try {
					final ConnectionConfiguration config = configurator
							.getConnectionConfig();
					configurator.setDeviceDescription(
							DeviceDescription.read(config,
									configurator::setDeviceProblem), config
									.getIP());
				} catch (Exception e) {
					Logger.error("Read UPnP description failed", e);
				}
			}
		}.start();
	}

	/**
	 * Wann fruehestens wieder gelesen werden darf. Wird auf dem Thread oben
	 * geschrieben und auf dem UI-Thread gelesen.
	 */
	private volatile long nextXMLUpdate;
	/** War der letzte Versuch schon der Nachschlag ? Siehe loadXMLStatus(). */
	private volatile boolean xmlRetried;

	/** Farbe des Punkts vor dem Text, passend zum Hintergrund. */
	private int dotColor;
	private final Button infoView;
	private final AVRRemote activity;
	// 1h
	private static final int XML_UPDATE_DELAY = 60 * 60 * 1000;
	// 1min, nach einem Fehlversuch
	private static final int XML_RETRY_DELAY = 60 * 1000;

}
