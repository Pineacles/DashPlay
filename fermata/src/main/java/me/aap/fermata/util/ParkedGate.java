package me.aap.fermata.util;

import java.util.concurrent.CopyOnWriteArrayList;

public final class ParkedGate {
	public static final long PARKED_MS = 3000;
	private static final long MOVING = -1;
	private static final CopyOnWriteArrayList<Runnable> listeners = new CopyOnWriteArrayList<>();
	private static volatile ParkedGate current = new ParkedGate();
	private long parkedSince = MOVING;

	public static ParkedGate current() {
		return current;
	}

	public static void setCurrent(ParkedGate g) {
		current = g;
		changed();
	}

	public static void addListener(Runnable l) {
		listeners.add(l);
	}

	public static void removeListener(Runnable l) {
		listeners.remove(l);
	}

	// Any restriction bit means moving
	public void status(int status, long now) {
		synchronized (this) {
			if (status != 0) parkedSince = MOVING;
			else if (parkedSince == MOVING) parkedSince = now;
		}
		changed();
	}

	public void unknown() {
		synchronized (this) {
			parkedSince = MOVING;
		}
		changed();
	}

	public boolean isParked(long now) {
		return remaining(now) == 0;
	}

	public synchronized long remaining(long now) {
		if (parkedSince == MOVING) return -1;
		return Math.max(0, PARKED_MS - (now - parkedSince));
	}

	private static void changed() {
		for (Runnable l : listeners) l.run();
	}
}
