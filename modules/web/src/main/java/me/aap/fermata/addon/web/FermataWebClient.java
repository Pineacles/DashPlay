package me.aap.fermata.addon.web;

import static me.aap.utils.ui.activity.ActivityListener.FRAGMENT_CONTENT_CHANGED;

import android.graphics.Bitmap;
import android.net.Uri;
import android.os.SystemClock;
import android.view.View;
import android.view.ViewParent;
import android.webkit.RenderProcessGoneDetail;
import android.webkit.WebResourceRequest;
import android.webkit.WebView;

import androidx.annotation.NonNull;
import androidx.fragment.app.Fragment;
import androidx.fragment.app.FragmentManager;
import androidx.webkit.WebResourceErrorCompat;
import androidx.webkit.WebViewClientCompat;
import androidx.webkit.WebViewFeature;

import java.util.ArrayList;

import me.aap.fermata.BuildConfig;
import me.aap.fermata.addon.web.yt.YoutubeFragment;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.utils.async.Completed;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.async.Promise;
import me.aap.utils.function.BooleanConsumer;
import me.aap.utils.log.Log;

/**
 * @author Andrey Pavlenko
 */
public class FermataWebClient extends WebViewClientCompat {
	private static final long LOOP_MS = 10_000;
	private static final long WINDOW_MS = 60_000;
	private static final int MAX_CRASHES = 3;
	private static final ArrayList<Long> crashes = new ArrayList<>();
	BooleanConsumer loading;

	@Override
	public void onPageStarted(WebView view, String url, Bitmap favicon) {
		if (loading != null) {
			loading.accept(true);
		} else {
			MainActivityDelegate.getActivityDelegate(view.getContext())
					.onSuccess(a -> a.setContentLoading(new Promise<>()));
		}
		super.onPageStarted(view, url, favicon);
	}

	@Override
	public void onPageFinished(WebView view, String url) {
		FermataWebView v = (FermataWebView) view;
		FutureSupplier<MainActivityDelegate> f =
				MainActivityDelegate.getActivityDelegate(v.getContext());
		f.onSuccess(a -> a.setContentLoading(Completed.completedVoid()));

		if (loading != null) {
			loading.accept(false);
			loading = null;
		}

		super.onPageFinished(view, url);
		((FermataWebView) view).hideKeyboard();
		v.pageLoaded(url);
		f.onSuccess(a -> a.fireBroadcastEvent(FRAGMENT_CONTENT_CHANGED));
	}

	@Override
	public void doUpdateVisitedHistory(WebView view, String url, boolean isReload) {
		super.doUpdateVisitedHistory(view, url, isReload);
		((FermataWebView) view).urlChanged(url);
	}

	@Override
	public boolean shouldOverrideUrlLoading(@NonNull WebView view,
																					@NonNull WebResourceRequest request) {
		if (isYoutubeUri(request.getUrl())) {
			try {
				MainActivityDelegate a =
						MainActivityDelegate.getActivityDelegate(view.getContext()).peek();
				if (a == null) return false;
				if (!(a.showFragment(me.aap.fermata.R.id.youtube_fragment) instanceof YoutubeFragment f))
					return false;
				f.loadUrl(request.getUrl().toString());
				return true;
			} catch (IllegalArgumentException ex) {
				Log.d(ex);
			}
		}

		return BuildConfig.YT_ONLY && !isAccountUri(request.getUrl());
	}

	public static boolean isAccountUri(Uri uri) {
		String host = uri.getHost();
		String scheme = uri.getScheme();
		if ("about".equals(scheme)) return true;
		if ((host == null) || !"https".equals(scheme)) return false;
		return host.equals("accounts.google.com") || host.equals("myaccount.google.com") ||
				host.equals("consent.google.com") || host.equals("gds.google.com") ||
				host.equals("accounts.youtube.com");
	}

	public static boolean isYoutubeUri(Uri uri) {
		String host = uri.getHost();
		return ((host != null) && (((host.equals("youtube.com") || host.endsWith(".youtube.com")) && !host.endsWith("tv.youtube.com")) ||
				host.equals("youtu.be")));
	}

	@Override
	public void onReceivedError(@NonNull WebView view, @NonNull WebResourceRequest request,
															@NonNull WebResourceErrorCompat error) {
		String desc = WebViewFeature.isFeatureSupported(WebViewFeature.WEB_RESOURCE_ERROR_GET_DESCRIPTION) ?
				String.valueOf(error.getDescription()) : "";
		String host = (request.getUrl() != null) ? request.getUrl().getHost() : null;
		if (request.isForMainFrame()) Log.e("Web error received: ", desc, ", mainFrame=true, host=", host);
		else Log.d("Web error received: ", desc, ", mainFrame=false, host=", host);

		super.onReceivedError(view, request, error);
	}

	protected String getStartUrl() {
		return "https://accounts.google.com";
	}

	@Override
	public boolean onRenderProcessGone(@NonNull WebView view, @NonNull RenderProcessGoneDetail detail) {
		Log.e("WebView renderer " + (detail.didCrash() ? "crashed" : "was killed by the system") +
				", priority at exit: " + detail.rendererPriorityAtExit());
		if (!(view instanceof FermataWebView w) || (w.getParent() == null)) return true;

		long now = SystemClock.elapsedRealtime();
		boolean quick = !crashes.isEmpty() && (now - crashes.get(crashes.size() - 1) < LOOP_MS);
		crashes.removeIf(t -> now - t > WINDOW_MS);
		crashes.add(now);
		String url = w.getUrl();
		if (quick || (crashes.size() >= MAX_CRASHES) || (url == null)) url = getStartUrl();

		w.rendererGone();
		if ((quick || (crashes.size() >= MAX_CRASHES)) && (w instanceof me.aap.fermata.addon.web.yt.YoutubeWebView yw))
			yw.discardRecord();
		FermataChromeClient chrome = w.getWebChromeClient();

		if (chrome != null) {
			try {
				chrome.exitFullScreen();
			} catch (RuntimeException ex) {
				Log.e(ex, "Failed to leave the full screen");
			}
		}

		String u = url;
		MainActivityDelegate.getActivityDelegate(w.getContext())
				.onSuccess(a -> a.post(() -> recover(a, w, u)));
		return true;
	}

	private static void recover(MainActivityDelegate a, FermataWebView old, String url) {
		WebBrowserFragment f = null;
		FragmentManager fm = a.getSupportFragmentManager();

		for (Fragment c : fm.getFragments()) {
			View root = c.getView();
			if ((c instanceof WebBrowserFragment wf) && (root != null) && isDescendant(old, root)) {
				f = wf;
				break;
			}
		}

		if (f != null) {
			try {
				// Detach and attach in one transaction would not recreate the view
				fm.beginTransaction().detach(f).commitNowAllowingStateLoss();
				fm.beginTransaction().attach(f).commitNowAllowingStateLoss();
			} catch (IllegalStateException ex) {
				Log.e(ex, "Failed to recreate the web fragment");
				f = null;
			}
		}

		old.discard();
		if ((f != null) && !((f instanceof me.aap.fermata.addon.web.yt.YoutubeFragment yf) && yf.isRestoringRecord()))
			f.loadUrl(url);
	}

	private static boolean isDescendant(View v, View root) {
		for (ViewParent p = v.getParent(); p != null; p = p.getParent()) {
			if (p == root) return true;
		}
		return false;
	}
}
