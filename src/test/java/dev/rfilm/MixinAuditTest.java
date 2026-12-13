package dev.rfilm;

import org.junit.jupiter.api.Test;
import org.spongepowered.asm.mixin.MixinEnvironment;

/// Applies every mixin of the mod (and its dependencies) to verify they all still match their targets.
class MixinAuditTest {
    @Test
    void auditMixins() {
        MixinEnvironment.getCurrentEnvironment().audit();
    }
}
