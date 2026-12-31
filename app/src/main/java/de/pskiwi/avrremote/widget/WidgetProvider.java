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
import android.content.Intent;
import android.os.Bundle;
import de.pskiwi.avrremote.AVRApplication;

/**
 * The home screen widget. The system reports here when one is added, resized or
 * has to be drawn again after a restart; {@link WidgetController} knows what to
 * show, the taps go to {@link WidgetService}.
 */
public class WidgetProvider extends AppWidgetProvider {

	@Override
	public void onReceive(Context context, Intent intent) {
		final MediaKey key = MediaKey.fromIntentAction(intent.getAction());
		if (key != null) {
			key.send(context, WidgetConfig.load(context, intent.getIntExtra(
					AppWidgetManager.EXTRA_APPWIDGET_ID,
					AppWidgetManager.INVALID_APPWIDGET_ID)).musicApp);
		} else {
			super.onReceive(context, intent);
		}
	}

	@Override
	public void onUpdate(Context context, AppWidgetManager manager, int[] ids) {
		refresh(context);
	}

	@Override
	public void onAppWidgetOptionsChanged(Context context,
			AppWidgetManager manager, int id, Bundle newOptions) {
		refresh(context);
	}

	@Override
	public void onDeleted(Context context, int[] ids) {
		for (int id : ids) {
			WidgetConfig.delete(context, id);
		}
	}

	/** After a backup was restored the widgets have new ids. */
	@Override
	public void onRestored(Context context, int[] oldIds, int[] newIds) {
		WidgetConfig.move(context, oldIds, newIds);
	}

	private static void refresh(Context context) {
		((AVRApplication) context.getApplicationContext())
				.getWidgetController().refreshNow(true);
	}
}
