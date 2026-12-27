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
package de.pskiwi.avrremote.extender;

import android.content.Context;
import android.content.res.TypedArray;
import android.view.View;
import android.view.View.OnClickListener;
import android.widget.ImageView;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.core.IStateListener;
import de.pskiwi.avrremote.core.ZoneState;
import de.pskiwi.avrremote.core.ZoneState.AbstractSwitch;

public final class SwitchImageButtonExtender {
	private SwitchImageButtonExtender() {
	}

	public static void extend(final ImageView button, final Context ctx,
			ZoneState zone, final Class<? extends AbstractSwitch> s,
			final int onRessource, final int offRessource) {
		final AbstractSwitch state = zone.getState(s);
		zone.setListener(new IStateListener<AbstractSwitch>() {
			public void changedState(AbstractSwitch s) {
				button.setImageResource(!s.isOn() ? onRessource : offRessource);
			}
		}, s);
		button.setOnClickListener(new OnClickListener() {

			public void onClick(View v) {
				state.switchState();
			}
		});
	}

	/** Die Ein/Aus-Taste: ein Symbol, der Zustand steckt in der Flaeche. */
	public static void extendPower(final ImageView button, ZoneState zone,
			final Class<? extends AbstractSwitch> s) {
		final AbstractSwitch state = zone.getState(s);
		button.setImageResource(R.drawable.power);
		zone.setListener(new IStateListener<AbstractSwitch>() {
			public void changedState(AbstractSwitch s) {
				showPower(button, s.isDefined(), s.isOn());
			}
		}, s);
		button.setOnClickListener(v -> state.switchState());
	}

	/** An: gefuellt. Aus: roter Rand. Unbekannt: weder noch, Symbol grau. */
	public static void showPower(ImageView button, boolean defined, boolean on) {
		final Context ctx = button.getContext();
		button.setActivated(on);
		button.setImageTintList(ctx.getColorStateList(on ? R.color.power_on
				: defined ? R.color.icon_accent : R.color.power_unknown));
		if (defined && !on) {
			final TypedArray a = ctx
					.obtainStyledAttributes(new int[] { R.attr.powerOffRing });
			button.setForeground(a.getDrawable(0));
			a.recycle();
		} else {
			button.setForeground(null);
		}
	}
}
