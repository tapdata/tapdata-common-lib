package io.tapdata.pdk.apis.entity.cdc;

/**
 * Evidence for one event kind. Both enums are required. If emission is UNSUPPORTED, the only
 * applicable before value is UNKNOWN. Invalid values become UNKNOWN for this event, leaving
 * any evidence for other events intact.
 */
public final class CdcEventCapability {
    private final CdcEventEmission emission;
    private final CdcBeforeImage before;

    public CdcEventCapability(CdcEventEmission emission, CdcBeforeImage before) {
        boolean invalid = emission == null || before == null
                || (emission == CdcEventEmission.UNSUPPORTED && before != CdcBeforeImage.UNKNOWN);
        this.emission = invalid ? CdcEventEmission.UNKNOWN : emission;
        this.before = invalid ? CdcBeforeImage.UNKNOWN : before;
    }

    public CdcEventEmission getEmission() {
        return emission;
    }

    public CdcBeforeImage getBefore() {
        return before;
    }
}
