package me.aap.fermata.util;

import org.junit.Assert;
import org.junit.Test;

public class ParkedGateTest extends Assert {
	private final ParkedGate g = new ParkedGate();

	@Test
	public void unknownIsMoving() {
		assertFalse(g.isParked(0));
		assertFalse(g.isParked(Long.MAX_VALUE));
		assertEquals(-1, g.remaining(1000));
	}

	@Test
	public void parkedAfterDelay() {
		g.status(0, 0);
		assertEquals(3000, g.remaining(0));
		assertFalse(g.isParked(2999));
		assertTrue(g.isParked(3000));
	}

	@Test
	public void repeatedParkedStatusKeepsTheStart() {
		g.status(0, 1000);
		g.status(0, 3500);
		assertTrue(g.isParked(4000));
	}

	@Test
	public void anyRestrictionIsMovingAtOnce() {
		for (int s : new int[]{1, 2, 4, 8, 16, 31, 64, -1}) {
			g.unknown();
			g.status(0, 0);
			assertTrue(g.isParked(5000));
			g.status(s, 5000);
			assertFalse("status " + s, g.isParked(60000));
		}
	}

	@Test
	public void movingRestartsTheDelay() {
		g.status(0, 0);
		g.status(1, 2000);
		g.status(0, 2500);
		assertFalse(g.isParked(5499));
		assertTrue(g.isParked(5500));
	}

	@Test
	public void failureIsMoving() {
		g.status(0, 0);
		g.unknown();
		assertFalse(g.isParked(10000));
	}

	@Test
	public void staleGateDoesNotAffectTheCurrentOne() {
		ParkedGate n = new ParkedGate();
		ParkedGate.setCurrent(n);
		n.status(0, 0);
		g.unknown();
		g.status(31, 1);
		assertTrue(ParkedGate.current().isParked(3000));
	}

	@Test
	public void listenersAreTold() {
		int[] n = new int[1];
		Runnable l = () -> n[0]++;
		ParkedGate.addListener(l);
		g.status(0, 0);
		g.status(1, 1);
		g.unknown();
		ParkedGate.removeListener(l);
		g.unknown();
		assertEquals(3, n[0]);
	}
}
