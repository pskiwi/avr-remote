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

import android.os.Build;
import java.util.ArrayList;
import org.robolectric.shadows.ShadowPackageManager;
import android.view.KeyEvent;
import android.media.AudioManager;
import android.content.IntentFilter;
import android.content.pm.PackageInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.ActivityInfo;
import java.util.stream.Collectors;
import java.util.List;
import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotNull;
import static org.junit.Assert.assertNull;
import static org.junit.Assert.assertTrue;

import java.util.Arrays;
import java.util.EnumSet;

import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.Shadows;
import org.robolectric.android.controller.ActivityController;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowAppWidgetManager;
import org.robolectric.shadows.ShadowLooper;

import android.app.Activity;
import android.app.AlertDialog;
import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProviderInfo;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.preference.PreferenceManager;
import android.view.View;
import android.widget.ListView;
import android.widget.TextView;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.RestorableDialog;
import de.pskiwi.avrremote.core.RenameService.RenameCategory;
import de.pskiwi.avrremote.core.Zone;

/** Choosing zone and keys of a widget, and what is stored of it. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = { 24, 35 }, qualifiers = "en-rGB")
public final class WidgetSettingsTest {

	private final AVRApplication app = (AVRApplication) RuntimeEnvironment
			.getApplication();
	private int widgetId;

	@Before
	public void setUp() {
		PreferenceManager.getDefaultSharedPreferences(app).edit()
				.putString("AVRModel", "AVR-3310").commit();
		app.getModelConfigurator().update();
		app.getAvrState().setActiveZoneCount(
				app.getModelConfigurator().getZoneCount());
		widgetId = addWidget(app);
	}

	/** Bound to our provider like by a launcher. */
	public static int addWidget(Context ctx) {
		return addWidget(ctx, WidgetProvider.class);
	}

	private static int addWidget(Context ctx,
			Class<? extends WidgetProvider> provider) {
		final ShadowAppWidgetManager manager = Shadows
				.shadowOf(AppWidgetManager.getInstance(ctx));
		final int id = manager.createWidget(provider,
				R.layout.widget_large);
		final AppWidgetProviderInfo info = new AppWidgetProviderInfo();
		info.provider = new ComponentName(ctx, provider);
		manager.addBoundWidget(id, info);
		return id;
	}

	@Test
	public void withoutAChoiceItIsTheMainZoneAndTheMacros() {
		final WidgetConfig config = WidgetConfig.load(app, widgetId);
		assertEquals(Zone.Main, config.zone);
		assertEquals(1, config.keys[0].macroNr);
		assertEquals(3, config.keys[2].macroNr);
	}

	@Test
	public void appliesAndStoresTheChoice() {
		final ActivityController<WidgetSettingsActivity> controller = open(widgetId);
		choose(controller.get(), R.id.btnWidgetZone, "Zone 2");
		choose(controller.get(), R.id.btnWidgetKey1, "TUNER");
		choose(controller.get(), R.id.btnWidgetKey2, "F3");
		assertTrue(text(controller.get(), R.id.btnWidgetZone).endsWith(
				"Zone 2"));
		assertEquals("the preview", "TUNER",
				text(controller.get(), R.id.widgetKey1));
		assertEquals("not before Apply", Zone.Main,
				WidgetConfig.load(app, widgetId).zone);

		// turned, folded
		controller.recreate();
		assertEquals("TUNER", text(controller.get(), R.id.widgetKey1));
		controller.get().findViewById(R.id.btnWidgetDone).performClick();

		assertTrue(controller.get().isFinishing());
		assertEquals(Activity.RESULT_OK, Shadows.shadowOf(controller.get())
				.getResultCode());
		assertEquals(widgetId, Shadows.shadowOf(controller.get())
				.getResultIntent().getIntExtra(
						AppWidgetManager.EXTRA_APPWIDGET_ID, 0));
		final WidgetConfig config = WidgetConfig.load(app, widgetId);
		assertEquals(Zone.Z2, config.zone);
		assertEquals("TUNER", config.keys[0].input);
		assertEquals(3, config.keys[1].macroNr);
		assertEquals(3, config.keys[2].macroNr);
		assertEquals(Arrays.asList("TUNER", "F3", "F3"), app
				.getWidgetController().getShown(widgetId).keys);
		assertEquals("Zone 2",
				app.getWidgetController().getShown(widgetId).zoneName);
	}

	@Test
	public void theSmallWidgetOffersOneKey() {
		final int small = addWidget(app, SmallWidgetProvider.class);
		final ActivityController<WidgetSettingsActivity> controller = open(small);
		final Activity activity = controller.get();
		assertEquals(View.VISIBLE, activity.findViewById(R.id.btnWidgetKey1)
				.getVisibility());
		assertEquals(View.GONE, activity.findViewById(R.id.btnWidgetKey2)
				.getVisibility());
		assertNull(activity.findViewById(R.id.widgetKey2));
		choose(controller.get(), R.id.btnWidgetZone, "Zone 2");
		choose(controller.get(), R.id.btnWidgetKey1, "TUNER");
		assertEquals("only the next title at first", View.VISIBLE, activity
				.findViewById(R.id.widgetMusicKey).getVisibility());
		choose(controller.get(), R.id.btnWidgetMusic, app
				.getString(R.string.WidgetPlayPause));
		assertNotNull(activity.findViewById(R.id.widgetPlayPause));
		choose(controller.get(), R.id.btnWidgetMusic, app
				.getString(R.string.WidgetNextTitle));
		assertNull("the preview", activity.findViewById(R.id.widgetPlayPause));
		assertTrue(text(controller.get(), R.id.btnWidgetMusic).endsWith(app
				.getString(R.string.WidgetPause)));
		controller.recreate();
		controller.get().findViewById(R.id.btnWidgetDone).performClick();
		assertEquals(EnumSet.of(MediaKey.PlayPause), WidgetConfig.load(app,
				small).music);
		assertEquals(EnumSet.of(MediaKey.Next), WidgetConfig.load(app,
				widgetId).music);

		assertEquals("drawn like the others", "TUNER", app
				.getWidgetController().getShown(small).keys.get(0));
		assertEquals(Zone.Main, app.getWidgetController().getShown(widgetId).zone);
	}

	@Test
	public void theNextTitleCanBeChosen() {
		final ActivityController<WidgetSettingsActivity> controller = open(widgetId);
		choose(controller.get(), R.id.btnWidgetKey1, app
				.getString(R.string.WidgetNextTitle));
		controller.recreate();
		controller.get().findViewById(R.id.btnWidgetDone).performClick();
		assertEquals(MediaKey.Next, WidgetConfig.load(app, widgetId).keys[0]
				.getMedia());
		final WidgetContent shown = app.getWidgetController().getShown(widgetId);
		assertEquals(app.getString(R.string.WidgetNext), shown.keys.get(0));
		assertEquals(Arrays.asList(MediaKey.Next, null, null), shown.mediaKeys);
	}

	@Test
	public void theMusicKeysGoToTheChosenApp() {
		addMusicApp("com.example.player", "Player", true);
		addMusicApp("com.example.hidden", "Hidden", false);
		final ActivityController<WidgetSettingsActivity> controller = open(widgetId);
		assertEquals("no music key yet", View.GONE, controller.get()
				.findViewById(R.id.btnWidgetMusicApp).getVisibility());
		choose(controller.get(), R.id.btnWidgetKey1, app
				.getString(R.string.WidgetNextTitle));
		assertEquals(View.VISIBLE, controller.get().findViewById(
				R.id.btnWidgetMusicApp).getVisibility());
		assertEquals("only what accepts it from us", Arrays.asList("Player"),
				MusicApp.getAll(app).stream().map(a -> a.name).collect(
						Collectors.toList()));
		chooseOther(controller.get(), "Player");
		controller.recreate();
		assertTrue(text(controller.get(), R.id.btnWidgetMusicApp).endsWith(
				"Player"));
		controller.get().findViewById(R.id.btnWidgetDone).performClick();

		tapNext(widgetId);
		assertEquals("not left to Android", 0, getSystemKeys());
		final List<Intent> sent = getSentKeys();
		assertEquals(2, sent.size());
		for (int i = 0; i < 2; i++) {
			assertEquals(new ComponentName("com.example.player",
					"com.example.player.Receiver"), sent.get(i).getComponent());
			final KeyEvent event = sent.get(i).getParcelableExtra(
					Intent.EXTRA_KEY_EVENT);
			assertEquals(KeyEvent.KEYCODE_MEDIA_NEXT, event.getKeyCode());
			assertEquals(i == 0 ? KeyEvent.ACTION_DOWN : KeyEvent.ACTION_UP,
					event.getAction());
		}

		tapNext(addWidget(app));
		assertEquals("another widget without a choice", 2, getSystemKeys());
		assertEquals(2, getSentKeys().size());

		// Robolectric cannot look into a package that is gone
		Shadows.shadowOf(app.getPackageManager()).removeReceiver(
				new ComponentName("com.example.player",
						"com.example.player.Receiver"));
		tapNext(widgetId);
		assertEquals("no longer there", 4, getSystemKeys());
		assertEquals(2, getSentKeys().size());
	}

	@Test
	public void theMusicAppsComeFirst() {
		addMusicApp("com.example.reader", "Reader", true);
		addMusicApp("com.example.player", "Player", true);
		final ShadowPackageManager manager = Shadows.shadowOf(app
				.getPackageManager());
		final ComponentName main = new ComponentName("com.example.player",
				"com.example.player.Main");
		manager.addActivityIfNotPresent(main);
		final IntentFilter filter = new IntentFilter(Intent.ACTION_MAIN);
		filter.addCategory(Intent.CATEGORY_APP_MUSIC);
		manager.addIntentFilterForActivity(main, filter);
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			addMusicApp("com.example.radio", "Radio", true,
					ApplicationInfo.CATEGORY_AUDIO);
		}
		final WidgetSettingsActivity activity = open(widgetId).get();
		choose(activity, R.id.btnWidgetKey1, app
				.getString(R.string.WidgetNextTitle));
		final String auto = app.getString(R.string.WidgetMusicAppAuto);
		final String more = app.getString(R.string.WidgetMusicAppMore);
		assertEquals(Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? Arrays
				.asList(auto, "Player", "Radio", more) : Arrays.asList(auto,
				"Player", more), getOffered(activity,
				RestorableDialog.WIDGET_MUSIC_APP));
		assertEquals(Arrays.asList("Reader"), getOffered(activity,
				RestorableDialog.WIDGET_MUSIC_APP_MORE));

		choose(activity, R.id.btnWidgetMusicApp, "Player");
		assertTrue(text(activity, R.id.btnWidgetMusicApp).endsWith("Player"));
		chooseOther(activity, "Reader");
		assertTrue(text(activity, R.id.btnWidgetMusicApp).endsWith("Reader"));
		assertTrue("what is chosen is not hidden", getOffered(activity,
				RestorableDialog.WIDGET_MUSIC_APP).contains("Reader"));
		assertFalse("nothing more to show", getOffered(activity,
				RestorableDialog.WIDGET_MUSIC_APP).contains(more));
		choose(activity, R.id.btnWidgetMusicApp, auto);
		assertTrue(text(activity, R.id.btnWidgetMusicApp).endsWith(auto));
	}

	private void chooseOther(WidgetSettingsActivity activity, String name) {
		choose(activity, R.id.btnWidgetMusicApp, app
				.getString(R.string.WidgetMusicAppMore));
		assertEquals(RestorableDialog.WIDGET_MUSIC_APP_MORE, Shadows.shadowOf(
				activity).getLastShownDialogId().intValue());
		pick(activity, RestorableDialog.WIDGET_MUSIC_APP_MORE, new Bundle(),
				name);
	}

	private static List<String> getOffered(WidgetSettingsActivity activity,
			int id) {
		final AlertDialog dialog = (AlertDialog) activity.onCreateDialog(id,
				new Bundle());
		dialog.show();
		final ListView list = dialog.getListView();
		final List<String> ret = new ArrayList<String>();
		for (int i = 0; i < list.getCount(); i++) {
			ret.add((String) list.getItemAtPosition(i));
		}
		dialog.dismiss();
		return ret;
	}

	private void tapNext(int id) {
		new WidgetProvider().onReceive(app, Shadows.shadowOf(
				MediaKey.Next.createIntent(app, id)).getSavedIntent());
	}

	private int getSystemKeys() {
		return Shadows.shadowOf(app.getSystemService(AudioManager.class))
				.getDispatchedMediaKeyEvents().size();
	}

	private List<Intent> getSentKeys() {
		return Shadows.shadowOf(app).getBroadcastIntents().stream().filter(
				i -> Intent.ACTION_MEDIA_BUTTON.equals(i.getAction())).collect(
				Collectors.toList());
	}

	private void addMusicApp(String name, String label, boolean exported) {
		addMusicApp(name, label, exported, -1);
	}

	private void addMusicApp(String name, String label, boolean exported,
			int category) {
		final ActivityInfo receiver = new ActivityInfo();
		receiver.packageName = name;
		receiver.name = name + ".Receiver";
		receiver.exported = exported;
		receiver.applicationInfo = new ApplicationInfo();
		receiver.applicationInfo.packageName = name;
		receiver.applicationInfo.nonLocalizedLabel = label;
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			receiver.applicationInfo.category = category;
		}
		final PackageInfo info = new PackageInfo();
		info.packageName = name;
		info.applicationInfo = receiver.applicationInfo;
		final ShadowPackageManager manager = Shadows.shadowOf(app
				.getPackageManager());
		manager.installPackage(info);
		final ComponentName component = new ComponentName(name, receiver.name);
		manager.addOrUpdateReceiver(receiver);
		manager.addIntentFilterForReceiver(component, new IntentFilter(
				Intent.ACTION_MEDIA_BUTTON));
	}

	/** The launcher does not add the widget then. */
	@Test
	public void leavingItChangesNothing() {
		final ActivityController<WidgetSettingsActivity> controller = open(widgetId);
		choose(controller.get(), R.id.btnWidgetZone, "Zone 2");
		controller.get().findViewById(R.id.btnScreenBack).performClick();
		assertEquals(Activity.RESULT_CANCELED, Shadows.shadowOf(
				controller.get()).getResultCode());
		assertEquals(Zone.Main, WidgetConfig.load(app, widgetId).zone);
	}

	/** As long as the app is not connected, only the stored name is known. */
	@Test
	public void keepsTheNameOfAnInput() {
		new WidgetConfig(Zone.Main, WidgetConfig.Key.ofInput("DVD", "Chrome"),
				WidgetConfig.Key.ofMacro(2), WidgetConfig.Key.ofMacro(3))
				.save(app, widgetId);
		app.getWidgetController().refreshNow(false);
		assertEquals("Chrome", app.getWidgetController().getShown(widgetId)
				.keys.get(0));

		app.getRenameService().check("DVD", "DVD", RenameCategory.SOURCE)
				.setTarget("Film");
		app.getWidgetController().refreshNow(false);
		assertEquals("Film", app.getWidgetController().getShown(widgetId)
				.keys.get(0));
		assertEquals("Film", WidgetConfig.load(app, widgetId).keys[0].name);
	}

	/** Every app can open the screen. */
	@Test
	public void closesForAWidgetThatIsNotOurs() {
		final Activity activity = Robolectric.buildActivity(
				WidgetSettingsActivity.class, createIntent(widgetId + 100))
				.create().get();
		assertTrue(activity.isFinishing());
	}

	@Test
	public void theChoiceFollowsTheWidget() {
		final WidgetConfig config = new WidgetConfig(Zone.Z3,
				WidgetConfig.Key.ofInput("DVD", "Film"),
				WidgetConfig.Key.ofMacro(2), WidgetConfig.Key.ofMacro(1));
		config.save(app, 7);
		config.withZone(Zone.Z2).save(app, 8);
		final WidgetProvider provider = new WidgetProvider();
		// restored from a backup, with ids that overlap
		provider.onRestored(app, new int[] { 7, 8 }, new int[] { 8, 9 });
		assertEquals(Zone.Main, WidgetConfig.load(app, 7).zone);
		assertEquals(Zone.Z3, WidgetConfig.load(app, 8).zone);
		assertEquals("Film", WidgetConfig.load(app, 8).keys[0].name);
		assertEquals(Zone.Z2, WidgetConfig.load(app, 9).zone);

		provider.onDeleted(app, new int[] { 8, 9 });
		assertTrue(app.getSharedPreferences("widget_config", 0).getAll()
				.isEmpty());
	}

	/** The system tells each provider about its own ones only. */
	@Test
	public void theChoicesOfBothWidgetsSurviveARestore() {
		final WidgetConfig config = WidgetConfig.load(app, 100);
		config.withZone(Zone.Z2).withMusicApp("com.example.player").save(app, 5);
		config.withZone(Zone.Z3).save(app, 7);
		new WidgetProvider().onRestored(app, new int[] { 5 }, new int[] { 7 });
		new SmallWidgetProvider().onRestored(app, new int[] { 7 },
				new int[] { 9 });
		assertEquals(Zone.Z2, WidgetConfig.load(app, 7).zone);
		assertEquals("com.example.player",
				WidgetConfig.load(app, 7).musicApp);
		assertEquals(Zone.Z3, WidgetConfig.load(app, 9).zone);
		assertEquals("", WidgetConfig.load(app, 9).musicApp);
		new WidgetProvider().onDeleted(app, new int[] { 7, 9 });
		assertTrue(app.getSharedPreferences("widget_config", 0).getAll()
				.isEmpty());
	}

	private ActivityController<WidgetSettingsActivity> open(int id) {
		final ActivityController<WidgetSettingsActivity> ret = Robolectric
				.buildActivity(WidgetSettingsActivity.class, createIntent(id))
				.setup();
		assertFalse(ret.get().isFinishing());
		return ret;
	}

	private Intent createIntent(int id) {
		return new Intent(app, WidgetSettingsActivity.class).putExtra(
				AppWidgetManager.EXTRA_APPWIDGET_ID, id);
	}

	/** Robolectric keeps managed dialogs from showing, so it is built here. */
	private static void choose(WidgetSettingsActivity activity, int button,
			String name) {
		activity.findViewById(button).performClick();
		final Bundle args = new Bundle();
		args.putInt(WidgetSettingsActivity.INDEX,
				button == R.id.btnWidgetKey2 ? 1 : 0);
		final int id = Shadows.shadowOf(activity).getLastShownDialogId();
		assertEquals(button == R.id.btnWidgetZone ? RestorableDialog.WIDGET_ZONE
				: button == R.id.btnWidgetMusic ? RestorableDialog.WIDGET_MUSIC
				: button == R.id.btnWidgetMusicApp ? RestorableDialog.WIDGET_MUSIC_APP
				: RestorableDialog.WIDGET_KEY, id);
		pick(activity, id, args, name);
	}

	private static void pick(WidgetSettingsActivity activity, int id,
			Bundle args, String name) {
		final AlertDialog dialog = (AlertDialog) activity.onCreateDialog(id,
				args);
		dialog.show();
		final ListView list = dialog.getListView();
		for (int i = 0; i < list.getCount(); i++) {
			if (name.equals(list.getItemAtPosition(i))) {
				// ticks what is chosen already
				Shadows.shadowOf(list).populateItems();
				Shadows.shadowOf(list).performItemClick(i);
				ShadowLooper.idleMainLooper();
				return;
			}
		}
		throw new AssertionError(name + " is not offered");
	}

	private static String text(Activity activity, int id) {
		return ((TextView) activity.findViewById(id)).getText().toString();
	}
}
