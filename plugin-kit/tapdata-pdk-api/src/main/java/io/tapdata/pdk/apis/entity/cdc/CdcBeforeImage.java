package io.tapdata.pdk.apis.entity.cdc;

/** Old-row coverage for events emitted by the effective reader and start range. */
public enum CdcBeforeImage {
    /** The complete logical old row is available, including genuinely sparse documents. */
    FULL,
    /** The old row is incomplete, with no guarantee about particular columns. */
    PARTIAL,
    /** Applicable events have no actual old row. This includes a proven empty placeholder. */
    NONE,
    /** Old-row coverage cannot be established. */
    UNKNOWN
}
