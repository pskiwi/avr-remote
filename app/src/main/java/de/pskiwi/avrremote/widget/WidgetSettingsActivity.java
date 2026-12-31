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
package de.pskiwi.avrremote.widget;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.Intent;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.AVRSettings;
import de.pskiwi.avrremote.EdgeToEdge;
import de.pskiwi.avrremote.LabelledText;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.RestorableDialog;
import de.pskiwi.avrremote.ScreenTitle;
import de.pskiwi.avrremote.core.RenameService.RenameResult;
import de.pskiwi.avrremote.core.Zone;
import de.pskiwi.avrremote.http.AVRHTTPClient;
import de.pskiwi.avrremote.http.AVRXMLInfo;
import de.pskiwi.avrremote.log.Logger;
import de.pskiwi.avrremote.models.ModelConfigurator;
import de.pskiwi.avrremote.widget.WidgetConfig.Key;

/**
 * Zone and keys of one widget. The launcher opens it when a widget is added, and
 * many of them also later, from the menu of the widget. Leaving it without
 * "Apply" changes nothing, a new widget is then not added.
 */
public final class WidgetSettingsActivity extends Activity {

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		widgetId = getIntent().getIntExtra(
				AppWidgetManager.EXTRA_APPWIDGET_ID,
				AppWidgetManager.INVALID_APPWIDGET_ID);
		if (!isOurs(widgetId)) {
			finish();
			return;
		}
		compact = WidgetRenderer.isCompact(AppWidgetManager.getInstance(this),
				widgetId);
		setResult(RESULT_CANCELED, createResult());
		setContentView(R.layout.widget_settings);
		EdgeToEdge.apply(this);
		ScreenTitle.init(findViewById(android.R.id.content),
				getString(R.string.WidgetSettings), this::finish);

		config = savedInstanceState == null ? WidgetConfig.load(this, widgetId)
				: restore(savedInstanceState);
		findViewById(R.id.btnWidgetZone).setOnClickListener(
				v -> RestorableDialog.show(this, RestorableDialog.WIDGET_ZONE,
						new Bundle()));
		for (int i = 0; i < KEY_IDS.length; i++) {
			final Bundle args = new Bundle();
			args.putInt(INDEX, i);
			findViewById(KEY_IDS[i]).setOnClickListener(
					v -> RestorableDialog.show(this,
							RestorableDialog.WIDGET_KEY, args));
		}
		findViewById(R.id.btnWidgetMusic).setOnClickListener(
				v -> RestorableDialog.show(this, RestorableDialog.WIDGET_MUSIC,
						new Bundle()));
		findViewById(R.id.btnWidgetMusicApp).setOnClickListener(
				v -> RestorableDialog.show(this,
						RestorableDialog.WIDGET_MUSIC_APP, new Bundle()));
		findViewById(R.id.btnWidgetDone).setOnClickListener(v -> done());
	}

	/** Exported, so anybody can call it with any id. */
	private boolean isOurs(int id) {
		final AppWidgetManager manager = AppWidgetManager.getInstance(this);
		final AppWidgetProviderInfo info = manager == null ? null : manager
				.getAppWidgetInfo(id);
		return info != null
				&& getPackageName().equals(info.provider.getPackageName());
	}

	@Override
	protected void onResume() {
		super.onResume();
		getApp().activityResumed(this);
		if (config != null) {
			getApp().getAvrTheme().setBackground(this);
			show();
			loadInputs();
		}
	}

	/**
	 * The names the receiver has for its inputs. Otherwise only the main screen
	 * reads them, and it may not have been open since the start.
	 */
	private void loadInputs() {
		final AVRApplication app = getApp();
		final ModelConfigurator configurator = app.getModelConfigurator();
		if (configurator.hasXMLInfo()
				|| !configurator.getConnectionConfig().isDefined()
				|| AVRSettings.isLocalNetworkBlocked(this)) {
			return;
		}
		final int receiver = configurator.getCurrentReceiver();
		final String ip = AVRSettings.getAVRIP(app, receiver);
		new Thread("LoadWidgetInputs") {
			@Override
			public void run() {
				try {
					final AVRXMLInfo info = new AVRHTTPClient(configurator)
							.readState(configurator);
					if (info.isDefined()) {
						configurator.setXMLInfol(info, receiver, ip);
						runOnUiThread(() -> {
							if (!isDestroyed()) {
								show();
							}
						});
					}
				} catch (Exception x) {
					// then the inputs of the model are offered
					Logger.error("widget: no input names", x);
				}
			}
		}.start();
	}

	@Override
	protected void onPause() {
		super.onPause();
		getApp().activityPaused(this);
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		if (config == null) {
			return;
		}
		outState.putInt(ZONE, config.zone.getZoneNumber());
		outState.putInt(MUSIC, WidgetConfig.toInt(config.music));
		outState.putString(MUSIC_APP, config.musicApp);
		for (int i = 0; i < config.keys.length; i++) {
			outState.putInt(MACRO + i, config.keys[i].macroNr);
			outState.putString(INPUT + i, config.keys[i].input);
			outState.putString(NAME + i, config.keys[i].name);
		}
	}

	private static WidgetConfig restore(Bundle state) {
		final Key[] keys = new Key[WidgetConfig.KEYS];
		for (int i = 0; i < keys.length; i++) {
			final int macro = state.getInt(MACRO + i);
			keys[i] = macro != 0 ? Key.ofMacro(macro) : Key.ofInput(
					state.getString(INPUT + i), state.getString(NAME + i));
		}
		return new WidgetConfig(Zone.fromNumber(state.getInt(ZONE)), keys)
				.withMusic(WidgetConfig.toMusic(state.getInt(MUSIC)))
				.withMusicApp(state.getString(MUSIC_APP));
	}

	private void show() {
		final Button zone = findViewById(R.id.btnWidgetZone);
		zone.setText(LabelledText.labelAbove(getString(R.string.WidgetZone),
				getController().getZoneName(config.zone)));
		// only one to choose, and it is chosen
		zone.setVisibility(getController().getZoneCount() > 1
				|| config.zone != Zone.Main ? View.VISIBLE : View.GONE);
		for (int i = 0; i < KEY_IDS.length; i++) {
			final Button key = findViewById(KEY_IDS[i]);
			key.setText(LabelledText.labelAbove(getKeyLabel(i),
					describe(config.keys[i])));
			key.setVisibility(compact && i > 0 ? View.GONE : View.VISIBLE);
		}
		final Button music = findViewById(R.id.btnWidgetMusic);
		final List<String> names = new ArrayList<String>();
		for (MediaKey key : config.music) {
			names.add(getString(key.shortName));
		}
		music.setText(LabelledText.labelAbove(getString(
				R.string.WidgetMusicKeys), names.isEmpty() ? getString(
				R.string.WidgetOff) : TextUtils.join(", ", names)));
		music.setVisibility(compact ? View.VISIBLE : View.GONE);
		final Button musicApp = findViewById(R.id.btnWidgetMusicApp);
		final MusicApp chosen = MusicApp.find(this, config.musicApp);
		musicApp.setText(LabelledText.labelAbove(getString(
				R.string.WidgetMusicApp), chosen == null ? getString(
				R.string.WidgetMusicAppAuto) : chosen.name));
		musicApp.setVisibility(hasMusicKey() ? View.VISIBLE : View.GONE);
		final FrameLayout preview = findViewById(R.id.widgetPreview);
		if (compact) {
			final ViewGroup.LayoutParams params = preview.getLayoutParams();
			params.width = getResources().getDimensionPixelSize(
					R.dimen.widget_preview_width);
			preview.setLayoutParams(params);
		}
		preview.removeAllViews();
		final View view = WidgetRenderer.create(this, widgetId,
				getController().getContent(config), compact ? WidgetSize
						.CompactTall : getLargePreviewSize()).apply(this, preview);
		disable(view);
		preview.addView(view);
	}

	/** The preview is as wide as the screen, less its margins. */
	private WidgetSize getLargePreviewSize() {
		return WidgetSize.find(false, getResources().getConfiguration()
				.screenWidthDp - 40, WidgetSize.LargeWide.minHeight);
	}

	private boolean hasMusicKey() {
		if (compact) {
			return !config.music.isEmpty() || config.keys[0].getMedia() != null;
		}
		return Arrays.stream(config.keys).anyMatch(
				key -> key.getMedia() != null);
	}

	/** A picture of the widget, its keys do nothing here. */
	private static void disable(View view) {
		view.setOnClickListener(null);
		view.setClickable(false);
		if (view instanceof ViewGroup) {
			final ViewGroup group = (ViewGroup) view;
			for (int i = 0; i < group.getChildCount(); i++) {
				disable(group.getChildAt(i));
			}
		}
	}

	private String describe(Key key) {
		final String name = getController().getName(key);
		if (key.getMedia() != null) {
			return getString(key.getMedia().name);
		}
		if (key.isInput()) {
			return name;
		}
		return "F" + key.macroNr + (name == null ? "" : ": " + name);
	}

	@Override
	protected Dialog onCreateDialog(int id, Bundle args) {
		if (config == null) {
			return null;
		}
		return id == RestorableDialog.WIDGET_ZONE ? createZoneDialog()
				: id == RestorableDialog.WIDGET_KEY ? createKeyDialog(args
						.getInt(INDEX))
						: id == RestorableDialog.WIDGET_MUSIC ? createMusicDialog()
								: id == RestorableDialog.WIDGET_MUSIC_APP ? createMusicAppDialog()
										: id == RestorableDialog.WIDGET_MUSIC_APP_MORE
												? createMoreMusicAppsDialog()
												: null;
	}

	/** Each one is applied at once, the preview behind it shows the result. */
	private Dialog createMusicDialog() {
		final MediaKey[] keys = MediaKey.values();
		final String[] names = new String[keys.length];
		final boolean[] chosen = new boolean[keys.length];
		for (int i = 0; i < keys.length; i++) {
			names[i] = getString(keys[i].name);
			chosen[i] = config.music.contains(keys[i]);
		}
		return RestorableDialog.createList(this, RestorableDialog.WIDGET_MUSIC,
				new AlertDialog.Builder(this).setMultiChoiceItems(names, chosen,
						(dialog, which, on) -> choose(config.withMusic(
								keys[which], on))),
				getString(R.string.WidgetMusicKeys));
	}

	/** The music apps and the chosen one, the others are one step further. */
	private Dialog createMusicAppDialog() {
		final List<MusicApp> apps = new ArrayList<MusicApp>();
		final List<MusicApp> all = MusicApp.getAll(this);
		for (MusicApp app : all) {
			if (isOffered(app)) {
				apps.add(app);
			}
		}
		final List<String> names = getNames(apps);
		names.add(0, getString(R.string.WidgetMusicAppAuto));
		if (apps.size() < all.size()) {
			names.add(getString(R.string.WidgetMusicAppMore));
		}
		return RestorableDialog.createList(this,
				RestorableDialog.WIDGET_MUSIC_APP,
				new AlertDialog.Builder(this).setItems(names
						.toArray(new String[0]), (dialog, which) -> {
					if (which > apps.size()) {
						RestorableDialog.show(this,
								RestorableDialog.WIDGET_MUSIC_APP_MORE,
								new Bundle());
					} else {
						choose(config.withMusicApp(which == 0 ? "" : apps.get(
								which - 1).receiver.getPackageName()));
					}
				}), getString(R.string.WidgetMusicApp));
	}

	private Dialog createMoreMusicAppsDialog() {
		final List<MusicApp> apps = MusicApp.getAll(this);
		apps.removeIf(this::isOffered);
		return RestorableDialog.createList(this,
				RestorableDialog.WIDGET_MUSIC_APP_MORE,
				new AlertDialog.Builder(this).setItems(getNames(apps).toArray(
						new String[0]), (dialog, which) -> choose(config
						.withMusicApp(apps.get(which).receiver
								.getPackageName()))),
				getString(R.string.WidgetMusicApp));
	}

	private boolean isOffered(MusicApp app) {
		return app.receiver.getPackageName().equals(config.musicApp)
				|| app.isMusic(this);
	}

	private static List<String> getNames(List<MusicApp> apps) {
		final List<String> ret = new ArrayList<String>();
		for (MusicApp app : apps) {
			ret.add(app.name);
		}
		return ret;
	}

	private Dialog createZoneDialog() {
		final String[] names = new String[getController().getZoneCount()];
		for (int i = 0; i < names.length; i++) {
			names[i] = getController().getZoneName(Zone.fromNumber(i));
		}
		return RestorableDialog.createList(this, RestorableDialog.WIDGET_ZONE,
				new AlertDialog.Builder(this).setItems(names,
						(dialog, which) -> choose(config.withZone(Zone
								.fromNumber(which)))),
				getString(R.string.WidgetZone));
	}

	private Dialog createKeyDialog(int index) {
		final List<Key> keys = new ArrayList<Key>();
		for (int nr = 1; nr <= WidgetConfig.KEYS; nr++) {
			keys.add(Key.ofMacro(nr));
		}
		for (MediaKey key : MediaKey.values()) {
			keys.add(Key.ofMedia(key));
		}
		for (RenameResult input : getController().getInputs()) {
			keys.add(Key.ofInput(input.getKey(), input.getValue()));
		}
		final String[] names = new String[keys.size()];
		for (int i = 0; i < names.length; i++) {
			names[i] = describe(keys.get(i));
		}
		return RestorableDialog.createList(this, RestorableDialog.WIDGET_KEY,
				new AlertDialog.Builder(this).setItems(names,
						(dialog, which) -> choose(config.withKey(index,
								keys.get(which)))),
				getKeyLabel(index));
	}

	private String getKeyLabel(int index) {
		return compact ? getString(R.string.WidgetOnlyKey) : getString(
				R.string.WidgetKey, index + 1);
	}

	private void choose(WidgetConfig newConfig) {
		config = newConfig;
		show();
	}

	private void done() {
		config.save(this, widgetId);
		// the system draws a new widget only without a screen like this one
		getController().refreshNow(true);
		setResult(RESULT_OK, createResult());
		finish();
	}

	private Intent createResult() {
		return new Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID,
				widgetId);
	}

	private AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	private WidgetController getController() {
		return getApp().getWidgetController();
	}

	private int widgetId;
	/** the small one with a single key */
	private boolean compact;
	/** null if it was called for a widget that is not ours */
	private WidgetConfig config;

	private static final int[] KEY_IDS = { R.id.btnWidgetKey1,
			R.id.btnWidgetKey2, R.id.btnWidgetKey3 };
	static final String INDEX = "index";
	private static final String ZONE = "zone";
	private static final String MUSIC = "music";
	private static final String MUSIC_APP = "musicApp";
	private static final String MACRO = "macro";
	private static final String INPUT = "input";
	private static final String NAME = "name";
}
