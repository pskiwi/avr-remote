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

import android.app.ProgressDialog;
import android.content.DialogInterface;
import android.os.Handler;
import de.pskiwi.avrremote.EnableManager.IStatusListener;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.core.ResilentConnector;
import de.pskiwi.avrremote.log.Logger;

public final class ConnectionProgressMonitor implements IStatusListener {

	public ConnectionProgressMonitor(final AVRRemote activity) {

		this.activity = activity;
	}

	private void startProgressDialog() {
		Logger.info("startProgressDialog visible:"
				+ activity.getConfigurationAssistant().isVisible()
				+ " progress:"
				+ (connectProgress != null)
				+ " showing:"
				+ (connectProgress != null ? connectProgress.isShowing()
						: "n/d"));
		// hintPending: weggedrueckt heisst weg, der Timer laeuft weiter
		if (activity.getConfigurationAssistant().isVisible() || hintPending
				|| (connectProgress != null && connectProgress.isShowing())) {
			return;
		}

		Logger.setLocation("startProgressDialog-1");
		final ProgressDialog progress = ProgressDialog.show(activity, activity.getString(R.string.PleaseWait),
				activity.getString(R.string.TryingToConnect), true, true,
				new DialogInterface.OnCancelListener() {
					public void onCancel(DialogInterface dialog) {
						Logger.setLocation("startProgressDialog-2");
						if (isReceiverExpectedBack()) {
							// der Timer unten prueft weiter
							hintPending = true;
						} else {
							checkReceiverStatus();
						}
					}
				});
		connectProgress = progress;

		// Nur der eigene Dialog: ein Timer, der einen spaeteren schliesst,
		// kaeme dessen 33 s zuvor und riefe den Assistenten zu frueh.
		handler.postDelayed(new Runnable() {
			public void run() {
				Logger.setLocation("startProgressDialog-3");
				if (!paused && connectProgress == progress
						&& (progress.isShowing() || hintPending)) {
					if (isReceiverExpectedBack()) {
						Logger.info("receiver expected back -> no hint yet");
						handler.postDelayed(this,
								ResilentConnector.RECONNECT_WAIT_TIME);
						return;
					}
					Logger.setLocation("startProgressDialog-4");
					hintPending = false;
					progress.dismiss();
					checkReceiverStatus();
				}
			}
		}, ResilentConnector.RECONNECT_WAIT_TIME);
	}

	private boolean isReceiverExpectedBack() {
		return activity.getConfigurationAssistant().isReceiverExpectedBack(
				activity.getApp().getEnableManager().getCurrentStatus());
	}

	private void checkReceiverStatus() {

		final ReceiverStatus currentStatus = activity.getApp()
				.getEnableManager().getCurrentStatus();
		Logger.info("checkReceiverStatus " + activity.isShowing() + " / "
				+ currentStatus);
		if (activity.isShowing() && !currentStatus.is(StatusFlag.Connected)
				&& currentStatus.defined(StatusFlag.Connected)) {
			Logger.info("checkStatus");
			activity.getConfigurationAssistant().checkStatus(currentStatus);
		}
	}

	public void checkOnResume() {
		paused = false;
		final ReceiverStatus currentStatus = activity.getApp()
				.getEnableManager().getCurrentStatus();
		if (currentStatus.is(StatusFlag.Connected)) {
			activity.getConfigurationAssistant().closeProblem();
			return;
		}
		startProgressDialog();
	}

	/**
	 * Schliesst den Dialog, statt ihn ueber die Pause zu retten. Sonst verfaellt
	 * der 33-s-Timer, falls er in die Pause faellt - er tut dann bewusst nichts
	 * -, und nach dem Resume sieht startProgressDialog() den noch offenen Dialog
	 * und stellt keinen neuen: der Kreisel stand dann fuer immer, und der
	 * Hinweis des Assistenten kam nie. Erreichbar schon beim ersten Start - der
	 * System-Dialog der Permission pausiert die Activity, und wer ihn laenger
	 * als 33 s liest und ablehnt, sah den Hinweis zur Ablehnung nicht.
	 * checkOnResume() baut einen neuen mit frischem Timer.
	 */
	public void doPause() {
		paused = true;
		hintPending = false;
		final ProgressDialog progress = connectProgress;
		connectProgress = null;
		if (progress != null) {
			try {
				progress.dismiss();
			} catch (Exception x) {
				// Fenster schon weg - dann ist der Dialog es auch
				Logger.debug("progress dismiss failed " + x);
			}
		}
	}

	public void statusChanged(ReceiverStatus currentStatus) {
		Logger.info("ConnectionProgressMonitor " + currentStatus);
		// keine Base-Activity verfügbar
		if (paused) {
			return;
		}
		if (currentStatus.is(StatusFlag.Connected)) {
			if (connectProgress != null) {
				connectProgress.dismiss();
				connectProgress = null;
			}
			hintPending = false;
			activity.getConfigurationAssistant().closeProblem();
		} else {
			startProgressDialog();
		}
	}

	private ProgressDialog connectProgress = null;
	/** Weggedrueckt, waehrend der Receiver noch erwartet wurde. */
	private boolean hintPending;
	private boolean paused = true;
	private final AVRRemote activity;
	private final Handler handler = new Handler();

}
