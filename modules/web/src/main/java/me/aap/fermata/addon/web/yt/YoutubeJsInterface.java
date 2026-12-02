package me.aap.fermata.addon.web.yt;

import static me.aap.fermata.addon.web.FermataWebClient.isYoutubeUri;

import android.net.Uri;

import me.aap.fermata.addon.web.FermataJsInterface;
import me.aap.fermata.addon.web.FermataWebView;
import me.aap.utils.async.Completable;
import me.aap.utils.async.Promise;
import me.aap.utils.log.Log;

/**
 * @author Andrey Pavlenko
 */
public class YoutubeJsInterface extends FermataJsInterface {
	public static final int JS_VIDEO_FOUND = JS_LAST + 1;
	public static final int JS_VIDEO_PLAYING = JS_LAST + 2;
	public static final int JS_VIDEO_PAUSED = JS_LAST + 3;
	public static final int JS_VIDEO_ENDED = JS_LAST + 4;
	public static final int JS_VIDEO_QUALITIES = JS_LAST + 5;
	public static final int JS_FULL_SCREEN = JS_LAST + 6;
	public static final int JS_CAPTIONS = JS_LAST + 7;
	public static final int JS_VIDEO_TICK = JS_LAST + 8;
	public static final int JS_THEATRE_READY = JS_LAST + 10;
	public static final int JS_VOICE = JS_LAST + 9;
	public static final int JS_THEATRE_FAIL = JS_LAST + 11;
	public static final int JS_THEATRE_PASS = JS_LAST + 12;
	public static final int JS_MINI_TAP = JS_LAST + 13;
	public static final int JS_PAGE_LOG = JS_LAST + 14;
	public static final int JS_THEATRE_BUSY = JS_LAST + 15;
	private final YoutubeMediaEngine engine;
	private Promise<String> result;
	private Promise<String> captionsResult;

	public YoutubeJsInterface(FermataWebView webView, YoutubeMediaEngine engine) {
		super(webView);
		this.engine = engine;
	}

	void pageRemoved() {
		engine.pageRemoved();
	}

	Promise<String> getResultPromise() {
		if (result != null) result.cancel();
		return result = new Promise<>();
	}

	boolean hasCaptionsRequest() {
		return (captionsResult != null) && !captionsResult.isDone();
	}

	Promise<String> getCaptionsResultPromise() {
		if ((captionsResult != null) && !captionsResult.isDone()) return captionsResult;
		return captionsResult = new Promise<>();
	}

	protected void handleEvent(int event, String data) {
		// Events of any other page are not ours
		String url = getWebView().getUrl();
		if ((url == null) || !isYoutubeUri(Uri.parse(url))) {
			Log.w("Ignoring event ", event, " from a non-YouTube page");
			return;
		}

		switch (event) {
			case JS_VIDEO_FOUND:
				Log.d("Video found");
				break;
			case JS_VIDEO_PLAYING:
				Log.d("Video playing");
				engine.playing(data);
				break;
			case JS_VIDEO_PAUSED:
				Log.d("Video paused");
				engine.paused();
				((YoutubeWebView) getWebView()).recordNow(false);
				break;
			case JS_VIDEO_ENDED:
				Log.d("Video ended");
				engine.ended();
				((YoutubeWebView) getWebView()).videoEnded();
				break;
			case JS_VIDEO_QUALITIES:
				Log.d("Video qualities: ", data);
				setResult(data);
				break;
			case JS_CAPTIONS:
				Log.d("Captions: ", data);
				setCaptionsResult(data);
				break;
			case JS_FULL_SCREEN:
				((YoutubeWebView) getWebView()).videoFullScreen = "VIDEO".equals(data);
				break;
			case JS_VOICE:
				((YoutubeWebView) getWebView()).startVoice();
				break;
			case JS_VIDEO_TICK:
				((YoutubeWebView) getWebView()).recordTick(data);
				engine.positionChanged(data);
				break;
			case JS_THEATRE_FAIL:
				((YoutubeWebView) getWebView()).theatreFailed();
				break;
			case JS_THEATRE_PASS:
				((YoutubeWebView) getWebView()).theatrePass("1".equals(data));
				break;
			case JS_PAGE_LOG:
				if (data != null) Log.i("Page: ", data.substring(0, Math.min(400, data.length())).replaceAll("\\p{Cntrl}", " "));
				break;
			case JS_THEATRE_BUSY:
				((YoutubeWebView) getWebView()).theatreBusy("1".equals(data));
				break;
			case JS_MINI_TAP:
				((YoutubeWebView) getWebView()).leaveMoreVideos();
				break;
			case JS_THEATRE_READY:
				((YoutubeWebView) getWebView()).theatreReady();
				break;
			default:
				super.handleEvent(event, data);
		}
	}

	private void setResult(String data) {
		Completable<String> r = result;
		result = null;
		if (r != null) r.complete(data);
		else Log.e("Unknown result recipient: ", data);
	}

	private void setCaptionsResult(String data) {
		Completable<String> r = captionsResult;
		captionsResult = null;
		if (r != null) r.complete(data);
		else Log.d("Unknown captions result recipient: ", data);
	}
}
