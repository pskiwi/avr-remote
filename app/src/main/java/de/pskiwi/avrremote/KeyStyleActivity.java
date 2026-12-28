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
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.View.OnClickListener;
import android.view.ViewGroup;
import android.widget.ImageView;
import android.widget.TextView;
import android.window.OnBackInvokedDispatcher;
import de.pskiwi.avrremote.extender.SwitchImageButtonExtender;
import de.pskiwi.avrremote.log.Logger;

/**
 * Fragt einmal nach dem Tastenstil, nach der Installation und nach dem ersten
 * Update auf eine Version, die ihn kennt. Laeuft vor AVRRemote und nicht
 * darueber: Permissions, Einrichtung und Changelog beginnen erst danach, es
 * liegt nie etwas uebereinander. Gefragt ist, sobald ein Wert gespeichert ist.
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
			((TextView) card.findViewById(R.id.keyStyleInput))
					.setText(LabelledText.labelAbove(getString(R.string.Input),
							"TUNER"));
			SwitchImageButtonExtender.showPower(
					(ImageView) card.findViewById(R.id.keyStylePower), true, true);
			passTouchesOn((ViewGroup) card);
			card.setOnClickListener(new OnClickListener() {
				public void onClick(View v) {
					choose(style);
				}
			});
			list.addView(card);
		}

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
			getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
					OnBackInvokedDispatcher.PRIORITY_DEFAULT,
					() -> choose(KeyStyle.Flat));
		}
	}

	/** Bis Android 12, danach gilt der Callback aus onCreate. */
	@Override
	public void onBackPressed() {
		choose(KeyStyle.Flat);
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

	private void choose(KeyStyle style) {
		if (isFinishing()) {
			return;
		}
		Logger.info("key style " + style);
		AVRSettings.setKeyStyle(this, style);
		startActivity(new Intent(this, AVRRemote.class));
		finish();
	}
}
