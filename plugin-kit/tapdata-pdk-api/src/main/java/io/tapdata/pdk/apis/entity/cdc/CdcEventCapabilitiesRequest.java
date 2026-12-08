package io.tapdata.pdk.apis.entity.cdc;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** The effective input for the actual CDC reader. */
public final class CdcEventCapabilitiesRequest {
    public static final String STREAM_READ = "STREAM_READ";

    private final List<String> tableIds;
    private final String readVariant;
    private final CdcStartPosition startPosition;
    private final Map<String, Object> readOptions;

    public CdcEventCapabilitiesRequest(List<String> tableIds, String readVariant,
                                       CdcStartPosition startPosition, Map<String, Object> readOptions) {
        List<String> tables = new ArrayList<>(Objects.requireNonNull(tableIds, "tableIds"));
        if (tables.isEmpty() || tables.contains(null) || new HashSet<>(tables).size() != tables.size()) {
            throw new IllegalArgumentException("tableIds must contain one or more unique table IDs");
        }
        this.tableIds = Collections.unmodifiableList(tables);
        this.readVariant = Objects.requireNonNull(readVariant, "readVariant");
        this.startPosition = Objects.requireNonNull(startPosition, "startPosition");
        this.readOptions = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(readOptions, "readOptions")));
    }

    /** Opaque, case-sensitive table identifiers as supplied to the reader. */
    public List<String> getTableIds() {
        return tableIds;
    }

    /** An unrecognized variant gives UNKNOWN capabilities. */
    public String getReadVariant() {
        return readVariant;
    }

    public CdcStartPosition getStartPosition() {
        return startPosition;
    }

    /**
     * The effective reader options, including the positive Integer batchSize and optional Long
     * cutoffEpochMillis when applicable. The cutoff describes host delivery and does not ask the
     * probe to filter events. Treat option values as read-only. If an option's effect cannot be
     * established, report UNKNOWN for the affected capability.
     */
    public Map<String, Object> getReadOptions() {
        return readOptions;
    }
}
