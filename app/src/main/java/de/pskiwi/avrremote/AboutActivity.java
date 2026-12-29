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
 * Zwei Menuepunkte, ein Bildschirm mit Reitern: "Hilfe" zeigt die
 * Funktionen, die Problemloesung und was seit 1.9.0 umgezogen ist, "Ueber"
 * die Angaben zur App und die Neuigkeiten.
 */
public final class AboutActivity extends TabActivity {

	public static final String HELP = "help";
	/** Die Hilfe, aufgeschlagen bei "Wo ist was?" */
	public static final String MOVED = "moved";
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
		if (HELP.equals(page) || MOVED.equals(page)) {
			setTitle(R.string.Help);
			// welche Datei, sagt die Sprache
			initTab(R.id.info_tab1, R.id.info_page1,
					getString(R.string.HelpFeaturesFile),
					getString(R.string.HelpFeatures));
			// die Einfuehrung nach dem Update sucht man auch hier
			initTour(R.id.btnHelpNews);
			initTab(R.id.info_tab2, R.id.info_page2,
					getString(R.string.HelpProblemsFile),
					getString(R.string.HelpProblems));
			final String movedFile = getString(R.string.HelpMovedFile);
			initTab(R.id.info_page3, R.id.info_page3, movedFile,
					getString(R.string.HelpMoved));
			if (MOVED.equals(page)) {
				getTabHost().setCurrentTabByTag(movedFile);
			}
		} else {
			setTitle(R.string.AboutApp);
			initTab(R.id.info_tab1, R.id.info_page1, ABOUT,
					getString(R.string.About));
			final String newsFile = getString(R.string.WhatsNewFile);
			initTab(R.id.info_tab2, R.id.info_page2, newsFile,
					getString(R.string.WhatsNew));
			initTour(R.id.btnNews);
			if (WHATS_NEW.equals(page)) {
				getTabHost().setCurrentTabByTag(newsFile);
			}
		}

		findViewById(R.id.btnAboutOk).setOnClickListener(new OnClickListener() {
			public void onClick(View v) {
				finish();
			}
		});
	}

	private void initTour(int buttonId) {
		final View news = findViewById(buttonId);
		news.setVisibility(View.VISIBLE);
		news.setOnClickListener(v -> startActivity(NewsActivity
				.createIntent(this)));
	}

	private void initTab(int contentId, int webviewId, String toShow,
			String title) {
		// http://code.google.com/p/android/issues/detail?id=10789 #26
		final WebViewDatabase webViewDB = WebViewDatabase.getInstance(this);
		if (webViewDB != null) {

			TabHost tabHost = getTabHost();
			tabHost.addTab(AVRTheme.createTab(tabHost, toShow, title)
					.setContent(contentId));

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

	/**
	 * Aus den Neuigkeiten oder der Auswahl des Aussehens geoeffnet, darf noch
	 * keine Verbindung entstehen, siehe KeyStyleActivity.onResume().
	 */
	@Override
	protected void onResume() {
		super.onResume();
		if (AVRSettings.isLookChosen(this)) {
			getApp().activityResumed(this);
		}
	}

	@Override
	protected void onPause() {
		super.onPause();
		if (AVRSettings.isLookChosen(this)) {
			getApp().activityPaused(this);
		}
	}

}
