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
import android.graphics.Rect;
import android.os.Bundle;
import android.view.ContextThemeWrapper;
import android.view.InputDevice;
import android.view.LayoutInflater;
import android.view.MotionEvent;
import android.view.ScaleGestureDetector;
import android.view.ViewGroup;
import android.widget.ImageView;
import de.pskiwi.avrremote.extender.SwitchImageButtonExtender;

/**
 * Den Ausschnitt des eigenen Bildes mit den Fingern waehlen. Das Bild liegt wie
 * auf dem Hauptbildschirm hinter dem ganzen Fenster, darueber stehen dessen
 * Tasten blass, damit man sieht, was sie verdecken.
 *
 * Das Ergebnis geht an KeyStyleActivity, gespeichert wird es erst dort.
 */
public final class ImageCropActivity extends Activity {

	static Intent createIntent(Context ctx, String image, String crop,
			KeyStyle style) {
		return new Intent(ctx, ImageCropActivity.class).putExtra(IMAGE, image)
				.putExtra(CROP, crop).putExtra(STYLE, style.name());
	}

	/** null, wenn abgebrochen wurde */
	static String getResult(int resultCode, Intent data) {
		return resultCode == RESULT_OK && data != null ? data
				.getStringExtra(CROP) : null;
	}

	@Override
	protected void onCreate(Bundle savedInstanceState) {
		super.onCreate(savedInstanceState);
		setContentView(R.layout.image_crop);
		EdgeToEdge.apply(this);
		ScreenTitle.init(findViewById(android.R.id.content),
				getString(R.string.CropImage), this::finish);
		addPreview();

		image = ((AVRApplication) getApplication()).getAvrTheme().getOwnImage(
				this, getIntent().getStringExtra(IMAGE),
				savedInstanceState != null ? savedInstanceState.getString(CROP)
						: getIntent().getStringExtra(CROP));
		if (image == null) {
			// inzwischen geloescht oder die Freigabe ist weg
			finish();
			return;
		}
		getWindow().setBackgroundDrawable(image);

		scaleDetector = new ScaleGestureDetector(this,
				new ScaleGestureDetector.SimpleOnScaleGestureListener() {
					@Override
					public boolean onScale(ScaleGestureDetector detector) {
						transform(0, 0, detector.getScaleFactor(),
								detector.getFocusX(), detector.getFocusY());
						return true;
					}
				});
		// Doppeltippen und Ziehen vergroesserte sonst, waehrend onTouchEvent
		// zugleich verschiebt
		scaleDetector.setQuickScaleEnabled(false);
		findViewById(R.id.btnCropDone).setOnClickListener(v -> {
			setResult(RESULT_OK,
					new Intent().putExtra(CROP, image.getCrop().toString()));
			finish();
		});
	}

	@Override
	protected void onResume() {
		super.onResume();
		if (getIntent().getBooleanExtra(CONNECTED, false)) {
			((AVRApplication) getApplication()).activityResumed(this);
		}
	}

	@Override
	protected void onPause() {
		super.onPause();
		if (getIntent().getBooleanExtra(CONNECTED, false)) {
			((AVRApplication) getApplication()).activityPaused(this);
		}
	}

	@Override
	protected void onSaveInstanceState(Bundle outState) {
		super.onSaveInstanceState(outState);
		if (image != null) {
			outState.putString(CROP, image.getCrop().toString());
		}
	}

	private void addPreview() {
		final ContextThemeWrapper styled = new ContextThemeWrapper(this,
				R.style.AVRActivity);
		KeyStyle.fromString(getIntent().getStringExtra(STYLE)).applyTo(
				styled.getTheme());
		final LayoutInflater inflater = LayoutInflater.from(styled);
		final ViewGroup keys = findViewById(R.id.cropKeys);
		// so hoch wie im Hauptbildschirm und nicht auf den Platz gedehnt
		keys.addView(inflater.inflate(R.layout.remote, keys, false),
				ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		inflater.inflate(R.layout.macro_panel, findViewById(R.id.cropMacros));
		final ImageView power = keys.findViewById(R.id.btnZone);
		power.setImageResource(R.drawable.power);
		SwitchImageButtonExtender.showPower(power, true, true);
		((ImageView) keys.findViewById(R.id.btnMute))
				.setImageResource(R.drawable.volume_mute);
		KeyStyleActivity.passTouchesOn(findViewById(R.id.cropPreview));
	}

	/** Alles, was keine Taste genommen hat, in Koordinaten des Fensters. */
	@Override
	public boolean onTouchEvent(MotionEvent event) {
		if (image == null) {
			return super.onTouchEvent(event);
		}
		scaleDetector.onTouchEvent(event);
		final int action = event.getActionMasked();
		// Mitte der Finger, ohne den, der gerade abhebt
		final int lifted = action == MotionEvent.ACTION_POINTER_UP ? event
				.getActionIndex() : -1;
		float x = 0;
		float y = 0;
		int count = 0;
		for (int i = 0; i < event.getPointerCount(); i++) {
			if (i != lifted) {
				x += event.getX(i);
				y += event.getY(i);
				count++;
			}
		}
		x /= count;
		y /= count;
		if (action == MotionEvent.ACTION_MOVE) {
			transform(x - lastX, y - lastY, 1, x, y);
		}
		lastX = x;
		lastY = y;
		return true;
	}

	/** Das Mausrad, die Maus hat keinen zweiten Finger. */
	@Override
	public boolean onGenericMotionEvent(MotionEvent event) {
		if (image == null || event.getActionMasked() != MotionEvent.ACTION_SCROLL
				|| !event.isFromSource(InputDevice.SOURCE_CLASS_POINTER)) {
			return super.onGenericMotionEvent(event);
		}
		transform(0, 0, (float) Math.pow(1.1,
				event.getAxisValue(MotionEvent.AXIS_VSCROLL)), event.getX(),
				event.getY());
		return true;
	}

	private void transform(float dx, float dy, float factor, float x, float y) {
		final Rect bounds = image.getBounds();
		if (!bounds.isEmpty()) {
			image.transform(dx, dy, factor, x - bounds.exactCenterX(), y
					- bounds.exactCenterY());
		}
	}

	private static final String IMAGE = "image";
	private static final String CROP = "crop";
	private static final String STYLE = "style";
	/** Die Verbindung bestehen lassen, siehe KeyStyleActivity.onResume() */
	static final String CONNECTED = "connected";

	private OwnImageDrawable image;
	private ScaleGestureDetector scaleDetector;
	private float lastX;
	private float lastY;
}
