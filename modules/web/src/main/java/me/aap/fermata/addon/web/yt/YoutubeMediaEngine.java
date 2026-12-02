package me.aap.fermata.addon.web.yt;

import static me.aap.fermata.media.pref.MediaPrefs.MEDIA_ENG_YT;
import static me.aap.fermata.util.Utils.dynCtx;
import static me.aap.utils.async.Completed.completed;
import static me.aap.utils.async.Completed.completedNull;

import android.content.Context;
import android.content.res.Resources;
import android.graphics.Bitmap;
import android.media.AudioManager;
import android.media.MediaMetadata;
import android.support.v4.media.MediaMetadataCompat;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.core.content.res.ResourcesCompat;
import androidx.media.AudioFocusRequestCompat;

import com.google.android.play.core.splitcompat.SplitCompat;

import java.util.regex.Pattern;

import me.aap.fermata.BuildConfig;
import me.aap.fermata.addon.web.FermataChromeClient;
import me.aap.fermata.addon.web.R;
import me.aap.fermata.addon.web.yt.YoutubeAddon.VideoScale;
import me.aap.fermata.media.engine.MediaEngine;
import me.aap.fermata.media.lib.ExtPlayable;
import me.aap.fermata.media.lib.ExtRoot;
import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.media.lib.MediaLib.BrowsableItem;
import me.aap.fermata.media.lib.MediaLib.PlayableItem;
import me.aap.fermata.media.service.MediaSessionCallback;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.view.VideoView;
import me.aap.utils.app.App;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.log.Log;
import me.aap.utils.text.SharedTextBuilder;
import me.aap.utils.ui.UiUtils;
import me.aap.utils.ui.menu.OverlayMenu;
import me.aap.utils.ui.menu.OverlayMenuItem;
import me.aap.utils.vfs.VirtualResource;
import me.aap.utils.vfs.generic.GenericFileSystem;

/**
 * @author Andrey Pavlenko
 */
class YoutubeMediaEngine implements MediaEngine, OverlayMenu.SelectionHandler {
	private static final int VIDEO_QUALITY_MASK = 1 << 31;
	private static final int SPEED_MASK = 1 << 30;
	private static final int CAPTIONS_MASK = 1 << 29;
	private static final int CAPTIONS_OFF = CAPTIONS_MASK | 0xFFFF;
	static final float[] SPEED_OPTIONS = {0.25f, 0.5f, 0.75f, 1.0f, 1.25f, 1.5f, 1.75f, 2.0f};
	private static final Pattern VIDEO_ID = Pattern.compile("^[A-Za-z0-9_-]{11}$");
	private static final String ID = "youtube";
	private static final String CURRENT_ID = ID + ":current";
	private static final String NEXT_ID = ID + ":next";
	private static final String PREV_ID = ID + ":prev";
	private static final String END_ID = ID + ":end";
	private final YoutubeWebView web;
	private final MediaSessionCallback cb;
	private final ExtRoot mediaRoot;
	private final YoutubeItem next;
	private final YoutubeItem prev;
	private final YoutubeItem end;
	private YoutubeItem current;
	private String qualityUrl;
	private boolean ignorePause;
	private boolean playing;
	private String artId;
	private FutureSupplier<Bitmap> art;

	public YoutubeMediaEngine(YoutubeWebView web, MainActivityDelegate a) {
		this.web = web;
		cb = a.getMediaSessionCallback();
		mediaRoot = new ExtRoot("youtube", a.getLib());
		next = new YoutubeItem(NEXT_ID, mediaRoot, GenericFileSystem.getInstance().create("http://youtube.com/next"));
		prev = new YoutubeItem(PREV_ID, mediaRoot, GenericFileSystem.getInstance().create("http://youtube.com/prev"));
		end = new YoutubeItem(END_ID, mediaRoot, GenericFileSystem.getInstance().create("http://youtube.com/end")) {
			@NonNull
			@Override
			public FutureSupplier<PlayableItem> getNextPlayable() {
				return completed(next);
			}
		};
	}

	void playing(String url) {
		if (url == null) url = "";
		if (url.startsWith("blob:")) url = url.substring(5);
		String page = YoutubeWebView.videoId(String.valueOf(web.getUrl()));
		if ((current instanceof Current c) && !url.isEmpty() && c.url.equals(url) && c.page.equals(page)) {
			playing = true;
			cb.setEngine(this);
			cb.onEngineStarted(this);
			notifyOverlay(true);
			web.videoPlaying();
			web.startHeartbeat();
			return;
		}
		current = new Current(url, page);
		playing = true;
		Log.i("YouTube PLAYING");
		web.applyCaptionPref();
		if (!web.getAddon().autoHighestQuality()) {
			qualityUrl = null;
		} else if (!url.isEmpty() && !url.equals(qualityUrl)) {
			qualityUrl = url;
			web.setHighestVideoQuality();
		}
		cb.setEngine(this);
		cb.onEngineStarted(this);
		notifyOverlay(true);
		web.videoPlaying();
		web.startHeartbeat();
	}

	void positionChanged(String data) {
		if ((data == null) || !(current instanceof Current c)) return;
		String[] f = data.split(";", 3);
		if ((f.length < 3) || !c.page.equals(YoutubeWebView.videoId(f[2]))) return;
		try {
			cb.onEnginePosition(this, Long.parseLong(f[0]));
		} catch (NumberFormatException ignore) {
		}
	}

	void ended() {
		Log.i("YouTube ENDED");
		playing = false;
		current = end;
		qualityUrl = null;
		cb.onEngineEnded(this);
		notifyOverlay(false);
	}

	YoutubeWebView getWebView() {
		return web;
	}

	void pageRemoved() {
		if (cb.getEngine() == this) cb.onStop();
	}

	void paused() {
		Log.i("YouTube PAUSED");
		playing = false;
		ignorePause = true;
		cb.onPause();
		ignorePause = false;
		notifyOverlay(false);
		// The WebView holds the audio focus
		web.postDelayed(() -> {
			AudioManager am = web.getContext().getSystemService(AudioManager.class);
			if (!playing && (am != null)) Log.i("After pause: other audio playing=", am.isMusicActive());
		}, 4000);
	}

	private void notifyOverlay(boolean isPlaying) {
		FermataChromeClient chrome = web.getWebChromeClient();
		if (chrome instanceof YoutubeChromeClient ytc) {
			YoutubeOverlay overlay = ytc.getOverlay();
			if (overlay != null) overlay.onPlayingChanged(isPlaying);
		}
	}

	boolean isYoutubePlaying() {
		return playing && current != null && current != end;
	}

	@Override
	public int getId() {
		return MEDIA_ENG_YT;
	}

	@Override
	public void prepare(PlayableItem source) {
		if (source == next) {
			web.next();
		} else if (source == prev) {
			web.prev();
		} else {
			cb.onEnginePrepared(this);
		}
	}

	@Override
	public void start() {
		playing = true;
		web.play();
	}

	@Override
	public void stop() {
		Log.i("YouTube STOPPED");
		playing = false;
		if ((current == null) || (current == end)) return;
		current = null;
		qualityUrl = null;
		web.stop();
	}

	@Override
	public void pause() {
		playing = false;
		if (!ignorePause) web.pause();
	}

	@Override
	public PlayableItem getSource() {
		return current;
	}

	@Override
	public FutureSupplier<Long> getDuration() {
		return web.getDuration();
	}

	@Override
	public FutureSupplier<Long> getPosition() {
		return web.getPosition();
	}

	@Override
	public void setPosition(long position) {
		web.setPosition(position);
	}

	@Override
	public FutureSupplier<Float> getSpeed() {
		return web.getSpeed();
	}

	@Override
	public void setSpeed(float speed) {
		web.setSpeed(speed);
	}

	@Override
	public void setVideoView(VideoView view) {
	}

	@Override
	public float getVideoWidth() {
		return 0;
	}

	@Override
	public float getVideoHeight() {
		return 0;
	}

	@Override
	public void close() {
	}

	@Override
	public boolean requestAudioFocus(@Nullable AudioManager audioManager, @Nullable AudioFocusRequestCompat audioFocusReq) {
		return true;
	}

	@Override
	public void releaseAudioFocus(@Nullable AudioManager audioManager, @Nullable AudioFocusRequestCompat audioFocusReq) {
	}

	@Override
	public boolean hasVideoMenu() {
		return true;
	}

	@Override
	public void contributeToMenu(OverlayMenu.Builder b) {
		Context ctx = dynCtx(web.getContext());
		Resources r = ctx.getResources();
		SplitCompat.install(ctx);
		b.addItem(R.id.video_quality,
				ResourcesCompat.getDrawable(r, R.drawable.video_quality, ctx.getTheme()),
				r.getString(R.string.video_quality)).setFutureSubmenu(this::videoQualityMenu);
		b.addItem(me.aap.fermata.R.id.speed,
				ResourcesCompat.getDrawable(r, me.aap.fermata.R.drawable.speed, ctx.getTheme()),
				r.getString(me.aap.fermata.R.string.speed)).setFutureSubmenu(this::speedMenu);
		b.addItem(R.id.yt_captions,
				ResourcesCompat.getDrawable(r, me.aap.fermata.R.drawable.subtitles, ctx.getTheme()),
				r.getString(R.string.captions)).setFutureSubmenu(this::captionsMenu);
		b.addItem(me.aap.fermata.R.id.video_scaling,
				ResourcesCompat.getDrawable(r, R.drawable.video_scaling, ctx.getTheme()),
				r.getString(me.aap.fermata.R.string.video_scaling)).setSubmenu(this::videoScalingMenu);
	}

	private FutureSupplier<Void> videoQualityMenu(OverlayMenu.Builder b) {
		b.setSelectionHandler(this);
		return web.getVideoQualities().timeout(1100).main()
				.onFailure(err -> Log.e(err, "Failed to load video qualities"))
				.map(qualities -> {
					if ((qualities == null) || (qualities.isEmpty())) {
						b.addItem(me.aap.fermata.R.id.auto, null, me.aap.fermata.R.string.auto)
								.setChecked(true, true);
						return null;
					}

					String[] all = qualities.split(";");
					for (int i = 0; i < all.length; i++) {
						String q = all[i];
						if (q.startsWith("*")) q = q.substring(1);
						b.addItem(UiUtils.getArrayItemId(i), null, q).setChecked(q != all[i], true)
								.setData(i | VIDEO_QUALITY_MASK);
					}
					return null;
				});
	}

	private FutureSupplier<Void> speedMenu(OverlayMenu.Builder b) {
		b.setSelectionHandler(this);
		return web.getSpeed().timeout(1100).main()
				.onFailure(err -> Log.e(err, "Failed to get current speed"))
				.map(currentSpeed -> {
					if (currentSpeed == null) currentSpeed = 1.0f;
					for (int i = 0; i < SPEED_OPTIONS.length; i++) {
						float speed = SPEED_OPTIONS[i];
						String label = (speed == 1.0f) ? "Normal" : String.valueOf(speed) + "x";
						b.addItem(UiUtils.getArrayItemId(i), null, label)
								.setChecked(Math.abs(speed - currentSpeed) < 0.01f, true)
								.setData(i | SPEED_MASK);
					}
					return null;
				});
	}

	private FutureSupplier<Void> captionsMenu(OverlayMenu.Builder b) {
		b.setSelectionHandler(this);
		return web.getCaptionTracks().timeout(1100).main()
				.onFailure(err -> Log.e(err, "Failed to load caption tracks"))
				.map(tracks -> {
					Context ctx = dynCtx(web.getContext());
					SplitCompat.install(ctx);
					b.addItem(UiUtils.getArrayItemId(0), null,
							ctx.getResources().getString(R.string.captions_off))
							.setData(CAPTIONS_OFF);

					if (tracks != null && !tracks.isEmpty()) {
						String[] all = tracks.split(";");
						for (int i = 0; i < all.length; i++) {
							String t = all[i];
							boolean active = t.startsWith("*");
							if (active) t = t.substring(1);
							b.addItem(UiUtils.getArrayItemId(i + 1), null, t)
									.setChecked(active, true)
									.setData(i | CAPTIONS_MASK);
						}
					}
					return null;
				});
	}

	private void videoScalingMenu(OverlayMenu.Builder b) {
		VideoScale scale = web.getAddon().getScale();
		b.addItem(me.aap.fermata.R.id.video_scaling_best, null, me.aap.fermata.R.string.video_scaling_best)
				.setChecked(scale == VideoScale.CONTAIN, true);
		b.addItem(me.aap.fermata.R.id.video_scaling_fill, null, me.aap.fermata.R.string.video_scaling_fill)
				.setChecked(scale == VideoScale.FILL, true);
		b.addItem(R.id.video_scaling_fill_proportional, null, R.string.video_scaling_fill_proportional)
				.setChecked(scale == VideoScale.COVER, true);
		b.addItem(me.aap.fermata.R.id.video_scaling_orig, null, me.aap.fermata.R.string.video_scaling_orig)
				.setChecked(scale == VideoScale.NONE, true);
		b.setSelectionHandler(this);
	}

	@Override
	public boolean menuItemSelected(OverlayMenuItem item) {
		int itemId = item.getItemId();
		if (itemId == me.aap.fermata.R.id.video_scaling_best) {
			web.setScale(VideoScale.CONTAIN);
			return true;
		} else if (itemId == me.aap.fermata.R.id.video_scaling_fill) {
			web.setScale(VideoScale.FILL);
			return true;
		} else if (itemId == R.id.video_scaling_fill_proportional) {
			web.setScale(VideoScale.COVER);
			return true;
		} else if (itemId == me.aap.fermata.R.id.video_scaling_orig) {
			web.setScale(VideoScale.NONE);
			return true;
		} else if (item.getData() instanceof Integer) {
			int d = item.getData();
			if ((d & VIDEO_QUALITY_MASK) != 0) {
				web.setVideoQuality(d & ~VIDEO_QUALITY_MASK);
				return true;
			} else if ((d & SPEED_MASK) != 0) {
				int idx = d & ~SPEED_MASK;
				if (idx >= 0 && idx < SPEED_OPTIONS.length) {
					web.setSpeed(SPEED_OPTIONS[idx]);
				}
				return true;
			} else if (d == CAPTIONS_OFF) {
				web.getAddon().setCaptionsOn(false);
				web.disableCaptions();
				return true;
			} else if ((d & CAPTIONS_MASK) != 0) {
				web.getAddon().setCaptionsOn(true);
				web.setCaptionTrack(d & ~CAPTIONS_MASK);
				return true;
			}
		}
		return false;
	}

	@Override
	public boolean isSplitModeSupported() {
		return false;
	}

	static boolean isYoutubeItem(MediaLib.Item i) {
		return (i instanceof YoutubeItem);
	}

	private class YoutubeItem extends ExtPlayable {
		public YoutubeItem(String id, @NonNull BrowsableItem parent, @NonNull VirtualResource resource) {
			super(id, parent, resource);
		}

		@Override
		public boolean isSeekable() {
			return true;
		}

		@Override
		public boolean isVideo() {
			return true;
		}

		@Override
		public int getVideoEnginePref() {
			return MEDIA_ENG_YT;
		}

		@Nullable
		@Override
		public MediaEngine getMediaEngine(@Nullable MediaEngine current,
																			MediaEngine.Listener listener) {
			return YoutubeMediaEngine.this;
		}

		@Override
		public boolean equals(@Nullable Object obj) {
			return obj == this;
		}

		@Override
		protected String buildSubtitle(MediaMetadataCompat md, SharedTextBuilder tb) {
			String artist = md.getString(MediaMetadataCompat.METADATA_KEY_ARTIST);
			return ((artist == null) || artist.isEmpty()) ? null : artist;
		}
	}

	private synchronized FutureSupplier<Bitmap> getArt(MediaLib lib, String id) {
		if (id.equals(artId)) return art;
		artId = id;
		String base = "https://i.ytimg.com/vi/" + id + "/";
		FutureSupplier<Bitmap> f = fetchThumb(lib, base + "hq720.jpg")
				.then(bm -> (bm != null) ? completed(bm) : fetchThumb(lib, base + "mqdefault.jpg"))
				.then(bm -> (bm == null) ? completedNull()
						: App.get().getExecutor().submit(() -> YoutubeArt.compose(bm)))
				.ifFail(ex -> {
					Log.d(ex, "Failed to compose art of ", id);
					return null;
				}).map(bm -> {
					if (bm == null) {
						synchronized (this) {
							if (id.equals(artId)) artId = null; // allow a retry
						}
					}
					return bm;
				});
		art = f;
		return f;
	}

	private static FutureSupplier<Bitmap> fetchThumb(MediaLib lib, String url) {
		return lib.getBitmap(url).ifFail(ex -> null);
	}

	private final class Current extends YoutubeItem {
		private final String url;
		private final String page;

		public Current(String url, String page) {
			super(CURRENT_ID, mediaRoot, GenericFileSystem.getInstance().create(url));
			this.url = url;
			this.page = page;
		}

		@NonNull
		@Override
		protected FutureSupplier<MediaMetadataCompat> loadMeta() {
			FutureSupplier<String> getTitle = web.getVideoTitle();
			FutureSupplier<String> getAuthor = web.getVideoAuthor();
			FutureSupplier<String> getId = web.getVideoId();
			return web.getDuration().then(dur -> getTitle.then(title -> getAuthor.then(author -> getId.then(id -> {
				boolean valid = (id != null) && VIDEO_ID.matcher(id).matches();
				FutureSupplier<Bitmap> a = valid ? getArt(getLib(), id) : completedNull();
				MediaMetadataCompat.Builder b = new MediaMetadataCompat.Builder();
				b.putString(MediaMetadataCompat.METADATA_KEY_TITLE, title);
				b.putString(MediaMetadataCompat.METADATA_KEY_ARTIST, (author != null) ? author : "");
				b.putLong(MediaMetadata.METADATA_KEY_DURATION, dur);
				if (a.isDone()) {
					Bitmap bm = a.peek();
					if (bm != null) b.putBitmap(MediaMetadataCompat.METADATA_KEY_ALBUM_ART, bm);
				} else {
					a.main().onSuccess(bm -> {
						if ((bm != null) && (current == this) && playing) {
							current = new Current(url, page);
							cb.onEngineStarted(YoutubeMediaEngine.this);
						}
					});
				}
				return completed(b.build());
			}))));
		}

		@NonNull
		@Override
		public FutureSupplier<PlayableItem> getPrevPlayable() {
			return completed(prev);
		}

		@NonNull
		@Override
		public FutureSupplier<PlayableItem> getNextPlayable() {
			return completed(next);
		}
	}
}
