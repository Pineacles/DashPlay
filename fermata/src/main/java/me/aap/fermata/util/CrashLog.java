package me.aap.fermata.util;

import android.app.ActivityManager;
import android.app.ApplicationExitInfo;
import android.content.Context;
import android.os.Build;


import java.io.File;
import java.io.FileOutputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.text.SimpleDateFormat;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import me.aap.fermata.BuildConfig;

public final class CrashLog {
	private static final String FILE = "crash.log";
	private static final String MARK = "=== crash ===";
	private static final int KEEP = 15;
	private static final int MAX_TRACE = 8192;
	public static volatile boolean carConnected;
	public static volatile boolean carMoving;
	public static volatile Runnable movingListener;

	public static void setCarMoving(boolean m) {
		if (carMoving == m) return;
		carMoving = m;
		Runnable l = movingListener;
		if (l != null) l.run();
	}
	public static volatile Runnable carListener;
	private static final java.util.List<Runnable> carChangeListeners =
			new java.util.concurrent.CopyOnWriteArrayList<>();

	public static void addCarChangeListener(Runnable l) {
		carChangeListeners.add(l);
	}

	public static void removeCarChangeListener(Runnable l) {
		carChangeListeners.remove(l);
	}

	public static void setCarConnected(boolean c) {
		boolean changed = (carConnected != c);
		carConnected = c;
		if (!c) setCarMoving(false);
		Runnable l = carListener;
		if (c && (l != null)) l.run();
		if (changed) for (Runnable r : carChangeListeners) r.run();
	}
	private static volatile boolean crashed;
	private static Thread.UncaughtExceptionHandler ours;

	private CrashLog() {
	}

	public static synchronized void install(Context ctx) {
		Thread.UncaughtExceptionHandler cur = Thread.getDefaultUncaughtExceptionHandler();
		if ((cur != null) && (cur == ours)) return;
		Context app = ctx.getApplicationContext();
		Thread.UncaughtExceptionHandler prev = cur;

		Thread.setDefaultUncaughtExceptionHandler(ours = (t, err) -> {
			try {
				write(app, t, err);
			} catch (Throwable ignore) {
			}

			if (prev != null) prev.uncaughtException(t, err);
		});
	}

	public static void logExitReasons(Context ctx) {
		if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return;

		try {
			Context app = ctx.getApplicationContext();
			var prefs = app.getSharedPreferences("crashlog", Context.MODE_PRIVATE);
			long last = prefs.getLong("exitTs", 0);
			var am = (ActivityManager) app.getSystemService(Context.ACTIVITY_SERVICE);
			List<ApplicationExitInfo> list = am.getHistoricalProcessExitReasons(app.getPackageName(), 0, 10);
			StringBuilder sb = new StringBuilder();
			long max = last;

			for (int i = list.size() - 1; i >= 0; i--) { // Oldest first
				ApplicationExitInfo e = list.get(i);
				if ((e.getTimestamp() <= last) || !app.getPackageName().equals(e.getProcessName())) continue;
				sb.append(MARK).append("\nexit: reason=").append(e.getReason()).append(' ')
						.append(reasonName(e.getReason())).append(", status=").append(e.getStatus())
						.append(", importance=").append(e.getImportance())
						.append(", description=").append(String.valueOf(e.getDescription()).replaceAll("\\w+://\\S+", "[url]"))
						.append(", time=").append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT)
								.format(new Date(e.getTimestamp())))
						.append(", pss=").append(e.getPss()).append(", rss=").append(e.getRss()).append('\n');
				max = Math.max(max, e.getTimestamp());
			}

			if (sb.length() > 0) append(app, sb.toString(), false);
			if (max > last) prefs.edit().putLong("exitTs", max).apply();
		} catch (Throwable ignore) {
		}
	}

	private static String reasonName(int r) {
		return switch (r) {
			case ApplicationExitInfo.REASON_EXIT_SELF -> "EXIT_SELF";
			case ApplicationExitInfo.REASON_SIGNALED -> "SIGNALED";
			case ApplicationExitInfo.REASON_LOW_MEMORY -> "LOW_MEMORY";
			case ApplicationExitInfo.REASON_CRASH -> "CRASH";
			case ApplicationExitInfo.REASON_CRASH_NATIVE -> "CRASH_NATIVE";
			case ApplicationExitInfo.REASON_ANR -> "ANR";
			case ApplicationExitInfo.REASON_INITIALIZATION_FAILURE -> "INITIALIZATION_FAILURE";
			case ApplicationExitInfo.REASON_PERMISSION_CHANGE -> "PERMISSION_CHANGE";
			case ApplicationExitInfo.REASON_EXCESSIVE_RESOURCE_USAGE -> "EXCESSIVE_RESOURCE_USAGE";
			case ApplicationExitInfo.REASON_USER_REQUESTED -> "USER_REQUESTED";
			case ApplicationExitInfo.REASON_USER_STOPPED -> "USER_STOPPED";
			case ApplicationExitInfo.REASON_DEPENDENCY_DIED -> "DEPENDENCY_DIED";
			case ApplicationExitInfo.REASON_OTHER -> "OTHER";
			default -> "UNKNOWN";
		};
	}

	public static void installShutdownHook(Context ctx) {
		Context app = ctx.getApplicationContext();
		Runtime.getRuntime().addShutdownHook(new Thread(() -> {
			try {
				StringBuilder sb = new StringBuilder(MARK).append("\ntime: ")
						.append(new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(new Date()))
						.append("\nshutdown hook, thread: ").append(Thread.currentThread().getName()).append('\n');
				StringBuilder tr = new StringBuilder();

				for (Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
					if (!"main".equals(e.getKey().getName())) continue;
					tr.append("main thread:\n");
					for (StackTraceElement el : e.getValue()) tr.append("\tat ").append(el).append('\n');
				}

				if (tr.length() > MAX_TRACE) tr.setLength(MAX_TRACE);
				if (!crashed) append(app, sb.append(tr).toString(), false);
			} catch (Throwable ignore) {
			}
		}, "crashlog-shutdown"));
	}

	private static void write(Context ctx, Thread t, Throwable err) throws Exception {
		StringWriter sw = new StringWriter();
		PrintWriter pw = new PrintWriter(sw);
		pw.println(MARK);
		pw.println("time: " + new SimpleDateFormat("yyyy-MM-dd HH:mm:ss Z", Locale.ROOT).format(new Date()));
		pw.println("version: " + BuildConfig.VERSION_NAME + " (" + BuildConfig.VERSION_CODE + ")");
		pw.println("thread: " + t.getName());
		StringWriter tw = new StringWriter();
		err.printStackTrace(new PrintWriter(tw));
		String trace = tw.toString().replaceAll("\\w+://\\S+", "[url]");
		if (trace.length() > MAX_TRACE) trace = trace.substring(0, MAX_TRACE) + "\n[cut]\n";
		pw.print(trace);
		pw.flush();
		crashed = true;
		append(ctx, sw.toString(), true);
	}

	private static synchronized void append(Context ctx, String entry, boolean sync) throws Exception {
		File dir = ctx.getExternalFilesDir(null);
		if (dir == null) dir = ctx.getFilesDir();
		File f = new File(dir, FILE);
		List<String> entries = new ArrayList<>();

		if (f.isFile()) {
			String old = new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8);
			for (String e : old.split(MARK + "\n")) {
				if (!e.trim().isEmpty()) entries.add(MARK + "\n" + e);
			}
		}

		entries.add(entry.endsWith("\n") ? entry : entry + '\n');
		while (entries.size() > KEEP) entries.remove(0);

		File tmp = new File(dir, FILE + ".tmp");

		try (FileOutputStream out = new FileOutputStream(tmp, false)) {
			for (String e : entries) out.write(e.getBytes(StandardCharsets.UTF_8));
			if (sync) out.getFD().sync();
		}

		Files.move(tmp.toPath(), f.toPath(), StandardCopyOption.REPLACE_EXISTING);
	}
}
