package me.aap.fermata.addon.web.yt;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.os.Looper;
import android.os.SystemClock;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import androidx.appcompat.widget.AppCompatTextView;

import me.aap.fermata.addon.web.R;
import me.aap.fermata.util.ParkedGate;
import me.aap.fermata.util.Utils;
import me.aap.utils.log.Log;

@SuppressLint("ViewConstructor")
class YoutubeParkedCover extends AppCompatTextView {
	private final Runnable update = this::update;
	private final Runnable changed = () -> {
		if (Looper.myLooper() == Looper.getMainLooper()) update();
		else post(update);
	};

	private YoutubeParkedCover(Context ctx) {
		super(ctx);
		setBackgroundColor(Color.BLACK);
		setTextColor(Color.WHITE);
		setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
		setGravity(Gravity.CENTER_HORIZONTAL | Gravity.TOP);
		setText(Utils.dynCtx(ctx).getString(R.string.yt_parked_cover));
	}

	@SuppressLint("ClickableViewAccessibility")
	static void install(YoutubeWebView web, YoutubeVideoView video) {
		ViewGroup root = (ViewGroup) web.getParent();
		YoutubeParkedCover pages = new YoutubeParkedCover(web.getContext());
		pages.setOnTouchListener((v, e) -> {
			if (web.getWebChromeClient() instanceof YoutubeChromeClient c) c.onTheatreTouch(v, e);
			return true;
		});
		root.addView(pages, root.indexOfChild(web) + 1, web.getLayoutParams());
		YoutubeParkedCover full = new YoutubeParkedCover(web.getContext());
		full.setOnTouchListener((v, e) -> {
			if (web.getWebChromeClient() instanceof YoutubeChromeClient c) c.onTouchEvent(v, e);
			return true;
		});
		((ViewGroup) video.getChildAt(0)).addView(full, new ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT));
	}

	@Override
	protected void onMeasure(int w, int h) {
		int pad = Math.round(24 * getResources().getDisplayMetrics().density);
		setPadding(pad, MeasureSpec.getSize(h) / 4, pad, 0);
		super.onMeasure(w, h);
	}

	@Override
	protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		ParkedGate.addListener(changed);
		update();
	}

	@Override
	protected void onDetachedFromWindow() {
		ParkedGate.removeListener(changed);
		removeCallbacks(update);
		setVisibility(View.VISIBLE);
		super.onDetachedFromWindow();
	}

	private void update() {
		removeCallbacks(update);
		long left = ParkedGate.current().remaining(SystemClock.elapsedRealtime());
		int vis = (left == 0) ? View.GONE : View.VISIBLE;
		if (vis != getVisibility()) Log.i("Parked cover ", (left == 0) ? "off" : "on");
		setVisibility(vis);
		if (left > 0) postDelayed(update, left);
	}
}
