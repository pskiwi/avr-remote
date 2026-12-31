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
import android.content.Intent;
import android.graphics.Outline;
import android.os.Bundle;
import android.text.SpannableString;
import android.text.style.BulletSpan;
import android.view.ContextThemeWrapper;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewOutlineProvider;
import android.widget.Button;
import android.widget.ImageView;
import android.widget.TextView;
import de.pskiwi.avrremote.extender.SwitchImageButtonExtender;

/**
 * Was eine grosse Version gebracht hat, als Seiten zum Wischen mit je einem Bild
 * und einem Satz. Die Bilder bestehen aus den echten Tasten und Hintergruenden.
 *
 * Einmal nach dem Update auf VERSION_CODE oder darueber hinweg, danach ueber
 * "Hilfe" oder "Ueber AVR-Remote", "Neuigkeiten". Alle Versionen stehen in
 * whatsnew.html.
 *
 * Ist das Aussehen noch nicht gewaehlt, laufen die Seiten vor AVRRemote und
 * fuehren zur Auswahl (KeyStyleActivity) statt zu "Fertig".
 */
public final class NewsActivity extends Activity {

	/** versionCode der Version, von der die Seiten handeln. */
	private static final int VERSION_CODE = 140;

	/** Wer von dieser Version kommt, kennt die Seiten noch nicht. */
	static boolean isNewFor(int previousVersion) {
		return previousVersion < VERSION_CODE;
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.news);
		EdgeToEdge.apply(this);

		setTitle(R.string.NewsTitle);
		((TextView) findViewById(R.id.dialogTitle)).setText(R.string.NewsTitle);
		final View close = findViewById(R.id.btnDialogClose);
		close.setVisibility(View.VISIBLE);
		close.setOnClickListener(v -> leave());

		final ViewGroup pages = (ViewGroup) findViewById(R.id.newsRow);
		addWelcome(pages);
		addStyles(addPage(pages, R.id.newsPage1, R.string.NewsStyles,
				getString(R.string.NewsStylesText,
						getString(R.string.KeyStyleClassic),
						getString(R.string.Appearance))));
		addBackgrounds(addPage(pages, R.id.newsPage2, R.string.NewsBackgrounds,
				getString(R.string.NewsBackgroundsText)));
		final ViewGroup menu = addPage(pages, R.id.newsPage3,
				R.string.NewsMenu, getString(R.string.NewsMenuText,
						getString(R.string.HelpMoved)));
		getLayoutInflater().inflate(R.layout.news_menu, menu);
		addVolume(addPage(pages, R.id.newsPage4, R.string.NewsVolume,
				getString(R.string.NewsVolumeText)));
		addWidget(addPage(pages, R.id.newsPage5, R.string.NewsWidget,
				getString(R.string.NewsWidgetText)));
		addMore(pages);

		dots = (ViewGroup) findViewById(R.id.newsDots);
		for (int i = 0; i < pages.getChildCount(); i++) {
			getLayoutInflater().inflate(R.layout.news_dot, dots);
		}
		next = (Button) findViewById(R.id.btnNewsNext);
		pager = (PagedScrollView) findViewById(R.id.newsPager);
		next.setOnClickListener(v -> next());
		pager.init(savedInstanceState != null ? savedInstanceState.getInt(PAGE)
				: 0, this::showPosition);
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		outState.putInt(PAGE, pager.getPage());
	}

	private void next() {
		if (pager.getPage() == pager.getPageCount() - 1) {
			leave();
		} else {
			pager.show(pager.getPage() + 1);
		}
	}

	private void leave() {
		if (isBeforeLook()) {
			// Erst jetzt als gezeigt merken: wer die App vorher beendet, sieht
			// die Seiten beim naechsten Start noch einmal
			AVRSettings.isShowChangeLog(this);
			startActivity(KeyStyleActivity.createAfterNewsIntent(this));
		} else {
			finish();
		}
	}

	private boolean isBeforeLook() {
		return getIntent().getBooleanExtra(BEFORE_LOOK, false);
	}

	private void showPosition(int page) {
		final int count = dots.getChildCount();
		final float density = getResources().getDisplayMetrics().density;
		for (int i = 0; i < count; i++) {
			final View dot = dots.getChildAt(i);
			dot.setSelected(i == page);
			dot.getLayoutParams().width = Math.round((i == page ? 24 : 8)
					* density);
		}
		dots.requestLayout();
		// auf der Startseite steht er schon gross
		findViewById(R.id.dialogTitle).setVisibility(
				page == 0 ? View.INVISIBLE : View.VISIBLE);
		dots.setContentDescription(getString(R.string.NewsPosition, page + 1,
				count));
		next.setText(page < count - 1 ? R.string.NewsNext
				: isBeforeLook() ? R.string.NewsChooseLook : R.string.NewsDone);
	}

	private void addWelcome(ViewGroup pages) {
		final ViewGroup picture = addPage(pages, R.id.newsWelcome,
				R.string.NewsWelcome, getString(R.string.NewsWelcomeText));
		getLayoutInflater().inflate(R.layout.news_welcome, picture);
		((TextView) pages.findViewById(R.id.newsWelcome).findViewById(
				R.id.newsHeading)).setTextSize(32);
	}

	/** Gibt die Flaeche fuer das Bild zurueck. */
	private ViewGroup addPage(ViewGroup pages, int id, int heading,
			String text) {
		final View page = getLayoutInflater().inflate(R.layout.news_page, pages,
				false);
		page.setId(id);
		((TextView) page.findViewById(R.id.newsHeading)).setText(heading);
		((TextView) page.findViewById(R.id.newsText)).setText(text);
		pages.addView(page);
		return (ViewGroup) page.findViewById(R.id.newsPicture);
	}

	private void addStyles(ViewGroup picture) {
		final ViewGroup row = addRow(picture);
		final CharSequence[] names = getResources().getTextArray(
				R.array.keyStyleNames);
		for (KeyStyle style : KeyStyle.values()) {
			final View sample = LayoutInflater.from(styled(style)).inflate(
					R.layout.news_key, row, false);
			SwitchImageButtonExtender.showPower(
					(ImageView) sample.findViewById(R.id.newsKey), true, true);
			((TextView) sample.findViewById(R.id.newsName))
					.setText(names[style.ordinal()]);
			row.addView(sample);
		}
	}

	private void addBackgrounds(ViewGroup picture) {
		final ViewGroup row = addRow(picture);
		final String[] values = getResources().getStringArray(
				R.array.backgroundTheme);
		final CharSequence[] names = getResources().getTextArray(
				R.array.backgroundThemeNames);
		for (BackgroundTheme theme : new BackgroundTheme[] {
				BackgroundTheme.Speaker, BackgroundTheme.Fire,
				BackgroundTheme.Water }) {
			final View sample = getLayoutInflater().inflate(
					R.layout.news_background, row, false);
			showBackground(sample.findViewById(R.id.newsScreen), theme);
			for (int i = 0; i < values.length; i++) {
				if (values[i].equals(theme.name())) {
					((TextView) sample.findViewById(R.id.newsName))
							.setText(names[i]);
				}
			}
			row.addView(sample);
		}
	}

	/** With round corners */
	private void showBackground(View screen, BackgroundTheme theme) {
		final float corners = 12 * getResources().getDisplayMetrics().density;
		screen.setBackground(theme.getDrawable(this));
		screen.setOutlineProvider(new ViewOutlineProvider() {
			@Override
			public void getOutline(View v, Outline outline) {
				outline.setRoundRect(0, 0, v.getWidth(), v.getHeight(), corners);
			}
		});
		screen.setClipToOutline(true);
	}

	private void addVolume(ViewGroup picture) {
		// flach, denn Classic hat keinen Balken
		final View volume = LayoutInflater.from(styled(KeyStyle.Flat)).inflate(
				R.layout.news_volume, picture, false);
		volume.getForeground().setLevel(5500);
		picture.addView(volume);
	}

	private void addWidget(ViewGroup picture) {
		getLayoutInflater().inflate(R.layout.news_widget, picture);
		showBackground(picture.findViewById(R.id.newsScreen),
				BackgroundTheme.Water);
	}

	private void addMore(ViewGroup pages) {
		final View page = getLayoutInflater().inflate(R.layout.news_more, pages,
				false);
		final ViewGroup list = (ViewGroup) page.findViewById(R.id.newsList);
		final int gap = Math.round(12 * getResources().getDisplayMetrics().density);
		for (String item : getResources().getStringArray(R.array.newsMore)) {
			final TextView line = (TextView) getLayoutInflater().inflate(
					R.layout.news_item, list, false);
			final SpannableString text = new SpannableString(item);
			text.setSpan(new BulletSpan(gap), 0, item.length(), 0);
			line.setText(text);
			list.addView(line);
		}
		page.findViewById(R.id.newsAll).setOnClickListener(
				v -> startActivity(AboutActivity.createIntent(this,
						AboutActivity.WHATS_NEW)));
		pages.addView(page);
	}

	private ViewGroup addRow(ViewGroup picture) {
		return (ViewGroup) ((ViewGroup) getLayoutInflater().inflate(
				R.layout.news_samples, picture)).getChildAt(0);
	}

	private Context styled(KeyStyle style) {
		final ContextThemeWrapper ret = new ContextThemeWrapper(this,
				R.style.AVRActivity);
		style.applyTo(ret.getTheme());
		return ret;
	}

	static Intent createIntent(Context ctx) {
		return new Intent(ctx, NewsActivity.class);
	}

	/** Beim ersten Start nach dem Update, danach geht es zum Aussehen. */
	static Intent createStartIntent(Context ctx) {
		return createIntent(ctx).putExtra(BEFORE_LOOK, true);
	}

	/** Vor der Auswahl noch keine Verbindung, siehe KeyStyleActivity.onResume() */
	@Override
	protected void onResume() {
		super.onResume();
		if (AVRSettings.isLookChosen(this)) {
			((AVRApplication) getApplication()).activityResumed(this);
		}
	}

	@Override
	protected void onPause() {
		super.onPause();
		if (AVRSettings.isLookChosen(this)) {
			((AVRApplication) getApplication()).activityPaused(this);
		}
	}

	private static final String BEFORE_LOOK = "beforeLook";
	private static final String PAGE = "page";

	private PagedScrollView pager;
	private ViewGroup dots;
	private Button next;
}
