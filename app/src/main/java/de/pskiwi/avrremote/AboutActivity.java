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

import java.io.IOException;
import java.io.InputStream;
import java.util.Scanner;

import android.app.TabActivity;
import android.content.Context;
import android.content.Intent;
import android.os.Bundle;
import android.view.View;
import android.view.View.OnClickListener;
import android.webkit.WebView;
import android.webkit.WebViewDatabase;
import android.widget.TabHost;
import android.widget.Toast;
import de.pskiwi.avrremote.log.Logger;

/**
 * Zwei Menuepunkte, ein Bildschirm: "Hilfe" zeigt nur die FAQ, "Ueber" die
 * Angaben zur App und daneben die Neuigkeiten.
 */
public final class AboutActivity extends TabActivity {

	public static final String HELP = "faq";
	public static final String ABOUT = "about";
	public static final String WHATS_NEW = "whatsnew";

	public static Intent createIntent(Context ctx, String page) {
		return new Intent(ctx, AboutActivity.class).putExtra(TO_SHOW, page);
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.infotabhost);
		EdgeToEdge.apply(this);

		final String page = getIntent().getStringExtra(TO_SHOW);
		if (HELP.equals(page)) {
			setTitle(R.string.Help);
			initTab(R.id.info_faq, HELP, getString(R.string.Help));
			// ein einzelner Reiter saehe aus, als fehlten die anderen
			getTabWidget().setVisibility(View.GONE);
			findViewById(R.id.info_title).setVisibility(View.VISIBLE);
		} else {
			setTitle(R.string.AboutApp);
			initTab(R.id.info_about, ABOUT, getString(R.string.About));
			initTab(R.id.info_whatsnew, WHATS_NEW,
					getString(R.string.WhatsNew));
			if (WHATS_NEW.equals(page)) {
				getTabHost().setCurrentTabByTag(WHATS_NEW);
			}
		}

		findViewById(R.id.btnAboutOk).setOnClickListener(new OnClickListener() {
			public void onClick(View v) {
				finish();
			}
		});
	}

	private void initTab(int webviewId, String toShow, String title) {
		// http://code.google.com/p/android/issues/detail?id=10789 #26
		final WebViewDatabase webViewDB = WebViewDatabase.getInstance(this);
		if (webViewDB != null) {

			TabHost tabHost = getTabHost();
			tabHost.addTab(AVRTheme.createTab(tabHost, toShow, title)
					.setContent(webviewId));

			final WebView webview = (WebView) findViewById(webviewId);
			// sonst blitzt es weiss auf, bis die Seite geladen ist
			webview.setBackgroundColor(getColor(R.color.background));
			if (ABOUT.equals(toShow)) {
				webview.loadDataWithBaseURL(ASSETS, loadAbout(), "text/html",
						"utf-8", null);
			} else {
				webview.loadUrl(ASSETS + toShow + ".html");
			}
		} else {
			Toast.makeText(
					this,
					"Could not display [" + toShow + "]. Please reinstall App.",
					Toast.LENGTH_LONG).show();
			Logger.error("could not create WebViewDatabase [" + toShow
					+ "] issue:10789", null);
		}

	}

	/** about.html mit der Versionsnummer an ihrer Stelle. */
	private String loadAbout() {
		try (InputStream in = getAssets().open("about.html");
				Scanner scanner = new Scanner(in, "UTF-8")
						.useDelimiter("\\A")) {
			return scanner.next().replace("$version$",
					BuildConfig.VERSION_NAME);
		} catch (IOException e) {
			Logger.error("about.html", e);
			return "";
		}
	}

	private static final String TO_SHOW = "toShow";
	private static final String ASSETS = "file:///android_asset/";

	private AVRApplication getApp() {
		return (AVRApplication) getApplication();
	}

	@Override
	protected void onResume() {
		super.onResume();
		getApp().activityResumed(this);
	}

	@Override
	protected void onPause() {
		super.onPause();
		getApp().activityPaused(this);
	}

}
