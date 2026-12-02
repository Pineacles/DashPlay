package me.aap.fermata.addon.web.yt;

import static me.aap.fermata.addon.web.FermataWebClient.isYoutubeUri;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_ERR;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_EVENT;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_FULL_SCREEN;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_MINI_TAP;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_PAGE_LOG;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_THEATRE_BUSY;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_THEATRE_FAIL;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_THEATRE_PASS;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_THEATRE_READY;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_VIDEO_TICK;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_VIDEO_ENDED;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_VIDEO_FOUND;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_VIDEO_PAUSED;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_VIDEO_PLAYING;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_CAPTIONS;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_VIDEO_QUALITIES;
import static me.aap.fermata.addon.web.yt.YoutubeJsInterface.JS_VOICE;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.Uri;
import android.os.Build;
import android.os.SystemClock;
import android.support.v4.media.session.PlaybackStateCompat;
import android.util.AttributeSet;
import android.view.MotionEvent;
import android.view.View;
import android.webkit.CookieManager;
import android.webkit.WebBackForwardList;
import android.webkit.WebHistoryItem;

import androidx.annotation.NonNull;
import androidx.annotation.Nullable;

import org.json.JSONException;
import org.json.JSONTokener;

import java.util.List;

import me.aap.fermata.BuildConfig;
import me.aap.fermata.addon.web.R;
import me.aap.fermata.addon.web.FermataChromeClient;
import me.aap.fermata.addon.web.FermataJsInterface;
import me.aap.fermata.addon.web.FermataWebClient;
import me.aap.fermata.addon.web.FermataWebView;
import me.aap.fermata.addon.web.WebBrowserAddon;
import me.aap.fermata.media.service.MediaSessionCallback;
import me.aap.fermata.ui.activity.MainActivityDelegate;
import me.aap.utils.async.FutureSupplier;
import me.aap.utils.async.Promise;
import me.aap.utils.log.Log;
import me.aap.fermata.util.CrashLog;
import me.aap.utils.pref.PreferenceStore;
import me.aap.utils.pref.PreferenceStore.Pref;
import me.aap.utils.function.Supplier;

/**
 * @author Andrey Pavlenko
 */
public class YoutubeWebView extends FermataWebView {
	private static final String[] RELATED_HIDDEN = {
			"ytm-slim-video-metadata-section-renderer",
			"ytm-slim-owner-renderer",
			"ytm-slim-video-action-bar-renderer",
			"ytm-video-description-header-renderer",
			"ytm-structured-description-content-renderer",
			"ytm-merch-shelf-renderer",
			"ytm-header",
			"ytm-mobile-topbar-renderer"
	};
	private static final String RELATED_CLASS = "fermata-related";
	private static final String THEATRE_CLASS = "fermata-theatre";
	private static final String THEATRE_CSS = "html:has(:fullscreen){zoom:1!important}" +
			"html.fermata-theatre{zoom:1!important;background:#000!important}" +
			"html.fermata-theatre,html.fermata-theatre body{overflow:hidden!important;overscroll-behavior:none!important}" +
			"html.fermata-theatre:not(:has(.fermata-player)) body{visibility:hidden!important}" +
			// Captions, dialogs, skip ad and unmute stay usable
			"html.fermata-theatre .fermata-keep>:not(.fermata-keep):not([class*=caption]):not(ytm-popup-container):not(yt-confirm-dialog-renderer):not([role=dialog]):not([role=alertdialog]):not(ytm-bottom-sheet-renderer):not(tp-yt-paper-dialog):not(ytm-consent-bump-v2-renderer):not([class*=skip]):not([class*=unmute]):not(.fermata-av){display:none!important}" +
			"html.fermata-theatre ytm-popup-container,html.fermata-theatre [role=dialog]," +
			"html.fermata-theatre [role=alertdialog]{z-index:2147483647!important}" +
			"html.fermata-theatre .fermata-keep:not(video){transform:none!important;filter:none!important;" +
			"contain:none!important;perspective:none!important;clip-path:none!important}" +
			"html.fermata-theatre .fermata-player{position:fixed!important;top:0!important;left:0!important;" +
			"right:0!important;bottom:0!important;width:100vw!important;height:100vh!important;" +
			"max-width:none!important;max-height:none!important;margin:0!important;padding:0!important;" +
			"z-index:2147483000!important;background:#000!important}" +
			"html.fermata-theatre .fermata-player .fermata-keep:not(video){width:100%!important;" +
			"height:100%!important;max-width:none!important;max-height:none!important}" +
			"html.fermata-theatre .fermata-player video{position:absolute!important;top:0!important;" +
			"left:0!important;width:100%!important;height:100%!important;max-width:none!important;" +
			"max-height:none!important;margin:0!important;transform:none!important}" +
			// YouTube keeps the player's place with div.player-placeholder
			"html." + RELATED_CLASS + " ytm-watch .player-placeholder{display:none!important}" +
			"html." + RELATED_CLASS + " ytm-watch{padding-bottom:calc(34vw * 9 / 16 / var(--fermata-zoom,1.15) + 24px)!important}" +
			"html." + RELATED_CLASS + " ytm-watch{margin-right:0!important}" +
			"html." + RELATED_CLASS + " .related-items-container{position:static!important;top:auto!important;" +
			"left:auto!important;right:auto!important;bottom:auto!important;width:auto!important;height:auto!important;" +
			"max-height:none!important;overflow:visible!important}" +
			"html." + RELATED_CLASS + " .related-items-container>*{width:auto!important;max-width:none!important}" +
			"html." + RELATED_CLASS + " .related-items-container lazy-list{display:grid!important;" +
			"grid-template-columns:repeat(var(--fermata-cols,3),minmax(0,1fr))!important;gap:0 12px!important}" +
			"html." + RELATED_CLASS + " .related-items-container lazy-list>*{width:auto!important;min-width:0!important;" +
			"max-width:none!important;box-sizing:border-box}" +
			"html." + RELATED_CLASS + " .related-items-container lazy-list>:not(ytm-video-with-context-renderer){grid-column:1/-1}" +
			"html." + RELATED_CLASS + " .related-items-container ytm-media-item{display:flex!important;" +
			"flex-direction:column!important;align-items:stretch!important;height:auto!important}" +
			"html." + RELATED_CLASS + " .related-items-container ytm-media-item .media-item-thumbnail-container," +
			"html." + RELATED_CLASS + " .related-items-container ytm-media-item .media-item-details{width:100%!important;" +
			"max-width:none!important}" +
			"html." + RELATED_CLASS + " .related-items-container ytm-media-item .media-channel{display:none!important}" +
			// The sticky chips would float over the list
			"html." + RELATED_CLASS + " ytm-related-chip-cloud-renderer{position:static!important;top:auto!important;" +
			"left:auto!important;right:auto!important;height:auto!important;opacity:1!important;" +
			"pointer-events:auto!important;transform:none!important;transition:none!important;display:block!important;" +
			"z-index:auto!important}" +
			"html." + RELATED_CLASS + " .related-chips-slot-wrapper{transform:none!important;transition:none!important}" +
			"html." + RELATED_CLASS + " ytm-single-column-watch-next-results-renderer>ytm-playlist," +
			"html." + RELATED_CLASS + " ytm-playlist-panel-entry-point," +
			"html." + RELATED_CLASS + " .playlist-entrypoint-background-protection{display:none!important}" +
			"html." + RELATED_CLASS + " ytm-engagement-panel{position:fixed!important;top:0!important;left:0!important;" +
			"right:0!important;bottom:0!important;width:auto!important;height:auto!important;max-height:none!important;" +
			"z-index:2147482000!important;overflow-y:auto!important;overscroll-behavior-y:contain!important}" +
			"html." + RELATED_CLASS + ",html." + RELATED_CLASS + " body{overscroll-behavior-y:none!important}" +
			"html." + RELATED_CLASS + " .fermata-mini-pin{position:fixed!important;top:auto!important;left:auto!important;" +
			"right:12px!important;bottom:12px!important;width:calc(34vw / var(--fermata-zoom,1.15))!important;" +
			"height:calc(34vw * 9 / 16 / var(--fermata-zoom,1.15))!important;min-width:0!important;" +
			"min-height:0!important;max-width:none!important;max-height:none!important;margin:0!important;" +
			"padding:0!important;transform:none!important;z-index:2147483000!important;background:#000!important;" +
			"overflow:hidden!important}" +
			"html." + RELATED_CLASS + " .fermata-keep:has(.fermata-mini-pin){transform:none!important;" +
			"filter:none!important;contain:none!important;perspective:none!important}" +
			"html." + RELATED_CLASS + " .fermata-mini-pin .fermata-keep:not(video){width:100%!important;" +
			"height:100%!important;min-height:0!important;max-width:none!important;max-height:none!important;" +
			"margin:0!important;padding:0!important;transform:none!important}" +
			"html." + RELATED_CLASS + " .fermata-mini-pin video{position:absolute!important;top:0!important;" +
			"left:0!important;width:100%!important;height:100%!important;max-width:none!important;" +
			"max-height:none!important;margin:0!important;transform:none!important}";
	private static final String THEATRE_JS = """
			if (!window.__fermataMark) {
			  var UI = '%3$s';
			  var since = 0, failed = false, passing = false, lastHref = '', changed = true, lastTime = -1;
			  function shown(e) {
			    var r = e.getBoundingClientRect();
			    if (!(r.width > 0 && r.height > 0)) return false;
			    var cs = getComputedStyle(e);
			    return cs.visibility != 'hidden' && cs.opacity != '0';
			  }
			  function pickVideo() {
			    var list = [];
			    ['#movie_player video', 'ytm-player video', '#player-container-id video', 'video'].forEach(function(s) {
			      document.querySelectorAll(s).forEach(function(v) { if (list.indexOf(v) < 0) list.push(v); });
			    });
			    for (var i = 0; i < list.length; i++) {
			      if (!list[i].paused && !list[i].ended && list[i].currentTime > 0) return list[i];
			    }
			    for (var j = 0; j < list.length; j++) {
			      var r = list[j].getBoundingClientRect();
			      if (r.width > 0 && r.bottom > 0 && r.top < innerHeight) return list[j];
			    }
			    return list[0] || null;
			  }
			  var miniRect = null;
			  function motionOk() {
			    return !window.__fermataMoving && !(window.matchMedia && matchMedia('(prefers-reduced-motion: reduce)').matches);
			  }
			  function miniPin(h, p) {
			    var pin = document.querySelector('.fermata-mini-pin');
			    if (pin && pin.contains(p)) return;
			    if (pin) {
			      if (pin.getAnimations) pin.getAnimations().forEach(function(a) { a.cancel(); });
			      pin.classList.remove('fermata-mini-pin');
			    }
			    var r = p.getBoundingClientRect();
			    if (!(r.width > 0 && r.height > 0)) return;
			    pin = p;
			    for (var e = p.parentElement; e && (e !== document.body) && (e !== h); e = e.parentElement) {
			      var q = e.getBoundingClientRect();
			      if ((q.height > r.height + 2) || (q.width > r.width + 2)) break;
			      pin = e;
			    }
			    pin.classList.add('fermata-mini-pin');
			    var f = pin.getBoundingClientRect();
			    miniRect = (f.width > 0) ? {l: f.left, t: f.top, w: f.width, h: f.height} : null;
			    if (motionOk() && miniRect && pin.animate) {
			      pin.animate([{transformOrigin: '100%% 100%%', translate: (innerWidth - f.right) + 'px ' + (innerHeight - f.bottom) + 'px',
			        scale: (innerWidth / f.width) + ' ' + (innerHeight / f.height)},
			        {transformOrigin: '100%% 100%%', translate: '0px 0px', scale: '1 1'}],
			        {duration: 350, easing: 'cubic-bezier(0.05, 0.7, 0.1, 1)'});
			    }
			    changed = true;
			    if (pin.__fermataTap) return;
			    pin.__fermataTap = true;
			    pin.addEventListener('click', function(ev) {
			      if (!h.classList.contains('%7$s') || !ev.currentTarget.classList.contains('fermata-mini-pin')) return;
			      ev.preventDefault();
			      ev.stopPropagation();
			      %1$s(%6$d, null);
			    }, true);
			  }
			  var pull = null;
			  function panelOpen() {
			    var all = document.querySelectorAll('ytm-engagement-panel');
			    for (var i = 0; i < all.length; i++) {
			      var r = all[i].getBoundingClientRect();
			      if ((r.height > 0) && (getComputedStyle(all[i]).visibility !== 'hidden')) return all[i];
			    }
			    return null;
			  }
			  function scroller(t, top) {
			    for (var e = t; e && (e !== top); e = e.parentElement) {
			      if ((e.nodeType === 1) && (e.scrollHeight > e.clientHeight) &&
			          /(auto|scroll)/.test(getComputedStyle(e).overflowY)) return e;
			    }
			    return top;
			  }
			  document.addEventListener('touchstart', function(e) {
			    pull = null;
			    if (!document.documentElement.classList.contains('%7$s') || (e.touches.length !== 1)) return;
			    var t = e.target;
			    if (t && t.closest && t.closest('.fermata-mini-pin, ytm-popup-container, [role=dialog], ytm-bottom-sheet-renderer')) return;
			    var p = panelOpen();
			    if (p && !p.contains(t)) p = null;
			    if (p ? (scroller(t, p).scrollTop > 0) : ((window.scrollY || document.documentElement.scrollTop) > 0)) return;
			    pull = {x: e.touches[0].clientX, y: e.touches[0].clientY, p: p};
			  }, {capture: true, passive: true});
			  document.addEventListener('touchcancel', function() { pull = null; }, {capture: true, passive: true});
			  document.addEventListener('touchend', function(e) {
			    var p = pull;
			    pull = null;
			    if (!p || !e.changedTouches.length) return;
			    var dy = e.changedTouches[0].clientY - p.y, dx = Math.abs(e.changedTouches[0].clientX - p.x);
			    if ((dy < 70) || (dy < 2 * dx)) return;
			    if (p.p) {
			      var b = p.p.querySelector('.icon-close button, .close-button button');
			      if (b) b.click();
			      return;
			    }
			    %1$s(%6$d, null);
			  }, {capture: true, passive: true});
			  // A/V offset: > 0 delays the picture on a canvas, < 0 the audio
			  var av = {v: null, n: 0, c: null, cv: null, q: [], raf: 0, rv: 0, probe: null, pq: null, gl: null, glFailed: false,
			      T: 0, last: 0, cand: 0, seen: 0};
			  function avClock(now) {
			    var d = now - av.last;
			    if (av.last && (d > 3) && (d < 40)) {
			      if (av.T && (Math.abs(d - av.T) < av.T * 0.15)) { av.T += (d - av.T) * 0.05; av.seen = 0; }
			      else if (!av.seen || (Math.abs(d - av.cand) >= av.cand * 0.15)) { av.cand = d; av.seen = 1; }
			      else if (++av.seen >= (av.T ? 8 : 3)) { av.T = av.cand; av.seen = 0; }
			    }
			    av.last = now;
			  }
			  // Half a frame off the grid: multiples of the interval would judder
			  function avDue(now) {
			    return av.T ? now - (Math.ceil(av.n / av.T - 0.1) - 0.5) * av.T : now - av.n;
			  }
			  function avFlush() {
			    av.q.forEach(function(f) { f.b.close(); });
			    av.q = [];
			    if (av.gl) av.gl.flush();
			  }
			  function avStop() {
			    if (av.raf) cancelAnimationFrame(av.raf);
			    av.raf = 0;
			    av.last = 0;
			    if (av.ro) av.ro.disconnect();
			    av.ro = null;
			    if (av.wr) window.removeEventListener('resize', av.wr);
			    av.wr = null;
			    if (av.on && av.cv) av.on.forEach(function(x) { av.cv.removeEventListener(x[0], x[1]); });
			    av.on = null;
			    avFlush();
			    if (av.gl) av.gl.stop();
			    av.gl = null;
			    if (av.c) av.c.remove();
			    av.c = null;
			    if (av.cv) {
			      if (av.rv && av.cv.cancelVideoFrameCallback) av.cv.cancelVideoFrameCallback(av.rv);
			      av.cv.style.removeProperty('opacity');
			    }
			    av.cv = null;
			    av.rv = 0;
			  }
			  // GPU path: a ring of textures, one per decoded frame
			  var GL_VS = 'attribute vec2 p;uniform float f;varying vec2 t;void main(){t=vec2((p.x+1.0)*0.5,' +
			      'f>0.5?(1.0-p.y)*0.5:(p.y+1.0)*0.5);gl_Position=vec4(p,0.0,1.0);}';
			  var GL_FS = 'precision mediump float;varying vec2 t;uniform sampler2D s;void main(){gl_FragColor=texture2D(s,t);}';
			  var GL_RING_MAX = 64;
			  function avGl(v, c, onShown, onLost) {
			    var o = {alpha: false, antialias: false, depth: false, stencil: false, premultipliedAlpha: false,
			        preserveDrawingBuffer: false, powerPreference: 'low-power'};
			    var gl = null, kind = 'webgl2';
			    try {
			      gl = c.getContext('webgl2', o);
			      if (!gl) { kind = 'webgl'; gl = c.getContext('webgl', o); }
			    } catch (e) { gl = null; }
			    if (!gl) return null;
			    function shader(type, src) {
			      var s = gl.createShader(type);
			      gl.shaderSource(s, src);
			      gl.compileShader(s);
			      return gl.getShaderParameter(s, gl.COMPILE_STATUS) ? s : null;
			    }
			    var vs = shader(gl.VERTEX_SHADER, GL_VS), fs = shader(gl.FRAGMENT_SHADER, GL_FS);
			    if (!vs || !fs) return null;
			    var pr = gl.createProgram();
			    gl.attachShader(pr, vs);
			    gl.attachShader(pr, fs);
			    gl.linkProgram(pr);
			    if (!gl.getProgramParameter(pr, gl.LINK_STATUS)) return null;
			    gl.useProgram(pr);
			    var buf = gl.createBuffer();
			    gl.bindBuffer(gl.ARRAY_BUFFER, buf);
			    gl.bufferData(gl.ARRAY_BUFFER, new Float32Array([-1, -1, 1, -1, -1, 1, 1, 1]), gl.STATIC_DRAW);
			    var loc = gl.getAttribLocation(pr, 'p');
			    gl.enableVertexAttribArray(loc);
			    gl.vertexAttribPointer(loc, 2, gl.FLOAT, false, 0, 0);
			    gl.uniform1i(gl.getUniformLocation(pr, 's'), 0);
			    gl.activeTexture(gl.TEXTURE0);
			    var uf = gl.getUniformLocation(pr, 'f');
			    function tex() {
			      var t = gl.createTexture();
			      gl.bindTexture(gl.TEXTURE_2D, t);
			      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
			      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
			      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.LINEAR);
			      gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.LINEAR);
			      return t;
			    }
			    var stage = tex(), fb = gl.createFramebuffer();
			    var ring = [], times = new Float64Array(GL_RING_MAX);
			    var head = 0, count = 0, size = 4, w = 0, h = 0, lastT = -1, fps = 0, lastGrab = 0, dead = false;
			    var seed = [];
			    function lost(e) {
			      if (e) e.preventDefault();
			      if (dead) return;
			      dead = true;
			      onLost();
			    }
			    c.addEventListener('webglcontextlost', lost);
			    function want() {
			      var f = Math.max(fps || 30, (av.n >= 300) ? 60 : 0);
			      return Math.min(GL_RING_MAX, Math.ceil(av.n * f / 1000) + 2);
			    }
			    function setSize(s) {
			      var oldest = (head - count + size) %% size, keep = Math.min(count, s), nr = [], tt = times.slice(0), j, k;
			      for (j = count - keep; j < count; j++) {
			        k = (oldest + j) %% size;
			        nr.push(ring[k]);
			        times[nr.length - 1] = tt[k];
			      }
			      for (k = 0; k < ring.length; k++) {
			        if (ring[k] && (nr.indexOf(ring[k]) < 0)) {
			          if (nr.length < s) nr.push(ring[k]);
			          else gl.deleteTexture(ring[k]);
			        }
			      }
			      ring = nr;
			      size = s;
			      count = keep;
			      head = keep %% s;
			    }
			    function resize(nw, nh) {
			      w = nw;
			      h = nh;
			      for (var i = 0; i < ring.length; i++) if (ring[i]) gl.deleteTexture(ring[i]);
			      ring = [];
			      head = 0;
			      count = 0;
			      lastT = -1;
			    }
			    function capture(t) {
			      if (dead || !w || !h || (v.readyState < 2)) return -1;
			      var i = head;
			      if (!ring[i]) {
			        ring[i] = tex();
			        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, w, h, 0, gl.RGBA, gl.UNSIGNED_BYTE, null);
			      }
			      try {
			        gl.bindTexture(gl.TEXTURE_2D, stage);
			        gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, v);
			      } catch (e) {
			        lost(null);
			        return -1;
			      }
			      gl.bindFramebuffer(gl.FRAMEBUFFER, fb);
			      gl.framebufferTexture2D(gl.FRAMEBUFFER, gl.COLOR_ATTACHMENT0, gl.TEXTURE_2D, ring[i], 0);
			      gl.viewport(0, 0, w, h);
			      gl.uniform1f(uf, 1);
			      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
			      gl.bindFramebuffer(gl.FRAMEBUFFER, null);
			      times[i] = t;
			      head = (i + 1) %% size;
			      if (count < size) count++;
			      return i;
			    }
			    function show(i) {
			      gl.viewport(0, 0, w, h);
			      gl.bindTexture(gl.TEXTURE_2D, ring[i]);
			      gl.uniform1f(uf, 0);
			      gl.drawArrays(gl.TRIANGLE_STRIP, 0, 4);
			      lastT = times[i];
			      onShown();
			    }
			    return {
			      kind: kind,
			      queue: function() { return count + '/' + size; },
			      resize: resize,
			      now: function() {
			        var i = capture(performance.now());
			        if (i >= 0) show(i);
			      },
			      grab: function(now, meta) {
			        var t = (meta && meta.expectedDisplayTime) || now;
			        if (lastGrab && (t > lastGrab) && (t - lastGrab < 200)) {
			          var r = 1000 / (t - lastGrab);
			          if (seed.length < 5) {
			            seed.push(r);
			            if (seed.length === 5) fps = seed.slice().sort(function(a, b) { return a - b; })[2];
			          } else {
			            fps = fps * 0.95 + r * 0.05;
			          }
			        }
			        lastGrab = t;
			        var s = want();
			        if ((s > size) || (s < size - 3)) setSize(s);
			        capture(t);
			      },
			      idle: function() { return dead || !count || (times[(head - 1 + size) %% size] === lastT); },
			      draw: function(now) {
			        if (dead || !count) return;
			        if (times[(head - 1 + size) %% size] === lastT) return;
			        var due = avDue(now), oldest = (head - count + size) %% size, pick = -1, j = 0;
			        for (; j < count; j++) {
			          var k = (oldest + j) %% size;
			          if (times[k] > due) break;
			          pick = k;
			        }
			        if (pick < 0) return;
			        count -= (j - 1);
			        if (times[pick] !== lastT) show(pick);
			      },
			      flush: function() { count = 0; lastT = -1; },
			      stop: function() {
			        dead = true;
			        c.removeEventListener('webglcontextlost', lost);
			        for (var i = 0; i < ring.length; i++) if (ring[i]) gl.deleteTexture(ring[i]);
			        ring.length = 0;
			        gl.deleteTexture(stage);
			        gl.deleteFramebuffer(fb);
			        gl.deleteBuffer(buf);
			        gl.deleteProgram(pr);
			        var x = gl.getExtension('WEBGL_lose_context');
			        if (x) x.loseContext();
			      }
			    };
			  }
			  function avCanvas(v, n) {
			    av.n = n;
			    if ((av.cv === v) && av.c && av.c.isConnected) return;
			    avStop();
			    if (!v.requestVideoFrameCallback) return;
			    var c = document.createElement('canvas');
			    c.className = 'fermata-av';
			    c.style.cssText = 'position:absolute;pointer-events:none;margin:0;padding:0;visibility:hidden';
			    v.insertAdjacentElement('afterend', c);
			    av.c = c;
			    av.cv = v;
			    var shown = false;
			    // Transparent, not display:none: the decoding must go on
			    function onShown() {
			      if (!shown) { shown = true; c.style.visibility = 'visible'; v.style.setProperty('opacity', '0', 'important'); }
			    }
			    var gl = av.glFailed ? null : avGl(v, c, onShown, function() {
			      console.warn('Fermata A/V: WebGL lost, 2D canvas');
			      av.glFailed = true;
			      if (av.c === c) { avStop(); avSync(av.v); }
			    });
			    if (!gl) {
			      // getContext('webgl') may have bound this canvas
			      var c2 = document.createElement('canvas');
			      c2.className = c.className;
			      c2.style.cssText = c.style.cssText;
			      c.replaceWith(c2);
			      c = c2;
			      av.c = c2;
			    }
			    if (!gl && !window.createImageBitmap) {
			      c.remove();
			      av.c = null;
			      av.cv = null;
			      return;
			    }
			    av.gl = gl;
			    var g = gl ? null : c.getContext('2d', {alpha: false});
			    function put(b) {
			      g.drawImage(b, 0, 0);
			      b.close();
			      onShown();
			    }
			    function now1() {
			      if (!c.width || !c.height) return;
			      if (gl) { gl.now(); return; }
			      var w = c.width, hh = c.height;
			      createImageBitmap(v, {resizeWidth: w, resizeHeight: hh, resizeQuality: 'low'}).then(function(b) {
			        if ((av.cv !== v) || (w !== c.width) || (hh !== c.height)) { b.close(); return; }
			        put(b);
			      }, function() {});
			    }
			    if (!v.__fermataAvSeek) {
			      v.__fermataAvSeek = true;
			      v.addEventListener('seeking', function() { if (av.cv === v) avFlush(); });
			    }
			    function kick() {
			      if ((av.cv === v) && !av.raf) av.raf = requestAnimationFrame(draw);
			    }
			    function relayout() {
			      if (av.cv !== v) return;
			      layout();
			      kick();
			    }
			    if (window.ResizeObserver) {
			      av.ro = new ResizeObserver(relayout);
			      av.ro.observe(v);
			    }
			    av.on = [['resize', relayout], ['play', kick], ['seeked', kick], ['loadeddata', relayout]];
			    av.on.forEach(function(x) { v.addEventListener(x[0], x[1]); });
			    window.addEventListener('resize', relayout);
			    av.wr = relayout;
			    function layout() {
			      c.style.left = v.offsetLeft + 'px';
			      c.style.top = v.offsetTop + 'px';
			      c.style.width = v.offsetWidth + 'px';
			      c.style.height = v.offsetHeight + 'px';
			      c.style.objectFit = v.style.objectFit || 'contain';
			      var vw = v.videoWidth, vh = v.videoHeight;
			      var z = (window.devicePixelRatio || 1) * (parseFloat(getComputedStyle(document.documentElement).zoom) || 1);
			      var s = (vw && vh) ? Math.min(1, Math.max(v.offsetWidth * z / vw, v.offsetHeight * z / vh)) : 0;
			      var w = Math.round(vw * s), hh = Math.round(vh * s);
			      if ((c.width !== w) || (c.height !== hh)) {
			        c.width = w;
			        c.height = hh;
			        avFlush();
			        if (gl) gl.resize(w, hh);
			        now1();
			      }
			    }
			    function grab(now, meta) {
			      if (av.cv !== v) return;
			      av.rv = v.requestVideoFrameCallback(grab);
			      if (gl) { gl.grab(now, meta); kick(); return; }
			      var w = c.width, hh = c.height;
			      if (!w || !hh) return;
			      var t = (meta && meta.expectedDisplayTime) || now;
			      createImageBitmap(v, {resizeWidth: w, resizeHeight: hh, resizeQuality: 'low'}).then(function(b) {
			        if ((av.cv !== v) || (b.width !== c.width) || (b.height !== c.height)) { b.close(); return; }
			        av.q.push({t: t, b: b});
			        kick();
			        var max = Math.ceil(av.n / 16) + 2;
			        while (av.q.length > max) av.q.shift().b.close();
			      }, function() {});
			    }
			    function draw(now) {
			      if (av.cv !== v) return;
			      if (!c.width) layout();
			      if (gl ? gl.idle() : (v.paused && !av.q.length)) {
			        av.raf = 0;
			        av.last = 0;
			        return;
			      }
			      avClock(now);
			      av.raf = requestAnimationFrame(draw);
			      if (gl) { gl.draw(now); return; }
			      var due = avDue(now), f = null;
			      while (av.q.length && (av.q[0].t <= due)) {
			        if (f) f.b.close();
			        f = av.q.shift();
			      }
			      if (f) put(f.b);
			    }
			    layout();
			    av.rv = v.requestVideoFrameCallback(grab);
			    av.raf = requestAnimationFrame(draw);
			  }
			  // One MediaElementSource per element; a cross-origin source would be muted
			  function avDelay(v, ms) {
			    var a = v.__fermataAv;
			    if (a) {
			      a.want = ms;
			      if (a.d) {
			        a.d.delayTime.value = ms / 1000;
			        var cx = window.__fermataAc;
			        if (!ms && cx && (cx.state !== 'running')) {
			          console.warn('Fermata A/V: routed audio with the context ' + cx.state + ', resuming');
			          cx.resume().catch(function() {});
			        }
			      }
			      return;
			    }
			    var C = window.AudioContext || window.webkitAudioContext;
			    if (!ms || !C || !/^blob:/.test(v.currentSrc || '')) return;
			    var ctx = window.__fermataAc || (window.__fermataAc = new C());
			    a = v.__fermataAv = {d: null, want: ms};
			    function route() {
			      if (a.d || !a.want || (ctx.state !== 'running')) return;
			      a.d = ctx.createDelay(1);
			      a.d.delayTime.value = a.want / 1000;
			      ctx.createMediaElementSource(v).connect(a.d);
			      a.d.connect(ctx.destination);
			    }
			    function resume() { ctx.resume().then(route, function() {}); }
			    v.addEventListener('play', resume);
			    if (!ctx.__fermataKeep) {
			      ctx.__fermataKeep = true;
			      ctx.addEventListener('statechange', function() {
			        if ((ctx.state !== 'running') && (ctx.state !== 'closed')) {
			          console.warn('Fermata A/V: audio context ' + ctx.state + ', resuming');
			          ctx.resume().catch(function(e) { console.warn('Fermata A/V: resume failed ' + e); });
			        }
			      });
			      document.addEventListener('visibilitychange', function() {
			        if (!document.hidden && (ctx.state !== 'running') && (ctx.state !== 'closed')) ctx.resume().catch(function() {});
			      });
			    }
			    resume();
			  }
			  function avProbe() {
			    if (av.probe || window.__fermataAc) return;
			    av.probe = {};
			    try {
			      var p = new (window.AudioContext || window.webkitAudioContext)();
			      av.probe = {o: p.outputLatency || 0, b: p.baseLatency || 0};
			      p.close();
			    } catch (e) {}
			  }
			  var meter = {gen: 0, v: null, rr: -1, vr: -1};
			  function meterSample(v) {
			    var gen = ++meter.gen, t0 = performance.now(), raf = 0, f0 = -1, t1 = 0;
			    meter.v = v;
			    meter.rr = -1;
			    meter.vr = -1;
			    function tick(now) {
			      if (gen !== meter.gen) return;
			      if (now - t0 >= 3000) { meter.rr = raf * 1000 / (now - t0); return; }
			      raf++;
			      requestAnimationFrame(tick);
			    }
			    function frame(now, m) {
			      if (gen !== meter.gen) return;
			      if (f0 < 0) { f0 = m.presentedFrames; t1 = now; }
			      else if (now - t1 >= 2500) { meter.vr = (m.presentedFrames - f0) * 1000 / (now - t1); return; }
			      v.requestVideoFrameCallback(frame);
			    }
			    requestAnimationFrame(tick);
			    if (v.requestVideoFrameCallback) v.requestVideoFrameCallback(frame);
			  }
			  function avSync(v) {
			    var n = window.__fermataAvMs | 0;
			    if (av.v && (av.v !== v)) { avStop(); avDelay(av.v, 0); }
			    if (v && (v !== av.v) && n) avProbe();
			    av.v = v;
			    if (!v) return;
			    if (n > 0) avCanvas(v, n);
			    else avStop();
			    avDelay(v, (n < 0) ? -n : 0);
			  }
			  window.__fermataAvSync = function() { if (av.v) avSync(av.v); };
			  window.__fermataAvStats = function() {
			    var v = av.v || pickVideo();
			    var a = v && v.__fermataAv;
			    var r = 'offset=' + (window.__fermataAvMs | 0) + 'ms, mode=' +
			        (av.c ? (av.gl ? 'canvas-' + av.gl.kind : 'canvas-2d') : (a && a.d) ? 'webaudio' : 'none') +
			        ', queue=' + (av.gl ? av.gl.queue() : av.q.length) + (av.c ? ', canvas=' + av.c.width + 'x' + av.c.height : '');
			    if (v && (meter.v === v)) {
			      r += ', displayFps=' + ((meter.rr >= 0) ? Math.round(meter.rr) : '?') +
			          ', videoFps=' + ((meter.vr >= 0) ? Math.round(meter.vr) : '?');
			    }
			    if (v && !v.paused) meterSample(v);
			    if (v) r += ', video=' + v.videoWidth + 'x' + v.videoHeight;
			    var ac = window.__fermataAc;
			    var l = ac ? {o: ac.outputLatency, b: ac.baseLatency} : av.probe;
			    if (l) r += ', outputLatency=' + Math.round((l.o || 0) * 1000) + 'ms, baseLatency=' + Math.round((l.b || 0) * 1000) + 'ms';
			    if (ac) r += ', ctx=' + ac.state + ', webAudioLatency=' + Math.round(((ac.outputLatency || 0) + (ac.baseLatency || 0)) * 1000) + 'ms';
			    if (v && v.getVideoPlaybackQuality) {
			      var q = v.getVideoPlaybackQuality(), p = av.pq;
			      if (!p || (p.v !== v) || (q.totalVideoFrames < p.t) || (q.droppedVideoFrames < p.d)) {
			        p = (q.droppedVideoFrames <= q.totalVideoFrames) ? {d: 0, t: 0} : {d: q.droppedVideoFrames, t: q.totalVideoFrames};
			      }
			      r += ', dropped=' + (q.droppedVideoFrames - p.d) + '/' + (q.totalVideoFrames - p.t);
			      av.pq = {v: v, d: q.droppedVideoFrames, t: q.totalVideoFrames};
			    }
			    if (v) r += ', ' + vstate(v);
			    return r;
			  };
			  function plog(s) { try { %1$s(%8$d, s); } catch (e) {} }
			  function player() { return document.querySelector('#movie_player') || document.querySelector('.html5-video-player'); }
			  function pstate() {
			    try { var p = player(); return (p && p.getPlayerState) ? p.getPlayerState() : null; } catch (e) { return null; }
			  }
			  var codecs = '?';
			  function noteCodec(proto, fn) {
			    var f = proto && proto[fn];
			    if (!f) return;
			    proto[fn] = function(type) {
			      try {
			        if (String(type).indexOf('video/') === 0) codecs = String(type).replace(/[^a-zA-Z0-9.=;, /-]/g, '').slice(0, 60);
			      } catch (e) {}
			      return f.apply(this, arguments);
			    };
			  }
			  noteCodec(window.MediaSource && MediaSource.prototype, 'addSourceBuffer');
			  noteCodec(window.SourceBuffer && SourceBuffer.prototype, 'changeType');
			  function vstate(v) {
			    var ahead = 0, b = v.buffered, t = v.currentTime, n = navigator.connection || {};
			    for (var i = 0; i < b.length; i++) if ((b.start(i) <= t + 0.1) && (b.end(i) > t)) ahead = b.end(i) - t;
			    return 'ahead=' + ahead.toFixed(1) + 's, ready=' + v.readyState + ', net=' + v.networkState +
			        ', player=' + pstate() + ', online=' + (navigator.onLine ? 1 : 0) + ', downlink=' + (n.downlink || '?') +
			        ', type=' + (n.effectiveType || '?') + ', codec=' + codecs;
			  }
			  function frames(v) {
			    var q = v.getVideoPlaybackQuality ? v.getVideoPlaybackQuality() : null;
			    return q ? (', decoded=' + q.totalVideoFrames + ', dropped=' + q.droppedVideoFrames) : '';
			  }
			  function feed(v) { return v.muted && !/^\\/(watch|shorts|live|embed)/.test(location.pathname); }
			  var touchAt = 0, hiddenAt = 0, paused = null, busyOn = false;
			  function ago(t) { return t ? Math.round(performance.now() - t) + 'ms' : 'never'; }
			  function busy(on) {
			    if (on !== busyOn) { busyOn = on; %1$s(%9$d, on ? '1' : '0'); }
			  }
			  window.__fermataBusyOff = function() { busyOn = false; };
			  ['touchstart', 'mousedown', 'keydown'].forEach(function(x) {
			    document.addEventListener(x, function() { touchAt = performance.now(); }, {capture: true, passive: true});
			  });
			  document.addEventListener('visibilitychange', function() {
			    hiddenAt = performance.now();
			    plog('Visibility: hidden=' + document.hidden);
			  });
			  var pauseFn = HTMLMediaElement.prototype.pause;
			  HTMLMediaElement.prototype.pause = function() {
			    paused = {v: this, t: performance.now(), w: window.__fermataCall ? ('app ' + window.__fermataCall) : 'page script'};
			    return pauseFn.call(this);
			  };
			  window.__fermataDiag = function(v) {
			    if (v.__fermataDiag) return;
			    v.__fermataDiag = true;
			    var stall = 0, timer = 0, stalledAt = 0;
			    function on(e, f) { v.addEventListener(e, function() { if (!feed(v)) f(); }); }
			    function stallEnd(why) {
			      clearTimeout(timer);
			      timer = 0;
			      if (!stall) return;
			      plog('Stall end: ' + Math.round(performance.now() - stall) + 'ms, by ' + why + ', ' + vstate(v) + frames(v));
			      stall = 0;
			      if (v === av.v) busy(false);
			    }
			    on('waiting', function() {
			      if (stall) return;
			      stall = performance.now();
			      plog('Stall start: seeking=' + v.seeking + ', ' + vstate(v) + frames(v));
			      timer = setTimeout(function() {
			        if (stall && (v === av.v) && !v.paused) busy(true);
			      }, 700);
			    });
			    on('playing', function() { stallEnd('playing'); });
			    on('stalled', function() {
			      if (v.paused || (stalledAt && (performance.now() - stalledAt < 15000))) return;
			      stalledAt = performance.now();
			      plog('Network stalled: ' + vstate(v));
			    });
			    on('emptied', function() { stallEnd('emptied'); });
			    on('resize', function() { plog('Stream: ' + v.videoWidth + 'x' + v.videoHeight + ', ' + vstate(v)); });
			    on('error', function() { plog('Media error ' + (v.error ? v.error.code : '?') + ', ' + vstate(v)); });
			    on('pause', function() {
			      var p = (paused && (paused.v === v) && (performance.now() - paused.t < 1500)) ? paused.w : 'browser (audio focus, media session or stream)';
			      paused = null;
			      plog('Pause by ' + ((v.ended || (v.duration - v.currentTime < 0.5)) ? 'end' : p) + ', dialog=' + (passing ? 1 : 0) +
			          ', touch=' + ago(touchAt) + ', visibility=' + ago(hiddenAt) + ', hidden=' + document.hidden +
			          ', stall=' + (stall ? ago(stall) : 'no') + ', seeking=' + v.seeking + ', ' + vstate(v));
			      stallEnd('pause');
			    });
			  };
			  var burst = {v: null, d: 0, n: 0, sum: 0, at: 0};
			  function drops(v) {
			    var q = (v && v.getVideoPlaybackQuality) ? v.getVideoPlaybackQuality() : null;
			    if (!q) return;
			    if ((burst.v !== v) || (q.totalVideoFrames < burst.n)) {
			      burst.v = v;
			      burst.at = 0;
			      burst.d = q.droppedVideoFrames;
			    }
			    var d = q.droppedVideoFrames - burst.d;
			    burst.d = q.droppedVideoFrames;
			    burst.n = q.totalVideoFrames;
			    if ((d >= 8) && !burst.at) {
			      burst.at = performance.now();
			      burst.sum = 0;
			      plog('Drops start: ' + d + ' in a second, T=' + av.T.toFixed(1) + 'ms, ' + vstate(v));
			    }
			    if (!burst.at) return;
			    burst.sum += Math.max(0, d);
			    if (d >= 3) return;
			    plog('Drops end: ' + burst.sum + ' in ' + ago(burst.at));
			    burst.at = 0;
			  }
			  function uiPass() {
			    var ui = false;
			    document.querySelectorAll(UI).forEach(function(e) { if (!ui && shown(e)) ui = true; });
			    if (ui !== passing) { passing = ui; changed = true; %1$s(%5$d, ui ? '1' : '0'); }
			  }
			  function playerError(v) {
			    if (v && v.error) return 'media error ' + v.error.code;
			    try {
			      var p = player(), d = p && p.getVideoData && p.getVideoData(), r = p && p.getPlayerResponse && p.getPlayerResponse();
			      var id = (location.pathname === '/watch') ? new URLSearchParams(location.search).get('v') : location.pathname.split('/')[2];
			      if (!id || !d || (d.video_id !== id)) return null;
			      if (r && r.videoDetails && (r.videoDetails.videoId !== id)) return null;
			      var s = r && r.playabilityStatus && r.playabilityStatus.status;
			      return (s && (s !== 'OK')) ? ('player status ' + String(s).slice(0, 40)) : null;
			    } catch (e) { return null; }
			  }
			  function loading(v, wait) {
			    if (!navigator.onLine || (document.readyState !== 'complete')) return true;
			    if (!v) return wait < 20000;
			    var st = pstate();
			    if (st === -1) return wait < 10000;
			    return (v.networkState === 2) || (st === 3);
			  }
			  window.__fermataMark = function(lite) {
			    var h = document.documentElement;
			    var th = h.classList.contains('fermata-theatre'), mini = h.classList.contains('%7$s');
			    if (!mini) {
			      var op = document.querySelector('.fermata-mini-pin');
			      if (op) {
			        if (op.getAnimations) op.getAnimations().forEach(function(a) { a.cancel(); });
			        op.classList.remove('fermata-mini-pin');
			        var pl = th && document.querySelector('.fermata-player');
			        if (pl && miniRect && motionOk() && pl.animate) {
			          pl.animate([{transformOrigin: '0 0', translate: miniRect.l + 'px ' + miniRect.t + 'px',
			            scale: (miniRect.w / innerWidth) + ' ' + (miniRect.h / innerHeight)},
			            {transformOrigin: '0 0', translate: '0px 0px', scale: '1 1'}],
			            {duration: 250, easing: 'cubic-bezier(0.2, 0, 0, 1)'});
			        }
			        miniRect = null;
			      }
			    }
			    if (!th) {
			      window.__fermataReady = null; since = 0; failed = false;
			      if (passing) { passing = false; %1$s(%5$d, '0'); }
			      avSync(null);
			      busy(false);
			      if (!mini) return;
			    }
			    var now = Date.now();
			    if (th && (!since || lastHref !== location.href)) { since = now; failed = false; lastHref = location.href; }
			    var v = pickVideo();
			    var frame = false;
			    if (v) {
			      var p = document.querySelector('.fermata-player');
			      if (!(p && p.contains(v) && v.classList.contains('fermata-keep'))) {
			        document.querySelectorAll('.fermata-keep,.fermata-player').forEach(function(e) {
			          e.classList.remove('fermata-keep', 'fermata-player');
			        });
			        for (var e = v; e && (e !== h); e = e.parentElement) e.classList.add('fermata-keep');
			        p = v.closest('#movie_player') || v.closest('ytm-player') || v.closest('.html5-video-player') ||
			            v.parentElement;
			        p.classList.add('fermata-player');
			        changed = true;
			      }
			      if (mini) { miniPin(h, p); hideBars(); }
			      if (!th) return;
			      frame = (v.videoWidth > 0) && (v.readyState >= 2);
			      if ((v.videoWidth > 0) && (window.__fermataReady !== location.href)) {
			        window.__fermataReady = location.href;
			        changed = true;
			        busy(false);
			        %1$s(%2$d, null);
			      }
			    } else if (!th) return;
			    avSync(v);
			    if (!lite) uiPass();
			    var moved = v && (v.currentTime !== lastTime);
			    lastTime = v ? v.currentTime : -1;
			    if (frame || moved || (v && v.paused && v.currentTime > 0)) since = now;
			    else if (!failed && (window.__fermataReady !== location.href)) {
			      var wait = now - since, err = playerError(v);
			      var load = !err && loading(v, wait);
			      if (load && (wait > 600)) busy(true);
			      if (err ? (wait > 3000) : (load ? (wait > (navigator.onLine ? 90000 : 300000)) : (wait > 8000))) {
			        failed = true;
			        busy(false);
			        plog('Theatre watchdog: ' + (err || (load ? 'still loading' : 'no playable video')) + ' after ' + wait + 'ms, ' +
			            (v ? vstate(v) : ('no video, player=' + pstate())));
			        %1$s(%4$d, null);
			      }
			    }
			  };
			  var KEEP = 'ytm-popup-container, [role=dialog], [role=alertdialog], ytm-bottom-sheet-renderer,' +
			      ' ytm-engagement-panel, [class*=nackbar], c3-toast, [class*=BottomSheet], [class*=ottomSheet]';
			  var hiddenLogged = {};
			  function hideBars() {
			    var w = innerWidth, hh = innerHeight;
			    [[0.3, 0.7], [0.5, 0.75], [0.3, 0.88], [0.5, 0.92]].forEach(function(pt) {
			      var els = document.elementsFromPoint(w * pt[0], hh * pt[1]);
			      for (var i = 0; i < els.length && i < 8; i++) {
			        var e = els[i];
			        if ((e === document.body) || (e === document.documentElement)) break;
			        var f = null;
			        for (var a = e; a && (a !== document.body); a = a.parentElement) {
			          if (getComputedStyle(a).position === 'fixed') { f = a; break; }
			        }
			        if (!f || /fermata/.test(String(f.className)) || (f.closest && f.closest(KEEP))) continue;
			        var r = f.getBoundingClientRect();
			        if ((r.top < hh / 2) || (r.height > hh / 2)) continue;
			        f.style.setProperty('display', 'none', 'important');
			        var key = f.tagName.toLowerCase() + '.' + String(f.className).split(' ').slice(0, 3).join('.');
			        if (!hiddenLogged[key]) { hiddenLogged[key] = true; %1$s(%8$d, 'More videos: hid a fixed bar ' + key); }
			      }
			    });
			  }
			  window.__fermataTick = function() {
			    if (document.documentElement.classList.contains('%7$s')) { hideBars(); return; }
			    if (!document.documentElement.classList.contains('fermata-theatre')) return;
			    if (window.__fermataReady !== location.href) window.__fermataMark();
			    else { uiPass(); drops(av.v); }
			  };
			  var t = 0, added = false;
			  new MutationObserver(function(recs) {
			    for (var i = 0; !added && (i < recs.length); i++) {
			      var a = recs[i].addedNodes;
			      for (var j = 0; j < a.length; j++) if (a[j].nodeType === 1) { added = true; break; }
			    }
			    if (t) return;
			    t = setTimeout(function() {
			      var full = added;
			      t = 0; added = false; changed = false;
			      window.__fermataMark(!full);
			    }, changed ? 100 : 500);
			  }).observe(document.documentElement, {childList: true, subtree: true});
			}
			""".formatted(JS_EVENT, JS_THEATRE_READY, "ytm-popup-container > *, yt-confirm-dialog-renderer, [role=dialog], [role=alertdialog], ytm-bottom-sheet-renderer, tp-yt-paper-dialog, ytm-consent-bump-v2-renderer, [class*=skip], [class*=unmute]", JS_THEATRE_FAIL, JS_THEATRE_PASS, JS_MINI_TAP, RELATED_CLASS, JS_PAGE_LOG, JS_THEATRE_BUSY);
	// No quotes or backslashes: put into a JavaScript string
	private static final String PAGE_CSS = "ytm-pivot-bar-renderer{display:none!important}" + relatedCss() +
			"ytm-reel-shelf-renderer,ytm-rich-section-renderer:has(ytm-shorts-lockup-view-model)," +
			"grid-shelf-view-model:has(ytm-shorts-lockup-view-model)," +
			"ytm-rich-item-renderer:has(ytm-shorts-lockup-view-model){display:none!important}" +
			"ytm-home-logo,button.topbar-button-search-button{display:none!important}" +
			".ytSearchboxComponentInputBox{height:44px!important;border-radius:22px!important}" +
			".ytSearchboxComponentInput{font-size:20px!important}" +
			"ytm-chip-cloud-chip-renderer .chip-container{min-height:56px!important;box-sizing:border-box;display:flex;" +
			"align-items:center;font-size:18px!important;padding:0 16px!important}" +
			"ytm-feed-filter-chip-bar-renderer .chip-bar-contents{" +
			"-webkit-mask-image:linear-gradient(to right,#000 calc(100% - 48px),transparent);" +
			"mask-image:linear-gradient(to right,#000 calc(100% - 48px),transparent)}" +
			"ytm-feed-filter-chip-bar-renderer.chip-bar,ytm-channel-list-sub-menu-renderer{" +
			"background:var(--fermata-bg,#0f0f0f)!important}" +
			"ytm-feed-filter-chip-bar-renderer.chip-bar::after{content:\"\";position:absolute;left:0;right:0;top:100%;" +
			"height:28px;pointer-events:none;background:linear-gradient(var(--fermata-bg,#0f0f0f),transparent)}" +
			"yt-page-header-renderer:not(:has(yt-decorated-avatar-view-model)):not(:has(img)):not(:has(button))" +
			":not(:has([class*=handle])):not(:has([class*=ubscriber])):not(:has([class*=hannel]))" +
			":not(:has(yt-content-metadata-view-model)){display:none!important}" +
			// YouTube pads the app by the hidden header's height
			"ytm-app{padding-top:0!important}ytm-mobile-topbar-renderer{background:transparent!important}" +
			"ytm-feed-filter-chip-bar-renderer.chip-bar{top:0!important;height:auto!important;" +
			"overflow:visible!important}.chip-bar-contents{height:auto!important;overflow-y:visible!important}" +
			"ytm-account-item-renderer{display:block;min-height:calc(76px / var(--fermata-zoom,1.15));" +
			"padding-top:8px!important;padding-bottom:8px!important;font-size:24px!important}" +
			"ytm-account-item-renderer ytm-profile-icon img,ytm-account-item-renderer img[class*=vatar]," +
			"ytm-account-item-renderer img[class*=rofile]{width:56px!important;height:56px!important}" +
			"ytm-account-item-renderer [class*=byline],ytm-account-item-renderer [class*=ubtitle]," +
			"ytm-account-item-renderer [class*=handle],ytm-account-item-renderer [class*=email]{font-size:18px!important;" +
			"color:rgba(255,255,255,.7)!important}" +
			"ytm-account-item-renderer[selected],ytm-account-item-renderer[aria-selected=true]," +
			"ytm-account-item-renderer.selected,ytm-account-item-renderer:has([aria-checked=true]){" +
			"background:rgba(255,255,255,.12)!important;border-radius:12px}" +
			"ytm-multi-page-menu-renderer ytm-compact-link-renderer{display:block;width:100%;" +
			"min-height:calc(76px / var(--fermata-zoom,1.15))}" +
			"ytm-multi-page-menu-renderer [class*=header] button[aria-label]," +
			"ytm-multi-page-menu-renderer button[aria-label=Close],ytm-multi-page-menu-renderer button[aria-label=Back]{" +
			"min-width:calc(76px / var(--fermata-zoom,1.15))!important;" +
			"min-height:calc(76px / var(--fermata-zoom,1.15))!important}" +
			"ytm-video-preview{display:none!important}" +
			// --fermata-cols is set by pageVars()
			"ytm-rich-grid-renderer :has(>ytm-rich-item-renderer){display:grid!important;" +
			"grid-template-columns:repeat(var(--fermata-cols,3),minmax(0,1fr))!important;gap:0 12px!important}" +
			"ytm-rich-grid-renderer :has(>ytm-rich-item-renderer)>ytm-rich-item-renderer{width:auto!important;" +
			"min-width:0!important;max-width:none!important;margin:0!important;box-sizing:border-box}" +
			"ytm-rich-grid-renderer :has(>ytm-rich-item-renderer)>:not(ytm-rich-item-renderer){grid-column:1/-1}" +
			"ytm-search ytm-item-section-renderer>lazy-list{display:grid!important;" +
			"grid-template-columns:repeat(var(--fermata-cols,3),minmax(0,1fr))!important;gap:0 12px!important}" +
			"ytm-search ytm-item-section-renderer>lazy-list>*{width:auto!important;min-width:0!important;" +
			"max-width:none!important;box-sizing:border-box}" +
			"ytm-search,ytm-browse,ytm-single-column-browse-results-renderer,ytm-rich-grid-renderer," +
			"ytm-tab-renderer,ytm-section-list-renderer{max-width:none!important;margin-left:0!important;" +
			"margin-right:0!important}" +
			"ytm-search ytm-media-item{display:flex!important;flex-direction:column!important;" +
			"align-items:stretch!important;height:auto!important}" +
			"ytm-search ytm-media-item .media-item-thumbnail-container{width:100%!important;max-width:none!important}" +
			"ytm-search ytm-media-item .media-item-details{width:100%!important;max-width:none!important}" +
			"ytm-search ytm-media-item .media-channel{display:none!important}" +
			"ytm-rich-item-renderer h3,ytm-media-item h3,ytm-video-with-context-renderer h3," +
			"yt-lockup-metadata-view-model h3,.media-item-headline{display:-webkit-box!important;" +
			"-webkit-box-orient:vertical!important;-webkit-line-clamp:2!important;overflow:hidden!important;" +
			"max-height:none!important}" +
				THEATRE_CSS;
	private static final String PAGE_STYLE_ID = "fermata-yt-style";
	private static final Pref<Supplier<String>> RECORD = Pref.s("YT_RECORD", "");
	private static final long RECORD_MAX_AGE = 30 * 60000L;
	private static final long RECORD_PLAY_AGE = 3 * 60000L;
	private static final int RECORD_MAX_TRIES = 2;
	private static final long RECORD_TRY_MS = 60000L;
	private static final String CLEAR_HIGHEST_VIDEO_QUALITY_JS =
			"function clearFermataQ() {\n" +
					"  if (!window.__fermataQ) return;\n" +
					"  if (window.__fermataQ.timeout) clearTimeout(window.__fermataQ.timeout);\n" +
					"  if (window.__fermataQ.player && window.__fermataQ.handler) {\n" +
					"    try { window.__fermataQ.player.removeEventListener('onStateChange', window.__fermataQ.handler); } catch(e) {}\n" +
					"  }\n" +
					"  window.__fermataQ = null;\n" +
					"}\n";
	private YoutubeJsInterface js;
	private boolean listening;
	private boolean pendingSearch;
	boolean videoFullScreen;
	private boolean moreVideos;
	@Nullable
	private String moreVideosId;
	private boolean theatre;
	private boolean pageMode;
	@Nullable
	private String pageModeId;
	private YoutubeMediaEngine engine;
	private boolean leavingVideo;
	@Nullable
	private String leaveUrl;
	private int leaveIndex;
	private final Runnable leaveCheck = () -> {
		if (leavingVideo && isVideoUrl(getUrl()) && (getUrl().equals(leaveUrl)) &&
				(copyBackForwardList().getCurrentIndex() == leaveIndex)) loadUrl(YoutubeFragment.DEFAULT_URL);
		leavingVideo = false;
	};
	@Nullable
	private String originUrl;
	@Nullable
	private Video pendingReopen;
	private final Runnable reopenPending = this::reopenPending;
	private boolean recordSuppressed;
	private static final long RECORD_MIN_MS = 15000;
	private long recordAt = -RECORD_MIN_MS;
	private int recordGen;
	private final Runnable clearEnded = () -> {
		if (!engine.isYoutubePlaying()) clearRecord();
	};
	private static Video closedVideo;
	@Nullable
	private Video reopening;

	record Video(String url, long position, boolean playing, long left) {
		Video(String url, long position, boolean playing) {
			this(url, position, playing, SystemClock.elapsedRealtime());
		}
	}

	public YoutubeWebView(Context context) {
		super(context);
	}

	public YoutubeWebView(Context context, AttributeSet attrs) {
		super(context, attrs);
	}

	public YoutubeWebView(Context context, AttributeSet attrs, int defStyle) {
		super(context, attrs, defStyle);
	}

	@Override
	public void init(WebBrowserAddon addon, FermataWebClient webClient,
									 FermataChromeClient chromeClient) {
		super.init(addon, webClient, chromeClient);
		getSettings().setSupportZoom(false);
		getSettings().setBuiltInZoomControls(false);
		getSettings().setDisplayZoomControls(false);
		getSettings().setAllowFileAccess(false);
		getSettings().setAllowContentAccess(false);
		setRendererPriorityPolicy(RENDERER_PRIORITY_IMPORTANT, false);
	}

	@Override
	protected FermataJsInterface createJsInterface() {
		MainActivityDelegate a = MainActivityDelegate.get(getContext());
		return js = new YoutubeJsInterface(this, engine = new YoutubeMediaEngine(this, a));
	}

	// YouTube has its own dark theme
	@Override
	protected boolean algorithmicDarkening() {
		return false;
	}

	@Override
	protected void addFocusHighlight() {
		evaluateJavascript("""
				(function() {
				  if (document.getElementById('fermata-focus')) return;
				  var style = document.createElement('style');
				  style.id = 'fermata-focus';
				  style.textContent = ':focus-visible {outline: 2px solid blue !important; border-radius: 5px;}';
				  document.head.appendChild(style);
				})()""", null);
	}

	@Override
	public YoutubeAddon getAddon() {
		return (YoutubeAddon) super.getAddon();
	}

	@Override
	public void onPreferenceChanged(PreferenceStore store, List<PreferenceStore.Pref<?>> prefs) {
		super.onPreferenceChanged(store, prefs);

		if (getAddon().autoHighestQualityChanged(prefs)) {
			if (getAddon().autoHighestQuality()) setHighestVideoQuality();
			else clearHighestVideoQuality();
		}

		if (YoutubeSponsorBlock.isPreferenceChanged(prefs)) injectSponsorBlock();
	}

	@Override
	public void loadUrl(@NonNull String url) {
		Log.d("Loading URL: " + url);
		super.loadUrl(url);
	}

	@Override
	protected void rendererGone() {
		if (js != null) js.pageRemoved();
		heartbeatNow();
	}

	@Override
	public void goBack() {
		stopPlayback();
		super.goBack();
	}

	boolean isVideoShown() {
		FermataChromeClient chrome = getWebChromeClient();
		return theatre || ((chrome != null) && chrome.isFullScreen());
	}

	private void stopPlayback() {
		MediaSessionCallback cb = MainActivityDelegate.get(getContext()).getMediaSessionCallback();
		if (cb.getEngine() instanceof YoutubeMediaEngine) cb.onStop();
	}

	private void leaveVideoChain() {
		WebBackForwardList h = copyBackForwardList();
		int cur = h.getCurrentIndex();
		for (int i = cur - 1; i >= 0; i--) {
			WebHistoryItem item = h.getItemAtIndex(i);
			if ((item != null) && !isVideoUrl(item.getUrl())) {
				goBackOrForward(i - cur);
				return;
			}
		}
		loadUrl(YoutubeFragment.DEFAULT_URL);
	}

	@Override
	public void onActivityEvent(MainActivityDelegate a, long e) {
		if ((e == ACTIVITY_DESTROY) && (js != null)) {
			Video v = getVideo(a.getMediaSessionCallback());
			if ((v != null) && !recordSuppressed) writeRecord(v.url(), v.position(), false, true, 0, 0);
			if ((v != null) && a.isCarActivity())
				closedVideo = new Video(v.url(), v.position(), false, v.left());
			js.pageRemoved();
		}
		super.onActivityEvent(a, e);
	}

	@Nullable
	static Video takeOverVideo(MediaSessionCallback cb, YoutubeWebView page) {
		Video v;

		if ((cb.getEngine() instanceof YoutubeMediaEngine eng) && (eng.getWebView() != page)) {
			v = eng.getWebView().getVideo(cb);
			if (v == null) return null;
			closedVideo = null;
			cb.onStop();
		} else {
			v = closedVideo;
			closedVideo = null;
			if (v == null) return null;
		}

		long limit = page.getAddon().reopenVideoMinutes() * 60000L;
		return ((limit > 0) && (SystemClock.elapsedRealtime() - v.left() <= limit)) ? v : null;
	}

	@Nullable
	private Video getVideo(MediaSessionCallback cb) {
		if (!(cb.getEngine() instanceof YoutubeMediaEngine eng) || (eng.getWebView() != this)) return null;
		String url = getUrl();
		if (!isVideoUrl(url)) return null;
		PlaybackStateCompat st = cb.getPlaybackState();
		int state = st.getState();
		boolean playing = (state == PlaybackStateCompat.STATE_PLAYING);
		if (!playing && (state != PlaybackStateCompat.STATE_PAUSED)) return null;
		long now = SystemClock.elapsedRealtime();
		long pos = st.getPosition();
		if (!playing) return new Video(url, pos, false, st.getLastPositionUpdateTime());
		pos += (long) ((now - st.getLastPositionUpdateTime()) * st.getPlaybackSpeed());
		return new Video(url, pos, true, now);
	}

	void reopen(Video v) {
		String url = v.url();
		if (isVideoUrl(url)) {
			reopening = v;
			url = withStartTime(url, v.position());
		}
		loadUrl(url);
	}

	boolean isMoreVideos() {
		return moreVideos;
	}

	void showMoreVideos() {
		String url = getUrl();
		if (moreVideos || getAddon().youtubePlayerControls() || !isVideoShown() || !isVideoUrl(url)) return;
		MediaSessionCallback cb = MainActivityDelegate.get(getContext()).getMediaSessionCallback();
		boolean playing = (cb.getEngine() instanceof YoutubeMediaEngine eng) && eng.isYoutubePlaying();
		moreVideos = true;
		moreVideosId = videoId(url);
		FermataChromeClient chrome = getWebChromeClient();
		if (chrome != null) chrome.exitFullScreen();
		updateTheatre(url);
		if (!playing) return;
		play();
		postDelayed(() -> {
			if (moreVideos) play();
		}, 500);
	}

	void leaveMoreVideos() {
		if (!moreVideos) return;
		moreVideos = false;
		moreVideosId = null;
		updateTheatre(getUrl());
	}

	void updateTheatre() {
		updateTheatre(getUrl());
	}

	private String passUrl;
	private boolean theatreReady;

	private void updateTheatre(@Nullable String url) {
		if (!java.util.Objects.equals(url, passUrl)) {
			passUrl = url;
			theatrePass(false);
		}
		boolean on = isVideoUrl(url) && !moreVideos && !pageMode && !getAddon().youtubePlayerControls();

		if (on != theatre) {
			Log.i("Theatre ", on ? "on" : "off", ", pageMode=", pageMode, ", moreVideos=", moreVideos);
			theatre = on;
			if (getWebChromeClient() instanceof YoutubeChromeClient c) {
				theatreReady = false;
				if (on) c.showTheatre(engine, false);
				else c.hideTheatre();
			}
		}

		syncVideoMode();
		injectPageStyle();
		updateRail(url);
		post(this::keepCarFocus);
	}

	private final Runnable syncVideoModeLater = this::syncVideoMode;

	void syncVideoMode() {
		FermataChromeClient chrome = getWebChromeClient();
		if ((chrome == null) || chrome.isFullScreen()) return;
		MainActivityDelegate a = YtMetrics.delegateOrNull(getContext());
		if (a == null) {
			removeCallbacks(syncVideoModeLater);
			postDelayed(syncVideoModeLater, 250);
			return;
		}
		boolean vm = theatre && isShown() && hostResumed;
		a.setVideoMode(vm, null);
		if (!BuildConfig.YT_ONLY) a.getFloatingButton().setVisibility(vm ? View.GONE : View.VISIBLE);
	}

	void restoreTheatreLayer() {
		if (theatre && (getWebChromeClient() instanceof YoutubeChromeClient c)) c.showTheatre(engine, theatreReady);
		syncVideoMode();
	}

	void theatreFailed() {
		Log.i("Theatre watchdog fired, theatre=", theatre);
		if (!theatre) return;
		pageMode = true;
		pageModeId = videoId(getUrl());
		updateTheatre();
	}

	void theatrePass(boolean pass) {
		if (getWebChromeClient() instanceof YoutubeChromeClient c) c.setTheatrePass(pass);
	}

	void release() {
		moreVideos = false;
		moreVideosId = null;
		removeCallbacks(reopenPending);
		removeCallbacks(leaveCheck);
		removeCallbacks(clearEnded);
		if (!theatre) return;
		theatre = false;
		if (getWebChromeClient() instanceof YoutubeChromeClient c) c.hideTheatre();
		syncVideoMode();
	}

	void theatreBusy(boolean busy) {
		if (getWebChromeClient() instanceof YoutubeChromeClient c) c.setTheatreBusy(busy);
	}

	void theatreReady() {
		theatreReady = true;
		if (getWebChromeClient() instanceof YoutubeChromeClient c) c.uncoverTheatre();
	}

	void pageStarted(@Nullable String url) {
		theatrePass(false);
		updateTheatre(url);
		theatreReady = false;
		if (theatre && (getWebChromeClient() instanceof YoutubeChromeClient c)) c.coverTheatre();
	}

	void videoPlaying() {
		if (moreVideos && isVideoUrl(getUrl()) && !videoId(getUrl()).equals(moreVideosId)) leaveMoreVideos();
		recordSuppressed = false;
		removeCallbacks(clearEnded);
		recordNow(true);
		applyAvSync();
		if (pageMode) {
			pageMode = false;
			updateTheatre();
		}
		Video v = reopening;
		if (v == null) return;
		reopening = null;
		loadUrl("javascript:var v = document.querySelector('video');\n" +
				(v.playing() ? "" : "if (v != null) v.pause();\n") +
				"var p = document.getElementById('movie_player');\n" +
				"if ((p != null) && p.unMute) p.unMute();\n" +
				"if (v != null) v.muted = false;");
	}

	private static String withStartTime(String url, long pos) {
		Uri u = Uri.parse(url);
		if ((pos < 1000L) || !"/watch".equals(u.getPath())) return url;
		Uri.Builder b = u.buildUpon().clearQuery();
		for (String name : u.getQueryParameterNames()) {
			if (name.equals("t")) continue;
			for (String value : u.getQueryParameters(name)) b.appendQueryParameter(name, value);
		}
		return b.appendQueryParameter("t", (pos / 1000L) + "s").build().toString();
	}

	static String videoId(String url) {
		Uri u = Uri.parse(url);
		String id = "/watch".equals(u.getPath()) ? u.getQueryParameter("v") : u.getPath();
		return (id == null) ? "" : id;
	}

	// Keep in sync with isPreview() in attachListeners()
	private static boolean isVideoUrl(@Nullable String url) {
		if (url == null) return false;
		Uri uri = Uri.parse(url);
		if (!isYoutubeUri(uri)) return false;
		String path = uri.getPath();
		return (path != null) && (path.startsWith("/watch") || path.startsWith("/shorts") ||
				path.startsWith("/live") || path.startsWith("/embed"));
	}

	void keepCarFocus() {
		if (!isAttachedToWindow() || !hostName().contains("Car") || !(getParent() instanceof View sink)) return;
		View cur = getRootView().findFocus();
		if ((cur != null) && (cur != this)) return;
		if (!sink.isFocusable()) {
			sink.setFocusable(true);
			sink.setFocusableInTouchMode(true);
		}
		if (sink.requestFocus()) Log.i("Car focus: the page's container (was ", (cur == null) ? "none" : "the page", ")");
	}

	private final java.util.ArrayDeque<Runnable> backHandlers = new java.util.ArrayDeque<>();

	void pushBack(Runnable r) {
		backHandlers.remove(r);
		backHandlers.push(r);
	}

	void removeBack(Runnable r) {
		backHandlers.remove(r);
		post(this::keepCarFocus);
	}

	boolean onBack() {
		Runnable top = backHandlers.peek();
		if (top != null) {
			top.run();
			backHandlers.remove(top);
				return true;
		}
		if (moreVideos && !getAddon().youtubePlayerControls()) {
			leaveMoreVideos();
			return true;
		}

		if (isVideoShown() || isVideoUrl(getUrl())) {
			leaveVideo();
			return true;
		}

		if (canGoBack()) {
			goBack();
			return true;
		}

		return false;
	}

	private void leaveVideo() {
		leavingVideo = true;
		leaveUrl = getUrl();
		leaveIndex = copyBackForwardList().getCurrentIndex();
		removeCallbacks(leaveCheck);
		postDelayed(leaveCheck, 3000);
		stopPlayback();
		clearRecord();
		FermataChromeClient chrome = getWebChromeClient();
		if (chrome != null) chrome.exitFullScreen();
		leaveVideoChain();
	}

	@Nullable
	private String searchOpenUrl;

	void updateRail() {
		updateRail(getUrl());
	}

	private void updateRail(@Nullable String url) {
		YoutubeRail r = getRootView().findViewById(R.id.yt_rail);
		if (r == null) return;
		r.update(!isVideoShown(), (moreVideos && !getAddon().youtubePlayerControls()) || canGoBack(), url);
		r.setVoice(isSearchOpen(url));
	}

	private boolean isSearchOpen(@Nullable String url) {
		if (url == null) return false;
		if (url.contains("#searching") || "/results".equals(Uri.parse(url).getPath())) return true;
		return url.equals(searchOpenUrl);
	}

	void openPage(String url) {
		leaveMoreVideos();
		loadUrl(url);
	}

	@Override
	protected void urlChanged(String url) {
		if ((url == null) || !url.equals(searchOpenUrl)) searchOpenUrl = null;

		if (isVideoUrl(url)) {
			if ((reopening != null) && !videoId(url).equals(videoId(reopening.url()))) reopening = null;
			if (moreVideos && !videoId(url).equals(moreVideosId)) {
				moreVideos = false;
				moreVideosId = null;
			}
			if (pageMode && !videoId(url).equals(pageModeId)) pageMode = false;
			removeCallbacks(leaveCheck);
			updateTheatre(url);
			return;
		}

		pageMode = false;
		moreVideos = false;
		moreVideosId = null;
		leavingVideo = false;
		removeCallbacks(leaveCheck);
		if ((url != null) && isYoutubeUri(Uri.parse(url))) originUrl = url;
		updateTheatre(url);
		if ((reopening == null) && (pendingReopen == null)) clearRecord();
		MediaSessionCallback cb = MainActivityDelegate.get(getContext()).getMediaSessionCallback();
		if ((cb.getEngine() instanceof YoutubeMediaEngine eng) && (eng.getWebView() == this)) cb.onStop();
	}

	void onSearchClick() {
		MainActivityDelegate a = MainActivityDelegate.get(getContext());
		if (listening) {
			a.cancelSpeechRecognizer();
		} else if (a.getAppActivity().isKeyboardRestricted() || isSearchOpen(getUrl())) {
			startVoice();
		} else {
			openSearch();
		}
	}

	private void openSearch() {
		leaveMoreVideos();
		evaluateJavascript("""
				(function() {
				  function field() { return document.querySelector('yt-searchbox input[type=text]'); }
				  var f = field();
				  if (!f || !f.getBoundingClientRect().width) {
				    var b = document.querySelector('button.topbar-button-search-button');
				    if (!b) return false;
				    b.click();
				  }
				  setTimeout(function() { var i = field(); if (i) i.focus(); }, 250);
				  return true;
				})();""", r -> {
			if ("true".equals(r)) {
				searchOpenUrl = getUrl();
				updateRail();
				postDelayed(this::showSearchKeyboard, 400);
			} else {
				pendingSearch = true;
				loadUrl(YoutubeFragment.DEFAULT_URL + '/');
			}
		});
	}

	private void showSearchKeyboard() {
		MainActivityDelegate a = MainActivityDelegate.get(getContext());
		if (BuildConfig.AUTO && a.isCarActivityNotMirror()) {
			if (!a.getAppActivity().isKeyboardRestricted()) showKeyboard(null);
		} else {
			requestFocus();
			android.view.inputmethod.InputMethodManager imm = (android.view.inputmethod.InputMethodManager)
					getContext().getSystemService(Context.INPUT_METHOD_SERVICE);
			if (imm != null) imm.showSoftInput(this, 0);
		}
	}

	void startVoice() {
		if (listening) return;
		MainActivityDelegate a = MainActivityDelegate.get(getContext());
		setListening(true);
		YoutubeListening v = null;
		if (BuildConfig.YT_ONLY && (getParent() instanceof android.view.ViewGroup p)) {
			v = YoutubeListening.show(p, Math.max(1f, a.getTextIconSize()), () -> {
				voiceCancelled = true;
				a.cancelSpeechRecognizer();
			});
			android.widget.FrameLayout.LayoutParams lp = (android.widget.FrameLayout.LayoutParams) v.getLayoutParams();
			android.widget.FrameLayout.LayoutParams wp = (android.widget.FrameLayout.LayoutParams) getLayoutParams();
			lp.setMarginStart(wp.getMarginStart());
			lp.bottomMargin = wp.bottomMargin;
			v.setLayoutParams(lp);
			a.setSpeechView(v);
		}
		YoutubeListening view = v;
		voiceCancelled = false;
		boolean resume = (engine != null) && engine.isYoutubePlaying();
		if (resume) pause();
		Runnable end = () -> {
			if (view != null) {
				a.setSpeechView(null);
				view.dismiss();
			}
			setListening(false);
		};
		// The microphone must not hear the start tone
		YoutubeEarcon.play(YoutubeEarcon.START, () -> {
			if (voiceCancelled || !listening) {
				end.run();
				if (resume) play();
				return;
			}
			FutureSupplier<List<String>> rec;
			try {
				rec = a.startSpeechRecognizer();
			} catch (Exception ex) {
				Log.e(ex, "Voice: the recognizer did not start");
				end.run();
				YoutubeEarcon.play(YoutubeEarcon.ERROR, null);
				if (resume) play();
				return;
			}
			rec.onCompletion((r, err) -> {
			end.run();
			String q = ((err != null) || (r == null) || r.isEmpty() || (r.get(0) == null)) ? "" : r.get(0).trim();
			if (!q.isEmpty()) {
				YoutubeEarcon.play(YoutubeEarcon.DONE, null);
				openPage(YoutubeFragment.DEFAULT_URL + "/results?search_query=" + Uri.encode(q));
				return;
			}
			if (!voiceCancelled && !(err instanceof java.util.concurrent.CancellationException)) {
				YoutubeEarcon.play(YoutubeEarcon.ERROR, null);
			}
			if (resume) play();
			});
		});
	}

	private boolean voiceCancelled;

	private void setListening(boolean on) {
		listening = on;
		YoutubeRail r = getRootView().findViewById(R.id.yt_rail);
		if (r != null) r.setListening(on);
		updateRail();
	}

	private void injectSearchHook() {
		evaluateJavascript("""
				(function() {
				  var s = document.getElementById('fermata-yt-search-style');
				  if (!s) {
				    s = document.createElement('style');
				    s.id = 'fermata-yt-search-style';
				    document.head.appendChild(s);
				  }
				  s.textContent = 'yt-searchbox button[aria-label="Search with your voice"] {zoom: %s !important}' +
				      ' yt-flexible-actions-view-model:has(button[aria-label="Switch account"]) {zoom: %s !important}';
				  if (window.__fermataMic) return;
				  window.__fermataMic = true;
				  document.addEventListener('click', function(e) {
				    var t = e.target;
				    if (!t.closest || !t.closest('button[aria-label="Search with your voice"]')) return;
				    e.preventDefault();
				    e.stopPropagation();
				    e.stopImmediatePropagation();
				    %s(%d, '');
				  }, true);
				})();""".formatted(1.3f, 1.4f, JS_EVENT, JS_VOICE), null);
	}

	@Override
	protected void pageLoaded(String uri) {
		injectSearchHook();
		if (pendingSearch) {
			pendingSearch = false;
			post(this::openSearch);
		}
		updateTheatre();
		if ((pendingReopen != null) && !isVideoUrl(uri)) post(this::reopenPending);
		attachListeners();
		injectSponsorBlock();
		addFocusHighlight();
		CookieManager.getInstance().flush();
	}

	private static String relatedCss() {
		StringBuilder b = new StringBuilder();
		for (String e : RELATED_HIDDEN) {
			if (b.length() > 0) b.append(',');
			b.append("html.").append(RELATED_CLASS).append(' ').append(e);
		}
		return b.append("{display:none!important}").toString();
	}

	private static final float PAGE_ZOOM = 1.15f;
	private static final float TILE_DP = 290f;

	private String pageVars() {
		View root = (getParent() instanceof View p) ? p : this;
		YtMetrics m = YtMetrics.of(root);
		int cols = Math.max(2, Math.min(5, Math.round(m.contentWidth() / TILE_DP)));
		return "  h.style.setProperty('--fermata-zoom', '" +
				String.format(java.util.Locale.ROOT, "%.3f", PAGE_ZOOM * m.fine()) + "');\n" +
				"  h.style.setProperty('--fermata-cols', '" + cols + "');\n" +
				"  (function(){var bg='#0f0f0f';var els=[h,document.body,document.querySelector('ytm-app')];" +
				"for(var i=0;i<els.length;i++){if(!els[i])continue;var c=getComputedStyle(els[i]).backgroundColor;" +
				"if(c&&!/^(transparent|rgba\\([^)]*,\\s*0\\))$/.test(c)){bg=c;break;}}" +
				"h.style.setProperty('--fermata-bg',bg);})();\n" +
				"  window.__fermataMoving = " + CrashLog.carMoving + ";\n";
	}

	private final Runnable refitPage = () -> {
		injectPageStyle();
		MainActivityDelegate a = theatre ? YtMetrics.delegateOrNull(getContext()) : null;
		if (a != null) a.setFullScreen(a.isFullScreen());
		syncVideoMode();
	};

	@Override
	protected void onAttachedToWindow() {
		super.onAttachedToWindow();
		android.content.res.Configuration cfg = getResources().getConfiguration();
		Log.i("YouTube view ", Integer.toHexString(System.identityHashCode(this)), " attached: host=", hostName(),
				", window=", cfg.screenWidthDp, 'x', cfg.screenHeightDp, "dp");
		CrashLog.movingListener = () -> post(() ->
				evaluateJavascript("window.__fermataMoving = " + CrashLog.carMoving + ";", null));
		CrashLog.carListener = () -> post(() -> {
			applyAvSync();
			heartbeatNow();
		});
		startHeartbeat();
		android.hardware.display.DisplayManager m =
				getContext().getSystemService(android.hardware.display.DisplayManager.class);
		if (m != null) m.registerDisplayListener(displayListener, getHandler());
		displays = "";
		logDisplays();
	}

	private int draws;
	private int drawsBeat;
	private long drawsAt;

	@Override
	protected void onDraw(android.graphics.Canvas canvas) {
		draws++;
		super.onDraw(canvas);
	}

	private String drawRate() {
		long now = SystemClock.elapsedRealtime();
		long ms = now - drawsAt;
		int n = draws - drawsBeat;
		drawsAt = now;
		drawsBeat = draws;
		return ((ms <= 0) || (ms > 120000)) ? "?" : String.valueOf(Math.round(n * 1000f / ms));
	}

	@Override
	protected void onWindowVisibilityChanged(int visibility) {
		Log.i("YouTube window visibility: ", visibility, ", resumed=", hostResumed);
		super.onWindowVisibilityChanged(visibility);
	}

	@Override
	public void onWindowFocusChanged(boolean focus) {
		super.onWindowFocusChanged(focus);
		Log.i("YouTube window focus: ", focus);
	}

	private String displays = "";
	private final android.hardware.display.DisplayManager.DisplayListener displayListener =
			new android.hardware.display.DisplayManager.DisplayListener() {
				@Override
				public void onDisplayAdded(int id) {
				}

				@Override
				public void onDisplayRemoved(int id) {
				}

				@Override
				public void onDisplayChanged(int id) {
					android.view.Display d = getDisplay();
					if ((id == 0) || ((d != null) && (d.getDisplayId() == id))) logDisplays();
				}
			};

	private void logDisplays() {
		android.hardware.display.DisplayManager m =
				getContext().getSystemService(android.hardware.display.DisplayManager.class);
		if (m == null) return;
		String s = "phone " + displayInfo(m.getDisplay(0)) + ", window " + displayInfo(getDisplay());
		if (s.equals(displays)) return;
		displays = s;
		Log.i("Displays: ", s);
	}

	private static String displayInfo(@Nullable android.view.Display d) {
		if (d == null) return "none";
		return d.getDisplayId() + " state=" + d.getState() + ' ' + Math.round(d.getRefreshRate()) + "Hz";
	}

	String hostName() {
		Context c = getContext();
		while (c != null) {
			String n = c.getClass().getSimpleName();
			if ((c instanceof android.app.Activity) || n.contains("Car")) return n;
			if (!(c instanceof android.content.ContextWrapper w)) break;
			c = w.getBaseContext();
		}
		return (c == null) ? "?" : c.getClass().getSimpleName();
	}

	@Override
	protected void onDetachedFromWindow() {
		removeCallbacks(refitPage);
		removeCallbacks(disableCaptionsLater);
		removeCallbacks(syncVideoModeLater);
		removeCallbacks(heartbeat);
		android.hardware.display.DisplayManager m =
				getContext().getSystemService(android.hardware.display.DisplayManager.class);
		if (m != null) m.unregisterDisplayListener(displayListener);
		beating = false;
		CrashLog.carListener = null;
		CrashLog.movingListener = null;
		super.onDetachedFromWindow();
	}

	@Override
	protected void onSizeChanged(int w, int h, int ow, int oh) {
		super.onSizeChanged(w, h, ow, oh);
		removeCallbacks(refitPage);
		postDelayed(refitPage, 200);
		if (beating) heartbeatNow();
	}

	void applyAvSync() {
		evaluateJavascript("window.__fermataAvMs = " + getAddon().avOffset() +
				"; if (window.__fermataAvSync) window.__fermataAvSync();", null);
	}

	void setAvOffset(int ms) {
		getAddon().setAvOffset(ms);
		applyAvSync();
		postDelayed(this::heartbeatNow, 500);
	}

	// Survives in-page navigation
	private void injectPageStyle() {
		evaluateJavascript("(function() {\n" +
				"  if (!document.getElementById('" + PAGE_STYLE_ID + "')) {\n" +
				"    var s = document.createElement('style');\n" +
				"    s.id = '" + PAGE_STYLE_ID + "';\n" +
				"    s.textContent = '" + PAGE_CSS + "html{zoom:var(--fermata-zoom,1.15)}';\n" +
				"    document.head.appendChild(s);\n" +
				"  }\n" +
				"  var h = document.documentElement;\n" +
				pageVars() +
				"  document.documentElement.classList.toggle('" + RELATED_CLASS + "', " + moreVideos + ");\n" +
				"  document.documentElement.classList.toggle('" + THEATRE_CLASS + "', " + theatre + ");\n" +
				"  window.__fermataAvMs = " + getAddon().avOffset() + ";\n" +
				THEATRE_JS +
				"  window.__fermataMark();\n" +
				"})();", null);
	}

	protected void submitForm() {
		if (!me.aap.fermata.BuildConfig.AUTO) return;
		loadUrl("javascript:\n" +
				"var e = new KeyboardEvent('keydown',\n" +
				"{ code: 'Enter', key: 'Enter', keyCode: 13, view: window, bubbles: true });\n" +
				"document.activeElement.dispatchEvent(e);\n" +
				"e = new KeyboardEvent('keyup',\n" +
				"{ code: 'Enter', key: 'Enter', keyCode: 13, view: window, bubbles: true });\n" +
				"document.activeElement.dispatchEvent(e);");
	}

	private void attachListeners() {
		String debug = BuildConfig.D ? JS_EVENT + "(" + JS_VIDEO_FOUND + ", null);\n" : "";
		String scale = getAddon().getScale().prefName();
		loadUrl("javascript:\n" +
				"function isPreview(v) {\n" +
				"  return v.muted && !/^\\/(watch|shorts|live|embed)/.test(location.pathname);\n" +
				"}\n" +
				"function videoEvent(v, e) {\n" +
				"  if (isPreview(v)) {\n" +
				"    if (!v.fermataPlaying) return;\n" +
				"    e = " + JS_VIDEO_PAUSED + ";\n" +
				"  }\n" +
				"  v.fermataPlaying = (e === " + JS_VIDEO_PLAYING + ");\n" +
				"  " + JS_EVENT + "(e, (e === " + JS_VIDEO_ENDED + ") ? null : v.currentSrc);\n" +
				"}\n" +
				"function attachVideoListeners(v) {\n" +
				"  if (v.getAttribute('FermataAttached') === 'true') return;\n" +
				"  v.setAttribute('FermataAttached', 'true');\n" +
				"  v.style.objectFit = '" + scale + "';\n" + debug +
				"  if ((v.currentTime > 0) && !v.paused && !v.ended) videoEvent(v, " + JS_VIDEO_PLAYING + ");\n" +
				"  v.addEventListener('playing', function(e) {videoEvent(v, " + JS_VIDEO_PLAYING + ");});\n" +
				"  v.addEventListener('pause', function(e) {videoEvent(v, " + JS_VIDEO_PAUSED + ");});\n" +
				"  v.addEventListener('ended', function(e) {videoEvent(v, " + JS_VIDEO_ENDED + ");});\n" +
				"  function tick(force) {\n" +
				"    var n = Date.now();\n" +
				"    if (!force && (v.paused || (n - (v.fermataTick || 0) < 10000))) return;\n" +
				"    if (isPreview(v) || document.querySelector('.ad-showing')) return;\n" +
				"    v.fermataTick = n;\n" +
				"    " + JS_EVENT + "(" + JS_VIDEO_TICK + ", Math.floor(v.currentTime * 1000) + ';' + (v.paused ? 0 : 1) + ';' + location.href);\n" +
				"  }\n" +
				"  v.addEventListener('timeupdate', function(e) {tick(false);});\n" +
				"  v.addEventListener('seeked', function(e) {tick(true);});\n" +
				"  v.addEventListener('volumechange', function(e) {\n" +
				"    if (!v.paused && !v.fermataPlaying && !isPreview(v)) videoEvent(v, " + JS_VIDEO_PLAYING + ");\n" +
				"  });\n" +
				"}\n" +
				"function findVideo() {\n" +
				"  if (window.__fermataTick) window.__fermataTick();\n" +
				"  var video = document.querySelectorAll('video');" +
				"  video.forEach(attachVideoListeners);\n" +
				"  if (window.__fermataDiag) video.forEach(window.__fermataDiag);\n" +
				"   setTimeout(findVideo, 1000);\n" +
				"}\n" +
				"if (!window.__fermataFullScreen) {\n" +
				"  window.__fermataFullScreen = true;\n" +
				"  document.addEventListener('fullscreenchange', function() {\n" +
				"    var e = document.fullscreenElement;\n" +
				"    " + JS_EVENT + "(" + JS_FULL_SCREEN + ", e ? e.tagName : null);\n" +
				"  });\n" +
				"}\n" +
				"if (!window.__fermataScan) {\n" +
				"  window.__fermataScan = true;\n" +
				"  findVideo();\n" +
				"} else {\n" +
				"  document.querySelectorAll('video').forEach(attachVideoListeners);\n" +
				"}");
	}

	private void injectSponsorBlock() {
		String script = YoutubeSponsorBlock.getScript(getContext(), getAddon().getPreferenceStore());
		if (!script.isEmpty()) evaluateJavascript(script, result -> configureSponsorBlock());
		else configureSponsorBlock();
	}

	private void configureSponsorBlock() {
		evaluateJavascript("if (window.FermataSponsorBlock) window.FermataSponsorBlock.configure(" +
				YoutubeSponsorBlock.getConfigJson(getAddon().getPreferenceStore()) + ");", null);
	}

	protected boolean requestFullScreen() {
		loadUrl("javascript:(function() {\n" +
				"  var v = document.querySelector('video');\n" +
				"  if (!v) return;\n" +
				"  var p = " + getAddon().youtubePlayerControls() + " && v.closest('#player-container-id');\n" +
				"  var b = p && p.querySelector('button.fullscreen-icon');\n" +
				"  function fs(e) {\n" +
				"    if ('requestFullscreen' in e) return e.requestFullscreen();\n" +
				"    if ('webkitRequestFullscreen' in e) return Promise.resolve(e.webkitRequestFullscreen());\n" +
				"    return Promise.reject('Method requestFullscreen not found in ' + e);\n" +
				"  }\n" +
				"  function video() {\n" +
				"    fs(v).catch(function(err) {\n" +
				"      " + JS_EVENT + "(" + JS_ERR + ", '' + err);\n" +
				"    });\n" +
				"  }\n" +
				"  function player() { fs(p).catch(video); }\n" +
				"  if (!p) video();\n" +
				"  else if (!b) player();\n" +
				"  else {\n" +
				"    b.click();\n" +
				"    setTimeout(function() { if (!document.fullscreenElement) player(); }, 1500);\n" +
				"  }\n" +
				"})();");
		return true;
	}

	void play() {
		loadUrl("javascript:var v = document.querySelector('video'); if (v != null) v.play();");
	}

	void pause() {
		Log.i("Pause call by ", caller());
		loadUrl("javascript:var v = document.querySelector('video'); " +
				"if (v != null) { window.__fermataCall = 'pause'; try { v.pause(); } finally { window.__fermataCall = null; } }");
	}

	void stop() {
		Log.i("Stop call by ", caller());
		loadUrl("javascript:var v = document.querySelector('video');\n" +
				"if (v != null) { v.currentTime = 0; window.__fermataCall = 'stop'; " +
				"try { v.pause(); } finally { window.__fermataCall = null; } }");
	}

	private static String caller() {
		StringBuilder sb = new StringBuilder();
		StackTraceElement[] st = new Throwable().getStackTrace();
		for (int i = 2, n = 0; (i < st.length) && (n < 5); i++) {
			String c = st[i].getClassName();
			if (!c.startsWith("me.aap.fermata")) continue;
			if (n++ > 0) sb.append(" < ");
			sb.append(c.substring(c.lastIndexOf('.') + 1)).append('.').append(st[i].getMethodName());
		}
		return sb.toString();
	}

	void prev() {
		String url = String.valueOf(getUrl());
		String id = videoId(url);
		boolean[] done = {false};
		Runnable fallback = () -> {
			if (done[0]) return;
			done[0] = true;
			prevNext(false);
		};
		postDelayed(fallback, 1000);
		evaluateJavascript("(function(){var v=document.querySelector('video');" +
				"return (document.querySelector('.ad-showing')?'ad':'-')+';'+(v?v.currentTime:-1);})()", r -> {
			if (done[0]) return;
			done[0] = true;
			removeCallbacks(fallback);
			double pos = -1;
			boolean ad = false;
			try {
				String[] f = new JSONTokener(r).nextValue().toString().split(";");
				ad = "ad".equals(f[0]);
				pos = Double.parseDouble(f[1]);
			} catch (Exception ignore) {
			}
			if (!ad && (pos > 3)) {
				setPosition(0);
				return;
			}
			prevNext(false);
			if (ad || (pos < 0)) return;
			postDelayed(() -> {
				String u = String.valueOf(getUrl());
				if (u.equals(url) && id.equals(videoId(u))) setPosition(0);
			}, 1200);
		});
	}

	void next() {
		prevNext(true);
	}

	private void prevNext(boolean next) {
		evaluateJavascript("""
				(function() {
				  const p = document.querySelector('#movie_player') || document.querySelector('.html5-video-player');
				  const fn = '%s';
				  if (!p || (typeof p[fn] !== 'function')) return false;
				  p[fn]();
				  return true;
				})();
				""".formatted(next ? "nextVideo" : "previousVideo"), r -> {
			if ("true".equals(r)) return;
			FermataChromeClient chrome = getWebChromeClient();
			if (chrome == null) return;
			chrome.exitFullScreen().thenRun(() -> evaluateJavascript("""
					setTimeout(() => {
					  const buttons = document.querySelectorAll('button.player-middle-controls-prev-next-button');
					  if (buttons.length > %1$d) buttons[%1$d].click();
					}, 600);
					""".formatted(next ? 1 : 0), null));
		});
	}

	void getVideoInfo(java.util.function.Consumer<String[]> c) {
		evaluateJavascript("(function(){var p=document.getElementById('movie_player');" +
				"var d=(p&&p.getVideoData)?p.getVideoData():{};" +
				"var a=document.querySelector('a.slim-video-owner-icon');var i=a&&a.querySelector('img');" +
				"return JSON.stringify([d.title||'',d.author||'',a?(a.getAttribute('href')||''):''," +
				"i?(i.getAttribute('src')||''):'',d.video_id||'']);})()", r -> {
			String[] info = {"", "", "", "", ""};
			try {
				org.json.JSONArray a = new org.json.JSONArray((String) new JSONTokener(r).nextValue());
				for (int i = 0; i < 5; i++) info[i] = a.optString(i, "");
			} catch (Exception ignore) {
			}
			c.accept(info);
		});
	}

	void openChannel(String path) {
		if ((path == null) || !path.matches("/(@[^/?#\\s]{1,100}|channel/[A-Za-z0-9_-]{1,64})")) return;
		Log.i("Opening the video's channel");
		loadUrl(YoutubeFragment.DEFAULT_URL + path);
	}

	FutureSupplier<Long> getDuration() {
		return getMilliseconds("duration");
	}

	FutureSupplier<Long> getPosition() {
		return getMilliseconds("currentTime");
	}

	FutureSupplier<String> getVideoQualities() {
		Promise<String> p = js.getResultPromise();
		loadUrl("javascript:\n" +
				"function getVideoQualities(attempt) {\n" +
				"  var player = document.querySelector('#movie_player')" +
				"            || document.querySelector('ytm-player');\n" +
				"  if (player && player.getAvailableQualityLevels) {\n" +
				"    var levels = player.getAvailableQualityLevels();\n" +
				"    var current = player.getPlaybackQuality ? player.getPlaybackQuality() : '';\n" +
				"    if (levels && levels.length > 0) {\n" +
				"      var result = '';\n" +
				"      for (var i = 0; i < levels.length; i++) {\n" +
				"        if (i != 0) result += ';';\n" +
				"        if (levels[i] === current) result += '*';\n" +
				"        result += levels[i];\n" +
				"      }\n" +
				"      " + JS_EVENT + '(' + JS_VIDEO_QUALITIES + ", result);\n" +
				"      return;\n" +
				"    }\n" +
				"  }\n" +
				"  if (attempt < 20) setTimeout(getVideoQualities, 200, attempt + 1);\n" +
				"  else " + JS_EVENT + '(' + JS_VIDEO_QUALITIES + ", null);\n" +
				"}\n" +
				"getVideoQualities(0);");
		return p;
	}

	void setVideoQuality(int idx) {
		loadUrl("javascript:\n" +
				"function setVideoQuality(idx, attempt) {\n" +
				"  var player = document.querySelector('#movie_player')" +
				"            || document.querySelector('ytm-player');\n" +
				"  if (player && player.getAvailableQualityLevels) {\n" +
				"    var levels = player.getAvailableQualityLevels();\n" +
				"    if (levels && idx < levels.length) {\n" +
				"      var q = levels[idx];\n" +
				"      if (player.setPlaybackQualityRange) player.setPlaybackQualityRange(q, q);\n" +
				"      else if (player.setPlaybackQuality) player.setPlaybackQuality(q);\n" +
				"      return;\n" +
				"    }\n" +
				"  }\n" +
				"  if (attempt < 20) setTimeout(setVideoQuality, 200, idx, attempt + 1);\n" +
				"}\n" +
				"setVideoQuality(" + idx + ", 0);");
	}

	void setHighestVideoQuality() {
		loadUrl("javascript:\n" +
				"(function() {\n" +
				CLEAR_HIGHEST_VIDEO_QUALITY_JS +
				"  clearFermataQ();\n" +
				"  var state = window.__fermataQ = { player: null, handler: null, timeout: null, attempts: 0 };\n" +
				"  function getPlayer() {\n" +
				"    return document.querySelector('#movie_player') || document.querySelector('.html5-video-player');\n" +
				"  }\n" +
				"  function applyHighest(p) {\n" +
				"    if (!p || typeof p.getAvailableQualityLevels !== 'function') return false;\n" +
				"    var levels = p.getAvailableQualityLevels();\n" +
				"    if (!levels || levels.length === 0) return false;\n" +
				"    var best = null;\n" +
				"    for (var i = 0; i < levels.length; i++) {\n" +
				"      if (levels[i] !== 'auto') { best = levels[i]; break; }\n" +
				"    }\n" +
				"    if (!best) return false;\n" +
				"    if (p.getPlaybackQuality && p.getPlaybackQuality() === best) return true;\n" +
				"    if (typeof p.setPlaybackQualityRange === 'function') p.setPlaybackQualityRange(best, best);\n" +
				"    else if (typeof p.setPlaybackQuality === 'function') p.setPlaybackQuality(best);\n" +
				"    else return false;\n" +
				"    return true;\n" +
				"  }\n" +
				"  function install() {\n" +
				"    var p = getPlayer();\n" +
				"    if (!p || typeof p.addEventListener !== 'function') {\n" +
				"      if (++state.attempts < 50) state.timeout = setTimeout(install, 200);\n" +
				"      return;\n" +
				"    }\n" +
				"    state.player = p;\n" +
				"    state.handler = function(s) {\n" +
				"      if ((s === 1) || (s === 3)) applyHighest(getPlayer() || p);\n" +
				"    };\n" +
				"    p.addEventListener('onStateChange', state.handler);\n" +
				"    applyHighest(p);\n" +
				"  }\n" +
				"  install();\n" +
				"})();");
	}

	void clearHighestVideoQuality() {
		loadUrl("javascript:\n" +
				"(function() {\n" +
				CLEAR_HIGHEST_VIDEO_QUALITY_JS +
				"  clearFermataQ();\n" +
				"})();");
	}

	private FutureSupplier<Long> getMilliseconds(String value) {
		Promise<Long> p = new Promise<>();
		evaluateJavascript(
				"(function(){var v = document.querySelector('video'); return (v != null) ? v." + value +
						" : 0})();",
				v -> {
					try {
						p.complete((long) (Double.parseDouble(v) * 1000));
					} catch (NumberFormatException ex) {
						Log.d(ex);
						p.complete(0L);
					}
				});
		return p;
	}

	void setPosition(long position) {
		double pos = position / 1000f;
		loadUrl("javascript:var v = document.querySelector('video'); if (v != null) v.currentTime = " +
				pos + ";");
	}

	FutureSupplier<Float> getSpeed() {
		Promise<Float> p = new Promise<>();
		evaluateJavascript(
				"(function(){var v = document.querySelector('video'); return (v != null) ? v" +
						".playbackRate" +
						" " +
						": 0})();",
				v -> {
					try {
						p.complete(Float.parseFloat(v));
					} catch (NumberFormatException ex) {
						Log.d(ex);
						p.complete(1f);
					}
				});
		return p;
	}

	void setSpeed(float speed) {
		loadUrl("javascript:var v = document.querySelector('video'); if (v != null) v.playbackRate =" +
				" " +
				speed + ";");
	}

	FutureSupplier<String> getVideoTitle() {
		Promise<String> p = new Promise<>();
		evaluateJavascript("""
				(function() {
				  var v = document.querySelector('video');
				  var p = v && v.closest('#movie_player');
				  var d = p && p.getVideoData && p.getVideoData();
				  return (d && d.title) || document.title;
				})()""", json -> {
			if (json == null) {
				p.complete(null);
				return;
			}
			// The result is a quoted and escaped JSON string
			try {
				Object v = new JSONTokener(json).nextValue();
				p.complete((v instanceof String) ? (String) v : null);
			} catch (JSONException ex) {
				p.complete(json);
			}
		});
		return p;
	}

	FutureSupplier<String> getVideoAuthor() {
		Promise<String> p = new Promise<>();
		evaluateJavascript("""
				(function() {
				  var v = document.querySelector('video');
				  var p = v && v.closest('#movie_player');
				  var d = p && p.getVideoData && p.getVideoData();
				  return (d && d.author) || null;
				})()""", json -> {
			if (json == null) {
				p.complete(null);
				return;
			}
			try {
				Object v = new JSONTokener(json).nextValue();
				p.complete((v instanceof String) ? (String) v : null);
			} catch (JSONException ex) {
				p.complete(null);
			}
		});
		return p;
	}

	FutureSupplier<String> getVideoId() {
		Promise<String> p = new Promise<>();
		evaluateJavascript("""
				(function() {
				  var v = document.querySelector('video');
				  var p = v && v.closest('#movie_player');
				  var d = p && p.getVideoData && p.getVideoData();
				  if (d && d.video_id) return d.video_id;
				  var q = new URL(location.href).searchParams.get('v');
				  if (q) return q;
				  var s = location.pathname.match(/^\\/shorts\\/([^\\/?#]+)/);
				  return s ? s[1] : null;
				})()""", json -> {
			if (json == null) {
				p.complete(null);
				return;
			}
			try {
				Object v = new JSONTokener(json).nextValue();
				p.complete((v instanceof String) ? (String) v : null);
			} catch (JSONException ex) {
				p.complete(null);
			}
		});
		return p;
	}

	FutureSupplier<String> getCaptionTracks() {
		boolean pending = js.hasCaptionsRequest();
		Promise<String> p = js.getCaptionsResultPromise();
		if (pending) return p; // The page is already polling
		loadUrl("javascript:\n" +
				"function getCaptionTracks(attempt) {\n" +
				"  var v = document.querySelector('video');\n" +
				"  if (v && v.textTracks && v.textTracks.length > 0) {\n" +
				"    var tt = v.textTracks;\n" +
				"    var result = '';\n" +
				"    for (var i = 0; i < tt.length; i++) {\n" +
				"      if (i != 0) result += ';';\n" +
				"      if (tt[i].mode === 'showing') result += '*';\n" +
				"      result += tt[i].label || tt[i].language || ('Track ' + i);\n" +
				"    }\n" +
				"    " + JS_EVENT + '(' + JS_CAPTIONS + ", result);\n" +
				"    return;\n" +
				"  }\n" +
				"  var player = document.querySelector('#movie_player')" +
				"            || document.querySelector('ytm-player');\n" +
				"  if (player && player.getOption) {\n" +
				"    var tracks = player.getOption('captions', 'tracklist');\n" +
				"    var current = player.getOption('captions', 'track');\n" +
				"    if (tracks && tracks.length > 0) {\n" +
				"      var result = '';\n" +
				"      for (var i = 0; i < tracks.length; i++) {\n" +
				"        if (i != 0) result += ';';\n" +
				"        var isActive = current && current.languageCode === tracks[i].languageCode;\n" +
				"        if (isActive) result += '*';\n" +
				"        result += tracks[i].displayName || tracks[i].languageName || tracks[i].languageCode;\n" +
				"      }\n" +
				"      " + JS_EVENT + '(' + JS_CAPTIONS + ", result);\n" +
				"      return;\n" +
				"    }\n" +
				"  }\n" +
				"  if (attempt < 10) setTimeout(getCaptionTracks, 200, attempt + 1);\n" +
				"  else " + JS_EVENT + '(' + JS_CAPTIONS + ", null);\n" +
				"}\n" +
				"getCaptionTracks(0);");
		return p;
	}

	void setCaptionTrack(int idx) {
		loadUrl("javascript:\n" +
				"var player = document.querySelector('#movie_player')" +
				"          || document.querySelector('ytm-player');\n" +
				"if (player && player.getOption && player.setOption) {\n" +
				"  var tracks = player.getOption('captions', 'tracklist');\n" +
				"  if (tracks && " + idx + " < tracks.length) {\n" +
				"    player.setOption('captions', 'track', tracks[" + idx + "]);\n" +
				"    if (!player.isSubtitlesOn || !player.isSubtitlesOn()) player.toggleSubtitles();\n" +
				"  }\n" +
				"}\n" +
				"document.querySelectorAll('.ytp-caption-window-container, .caption-window')" +
				".forEach(function(e) { e.style.display = ''; });\n" +
				"var v = document.querySelector('video');\n" +
				"if (v && v.textTracks && v.textTracks.length > 0) {\n" +
				"  for (var i = 0; i < v.textTracks.length; i++) v.textTracks[i].mode = 'disabled';\n" +
				"  if (" + idx + " < v.textTracks.length) v.textTracks[" + idx + "].mode = 'showing';\n" +
				"}");
	}

	// YouTube may switch captions on by itself
	void applyCaptionPref() {
		if (getAddon().captionsOn()) return;
		disableCaptions();
		removeCallbacks(disableCaptionsLater);
		postDelayed(disableCaptionsLater, 2000);
	}

	private final Runnable disableCaptionsLater = () -> {
		if (!getAddon().captionsOn()) disableCaptions();
	};

	boolean toggleCaptions() {
		boolean on = !getAddon().captionsOn();
		getAddon().setCaptionsOn(on);
		if (on) {
			removeCallbacks(disableCaptionsLater);
			loadUrl("javascript:var p = document.querySelector('#movie_player') || " +
					"document.querySelector('ytm-player');\n" +
					"if (p && p.loadModule) p.loadModule('captions');\n" +
					"document.querySelectorAll('.ytp-caption-window-container, .caption-window')" +
					".forEach(function(e) { e.style.display = ''; });\n" +
					"function enableCc(n) {\n" +
					"  var t = p && p.getOption && p.getOption('captions', 'tracklist');\n" +
					"  if (t && t.length > 0) {\n" +
					"    p.setOption('captions', 'track', t[0]);\n" +
					"    if (p.isSubtitlesOn && !p.isSubtitlesOn() && p.toggleSubtitles) p.toggleSubtitles();\n" +
					"  } else if (n < 10) setTimeout(enableCc, 200, n + 1);\n" +
					"  else if (p && p.isSubtitlesOn && !p.isSubtitlesOn() && p.toggleSubtitles) p.toggleSubtitles();\n" +
					"}\n" +
					"enableCc(0);");
		} else {
			disableCaptions();
		}
		return on;
	}

	void disableCaptions() {
		loadUrl("javascript:\n" +
				"var player = document.querySelector('#movie_player')" +
				"          || document.querySelector('ytm-player');\n" +
				"if (player) {\n" +
				"  if (player.isSubtitlesOn && player.isSubtitlesOn()) player.toggleSubtitles();\n" +
				"  if (player.setOption) player.setOption('captions', 'track', {});\n" +
				"  if (player.unloadModule) player.unloadModule('captions');\n" +
				"}\n" +
				"document.querySelectorAll('.ytp-caption-window-container, .caption-window')" +
				".forEach(function(e) { e.style.display = 'none'; });\n" +
				"var v = document.querySelector('video');\n" +
				"if (v && v.textTracks) {\n" +
				"  for (var i = 0; i < v.textTracks.length; i++) v.textTracks[i].mode = 'disabled';\n" +
				"}");
	}

	void setScale(YoutubeAddon.VideoScale scale) {
		getAddon().setScale(scale);
		String p = scale.prefName();
		loadUrl("javascript:" +
				"document.querySelectorAll('video')" +
				".forEach(v=> v.style.objectFit = '" + p + "');");
	}

	record Saved(Video video, String origin, int tries) {
	}

	private void writeRecord(String url, long pos, boolean playing, boolean clean, int tries, long restoreAt) {
		if (!isVideoUrl(url)) return;
		String origin = (originUrl == null) ? "" : originUrl;
		getAddon().getPreferenceStore().applyStringPref(RECORD, url + '\n' + pos + '\n' +
				System.currentTimeMillis() + '\n' + (playing ? 1 : 0) + '\n' + (clean ? 1 : 0) + '\n' + tries + '\n' +
				restoreAt + '\n' + origin);
	}

	void recordTick(@Nullable String data) {
		if ((data == null) || recordSuppressed) return;
		String[] a = data.split(";", 3);
		// A late tick of the previous video
		if ((a.length < 3) || !isVideoUrl(a[2]) || !videoId(a[2]).equals(videoId(String.valueOf(getUrl())))) return;

		try {
			long pos = Long.parseLong(a[0]);
			if (recordDue()) recordVideo(pos, !"0".equals(a[1]));
		} catch (NumberFormatException ex) {
			Log.d(ex);
		}
	}

	private boolean recordDue() {
		long now = SystemClock.elapsedRealtime();
		if (now - recordAt < RECORD_MIN_MS) return false;
		recordAt = now;
		return true;
	}

	void recordNow(boolean playing) {
		if (recordSuppressed || !recordDue()) return;
		int gen = recordGen;
		getPosition().onSuccess(pos -> {
			if (gen == recordGen) recordVideo(pos, playing);
		});
	}

	private final Runnable heartbeat = this::beat;
	private boolean beating;

	void startHeartbeat() {
		if (beating) return;
		beating = true;
		postDelayed(heartbeat, 30000);
	}

	void heartbeatNow() {
		removeCallbacks(heartbeat);
		beating = false;
		beat();
	}

	private void beat() {
		beating = false;
		boolean car = CrashLog.carConnected;
		boolean playing = (engine != null) && engine.isYoutubePlaying();
		if (!car && !playing) return;
		float d = getResources().getDisplayMetrics().density;
		Runtime rt = Runtime.getRuntime();
		Log.i("Heartbeat: uptime=", SystemClock.elapsedRealtime() / 1000 - android.os.Process.getStartElapsedRealtime() / 1000,
				"s, playing=", playing, ", car=", car, ", window=", (int) (getWidth() / d), 'x', (int) (getHeight() / d),
				"dp, heap=", (rt.totalMemory() - rt.freeMemory()) >> 20, "MB, drawFps=", drawRate(), ", displays=", displays, ", renderer=",
				(Build.VERSION.SDK_INT >= 29) ? (getWebViewRenderProcess() != null) : "n/a");
		if (playing) evaluateJavascript("window.__fermataAvStats ? window.__fermataAvStats() : null", r -> {
			if ((r != null) && !"null".equals(r)) Log.i("Heartbeat A/V: ", r);
		});
		startHeartbeat();
	}

	private int restoreTries;
	private long restoreAt;
	private String restoredId = "";

	private void recordVideo(long pos, boolean playing) {
		if (recordSuppressed || leavingVideo) return;
		String url = getUrl();
		if (!isVideoUrl(url) || (pos < 0)) return;
		long age = System.currentTimeMillis() - restoreAt;
		if ((restoreAt > 0) && ((age > RECORD_TRY_MS) || (age < 0) || !videoId(url).equals(restoredId))) restoreAt = 0;
		if (restoreAt == 0) restoreTries = 0;
		writeRecord(url, pos, playing, false, restoreTries, restoreAt);
	}

	void clearRecord() {
		recordGen++;
		recordSuppressed = true;
		getAddon().getPreferenceStore().removePref(RECORD);
	}

	void videoEnded() {
		removeCallbacks(clearEnded);
		postDelayed(clearEnded, 5000);
	}

	public void discardRecord() {
		clearRecord();
	}

	@Nullable
	static Saved readRecord(YoutubeAddon addon) {
		String r = addon.getPreferenceStore().getStringPref(RECORD);
		if ((r == null) || r.isEmpty()) return null;
		String[] a = r.split("\n", 8);
		if (a.length < 7) return null;

		try {
			String url = a[0];
			long pos = Long.parseLong(a[1]);
			long now = System.currentTimeMillis();
			long age = now - Long.parseLong(a[2]);
			boolean playing = "1".equals(a[3]);
			boolean clean = "1".equals(a[4]);
			int tries = Integer.parseInt(a[5]);
			long restoreAt = Long.parseLong(a[6]);
			if ((restoreAt > 0) && (now - restoreAt >= 0) && (now - restoreAt <= RECORD_TRY_MS)) tries++;
			if (!isVideoUrl(url) || (age < 0) || (age > RECORD_MAX_AGE) || (tries >= RECORD_MAX_TRIES)) return null;
			String origin = (a.length > 7) ? a[7] : "";
			boolean play = playing && !clean && (age <= RECORD_PLAY_AGE) && (tries < 1);
			Log.i("Restore record: tries=", tries, ", restoreAge=", (restoreAt > 0) ? (now - restoreAt) : -1,
					", age=", age, ", autoplay=", play);
			return new Saved(new Video(url, pos, play), origin, tries);
		} catch (NumberFormatException ex) {
			return null;
		}
	}

	void restore(Saved saved) {
		originUrl = saved.origin().isEmpty() ? null : saved.origin();
		restoreTries = saved.tries();
		restoreAt = System.currentTimeMillis();
		restoredId = videoId(saved.video().url());
		Log.i("Restoring video, tries=", saved.tries(), ", autoplay=", saved.video().playing());
		writeRecord(saved.video().url(), saved.video().position(), saved.video().playing(), false, saved.tries(),
				restoreAt);
		pendingReopen = saved.video();
		postDelayed(reopenPending, 10000);
		String o = saved.origin();
		loadUrl((o.isEmpty() || isVideoUrl(o) || !isYoutubeUri(Uri.parse(o))) ? YoutubeFragment.DEFAULT_URL : o);
	}

	private void reopenPending() {
		Video v = pendingReopen;
		pendingReopen = null;
		removeCallbacks(reopenPending);
		if (v != null) reopen(v);
	}
}
