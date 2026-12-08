package io.tapdata.pdk.apis.entity.cdc;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/**
 * CDC evidence scoped to the tables and effective read in the request.
 *
 * <p>A table override replaces the entire default map for that table. A missing or invalid entry
 * in the selected map is UNKNOWN for that event and does not fall back to the default. Each
 * nonempty default and each explicit override should contain UPDATE and DELETE in v1.
 * An explicit null table override is treated as empty evidence. The host ignores other event
 * keys and tables outside the request.
 */
public final class CdcEventCapabilitiesResult {
    public static final int SCHEMA_VERSION = 1;
    public static final String UPDATE = "UPDATE";
    public static final String DELETE = "DELETE";

    private final int schemaVersion;
    private final Map<String, CdcEventCapability> defaultCapabilities;
    private final Map<String, Map<String, CdcEventCapability>> tableOverrides;

    public CdcEventCapabilitiesResult(int schemaVersion, Map<String, CdcEventCapability> defaultCapabilities,
                                      Map<String, Map<String, CdcEventCapability>> tableOverrides) {
        this.schemaVersion = schemaVersion;
        this.defaultCapabilities = Collections.unmodifiableMap(
                new LinkedHashMap<>(Objects.requireNonNull(defaultCapabilities, "defaultCapabilities")));
        Map<String, Map<String, CdcEventCapability>> overrides = new LinkedHashMap<>();
        Objects.requireNonNull(tableOverrides, "tableOverrides").forEach((table, events) ->
                overrides.put(table, events == null ? Collections.emptyMap()
                        : Collections.unmodifiableMap(new LinkedHashMap<>(events))));
        this.tableOverrides = Collections.unmodifiableMap(overrides);
    }

    /** An unrecognized schema version gives no usable evidence for the request. */
    public int getSchemaVersion() {
        return schemaVersion;
    }

    public Map<String, CdcEventCapability> getDefaultCapabilities() {
        return defaultCapabilities;
    }

    public Map<String, Map<String, CdcEventCapability>> getTableOverrides() {
        return tableOverrides;
    }
}
