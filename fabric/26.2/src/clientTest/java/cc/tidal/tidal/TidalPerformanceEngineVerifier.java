/*
 * tidal — proprietary source-viewing license
 * maintained by graphine studios
 * see LICENSE and CREDITS.md for licensing and attribution.
 *
 * provided here for inspection only.
 * this notice does not claim ownership of other contributors' material.
 * no general permission is granted by graphine studios to reuse, copy,
 * modify, redistribute or create derivative works from this file.
 */

package cc.tidal.tidal;

import net.minecraft.client.CloudStatus;
import net.minecraft.server.level.ParticleStatus;

public final class TidalPerformanceEngineVerifier {
    private TidalPerformanceEngineVerifier() {}

    public static void main(String[] args) {
        verifyBalancedLimits();
        verifyAlreadyLowSettingsAreNotIncreased();
    }

    private static void verifyBalancedLimits() {
        TidalPerformanceEngine.SettingsSnapshot original =
                new TidalPerformanceEngine.SettingsSnapshot(
                        16, 12, CloudStatus.FANCY, ParticleStatus.ALL, 6, true);
        TidalPerformanceEngine.SettingsSnapshot optimized =
                TidalPerformanceEngine.balancedSettings(original);

        require(optimized.renderDistance() == 8, "Render distance was not capped at 8");
        require(optimized.simulationDistance() == 6, "Simulation distance was not capped at 6");
        require(optimized.cloudStatus() == CloudStatus.OFF, "Clouds were not disabled");
        require(optimized.particles() == ParticleStatus.DECREASED,
                "Particles were not reduced to DECREASED");
        require(optimized.biomeBlendRadius() == 2, "Biome blend was not capped at 2");
        require(!optimized.entityShadows(), "Entity shadows were not disabled");
        require(original.renderDistance() == 16 && original.entityShadows(),
                "Creating the optimized settings mutated the original snapshot");
    }

    private static void verifyAlreadyLowSettingsAreNotIncreased() {
        TidalPerformanceEngine.SettingsSnapshot original =
                new TidalPerformanceEngine.SettingsSnapshot(
                        6, 4, CloudStatus.OFF, ParticleStatus.MINIMAL, 1, false);
        TidalPerformanceEngine.SettingsSnapshot optimized =
                TidalPerformanceEngine.balancedSettings(original);

        require(optimized.renderDistance() == 6, "Render distance was increased");
        require(optimized.simulationDistance() == 4, "Simulation distance was increased");
        require(optimized.particles() == ParticleStatus.MINIMAL,
                "Particle quality was increased");
        require(optimized.biomeBlendRadius() == 1, "Biome blend was increased");
    }

    private static void require(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
    }
}
