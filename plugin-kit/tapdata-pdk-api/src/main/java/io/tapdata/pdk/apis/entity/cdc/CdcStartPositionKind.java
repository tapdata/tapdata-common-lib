package io.tapdata.pdk.apis.entity.cdc;

/** Start semantics of the actual reader. */
public enum CdcStartPositionKind {
    LATEST,
    EARLIEST,
    TIMESTAMP,
    RESUME,
    SNAPSHOT_BOUNDARY
}
