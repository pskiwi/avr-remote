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
import android.app.AlertDialog.Builder;
import android.app.Dialog;
import android.app.SearchManager;
import android.content.DialogInterface;
import android.content.Intent;
import android.os.Bundle;
import android.text.Editable;
import android.view.KeyEvent;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup.LayoutParams;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Spinner;
import android.widget.TableLayout;
import android.widget.TableRow;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.ZoneState.InputSelect;
import de.pskiwi.avrremote.core.display.NetDisplay;
import de.pskiwi.avrremote.core.display.NetDisplay.TrackInfo;
import de.pskiwi.avrremote.http.AVRHTTPClient;
import de.pskiwi.avrremote.http.AVRHTTPClient.SearchInputType;
import de.pskiwi.avrremote.http.AVRHTTPClient.SearchType;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.log.Privacy;
import de.pskiwi.avrremote.models.ModelConfigurator;

public final class ScreenMenu implements IScreenMenu {

	public ScreenMenu(Activity activity, NetDisplay screen,
			ModelConfigurator configurator, Zone zone) {
		this.activity = activity;
		this.screen = screen;
		this.configurator = configurator;
		this.zone = zone;
	}

	public void doSearch() {
		final AVRApplication application = (AVRApplication) activity
				.getApplication();
		final InputSelect state = application.getAvrState().getState(zone,
				InputSelect.class);
		final String selected = state.getSelected();
		final SearchInputType inputType = SearchInputType.fromString(selected);
		
		Logger.info("doSearch [" + selected + "] input:" + inputType + " "
				+ inputType);
		if (inputType != SearchInputType.None) {
			doSearch(inputType);
		} else {
			RestorableDialog.show(activity, RestorableDialog.JUMP_TO,
					new Bundle());
		}
	}

	private Dialog createKeySearchDialog() {
		final TableLayout layout = new TableLayout(activity);
		layout.setStretchAllColumns(true);
		layout.setLayoutParams(new LayoutParams(LayoutParams.FILL_PARENT,
				LayoutParams.FILL_PARENT));
		int i = 0;
		while (i < KEYBOARD.length) {
			final TableRow innerLayout = new TableRow(activity);
			layout.addView(innerLayout);
			final int colums = 5;
			for (int j = 0; j < colums; j++) {
				if (i >= KEYBOARD.length) {
					break;
				}
				final String ch = Character.toString(KEYBOARD[i]);
				final Button button = new Button(activity);
				button.setText(ch);
				button.setAllCaps(false);
				Logger.setLocation("doKeySearch-1");
				button.setOnClickListener(new OnClickListener() {
					public void onClick(View v) {
						Logger.setLocation("doKeySearch-2");
						screen.search(ch);
						Logger.setLocation("doKeySearch-3");
						// nicht dismissDialog(): das wirft beim zweiten von zwei
						// schnellen Tipps
						activity.removeDialog(RestorableDialog.JUMP_TO);
					}
				});
				button.setMinWidth(0);
				button.setMinimumWidth(0);
				innerLayout.addView(button);
				i++;
			}
		}
		final ScrollView scroll = new ScrollView(activity);
		scroll.addView(layout);
		final Builder builder = new AlertDialog.Builder(activity)
				.setTitle(R.string.JumpTo)
				.setView(DialogContent.inset(scroll))
				.setNegativeButton(R.string.Cancel,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int whichButton) {
							}
						});

		return RestorableDialog.createQuestion(activity,
				RestorableDialog.JUMP_TO, builder);
	}

	private void doSearch(final SearchInputType type) {
		final Bundle args = new Bundle();
		args.putString(INPUT_TYPE, type.name());
		RestorableDialog.show(activity, RestorableDialog.SEARCH, args);
	}

	@Override
	public Dialog createDialog(int id, Bundle args) {
		switch (id) {
		case RestorableDialog.SEARCH:
			return createSearchDialog(SearchInputType.valueOf(args
					.getString(INPUT_TYPE)));
		case RestorableDialog.CLASSIC_SEARCH:
			return createClassicSearchDialog();
		case RestorableDialog.JUMP_TO:
			return createKeySearchDialog();
		case RestorableDialog.DISPLAY_MENU:
			return createMenu(args.getBoolean(EXTENDED));
		case RestorableDialog.DISPLAY_EXTRA_MENU:
			return createExtraMenu();
		default:
			return null;
		}
	}

	private Dialog createSearchDialog(final SearchInputType type) {
		final LinearLayout layout = new LinearLayout(activity);
		layout.setOrientation(LinearLayout.VERTICAL);
		final Spinner spinner;
		if (type.supportsType()) {
			spinner = new Spinner(activity);
			spinner.setId(R.id.dialogSpinner);
			final ArrayAdapter<CharSequence> adapter = ArrayAdapter
					.createFromResource(activity, R.array.searchType,
							android.R.layout.simple_spinner_item);
			adapter.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
			spinner.setAdapter(adapter);
			layout.addView(spinner);
		} else {
			spinner = null;
		}
		final EditText input = new EditText(activity);
		input.setId(R.id.dialogInput);
		layout.addView(input);

		return RestorableDialog.create(activity, RestorableDialog.SEARCH,
				new AlertDialog.Builder(activity)
				.setTitle(R.string.Search)
				.setView(DialogContent.inset(layout))
				.setPositiveButton(R.string.OK,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int whichButton) {
								Editable value = input.getText();
								// die Eintraege sind uebersetzt, die Reihenfolge ist die von SearchType
								final SearchType searchType = spinner != null ? SearchType
										.fromPosition(spinner
												.getSelectedItemPosition())
										: SearchType.None;
								search(type, searchType, value.toString());
							}
						})
				.setNegativeButton(R.string.Cancel,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int whichButton) {
								// Do nothing.
							}
						}));

	}

	protected void search(final SearchInputType inputType,
			final SearchType type, final String text) {
		Thread thread = new Thread("Search") {
			@Override
			public void run() {
				Logger.info("Search :" + inputType + "/" + type + " ["
						+ Privacy.get().text(text) + "]");
				try {
					new AVRHTTPClient(configurator).doSearch(inputType, type,
							text);
				} catch (Exception e) {
					Logger.error("Search [" + inputType + "/" + type
							+ "] text: [" + Privacy.get().text(text)
							+ "] failed", e);
				}

			};
		};
		thread.start();
	}

	public void doClassicSearch() {
		RestorableDialog.show(activity, RestorableDialog.CLASSIC_SEARCH,
				new Bundle());
	}

	private Dialog createClassicSearchDialog() {
		final EditText input = new EditText(activity);
		input.setId(R.id.dialogInput);
		return RestorableDialog.create(activity,
				RestorableDialog.CLASSIC_SEARCH, new AlertDialog.Builder(activity)
				.setTitle(R.string.Search)
				.setView(DialogContent.inset(input))
				.setPositiveButton(R.string.OK,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int whichButton) {
								Editable value = input.getText();
								screen.search(value.toString());
							}
						})
				.setNegativeButton(R.string.Cancel,
						new DialogInterface.OnClickListener() {
							public void onClick(DialogInterface dialog,
									int whichButton) {
								// Do nothing.
							}
						}));
	}

	public void showExtraMenu() {
		if (!AVRSettings.isDevelopMode(activity)) {
			return;
		}
		RestorableDialog.show(activity, RestorableDialog.DISPLAY_EXTRA_MENU,
				new Bundle());
	}

	private Dialog createExtraMenu() {
		final MenuBuilder extras = new MenuBuilder(activity, activity.getString(R.string.Options));

		extras.add("Menu on", new Runnable() {
			public void run() {
				screen.menu(true);
			}
		});

		extras.add("Menu off", new Runnable() {
			public void run() {
				screen.menu(false);
			}
		});

		extras.add("Source on", new Runnable() {
			public void run() {
				screen.menuSourceSelect(true);
			}
		});
		extras.add("Source off", new Runnable() {
			public void run() {
				screen.menuSourceSelect(false);
			}
		});
		extras.add("Favourite on", new Runnable() {
			public void run() {
				screen.menuFavourite(true);
			}
		});
		extras.add("Favourite off", new Runnable() {
			public void run() {
				screen.menuFavourite(false);
			}
		});

		return extras.create(RestorableDialog.DISPLAY_EXTRA_MENU);
	}

	public void showMenu(boolean longMenu) {
		final Bundle args = new Bundle();
		args.putBoolean(EXTENDED, longMenu);
		RestorableDialog.show(activity, RestorableDialog.DISPLAY_MENU, args);
	}

	private Dialog createMenu(boolean longMenu) {
		final MenuBuilder extras = new MenuBuilder(activity, activity.getString(R.string.Options));
		if (longMenu) {
			extras.add(activity.getString(R.string.MenuPlay), new Runnable() {
				public void run() {
					screen.play();
				}
			});

			extras.add(activity.getString(R.string.MenuPause), new Runnable() {
				public void run() {
					screen.pause();
				}
			});

			extras.add(activity.getString(R.string.MenuStop), new Runnable() {
				public void run() {
					screen.stop();
				}
			});

			extras.add(activity.getString(R.string.Search), new Runnable() {
				public void run() {
					doSearch();
				}
			});
		}

		final TrackInfo currentTrackInfo = screen.getCurrentTrackInfo();
		if (currentTrackInfo != null && currentTrackInfo.isDefined()) {
			extras.add(activity.getString(R.string.MusicSearch,
					currentTrackInfo.getTrack()),
					new Runnable() {
						public void run() {
							screen.musicSearch(activity);
						}
					});
			if (currentTrackInfo.getStation().length() > 0) {
				extras.add(activity.getString(R.string.StationSearch,
						currentTrackInfo.getStation()), new Runnable() {
					public void run() {
						Intent search = new Intent(Intent.ACTION_WEB_SEARCH);
						search.putExtra(SearchManager.QUERY,
								currentTrackInfo.getStation());
						activity.startActivity(search);
					}
				});
			}
		}

		extras.add(activity.getString(R.string.RepeatOne), new Runnable() {

			public void run() {
				screen.repeatOne();
			}
		});
		extras.add(activity.getString(R.string.RepeatAll), new Runnable() {

			public void run() {
				screen.repeatAll();
			}
		});
		extras.add(activity.getString(R.string.RepeatOff), new Runnable() {

			public void run() {
				screen.repeatOff();
			}
		});
		extras.add(activity.getString(R.string.RandomOn), new Runnable() {

			public void run() {
				screen.randomOn();
			}
		});
		extras.add(activity.getString(R.string.RandomOff), new Runnable() {

			public void run() {
				screen.randomOff();
			}
		});

		if (longMenu) {
			extras.add(activity.getString(R.string.SkipPlus), new Runnable() {

				public void run() {
					screen.skipPlus();
				}
			});
			extras.add(activity.getString(R.string.SkipMinus), new Runnable() {

				public void run() {
					screen.skipMinus();
				}
			});
		}

		return extras.create(RestorableDialog.DISPLAY_MENU);
	}

	public boolean handleKey(ZoneState zoneState, int keyCode, KeyEvent event) {
		Logger.info("ScreenMenu:keycode [" + keyCode + "]");

		if (VolumeKeyHandler.handle(zoneState, keyCode, event)) {
			return true;
		}
		// Nach Buchstaben direkt suchen
		if (keyCode >= KeyEvent.KEYCODE_A && keyCode <= KeyEvent.KEYCODE_Z) {
			screen.search("" + (char) ('A' + (keyCode - KeyEvent.KEYCODE_A)));
			return true;
		}
		switch (keyCode) {
		case KeyEvent.KEYCODE_SEARCH:
			doSearch();
			break;
		case KeyEvent.KEYCODE_DPAD_UP:
			screen.up();
			break;
		case KeyEvent.KEYCODE_DPAD_DOWN:
			screen.down();
			break;
		case KeyEvent.KEYCODE_DPAD_LEFT:
			screen.left();
			break;
		case KeyEvent.KEYCODE_DPAD_RIGHT:
			screen.right();
			break;
		case KeyEvent.KEYCODE_DPAD_CENTER:
			screen.enter();
			break;
		default:
			return false;
		}
		return true;
	}

	private static final String INPUT_TYPE = "INPUT_TYPE";
	private static final String EXTENDED = "EXTENDED";

	private final Zone zone;
	private final ModelConfigurator configurator;
	private final NetDisplay screen;
	private final Activity activity;
	private final static char[] KEYBOARD = "0123456789ABCDEFGHIJKLMNOPQRSTUVWXYZ"
			.toCharArray();
}
