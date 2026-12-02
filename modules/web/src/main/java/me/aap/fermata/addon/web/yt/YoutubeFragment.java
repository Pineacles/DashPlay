package me.aap.fermata.addon.web.yt;

import android.content.Context;
import android.graphics.Color;
import android.os.Bundle;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import androidx.annotation.Keep;
import androidx.annotation.NonNull;
import androidx.annotation.Nullable;
import androidx.fragment.app.FragmentManager;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import me.aap.fermata.BuildConfig;
import me.aap.fermata.FermataApplication;
import me.aap.fermata.ui.activity.MainActivity;
import me.aap.fermata.util.CrashLog;
import me.aap.utils.log.Log;
import me.aap.fermata.addon.AddonManager;
import me.aap.fermata.addon.web.FermataChromeClient;
import me.aap.fermata.addon.web.FermataWebView;
import me.aap.fermata.addon.web.R;
import me.aap.fermata.addon.web.WebBrowserAddon;
import me.aap.fermata.addon.web.WebBrowserFragment;
import me.aap.fermata.media.engine.MediaEngine;
import me.aap.fermata.media.lib.MediaLib;
import me.aap.fermata.media.service.FermataServiceUiBinder;
import me.aap.fermata.media.service.MediaSessionCallback;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.fermata.ui.view.VideoView;
import me.aap.utils.function.LongSupplier;
import me.aap.utils.pref.PreferenceStore;
import me.aap.utils.pref.PreferenceStore.Pref;
import me.aap.utils.pref.SharedPreferenceStore;
import me.aap.utils.ui.view.ToolBarView;

import static me.aap.fermata.util.Utils.dynCtx;

/**
 * @author Andrey Pavlenko
 */
@Keep
@SuppressWarnings("unused")
public class YoutubeFragment extends WebBrowserFragment implements FermataServiceUiBinder.Listener {
	static final String DEFAULT_URL = "https://m.youtube.com";
	private static final Set<String> DEFAULT_URLS = new HashSet<>(Arrays.asList(DEFAULT_URL, DEFAULT_URL + '/'));
	private static final String HOME_URL = DEFAULT_URL + '/';
	private static final String SUBSCRIPTIONS_URL = DEFAULT_URL + "/feed/subscriptions";
	private static final String HISTORY_URL = DEFAULT_URL + "/feed/history";
	private static final String YOU_URL = DEFAULT_URL + "/feed/library"; // /feed/you renders blank when signed in
	private static final Pref<LongSupplier> RESUME_POS = Pref.l("YT_RESUME_POS", 0L);
	private boolean playOnResume;
	private boolean restoringRecord;

	// Both screens would take the car's activity delegate
	private boolean carHold;

	private boolean isPhoneWhileCar() {
		return BuildConfig.AUTO && CrashLog.carConnected && !FermataApplication.get().isMirroringMode() &&
				(getActivity() instanceof MainActivity m) && !m.isCarActivity();
	}

	private View carHoldView(Context ctx) {
		FrameLayout root = new FrameLayout(ctx);
		root.setBackgroundColor(Color.BLACK);
		LinearLayout col = new LinearLayout(ctx);
		col.setOrientation(LinearLayout.VERTICAL);
		col.setGravity(Gravity.CENTER);
		int pad = Math.round(24 * ctx.getResources().getDisplayMetrics().density);
		col.setPadding(pad, pad, pad, pad);
		TextView msg = new TextView(ctx);
		msg.setText(R.string.yt_car_hold);
		msg.setTextColor(Color.WHITE);
		msg.setTextSize(TypedValue.COMPLEX_UNIT_SP, 24);
		msg.setGravity(Gravity.CENTER);
		TextView why = new TextView(ctx);
		why.setText(R.string.yt_car_hold_why);
		why.setTextColor(0xFFAAAAAA);
		why.setTextSize(TypedValue.COMPLEX_UNIT_SP, 18);
		why.setGravity(Gravity.CENTER);
		why.setPadding(0, pad, 0, 0);
		why.setVisibility(View.GONE);
		Button b = new Button(ctx);
		b.setText(R.string.yt_car_hold_button);
		b.setOnClickListener(v -> why.setVisibility((why.getVisibility() == View.VISIBLE) ? View.GONE : View.VISIBLE));
		col.addView(msg);
		LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
				ViewGroup.LayoutParams.WRAP_CONTENT);
		lp.topMargin = pad;
		col.addView(b, lp);
		col.addView(why);
		root.addView(col, new FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
				ViewGroup.LayoutParams.MATCH_PARENT, Gravity.CENTER));
		return root;
	}

	private final Runnable carChanged = () -> {
		View v = getView();
		if (v != null) v.post(this::syncCarHold);
	};
	private final Runnable syncCarHoldLater = this::syncCarHold;
	private long carGoneAt;
	private boolean toHold;
	@Nullable
	private MainActivityDelegate regDelegate;

	private void syncCarHold() {
		View v = getView();
		if ((v == null) || !isAdded()) return;
		v.removeCallbacks(syncCarHoldLater);
		boolean hold = isPhoneWhileCar();
		if (hold == carHold) {
			carGoneAt = 0;
			return;
		}
		if (!hold && (me.aap.utils.ui.activity.ActivityDelegate.getContextToDelegate() != null)) {
			long now = android.os.SystemClock.elapsedRealtime();
			if (carGoneAt == 0) carGoneAt = now;
			if (now - carGoneAt < 10000) {
				v.postDelayed(syncCarHoldLater, 500);
				return;
			}
			Log.w("The car's activity delegate is still mapped: the phone's screen rebuilt anyway");
		}
		FragmentManager fm = getParentFragmentManager();
		if (fm.isStateSaved()) return;
		Log.i(hold ? "Car connected: the phone's YouTube screen is held" :
				"Car gone: the phone's screen takes the YouTube page");
		toHold = hold;
		carGoneAt = 0;
		fm.beginTransaction().detach(this).commitNow();
		fm.beginTransaction().attach(this).commitNow();
	}

	public boolean isRestoringRecord() {
		return restoringRecord;
	}

	@Override
	public int getFragmentId() {
		return me.aap.fermata.R.id.youtube_fragment;
	}

	@Nullable
	@Override
	public View onCreateView(@NonNull LayoutInflater inflater, @Nullable ViewGroup container, @Nullable Bundle savedInstanceState) {
		carHold = isPhoneWhileCar();
		toHold = false;
		if (carHold) {
			Log.i("YouTube screen on the phone held: the car's screen is connected");
			return carHoldView(dynCtx(requireContext()));
		}
		return inflater.inflate(R.layout.youtube, container, false);
	}

	@Override
	public void onViewCreated(@NonNull View view, @Nullable Bundle state) {
		CrashLog.addCarChangeListener(carChanged);
		if (carHold) return;
		if (BuildConfig.PARKED_ONLY && !((getActivity() instanceof MainActivity m) && !m.isCarActivity()))
			YoutubeParkedCover.install(view.findViewById(R.id.ytWebView), view.findViewById(R.id.ytVideoView));
		YoutubeAddon addon = AddonManager.get().getAddon(YoutubeAddon.class);
		if (addon == null) return;
		restoringRecord = false;

		view.findViewById(R.id.yt_nav_back).setOnClickListener(b -> {
			onBackPressed();
		});
		view.findViewById(R.id.yt_nav_search).setOnClickListener(b -> {
			YoutubeWebView v = getWebView();
			if (v != null) v.onSearchClick();
		});
		openPageOnClick(view, R.id.yt_nav_home, HOME_URL);
		openPageOnClick(view, R.id.yt_nav_subscriptions, SUBSCRIPTIONS_URL);
		openPageOnClick(view, R.id.yt_nav_history, HISTORY_URL);
		openPageOnClick(view, R.id.yt_nav_you, YOU_URL);
		view.findViewById(R.id.yt_nav_settings).setOnClickListener(b ->
				MainActivityDelegate.get(b.getContext()).showFragment(me.aap.fermata.R.id.settings_fragment));
		String url;
		boolean pause;

		if (state != null) {
			url = state.getString("url", DEFAULT_URL);
			pause = state.getBoolean("pause", false);
		} else {
			url = DEFAULT_URL;
			pause = false;
		}

		MainActivityDelegate.getActivityDelegate(view.getContext()).onSuccess(a -> {
			regDelegate = a;
			YoutubeWebView webView = view.findViewById(R.id.ytWebView);
			Log.i("YouTube page init: view ", Integer.toHexString(System.identityHashCode(webView)), ", host=",
					webView.hostName(), ", car=", a.isCarActivity());
			VideoView videoView = view.findViewById(R.id.ytVideoView);
			YoutubeWebClient webClient = new YoutubeWebClient();
			YoutubeChromeClient chromeClient = new YoutubeChromeClient(webView, videoView);
			webView.init(addon, webClient, chromeClient);
			registerListeners(a);
			PreferenceStore ps = addon.getPreferenceStore();
			long pos = ps.getLongPref(RESUME_POS);
			ps.removePref(RESUME_POS);
				YoutubeWebView.Video video = (state != null) ? new YoutubeWebView.Video(url, pos, !pause) :
					a.isCarActivity() ? YoutubeWebView.takeOverVideo(a.getMediaSessionCallback(), webView) :
							null;
			YoutubeWebView.Saved saved = ((video == null) && (state == null)) ? YoutubeWebView.readRecord(addon) : null;

			if (saved != null) {
				restoringRecord = true;
				webView.restore(saved);
				return;
			}

			webView.loadUrl(DEFAULT_URL);
			if ((video != null) && !DEFAULT_URL.equals(video.url())) a.post(() -> webView.reopen(video));
		});
	}

	@Override
	public void onSaveInstanceState(@NonNull Bundle state) {
		super.onSaveInstanceState(state);
		if (carHold) return;
		String url = getUrl();
		if (url != null) state.putString("url", url);
		WebBrowserAddon addon = getAddon();
		if (addon == null) return;
		MainActivityDelegate a = MainActivityDelegate.getActivityDelegate(getContext()).peek();
		if (a == null) return;

		SharedPreferenceStore ps = addon.getPreferenceStore();
		MediaSessionCallback cb = a.getMediaSessionCallback();
		MediaEngine eng = cb.getEngine();

		if (eng instanceof YoutubeMediaEngine) {
			state.putBoolean("pause", !cb.isPlaying());
			eng.getPosition().onSuccess(pos -> ps.applyLongPref(RESUME_POS, pos));
		} else {
			ps.removePref(RESUME_POS);
		}
	}

	@Override
	public void onDestroyView() {
		CrashLog.removeCarChangeListener(carChanged);
		View view = getView();
		if (view != null) view.removeCallbacks(syncCarHoldLater);
		if (carHold) {
			super.onDestroyView();
			return;
		}
		YoutubeWebView v = getWebView();
		if (v != null) {
			v.release();
			if (toHold) {
				v.stopLoading();
				v.loadUrl("about:blank");
				v.destroy();
			}
		}
		MainActivityDelegate a = regDelegate;
		regDelegate = null;
		unregisterListeners((a != null) ? a : MainActivityDelegate.get(requireContext()));
		super.onDestroyView();
	}

	@Override
	protected void registerListeners(MainActivityDelegate a) {
		super.registerListeners(a);
		a.getMediaServiceBinder().addBroadcastListener(this);
	}

	protected void unregisterListeners(MainActivityDelegate a) {
		super.unregisterListeners(a);
		a.getMediaServiceBinder().removeBroadcastListener(this);
	}

	@Override
	public void onStart() {
		super.onStart();
		syncCarHold();
	}

	@Override
	public void onPause() {
		if (carHold) {
			super.onPause();
			return;
		}
		if (!BuildConfig.AUTO) {
			MainActivityDelegate.getActivityDelegate(getContext()).onSuccess(a -> {
				FermataServiceUiBinder b = a.getMediaServiceBinder();
				if (YoutubeMediaEngine.isYoutubeItem(b.getCurrentItem()) && b.isPlaying()) {
					b.getMediaSessionCallback().onPause();
					playOnResume = true;
				} else {
					playOnResume = false;
				}
			});
		}
		super.onPause();
		YoutubeWebView w = getWebView();
		if (w != null) w.syncVideoMode();
	}

	@Override
	public void onResume() {
		super.onResume();
		syncCarHold();
		if (carHold) return;
		updateFloatingButton();
		YoutubeWebView w = getWebView();
		if (w != null) w.updateTheatre();
		if (BuildConfig.AUTO || !playOnResume) return;
		playOnResume = false;
		MainActivityDelegate.getActivityDelegate(getContext()).onSuccess(a -> {
			FermataServiceUiBinder b = a.getMediaServiceBinder();
			if (YoutubeMediaEngine.isYoutubeItem(b.getCurrentItem())) {
				b.getMediaSessionCallback().onPlay();
			}
		});
	}

	private void openPageOnClick(View root, int id, String url) {
		root.findViewById(id).setOnClickListener(b -> {
			YoutubeWebView v = getWebView();
			if (v != null) v.openPage(url);
		});
	}

	private void updateFloatingButton() {
		if (BuildConfig.YT_ONLY)
			MainActivityDelegate.get(requireContext()).getFloatingButton()
					.setVisibility(isHidden() ? View.VISIBLE : View.GONE);
	}

	@Override
	public void onHiddenChanged(boolean hidden) {
		super.onHiddenChanged(hidden);
		if (carHold) return;
		updateFloatingButton();
		YoutubeWebView w = getWebView();
		if (w != null) w.updateTheatre();
	}

	public void loadUrl(String url) {
		FermataWebView v = getWebView();
		if (v != null) v.loadUrl(url);
	}

	@Override
	public void onPlayableChanged(MediaLib.PlayableItem oldItem, MediaLib.PlayableItem newItem) {
		if (isHidden()) return;

		if (YoutubeMediaEngine.isYoutubeItem(newItem)) {
			YoutubeWebView v = getWebView();
			MainActivityDelegate a = MainActivityDelegate.get(getContext());
			if (v == null) return;

			FermataChromeClient chrome = v.getWebChromeClient();
			if (chrome == null) return;

			if (v.getAddon().youtubePlayerControls() && !DEFAULT_URLS.contains(getUrl()) && !v.isMoreVideos())
				chrome.enterFullScreen();
		} else if (YoutubeMediaEngine.isYoutubeItem(oldItem)) {
			FermataWebView v = getWebView();
			if (v == null) return;
			FermataChromeClient chrome = v.getWebChromeClient();
			if (chrome != null) chrome.exitFullScreen();
		}
	}

	@Override
	public boolean onBackPressed() {
		YoutubeWebView v = getWebView();
		return ((v != null) && v.onBack()) || super.onBackPressed();
	}

	@Override
	public ToolBarView.Mediator getToolBarMediator() {
		return ToolBarView.Mediator.Invisible.instance;
	}

	@Override
	public boolean canScrollUp() {
		FermataWebView v = getWebView();
		if (v == null) return false;
		FermataChromeClient chrome = v.getWebChromeClient();
		if (((YoutubeWebView) v).isMoreVideos()) return true;
		return (chrome != null) && (((YoutubeWebView) v).isVideoShown() || (v.getScrollY() > 0));
	}

	@Override
	public boolean isRootPage() {
		YoutubeWebView v = getWebView();
		return (v == null) || (!v.isVideoShown() && !v.canGoBack());
	}

	@Nullable
	protected WebBrowserAddon getAddon() {
		return AddonManager.get().getAddon(YoutubeAddon.class);
	}

	@Nullable
	protected YoutubeWebView getWebView() {
		View v = getView();
		return (v != null) ? v.findViewById(R.id.ytWebView) : null;
	}

	protected boolean isDesktopVersionSupported() {
		return false;
	}

	@Override
	protected String getSearchUrl() {
		return "https://www.youtube.com/results?search_query=";
	}
}
