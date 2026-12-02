package me.aap.fermata.addon.web.yt;

import android.animation.ValueAnimator;
import android.view.View;
import android.view.animation.Interpolator;
import android.view.animation.PathInterpolator;

import androidx.annotation.Nullable;

import me.aap.fermata.util.CrashLog;

final class YtMotion {
	static final Interpolator STANDARD = new PathInterpolator(0.2f, 0f, 0f, 1f);
	static final Interpolator STANDARD_DECEL = new PathInterpolator(0f, 0f, 0f, 1f);
	static final Interpolator STANDARD_ACCEL = new PathInterpolator(0.3f, 0f, 1f, 1f);
	static final Interpolator EMPHASIZED_DECEL = new PathInterpolator(0.05f, 0.7f, 0.1f, 1f);
	static final Interpolator EMPHASIZED_ACCEL = new PathInterpolator(0.3f, 0f, 0.8f, 0.15f);

	private YtMotion() {
	}

	static boolean off() {
		return !ValueAnimator.areAnimatorsEnabled();
	}

	static boolean moving() {
		return CrashLog.carMoving;
	}

	static void fadeIn(View v, long ms, Interpolator i) {
		v.animate().cancel();
		v.setVisibility(View.VISIBLE);
		if (off()) {
			v.setAlpha(1f);
			v.setTranslationX(0f);
			v.setTranslationY(0f);
			return;
		}
		v.animate().alpha(1f).translationX(0f).translationY(0f).setDuration(ms).setInterpolator(i).withLayer()
				.setListener(null).withEndAction(null).start();
	}

	static void fadeOut(View v, long ms, Interpolator i, float dx, float dy, @Nullable Runnable end) {
		v.animate().cancel();
		if (off()) {
			v.setAlpha(0f);
			if (end != null) end.run();
			return;
		}
		v.animate().alpha(0f).translationX(dx).translationY(dy).setDuration(ms).setInterpolator(i).withLayer()
				.withEndAction(end).start();
	}
}
