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

import android.appwidget.AppWidgetManager;
import android.appwidget.AppWidgetProvider;
import android.content.Context;
import android.os.Bundle;
import de.pskiwi.avrremote.AVRApplication;

/**
 * The home screen widget. The system reports here when one is added, resized or
 * has to be drawn again after a restart; {@link WidgetController} knows what to
 * show, the taps go to {@link WidgetService}.
 */
public final class WidgetProvider extends AppWidgetProvider {

	@Override
	public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
		refresh(context);
	}

	@Override
	public void onAppWidgetOptionsChanged(Context context,
			AppWidgetManager manager, int id, Bundle newOptions) {
		refresh(context);
	}

	private static void refresh(Context context) {
		((AVRApplication) context.getApplicationContext())
				.getWidgetController().refreshNow(true);
	}
}
