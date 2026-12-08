package io.tapdata.pdk.apis.entity.cdc;

/** Whether an effective CDC reader can emit events of the given kind. */
public enum CdcEventEmission {
    SUPPORTED,
    /** No image is applicable. The before value must be UNKNOWN. */
    UNSUPPORTED,
    /** Conditional image evidence does not establish emission. */
    UNKNOWN
}
