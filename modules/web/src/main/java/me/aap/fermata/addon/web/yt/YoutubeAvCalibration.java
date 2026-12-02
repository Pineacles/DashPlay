package me.aap.fermata.addon.web.yt;

import static android.Manifest.permission.RECORD_AUDIO;
import static android.content.pm.PackageManager.PERMISSION_GRANTED;
import static me.aap.fermata.util.Utils.dynCtx;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Color;
import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioRecord;
import android.media.AudioTimestamp;
import android.media.AudioTrack;
import android.media.MediaRecorder;
import android.os.Process;
import android.util.TypedValue;
import android.view.Choreographer;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.NonNull;
import androidx.core.content.ContextCompat;

import java.util.Arrays;

import me.aap.fermata.addon.web.R;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.utils.log.Log;

class YoutubeAvCalibration {
	private static final int RATE = 48000;
	private static final int PERIOD = RATE;
	private static final int BEEP = RATE / 50;
	// About two display frames
	private static final int FLASH = RATE / 30;
	private static final int CHUNK = RATE / 50;
	private static final long FRAME_NS = 16_666_667L;
	private static final int CHIRPS = 5;
	private static final int CHIRP = RATE / 20;
	private static final int CHIRP_GAP = RATE * 9 / 10;
	private static final int LEAD = RATE * 4 / 10;
	private static final int SEARCH = RATE * 3 / 4;
	private static final double MIN_PEAK = 0.3;
	private static final long MAX_SPREAD_NS = 30_000_000L;
	private final ViewGroup parent;
	private final YoutubeWebView web;
	private final View root;
	private final View flash;
	private final TextView value;
	private final TextView status;
	private final boolean wasPlaying;
	private final float[] beep = new float[BEEP];
	private final float[] chirp = new float[CHIRP];
	private final AudioTimestamp ts = new AudioTimestamp();
	private volatile int offsetMs;
	private volatile boolean testOn = true;
	private final java.util.List<Runnable> repeats = new java.util.ArrayList<>();
	private boolean touchClick;
	private volatile boolean running = true;
	private volatile boolean autoRequested;
	private volatile boolean autoBusy;
	private volatile long chirpBase = -1;
	private volatile AudioTrack track;

	YoutubeAvCalibration(ViewGroup parent, YoutubeWebView web, YoutubeMediaEngine engine) {
		this.parent = parent;
		this.web = web;
		offsetMs = web.getAddon().avOffset();
		YtMetrics m = YtMetrics.of(parent);
		Context ctx = dynCtx(parent.getContext());

		for (int i = 0; i < BEEP; i++) {
			double env = Math.min(1, Math.min(i, BEEP - i) / (RATE / 500.0));
			beep[i] = (float) (env * Math.sin(2 * Math.PI * 1000 * i / RATE));
		}
		double dur = (double) CHIRP / RATE;
		for (int i = 0; i < CHIRP; i++) {
			double t = (double) i / RATE;
			double w = 0.5 - 0.5 * Math.cos(2 * Math.PI * i / (CHIRP - 1));
			chirp[i] = (float) (w * Math.sin(2 * Math.PI * (2000 * t + 0.5 * (4000 / dur) * t * t)));
		}

		FrameLayout r = new FrameLayout(ctx);
		r.setBackgroundColor(Color.BLACK);
		r.setClickable(true);
		root = r;

		flash = new View(ctx);
		flash.setBackgroundColor(Color.WHITE);
		flash.setAlpha(0f);
		int fs = m.px(220);
		LinearLayout col = new LinearLayout(ctx);
		col.setOrientation(LinearLayout.VERTICAL);
		col.setGravity(Gravity.CENTER);
		r.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.MATCH_PARENT));

		status = text(ctx, m, R.string.av_calib_hint);
		status.setGravity(Gravity.CENTER);
		int pad = m.px(16);
		status.setPadding(pad, pad, pad, pad);
		col.addView(status, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT));
		FrameLayout square = new FrameLayout(ctx);
		square.setBackgroundResource(R.drawable.yt_flash_outline);
		square.addView(flash, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.MATCH_PARENT));
		float hdp = parent.getHeight() / parent.getResources().getDisplayMetrics().density;
		boolean tight = (hdp > 0) && (hdp < 560);
		if (tight) {
			status.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18 * m.fine());
			status.setPadding(pad, m.px(8), pad, m.px(8));
		}
		int sq = (hdp > 0) ? Math.max(m.px(48), Math.min(fs, (int) (parent.getHeight() * 0.3f))) : m.px(120);
		LinearLayout.LayoutParams flp = new LinearLayout.LayoutParams(sq, sq);
		flp.gravity = Gravity.CENTER_HORIZONTAL;
		flp.topMargin = flp.bottomMargin = m.px(tight ? 4 : 12);
		col.addView(square, flp);

		LinearLayout bottom = new LinearLayout(ctx);
		bottom.setOrientation(LinearLayout.VERTICAL);
		bottom.setGravity(Gravity.CENTER_HORIZONTAL);
		bottom.setPadding(pad, tight ? m.px(4) : pad, pad, tight ? m.px(4) : pad);
		LinearLayout row1 = row(ctx);
		TextView minus = button(ctx, m, "\u2212", v -> step(-YoutubeAddon.AV_OFFSET_STEP));
		minus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44 * m.fine());
		minus.setPadding(0, 0, 0, 0);
		repeat(minus, -YoutubeAddon.AV_OFFSET_STEP);
		row1.addView(minus);
		value = text(ctx, m, 0);
		value.setGravity(Gravity.CENTER);
		value.setTextSize(TypedValue.COMPLEX_UNIT_SP, 34 * m.fine());
		value.setTypeface(null, android.graphics.Typeface.BOLD);
		value.setMinWidth(m.px(300));
		row1.addView(value);
		TextView plus = button(ctx, m, "+", v -> step(YoutubeAddon.AV_OFFSET_STEP));
		plus.setTextSize(TypedValue.COMPLEX_UNIT_SP, 44 * m.fine());
		plus.setPadding(0, 0, 0, 0);
		repeat(plus, YoutubeAddon.AV_OFFSET_STEP);
		row1.addView(plus);
		LinearLayout row2 = row(ctx);
		row2.addView(button(ctx, m, ctx.getString(R.string.av_auto), v -> auto()));
		TextView test = button(ctx, m, ctx.getString(R.string.av_test_on), null);
		test.setOnClickListener(v -> {
			testOn = !testOn;
			test.setText(testOn ? R.string.av_test_on : R.string.av_test_off);
		});
		row2.addView(test);
		row2.addView(button(ctx, m, ctx.getString(R.string.av_reset), v -> {
			offsetMs = 0;
			showValue();
		}));
		for (int i = 0; i < row2.getChildCount(); i++) row2.getChildAt(i).setBackgroundResource(R.drawable.yt_button_quiet);
		TextView done = button(ctx, m, ctx.getString(R.string.av_done), v -> close(true));
		done.setBackgroundResource(R.drawable.yt_button_primary);
		done.setTypeface(null, android.graphics.Typeface.BOLD);
		row2.addView(done);
		bottom.addView(row1);
		bottom.addView(row2);
		col.addView(bottom, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT));
		col.setLayoutParams(new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
		showValue();

		View.OnKeyListener back = (v, code, e) -> {
			if (code != KeyEvent.KEYCODE_BACK) return false;
			if (e.getAction() == KeyEvent.ACTION_UP) close(true);
			return true;
		};
		r.setFocusable(true);
		r.setFocusableInTouchMode(true);
		r.setOnKeyListener(back);
		for (LinearLayout l : new LinearLayout[]{row1, row2}) {
			for (int i = 0; i < l.getChildCount(); i++) l.getChildAt(i).setOnKeyListener(back);
		}
		r.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
			@Override
			public void onViewAttachedToWindow(@NonNull View v) {
			}

			@Override
			public void onViewDetachedFromWindow(@NonNull View v) {
				close(false);
			}
		});

		wasPlaying = engine.isYoutubePlaying();
		if (wasPlaying) web.pause();
		parent.addView(root);
		root.setAlpha(0f);
		YtMotion.fadeIn(root, 200, YtMotion.STANDARD);
		web.pushBack(backHandler);
		r.requestFocus();
		Thread w = new Thread(this::writeLoop, "AvCalibration");
		w.start();
		Choreographer.getInstance().postFrameCallback(frame);
	}

	private static LinearLayout row(Context ctx) {
		LinearLayout l = new LinearLayout(ctx);
		l.setOrientation(LinearLayout.HORIZONTAL);
		l.setGravity(Gravity.CENTER);
		return l;
	}

	private static TextView text(Context ctx, YtMetrics m, int res) {
		TextView t = new TextView(ctx);
		if (res != 0) t.setText(res);
		t.setTextColor(Color.WHITE);
		t.setTextSize(TypedValue.COMPLEX_UNIT_SP, m.panelValue());
		return t;
	}

	private static TextView button(Context ctx, YtMetrics m, String label, View.OnClickListener l) {
		TextView b = new TextView(ctx);
		b.setText(label);
		b.setTextColor(Color.WHITE);
		b.setTextSize(TypedValue.COMPLEX_UNIT_SP, m.panelText());
		b.setGravity(Gravity.CENTER);
		int target = m.px(m.panelRow());
		b.setMinWidth(target);
		b.setMinHeight(target);
		b.setPadding(m.px(20), 0, m.px(20), 0);
		b.setBackgroundResource(R.drawable.yt_button_bg);
		b.setClickable(true);
		b.setFocusable(true);
		b.setOnClickListener(l);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		int mg = m.px(8);
		lp.setMargins(mg, mg, mg, mg);
		b.setLayoutParams(lp);
		return b;
	}

	@SuppressLint("ClickableViewAccessibility")
	private void repeat(TextView b, int d) {
		Runnable again = new Runnable() {
			@Override
			public void run() {
				if (!running) return;
				step(d);
				b.postDelayed(this, 90);
			}
		};
		repeats.add(() -> b.removeCallbacks(again));
		b.setOnClickListener(v -> {
			if (touchClick) touchClick = false;
			else step(d);
		});
		b.setOnTouchListener((v, e) -> {
			switch (e.getActionMasked()) {
				case MotionEvent.ACTION_DOWN -> {
					v.setPressed(true);
					step(d);
					v.postDelayed(again, 450);
				}
				case MotionEvent.ACTION_UP -> {
					v.setPressed(false);
					v.removeCallbacks(again);
					touchClick = true;
					v.performClick();
				}
				case MotionEvent.ACTION_CANCEL -> {
					v.setPressed(false);
					v.removeCallbacks(again);
				}
				default -> {
				}
			}
			return true;
		});
	}

	private void step(int d) {
		offsetMs = YoutubeAddon.clampAvOffset(offsetMs + d);
		showValue();
	}

	private void showValue() {
		value.setText(YoutubeSettingsPanel.avLabel(value.getContext(), offsetMs));
		if (value.isAttachedToWindow() && !YtMotion.off()) {
			value.setAlpha(0.35f);
			value.animate().cancel();
			value.animate().alpha(1f).setDuration(150).setInterpolator(YtMotion.STANDARD).start();
		}
	}

	private final Runnable backHandler = () -> close(true);

	private void close(boolean save) {
		if (!running) return;
		running = false;
		web.removeBack(backHandler);
		Choreographer.getInstance().removeFrameCallback(frame);
		for (Runnable r : repeats) r.run();
		if (root.getParent() == parent) parent.removeView(root);
		if (save) {
			web.setAvOffset(offsetMs);
			Log.i(String.format(java.util.Locale.ROOT, "A/V offset saved: %d ms (%s)", web.getAddon().avOffset(),
					me.aap.fermata.util.CrashLog.carConnected ? "car" : "phone"));
		}
		if (wasPlaying && web.isAttachedToWindow()) web.play();
	}

	private final Choreographer.FrameCallback frame = new Choreographer.FrameCallback() {
		@Override
		public void doFrame(long t) {
			if (!running) return;
			Choreographer.getInstance().postFrameCallback(this);
			boolean on = false;
			AudioTrack tr = track;
			try {
				if (testOn && (tr != null) && (chirpBase < 0) && !autoBusy && tr.getTimestamp(ts)) {
					long f = ts.framePosition + (t + FRAME_NS - ts.nanoTime) * RATE / 1_000_000_000L;
					int off = offsetMs;
					long flashAt = (off > 0) ? (long) off * RATE / 1000 : 0;
					on = Math.floorMod(f - flashAt, (long) PERIOD) < FLASH;
				}
			} catch (Exception ignore) {
			}
			flash.setAlpha(on ? 1f : 0f);
		}
	};

	private void writeLoop() {
		AudioTrack tr = null;
		try {
			Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO);
			int min = AudioTrack.getMinBufferSize(RATE, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT);
			tr = new AudioTrack.Builder()
					.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA)
							.setContentType(AudioAttributes.CONTENT_TYPE_MOVIE).build())
					.setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
							.setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
							.setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
					.setBufferSizeInBytes(Math.max(min, RATE / 5 * 2)).setTransferMode(AudioTrack.MODE_STREAM).build();
			tr.play();
			track = tr;
			short[] buf = new short[CHUNK];
			long pos = 0;
			while (running) {
				if (autoRequested && (chirpBase < 0)) {
					autoRequested = false;
					chirpBase = pos + LEAD;
				}
				int off = offsetMs;
				long beepAt = (off < 0) ? (long) -off * RATE / 1000 : 0;
				long cb = chirpBase;
				for (int i = 0; i < CHUNK; i++) {
					long f = pos + i;
					float s = 0;
					if (cb >= 0) {
						long d = f - cb;
						if ((d >= 0) && (d / CHIRP_GAP < CHIRPS) && (d % CHIRP_GAP < CHIRP)) s = chirp[(int) (d % CHIRP_GAP)];
					} else {
						long j = Math.floorMod(f - beepAt, (long) PERIOD);
						if (testOn && (j < BEEP)) s = 0.5f * beep[(int) j];
					}
					buf[i] = (short) (s * 0.8f * Short.MAX_VALUE);
				}
				for (int done = 0; running && (done < CHUNK); ) {
					int n = tr.write(buf, done, CHUNK - done, AudioTrack.WRITE_NON_BLOCKING);
					if (n < 0) throw new IllegalStateException("AudioTrack.write " + n);
					if (n == 0) Thread.sleep(5);
					done += n;
				}
				pos += CHUNK;
			}
		} catch (Exception ex) {
			Log.e(ex, "A/V calibration sound failed");
		} finally {
			track = null;
			if (tr != null) {
				try {
					tr.pause();
					tr.flush();
				} catch (Exception ignore) {
				}
				tr.release();
			}
		}
	}

	private void showStatus(int res) {
		status.setText(res);
	}

	private void auto() {
		if (autoBusy || !running) return;
		Context ctx = root.getContext();
		if (ContextCompat.checkSelfPermission(ctx, RECORD_AUDIO) == PERMISSION_GRANTED) {
			startAuto();
			return;
		}
		MainActivityDelegate a = MainActivityDelegate.get(ctx);
		if (a.isCarActivityNotMirror()) {
			try {
				Context app = ctx.getApplicationContext();
				app.startActivity(new android.content.Intent(app, me.aap.fermata.ui.activity.MainActivity.class)
						.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
						.putExtra(me.aap.fermata.ui.activity.MainActivity.EXTRA_REQUEST_MIC, true));
			} catch (Exception ex) {
				Log.e(ex, "Failed to ask the phone for the microphone");
			}
			showStatus(R.string.av_mic_phone);
			return;
		}
		a.getAppActivity().checkPermissions(RECORD_AUDIO).main().onCompletion((r, err) -> {
			if ((err == null) && (r != null) && (r.length > 0) && (r[0] == PERMISSION_GRANTED)) startAuto();
			else showStatus(R.string.av_mic_phone);
		});
	}

	private void startAuto() {
		if (autoBusy || !running) return;
		autoBusy = true;
		showStatus(R.string.av_auto_listening);
		Context ctx = root.getContext().getApplicationContext();
		new Thread(() -> {
			Integer ms = null;
			try {
				ms = measure(ctx);
			} catch (Exception ex) {
				Log.e(ex, "A/V calibration failed");
			}
			Integer result = ms;
			root.post(() -> {
				autoBusy = false;
				if (!running) return;
				if (result == null) {
					showStatus(R.string.av_auto_fail);
					return;
				}
				offsetMs = result;
				showValue();
				status.setText(root.getContext().getString(R.string.av_auto_result, result));
			});
		}, "AvCalibrationAuto").start();
	}

	@SuppressLint("MissingPermission")
	private Integer measure(Context ctx) {
		if (ContextCompat.checkSelfPermission(ctx, RECORD_AUDIO) != PERMISSION_GRANTED) return null;
		int src = MediaRecorder.AudioSource.VOICE_RECOGNITION;
		AudioManager am = ctx.getSystemService(AudioManager.class);
		if ((am != null) && "true".equals(am.getProperty(AudioManager.PROPERTY_SUPPORT_AUDIO_SOURCE_UNPROCESSED))) {
			src = MediaRecorder.AudioSource.UNPROCESSED;
		}
		int min = AudioRecord.getMinBufferSize(RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT);
		AudioRecord rec = null;
		AudioTimestamp pts = new AudioTimestamp();
		AudioTimestamp rts = new AudioTimestamp();
		short[] data = new short[RATE * 8];
		int n = 0;
		long cb = -1, pFrame = -1, pNano = 0, rFrame = -1, rNano = 0;
		try {
			rec = new AudioRecord(src, RATE, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT,
					Math.max(min, RATE / 5 * 2));
			if (rec.getState() != AudioRecord.STATE_INITIALIZED) return null;
			rec.startRecording();
			autoRequested = true;
			long deadline = System.nanoTime() + 8_000_000_000L;
			long stopNano = Long.MAX_VALUE;
			while (running && (n < data.length) && (System.nanoTime() < Math.min(deadline, stopNano))) {
				int r = rec.read(data, n, Math.min(CHUNK, data.length - n));
				if (r < 0) throw new IllegalStateException("AudioRecord.read " + r);
				n += r;
				if (rec.getTimestamp(rts, AudioTimestamp.TIMEBASE_MONOTONIC) == AudioRecord.SUCCESS) {
					rFrame = rts.framePosition;
					rNano = rts.nanoTime;
				}
				cb = chirpBase;
				AudioTrack tr = track;
				if ((cb >= 0) && (tr != null) && tr.getTimestamp(pts) && (pts.framePosition > cb)) {
					pFrame = pts.framePosition;
					pNano = pts.nanoTime;
					long end = cb + (long) CHIRPS * CHIRP_GAP;
					stopNano = pNano + (end - pFrame) * 1_000_000_000L / RATE + 700_000_000L;
				}
			}
		} finally {
			chirpBase = -1;
			if (rec != null) {
				try {
					rec.stop();
				} catch (Exception ignore) {
				}
				rec.release();
			}
		}
		if ((cb < 0) || (pFrame < 0) || (rFrame < 0)) return null;

		float[] x = new float[n];
		for (int i = 0; i < n; i++) x[i] = data[i];
		double et = 0;
		for (float c : chirp) et += c * c;
		long[] lat = new long[CHIRPS];
		double weakest = 1;
		for (int k = 0; k < CHIRPS; k++) {
			long pf = cb + (long) k * CHIRP_GAP;
			long presNs = pNano + (pf - pFrame) * 1_000_000_000L / RATE;
			long expected = rFrame + (presNs - rNano) * RATE / 1_000_000_000L;
			int from = (int) Math.max(0, expected - RATE / 50);
			int to = (int) Math.min(n - CHIRP, expected + SEARCH);
			if (to <= from) return null;
			double ew = 0;
			for (int j = 0; j < CHIRP; j++) ew += x[from + j] * x[from + j];
			double best = 0;
			int at = -1;
			for (int l = from; l <= to; l++) {
				if (l > from) {
					double o = x[l - 1], e = x[l + CHIRP - 1];
					ew += e * e - o * o;
				}
				if (ew <= 0) continue;
				double c = 0;
				for (int j = 0; j < CHIRP; j++) c += x[l + j] * chirp[j];
				double ncc = Math.abs(c) / Math.sqrt(et * ew);
				if (ncc > best) {
					best = ncc;
					at = l;
				}
			}
			if (at < 0) return null;
			weakest = Math.min(weakest, best);
			long arrNs = rNano + (at - rFrame) * 1_000_000_000L / RATE;
			lat[k] = arrNs - presNs;
		}
		long[] sorted = lat.clone();
		Arrays.sort(sorted);
		long spread = sorted[CHIRPS - 1] - sorted[0];
		long median = sorted[CHIRPS / 2];
		int step = YoutubeAddon.AV_OFFSET_STEP;
		int ms = YoutubeAddon.clampAvOffset(Math.round(median / 1e6f / step) * step);
		long[] latMs = new long[CHIRPS];
		for (int k = 0; k < CHIRPS; k++) latMs[k] = lat[k] / 1_000_000L;
		boolean ok = (weakest >= MIN_PEAK) && (spread <= MAX_SPREAD_NS);
		Log.i(String.format(java.util.Locale.ROOT,
				"A/V calibration: latency=%s ms, median=%d ms, spread=%d ms, peak=%.2f, ok=%b, offset=%d ms",
				Arrays.toString(latMs), median / 1_000_000L, spread / 1_000_000L, weakest, ok, ms));
		return ok ? ms : null;
	}
}
