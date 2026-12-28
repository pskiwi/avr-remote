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

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import android.app.Activity;
import android.app.AlertDialog;
import android.app.Dialog;
import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.graphics.Outline;
import android.graphics.drawable.Drawable;
import android.os.Build;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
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
 * Zu erreichen ueber die Einstellungen, und einmal von selbst nach der
 * Installation und nach dem ersten Update auf eine Version, die das kennt. Dann
 * laeuft er vor AVRRemote und nicht darueber: Permissions, Einrichtung und
 * Changelog beginnen erst danach, es liegt nie etwas uebereinander.
 */
public final class KeyStyleActivity extends Activity {

	/** Der Aufruf aus den Einstellungen, dorthin geht es auch zurueck. */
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
					getString(R.string.Look), this::done);
			findViewById(R.id.lookQuestion).setVisibility(View.GONE);
		} else {
			findViewById(R.id.lookTitle).setVisibility(View.GONE);
		}
		// Wer die alte Version kannte, sucht vielleicht etwas. Hier und nicht in
		// einem eigenen Fenster; zurueck kommt man wieder zur Auswahl.
		if (!isFromSettings() && AVRSettings.isUpdated(this)) {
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
		textColor = AVRSettings.getTextColor(this);
		if (savedInstanceState != null) {
			style = KeyStyle.fromString(savedInstanceState.getString(STYLE));
			background = BackgroundTheme.fromString(savedInstanceState
					.getString(BACKGROUND));
			ownImage = savedInstanceState.getString(OWN_IMAGE);
			textColor = ColorType.fromString(savedInstanceState
					.getString(TEXT_COLOR));
		}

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
		findViewById(R.id.btnTextColor).setOnClickListener(
				v -> RestorableDialog.show(this, RestorableDialog.TEXT_COLOR,
						null));
		findViewById(R.id.btnLookDone).setOnClickListener(
				new OnClickListener() {
					public void onClick(View v) {
						done();
					}
				});
		showSelection();

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
					OnBackInvokedDispatcher.PRIORITY_DEFAULT,
					this::done);
		}
	}

	/** Bis Android 12, danach gilt der Callback aus onCreate. */
	@Override
	public void onBackPressed() {
		done();
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		outState.putString(STYLE, style.name());
		outState.putString(BACKGROUND, background.name());
		outState.putString(OWN_IMAGE, ownImage);
		outState.putString(TEXT_COLOR, textColor.name());
	}

	/** Die Farbe gilt nur auf dem eigenen Bild, siehe AVRTheme.update(). */
	@Override
	protected Dialog onCreateDialog(int id, Bundle args) {
		if (id != RestorableDialog.TEXT_COLOR) {
			return super.onCreateDialog(id, args);
		}
		final List<String> values = Arrays.asList(getResources()
				.getStringArray(R.array.colorList));
		return RestorableDialog.createList(this, id, new AlertDialog.Builder(
				this).setSingleChoiceItems(R.array.colorNames,
				values.indexOf(textColor.name()), (dialog, which) -> {
					textColor = ColorType.fromString(values.get(which));
					showSelection();
					dialog.dismiss();
				}), getString(R.string.CustomTextColor));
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
		background = BackgroundTheme.Custom;
		shown = null;
		showSelection();
	}

	private boolean isFromSettings() {
		return getIntent().getBooleanExtra(FROM_SETTINGS, false);
	}

	/** Je Hintergrund ein Feld, in Reihen, die gleich breit bleiben. */
	private void addSamples() {
		final String[] values = getResources().getStringArray(
				R.array.backgroundTheme);
		final CharSequence[] names = getResources().getTextArray(
				R.array.backgroundThemeNames);
		final int columns = getResources().getInteger(
				R.integer.background_columns);
		final float density = getResources().getDisplayMetrics().density;
		final int gap = Math.round(4 * density);
		final ViewGroup rows = (ViewGroup) findViewById(R.id.backgrounds);
		LinearLayout row = null;
		for (int i = 0; i < values.length; i++) {
			final BackgroundTheme theme = BackgroundTheme.fromString(values[i]);
			if (row == null || row.getChildCount() == columns) {
				row = new LinearLayout(this);
				row.setWeightSum(columns);
				rows.addView(row);
			}
			final ImageView sample = new ImageView(this);
			sample.setScaleType(ImageView.ScaleType.CENTER);
			if (theme != BackgroundTheme.Custom) {
				sample.setBackgroundResource(theme.getResource());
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
			final LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(
					0, Math.round(56 * density), 1);
			params.setMargins(gap, gap, gap, gap);
			row.addView(sample, params);
			samples.put(sample, names[i]);
		}
	}

	private void showSelection() {
		final ViewGroup styles = (ViewGroup) findViewById(R.id.keyStyles);
		for (int i = 0; i < styles.getChildCount(); i++) {
			final View card = styles.getChildAt(i);
			card.setSelected(card.getTag() == style);
		}
		for (Map.Entry<View, CharSequence> e : samples.entrySet()) {
			final boolean selected = e.getKey().getTag() == background;
			e.getKey().setSelected(selected);
			if (selected) {
				((TextView) findViewById(R.id.backgroundName))
						.setText(LabelledText.labelAbove(
								getString(R.string.BackgroundTheme),
								String.valueOf(e.getValue())));
			}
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
		final int color = Arrays.asList(
				getResources().getStringArray(R.array.colorList)).indexOf(
				textColor.name());
		((TextView) findViewById(R.id.btnTextColor)).setText(LabelledText
				.labelAbove(getString(R.string.CustomTextColor), getResources()
						.getStringArray(R.array.colorNames)[color]));
		if (!ownImage.equals(sampledImage)) {
			sampledImage = ownImage;
			showOwnSample();
		}
		if (shown != background) {
			shown = background;
			getApp().getAvrTheme().setBackground(this, background, ownImage);
		}
	}

	/** Das Feld fuer das eigene Bild, mit einem Plus, solange keines da ist. */
	private void showOwnSample() {
		final ImageView sample = findViewById(R.id.backgrounds)
				.findViewWithTag(BackgroundTheme.Custom);
		final Drawable image = getApp().getAvrTheme().getOwnImage(this,
				ownImage);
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

	/** Die Tasten der Vorschau druecken sich mit der Karte, nicht einzeln. */
	private static void passTouchesOn(ViewGroup parent) {
		for (int i = 0; i < parent.getChildCount(); i++) {
			final View child = parent.getChildAt(i);
			child.setClickable(false);
			child.setFocusable(false);
			if (child instanceof ViewGroup) {
				passTouchesOn((ViewGroup) child);
			}
		}
	}

	private void done() {
		if (isFinishing()) {
			return;
		}
		Logger.info("key style " + style + " background " + background);
		AVRSettings.setLook(this, style, background, ownImage, textColor);
		getApp().getAvrTheme().update();
		if (!isFromSettings()) {
			startActivity(new Intent(this, AVRRemote.class));
		}
		finish();
	}

	private static final String STYLE = "style";
	private static final String BACKGROUND = "background";
	private static final String OWN_IMAGE = "ownImage";
	private static final String TEXT_COLOR = "textColor";
	private static final String FROM_SETTINGS = "fromSettings";
	private static final int SELECT_IMAGE = 6789;

	private final Map<View, CharSequence> samples = new LinkedHashMap<View, CharSequence>();
	private KeyStyle style;
	private BackgroundTheme background;
	/** Adresse des eigenen Bildes, leer ohne eines */
	private String ownImage;
	private ColorType textColor;
	/** was das Fenster und das Feld fuer das eigene Bild gerade zeigen */
	private BackgroundTheme shown;
	private String sampledImage;
}
