package io.tapdata.contracts;

import io.tapdata.pdk.apis.context.TapConnectorContext;
import io.tapdata.pdk.apis.entity.cdc.CdcBeforeImage;
import io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesRequest;
import io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesResult;
import io.tapdata.pdk.apis.entity.cdc.CdcEventCapability;
import io.tapdata.pdk.apis.entity.cdc.CdcEventEmission;
import io.tapdata.pdk.apis.entity.cdc.CdcStartPosition;
import io.tapdata.pdk.apis.entity.cdc.CdcStartPositionKind;
import io.tapdata.pdk.apis.functions.ConnectorFunctions;
import io.tapdata.pdk.apis.functions.connector.source.StreamReadFunction;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.Map;

import static io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesRequest.STREAM_READ;
import static io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesResult.DELETE;
import static io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesResult.SCHEMA_VERSION;
import static io.tapdata.pdk.apis.entity.cdc.CdcEventCapabilitiesResult.UPDATE;
import static io.tapdata.pdk.apis.entity.cdc.CdcStartPositionKind.EARLIEST;
import static io.tapdata.pdk.apis.entity.cdc.CdcStartPositionKind.LATEST;
import static io.tapdata.pdk.apis.entity.cdc.CdcStartPositionKind.RESUME;
import static io.tapdata.pdk.apis.entity.cdc.CdcStartPositionKind.SNAPSHOT_BOUNDARY;
import static io.tapdata.pdk.apis.entity.cdc.CdcStartPositionKind.TIMESTAMP;
import static org.junit.jupiter.api.Assertions.*;

class CdcEventCapabilitiesContractTest {
    @Test
    void optionalRegistrationPreservesTheExistingStreamRead() throws Throwable {
        StreamReadFunction stream = (context, tables, offset, batch, consumer) ->
                fail("registering or calling the probe must not open the stream");
        ConnectorFunctions functions = new ConnectorFunctions().supportStreamRead(stream);
        assertNull(functions.getCdcEventCapabilitiesFunction());
        assertSame(stream, functions.getStreamReadFunction());

        TapConnectorContext context = new TapConnectorContext(null, null, null, null);
        Object offset = new Object();
        Map<String, Object> options = new HashMap<>();
        options.put("batchSize", 128);
        options.put("cutoffEpochMillis", 500L);
        CdcEventCapabilitiesRequest request = new CdcEventCapabilitiesRequest(
                Arrays.asList("Orders", "orders"), STREAM_READ, new CdcStartPosition(RESUME, null, offset), options);
        CdcEventCapabilitiesResult unknown = new CdcEventCapabilitiesResult(
                SCHEMA_VERSION, Collections.emptyMap(), Collections.emptyMap());

        assertSame(functions, functions.supportCdcEventCapabilities((actualContext, actualRequest) -> {
            assertSame(context, actualContext);
            assertEquals(Arrays.asList("Orders", "orders"), actualRequest.getTableIds());
            assertEquals(STREAM_READ, actualRequest.getReadVariant());
            assertSame(offset, actualRequest.getStartPosition().getReaderOffset());
            assertEquals(128, actualRequest.getReadOptions().get("batchSize"));
            assertEquals(500L, actualRequest.getReadOptions().get("cutoffEpochMillis"));
            return unknown;
        }));
        assertSame(unknown, functions.getCdcEventCapabilitiesFunction().probe(context, request));
        assertSame(stream, functions.getStreamReadFunction());
    }

    @Test
    void startKindsKeepEarliestExplicitZeroAndOpaqueResumeDistinct() {
        Object offset = new Object();
        assertArrayEquals(new CdcStartPositionKind[]{LATEST, EARLIEST, TIMESTAMP, RESUME, SNAPSHOT_BOUNDARY},
                CdcStartPositionKind.values());
        assertNull(new CdcStartPosition(LATEST, null, null).getTimestampEpochMillis());
        assertSame(offset, new CdcStartPosition(EARLIEST, null, offset).getReaderOffset());
        assertEquals(Long.valueOf(0), new CdcStartPosition(TIMESTAMP, 0L, null).getTimestampEpochMillis());
        assertNull(new CdcStartPosition(SNAPSHOT_BOUNDARY, null, null).getReaderOffset());
        assertThrows(IllegalArgumentException.class, () -> new CdcStartPosition(TIMESTAMP, null, null));
        assertThrows(IllegalArgumentException.class, () -> new CdcStartPosition(EARLIEST, 0L, offset));
        assertThrows(IllegalArgumentException.class, () -> new CdcStartPosition(RESUME, null, null));
    }

    @Test
    void tableOverridesRetainTheirOwnEventListAndUnknownValues() {
        CdcEventCapability full = new CdcEventCapability(CdcEventEmission.SUPPORTED, CdcBeforeImage.FULL);
        CdcEventCapability partial = new CdcEventCapability(CdcEventEmission.SUPPORTED, CdcBeforeImage.PARTIAL);
        CdcEventCapability none = new CdcEventCapability(CdcEventEmission.SUPPORTED, CdcBeforeImage.NONE);
        CdcEventCapability unsupported = new CdcEventCapability(CdcEventEmission.UNSUPPORTED, CdcBeforeImage.UNKNOWN);
        Map<String, CdcEventCapability> defaults = new HashMap<>();
        defaults.put(UPDATE, full);
        defaults.put(DELETE, partial);
        Map<String, CdcEventCapability> archive = new HashMap<>();
        archive.put(UPDATE, unsupported);
        archive.put(DELETE, none);
        Map<String, Map<String, CdcEventCapability>> overrides = new HashMap<>();
        overrides.put("orders_archive", archive);
        overrides.put("incomplete", Collections.singletonMap(UPDATE,
                new CdcEventCapability(CdcEventEmission.UNKNOWN, CdcBeforeImage.UNKNOWN)));

        CdcEventCapabilitiesResult result = new CdcEventCapabilitiesResult(SCHEMA_VERSION, defaults, overrides);
        archive.clear();
        assertEquals(1, result.getSchemaVersion());
        assertEquals(CdcBeforeImage.FULL, result.getDefaultCapabilities().get(UPDATE).getBefore());
        assertEquals(CdcBeforeImage.PARTIAL, result.getDefaultCapabilities().get(DELETE).getBefore());
        Map<String, CdcEventCapability> selected = result.getTableOverrides().get("orders_archive");
        assertEquals(CdcEventEmission.UNSUPPORTED, selected.get(UPDATE).getEmission());
        assertEquals(CdcBeforeImage.UNKNOWN, selected.get(UPDATE).getBefore());
        assertEquals(CdcBeforeImage.NONE, selected.get(DELETE).getBefore());
        assertEquals(CdcEventEmission.UNKNOWN, result.getTableOverrides().get("incomplete").get(UPDATE).getEmission());
        assertFalse(result.getTableOverrides().get("incomplete").containsKey(DELETE));
    }
}
