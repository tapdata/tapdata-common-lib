package io.tapdata.pdk.apis.entity.cdc;

/**
 * Evidence for one event kind. Both enums are required. If emission is UNSUPPORTED, the only
 * applicable before value is UNKNOWN. An invalid entry gives the host no evidence for this event.
 */
public final class CdcEventCapability {
    private final CdcEventEmission emission;
    private final CdcBeforeImage before;

    public CdcEventCapability(CdcEventEmission emission, CdcBeforeImage before) {
        this.emission = emission;
        this.before = before;
    }

    public CdcEventEmission getEmission() {
        return emission;
    }

    public CdcBeforeImage getBefore() {
        return before;
    }
}
