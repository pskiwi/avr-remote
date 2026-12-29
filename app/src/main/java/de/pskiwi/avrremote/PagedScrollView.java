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

import java.util.function.IntConsumer;

import android.content.Context;
import android.util.AttributeSet;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.HorizontalScrollView;
import android.widget.ScrollView;

/**
 * Seiten zum Wischen: jede ScrollView der Reihe darin ist so breit wie das Fenster,
 * und nach dem Loslassen steht immer genau eines da. Ersetzt ViewPager, den es
 * nur in AndroidX gibt.
 */
public final class PagedScrollView extends HorizontalScrollView {

	public PagedScrollView(Context context, AttributeSet attrs) {
		super(context, attrs);
	}

	/** Meldet die Seite, die ueberwiegend zu sehen ist. */
	void init(int firstPage, IntConsumer listener) {
		page = firstPage;
		this.listener = listener;
		updateFocus();
		listener.accept(page);
	}

	int getPage() {
		return page;
	}

	int getPageCount() {
		return getRow().getChildCount();
	}

	void show(int newPage) {
		smoothScrollTo(limit(newPage) * getWidth(), 0);
	}

	@Override
	protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
		final int width = MeasureSpec.getSize(widthMeasureSpec);
		final ViewGroup row = getRow();
		for (int i = 0; i < row.getChildCount(); i++) {
			final View child = row.getChildAt(i);
			if (child.getLayoutParams().width != width) {
				child.getLayoutParams().width = width;
				child.forceLayout();
				row.forceLayout();
			}
		}
		super.onMeasure(widthMeasureSpec, heightMeasureSpec);
	}

	@Override
	protected void onLayout(boolean changed, int l, int t, int r, int b) {
		// Die Seite bleibt, auch wenn sie jetzt anders breit ist. super stellt
		// sonst die Position in Pixeln wieder her.
		final int keep = page;
		super.onLayout(changed, l, t, r, b);
		if (r - l != laidOutWidth) {
			laidOutWidth = r - l;
			scrollTo(keep * laidOutWidth, 0);
		}
	}

	@Override
	protected void onScrollChanged(int l, int t, int oldl, int oldt) {
		super.onScrollChanged(l, t, oldl, oldt);
		if (listener == null || laidOutWidth == 0
				|| laidOutWidth != getWidth()) {
			return;
		}
		final int current = limit((l + laidOutWidth / 2) / laidOutWidth);
		if (current != page) {
			page = current;
			updateFocus();
			listener.accept(page);
		}
	}

	@Override
	public boolean onTouchEvent(MotionEvent ev) {
		flung = false;
		final boolean ret = super.onTouchEvent(ev);
		final int action = ev.getActionMasked();
		if (!flung && (action == MotionEvent.ACTION_UP
				|| action == MotionEvent.ACTION_CANCEL)) {
			show(page);
		}
		return ret;
	}

	/**
	 * Ein Schwung reicht genau bis zur naechsten Seite. Ein langsames
	 * Verschieben ist keiner, dann entscheidet onTouchEvent nach der Stelle.
	 */
	@Override
	public void fling(int velocityX) {
		if (Math.abs(velocityX) < FLING_DP
				* getResources().getDisplayMetrics().density) {
			return;
		}
		flung = true;
		final int width = getWidth();
		show(velocityX > 0 ? getScrollX() / width + 1
				: (getScrollX() + width - 1) / width - 1);
	}

	/** Pfeiltasten blaettern, statt die halbe Seite zu schieben. */
	@Override
	public boolean arrowScroll(int direction) {
		final int next = page + (direction == FOCUS_RIGHT ? 1 : -1);
		if (next != limit(next)) {
			return false;
		}
		show(next);
		return true;
	}

	@Override
	public boolean pageScroll(int direction) {
		return arrowScroll(direction);
	}

	/** Auf und ab schiebt die Seite, falls sie hoeher ist als das Fenster. */
	@Override
	public boolean executeKeyEvent(KeyEvent event) {
		return super.executeKeyEvent(event) || ((ScrollView) getRow()
				.getChildAt(page)).executeKeyEvent(event);
	}

	/**
	 * Tastatur und TalkBack erreichen nur die sichtbare Seite, sonst landete
	 * der Fokus auf einer, die man nicht sieht.
	 */
	private void updateFocus() {
		final ViewGroup row = getRow();
		for (int i = 0; i < row.getChildCount(); i++) {
			final ViewGroup child = (ViewGroup) row.getChildAt(i);
			final boolean visible = i == page;
			child.setFocusable(false);
			child.setDescendantFocusability(visible ? FOCUS_AFTER_DESCENDANTS
					: FOCUS_BLOCK_DESCENDANTS);
			child.setImportantForAccessibility(
					visible ? IMPORTANT_FOR_ACCESSIBILITY_AUTO
							: IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
		}
	}

	private ViewGroup getRow() {
		return (ViewGroup) getChildAt(0);
	}

	private int limit(int p) {
		return Math.max(0, Math.min(getPageCount() - 1, p));
	}

	/** Pro Sekunde */
	private static final int FLING_DP = 300;

	private int page;
	private int laidOutWidth;
	private boolean flung;
	private IntConsumer listener;
}
