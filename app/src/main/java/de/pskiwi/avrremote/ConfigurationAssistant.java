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

import java.util.concurrent.atomic.AtomicBoolean;

import android.app.AlertDialog;
import android.content.DialogInterface;
import android.content.Intent;
import android.content.DialogInterface.OnCancelListener;
import android.content.DialogInterface.OnClickListener;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.http.DeviceDescription;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.models.ModelSuggestion;
import de.pskiwi.avrremote.scan.AVRScanner;

public final class ConfigurationAssistant {

	public ConfigurationAssistant(final AVRRemote ctx, final AVRApplication app) {
		this.ctx = ctx;
		this.app = app;
	}

	public void checkSetup() {
		// keine IP, direkt
		Logger.setLocation("checkSetup-1");
		if (!app.getModelConfigurator().getConnectionConfig().isDefined()) {
			Logger.setLocation("checkSetup-2");
			// Erst die Adresse, dann das Modell: der Receiver sagt in seiner
			// UPnP-Beschreibung selbst, was er ist, und das ist erst nach dem
			// Suchlauf bekannt. Siehe showModelDialog().
			showIPDialog(true);
		}
	}

	/**
	 * Adresse da, Modell nie gewaehlt: der Anwender hat den Modell-Dialog der
	 * Einrichtung weggedrueckt oder die Adresse ueber die Einstellungen
	 * gesetzt. Leer heisst wirklich "nie gewaehlt" - AVR-Generic ist ein
	 * eigener Listeneintrag. checkSetup() allein reichte nicht: es laeuft nur
	 * in onCreate und fragt nur nach der Adresse, und die steht seit dem
	 * umgedrehten Ablauf vor dem Modell fest. Deshalb aus onResume, damit auch
	 * die Rueckkehr aus den Einstellungen es sieht.
	 *
	 * Beides fuer Receiver 1 und nicht fuer den aktiven: die Einrichtung
	 * richtet nur den ein, und showModelList() schreibt dorthin.
	 *
	 * Hoechstens einmal je Prozess: onResume kommt bei jeder Drehung und jeder
	 * Rueckkehr aus einem anderen Bildschirm. Wer die Adresse frueher von Hand
	 * gesetzt und die Modellauswahl weggedrueckt hat, faehrt seitdem mit
	 * AVR-Generic und bekaeme die Liste sonst bei jedem davon vorgesetzt.
	 */
	public void checkModel() {
		if (!modelAskedInProcess && AVRSettings.getAVRIP(ctx, 0).length() > 0
				&& AVRSettings.getAVRModel(ctx, 0).length() == 0) {
			Logger.info("assistant: address set, model never chosen");
			modelAskedInProcess = showModelList();
		}
	}

	/**
	 * Meldet der verbundene Receiver ein anderes Modell aus der Liste als das
	 * eingestellte, einmal anbieten zu wechseln. "Beibehalten" gilt dauerhaft
	 * fuer dieses Paar, Wegdruecken bis zum naechsten Start der App.
	 *
	 * Nur bei stehender Verbindung: sonst laege der Dialog ueber dem
	 * Verbindungs-Fortschritt und hielte dessen Hinweise zurueck. Gerufen aus
	 * StatusAreaManager, bei jeder Statusaenderung und nach jedem Abruf der
	 * Beschreibung.
	 */
	public void checkReportedModel() {
		if (visible.get()
				|| !ctx.isShowing()
				|| !app.getEnableManager().getCurrentStatus()
						.is(StatusFlag.Connected)) {
			return;
		}
		final ModelConfigurator configurator = app.getModelConfigurator();
		final DeviceDescription description = configurator
				.getDeviceDescription();
		if (description == null) {
			return;
		}
		final int receiverNr = configurator.getCurrentReceiver();
		final String selected = AVRSettings.getAVRModel(ctx, receiverNr);
		if (selected.length() == 0) {
			// nie gewaehlt, danach fragt checkModel()
			return;
		}
		final String reported = ModelSuggestion.other(
				description.getModelName(), selected, ctx.getResources()
						.getStringArray(R.array.modelNames));
		if (reported == null
				|| AVRSettings.isModelKept(ctx, selected, reported)
				|| (selected + reported).equals(modelHintCancelled)) {
			return;
		}
		visible.set(true);
		Logger.info("assistant: selected model [" + selected + "] reported ["
				+ reported + "]");
		final AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
		builder.setTitle(R.string.ModelDiffersTitle);
		builder.setMessage(ctx.getString(R.string.ModelDiffers, reported,
				selected));
		builder.setPositiveButton(R.string.ModelDiffersSwitch,
				new OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.info("model switched to [" + reported + "]");
						visible.set(false);
						AVRSettings.setAVRModel(ctx, reported, receiverNr);
						app.reconfigure();
					}
				});
		builder.setNegativeButton(R.string.ModelDiffersKeep,
				new OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.info("model [" + selected + "] kept");
						visible.set(false);
						AVRSettings.setModelKept(ctx, selected, reported);
					}
				});
		builder.setOnCancelListener(new OnCancelListener() {
			public void onCancel(DialogInterface dialog) {
				visible.set(false);
				modelHintCancelled = selected + reported;
			}
		});
		builder.create().show();
	}

	/**
	 * Modell nach dem Suchlauf der Einrichtung. Hat der Receiver einen Namen
	 * gemeldet, der in der Liste steht, wird der nur vorgeschlagen - bestaetigt
	 * ist das Abbild Beschreibung -> Liste bisher nur an einem AVR-3310. Ohne
	 * Treffer die ganze Liste. Wird einer der beiden weggedrueckt, fragt
	 * checkModel() beim naechsten onResume nach.
	 */
	private void showModelDialog(final AVRScanner.ScanResult selected) {
		if (visible.get() || !ctx.isShowing()) {
			return;
		}
		final String suggestion = selected.getSuggestedModel();
		if (suggestion == null) {
			showModelList();
			return;
		}
		visible.set(true);
		Logger.info("setup suggests model [" + suggestion + "]");
		final String label = AVRScanner.ScanResult.describe(selected
				.getDescription());
		final AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
		builder.setTitle(R.string.SetupMessageModel);
		builder.setMessage(ctx.getString(R.string.SetupModelDetected, label));
		builder.setPositiveButton(R.string.SetupModelAccept,
				new OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.info("setup model [" + suggestion
								+ "] (suggested)");
						visible.set(false);
						AVRSettings.setAVRModel(ctx, suggestion, 0);
						app.reconfigure();
					}
				});
		builder.setNegativeButton(R.string.SetupModelOther,
				new OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.info("setup model suggestion declined");
						visible.set(false);
						declinedSuggestion = suggestion;
						showModelList();
					}
				});
		builder.setOnCancelListener(new OnCancelListener() {
			public void onCancel(DialogInterface dialog) {
				visible.set(false);
			}
		});
		builder.create().show();
	}

	/** @return false, wenn schon ein anderer Dialog steht */
	private boolean showModelList() {
		if (visible.get() || !ctx.isShowing()) {
			return false;
		}
		final AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
		visible.set(true);
		builder.setCancelable(true);
		ModelListPreference.setTitleWithHint(builder,
				ctx.getText(R.string.SetupMessageModel));
		Logger.setLocation("showSetupDialog-1");

		builder.setItems(R.array.modelNames, new OnClickListener() {
			public void onClick(DialogInterface dialog, int which) {
				final String[] names = ctx.getResources().getStringArray(
						R.array.modelNames);
				if (which >= 0 && which < names.length) {
					final String selectedModel = names[which];
					Logger.info("setup model [" + selectedModel + "]");
					AVRSettings.setAVRModel(ctx, selectedModel, 0);
					if (declinedSuggestion != null) {
						// gerade abgelehnt, checkReportedModel() soll
						// nicht gleich noch einmal fragen
						AVRSettings.setModelKept(ctx, selectedModel,
								declinedSuggestion);
					}
					visible.set(false);
					app.reconfigure();
				}
			}
		});

		builder.setOnCancelListener(new OnCancelListener() {
			public void onCancel(DialogInterface dialog) {
				Logger.setLocation("showSetupDialog-4");
				visible.set(false);

			}
		});
		builder.create().show();
		return true;
	}

	public void checkStatus(ReceiverStatus currentStatus) {
		if (currentStatus.is(StatusFlag.WLAN) || EmulationDetector.isEmulator()) {
			Logger.info("checkStatus WLAN/EMU");
			// isControlPortBusy() zusaetzlich zu Reachable: das Flag stuetzt
			// sich allein auf Port 80, waehrend Reachable auch die
			// UPnP-Ports verlangt. Ein neueres Modell, das die nicht anbietet,
			// bekaeme sonst den IP-Dialog - obwohl die IP nachweislich stimmt,
			// wir haben gerade mit dem Geraet gesprochen.
			if (currentStatus.is(StatusFlag.Reachable)
					|| app.getConnector().isControlPortBusy()) {
				checkReset();
			} else if (AVRSettings.isLocalNetworkBlocked(ctx)) {
				// Sonst behauptet der Assistent hier, die IP sei ungueltig, und
				// bietet einen Suchlauf an, der aus demselben Grund nichts
				// finden kann. Unter Local Network Protection ist Reachable
				// immer false - Ping und Port 80 gehen ins Leere -, waehrend
				// die Adresse voellig in Ordnung ist. Auf einem Pixel 8 mit
				// targetSdk 37 und entzogener Permission genau so gesehen.
				alertLocalNetworkBlocked();
			} else {
				showIPDialog(false);
			}
		} else {
			Logger.info("checkStatus !WLAN/EMU "
					+ currentStatus.defined(StatusFlag.WLAN));
			if (currentStatus.defined(StatusFlag.WLAN)) {
				alertNoWLan();
			}
		}

	}

	/**
	 * Nach einer Permission-Erteilung: steht noch keine Adresse fest, war das
	 * die Frage aus dem Suchlauf der Einrichtung - AVRScanner.scanIP hoert dann
	 * mit einem Toast auf. Ohne das hier gaebe es danach keinen Loop, keinen
	 * Fortschritt und keinen Hinweis mehr, und der Anwender muesste den
	 * Suchlauf im Menue finden. Laeuft noch ein anderer Dialog - beim ersten
	 * Start ist das dieser selbe IP-Dialog -, tut showIPDialog() nichts.
	 */
	public void permissionGranted() {
		if (!app.getModelConfigurator().getConnectionConfig().isDefined()) {
			Logger.info("assistant: permission granted during setup -> IP dialog");
			showIPDialog(true);
		}
	}

	private void showIPDialog(final boolean setupMode) {
		if (visible.get() || !ctx.isShowing()) {
			return;
		}
		visible.set(true);
		final AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
		builder.setCancelable(true);
		if (setupMode) {
			builder.setTitle(R.string.SetupTitle);
			builder.setMessage(R.string.SetupMessageIP);
		} else {
			builder.setTitle(R.string.ConfigProblem);
			builder.setMessage(R.string.NoIpDefined);
		}
		builder.setInverseBackgroundForced(true);
		Logger.setLocation("showIPDialog-1");
		builder.setPositiveButton(ctx.getString(R.string.AutoScan),
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.setLocation("showIPDialog-2");
						AVRScanner.scanIP(ctx, app, new Runnable() {
							public void run() {
								Logger.setLocation("showIPDialog-3");
								visible.set(false);
							}
						}, 0, setupMode ? new AVRScanner.ISelectionListener() {
							public void selected(AVRScanner.ScanResult result) {
								showModelDialog(result);
							}
						} : null);
					}
				});
		builder.setNegativeButton(ctx.getString(R.string.ManualSettings),
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.setLocation("showIPDialog-4");
						visible.set(false);
						ctx.startActivity(new Intent(ctx, AVRSettings.class));
					}
				});
		builder.setOnCancelListener(new OnCancelListener() {
			public void onCancel(DialogInterface dialog) {
				Logger.setLocation("showIPDialog-5");
				visible.set(false);
			}
		});
		AlertDialog alert = builder.create();
		alert.show();
	}

	/**
	 * Die Permission fehlt und Local Network Protection gilt - das ist kein
	 * Konfigurationsproblem, und ein Suchlauf hilft nicht.
	 */
	private void alertLocalNetworkBlocked() {
		if (visible.get() || !ctx.isShowing()) {
			return;
		}
		visible.set(true);
		Logger.info("assistant: local network blocked dialog");
		final AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
		builder.setTitle(R.string.ConnectivityProblem);
		builder.setMessage(R.string.LocalNetworkPermission);
		builder.setInverseBackgroundForced(true);
		builder.setNeutralButton(R.string.OK,
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						visible.set(false);
					}
				});
		// Direkt auf die App-Info, weil es nach der zweiten Ablehnung keinen
		// anderen Weg zurueck gibt: Android zeigt dann keinen Dialog mehr, und
		// die App fragt selbst auch nicht mehr. Dort steht die Permission unter
		// "Geraete in der Naehe" - auf einem Pixel 8 mit Android 17 so
		// nachgeklickt. Wie alertNoWLan() mit den WLAN-Einstellungen.
		builder.setPositiveButton(R.string.AndroidAppSettings,
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						visible.set(false);
						Logger.info("assistant: opening app settings");
						AVRSettings.openAppSettings(ctx);
					}
				});
		// Ohne den Listener bleibt visible stehen, sobald der Dialog mit der
		// Zurueck-Taste oder einem Tipp daneben verschwindet - und alles, was
		// dieser Assistent spaeter noch zu sagen haette, faengt mit
		// "if (visible.get()) return;" an. Dasselbe wie in showIPDialog().
		builder.setOnCancelListener(new OnCancelListener() {
			public void onCancel(DialogInterface dialog) {
				visible.set(false);
			}
		});
		builder.create().show();
	}

	private void alertNoWLan() {
		if (visible.get() || !ctx.isShowing()) {
			return;
		}
		visible.set(true);
		AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
		builder.setTitle(ctx.getString(R.string.ConnectivityProblem));
		builder.setMessage(ctx.getString(R.string.WLANNotAvtive));
		builder.setInverseBackgroundForced(true);
		Logger.setLocation("alertNoWLan-1");

		builder.setNeutralButton(R.string.OK,
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.setLocation("alertNoWLan-2");
						visible.set(false);
					}
				});

		builder.setPositiveButton(R.string.WiFiSettings,
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.setLocation("alertNoWLan-3");
						visible.set(false);
						final Intent intent = new Intent(
								android.provider.Settings.ACTION_WIRELESS_SETTINGS);
						ctx.startActivity(intent);
					}
				});
		// siehe alertLocalNetworkBlocked()
		builder.setOnCancelListener(new OnCancelListener() {
			public void onCancel(DialogInterface dialog) {
				Logger.setLocation("alertNoWLan-4");
				visible.set(false);
			}
		});
		AlertDialog alert = builder.create();
		alert.show();
	}

	private void checkReset() {
		if (visible.get() || !ctx.isShowing()) {
			return;
		}
		visible.set(true);
		AlertDialog.Builder builder = new AlertDialog.Builder(ctx);
		builder.setTitle(ctx.getString(R.string.ConnectivityProblem));
		// Zwei verschiedene Fehler, die bisher denselben Text bekamen: der
		// Receiver ist weg, oder er ist da und nur sein Steuerkanal vergeben.
		// Nur letzteres braucht den Netzstecker.
		// getText, nicht getString: beide Texte setzen ihre erste Zeile - die
		// mit dem Unterschied - in <b>, und getString macht daraus toString()
		// und wirft die Spans weg. Die Auszeichnung kam also nie an.
		// einmal lesen: das Flag schreibt der Reconnect-Thread, und Log und
		// Dialog sollen denselben Wert zeigen
		final boolean busy = app.getConnector().isControlPortBusy();
		Logger.info("assistant: reset dialog, control port busy:" + busy);
		builder.setMessage(ctx.getText(busy ? R.string.AVRControlPortBusy
				: R.string.AVRReset));
		builder.setInverseBackgroundForced(true);
		builder.setCancelable(false);
		Logger.setLocation("checkReset-1");
		builder.setPositiveButton(ctx.getString(R.string.TryAutoRestart),
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.setLocation("checkReset-2");
						app.resetAVR(ctx, new Runnable() {
							public void run() {
								Logger.setLocation("checkReset-3");
								visible.set(false);
							}
						});
					}
				});
		builder.setNegativeButton(ctx.getString(R.string.TryToConnect),
				new DialogInterface.OnClickListener() {
					public void onClick(DialogInterface dialog, int which) {
						Logger.setLocation("checkReset-4");
						visible.set(false);
					}
				});
		AlertDialog alert = builder.create();
		alert.show();
	}

	public boolean isVisible() {
		return visible.get();
	}

	private final AVRRemote ctx;
	private final AVRApplication app;
	private final AtomicBoolean visible = new AtomicBoolean();
	/** Siehe checkModel(). Statisch, weil der Assistent je Activity neu entsteht. */
	private static boolean modelAskedInProcess;
	/** Siehe checkReportedModel(). Statisch aus demselben Grund. */
	private static String modelHintCancelled;
	/** Der in showModelDialog() abgelehnte Vorschlag, oder null. */
	private String declinedSuggestion;
}
