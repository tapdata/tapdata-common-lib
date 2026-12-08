package io.tapdata.pdk.apis.functions.connector.source;

import io.tapdata.pdk.apis.context.TapConnectorContext;
import io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesRequest;
import io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesResult;
import io.tapdata.pdk.apis.functions.connector.TapConnectorFunction;

/** Optional, read-only probe for the same binding that will perform CDC. */
@FunctionalInterface
public interface CdcEventCapabilitiesFunction extends TapConnectorFunction {
    /**
     * Probe only the requested tables using the effective connector context and reader input.
     * The probe may read database configuration and metadata. It must not open CDC, consume
     * events, create or lease replication resources, write connector state, advance positions,
     * or acknowledge data. Use UNKNOWN for unproven capabilities. Do not include credentials,
     * raw offsets, row values, or database command output in the result or diagnostics.
     */
    CdcEventCapabilitiesResult probe(TapConnectorContext context, CdcEventCapabilitiesRequest request) throws Throwable;
}
