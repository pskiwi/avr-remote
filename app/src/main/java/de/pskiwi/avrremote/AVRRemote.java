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

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import android.app.Activity;
import android.app.Dialog;
import android.app.TabActivity;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.Configuration;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.Display;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.View.OnLongClickListener;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.PopupWindow;
import android.widget.ScrollView;
import android.widget.TabHost;
import android.widget.TabHost.OnTabChangeListener;
import android.widget.TextView;
import android.widget.Toast;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.EnableManager.ViewList;
import de.pskiwi.avrremote.core.AVRState;
import de.pskiwi.avrremote.core.IConnectionListener;
import de.pskiwi.avrremote.core.IStateFilter;
import de.pskiwi.avrremote.core.IStateListener;
import de.pskiwi.avrremote.core.OptionType;
import de.pskiwi.avrremote.core.RenameService;
import de.pskiwi.avrremote.core.RenameService.RenameCategory;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.ZoneState.AbstractSwitch;
import de.pskiwi.avrremote.core.ZoneState.AudioMode;
import de.pskiwi.avrremote.core.ZoneState.InputSelect;
import de.pskiwi.avrremote.core.ZoneState.MuteState;
import de.pskiwi.avrremote.core.ZoneState.PowerState;
import de.pskiwi.avrremote.core.ZoneState.SurroundMode;
import de.pskiwi.avrremote.core.ZoneState.Volume;
import de.pskiwi.avrremote.core.ZoneState.ZoneMode;
import de.pskiwi.avrremote.core.display.DisplayManager;
import de.pskiwi.avrremote.core.display.IDisplay;
import de.pskiwi.avrremote.core.display.IDisplayListener;
import de.pskiwi.avrremote.core.display.IDisplayStatus;
import de.pskiwi.avrremote.extender.SelectButtonExtender;
import de.pskiwi.avrremote.extender.SwitchImageButtonExtender;
import de.pskiwi.avrremote.extender.TouchButtonExtender;
import de.pskiwi.avrremote.log.FeedbackReporter;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.Privacy;
import de.pskiwi.avrremote.menu.ExtrasMenu;
import de.pskiwi.avrremote.menu.OptionsMenu;
import de.pskiwi.avrremote.menu.QuickMenu;

public final class AVRRemote extends TabActivity implements
		ExtrasMenu.IBaseMenuActivity {

	public AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	public Activity getActivity() {
		return this;
	}

	/** Called when the activity is first created. */
	@Override
	public void onCreate(Bundle savedInstanceState) {
		showing = true;
		super.onCreate(savedInstanceState);

		// Erst das Aussehen, es startet uns danach neu. Nach einem Update davor
		// die Neuigkeiten, sie stellen vor, was dort zur Wahl steht. Nach
		// finish() in onCreate kommt nur noch onDestroy.
		if (!AVRSettings.isLookChosen(this)) {
			final int last = AVRSettings.getLastVersion(this);
			startActivity(last > 0 && NewsActivity.isNewFor(last) ? NewsActivity
					.createStartIntent(this) : new Intent(this,
					KeyStyleActivity.class));
			finish();
			return;
		}

		Logger.setLocation("AVRRemote-onCreate-1");

		optionsMenu = new OptionsMenu(this, getApp().getModelConfigurator());
		configurationAssistant = new ConfigurationAssistant(this, getApp());

		getApp().getAvrState().setStateFilter(IStateFilter.DEFAULT_FILTER);

		viewList = getApp().getEnableManager().createViewList();

		getApp().getAvrState().clearStateAndListener();

		Logger.info("start AVR-Remote " + FeedbackReporter.getVersionInfo(this));
		setContentView(R.layout.tabhost);
		EdgeToEdge.apply(this);
		// Nicht bei jeder Drehung erneut anfragen - aber nach einem
		// Prozess-Tod schon. Ein Entzug in den Einstellungen beendet den
		// Prozess, und der Weg zurueck ueber die zuletzt benutzten Apps stellt
		// die Activity mit gespeichertem Zustand wieder her: an
		// savedInstanceState allein haette dann nie wieder etwas gefragt.
		// Das statische Merkmal trennt die beiden Faelle, denn eine Drehung
		// bleibt im selben Prozess. Sie kann also auch keine zweite Anfrage
		// neben einem noch offenen System-Dialog abschicken, die Android mit
		// leeren Ergebnissen beantworten wuerde.
		// Bewusst hingenommen: stirbt der Prozess, waehrend ein Dialog dieser
		// Kette offen ist, fragt der wiederhergestellte erneut. Android
		// beantwortet eine der beiden Anfragen dann leer, was
		// localNetworkPermissionResult() als "abgebrochen" verbucht - schlimmstenfalls
		// eine Frage zu viel. Die Kette stattdessen als noch offen fortzusetzen
		// hiesse, sich auf ein Ergebnis zu verlassen, das nach dem Prozess-Tod
		// ebenso leer kommen kann - und dann fragte in diesem Prozess nichts
		// mehr, unter Local Network Protection das Ende jeder Verbindung.
		if (savedInstanceState == null || !permissionsRequestedInProcess) {
			// Nacheinander, nicht nebeneinander: requestPermissions() weist
			// eine zweite Anfrage ab, solange die erste laeuft, und liefert
			// ihr sofort ein leeres Ergebnis - die zweite Permission wird dann
			// nie gefragt. Das lokale Netz hat Vorrang, es haelt sonst jeden
			// Socket auf; die Benachrichtigung folgt in
			// onRequestPermissionsResult.
			if (AVRSettings.requestLocalNetworkPermission(this)) {
				notificationRequestPending = true;
				changeLogPending = true;
			} else if (AVRSettings.requestNotificationPermission(this)) {
				changeLogPending = true;
			}
		} else {
			// Die Kette laeuft weiter, auch wenn waehrend des System-Dialogs
			// gedreht wurde: sonst ist die Activity neu, das Merkmal wieder
			// false, und die Benachrichtigung wird in dieser Sitzung nie
			// gefragt - genau das, was die Kette verhindern soll.
			notificationRequestPending = savedInstanceState
					.getBoolean(NOTIFICATION_PENDING);
			changeLogPending = savedInstanceState.getBoolean(CHANGELOG_PENDING);
			// Nicht fragen, aber fuer den Feedback-Bericht auffrischen, ob eine
			// Ablehnung endgueltig ist - sie kann sich in den Einstellungen
			// geaendert haben, ohne dass der Prozess dabei starb
			AVRSettings.noteLocalNetworkDenial(this);
		}
		permissionsRequestedInProcess = true;

		Logger.setLocation("AVRRemote-onCreate-2");

		FeedbackReporter.checkForCrash(this);

		// Nicht ueber einen offenen System-Dialog legen: der Changelog
		// landete obendrauf, und der Anwender laese von einer Permission, nach
		// der er noch gar nicht gefragt wurde (Pixel 8). Dann zeigt ihn das
		// Ende der Kette in onRequestPermissionsResult.
		if (!changeLogPending) {
			Logger.setLocation("AVRRemote-onCreate-3");
			showChangeLog();
		}

		configurationAssistant.checkSetup();

		AVRState avrState = getApp().getAvrState();

		nextTitleKey = new NextTitleKey(this);
		textDisplayHandler = new TextDisplayHandler(
				(TextView) findViewById(R.id.textDisplaySource),
				(TextView) findViewById(R.id.textDisplay));

		// Nur im Test-Build: Branch, Commit und Commit-Zeit über der Status-Zeile.
		if (!BuildConfig.BUILD_INFO.isEmpty()) {
			final TextView buildInfo = (TextView) findViewById(R.id.textBuildInfo);
			buildInfo.setText(BuildConfig.BUILD_INFO);
			buildInfo.setVisibility(View.VISIBLE);
		}

		Logger.info("AVRRemote:init tabs");
		final TabHost tabHost = getTabHost();

		final int zoneCount = getApp().getModelConfigurator().getZoneCount();

		// Hier nochmal setzen um evtl. Änderungen zu propagieren
		getApp().getAvrState().setActiveZoneCount(zoneCount);
		Logger.info("init " + zoneCount + " of "
				+ getApp().getModelConfigurator().getModel().getZoneCount()
				+ " zones.");

		getApp().getMacroGUI().clearButtons();
		getApp().getMacroGUI().initButtons(this, null, viewList,
				R.id.btnMacro1, R.id.btnMacro2, R.id.btnMacro3);

		findViewById(R.id.btnMenu).setOnClickListener(new OnClickListener() {
			public void onClick(View view) {
				optionsMenu.showPopup(view);
			}
		});

		final RenameService renameService = getApp().getRenameService();
		zoneStates = new ZoneState[zoneCount];
		Logger.debug("create " + zoneCount + " zones ...");
		for (int i = 0; i < zoneCount; i++) {
			final Zone zone = Zone.fromNumber(i);
			CharSequence zoneName = renameService.getZoneName(zone);
			zoneNames.add(String.valueOf(zoneName));
			Logger.debug("create zone #" + i + " ["
					+ Privacy.get().name(String.valueOf(zoneName)) + "]");
			tabHost.addTab(AVRTheme.createTab(tabHost, zone.getTabTag(),
					zoneName).setContent(zone.getLayoutId()));

			zoneStates[i] = avrState.getZone(zone);
			zoneViews[i] = createZoneView(zoneStates[i],
					(LinearLayout) findViewById(zone.getLayoutId()));
		}
		Logger.debug("create " + zoneCount + " zones ok.");
		getApp().setReconfigureListener(zoneCheck);

		tabHost.setCurrentTab(0);
		Logger.info("AVRRemote:init tabs ok");

		tabHost.setEnabled(false);

		currentZoneState = zoneStates[0];
		tabHost.setOnTabChangedListener(new OnTabChangeListener() {
			public void onTabChanged(String tabId) {
				Logger.info("Tab changed [" + tabId + "]");
				currentZoneState = getCurrentFrontState();

				updateDisplayListener();
			}

		});

		statusArea = new StatusAreaManager(
				(Button) findViewById(R.id.btnConnect), this);
		getApp().getEnableManager().setClassListener(statusArea);

		connectionProgressMonitor = new ConnectionProgressMonitor(this);
		getApp().getEnableManager().setClassListener(connectionProgressMonitor);

		getApp().getStatusbarManager().update();

		if (savedInstanceState != null) {
			int ct = savedInstanceState.getInt(CURRENT_TAB);
			if (ct < getTabHost().getChildCount()) {
				getTabHost().setCurrentTab(ct);
			}
		} else {
			showZone(getIntent());
		}
		Logger.info("init Timer.");
		Logger.info("AVRRemote:init ok.");
	}

	/** Opened from a home screen widget while it is running already. */
	@Override
	protected void onNewIntent(Intent intent) {
		super.onNewIntent(intent);
		showZone(intent);
	}

	/** Without a zone the one that is shown stays. */
	private void showZone(Intent intent) {
		final int number = intent.getIntExtra(ZONE_NUMBER, -1);
		// anybody may send it, and the receiver may have fewer zones
		if (number >= 0 && number < zoneStates.length) {
			getTabHost().setCurrentTab(number);
		}
	}

	/** Opens the app, or brings it to the front, with the tab of this zone. */
	public static Intent createIntent(Context ctx, Zone zone) {
		return new Intent(ctx, AVRRemote.class).putExtra(ZONE_NUMBER,
				zone.getZoneNumber());
	}

	@Override
	public void onRequestPermissionsResult(int requestCode, String[] permissions,
			int[] grantResults) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);
		final boolean granted = grantResults.length > 0
				&& grantResults[0] == PackageManager.PERMISSION_GRANTED;
		if (requestCode == AVRSettings.REQUEST_POST_NOTIFICATIONS) {
			if (granted) {
				// Benachrichtigung nachziehen, die beim Start verworfen wurde
				getApp().getStatusbarManager().update();
			}
			// letztes Glied der Kette aus onCreate
			finishPermissionChain();
		} else if (requestCode == AVRSettings.REQUEST_ACCESS_LOCAL_NETWORK) {
			AVRSettings.localNetworkPermissionResult(this, grantResults);
			if (granted) {
				// Der Verbindungsversuch beim Start lief ohne die Permission
				// und ist unter Local Network Protection ins Leere gegangen.
				// Nicht selbst neu starten: das Ergebnis kommt immer vor
				// onResume, und dessen contextResumed() startete gleich noch
				// einen - zwei Connects gegen einen Receiver, der nur eine
				// Telnet-Sitzung erlaubt (Pixel 8). Vorgemerkt baut es auch bei
				// schneller Rueckkehr neu auf, etwa nach dem Suchlauf.
				getApp().getActiveHandler().distrustConnection();
				// Nachgelagert: das Ergebnis kommt vor onResume, und bis dahin
				// zeigt der Assistent nichts an (isShowing() ist false)
				getWindow().getDecorView().post(new Runnable() {
					public void run() {
						configurationAssistant.permissionGranted();
					}
				});
			} else if (AVRSettings.isLocalNetworkBlocked(this)) {
				// Kein Dialog von hier: der Verbindungs-Fortschritt geht
				// Sekundenbruchteile spaeter auf und legt sich darueber, auf
				// einem Pixel 8 nachgestellt. Den Anwender unterrichtet der
				// ConfigurationAssistant, sobald der Verbindungsversuch
				// gescheitert ist - der hat die Buchfuehrung dafuer, dass
				// immer nur ein Hinweis zugleich sichtbar ist.
				Logger.info("local network permission denied - connection will fail");
			}
			// Jetzt ist der Dialog weg und die zweite Anfrage kommt durch -
			// aber nur, wenn sie auch aus onCreate stammt. Mit demselben
			// Request-Code kommt der Suchlauf hier heraus (AVRScanner.scanIP
			// ueber das Menue), und mitten im Suchlauf nach der
			// Benachrichtigung zu fragen haette damit nichts zu tun.
			if (notificationRequestPending) {
				notificationRequestPending = false;
				if (AVRSettings.requestNotificationPermission(this)) {
					return;
				}
			}
			finishPermissionChain();
		}
	}

	/**
	 * Die Kette aus onCreate ist durch, kein System-Dialog mehr offen - jetzt
	 * erst den Changelog, den onCreate zurueckgehalten hat. Nur dann: der
	 * Suchlauf liefert seine Antwort mit demselben Request-Code hier ab, und
	 * die Einstellungen fragen die Benachrichtigung selbst an.
	 */
	private void finishPermissionChain() {
		if (changeLogPending) {
			changeLogPending = false;
			showChangeLog();
		}
	}

	/**
	 * Nur bei bestehender Konfiguration. isShowChangeLog() merkt sich die
	 * Version schon beim Pruefen, also erst unmittelbar vor dem Anzeigen
	 * fragen - so kommt ein zurueckgehaltener Changelog auch nach einem
	 * Prozess-Tod mitten in der Kette beim naechsten Start noch.
	 */
	private void showChangeLog() {
		if (getApp().getModelConfigurator().getConnectionConfig().isDefined()
				&& AVRSettings.isShowChangeLog(this)) {
			final int previous = AVRSettings.getPreviousVersion(this);
			if (previous == 0) {
				// frisch installiert, da ist nichts neu
				return;
			}
			startActivity(NewsActivity.isNewFor(previous) ? NewsActivity
					.createIntent(this) : AboutActivity.createIntent(this,
					AboutActivity.WHATS_NEW));
		}
	}

	private ZoneState getCurrentFrontState() {
		final int zoneCount = getApp().getModelConfigurator().getZoneCount();
		final TabHost tabHost = getTabHost();
		final String tabTag = tabHost.getCurrentTabTag();
		for (Zone z : Zone.values()) {
			final int zoneNumber = z.getZoneNumber();
			if (z.getTabTag().equals(tabTag) && zoneCount > zoneNumber) {
				return zoneStates[zoneNumber];
			}
		}
		Logger.error("no active zone for " + tabTag, null);
		return null;
	}

	private void updateDisplayListener() {
		// sonst wird u.U der Listener vom "ListScreen" geklaut
		if (!showing) {
			return;
		}
		final DisplayManager displayManager = getApp().getDisplayManager();
		displayManager.clearAllListener();

		final ZoneState state = getCurrentFrontState();
		if (state != null) {
			displayManager.getCurrentDisplay(state.getZone()).setListener(
					new IDisplayListener() {
						public void displayChanged(IDisplayStatus display) {
							if (currentZoneState != null) {
								final Zone zone = currentZoneState.getZone();
								final IDisplay currentDisplay = displayManager
										.getCurrentDisplay(zone);
								textDisplayHandler.update(currentZoneState,
										currentDisplay.getDisplayStatus());
							}
						}

						public void displayInfo(int resId) {
							displayInfo(AVRRemote.this.getString(resId));
						}

						public void displayInfo(String text) {
							Toast.makeText(AVRRemote.this, text,
									Toast.LENGTH_LONG).show();
						}

						@Override
						public String toString() {
							return "AVRRemote:updateDisplayListener";
						}
					});
		}
	}

	/** Wird die Activity gerade angezeigt ? Sind GUI Zugriffe gültig ? */
	public boolean isShowing() {
		return showing;
	}

	@Override
	protected void onResume() {
		super.onResume();
		getApp().getStatusbarManager().setCurrentIntent(AVRRemote.class);
		getApp().getAvrTheme().setBackground(this);
		textDisplayHandler.updateTheme(getApp().getAvrTheme());
		showing = true;
		nextTitleKey.resume();
		VolumeDisplay oldVolumeDisplay = volumeDisplay;
		volumeDisplay = AVRSettings.getVolumeDisplay(this);
		AVRState avrState = getApp().getAvrState();
		if (oldVolumeDisplay != volumeDisplay) {
			final int zoneCount = getApp().getModelConfigurator()
					.getZoneCount();
			for (int i = 0; i < zoneCount; i++) {
				avrState.getZone(Zone.fromNumber(i)).notifyListener(
						Volume.class);
			}
		}
		getApp().activityResumed(this);
		getApp().getEnableManager().setClassListener(viewList);
		// vor checkOnResume(): ein offener Assistenten-Dialog haelt den
		// Verbindungs-Fortschritt zurueck, sonst laege die Liste ueber ihm
		configurationAssistant.checkModel();
		connectionProgressMonitor.checkOnResume();

		updateDisplayListener();

		final int zoneCount = getApp().getModelConfigurator().getZoneCount();
		for (int i = 0; i < zoneCount; i++) {
			final Zone z = Zone.fromNumber(i);
			// Somst FC nach Zonen-Reduzierung
			if (i < zoneStates.length && i < zoneViews.length) {
				final StatusFlag flag = getApp().getModelConfigurator()
						.getModel().translateZoneFlag(z.getFlag());
				initVolumeButtons(this, zoneStates[i], flag, zoneViews[i],
						viewList, false, getApp().getAvrTheme());
			}
		}

		// Meist steht die neue Einstellung hier schon fest, der Umweg ueber
		// reconfigure() dauert je nach Geraet einige Sekunden.
		checkZones();
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);

		outState.putInt(CURRENT_TAB, getTabHost().getCurrentTab());
		outState.putBoolean(NOTIFICATION_PENDING, notificationRequestPending);
		outState.putBoolean(CHANGELOG_PENDING, changeLogPending);
	}

	@Override
	protected void onPause() {
		super.onPause();
		getApp().getDisplayManager().clearAllListener();
		showing = false;
		nextTitleKey.pause();
		getApp().activityPaused(this);
		getApp().getEnableManager().removeClassListener(ViewList.class);
		connectionProgressMonitor.doPause();
		optionsMenu.contextPaused();
	}

	// http://www.ceveni.com/2009/08/how-to-get-screen-orientation-in.html
	public int getScreenOrientation() {
		final Display display = getWindowManager().getDefaultDisplay();

		// if height and widht of screen are equal then
		// it is square orientation
		if (display.getWidth() == display.getHeight()) {
			return Configuration.ORIENTATION_SQUARE;
		} else { // if widht is less than height than it is portrait
			if (display.getWidth() < display.getHeight()) {
				return Configuration.ORIENTATION_PORTRAIT;
			} else { // if it is not any of the above it will defineitly be
				// landscape
				return Configuration.ORIENTATION_LANDSCAPE;
			}
		}

	}

	@Override
	protected Dialog onCreateDialog(int id, Bundle args) {
		switch (id) {
		case RestorableDialog.MACRO_NAME:
			return getApp().getMacroGUI().createNameDialog(this, args);
		case RestorableDialog.MODEL_LIST:
			return configurationAssistant.createModelListDialog();
		case RestorableDialog.SELECT:
			return SelectButtonExtender.createDialog(this, zoneStates, getApp()
					.getRenameService(), args);
		case RestorableDialog.QUICK:
			return QuickMenu.createDialog(getApp().getConnector(), this,
					getApp().getRenameService(), args);
		case RestorableDialog.OPTION:
			return new ExtrasMenu(this).createOptionDialog(args);
		case RestorableDialog.RECEIVER:
			return statusArea.createReceiverDialog();
		case RestorableDialog.MACRO_RECORD:
			return getApp().getMacroGUI().createRecordDialog(args);
		default:
			return optionsMenu.createDialog(id);
		}
	}

	private View createZoneView(final ZoneState zone, LinearLayout parentLayout) {
		final StatusFlag flag = getApp().getModelConfigurator().getModel()
				.translateZoneFlag(zone.getZone().getFlag());

		final LayoutInflater inflater = (LayoutInflater) getSystemService(Context.LAYOUT_INFLATER_SERVICE);
		final View view = inflater.inflate(R.layout.remote, null);
		// In einem kleinen Fenster (Split-Screen, Aussendisplay) passen die
		// Knoepfe nicht untereinander - ohne Scrollen bekaeme die letzte
		// Reihe die Hoehe 0. Bewusst ohne fillViewport: das streckte die
		// Lautstaerke-Knoepfe ueber den ganzen Bildschirm.
		final ScrollView scroll = new ScrollView(this);
		// je Zone eine eigene Id, sonst sichert Android die Position nicht
		scroll.setId(ZONE_SCROLL_IDS[zone.getZone().getZoneNumber()]);
		scroll.addView(view);
		parentLayout.addView(scroll);

		final int orientation = getScreenOrientation();

		Logger.info("Orientation portrait:"
				+ (orientation == Configuration.ORIENTATION_PORTRAIT));

		final ImageView zoneButton = (ImageView) view
				.findViewById(R.id.btnZone);
		viewList.addView(zoneButton, StatusFlag.Connected);
		final Class<? extends AbstractSwitch> powerClass = getApp()
				.getModelConfigurator().getModel().hasZones()
				|| zone.getZone() != Zone.Main ? ZoneMode.class
				: PowerState.class;
		SwitchImageButtonExtender.extendPower(zoneButton, zone, powerClass);

		final ImageView muteButton = (ImageView) view
				.findViewById(R.id.btnMute);
		viewList.addView(muteButton, flag);
		SwitchImageButtonExtender.extend(muteButton, this, zone,
				MuteState.class, R.drawable.volume_mute,
				R.drawable.volume_muted,
				// stumm: der Balken der Lautstaerke wird grau
				view.findViewById(R.id.panelVolume)::setActivated);
		final TextView inputSelect = (TextView) view
				.findViewById(R.id.btnInput);
		viewList.addView(inputSelect, flag);
		nextTitleKey.add(view.findViewById(R.id.btnNextTitle));
		final Button screenButton = (Button) view.findViewById(R.id.btnDisplay);
		final AtomicBoolean displayEnable = new AtomicBoolean();
		viewList.addView(screenButton, flag, displayEnable);

		getApp().getMacroGUI().initButtons(this, view, viewList,
				R.id.btnMacro1, R.id.btnMacro2, R.id.btnMacro3);

		SelectButtonExtender.extend(inputSelect, this, zone, InputSelect.class,
				new Runnable() {
					public void run() {
						IDisplay display = getApp().getDisplayManager()
								.getCurrentDisplay(zone.getZone());
						updateDisplayListener();

						displayEnable.set(!display.isDummy());
						viewList.update(screenButton);

					}
				}, getApp().getRenameService(), RenameCategory.SOURCE);
		viewList.addView(inputSelect, flag);
		final Button modeSelect = (Button) view.findViewById(R.id.btnMode);

		// Surround nur in der Main-Zone, bei Geräten, die dies unterstützen
		if (zone.getZone() == Zone.Main
				&& !getApp().getModelConfigurator().getSurroundSelection()
						.isEmpty()) {
			SelectButtonExtender.extend(modeSelect, this, zone,
					SurroundMode.class, new Runnable() {
						public void run() {
						}
					}, getApp().getRenameService(), RenameCategory.MODE);
			if (getApp().getModelConfigurator().getModel()
					.getSupportedOptions().contains(OptionType.AudioMode)) {
				modeSelect.setOnLongClickListener(new OnLongClickListener() {
					public boolean onLongClick(View v) {
						new ExtrasMenu(AVRRemote.this).showMenu(zone
								.getState(AudioMode.class));
						return true;
					}
				});
			}
			viewList.addView(modeSelect, flag);
		} else {
			modeSelect.setEnabled(false);
		}

		screenButton.setOnClickListener(new OnClickListener() {

			public void onClick(View v) {
				startDisplay();
			}

			private void startDisplay() {
				Intent intent = new Intent(AVRRemote.this,
						OnScreenDisplayActivity.class);
				intent.putExtra(Zone.INTENT_KEY, zone.getZone().getId());
				startActivity(intent);
			}
		});

		final Button quickButton = (Button) view.findViewById(R.id.btnQuick);
		if (getApp().getModelConfigurator().getModel().hasQuick()) {
			viewList.addView(quickButton, flag);
			quickButton.setOnClickListener(new OnClickListener() {
				public void onClick(View v) {
					new QuickMenu(zone.getZone(), getApp().getConnector(),
							AVRRemote.this, getApp().getRenameService()).show();
				}
			});
			quickButton.setOnLongClickListener(new OnLongClickListener() {

				public boolean onLongClick(View v) {
					new QuickMenu(zone.getZone(), getApp().getConnector(),
							AVRRemote.this, getApp().getRenameService())
							.showContextMenu();
					return true;
				}
			});
		} else {
			quickButton.setEnabled(false);
			final LinearLayout buttonLayout = (LinearLayout) view
					.findViewById(R.id.panelMenus);
			if (buttonLayout != null) {
				buttonLayout.removeView(quickButton);
			} else {
				Logger.error("panelMenus.removeQuick button Layout not found",
						null);
			}
		}

		final Button levelButton = (Button) view.findViewById(R.id.btnLevels);
		if (zone.getZone() == Zone.Main
				&& getApp().getModelConfigurator().getModel().hasLevels()) {
			viewList.addView(levelButton, flag);
			levelButton.setOnClickListener(new OnClickListener() {
				public void onClick(View v) {
					Intent intent = new Intent(AVRRemote.this,
							LevelActivity.class);
					startActivity(intent);
				}
			});
		} else {
			levelButton.setEnabled(false);
		}

		final Button extraButton = (Button) view.findViewById(R.id.btnExtras);
		viewList.addView(extraButton, flag);
		extraButton.setOnClickListener(new OnClickListener() {
			public void onClick(View v) {
				Intent intent = new Intent(AVRRemote.this, OptionActivity.class);
				startActivity(intent);
			}
		});

		return view;
	}

	public static void initVolumeButtons(Context ctx, ZoneState zone,
			final StatusFlag flag, final View view, ViewList viewList,
			final boolean small, AVRTheme avrTheme) {
		final VolumeDisplay volumeDisplay = AVRSettings.getVolumeDisplay(ctx);
		final Volume volume = zone.getState(Volume.class);
		final View btnMinus = (View) view.findViewById(R.id.btnVolDown);
		viewList.addView(btnMinus, flag);
		TouchButtonExtender.extend(btnMinus,
				ctx.getString(R.string.VolumeDown), new Runnable() {
					public void run() {
						volume.down();
					}
				});

		final View btnPlus = (View) view.findViewById(R.id.btnVolUp);
		viewList.addView(btnPlus, flag);
		TouchButtonExtender.extend(btnPlus, ctx.getString(R.string.VolumeUp),
				new Runnable() {
					public void run() {
						volume.up();
					}
				});

		final TextView lblVolume = (TextView) view
				.findViewById(R.id.textVolume);

		// Auf dem Hauptbildschirm steht der Wert auf einer eigenen dunklen
		// Flaeche, dort waere eine zum eigenen Bild gewaehlte dunkle
		// Schriftfarbe nicht zu lesen
		if (small) {
			avrTheme.setTextColor(lblVolume);
		}
		viewList.addView(lblVolume, flag);
		// Die Wippe unter den beiden Knoepfen, nur auf dem Hauptbildschirm
		final View panel = view.findViewById(R.id.panelVolume);
		if (panel != null) {
			viewList.addView(panel, flag);
		}
		zone.setListener(new IStateListener<Volume>() {
			public void changedState(Volume state) {
				final String text = state.getPrintableVolume(volumeDisplay,
						small);
				lblVolume.setText(small ? text : LabelledText.unitBelow(text));
				if (panel != null) {
					showVolumeBar(panel.getForeground(), state);
				}
			}
		}, Volume.class);
	}

	/** Nur Anzeige, kein Regler: ein falscher Griff waere sofort laut. */
	private static void showVolumeBar(Drawable bar, Volume volume) {
		bar.setAlpha(volume.isDefined() ? 255 : 0);
		bar.setLevel(Math.round(volume.getFraction() * 10000));
	}

	@Override
	protected void onDestroy() {
		super.onDestroy();
		getApp().clearReconfigureListener(zoneCheck);
	}

	/**
	 * Die Reiter entstehen in onCreate. Andere Zahl oder andere Namen - aus den
	 * Einstellungen, dem Umbenennen, der Einrichtung oder beim Wechsel des
	 * Receivers - brauchen deshalb einen neuen Aufbau.
	 *
	 * Nur im Vordergrund: verdeckt neu gebaut, nimmt diese Activity dem
	 * Bildschirm darueber die Listener weg und plant das Trennen der
	 * Verbindung. onResume() holt es nach.
	 */
	private void checkZones() {
		if (!showing) {
			return;
		}
		final List<String> names = new ArrayList<String>();
		final int zoneCount = getApp().getModelConfigurator().getZoneCount();
		for (int i = 0; i < zoneCount; i++) {
			names.add(String.valueOf(getApp().getRenameService().getZoneName(
					Zone.fromNumber(i))));
		}
		if (!names.equals(zoneNames) && !isFinishing()) {
			Logger.info("zones changed, " + zoneNames.size() + " -> "
					+ zoneCount);
			// Nicht sofort: aus dem Klick eines Dialogs heraus kaeme der
			// Neuaufbau vor dessen Dismiss-Meldung, und RestorableDialog
			// verwuerfe ihn nicht mehr.
			getWindow().getDecorView().removeCallbacks(rebuild);
			getWindow().getDecorView().post(rebuild);
		}
	}

	private void rebuild() {
		if (showing && !isFinishing() && !isDestroyed()) {
			recreate();
		}
	}

	@Override
	protected void onStop() {
		super.onStop();
		getApp().getConnector().removeListener(enableListener);
		getApp().getRenameService().save();
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		return optionsMenu.onCreateOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		return optionsMenu.onOptionsItemSelected(item);
	}

	@Override
	public boolean onKeyDown(int keyCode, KeyEvent event) {
		if (currentZoneState != null) {
			if (VolumeKeyHandler.handle(currentZoneState, keyCode, event)) {
				return true;
			}
		}
		return super.onKeyDown(keyCode, event);
	}

	@Override
	public String toString() {
		return "AVRRemote";
	}

	public ConfigurationAssistant getConfigurationAssistant() {
		return configurationAssistant;
	}

	private static final int[] ZONE_SCROLL_IDS = { R.id.zoneScroll1,
			R.id.zoneScroll2, R.id.zoneScroll3, R.id.zoneScroll4 };

	private final Runnable zoneCheck = this::checkZones;
	private final Runnable rebuild = this::rebuild;
	/** Die Reiter, wie sie gerade zu sehen sind. */
	private final List<String> zoneNames = new ArrayList<String>();
	private View[] zoneViews = new View[4];
	private ZoneState[] zoneStates;
	private NextTitleKey nextTitleKey;
	private VolumeDisplay volumeDisplay = VolumeDisplay.Relative;
	private ConnectionProgressMonitor connectionProgressMonitor;
	private ConfigurationAssistant configurationAssistant;
	private StatusAreaManager statusArea;
	private boolean showing;
	/** Die Berechtigungskette aus onCreate laeuft noch, siehe dort. */
	private boolean notificationRequestPending;
	/** Changelog wartet auf das Ende dieser Kette, siehe onCreate. */
	private boolean changeLogPending;
	/**
	 * Hat in diesem Prozess schon ein onCreate gefragt ? Siehe dort. Auch
	 * OnScreenDisplayActivity setzt es: liegt sie nach einem Entzug oben, wird
	 * sie wiederhergestellt und nicht diese hier. Hat sie zuerst gefragt,
	 * fragt diese hier beim Zurueckgehen nicht mehr nach der
	 * Benachrichtigung - erst beim naechsten Start ohne gespeicherten
	 * Zustand. Hingenommen.
	 */
	static boolean permissionsRequestedInProcess;
	private ViewList viewList;
	private TextDisplayHandler textDisplayHandler;
	private OptionsMenu optionsMenu;
	private IConnectionListener enableListener;
	// Achtung, kann "null" sein
	private ZoneState currentZoneState;
	private static final String CURRENT_TAB = "CURRENT_TAB";
	private static final String ZONE_NUMBER = "zoneNumber";
	private static final String NOTIFICATION_PENDING = "NOTIFICATION_PENDING";
	private static final String CHANGELOG_PENDING = "CHANGELOG_PENDING";

}