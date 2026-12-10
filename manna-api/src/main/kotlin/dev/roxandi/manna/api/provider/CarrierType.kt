package dev.roxandi.manna.api.provider

/**
 * A way for a drop to appear: how the carrier starts and moves before the loot is revealed
 * (R-CAR-02, R-CAR-03).
 *
 * The core registers `sky_fall` and `appear`; an addon may register another type and refer to it
 * from `carrier.type`. The carrier itself is drawn by the runtime, not by the type.
 */
public interface CarrierType
