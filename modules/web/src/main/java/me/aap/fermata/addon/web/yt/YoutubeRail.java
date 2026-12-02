package me.aap.fermata.addon.web.yt;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.net.Uri;
import android.text.TextPaint;
import android.util.AttributeSet;
import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Nullable;

import me.aap.fermata.addon.web.R;

public class YoutubeRail extends LinearLayout {
	private final Paint divider = new Paint();
	private final OnLayoutChangeListener sizeListener = (v, l, t, r, b, ol, ot, or, ob) -> apply(YtMetrics.of(v));
	private YtMetrics metrics;
	private boolean listening;
	private boolean voice;

	public YoutubeRail(Context context, @Nullable AttributeSet attrs) {
		super(context, attrs);
		divider.setColor(0x33FFFFFF);
		setWillNotDraw(false);
	}

	@Override
	protected void onFinishInflate() {
		super.onFinishInflate();
		findViewById(R.id.yt_nav_you).setOnLongClickListener(v -> {
			View s = findViewById(R.id.yt_nav_settings);
			return (s.getVisibility() != VISIBLE) && s.performClick();
		});
	}

	@Override
	protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		View parent = (View) getParent();
		parent.addOnLayoutChangeListener(sizeListener);
		apply(YtMetrics.of(parent));
	}

	@Override
	protected void onDetachedFromWindow() {
		((View) getParent()).removeOnLayoutChangeListener(sizeListener);
		super.onDetachedFromWindow();
	}

	private void apply(YtMetrics m) {
		if (m.sameAs(metrics)) return;
		metrics = m;
		boolean land = m.isLandscape();
		setOrientation(land ? VERTICAL : HORIZONTAL);
		FrameLayout.LayoutParams rp = (FrameLayout.LayoutParams) getLayoutParams();
		rp.width = land ? railWidth() : LayoutParams.MATCH_PARENT;
		rp.height = land ? LayoutParams.MATCH_PARENT : railHeight();
		rp.gravity = land ? Gravity.START : Gravity.BOTTOM;
		setLayoutParams(rp);
		findViewById(R.id.yt_nav_history).setVisibility(m.showHistory() ? VISIBLE : GONE);
		findViewById(R.id.yt_nav_settings).setVisibility(m.showSettings() ? VISIBLE : GONE);
		int icon = m.px(m.iconSize());

		for (int i = 0; i < getChildCount(); i++) {
			if (!(getChildAt(i) instanceof LinearLayout item)) continue;
			LayoutParams lp = (LayoutParams) item.getLayoutParams();
			lp.width = land ? LayoutParams.MATCH_PARENT : 0;
			lp.height = land ? 0 : LayoutParams.MATCH_PARENT;
			lp.weight = 1;
			item.setLayoutParams(lp);

			for (int j = 0; j < item.getChildCount(); j++) {
				View c = item.getChildAt(j);
				if (c instanceof TextView t) {
					t.setVisibility(m.hasLabels() ? VISIBLE : GONE);
					fitLabel(t);
				} else if (c instanceof ImageView) {
					ViewGroup.LayoutParams ip = c.getLayoutParams();
					ip.width = ip.height = icon;
					c.setLayoutParams(ip);
				}
			}
		}

		layoutPages();
		invalidate();
	}

	private void fitLabel(TextView t) {
		if ((metrics == null) || !metrics.hasLabels()) return;
		DisplayMetrics dm = getResources().getDisplayMetrics();
		float sp = metrics.labelSize();
		float avail = metrics.px(metrics.labelWidth());
		TextPaint p = new TextPaint(t.getPaint());
		p.setTextSize(TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_SP, sp, dm));
		float width = p.measureText(t.getText().toString());
		if (width > avail) sp = Math.max(14f, sp * avail / width);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
	}

	void setListening(boolean on) {
		if (listening == on) return;
		listening = on;
		View search = findViewById(R.id.yt_nav_search);
		search.setSelected(on);
		TextView label = (TextView) ((LinearLayout) search).getChildAt(1);
		label.setText(on ? R.string.yt_listening : voice ? R.string.yt_voice : R.string.yt_search);
		fitLabel(label);
	}

	void setVoice(boolean on) {
		if (voice == on) return;
		voice = on;
		LinearLayout search = findViewById(R.id.yt_nav_search);
		((ImageView) search.getChildAt(0)).setImageResource(on ? R.drawable.yt_mic : R.drawable.yt_nav_search);
		if (listening) return;
		TextView label = (TextView) search.getChildAt(1);
		label.setText(on ? R.string.yt_voice : R.string.yt_search);
		fitLabel(label);
	}

	private boolean isLandscape() {
		return (metrics != null) && metrics.isLandscape();
	}

	private int railWidth() {
		return metrics.px(metrics.railWidth());
	}

	private int railHeight() {
		return metrics.px(metrics.barHeight());
	}

	void update(boolean show, boolean canGoBack, @Nullable String url) {
		setVisibility(show ? VISIBLE : GONE);
		findViewById(R.id.yt_nav_back).setEnabled(canGoBack);
		String path = (url == null) ? null : Uri.parse(url).getPath();
		if ((path == null) || path.isEmpty()) path = "/";
		else if ((path.length() > 1) && path.endsWith("/")) path = path.substring(0, path.length() - 1);
		findViewById(R.id.yt_nav_search).setSelected(listening || path.equals("/results"));
		View history = findViewById(R.id.yt_nav_history);
		boolean hist = path.equals("/feed/history");
		findViewById(R.id.yt_nav_home).setSelected(!listening && path.equals("/"));
		findViewById(R.id.yt_nav_subscriptions).setSelected(!listening && path.equals("/feed/subscriptions"));
		history.setSelected(!listening && hist);
		findViewById(R.id.yt_nav_you).setSelected(!listening && (path.equals("/feed/you") ||
				path.equals("/feed/library") || (hist && (history.getVisibility() != VISIBLE))));
		layoutPages();
	}

	private void layoutPages() {
		View pages = ((View) getParent()).findViewById(R.id.ytWebView);
		if ((pages == null) || (metrics == null)) return;
		FrameLayout.LayoutParams pp = (FrameLayout.LayoutParams) pages.getLayoutParams();
		boolean shown = getVisibility() == VISIBLE;
		int start = (shown && isLandscape()) ? railWidth() : 0;
		int bottom = (shown && !isLandscape()) ? railHeight() : 0;
		if ((pp.getMarginStart() == start) && (pp.bottomMargin == bottom)) return;
		pp.setMarginStart(start);
		pp.bottomMargin = bottom;
		pages.setLayoutParams(pp);
	}

	@Override
	protected void onDraw(Canvas canvas) {
		super.onDraw(canvas);
		int w = getWidth();
		int h = getHeight();
		int line = Math.max(1, Math.round(getResources().getDisplayMetrics().density));

		if (!isLandscape()) canvas.drawRect(0, 0, w, line, divider);
		else if (getLayoutDirection() == LAYOUT_DIRECTION_RTL) canvas.drawRect(0, 0, line, h, divider);
		else canvas.drawRect(w - line, 0, w, h, divider);
	}
}
