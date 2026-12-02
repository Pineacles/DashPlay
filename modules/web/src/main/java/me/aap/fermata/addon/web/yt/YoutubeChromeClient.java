package me.aap.fermata.addon.web.yt;

import android.graphics.Color;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;

import me.aap.fermata.addon.web.FermataChromeClient;
import me.aap.fermata.addon.web.FermataWebView;
import me.aap.fermata.media.service.MediaSessionCallback;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.view.VideoView;

import static android.support.v4.media.session.PlaybackStateCompat.STATE_PAUSED;
import static android.support.v4.media.session.PlaybackStateCompat.STATE_PLAYING;
import static android.view.View.GONE;
import static android.view.View.VISIBLE;
import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;

/**
 * @author Andrey Pavlenko
 */
public class YoutubeChromeClient extends FermataChromeClient {
	private static final long COVER_MS = 6000;
	private YoutubeOverlay overlay;
	private View touchLayer;
	private boolean theatrePass;
	private static final long SPIN_DELAY_MS = 600;
	private static final long SPIN_MAX_MS = 300000;
	private android.widget.ProgressBar spinner;
	private final Runnable spin = () -> {
		if (spinner != null) spinner.setVisibility(VISIBLE);
	};
	private final Runnable unspin = () -> {
		coverBusy = false;
		setTheatreBusy(false);
		getWebView().evaluateJavascript("if (window.__fermataBusyOff) window.__fermataBusyOff();", null);
	};
	private boolean coverBusy;
	private boolean pageBusy;
	private final Runnable uncover = () -> {
		if (touchLayer != null) touchLayer.setBackground(null);
		setCoverBusy(false);
	};

	public YoutubeChromeClient(FermataWebView web, VideoView videoView) {
		super(web, videoView);
	}

	@Override
	public VideoView getFullScreenView() {
		return (VideoView) super.getFullScreenView();
	}

	protected void addCustomView(View view) {
		VideoView vv = getFullScreenView();
		((ViewGroup) vv.getChildAt(0)).addView(view, 0, new ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT));
		vv.setVisibility(VISIBLE);
		createOverlay(vv);
	}

	protected void removeCustomView(View view) {
		VideoView vv = getFullScreenView();
		((ViewGroup) vv.getChildAt(0)).removeView(view);
		vv.setVisibility(GONE);
		destroyOverlay();
	}

	protected void setFullScreen(MainActivityDelegate a, boolean fullScreen) {
		a.setVideoMode(fullScreen, getFullScreenView());
	}

	@Override
	public void onShowCustomView(View view, CustomViewCallback callback) {
		if (getWebView() instanceof YoutubeWebView w) w.leaveMoreVideos();
		hideTheatre();
		getWebView().setVisibility(GONE);
		super.onShowCustomView(view, callback);
		updateRail();
	}

	@Override
	public void onHideCustomView() {
		super.onHideCustomView();
		if (getWebView() instanceof YoutubeWebView w) w.restoreTheatreLayer();
		updateRail();
	}

	private void updateRail() {
		if (getWebView() instanceof YoutubeWebView w) w.updateRail();
	}

	@Override
	public boolean canEnterFullScreen() {
		MainActivityDelegate a = MainActivityDelegate.get(getWebView().getContext());
		MediaSessionCallback cb = a.getMediaSessionCallback();
		if (!((cb.getEngine() instanceof YoutubeMediaEngine))) return false;
		int st = cb.getPlaybackState().getState();
		return (st == STATE_PLAYING) || (st == STATE_PAUSED);
	}

	protected boolean onTouchEvent(View v, MotionEvent event) {
		if (!isFullScreen()) return false;
		YoutubeWebView w = (YoutubeWebView) getWebView();
		if (w.getAddon().youtubePlayerControls()) {
			if (!w.videoFullScreen) return super.onTouchEvent(v, event);
			return getFullScreenView().onTouchEvent(event);
		}
		if (overlay != null && overlay.onSwipeUp(event, v)) return true;
		if (event.getAction() == MotionEvent.ACTION_UP && overlay != null) {
			overlay.onTapUp(event, v);
			return true;
		}
		return event.getAction() == MotionEvent.ACTION_DOWN;
	}

	void showTheatre(YoutubeMediaEngine engine, boolean ready) {
		if (touchLayer != null) return;
		theatrePass = false;
		FermataWebView webView = getWebView();
		if (!(webView.getParent() instanceof ViewGroup root) || !(webView instanceof YoutubeWebView ytWeb)) return;
		touchLayer = new View(webView.getContext());
		touchLayer.setBackgroundColor(Color.BLACK);
		touchLayer.setOnTouchListener(this::onTheatreTouch);
		root.addView(touchLayer, new ViewGroup.LayoutParams(MATCH_PARENT, MATCH_PARENT));
		spinner = new android.widget.ProgressBar(webView.getContext(), null, 0,
				android.R.style.Widget_Material_ProgressBar_Large);
		spinner.setIndeterminateTintList(android.content.res.ColorStateList.valueOf(Color.WHITE));
		spinner.setVisibility(GONE);
		int size = Math.round(64 * webView.getResources().getDisplayMetrics().density);
		root.addView(spinner, new android.widget.FrameLayout.LayoutParams(size, size, android.view.Gravity.CENTER));
		if (overlay == null) overlay = new YoutubeOverlay(ytWeb, engine, root);
		overlay.setPass(theatrePass);
		if (ready) {
			uncover.run();
		} else {
			pageBusy = false;
			touchLayer.postDelayed(uncover, COVER_MS);
			setCoverBusy(true);
		}
	}

	void hideTheatre() {
		if (touchLayer == null) return;
		touchLayer.removeCallbacks(uncover);
		destroyOverlay();
		setCoverBusy(false);
		spinner.removeCallbacks(spin);
		spinner.removeCallbacks(unspin);
		if (touchLayer.getParent() instanceof ViewGroup g) {
			g.removeView(touchLayer);
			g.removeView(spinner);
		}
		touchLayer = null;
		spinner = null;
	}

	void setTheatreBusy(boolean busy) {
		pageBusy = busy;
		updateSpinner();
	}

	private void setCoverBusy(boolean busy) {
		coverBusy = busy;
		updateSpinner();
	}

	private void updateSpinner() {
		if (spinner == null) return;
		boolean on = (coverBusy || pageBusy) && !theatrePass;
		spinner.removeCallbacks(spin);
		if (!on) {
			spinner.removeCallbacks(unspin);
			spinner.setVisibility(GONE);
		} else if (spinner.getVisibility() != VISIBLE) {
			spinner.postDelayed(spin, SPIN_DELAY_MS);
			spinner.removeCallbacks(unspin);
			spinner.postDelayed(unspin, SPIN_MAX_MS);
		}
	}

	void coverTheatre() {
		if (touchLayer == null) return;
		touchLayer.setBackgroundColor(Color.BLACK);
		touchLayer.removeCallbacks(uncover);
		touchLayer.postDelayed(uncover, COVER_MS);
		pageBusy = false;
		setCoverBusy(true);
	}

	void setTheatrePass(boolean pass) {
		theatrePass = pass;
		if (touchLayer == null) return;
		touchLayer.setVisibility(pass ? GONE : VISIBLE);
		if (overlay != null) overlay.setPass(pass);
		updateSpinner();
	}

	void uncoverTheatre() {
		if (touchLayer == null) return;
		touchLayer.removeCallbacks(uncover);
		pageBusy = false;
		uncover.run();
	}

	boolean onTheatreTouch(View v, MotionEvent event) {
		if (overlay == null) return true;
		if (overlay.onSwipeUp(event, v)) return true;
		if (event.getAction() == MotionEvent.ACTION_UP) overlay.onTapUp(event, v);
		return true;
	}

	YoutubeOverlay getOverlay() {
		return overlay;
	}

	private void createOverlay(VideoView vv) {
		if (overlay != null) return;
		FermataWebView webView = getWebView();
		if (!(webView instanceof YoutubeWebView ytWeb)) return;
		if (ytWeb.getAddon().youtubePlayerControls()) return;
		MainActivityDelegate a = MainActivityDelegate.get(webView.getContext());
		MediaSessionCallback cb = a.getMediaSessionCallback();
		if (cb.getEngine() instanceof YoutubeMediaEngine yme) {
			overlay = new YoutubeOverlay(ytWeb, yme, vv);
		}
	}

	private void destroyOverlay() {
		if (overlay != null) {
			overlay.destroy();
			overlay = null;
		}
	}
}
