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
import android.content.Intent;
import android.graphics.Outline;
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
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;
import de.pskiwi.avrremote.extender.SwitchImageButtonExtender;
import de.pskiwi.avrremote.log.Logger;

/**
 * Fragt einmal nach Tastenstil und Hintergrund, nach der Installation und nach
 * dem ersten Update auf eine Version, die das kennt. Laeuft vor AVRRemote und
 * nicht darueber: Permissions, Einrichtung und Changelog beginnen erst danach,
 * es liegt nie etwas uebereinander. Gewaehlt ist anfangs, was gespeichert ist,
 * und der Bildschirm zeigt die Auswahl gleich an sich selbst.
 */
public final class KeyStyleActivity extends Activity {

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.key_style);
		EdgeToEdge.apply(this);

		// Wer die alte Version kannte, sucht vielleicht etwas. Hier und nicht in
		// einem eigenen Fenster; zurueck kommt man wieder zur Auswahl.
		if (AVRSettings.isUpdated(this)) {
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
		if (savedInstanceState != null) {
			style = KeyStyle.fromString(savedInstanceState.getString(STYLE));
			background = BackgroundTheme.fromString(savedInstanceState
					.getString(BACKGROUND));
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
			// Ein eigenes Bild sucht man in den Einstellungen aus. Hier steht
			// es nur, wenn es schon eines gibt.
			if (theme == BackgroundTheme.Custom
					&& AVRSettings.getCustomBackground(this).length() == 0) {
				continue;
			}
			if (row == null || row.getChildCount() == columns) {
				row = new LinearLayout(this);
				row.setWeightSum(columns);
				rows.addView(row);
			}
			final View sample = new View(this);
			sample.setBackground(getApp().getAvrTheme().getSample(this, theme));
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
		if (shown != background) {
			shown = background;
			getApp().getAvrTheme().setBackground(this, background);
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
		AVRSettings.setLook(this, style, background);
		getApp().getAvrTheme().update();
		startActivity(new Intent(this, AVRRemote.class));
		finish();
	}

	private static final String STYLE = "style";
	private static final String BACKGROUND = "background";

	private final Map<View, CharSequence> samples = new LinkedHashMap<View, CharSequence>();
	private KeyStyle style;
	private BackgroundTheme background;
	private BackgroundTheme shown;
}
