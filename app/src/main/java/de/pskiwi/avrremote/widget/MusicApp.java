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

import java.util.ArrayList;
import java.util.List;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.ActivityInfo;
import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;
import android.os.Build;

/**
 * An app that can be sent the {@link MediaKey}s directly. Left to itself Android
 * gives them to the app that last played sound on this device, which is another
 * one if the music plays on a Chromecast.
 */
final class MusicApp {

	/** All of them, by name. The manifest declares what makes them visible. */
	static List<MusicApp> getAll(Context ctx) {
		return query(ctx, new Intent(Intent.ACTION_MEDIA_BUTTON));
	}

	/**
	 * File managers, readers and messengers take media keys as well. Not every
	 * music app says that it is one, so the others have to stay available.
	 */
	boolean isMusic(Context ctx) {
		return Build.VERSION.SDK_INT >= Build.VERSION_CODES.O
				&& category == ApplicationInfo.CATEGORY_AUDIO
				|| !ctx.getPackageManager().queryIntentActivities(new Intent(
						Intent.ACTION_MAIN).addCategory(
						Intent.CATEGORY_APP_MUSIC).setPackage(
						receiver.getPackageName()), 0).isEmpty();
	}

	private static List<MusicApp> query(Context ctx, Intent intent) {
		final List<MusicApp> ret = new ArrayList<MusicApp>();
		final PackageManager manager = ctx.getPackageManager();
		for (ResolveInfo info : manager.queryBroadcastReceivers(intent, 0)) {
			final ActivityInfo receiver = info.activityInfo;
			if (receiver.exported && receiver.permission == null
					&& ret.stream().noneMatch(app -> app.receiver
							.getPackageName().equals(receiver.packageName))) {
				ret.add(new MusicApp(new ComponentName(receiver.packageName,
						receiver.name), receiver.applicationInfo.loadLabel(
						manager).toString(), Build.VERSION.SDK_INT
						>= Build.VERSION_CODES.O ? receiver.applicationInfo.category
						: UNDEFINED));
			}
		}
		ret.sort((a, b) -> a.name.compareToIgnoreCase(b.name));
		return ret;
	}

	/** @return null if none is chosen or it is gone */
	static MusicApp find(Context ctx, String packageName) {
		if (packageName.isEmpty()) {
			return null;
		}
		// on every tap: not the names of all the others
		final List<MusicApp> found = query(ctx, new Intent(
				Intent.ACTION_MEDIA_BUTTON).setPackage(packageName));
		return found.isEmpty() ? null : found.get(0);
	}

	private MusicApp(ComponentName receiver, String name, int category) {
		this.receiver = receiver;
		this.name = name;
		this.category = category;
	}

	final ComponentName receiver;
	final String name;
	/** of {@link ApplicationInfo} */
	private final int category;

	private static final int UNDEFINED = -1;
}
