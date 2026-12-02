package me.aap.fermata.addon.web.yt;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static me.aap.fermata.util.Utils.dynCtx;

import android.content.Context;
import android.graphics.Color;
import android.graphics.Typeface;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.core.content.res.ResourcesCompat;

import com.google.android.play.core.splitcompat.SplitCompat;

import me.aap.fermata.addon.web.R;
import me.aap.fermata.addon.web.yt.YoutubeAddon.VideoScale;
import me.aap.utils.log.Log;

class YoutubeSettingsPanel {
	private static final int TEXT_COLOR = Color.WHITE;
	private static final int TEXT_COLOR_SECONDARY = 0xB3FFFFFF;
	private static final String ITEM_TAG = "yt_settings_item_";
	private final View.OnKeyListener backKey = (v, code, e) -> {
		if (code != android.view.KeyEvent.KEYCODE_BACK) return false;
		if (e.getAction() == android.view.KeyEvent.ACTION_UP) back();
		return true;
	};

	private final ViewGroup parent;
	private final YoutubeWebView web;
	private final YoutubeMediaEngine engine;
	private final View root;
	private final LinearLayout header;
	private final LinearLayout container;
	private final YtMetrics m;
	private final Context ctx;
	private boolean inSub;
	private boolean closing;

	YoutubeSettingsPanel(ViewGroup parent, YoutubeWebView web, YoutubeMediaEngine engine) {
		this.parent = parent;
		this.web = web;
		this.engine = engine;
		m = YtMetrics.of(parent);

		Context ctx = dynCtx(parent.getContext());
		this.ctx = ctx;
		SplitCompat.install(ctx);
		root = LayoutInflater.from(ctx).inflate(R.layout.youtube_settings_panel, parent, false);
		header = root.findViewById(R.id.yt_settings_header);
		container = root.findViewById(R.id.yt_settings_container);
		root.findViewById(R.id.yt_settings_root).setOnClickListener(v -> dismiss());
		View sheet = root.findViewById(R.id.yt_settings_sheet);
		sheet.setOnClickListener(v -> {}); // absorb clicks
		float wdp = parent.getWidth() / parent.getResources().getDisplayMetrics().density;
		float sw = Math.max(320, Math.min(480, wdp * ((wdp < 840) ? 0.46f : 0.42f)));
		ViewGroup.LayoutParams sl = sheet.getLayoutParams();
		sl.width = (wdp > 0) ? Math.min(parent.getWidth(), m.px(sw)) : m.px(sw);
		sheet.setLayoutParams(sl);
		ViewGroup.LayoutParams hl = header.getLayoutParams();
		hl.height = m.px(m.panelRow());
		header.setLayoutParams(hl);
		root.setOnKeyListener(backKey);
		parent.addView(root);
		web.pushBack(backHandler);
		boolean moving = YtMotion.moving();
		root.setAlpha(0f);
		YtMotion.fadeIn(root, moving ? 150 : 200, YtMotion.STANDARD);
		sheet.setAlpha(0f);
		if (!moving) sheet.setTranslationX(sl.width * 0.12f);
		YtMotion.fadeIn(sheet, moving ? 150 : 300, moving ? YtMotion.STANDARD : YtMotion.EMPHASIZED_DECEL);
		showMainMenu(ctx);
	}

	private float labelSize() {
		return (m.isComfortable() ? 28 : 24) * m.fine();
	}

	private float valueSize() {
		return 20 * m.fine();
	}

	private void setHeader(int titleRes, boolean sub) {
		if (sub != inSub) {
			View list = (View) container.getParent();
			boolean moving = YtMotion.moving();
			list.setAlpha(0f);
			list.setTranslationX(moving ? 0 : m.px(sub ? 24 : -24));
			YtMotion.fadeIn(list, moving ? 150 : 200, YtMotion.STANDARD);
		}
		inSub = sub;
		header.removeAllViews();
		ImageView b = new ImageView(ctx);
		int t = m.px(m.panelRow());
		b.setLayoutParams(new LinearLayout.LayoutParams(t, t));
		int pad = (t - m.px(m.panelIcon())) / 2;
		b.setPadding(pad, pad, pad, pad);
		b.setImageDrawable(ResourcesCompat.getDrawable(ctx.getResources(), sub ? R.drawable.arrow_back : R.drawable.clear,
				ctx.getTheme()));
		b.setColorFilter(TEXT_COLOR);
		b.setBackgroundResource(R.drawable.yt_row_bg);
		b.setClickable(true);
		b.setFocusable(true);
		b.setContentDescription(ctx.getString(sub ? R.string.yt_back : android.R.string.cancel));
		b.setOnClickListener(v -> back());
		b.setOnKeyListener(backKey);
		header.addView(b);
		TextView title = new TextView(ctx);
		LinearLayout.LayoutParams tlp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
		tlp.setMarginStart(m.px(8));
		title.setLayoutParams(tlp);
		title.setText(titleRes);
		title.setTextColor(TEXT_COLOR);
		title.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSize());
		title.setTypeface(null, Typeface.BOLD);
		title.setMaxLines(1);
		title.setEllipsize(android.text.TextUtils.TruncateAt.END);
		header.addView(title);
	}

	private void back() {
		if (inSub) showMainMenu(ctx);
		else dismiss();
	}

	private void showMainMenu(Context ctx) {
		container.removeAllViews();
		setHeader(me.aap.fermata.R.string.settings, false);
		YoutubeAddon addon = web.getAddon();

		TextView quality = addRow(ctx, R.drawable.video_quality, R.string.video_quality, "", true,
				v -> loadQualitySubmenu(ctx));
		TextView speed = addRow(ctx, me.aap.fermata.R.drawable.speed, me.aap.fermata.R.string.speed, "", true,
				v -> loadSpeedSubmenu(ctx));
		addRow(ctx, me.aap.fermata.R.drawable.subtitles, R.string.captions,
				ctx.getString(addon.captionsOn() ? R.string.yt_cc_on : R.string.yt_cc_off), true,
				v -> loadCaptionsSubmenu(ctx));
		addRow(ctx, R.drawable.video_scaling, me.aap.fermata.R.string.video_scaling, scaleLabel(ctx, addon.getScale()),
				true, v -> showScalingSubmenu(ctx));
		addRow(ctx, me.aap.fermata.R.drawable.audiotrack, R.string.av_sync, avLabel(ctx, addon.avOffset()), true, v -> {
			dismiss();
			new YoutubeAvCalibration(parent, web, engine);
		});
		focusFirst();
		web.getSpeed().timeout(2000).main().onSuccess(s -> {
			if ((s != null) && !inSub) speed.setText(speedLabel(ctx, s));
		});
		web.getVideoQualities().timeout(2000).main().onSuccess(q -> {
			if ((q == null) || inSub) return;
			for (String e : q.split(";")) {
				if (e.startsWith("*")) {
					quality.setText(qualityLabel(ctx, e.substring(1)));
					return;
				}
			}
			quality.setText(me.aap.fermata.R.string.auto);
		});
	}

	static String qualityLabel(Context ctx, String key) {
		return switch (key) {
			case "tiny" -> "144p";
			case "small" -> "240p";
			case "medium" -> "360p";
			case "large" -> "480p";
			case "hd720" -> "720p";
			case "hd1080" -> "1080p";
			case "hd1440" -> "1440p";
			case "hd2160" -> "2160p (4K)";
			case "hd2880" -> "2880p (5K)";
			case "highres" -> "4320p (8K)";
			case "auto", "default", "" -> ctx.getString(me.aap.fermata.R.string.auto);
			default -> key;
		};
	}

	private static String speedLabel(Context ctx, float s) {
		return (Math.abs(s - 1f) < 0.01f) ? ctx.getString(R.string.speed_normal) : (s + "x");
	}

	private static String scaleLabel(Context ctx, VideoScale s) {
		return ctx.getString(switch (s) {
			case CONTAIN -> me.aap.fermata.R.string.video_scaling_best;
			case FILL -> me.aap.fermata.R.string.video_scaling_fill;
			case COVER -> R.string.video_scaling_fill_proportional;
			default -> me.aap.fermata.R.string.video_scaling_orig;
		});
	}

	private TextView addRow(Context ctx, int iconRes, int labelRes, String value, boolean sub,
													View.OnClickListener listener) {
		LinearLayout row = new LinearLayout(ctx);
		row.setOrientation(LinearLayout.HORIZONTAL);
		row.setGravity(Gravity.CENTER_VERTICAL);
		int padH = m.px(24);
		row.setPadding(padH, m.px(8), m.px(8), m.px(8));
		row.setMinimumHeight(m.px(m.panelRow()));
		row.setClickable(true);
		row.setFocusable(true);
		row.setBackgroundResource(R.drawable.yt_row_bg);

		ImageView icon = new ImageView(ctx);
		int iconSize = m.px(m.panelIcon());
		icon.setLayoutParams(new LinearLayout.LayoutParams(iconSize, iconSize));
		icon.setImageDrawable(ResourcesCompat.getDrawable(ctx.getResources(), iconRes, ctx.getTheme()));
		icon.setColorFilter(TEXT_COLOR);
		row.addView(icon);

		LinearLayout texts = new LinearLayout(ctx);
		texts.setOrientation(LinearLayout.VERTICAL);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
		lp.setMarginStart(m.px(24));
		texts.setLayoutParams(lp);
		TextView label = new TextView(ctx);
		label.setText(labelRes);
		label.setTextColor(TEXT_COLOR);
		label.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSize());
		label.setMaxLines(1);
		label.setEllipsize(android.text.TextUtils.TruncateAt.END);
		texts.addView(label);
		TextView val = new TextView(ctx);
		val.setText(value);
		val.setTextColor(TEXT_COLOR_SECONDARY);
		val.setTextSize(TypedValue.COMPLEX_UNIT_SP, valueSize());
		val.setMaxLines(1);
		val.setEllipsize(android.text.TextUtils.TruncateAt.END);
		texts.addView(val);
		row.addView(texts);

		if (sub) {
			ImageView ch = new ImageView(ctx);
			int cs = m.px(44);
			ch.setLayoutParams(new LinearLayout.LayoutParams(cs, cs));
			ch.setImageDrawable(ResourcesCompat.getDrawable(ctx.getResources(), R.drawable.yt_chevron_right,
					ctx.getTheme()));
			row.addView(ch);
		}

		row.setOnClickListener(listener);
		row.setOnKeyListener(backKey);
		container.addView(row);
		return val;
	}

	private void showSubmenu(Context ctx, int titleRes, String[] items, int checkedIdx,
							 SubmenuItemClickListener listener) {
		container.removeAllViews();
		setHeader(titleRes, true);
		int padH = m.px(24);
		int rowMin = m.px(m.panelRow());

		for (int i = 0; i < items.length; i++) {
			final int idx = i;
			LinearLayout row = new LinearLayout(ctx);
			row.setTag(ITEM_TAG + i);
			row.setOrientation(LinearLayout.HORIZONTAL);
			row.setGravity(Gravity.CENTER_VERTICAL);
			row.setPadding(padH, m.px(8), padH, m.px(8));
			row.setMinimumHeight(rowMin);
			row.setClickable(true);
			row.setFocusable(true);
			row.setBackgroundResource(R.drawable.yt_row_bg);

			TextView itemText = new TextView(ctx);
			LinearLayout.LayoutParams itlp = new LinearLayout.LayoutParams(
					0, ViewGroup.LayoutParams.WRAP_CONTENT, 1);
			itemText.setLayoutParams(itlp);
			itemText.setText(items[i]);
			itemText.setTextColor(TEXT_COLOR);
			itemText.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSize());
			row.addView(itemText);

			if (i == checkedIdx) {
				TextView check = new TextView(ctx);
				check.setText("✓");
				check.setTextColor(ctx.getColor(R.color.yt_accent));
				check.setTextSize(TypedValue.COMPLEX_UNIT_SP, labelSize());
				check.setTypeface(null, Typeface.BOLD);
				row.addView(check);
			}

			row.setOnKeyListener(backKey);
			row.setOnClickListener(v -> {
				listener.onItemClick(idx);
				dismiss();
			});
			container.addView(row);
		}
		focusFirst();
	}

	private void focusFirst() {
		View first = (container.getChildCount() > 0) ? container.getChildAt(0) : header.getChildAt(0);
		if (first != null) first.post(first::requestFocus);
	}

	private void loadQualitySubmenu(Context ctx) {
		container.removeAllViews();
		addLoadingIndicator(ctx);
		web.getVideoQualities().timeout(2000).main()
				.onFailure(err -> {
					Log.e(err, "Failed to load qualities");
					dismiss();
				})
				.onSuccess(qualities -> {
					if (qualities == null || qualities.isEmpty()) {
						showSubmenu(ctx, R.string.video_quality,
								new String[]{ctx.getString(me.aap.fermata.R.string.auto)}, 0,
								idx -> {});
						return;
					}
					String[] all = qualities.split(";");
					String[] labels = new String[all.length];
					int checked = -1;
					for (int i = 0; i < all.length; i++) {
						if (all[i].startsWith("*")) {
							labels[i] = qualityLabel(ctx, all[i].substring(1));
							checked = i;
						} else {
							labels[i] = qualityLabel(ctx, all[i]);
						}
					}
					showSubmenu(ctx, R.string.video_quality, labels, checked,
							idx -> web.setVideoQuality(idx));
				});
	}

	private void loadSpeedSubmenu(Context ctx) {
		container.removeAllViews();
		addLoadingIndicator(ctx);
		web.getSpeed().timeout(2000).main()
				.onFailure(err -> {
					Log.e(err, "Failed to load speed");
					dismiss();
				})
				.onSuccess(currentSpeed -> {
					if (currentSpeed == null) currentSpeed = 1.0f;
					float[] speeds = YoutubeMediaEngine.SPEED_OPTIONS;
					String[] labels = new String[speeds.length];
					int checked = -1;
					for (int i = 0; i < speeds.length; i++) {
						labels[i] = (speeds[i] == 1.0f)
								? ctx.getString(R.string.speed_normal)
								: speeds[i] + "x";
						if (Math.abs(speeds[i] - currentSpeed) < 0.01f) checked = i;
					}
					showSubmenu(ctx, me.aap.fermata.R.string.speed, labels, checked,
							idx -> web.setSpeed(speeds[idx]));
				});
	}

	private void loadCaptionsSubmenu(Context ctx) {
		container.removeAllViews();
		addLoadingIndicator(ctx);
		web.getCaptionTracks().timeout(3500).main()
				.onCompletion((tracks, err) -> {
					if ((err instanceof java.util.concurrent.CancellationException) ||
							(err instanceof java.util.concurrent.TimeoutException)) {
						Log.i("Captions not loaded: ", err.getClass().getSimpleName());
					} else if (err != null) {
						Log.e(err, "Failed to load captions");
					}

					if (tracks == null || tracks.isEmpty()) {
						showSubmenu(ctx, R.string.captions,
								new String[]{ctx.getString(R.string.captions_off)}, 0,
								idx -> {
									web.getAddon().setCaptionsOn(false);
									web.disableCaptions();
								});
						return;
					}
					String[] all = tracks.split(";");
					String[] labels = new String[all.length + 1];
					labels[0] = ctx.getString(R.string.captions_off);
					int checked = 0; // default to Off
					for (int i = 0; i < all.length; i++) {
						if (all[i].startsWith("*")) {
							labels[i + 1] = all[i].substring(1);
							checked = i + 1;
						} else {
							labels[i + 1] = all[i];
						}
					}
					final int finalChecked = checked;
					showSubmenu(ctx, R.string.captions, labels, finalChecked, idx -> {
						web.getAddon().setCaptionsOn(idx != 0);
						if (idx == 0) web.disableCaptions();
						else web.setCaptionTrack(idx - 1);
					});
				});
	}

	private void showScalingSubmenu(Context ctx) {
		VideoScale current = web.getAddon().getScale();
		String[] labels = {
				ctx.getString(me.aap.fermata.R.string.video_scaling_best),
				ctx.getString(me.aap.fermata.R.string.video_scaling_fill),
				ctx.getString(R.string.video_scaling_fill_proportional),
				ctx.getString(me.aap.fermata.R.string.video_scaling_orig)
		};
		VideoScale[] scales = {VideoScale.CONTAIN, VideoScale.FILL, VideoScale.COVER, VideoScale.NONE};
		int checked = -1;
		for (int i = 0; i < scales.length; i++) {
			if (scales[i] == current) {
				checked = i;
				break;
			}
		}
		showSubmenu(ctx, me.aap.fermata.R.string.video_scaling, labels, checked,
				idx -> web.setScale(scales[idx]));
	}

	static String avLabel(Context ctx, int ms) {
		if (ms == 0) return ctx.getString(R.string.av_sync_none);
		return (ms > 0) ? ctx.getString(R.string.av_sync_video_later, ms)
				: ctx.getString(R.string.av_sync_audio_later, -ms);
	}

	private void addLoadingIndicator(Context ctx) {
		TextView loading = new TextView(ctx);
		loading.setText("...");
		loading.setTextColor(TEXT_COLOR_SECONDARY);
		loading.setTextSize(TypedValue.COMPLEX_UNIT_SP, m.panelValue());
		loading.setGravity(Gravity.CENTER);
		loading.setPadding(0, m.px(32), 0, m.px(32));
		container.addView(loading);
	}

	private final Runnable backHandler = () -> {
		boolean sub = inSub;
		back();
		YoutubeSettingsPanel p = YoutubeSettingsPanel.this;
		if (sub) p.root.post(() -> {
			if (!p.closing) p.web.pushBack(p.backHandler);
		});
	};

	void dismiss() {
		web.removeBack(backHandler);
		if (closing) return;
		closing = true;
		boolean moving = YtMotion.moving();
		View sheet = root.findViewById(R.id.yt_settings_sheet);
		YtMotion.fadeOut(sheet, moving ? 150 : 200, moving ? YtMotion.STANDARD : YtMotion.EMPHASIZED_ACCEL,
				moving ? 0 : sheet.getWidth() * 0.12f, 0, null);
		YtMotion.fadeOut(root, 150, YtMotion.STANDARD, 0, 0, () -> parent.removeView(root));
		if (YtMotion.off()) parent.removeView(root);
	}

	private interface SubmenuItemClickListener {
		void onItemClick(int index);
	}
}
