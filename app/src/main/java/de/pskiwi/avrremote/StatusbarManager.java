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

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.content.Context;
import android.content.Intent;
import android.os.Build;

import static android.content.Context.NOTIFICATION_SERVICE;

public final class StatusbarManager {

	public StatusbarManager(AVRApplication app) {
		this.app = app;
		notificationManager = (NotificationManager) app
				.getSystemService(NOTIFICATION_SERVICE);

		// Einmal, nicht bei jeder Benachrichtigung: der Konstruktor laeuft
		// genau einmal, in AVRApplication.onCreate
		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
		{
			NotificationChannel channel = new NotificationChannel(
					CHANNEL_ID,
					"AVR-Remote",
					NotificationManager.IMPORTANCE_DEFAULT);
			channel.setSound(null, null);
			notificationManager.createNotificationChannel(channel);
		}

		update();
	}

	private void updateNotification() {
		Context context = app.getApplicationContext();
		CharSequence contentTitle = "AVR-Remote";
		CharSequence contentText = app.getString(R.string.NotificationText);
		Intent notificationIntent = new Intent(app, appClass);
		notificationIntent.setFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP | Intent.FLAG_ACTIVITY_SINGLE_TOP);
		PendingIntent contentIntent = PendingIntent.getActivity(app, 0,
				notificationIntent, PendingIntent.FLAG_IMMUTABLE);

		// https://developer.android.com/guide/topics/ui/notifiers/notifications.html
		Notification.Builder builder = new Notification.Builder(context);

		builder.setAutoCancel(false);
		builder.setContentIntent(contentIntent);
		builder.setContentTitle(contentTitle);
		builder.setContentText(contentText);
		builder.setSmallIcon(R.drawable.ic_stat_avr);
		builder.setOngoing(true);

		if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
		{
			builder.setChannelId(CHANNEL_ID);
		}

		Notification notification=builder.build();

		notificationManager.notify(NOTIFICATION_ID,notification);
	}

	public void update() {
		if (AVRSettings.isShowNotification(app)) {
			updateNotification();
		} else {
			notificationManager.cancel(NOTIFICATION_ID);
		}
	}

	public void setCurrentIntent(Class<?> class1) {
		appClass=class1;
		update();
	}


	private Class<?> appClass=AVRRemote.class;
	private NotificationManager notificationManager;

	private final AVRApplication app;
	private static final int NOTIFICATION_ID = 1;
	private static final String CHANNEL_ID = "avr_remote_channel";

}
