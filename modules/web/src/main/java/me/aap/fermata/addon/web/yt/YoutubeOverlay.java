package me.aap.fermata.addon.web.yt;

import static android.view.View.GONE;
import static android.view.View.VISIBLE;

import android.graphics.Color;
import android.graphics.Typeface;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.MotionEvent;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.SeekBar;
import android.widget.TextView;

import me.aap.fermata.addon.web.R;

class YoutubeOverlay implements SeekBar.OnSeekBarChangeListener {
	private static final long HIDE_DELAY = 6000;
	private static final long UPDATE_INTERVAL = 1000;
	private static final long DOUBLE_TAP_TIMEOUT = 300;
	private static final long SEEK_INDICATOR_DURATION = 600;
	private static final int SEEK_SECONDS = 10;
	private static final int SWIPE_MIN_DP = 100;
	private static final long SWIPE_MAX_TIME = 700;
	private final YoutubeWebView web;
	private final YoutubeMediaEngine engine;
	private final View overlay;
	private final ImageButton playPause;
	private final ImageButton cc;
	private final TextView title;
	private final View channel;
	private final TextView channelName;
	private final android.widget.ImageView avatar;
	private String infoOf;
	private String infoAsked;
	private String shownOf;
	private String avatarOf;
	private String channelPath;
	private final SeekBar seekBar;
	private final TextView position;
	private final TextView duration;
	private final TextView seekRewind;
	private final TextView seekForward;
	private final Handler handler = new Handler(Looper.getMainLooper());
	private final Runnable hideRunnable = this::hide;
	private final Runnable updateRunnable = this::updateProgress;
	private long durationMs;
	private final Runnable clearRewindRunnable = this::clearRewindIndicator;
	private final Runnable clearForwardRunnable = this::clearForwardIndicator;
	private boolean visible;
	private boolean seeking;
	private boolean playing;
	private long lastTapTime;
	private boolean shownBeforeTap;
	private boolean seekTaps;
	private float lastTapX;
	private float swipeX;
	private float swipeY;
	private long swipeTime;
	private int accumulatedRewind;
	private int accumulatedForward;

	YoutubeOverlay(YoutubeWebView web, YoutubeMediaEngine engine, ViewGroup parent) {
		this.web = web;
		this.engine = engine;
		overlay = LayoutInflater.from(parent.getContext()).inflate(R.layout.youtube_overlay, parent, false);
		parent.addView(overlay);
		YtMetrics.fitOverlay(overlay);

		playPause = overlay.findViewById(R.id.yt_play_pause);
		seekBar = overlay.findViewById(R.id.yt_seek_bar);
		position = overlay.findViewById(R.id.yt_position);
		duration = overlay.findViewById(R.id.yt_duration);
		ImageButton prev = overlay.findViewById(R.id.yt_prev);
		ImageButton next = overlay.findViewById(R.id.yt_next);
		ImageButton settings = overlay.findViewById(R.id.yt_settings);
		ImageButton back = overlay.findViewById(R.id.yt_back);
		ImageButton more = overlay.findViewById(R.id.yt_more);
		cc = overlay.findViewById(R.id.yt_cc);
		title = overlay.findViewById(R.id.yt_title);
		channel = overlay.findViewById(R.id.yt_channel);
		channelName = overlay.findViewById(R.id.yt_channel_name);
		avatar = overlay.findViewById(R.id.yt_channel_avatar);
		avatar.setOutlineProvider(new android.view.ViewOutlineProvider() {
			@Override
			public void getOutline(View v, android.graphics.Outline o) {
				o.setOval(0, 0, v.getWidth(), v.getHeight());
			}
		});
		avatar.setClipToOutline(true);
		channel.setOnClickListener(v -> {
			String path = channelPath;
			hide();
			web.openChannel(path);
		});
		updateCc(cc, web.getAddon().captionsOn());
		cc.setOnClickListener(v -> {
			resetHideTimer();
			updateCc(cc, web.toggleCaptions());
		});

		seekRewind = createSeekIndicator(parent, Gravity.CENTER_VERTICAL | Gravity.START, 60);
		seekForward = createSeekIndicator(parent, Gravity.CENTER_VERTICAL | Gravity.END, 60);

		playPause.setOnClickListener(v -> onPlayPause());
		prev.setOnClickListener(v -> onPrev());
		overlay.findViewById(R.id.yt_rew10).setOnClickListener(v -> seekRewind(SEEK_SECONDS));
		overlay.findViewById(R.id.yt_fwd10).setOnClickListener(v -> seekForward(SEEK_SECONDS));
		next.setOnClickListener(v -> onNext());
		settings.setOnClickListener(v -> onSettings());
		back.setOnClickListener(v -> onBack());
		more.setOnClickListener(v -> onMoreVideos());
		overlay.setOnTouchListener((v, e) -> {
			if (pass) return false;
			if (visible && (e.getActionMasked() == MotionEvent.ACTION_DOWN)) resetHideTimer();
			if (onSwipeUp(e, v)) return true;
			if (e.getActionMasked() == MotionEvent.ACTION_UP) onTapUp(e, v);
			return true;
		});
		seekBar.setOnSeekBarChangeListener(this);

		playing = engine.isYoutubePlaying();
		if (playing) startProgressUpdates();
	}

	private void updateCc(ImageButton cc, boolean on) {
		cc.setAlpha(on ? 1f : 0.45f);
		cc.setContentDescription(cc.getResources().getString(on ? R.string.yt_cc_on : R.string.yt_cc_off));
	}

	boolean onSwipeUp(MotionEvent e, View v) {
		switch (e.getActionMasked()) {
			case MotionEvent.ACTION_DOWN -> {
				swipeX = e.getX();
				swipeY = e.getY();
				swipeTime = e.getEventTime();
			}
			case MotionEvent.ACTION_UP -> {
				float dy = swipeY - e.getY();
				float min = SWIPE_MIN_DP * v.getResources().getDisplayMetrics().density;
				if ((swipeY > v.getHeight() / 2f) && (dy >= min) && (dy >= 2 * Math.abs(e.getX() - swipeX)) &&
						(e.getEventTime() - swipeTime <= SWIPE_MAX_TIME)) {
					onMoreVideos();
					return true;
				}
			}
			default -> {
			}
		}
		return false;
	}

	void onTapUp(MotionEvent e, View v) {
		int slop = android.view.ViewConfiguration.get(v.getContext()).getScaledTouchSlop();
		if ((Math.abs(e.getX() - swipeX) > slop) || (Math.abs(e.getY() - swipeY) > slop)) return;
		if (e.getEventTime() - swipeTime >= android.view.ViewConfiguration.getLongPressTimeout()) return;
		onDoubleTap(e.getX(), v.getWidth());
	}

	boolean onDoubleTap(float x, int viewWidth) {
		long now = android.os.SystemClock.uptimeMillis();
		boolean isDoubleTap = (now - lastTapTime) < DOUBLE_TAP_TIMEOUT;
		lastTapTime = now;
		lastTapX = x;

		if (!isDoubleTap) {
			seekTaps = false;
			shownBeforeTap = visible;
			if (visible && (now - shownAt < 700)) return true;
			toggle();
			return true;
		}

		if (!seekTaps) {
			seekTaps = true;
			if (shownBeforeTap) show();
			else hide();
		}
		boolean isLeftSide = x < viewWidth / 2.0f;
		if (isLeftSide) {
			seekRewind(SEEK_SECONDS);
		} else {
			seekForward(SEEK_SECONDS);
		}
		return true;
	}

	private void seekRewind(int seconds) {
		accumulatedRewind += seconds;
		seekRewind.setText("-" + accumulatedRewind + "s");
		pillIn(seekRewind);
		handler.removeCallbacks(clearRewindRunnable);
		handler.postDelayed(clearRewindRunnable, SEEK_INDICATOR_DURATION);

		web.getPosition().onSuccess(pos -> {
			long newPos = Math.max(0, pos - (long) seconds * 1000);
			web.setPosition(newPos);
		});

		resetHideTimer();
	}

	private void seekForward(int seconds) {
		accumulatedForward += seconds;
		seekForward.setText("+" + accumulatedForward + "s");
		pillIn(seekForward);
		handler.removeCallbacks(clearForwardRunnable);
		handler.postDelayed(clearForwardRunnable, SEEK_INDICATOR_DURATION);

		web.getPosition().onSuccess(pos -> {
			web.getDuration().onSuccess(dur -> {
				long newPos = Math.min(dur, pos + (long) seconds * 1000);
				web.setPosition(newPos);
			});
		});

		resetHideTimer();
	}

	private void pillIn(TextView pill) {
		if ((pill.getVisibility() == VISIBLE) && (pill.getTag() == null)) return;
		pill.setTag(null);
		pill.animate().cancel();
		if (pill.getVisibility() == VISIBLE) {
			pill.setAlpha(1f);
			pill.setTranslationY(0f);
			return;
		}
		pill.setAlpha(0f);
		pill.setTranslationY(8 * pill.getResources().getDisplayMetrics().density);
		YtMotion.fadeIn(pill, 150, YtMotion.STANDARD_DECEL);
	}

	private static void pillOut(TextView pill) {
		pill.setTag(Boolean.TRUE);
		YtMotion.fadeOut(pill, 150, YtMotion.STANDARD_ACCEL, 0, 0, () -> {
			if ((pill.getTag() != null) && (pill.getAlpha() == 0f)) pill.setVisibility(GONE);
			pill.setTag(null);
		});
	}

	private void clearRewindIndicator() {
		pillOut(seekRewind);
		accumulatedRewind = 0;
	}

	private void clearForwardIndicator() {
		pillOut(seekForward);
		accumulatedForward = 0;
	}

	void toggle() {
		if (visible) hide();
		else show();
	}

	private final Runnable backHandler = this::hide;
	private boolean pass;

	void setPass(boolean pass) {
		this.pass = pass;
	}

	private long shownAt;

	private void updateInfo() {
		String id = YoutubeWebView.videoId(String.valueOf(web.getUrl()));
		if (id.equals(infoOf) || id.equals(infoAsked)) return;
		if (!id.equals(shownOf)) {
			shownOf = id;
			title.setText("");
			title.setVisibility(GONE);
			channel.setVisibility(GONE);
		}
		infoAsked = id;
		web.getVideoInfo(info -> {
			infoAsked = null;
			String now = YoutubeWebView.videoId(String.valueOf(web.getUrl()));
			if (!id.equals(now) || (!info[4].isEmpty() && !info[4].equals(id)) || info[0].isEmpty()) return;
			infoOf = id;
			title.setText(info[0]);
			title.setVisibility(info[0].isEmpty() ? GONE : VISIBLE);
			channelPath = info[2];
			boolean ch = !info[1].isEmpty() && !info[2].isEmpty();
			channel.setVisibility(ch ? VISIBLE : GONE);
			channelName.setText(info[1]);
			channel.setContentDescription(info[1]);
			avatar.setImageResource(R.drawable.yt_nav_you);
			avatar.setImageTintList(android.content.res.ColorStateList.valueOf(android.graphics.Color.WHITE));
			loadAvatar(id, info[3]);
		});
	}

	private void loadAvatar(String id, String src) {
		if (id.equals(avatarOf)) return;
		java.net.URL url;
		try {
			url = new java.net.URL(src);
		} catch (Exception ex) {
			return;
		}
		String host = url.getHost();
		if (!"https".equals(url.getProtocol()) || (host == null) || !(host.endsWith(".ggpht.com") ||
				host.endsWith(".googleusercontent.com") || host.endsWith(".ytimg.com"))) return;
		avatarOf = id;
		me.aap.utils.app.App.get().getExecutor().execute(() -> {
			android.graphics.Bitmap bm = null;
			java.net.HttpURLConnection c = null;
			try {
				c = (java.net.HttpURLConnection) url.openConnection();
				c.setInstanceFollowRedirects(false);
				c.setConnectTimeout(5000);
				c.setReadTimeout(5000);
				if (c.getResponseCode() == 200) {
					java.io.ByteArrayOutputStream out = new java.io.ByteArrayOutputStream();
					byte[] buf = new byte[8192];
					try (java.io.InputStream in = c.getInputStream()) {
						for (int n; (n = in.read(buf)) > 0; ) {
							out.write(buf, 0, n);
							if (out.size() > 512 * 1024) return;
						}
					}
					byte[] data = out.toByteArray();
					bm = android.graphics.BitmapFactory.decodeByteArray(data, 0, data.length);
				}
			} catch (Exception ignore) {
			} finally {
				if (c != null) c.disconnect();
			}
			android.graphics.Bitmap b = bm;
			if (b != null) handler.post(() -> {
				if (!id.equals(infoOf)) return;
				avatar.setImageTintList(null);
				avatar.setImageBitmap(b);
			});
		});
	}

	void show() {
		updateInfo();
		if (!visible) shownAt = android.os.SystemClock.uptimeMillis();
		visible = true;
		web.pushBack(backHandler);
		updateCc(cc, web.getAddon().captionsOn());
		updatePlayPauseIcon();
		if (overlay.getVisibility() != VISIBLE) overlay.setAlpha(0f);
		YtMotion.fadeIn(overlay, 150, YtMotion.STANDARD_DECEL);
		handler.removeCallbacks(hideRunnable);
		handler.postDelayed(hideRunnable, HIDE_DELAY);
		startProgressUpdates();
	}

	void hide() {
		visible = false;
		web.removeBack(backHandler);
		if (overlay.getVisibility() == VISIBLE) {
			YtMotion.fadeOut(overlay, 150, YtMotion.STANDARD_ACCEL, 0, 0, () -> {
				if (!visible) overlay.setVisibility(GONE);
			});
		}
		handler.removeCallbacks(hideRunnable);
		stopProgressUpdates();
	}

	boolean isVisible() {
		return visible;
	}

	void onPlayingChanged(boolean isPlaying) {
		playing = isPlaying;
		if (isPlaying) durationMs = 0;
		if (visible) updatePlayPauseIcon();
		if (isPlaying) startProgressUpdates();
		else stopProgressUpdates();
	}

	void destroy() {
		web.removeBack(backHandler);
		handler.removeCallbacksAndMessages(null);
		ViewGroup parent = (ViewGroup) overlay.getParent();
		if (parent != null) {
			parent.removeView(overlay);
			parent.removeView(seekRewind);
			parent.removeView(seekForward);
		}
	}

	private static TextView createSeekIndicator(ViewGroup parent, int gravity, int marginDp) {
		TextView tv = new TextView(parent.getContext());
		float density = parent.getResources().getDisplayMetrics().density;
		int marginPx = (int) (marginDp * density);
		int padH = (int) (28 * density);
		int padV = (int) (14 * density);
		tv.setPadding(padH, padV, padH, padV);
		tv.setBackgroundColor(0x80000000);
		tv.setTextColor(Color.WHITE);
		tv.setTextSize(TypedValue.COMPLEX_UNIT_SP, 26);
		tv.setTypeface(null, Typeface.BOLD);
		tv.setVisibility(GONE);
		FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(
				ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT, gravity);
		if ((gravity & Gravity.START) != 0) lp.setMarginStart(marginPx);
		if ((gravity & Gravity.END) != 0) lp.setMarginEnd(marginPx);
		parent.addView(tv, lp);
		return tv;
	}

	private void updatePlayPauseIcon() {
		playPause.setImageResource(playing ? me.aap.fermata.R.drawable.pause : me.aap.fermata.R.drawable.play);
	}

	private void onPlayPause() {
		resetHideTimer();
		if (playing) {
			web.pause();
		} else {
			web.play();
		}
	}

	private void onPrev() {
		resetHideTimer();
		web.prev();
	}

	private void onNext() {
		resetHideTimer();
		web.next();
	}

	private void onSettings() {
		hide();
		ViewGroup parent = (ViewGroup) overlay.getParent();
		if (parent != null) {
			new YoutubeSettingsPanel(parent, web, engine);
		}
	}

	private void onMoreVideos() {
		hide();
		web.showMoreVideos();
	}

	private void onBack() {
		hide();
		web.onBack();
	}

	private void resetHideTimer() {
		handler.removeCallbacks(hideRunnable);
		handler.postDelayed(hideRunnable, HIDE_DELAY);
	}

	private void startProgressUpdates() {
		handler.removeCallbacks(updateRunnable);
		updateProgress();
	}

	private void stopProgressUpdates() {
		handler.removeCallbacks(updateRunnable);
	}

	private void updateProgress() {
		if (!visible) return;

		if (durationMs <= 0) {
			web.getDuration().onSuccess(dur -> {
				if (dur <= 0) return;
				durationMs = dur;
				int durSec = (int) (dur / 1000);
				duration.setText(formatTime(durSec));
				seekBar.setMax(durSec);
				updatePosition();
			});
		} else {
			updatePosition();
		}

		if (visible) {
			handler.postDelayed(updateRunnable, UPDATE_INTERVAL);
		}
	}

	private void updatePosition() {
		web.getPosition().onSuccess(pos -> {
			if (seeking) return;
			int posSec = (int) (pos / 1000);
			position.setText(formatTime(posSec));
			seekBar.setProgress(posSec);
		});
	}

	@Override
	public void onProgressChanged(SeekBar seekBar, int progress, boolean fromUser) {
		if (fromUser) {
			position.setText(formatTime(progress));
			resetHideTimer();
		}
	}

	@Override
	public void onStartTrackingTouch(SeekBar seekBar) {
		seeking = true;
		handler.removeCallbacks(hideRunnable);
	}

	@Override
	public void onStopTrackingTouch(SeekBar seekBar) {
		seeking = false;
		web.setPosition((long) seekBar.getProgress() * 1000);
		resetHideTimer();
	}

	private static String formatTime(int totalSeconds) {
		int hours = totalSeconds / 3600;
		int minutes = (totalSeconds % 3600) / 60;
		int seconds = totalSeconds % 60;
		if (hours > 0) {
			return String.format("%d:%02d:%02d", hours, minutes, seconds);
		}
		return String.format("%d:%02d", minutes, seconds);
	}
}
