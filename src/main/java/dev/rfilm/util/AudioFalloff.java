package dev.rfilm.util;

/// Distance attenuation of screen audio: full volume at the source, completely silent at `range`.
public final class AudioFalloff {
    private AudioFalloff() {
    }

    public static float gain(double distance, double range) {
        if (range <= 0 || distance >= range) {
            return 0.0F;
        }
        double t = 1.0 - Math.max(0.0, distance) / range;
        return (float) (t * t);
    }
}
