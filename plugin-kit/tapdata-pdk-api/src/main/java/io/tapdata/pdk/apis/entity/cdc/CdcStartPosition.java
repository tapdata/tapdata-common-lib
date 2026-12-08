package io.tapdata.pdk.apis.entity.cdc;

import java.util.Objects;

/** A CDC start with an optional connector-readable offset. Treat the offset as opaque and read-only. */
public final class CdcStartPosition {
    private final CdcStartPositionKind kind;
    private final Long timestampEpochMillis;
    private final Object readerOffset;

    public CdcStartPosition(CdcStartPositionKind kind, Long timestampEpochMillis, Object readerOffset) {
        this.kind = Objects.requireNonNull(kind, "kind");
        if ((kind == CdcStartPositionKind.TIMESTAMP) != (timestampEpochMillis != null)) {
            throw new IllegalArgumentException("timestampEpochMillis is required only for TIMESTAMP");
        }
        if (kind == CdcStartPositionKind.RESUME && readerOffset == null) {
            throw new IllegalArgumentException("readerOffset is required for RESUME");
        }
        this.timestampEpochMillis = timestampEpochMillis;
        this.readerOffset = readerOffset;
    }

    public CdcStartPositionKind getKind() {
        return kind;
    }

    public Long getTimestampEpochMillis() {
        return timestampEpochMillis;
    }

    /**
     * The actual offset supplied to the reader when known. A null value supplies no evidence about
     * the offset and does not authorize opening CDC to resolve it.
     */
    public Object getReaderOffset() {
        return readerOffset;
    }
}
