package me.aap.fermata.addon.web.yt;

import android.util.DisplayMetrics;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;
import android.widget.TextView;

import me.aap.fermata.addon.web.R;
import me.aap.fermata.ui.activity.MainActivityDelegate;

final class YtMetrics {
	static final int NARROW = 0;
	static final int STANDARD = 1;
	static final int WIDE = 2;
	static final int EXTRA_WIDE = 3;
	private final float density;
	private final float w;
	private final float h;
	private final float fine;
	private final int items;
	private final float item;
	private final float icon;
	private final float label;

	YtMetrics(float density, float widthDp, float heightDp, float fine) {
		this.density = density;
		w = widthDp;
		h = heightDp;
		this.fine = Math.max(0.85f, Math.min(1.25f, fine));

		if (!isLandscape()) {
			items = 7;
			item = 72;
			icon = 28 * this.fine;
			label = 14 * this.fine;
			return;
		}

		items = (h >= 588) ? 7 : (h >= 440) ? 6 : 5;
		item = h / items;
		float ic;
		float lb;
		if (item >= 96) {
			ic = 44;
			lb = 24;
		} else if (item >= 84) {
			ic = 40;
			lb = 22;
		} else if (item >= 76) {
			ic = 40;
			lb = 20;
		} else if (item >= 68) {
			ic = 36;
			lb = 18;
		} else {
			ic = 44;
			lb = 0;
		}
		ic *= this.fine;
		lb *= this.fine;
		float need = ic + 1.2f * lb;
		if (8 + need > item) {
			float f = (item - 8) / need;
			ic *= f;
			lb *= f;
		}
		icon = ic;
		label = lb;
	}

	static YtMetrics of(View root) {
		DisplayMetrics dm = root.getResources().getDisplayMetrics();
		int wpx = root.getWidth();
		int hpx = root.getHeight();
		if ((wpx <= 0) || (hpx <= 0)) {
			wpx = dm.widthPixels;
			hpx = dm.heightPixels;
		}
		MainActivityDelegate a = delegateOrNull(root.getContext());
		float fine = (a == null) ? 1f : a.getTextIconSize();
		return new YtMetrics(dm.density, wpx / dm.density, hpx / dm.density, fine);
	}


	@androidx.annotation.Nullable
	static MainActivityDelegate delegateOrNull(android.content.Context ctx) {
		var f = MainActivityDelegate.getActivityDelegate(ctx);
		return f.isDoneNotFailed() ? f.peek() : null;
	}
	boolean sameAs(YtMetrics m) {
		return (m != null) && (Math.round(w) == Math.round(m.w)) && (Math.round(h) == Math.round(m.h)) &&
				(fine == m.fine) && (density == m.density);
	}

	float width() {
		return w;
	}

	float height() {
		return h;
	}

	int band() {
		return (w < 600) ? NARROW : (w < 930) ? STANDARD : (w < 1280) ? WIDE : EXTRA_WIDE;
	}

	boolean isLandscape() {
		return w > h;
	}

	boolean isComfortable() {
		return h >= 420;
	}

	int railItems() {
		return items;
	}

	boolean showHistory() {
		return items >= 7;
	}

	boolean showSettings() {
		return items >= 6;
	}

	float railWidth() {
		return Math.min(hasLabels() ? 112 : 84, 0.14f * w);
	}

	float barHeight() {
		return 72;
	}

	float itemHeight() {
		return item;
	}

	float iconSize() {
		return icon;
	}

	boolean hasLabels() {
		return label > 0;
	}

	float labelSize() {
		return label;
	}

	float labelWidth() {
		return (isLandscape() ? railWidth() : w / items) - 8;
	}

	float overlaySide() {
		return (isComfortable() ? 76 : 68) * fine;
	}

	float overlayPlay() {
		return (isComfortable() ? 96 : 84) * fine;
	}

	float overlayIcon() {
		return (isComfortable() ? 44 : 40) * fine;
	}

	float overlayTime() {
		return 24 * fine;
	}

	float panelRow() {
		return 76;
	}

	float panelText() {
		boolean wide = band() >= WIDE;
		return (isComfortable() ? (wide ? 32 : 28) : (wide ? 28 : 24)) * fine;
	}

	float panelValue() {
		return (isComfortable() ? 24 : 20) * fine;
	}

	float panelIcon() {
		return (isComfortable() ? 44 : 36) * fine;
	}

	float listenDisc() {
		return (isComfortable() ? 96 : 64) * fine;
	}

	float listenTitle() {
		return (isComfortable() ? 32 : 28) * fine;
	}

	float listenWords() {
		return (isComfortable() ? 24 : 20) * fine;
	}

	float listenTarget() {
		return (isComfortable() ? 76 : 68) * fine;
	}

	float contentWidth() {
		return isLandscape() ? w - railWidth() : w;
	}

	float fine() {
		return fine;
	}

	int px(float dp) {
		return Math.round(dp * density);
	}

	static void fitOverlay(View overlay) {
		YtMetrics[] last = {null};
		View.OnLayoutChangeListener l = (v, left, top, right, bottom, ol, ot, or, ob) -> {
			YtMetrics m = of(v);
			if (m.sameAs(last[0])) return;
			last[0] = m;
			v.post(() -> m.applyOverlay(v));
		};
		overlay.addOnLayoutChangeListener(l);
	}

	private void applyOverlay(View o) {
		int side = px(overlaySide());
		int play = px(overlayPlay());
		int ic = px(overlayIcon());
		for (int id : new int[]{R.id.yt_back, R.id.yt_settings, R.id.yt_more, R.id.yt_cc, R.id.yt_prev, R.id.yt_next,
				R.id.yt_rew10, R.id.yt_fwd10}) {
			size(o.findViewById(id), side, ic);
		}
		size(o.findViewById(R.id.yt_play_pause), play, ic);
		float gapDp = Math.max(24, Math.min(40, (w * 0.92f - 4 * overlaySide() - overlayPlay()) / 4));
		int gap = px(gapDp);
		margin(o.findViewById(R.id.yt_prev), 0, gap);
		margin(o.findViewById(R.id.yt_rew10), 0, gap);
		margin(o.findViewById(R.id.yt_fwd10), gap, 0);
		margin(o.findViewById(R.id.yt_next), gap, 0);
		View seek = o.findViewById(R.id.yt_seek_bar);
		if (seek != null) {
			ViewGroup.LayoutParams lp = seek.getLayoutParams();
			lp.height = px(isComfortable() ? 64 : 48);
			seek.setLayoutParams(lp);
		}
		int edge = px(24);
		for (int id : new int[]{R.id.yt_back, R.id.yt_settings}) {
			View b = o.findViewById(id);
			if (b == null) continue;
			ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) b.getLayoutParams();
			lp.topMargin = edge;
			if (id == R.id.yt_back) lp.setMarginStart(edge);
			else lp.setMarginEnd(edge);
			b.setLayoutParams(lp);
		}
		View row = (seek != null) ? (View) seek.getParent() : null;
		if (row != null) {
			ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) row.getLayoutParams();
			lp.setMarginStart(edge);
			lp.setMarginEnd(edge);
			lp.bottomMargin = edge;
			row.setLayoutParams(lp);
		}
		View cc = o.findViewById(R.id.yt_cc);
		if (cc != null) {
			ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) cc.getLayoutParams();
			lp.setMarginEnd(px(24) + side + px(16));
			cc.setLayoutParams(lp);
		}
		for (int id : new int[]{R.id.yt_position, R.id.yt_duration}) {
			((TextView) o.findViewById(id)).setTextSize(TypedValue.COMPLEX_UNIT_SP, overlayTime());
		}
		if ((seek instanceof android.widget.SeekBar sb) && (android.os.Build.VERSION.SDK_INT >= 29)) {
			int t = px(isComfortable() ? 10 : 8);
			sb.setMinHeight(t);
			sb.setMaxHeight(t);
		}
		View info = o.findViewById(R.id.yt_info);
		if (info != null) {
			ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) info.getLayoutParams();
			lp.setMarginStart(px(24) + side + px(16));
			lp.setMarginEnd(px(24) + 2 * side + px(32));
			info.setLayoutParams(lp);
			TextView title = o.findViewById(R.id.yt_title);
			title.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24 * fine);
			title.setMaxLines((h >= 520) ? 2 : 1);
			View chip = o.findViewById(R.id.yt_channel);
			ViewGroup.LayoutParams cl = chip.getLayoutParams();
			cl.height = side;
			chip.setLayoutParams(cl);
			View av = o.findViewById(R.id.yt_channel_avatar);
			ViewGroup.LayoutParams al = av.getLayoutParams();
			al.width = al.height = px(isComfortable() ? 52 : 44);
			av.setLayoutParams(al);
			TextView name = o.findViewById(R.id.yt_channel_name);
			name.setTextSize(TypedValue.COMPLEX_UNIT_SP, (isComfortable() ? 20 : 18) * fine);
			name.setMaxWidth(px(w * 0.55f));
		}
	}

	private static void margin(View v, int start, int end) {
		if (v == null) return;
		ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
		lp.setMarginStart(start);
		lp.setMarginEnd(end);
		v.setLayoutParams(lp);
	}

	private static void size(View v, int size, int icon) {
		if (v == null) return;
		ViewGroup.LayoutParams lp = v.getLayoutParams();
		lp.width = lp.height = size;
		v.setLayoutParams(lp);
		int pad = (size - icon) / 2;
		v.setPadding(pad, pad, pad, pad);
	}
}
