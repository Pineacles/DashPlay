package me.aap.fermata.addon.web.yt;

import android.graphics.Bitmap;
import android.graphics.BitmapShader;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.LinearGradient;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.RectF;
import android.graphics.Shader;

import androidx.core.graphics.ColorUtils;

final class YoutubeArt {
	static final int W = 1280;
	static final int H = 960;
	private static final int FALLBACK_TINT = 0xFF4E7BC4;

	private YoutubeArt() {
	}

	static Bitmap compose(Bitmap thumb) {
		int tint = tint(thumb);
		Bitmap out = Bitmap.createBitmap(W, H, Bitmap.Config.ARGB_8888);
		Canvas c = new Canvas(out);
		Paint p = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
		p.setDither(true);

		c.drawColor(shade(tint, 0.035f, 0.5f));

		p.setShader(new RadialGradient(0.5f * W, 0.314f * H, 0.547f * W,
				ColorUtils.setAlphaComponent(tint, 0x59), ColorUtils.setAlphaComponent(tint, 0),
				Shader.TileMode.CLAMP));
		c.drawRect(0, 0, W, H, p);
		p.setShader(null);

		int sw = Math.round(0.42f * W);
		int sh = Math.round(0.315f * H);
		float sx = (W - sw) / 2f;
		float sy = 0.156f * H;
		Bitmap screen = Bitmap.createScaledBitmap(thumb, sw, sh, true);

		Bitmap g1 = Bitmap.createScaledBitmap(screen, 40, 23, true);
		Bitmap g2 = Bitmap.createScaledBitmap(g1, 10, 6, true);
		float gw = 0.63f * W;
		float gh = 0.473f * H;
		float gcx = W / 2f;
		float gcy = sy + sh / 2f;
		p.setAlpha(Math.round(0.75f * 255));
		c.drawBitmap(g2, null, new RectF(gcx - gw / 2, gcy - gh / 2, gcx + gw / 2, gcy + gh / 2), p);
		p.setAlpha(255);
		recycle(g2, screen);
		recycle(g1, screen);

		Bitmap r1 = Bitmap.createScaledBitmap(screen, sw / 4, sh / 4, true);
		float rTop = sy + sh + 0.019f * H;
		RectF rr = new RectF(sx, rTop, sx + sw, rTop + sh);
		int layer = c.saveLayer(rr, null);
		c.save();
		c.scale(1, -1, 0, rTop + sh / 2f);
		p.setAlpha(Math.round(0.32f * 255));
		c.drawBitmap(r1, null, rr, p);
		p.setAlpha(255);
		c.restore();
		Paint fade = new Paint();
		fade.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_IN));
		fade.setShader(new LinearGradient(0, rTop, 0, rTop + sh,
				new int[]{Color.BLACK, Color.TRANSPARENT, Color.TRANSPARENT},
				new float[]{0f, 0.7f, 1f}, Shader.TileMode.CLAMP));
		c.drawRect(rr, fade);
		c.restoreToCount(layer);
		recycle(r1, screen);

		BitmapShader bs = new BitmapShader(screen, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP);
		Matrix m = new Matrix();
		m.setTranslate(sx, sy);
		bs.setLocalMatrix(m);
		p.setShader(bs);
		float cr = 0.005f * W;
		c.drawRoundRect(new RectF(sx, sy, sx + sw, sy + sh), cr, cr, p);
		p.setShader(null);
		recycle(screen, thumb);

		p.setColor(Color.BLACK);
		p.setAlpha(Math.round(0.9f * 255));
		seats(c, p, 0.833f * H, 0.117f * W, 0.135f * H, 0.041f * W, 0.137f * W, -0.031f * W);
		p.setAlpha(255);
		seats(c, p, 0.896f * H, 0.133f * W, 0.146f * H, 0.047f * W, 0.152f * W, -0.098f * W);
		return out;
	}

	private static void seats(Canvas c, Paint p, float top, float w, float h, float r, float step,
														float x0) {
		for (float x = x0; x < W; x += step) c.drawRoundRect(x, top, x + w, top + h, r, r, p);
	}

	private static int tint(Bitmap thumb) {
		Bitmap s = Bitmap.createScaledBitmap(thumb, 8, 8, true);
		int[] px = new int[64];
		s.getPixels(px, 0, 8, 0, 0, 8, 8);
		recycle(s, thumb);
		long r = 0, g = 0, b = 0;
		for (int v : px) {
			r += Color.red(v);
			g += Color.green(v);
			b += Color.blue(v);
		}
		float[] hsv = new float[3];
		Color.RGBToHSV((int) (r / 64), (int) (g / 64), (int) (b / 64), hsv);
		if (hsv[1] < 0.08f) return FALLBACK_TINT; // grey picture: no usable hue
		hsv[1] = Math.min(1f, hsv[1] * 1.6f);
		hsv[2] = Math.max(hsv[2], 0.6f);
		return Color.HSVToColor(hsv);
	}

	private static int shade(int color, float l, float s) {
		float[] hsl = new float[3];
		ColorUtils.colorToHSL(color, hsl);
		hsl[1] = s;
		hsl[2] = l;
		return ColorUtils.HSLToColor(hsl);
	}

	private static void recycle(Bitmap b, Bitmap keep) {
		if ((b != keep) && !b.isRecycled()) b.recycle();
	}
}
