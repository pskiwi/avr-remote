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

import android.app.job.JobInfo;
import android.app.job.JobParameters;
import android.app.job.JobScheduler;
import android.app.job.JobService;
import android.content.ComponentName;
import android.content.Context;
import de.pskiwi.avrremote.AVRApplication;
import de.pskiwi.avrremote.log.Logger;

/**
 * Takes a failure off the widget again. Nobody asks the receiver in the
 * background, so without it the red edge would stay until the next tap, long
 * after everything works again.
 */
public final class WidgetFailureJob extends JobService {

	static void schedule(Context ctx, WidgetStatus failure) {
		final JobInfo.Builder job = new JobInfo.Builder(JOB_ID,
				new ComponentName(ctx, WidgetFailureJob.class))
				.setMinimumLatency(SHOW_FOR);
		if (failure == WidgetStatus.OtherNetwork) {
			// back in a Wi-Fi, maybe at home
			job.setRequiredNetworkType(JobInfo.NETWORK_TYPE_UNMETERED);
		}
		try {
			ctx.getSystemService(JobScheduler.class).schedule(job.build());
		} catch (RuntimeException x) {
			// the other side is a system service, that must not stop the app
			Logger.error("widget: no job", x);
		}
	}

	static void cancel(Context ctx) {
		ctx.getSystemService(JobScheduler.class).cancel(JOB_ID);
	}

	@Override
	public boolean onStartJob(JobParameters params) {
		((AVRApplication) getApplication()).getWidgetController()
				.forgetFailure();
		return false;
	}

	@Override
	public boolean onStopJob(JobParameters params) {
		return false;
	}

	private static final int JOB_ID = 1;
	private static final long SHOW_FOR = 60000;
}
