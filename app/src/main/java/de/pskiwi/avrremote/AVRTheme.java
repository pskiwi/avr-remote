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
import android.content.Context;
import android.graphics.drawable.Drawable;
import android.view.LayoutInflater;
import android.widget.TabHost;
import android.widget.TextView;
import android.widget.Toast;
import de.pskiwi.avrremote.log.Logger;

public final class AVRTheme {

	public interface IThemeChangeListener {
		void changedTheme();
	}

	public AVRTheme(Context ctx) {
		this.ctx = ctx;
		update();
	}

	public void update() {
		theme = AVRSettings.getBackgroundTheme(ctx);
		if (theme == BackgroundTheme.Custom) {
			textColor = AVRSettings.getTextColor(ctx).getColor();
		} else {
			textColor = ctx.getResources().getColor(android.R.color.primary_text_dark);
		}
	}

	public void setTextColor(TextView tt) {
		tt.setTextColor(textColor);
	}

	public void setBackground(Activity activity) {
		setBackground(activity, AVRSettings.getBackgroundTheme(activity));
	}

	/** Auch fuer einen, der nur zur Vorschau gewaehlt ist. */
	void setBackground(Activity activity, BackgroundTheme theme) {
		boolean cacheOk = false;
		try {
			if (theme != BackgroundTheme.Custom) {
				// bestehenden Cache vor dem Laden der Resource löschen
				drawableLoader.clearCache();
				activity.getWindow().setBackgroundDrawableResource(
						theme.getResource());
			} else {
				final String uri = AVRSettings.getCustomBackground(activity);
				cacheOk = setBackgroundByURI(activity, uri);
			}
			// hier kann es zu OutOfMemory kommen
		} catch (Throwable t) {
			Logger.error("set background failed. theme:" + theme, t);
			Toast.makeText(activity, R.string.ThemeFailed,
					Toast.LENGTH_LONG).show();
		} finally {
			if (!cacheOk) {
				drawableLoader.clearCache();
			}
		}
	}

	/** Verkleinert als Muster zur Auswahl. */
	Drawable getSample(Activity activity, BackgroundTheme theme) {
		if (theme == BackgroundTheme.Custom) {
			final Drawable own = drawableLoader.getDrawable(activity,
					AVRSettings.getCustomBackground(activity));
			if (own != null && own.getConstantState() != null) {
				// eigene Instanz, dieselbe liegt auch hinter dem Fenster
				return own.getConstantState().newDrawable();
			}
		}
		return activity.getDrawable(theme.getResource());
	}

	private boolean setBackgroundByURI(Activity activity, final String uri) {
		if (uri.length() > 0) {
			final Drawable drawable = drawableLoader.getDrawable(activity, uri);
			if (drawable != null) {
				activity.getWindow().setBackgroundDrawable(drawable);
				return true;
			} else {
				activity.getWindow().setBackgroundDrawableResource(
						BackgroundTheme.Custom.getResource());
			}
		}
		return false;
	}

	public int getIconAlpha() {
		if (theme == BackgroundTheme.MetalLight || theme == BackgroundTheme.Fire) {
			return 240;
		}

		return 90;
	}

	/** Reiter mit eigener View, die der Plattform sind je Version anders hoch. */
	public static TabHost.TabSpec createTab(TabHost tabHost, String tag,
			CharSequence title) {
		// Der Strich darunter gehoert der Plattform: orange auf Android 11,
		// weiss auf 17. Die Auswahl zeigt der Balken in tab_indicator_avr an.
		tabHost.getTabWidget().setStripEnabled(false);
		final TextView tab = (TextView) LayoutInflater.from(
				tabHost.getContext()).inflate(R.layout.tab_title,
				tabHost.getTabWidget(), false);
		tab.setText(title);
		return tabHost.newTabSpec(tag).setIndicator(tab);
	}

	private int textColor;
	private BackgroundTheme theme;
	private final Context ctx;
	private final DrawableLoader drawableLoader = new DrawableLoader();

}
