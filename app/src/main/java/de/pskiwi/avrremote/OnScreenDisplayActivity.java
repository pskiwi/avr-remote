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

import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

import android.app.Dialog;
import android.app.ListActivity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.Menu;
import android.view.MenuItem;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.View.OnLongClickListener;
import android.widget.Button;
import android.widget.ListView;
import de.pskiwi.avrremote.EnableManager.StatusFlag;
import de.pskiwi.avrremote.EnableManager.ViewList;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.display.DisplayManager;
import de.pskiwi.avrremote.core.display.DisplayManager.DisplayType;
import de.pskiwi.avrremote.core.display.IDisplay;
import de.pskiwi.avrremote.core.display.IStatusComponentHandler;
import de.pskiwi.avrremote.core.display.IDisplay.Operations;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.menu.OptionsMenu;

public final class OnScreenDisplayActivity extends ListActivity {

	private AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	private void attach(int id, boolean supported, final Runnable r) {
		final View view = (View) findViewById(id);
		if (view != null) {
			if (supported) {
				viewList.addView(view, statusFlag);
				view.setOnClickListener(new OnClickListener() {
					public void onClick(View v) {
						r.run();
					}
				});
			} else {
				view.setEnabled(supported);
			}
		}
	}

	private void attachLongPress(int id, boolean supported, final Runnable r) {
		final View view = (View) findViewById(id);
		if (view != null) {
			if (supported) {
				view.setOnLongClickListener(new OnLongClickListener() {
					public boolean onLongClick(View v) {
						r.run();
						return true;
					}
				});
			}
		}
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);

		final ScreenInfo screenInfo = new ScreenInfo(this);
		Logger.info("create OSD " + screenInfo.toString());

		optionsMenu = new OptionsMenu(this, getApp().getModelConfigurator());
		viewList = getApp().getEnableManager().createViewList();

		Bundle extras = getIntent().getExtras();
		if (extras != null) {
			zone = Zone.fromId(extras.getString(Zone.INTENT_KEY));

		}
		if (zone == null) {
			if (savedInstanceState != null) {
				zone = Zone.fromId(savedInstanceState
						.getString(Zone.INTENT_KEY));
			}
			Logger.info("Zone from bundle:" + zone);
			if (zone == null) {
				zone = Zone.Main;
			}
		}

		statusFlag = getApp().getModelConfigurator().getModel()
				.translateZoneFlag(zone.getFlag());

		viewList.addView(getListView(), statusFlag);

		Logger.info("start ListView for " + zone);

		zoneState = getApp().getAvrState().getZone(zone);

		DisplayManager displayManager = getApp().getDisplayManager();
		displayManager.clearAllListener();
		displayType = displayManager.getCurrentType(zone);
		if (displayType == null && savedInstanceState != null) {
			// Folding turns the screen off, and ten seconds later the connection
			// is closed and the input forgotten. Recreated before the receiver has
			// answered again, this screen would get the null display and keep it:
			// every key dead and an open search gone.
			final String saved = savedInstanceState.getString(DISPLAY_TYPE);
			if (saved != null) {
				displayType = DisplayType.valueOf(saved);
			}
		}
		final IDisplay screen = displayManager.getDisplay(displayType);
		Logger.info("start screen" + screen);
		screen.setActiveZoneState(zoneState);
		setContentView(screen.getLayoutResource());
		EdgeToEdge.apply(this);
		// Ein Entzug in den Einstellungen beendet den Prozess, und liegt diese
		// Activity oben, stellt der Weg zurueck ueber die zuletzt benutzten
		// Apps sie wieder her statt AVRRemote - ohne die Frage liefe dann
		// jeder Socket in den Timeout, und der Assistent, der das erklaert,
		// lebt in AVRRemote. Dasselbe Merkmal wie dort, damit pro Prozess nur
		// einmal gefragt wird und keine Drehung eine zweite Anfrage neben den
		// offenen Dialog stellt. Die Antwort kommt in onRequestPermissionsResult.
		if (!AVRRemote.permissionsRequestedInProcess) {
			AVRRemote.permissionsRequestedInProcess = true;
			AVRSettings.requestLocalNetworkPermission(this);
		}

		screen.extendView(this, new IStatusComponentHandler() {
			public void addView(View v, AtomicBoolean enable) {
				viewList.addView(v, statusFlag, enable);
			}
			
			public void addView(View v) {
				viewList.addView(v, statusFlag);
			}
		});

		listAdapter = new ScreenListAdapter(this, screen, new ITitleListener() {
			public void titleChanged(String title) {
				viewUp.setText(title);
			}

			public void infoChanged(String title) {
				viewDown.setText(title);
			}
		}, getApp().getAvrTheme());
		setListAdapter(listAdapter);

		screenMenu = screen.createMenu(this, zone);
		Set<Operations> ops = screen.getSupportedOperations();

		// Nicht über attach(): der Weg zurück muss auch ohne Verbindung gehen.
		findViewById(R.id.btnClose).setOnClickListener(new OnClickListener() {
			public void onClick(View v) {
				showMainView();
			}
		});

		attach(R.id.btnBack, ops.contains(Operations.Return), new Runnable() {
			public void run() {
				screen.returnLevel();
			}
		});
		attach(R.id.btnUp, ops.contains(Operations.Up), new Runnable() {
			public void run() {
				screen.pageUp();
			}
		});
		attach(R.id.btnPlay, ops.contains(Operations.Play), new Runnable() {
			public void run() {
				screen.play();
			}
		});

		viewUp = (Button) findViewById(R.id.btnUp);
		viewDown = (Button) findViewById(R.id.btnDown);
		Drawable pgUp = getResources().getDrawable(R.drawable.page_up);
		Drawable pgDown = getResources().getDrawable(R.drawable.page_down);
		viewUp.setCompoundDrawablesWithIntrinsicBounds(pgUp, null, pgUp, null);
		viewDown.setCompoundDrawablesWithIntrinsicBounds(pgDown, null, pgDown,
				null);

		attach(R.id.btnHome, ops.contains(Operations.Home), new Runnable() {
			public void run() {
				screen.home();
			}
		});
		attach(R.id.btnDown, ops.contains(Operations.Down), new Runnable() {
			public void run() {
				screen.pageDown();
			}
		});

		attach(R.id.btnPrev, ops.contains(Operations.SkipMinus),
				new Runnable() {
					public void run() {
						screen.skipMinus();
					}
				});

		attach(R.id.btnPause, ops.contains(Operations.Pause), new Runnable() {
			public void run() {
				screen.pause();
			}
		});

		attach(R.id.btnStop, ops.contains(Operations.Stop), new Runnable() {
			public void run() {
				screen.stop();
			}
		});

		attach(R.id.btnNext, ops.contains(Operations.SkipPlus), new Runnable() {
			public void run() {
				screen.skipPlus();
			}
		});

		attach(R.id.btnMenu, ops.contains(Operations.Menu), new Runnable() {
			public void run() {
				screenMenu.showMenu(false);
			}
		});

		attachLongPress(R.id.btnMenu, ops.contains(Operations.ExtraMenu),
				new Runnable() {
					public void run() {
						screenMenu.showExtraMenu();
					}
				});

		attach(R.id.btnSearch, ops.contains(Operations.Search), new Runnable() {
			public void run() {
				screenMenu.doSearch();
			}
		});

		attachLongPress(R.id.btnSearch, ops.contains(Operations.Search),
				new Runnable() {
					public void run() {
						screenMenu.doClassicSearch();
					}
				});
	}

	/**
	 * Zurück zur Hauptansicht. Home und der Pfeil daneben bewegen nur die
	 * Anzeige des Receivers. Ein finish() allein genügt nicht: die
	 * Benachrichtigung öffnet diese Activity auch direkt (StatusbarManager),
	 * dann liegt womöglich keine AVRRemote darunter.
	 */
	private void showMainView() {
		startActivity(new Intent(this, AVRRemote.class)
				.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
						| Intent.FLAG_ACTIVITY_SINGLE_TOP));
		finish();
	}

	@Override
	protected Dialog onCreateDialog(int id, Bundle args) {
		final Dialog dialog = optionsMenu.createDialog(id);
		return dialog != null ? dialog : screenMenu.createDialog(id, args);
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		if (zone != null) {
			outState.putString(Zone.INTENT_KEY, zone.getId());
		}
		if (displayType != null) {
			outState.putString(DISPLAY_TYPE, displayType.name());
		}
	}

	@Override
	protected void onResume() {
		super.onResume();
		getApp().activityResumed(this);
		getApp().getEnableManager().setClassListener(viewList);
		final StatusFlag flag = getApp().getModelConfigurator().getModel()
				.translateZoneFlag(zone.getFlag());
		AVRRemote.initVolumeButtons(this, zoneState, flag,
				findViewById(R.id.OSDView), viewList, true, getApp()
						.getAvrTheme());
		getApp().getStatusbarManager().setCurrentIntent(
				OnScreenDisplayActivity.class);
		getApp().getAvrTheme().setBackground(this);
	}

	@Override
	protected void onPause() {
		super.onPause();
		getApp().activityPaused(this);
		optionsMenu.contextPaused();
	}

	@Override
	public boolean onKeyDown(int keyCode, KeyEvent event) {
		if (screenMenu.handleKey(zoneState, keyCode, event)) {
			return true;
		}
		return super.onKeyDown(keyCode, event);
	}

	@Override
	protected void onListItemClick(ListView l, View v, int position, long id) {
		Logger.info("clicked " + position);
		listAdapter.clicked(position);
	}

	@Override
	public boolean onCreateOptionsMenu(Menu menu) {
		return optionsMenu.onCreateOptionsMenu(menu);
	}

	@Override
	public boolean onOptionsItemSelected(MenuItem item) {
		return optionsMenu.onOptionsItemSelected(item);
	}

	/**
	 * Der Suchlauf im Optionsmenue fragt nach ACCESS_LOCAL_NETWORK, also kommt
	 * die Antwort auch hier heraus - und AVRSettings muss sie erfahren, sonst
	 * merkt sich niemand eine Ablehnung und der naechste Suchlauf fragt
	 * wieder, ohne dass noch ein Dialog aufginge.
	 */
	@Override
	public void onRequestPermissionsResult(int requestCode,
			String[] permissions, int[] grantResults) {
		super.onRequestPermissionsResult(requestCode, permissions, grantResults);
		if (requestCode == AVRSettings.REQUEST_ACCESS_LOCAL_NETWORK) {
			AVRSettings.localNetworkPermissionResult(this, grantResults);
			// wie in AVRRemote: der laufende Loop hat ohne die Permission ins
			// Leere gewaehlt, und sein Backoff steht womoeglich schon auf 16 s.
			// Den Neuaufbau macht das folgende onResume, hier nur vormerken.
			if (grantResults.length > 0
					&& grantResults[0] == PackageManager.PERMISSION_GRANTED) {
				getApp().getActiveHandler().distrustConnection();
			}
		}
	}

	@Override
	public String toString() {
		return "ListScreenActivity " + zone;
	}

	private static final String DISPLAY_TYPE = "DISPLAY_TYPE";

	private DisplayType displayType;
	private Button viewUp;
	private Button viewDown;
	private ScreenListAdapter listAdapter;
	private IScreenMenu screenMenu;
	private ZoneState zoneState;
	private ViewList viewList;
	private Zone zone;
	private OptionsMenu optionsMenu;
	private StatusFlag statusFlag;

}
