package me.aap.fermata.addon.web.yt;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;
import android.os.Handler;
import android.os.Looper;

import androidx.annotation.Nullable;

import me.aap.utils.log.Log;

final class YoutubeEarcon {
	static final int START = 0;
	static final int DONE = 1;
	static final int ERROR = 2;
	private static final String[] NAMES = {"start", "stop", "error"};
	private static final int RATE = 48000;
	private static final long TAIL_MS = 120;

	private YoutubeEarcon() {
	}

	static void play(int kind, @Nullable Runnable after) {
		Handler h = new Handler(Looper.getMainLooper());
		boolean[] called = {false};
		Runnable done = () -> {
			if (called[0]) return;
			called[0] = true;
			if (after != null) after.run();
		};
		AudioTrack t = null;
		try {
			short[] pcm = pcm(kind);
			t = new AudioTrack.Builder()
					.setAudioAttributes(new AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ASSISTANT)
							.setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
					.setAudioFormat(new AudioFormat.Builder().setSampleRate(RATE)
							.setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
							.setEncoding(AudioFormat.ENCODING_PCM_16BIT).build())
					.setBufferSizeInBytes(pcm.length * 2).setTransferMode(AudioTrack.MODE_STATIC).build();
			t.write(pcm, 0, pcm.length);
			t.setNotificationMarkerPosition(pcm.length - 1);
			t.setPlaybackPositionUpdateListener(new AudioTrack.OnPlaybackPositionUpdateListener() {
				@Override
				public void onMarkerReached(AudioTrack track) {
					h.postDelayed(done, TAIL_MS);
				}

				@Override
				public void onPeriodicNotification(AudioTrack track) {
				}
			}, h);
			Log.i("Voice: tone ", NAMES[kind]);
			t.play();
			long ms = pcm.length * 1000L / RATE;
			h.postDelayed(done, ms + 600);
			AudioTrack tr = t;
			h.postDelayed(tr::release, ms + 1500);
		} catch (Exception ex) {
			Log.e(ex, "Voice: tone failed");
			if (t != null) t.release();
			done.run();
		}
	}

	private static short[] pcm(int kind) {
		double[][] notes = switch (kind) {
			case START -> new double[][]{{660, 0, 90, 0.28}, {990, 60, 110, 0.28}};
			case DONE -> new double[][]{{1320, 0, 100, 0.2}};
			default -> new double[][]{{440, 0, 110, 0.18}, {330, 90, 140, 0.18}};
		};
		int len = 0;
		for (double[] n : notes) len = Math.max(len, (int) ((n[1] + n[2]) * RATE / 1000));
		double[] mix = new double[len];
		for (double[] n : notes) {
			int from = (int) (n[1] * RATE / 1000), cnt = (int) (n[2] * RATE / 1000);
			double attack = 0.004 * RATE, decay = cnt / 3.0;
			for (int i = 0; i < cnt; i++) {
				double env = Math.min(1, i / attack) * Math.exp(-i / decay) * Math.min(1, (cnt - i) / (0.005 * RATE));
				mix[from + i] += n[3] * env * Math.sin(2 * Math.PI * n[0] * i / RATE);
			}
		}
		short[] pcm = new short[len];
		for (int i = 0; i < len; i++) pcm[i] = (short) (Math.max(-1, Math.min(1, mix[i])) * Short.MAX_VALUE);
		return pcm;
	}
}
