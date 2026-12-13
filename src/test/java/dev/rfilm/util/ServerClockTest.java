package dev.rfilm.util;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class ServerClockTest {
	@Test
	void standsStillWhilePaused() throws InterruptedException {
		ServerClock.setPaused(true);
		try {
			long a = ServerClock.nowMs();
			Thread.sleep(60);
			long b = ServerClock.nowMs();
			assertTrue(b - a <= 1, "clock advanced while paused by " + (b - a));
		} finally {
			ServerClock.setPaused(false);
		}
		assertFalse(ServerClock.isPaused());
		long c = ServerClock.nowMs();
		Thread.sleep(60);
		assertTrue(ServerClock.nowMs() - c >= 50, "clock did not resume");
	}
}
