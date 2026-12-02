package me.aap.fermata.addon.web.yt;

import android.animation.AnimatorSet;
import android.animation.ObjectAnimator;
import android.animation.ValueAnimator;
import android.content.Context;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import me.aap.fermata.addon.web.R;
import me.aap.fermata.ui.activity.MainActivityDelegate;

class YoutubeListening extends FrameLayout implements MainActivityDelegate.SpeechView {
	private static final long PULSE_MS = 1400;
	private final TextView words;
	private final AnimatorSet pulse = new AnimatorSet();

	private YoutubeListening(Context ctx, YtMetrics m, Runnable cancel) {
		super(ctx);
		int space = getResources().getDimensionPixelSize(R.dimen.yt_space);
		int text = ctx.getColor(R.color.yt_text);
		int accent = ctx.getColor(R.color.yt_accent);
		setBackgroundColor(ctx.getColor(R.color.yt_scrim));
		setClickable(true);
		setOnClickListener(v -> cancel.run());

		LinearLayout col = new LinearLayout(ctx);
		col.setOrientation(LinearLayout.VERTICAL);
		col.setGravity(Gravity.CENTER_HORIZONTAL);
		addView(col, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.CENTER));

		int disc = m.px(m.listenDisc());
		int ringSize = Math.round(disc * 1.6f);
		FrameLayout mic = new FrameLayout(ctx);
		View ring = new View(ctx);
		GradientDrawable rd = new GradientDrawable();
		rd.setShape(GradientDrawable.OVAL);
		rd.setColor(accent);
		ring.setBackground(rd);
		mic.addView(ring, new LayoutParams(disc, disc, Gravity.CENTER));
		ImageView icon = new ImageView(ctx);
		GradientDrawable dd = new GradientDrawable();
		dd.setShape(GradientDrawable.OVAL);
		dd.setColor(accent);
		icon.setBackground(dd);
		icon.setImageResource(R.drawable.yt_mic);
		icon.setImageTintList(ColorStateList.valueOf(text));
		icon.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
		int pad = disc / 4;
		icon.setPadding(pad, pad, pad, pad);
		icon.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
		mic.addView(icon, new LayoutParams(disc, disc, Gravity.CENTER));
		col.addView(mic, new LinearLayout.LayoutParams(ringSize, ringSize));

		ObjectAnimator sx = ObjectAnimator.ofFloat(ring, View.SCALE_X, 1f, 1.6f);
		ObjectAnimator sy = ObjectAnimator.ofFloat(ring, View.SCALE_Y, 1f, 1.6f);
		ObjectAnimator a = ObjectAnimator.ofFloat(ring, View.ALPHA, 0.45f, 0f);
		for (ObjectAnimator o : new ObjectAnimator[]{sx, sy, a}) {
			o.setRepeatCount(ValueAnimator.INFINITE);
			o.setDuration(PULSE_MS);
		}
		pulse.playTogether(sx, sy, a);

		TextView title = label(ctx, R.string.yt_listening, m.listenTitle(), text);
		title.setTypeface(Typeface.DEFAULT_BOLD);
		LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,
				LayoutParams.WRAP_CONTENT);
		tp.topMargin = (m.isComfortable() ? 3 : 2) * space;
		col.addView(title, tp);

		words = label(ctx, R.string.yt_listening_hint, m.listenWords(),
				ctx.getColor(R.color.yt_text_secondary));
		words.setMaxLines(2);
		words.setEllipsize(TextUtils.TruncateAt.START);
		LinearLayout.LayoutParams wp = new LinearLayout.LayoutParams(LayoutParams.MATCH_PARENT,
				LayoutParams.WRAP_CONTENT);
		wp.topMargin = space;
		wp.leftMargin = wp.rightMargin = 4 * space;
		col.addView(words, wp);

		TextView cancelBtn = label(ctx, R.string.yt_cancel, m.listenWords(), text);
		cancelBtn.setBackgroundResource(R.drawable.yt_button_bg);
		cancelBtn.setClickable(true);
		cancelBtn.setFocusable(true);
		cancelBtn.setOnClickListener(v -> cancel.run());
		int target = m.px(m.listenTarget());
		cancelBtn.setMinHeight(target);
		cancelBtn.setMinWidth(3 * target);
		cancelBtn.setPadding(4 * space, 0, 4 * space, 0);
		LinearLayout.LayoutParams cp = new LinearLayout.LayoutParams(LayoutParams.WRAP_CONTENT,
				LayoutParams.WRAP_CONTENT);
		cp.topMargin = (m.isComfortable() ? 4 : 3) * space;
		col.addView(cancelBtn, cp);
	}

	private static TextView label(Context ctx, int str, float sp, int color) {
		TextView t = new TextView(ctx);
		t.setText(str);
		t.setGravity(Gravity.CENTER);
		t.setTextColor(color);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
		return t;
	}

	static YoutubeListening show(ViewGroup parent, float scale, Runnable cancel) {
		YoutubeListening v = new YoutubeListening(parent.getContext(), YtMetrics.of(parent), cancel);
		parent.addView(v, new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT));
		v.setAlpha(0f);
		YtMotion.fadeIn(v, 200, YtMotion.STANDARD);
		if (!YtMotion.moving() && !YtMotion.off()) v.pulse.start();
		return v;
	}

	void dismiss() {
		pulse.cancel();
		ViewGroup p = (ViewGroup) getParent();
		if (p != null) p.removeView(this);
	}

	@Override
	public void onSpeechReady() {
	}

	@Override
	public void onSpeechText(String text) {
		words.setText(text);
		words.setTextColor(getContext().getColor(R.color.yt_text));
	}
}
