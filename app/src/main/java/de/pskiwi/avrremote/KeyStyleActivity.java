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

import java.util.LinkedHashMap;
import java.util.Map;

import android.app.Activity;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Outline;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.text.Layout;
import android.view.ContextThemeWrapper;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;
import android.window.OnBackInvokedDispatcher;
import de.pskiwi.avrremote.extender.SwitchImageButtonExtender;
import de.pskiwi.avrremote.log.Logger;

/**
 * Tastenstil und Hintergrund. Gewaehlt ist anfangs, was gespeichert ist, und der
 * Bildschirm zeigt die Auswahl gleich an sich selbst.
 *
 * "Uebernehmen" speichert und zeigt den Hauptbildschirm. Zurueck in die
 * Einstellungen geht es ohne Aenderung.
 *
 * Zu erreichen ueber die Einstellungen, und einmal von selbst nach der
 * Installation und nach dem ersten Update auf eine Version, die das kennt. Dann
 * laeuft er vor AVRRemote und nicht darueber: Permissions und Einrichtung
 * beginnen erst danach, es liegt nie etwas uebereinander. Nach einem Update
 * kommen davor noch die Neuigkeiten (NewsActivity).
 */
public final class KeyStyleActivity extends Activity {

	/** Nach den Neuigkeiten, die darunter offen bleiben. */
	static Intent createAfterNewsIntent(Context ctx) {
		// SINGLE_TOP: ein doppelter Tipp soll ihn nicht zweimal oeffnen
		return new Intent(ctx, KeyStyleActivity.class).putExtra(AFTER_NEWS,
				true).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP);
	}

	/** Der Aufruf aus den Einstellungen, dorthin fuehrt auch der Pfeil. */
	static Intent createSettingsIntent(Context ctx) {
		return new Intent(ctx, KeyStyleActivity.class).putExtra(FROM_SETTINGS,
				true);
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.key_style);
		EdgeToEdge.apply(this);

		if (isFromSettings()) {
			ScreenTitle.init(findViewById(android.R.id.content),
					getString(R.string.Look), this::back);
			findViewById(R.id.lookQuestion).setVisibility(View.GONE);
		} else {
			findViewById(R.id.lookTitle).setVisibility(View.GONE);
		}
		// Wer die alte Version kannte, sucht vielleicht etwas. Hier und nicht in
		// einem eigenen Fenster; zurueck kommt man wieder zur Auswahl.
		if (!isFromSettings() && AVRSettings.getLastVersion(this) > 0) {
			final View moved = findViewById(R.id.keyStyleMoved);
			moved.setVisibility(View.VISIBLE);
			moved.setOnClickListener(new OnClickListener() {
				public void onClick(View v) {
					startActivity(AboutActivity.createIntent(
							KeyStyleActivity.this, AboutActivity.MOVED));
				}
			});
		}

		style = AVRSettings.getKeyStyle(this);
		background = AVRSettings.getBackgroundTheme(this);
		ownImage = AVRSettings.getCustomBackground(this);
		crop = AVRSettings.getBackgroundCrop(this);
		if (savedInstanceState != null) {
			style = KeyStyle.fromString(savedInstanceState.getString(STYLE));
			background = BackgroundTheme.fromString(savedInstanceState
					.getString(BACKGROUND));
			ownImage = savedInstanceState.getString(OWN_IMAGE);
			crop = savedInstanceState.getString(CROP);
		}

		((TextView) findViewById(R.id.keyStyleHeading))
				.setText(R.string.KeyStyleHeading);
		((TextView) findViewById(R.id.backgroundHeading))
				.setText(R.string.BackgroundTheme);

		final CharSequence[] names = getResources().getTextArray(
				R.array.keyStyleNames);
		final ViewGroup list = (ViewGroup) findViewById(R.id.keyStyles);
		for (final KeyStyle style : KeyStyle.values()) {
			// die echten Tasten im jeweiligen Stil, keine Bilder davon
			final ContextThemeWrapper styled = new ContextThemeWrapper(this,
					R.style.AVRActivity);
			style.applyTo(styled.getTheme());
			final View card = LayoutInflater.from(styled).inflate(
					R.layout.key_style_card, list, false);
			final CharSequence name = names[style.ordinal()];
			((TextView) card.findViewById(R.id.keyStyleName)).setText(name);
			card.setContentDescription(name);
			card.setTag(style);
			((TextView) card.findViewById(R.id.keyStyleInput))
					.setText(LabelledText.labelAbove(getString(R.string.Input),
							"TUNER"));
			SwitchImageButtonExtender.showPower(
					(ImageView) card.findViewById(R.id.keyStylePower), true, true);
			passTouchesOn((ViewGroup) card);
			card.setOnClickListener(new OnClickListener() {
				public void onClick(View v) {
					KeyStyleActivity.this.style = style;
					showSelection();
				}
			});
			list.addView(card);
		}
		addSamples();
		findViewById(R.id.btnPickImage).setOnClickListener(v -> pickImage());
		findViewById(R.id.btnCropImage).setOnClickListener(v -> cropImage());
		findViewById(R.id.btnLookDone).setOnClickListener(
				new OnClickListener() {
					public void onClick(View v) {
						done();
					}
				});
		if (background == BackgroundTheme.Custom) {
			// schon gewaehlt: showSelection() soll nicht nach unten schieben
			findViewById(R.id.ownImageButtons).setVisibility(View.VISIBLE);
		}
		showSelection();
		showSelectedSample();

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
					OnBackInvokedDispatcher.PRIORITY_DEFAULT,
					this::back);
		}
	}

	/** Bis Android 12, danach gilt der Callback aus onCreate. */
	@Override
	public void onBackPressed() {
		back();
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		outState.putString(STYLE, style.name());
		outState.putString(BACKGROUND, background.name());
		outState.putString(OWN_IMAGE, ownImage);
		outState.putString(CROP, crop);
	}

	/**
	 * ACTION_OPEN_DOCUMENT und nicht ACTION_PICK: nur dessen Freigabe laesst
	 * sich behalten, sonst waere das Bild nach dem naechsten Start weg.
	 */
	private void pickImage() {
		try {
			startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT)
					.addCategory(Intent.CATEGORY_OPENABLE).setType("image/*"),
					SELECT_IMAGE);
		} catch (ActivityNotFoundException e) {
			Logger.error("no image picker", e);
			Toast.makeText(this, R.string.ThemeFailed, Toast.LENGTH_LONG)
					.show();
		}
	}

	@Override
	protected void onActivityResult(int requestCode, int resultCode, Intent data) {
		super.onActivityResult(requestCode, resultCode, data);
		if (requestCode == CROP_IMAGE) {
			final String result = ImageCropActivity.getResult(resultCode, data);
			if (result != null) {
				crop = result;
				shown = null;
				showSelection();
			}
			return;
		}
		if (requestCode != SELECT_IMAGE || resultCode != RESULT_OK
				|| data == null || data.getData() == null) {
			return;
		}
		Logger.info("set background: own image");
		try {
			getContentResolver().takePersistableUriPermission(data.getData(),
					Intent.FLAG_GRANT_READ_URI_PERMISSION);
		} catch (SecurityException e) {
			// bis zum Neustart gilt die Freigabe trotzdem. Ohne die Meldung,
			// in ihr steht der Pfad des Bildes.
			Logger.error("own image not persistable", null);
		}
		ownImage = data.getData().toString();
		crop = "";
		background = BackgroundTheme.Custom;
		shown = null;
		showSelection();
		// Die Mitte trifft das Motiv oft nicht, also gleich danach fragen
		if (findViewById(R.id.btnCropImage).getVisibility() == View.VISIBLE) {
			cropImage();
		}
	}

	private void cropImage() {
		startActivityForResult(ImageCropActivity.createIntent(this, ownImage,
				crop, style).putExtra(ImageCropActivity.CONNECTED,
						isFromSettings()), CROP_IMAGE);
	}

	/**
	 * Aus den Einstellungen bleibt die Verbindung bestehen. Beim ersten Start
	 * gibt es noch keine, und vor der Frage nach den Permissions soll auch
	 * keine entstehen.
	 */
	@Override
	protected void onResume() {
		super.onResume();
		if (isFromSettings()) {
			getApp().activityResumed(this);
		}
	}

	@Override
	protected void onPause() {
		super.onPause();
		if (isFromSettings()) {
			getApp().activityPaused(this);
		}
	}

	private boolean isFromSettings() {
		return getIntent().getBooleanExtra(FROM_SETTINGS, false);
	}

	/**
	 * Je Hintergrund ein hochkantes Feld wie ein kleiner Bildschirm, der Name
	 * darunter, alle in einer Reihe zum Wischen.
	 */
	private void addSamples() {
		final String[] values = getResources().getStringArray(
				R.array.backgroundTheme);
		final CharSequence[] names = getResources().getTextArray(
				R.array.backgroundThemeNames);
		final float density = getResources().getDisplayMetrics().density;
		final int gap = Math.round(4 * density);
		final int width = Math.round(sampleWidth(getResources()
				.getConfiguration(), values.length) * density) - 2 * gap;
		final ViewGroup row = (ViewGroup) findViewById(R.id.backgrounds);
		for (int i = 0; i < values.length; i++) {
			final BackgroundTheme theme = BackgroundTheme.fromString(values[i]);
			final ImageView sample = new ImageView(this);
			sample.setScaleType(ImageView.ScaleType.CENTER);
			if (theme != BackgroundTheme.Custom) {
				sample.setBackground(theme.getDrawable(this));
			}
			sample.setForeground(getDrawable(R.drawable.background_frame));
			sample.setOutlineProvider(new ViewOutlineProvider() {
				@Override
				public void getOutline(View v, Outline outline) {
					outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(),
							12 * density);
				}
			});
			sample.setClipToOutline(true);
			sample.setContentDescription(names[i]);
			sample.setTag(theme);
			sample.setFocusable(true);
			sample.setOnClickListener(new OnClickListener() {
				public void onClick(View v) {
					// das Plus: noch kein Bild, oder es ist nicht mehr da
					if (sample.getDrawable() != null) {
						pickImage();
						return;
					}
					background = theme;
					showSelection();
				}
			});
			final TextView name = new TextView(this);
			name.setText(names[i]);
			name.setTextSize(14);
			name.setTextColor(getColor(R.color.textPrimary));
			name.setGravity(Gravity.CENTER_HORIZONTAL);
			name.setPadding(0, gap, 0, gap);
			name.setHyphenationFrequency(Layout.HYPHENATION_FREQUENCY_FULL);
			// vorgelesen wird er schon am Feld
			name.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
			name.setOnClickListener(v -> sample.performClick());
			name.setFocusable(false);

			final LinearLayout cell = new LinearLayout(this);
			cell.setOrientation(LinearLayout.VERTICAL);
			cell.addView(sample, width, Math.round(144 * density));
			cell.addView(name, width, ViewGroup.LayoutParams.WRAP_CONTENT);
			final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
					width, ViewGroup.LayoutParams.WRAP_CONTENT);
			params.setMargins(gap, 0, gap, 0);
			row.addView(cell, params);
			samples.put(sample, name);
		}
	}

	/**
	 * Breite eines Feldes samt Abstand in dp, so bemessen, dass am rechten Rand
	 * ein halbes steht: daran sieht man, dass es weitergeht. Mit der Schrift
	 * waechst es mit, damit die Namen hineinpassen.
	 */
	private static float sampleWidth(Configuration config, int count) {
		final float wanted = 108 * Math.max(1, Math.min(1.5f, config.fontScale));
		final float available = config.screenWidthDp - 12;
		final int whole = (int) (available / wanted);
		return whole >= count ? wanted : available / (whole + 0.5f);
	}

	/** Beim Oeffnen kann das gewaehlte Feld ausserhalb der Reihe liegen. */
	private void showSelectedSample() {
		final HorizontalScrollView scroll = findViewById(R.id.backgroundScroll);
		scroll.post(() -> {
			for (View sample : samples.keySet()) {
				if (sample.isSelected()) {
					final View cell = (View) sample.getParent();
					scroll.scrollTo(cell.getLeft()
							- (scroll.getWidth() - cell.getWidth()) / 2, 0);
				}
			}
		});
	}

	private void showSelection() {
		final ViewGroup styles = (ViewGroup) findViewById(R.id.keyStyles);
		for (int i = 0; i < styles.getChildCount(); i++) {
			final View card = styles.getChildAt(i);
			card.setSelected(card.getTag() == style);
		}
		for (Map.Entry<View, TextView> e : samples.entrySet()) {
			final boolean selected = e.getKey().getTag() == background;
			e.getKey().setSelected(selected);
			e.getValue().setTypeface(null,
					selected ? Typeface.BOLD : Typeface.NORMAL);
		}
		final boolean own = background == BackgroundTheme.Custom;
		final View buttons = findViewById(R.id.ownImageButtons);
		if (own && buttons.getVisibility() == View.GONE) {
			// sie erscheinen ganz unten, auf kleinen Bildschirmen ausserhalb
			final ScrollView scroll = findViewById(R.id.keyStyleScroll);
			scroll.post(() -> scroll.smoothScrollTo(0, scroll.getChildAt(0)
					.getHeight()));
		}
		buttons.setVisibility(own ? View.VISIBLE : View.GONE);
		if (!(ownImage + crop).equals(sampledImage)) {
			sampledImage = ownImage + crop;
			showOwnSample();
		}
		if (shown != background) {
			shown = background;
			getApp().getAvrTheme().setBackground(this, background, ownImage,
					crop);
		}
	}

	/** Das Feld fuer das eigene Bild, mit einem Plus, solange keines da ist. */
	private void showOwnSample() {
		final ImageView sample = findViewById(R.id.backgrounds)
				.findViewWithTag(BackgroundTheme.Custom);
		final Drawable image = getApp().getAvrTheme().getOwnImage(this,
				ownImage, crop);
		// ohne lesbares Bild gibt es keinen Ausschnitt
		findViewById(R.id.btnCropImage).setVisibility(
				image != null ? View.VISIBLE : View.GONE);
		if (image != null) {
			sample.setBackground(image);
			sample.setImageDrawable(null);
		} else {
			sample.setBackgroundResource(BackgroundTheme.Custom.getResource());
			sample.setImageResource(R.drawable.add_image);
		}
	}

	private AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	/** Tasten, die nur zum Ansehen da sind, geben jeden Tipp weiter. */
	static void passTouchesOn(ViewGroup parent) {
		for (int i = 0; i < parent.getChildCount(); i++) {
			final View child = parent.getChildAt(i);
			child.setClickable(false);
			child.setFocusable(false);
			if (child instanceof ViewGroup) {
				passTouchesOn((ViewGroup) child);
			}
		}
	}

	/**
	 * Zurueck in die Einstellungen oder zu den Neuigkeiten, beides verwirft die
	 * Auswahl. Nach einer
	 * Neuinstallation gibt es nichts, wohin es zurueck ginge.
	 */
	private void back() {
		if (isFromSettings() || getIntent().getBooleanExtra(AFTER_NEWS, false)) {
			finish();
		} else {
			done();
		}
	}

	private void done() {
		if (isFinishing()) {
			return;
		}
		Logger.info("key style " + style + " background " + background);
		AVRSettings.setLook(this, style, background, ownImage, crop);
		getApp().getAvrTheme().update();
		// Raeumt die Einstellungen dazwischen weg. Was dort sonst geaendert
		// wurde, gilt schon: ihr onStop() lief, als dieser Bildschirm aufging.
		startActivity(new Intent(this, AVRRemote.class)
				.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP
						| Intent.FLAG_ACTIVITY_SINGLE_TOP));
		if (isFromSettings()) {
			finish();
		} else {
			// samt den Neuigkeiten darunter
			finishAffinity();
		}
	}

	private static final String STYLE = "style";
	private static final String BACKGROUND = "background";
	private static final String OWN_IMAGE = "ownImage";
	private static final String CROP = "crop";
	private static final String FROM_SETTINGS = "fromSettings";
	private static final String AFTER_NEWS = "afterNews";
	private static final int SELECT_IMAGE = 6789;
	private static final int CROP_IMAGE = 6790;

	private final Map<View, TextView> samples = new LinkedHashMap<View, TextView>();
	private KeyStyle style;
	private BackgroundTheme background;
	/** Adresse des eigenen Bildes, leer ohne eines */
	private String ownImage;
	/** sein Ausschnitt, siehe {@link ImageCrop} */
	private String crop;
	/** was das Fenster und das Feld fuer das eigene Bild gerade zeigen */
	private BackgroundTheme shown;
	private String sampledImage;
}
