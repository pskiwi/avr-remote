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

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.appwidget.AppWidgetManager;
import android.content.Context;
import android.content.Intent;
import android.os.Build;
import android.os.IBinder;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.R;
import de.pskiwi.avrremote.log.Logger;

/**
 * Runs from a tap on the widget until {@link WidgetSession} has hung up. Android
 * cuts the network of a process in the background after some seconds, a
 * foreground service keeps it.
 */
public final class WidgetService extends Service {

	static PendingIntent createIntent(Context ctx, WidgetAction action,
			int widgetId) {
		final Intent intent = new Intent(ctx, WidgetService.class).setAction(
				action.toIntentAction()).putExtra(
				AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId);
		// the id as request code, extras do not tell two of them apart
		return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O ? PendingIntent
				.getForegroundService(ctx, widgetId, intent,
						PendingIntent.FLAG_IMMUTABLE) : PendingIntent
				.getService(ctx, widgetId, intent, PendingIntent.FLAG_IMMUTABLE);
	}

	@Override
	public int onStartCommand(Intent intent, int flags, int startId) {
		lastStartId = startId;
		try {
			// required within seconds after every start
			startForeground(NOTIFICATION_ID, createNotification());
		} catch (RuntimeException x) {
			// ForegroundServiceStartNotAllowedException exists from Android 12 on
			Logger.error("widget: no foreground service", x);
			getController().endSession();
			stopSelf(startId);
			return START_NOT_STICKY;
		}
		final WidgetAction action = intent == null ? null : WidgetAction
				.fromIntentAction(intent.getAction());
		if (action == null) {
			stop();
		} else {
			getController().tap(action, intent.getIntExtra(
					AppWidgetManager.EXTRA_APPWIDGET_ID,
					AppWidgetManager.INVALID_APPWIDGET_ID), this::stop);
		}
		return START_NOT_STICKY;
	}

	/**
	 * With the id, so that a tap that is already on its way keeps the service. It
	 * then calls startForeground() again.
	 */
	private void stop() {
		stopForeground(STOP_FOREGROUND_REMOVE);
		stopSelf(lastStartId);
	}

	/** Android 14 ends a short service after about three minutes. */
	@Override
	public void onTimeout(int startId) {
		Logger.info("widget: service timeout");
		getController().endSession();
		stop();
	}

	/** The same from Android 15 on. */
	@Override
	public void onTimeout(int startId, int fgsType) {
		onTimeout(startId);
	}

	@Override
	public void onDestroy() {
		super.onDestroy();
		getController().endSession();
	}

	@Override
	public IBinder onBind(Intent intent) {
		return null;
	}

	private Notification createNotification() {
		final Notification.Builder builder;
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
			final NotificationChannel channel = new NotificationChannel(
					CHANNEL_ID, getString(R.string.WidgetChannel),
					NotificationManager.IMPORTANCE_LOW);
			channel.setShowBadge(false);
			getSystemService(NotificationManager.class)
					.createNotificationChannel(channel);
			builder = new Notification.Builder(this, CHANNEL_ID);
		} else {
			builder = new Notification.Builder(this)
					.setPriority(Notification.PRIORITY_LOW);
		}
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
			// most taps are over before it would appear
			builder.setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_DEFERRED);
		}
		return builder.setSmallIcon(R.drawable.ic_stat_avr)
				.setContentTitle(getString(R.string.app_name))
				.setContentText(getString(R.string.WidgetNotification))
				.setContentIntent(WidgetRenderer.createAppIntent(this, null))
				.build();
	}

	private WidgetController getController() {
		return ((AVRApplication) getApplication()).getWidgetController();
	}

	private int lastStartId;

	// 1 is the one of StatusbarManager
	private static final int NOTIFICATION_ID = 2;
	private static final String CHANNEL_ID = "avr_widget_channel";
}
