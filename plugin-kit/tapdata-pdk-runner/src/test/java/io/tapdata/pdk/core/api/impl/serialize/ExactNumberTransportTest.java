package io.tapdata.pdk.core.api.impl.serialize;

import io.tapdata.entity.schema.value.TapNumberValue;
import io.tapdata.pdk.core.api.impl.JsonParserImpl;
import io.tapdata.entity.event.dml.TapInsertRecordEvent;
import io.tapdata.entity.codec.impl.FromTapNumberCodec;
import org.junit.jupiter.api.Test;
import java.math.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class ExactNumberTransportTest {
    private static final Number[] VALUES = {new BigDecimal("9007199254740993.00100"),
        new BigDecimal("1E+309"), new BigDecimal("1E-6176"),
        new BigInteger("999999999999999999999999999999999999"), 9007199254740993L, Long.MIN_VALUE};
    public static class Bean { public TapNumberValue number; }

    @Test void defaultJsonPreservesExactBeanPayload() {
        JsonParserImpl json = new JsonParserImpl();
        for (Number input : VALUES) {
            Bean bean = new Bean(); bean.number = TapNumberValue.ofNumber(input);
            Bean result = json.fromJson(json.toJson(bean), Bean.class);
            assertEquals(input, result.number.numberValue(), json.toJson(bean));
            assertEquals(input, json.fromJsonBytes(json.toJsonBytes(bean), Bean.class).number.numberValue());
            String number = "\"" + input.getClass().getSimpleName() + ":" + input + "\"";
            // The legacy lossy property must not erase the exact slot in either setter order.
            String value = Double.isFinite(input.doubleValue()) ? Double.toString(input.doubleValue()) : "null";
            for (String text : new String[]{"{\"value\":"+value+",\"exactValue\":"+number+"}",
                    "{\"exactValue\":"+number+",\"value\":"+value+"}"}) {
                assertEquals(input, json.fromJson(text, TapNumberValue.class).numberValue());
            }
        }
    }

    @Test void v2PreservesNestedInsertEventAndMetadata() {
        ObjectSerializableImplV2 wire = new ObjectSerializableImplV2();
        for (Number input : VALUES) {
            TapNumberValue value = TapNumberValue.ofNumber(input);
            value.setOriginType("decimal"); value.setOriginValue(input);
            value.setTapType((io.tapdata.entity.schema.type.TapNumber) value.createDefaultTapType());
            Map<String,Object> row = new LinkedHashMap<>();
            row.put("n", value); row.put("nested", Arrays.asList(Collections.singletonMap("n", value)));
            TapInsertRecordEvent event = new TapInsertRecordEvent(); event.setAfter(row);
            TapInsertRecordEvent copy = (TapInsertRecordEvent) wire.toObject(wire.fromObject(event));
            TapNumberValue restored = (TapNumberValue) copy.getAfter().get("n");
            assertEquals(input, restored.numberValue());
            assertEquals(input, new FromTapNumberCodec().fromTapValue(restored));
            TapNumberValue direct = (TapNumberValue) wire.toObject(wire.fromObject(value));
            assertEquals("decimal", direct.getOriginType());
            assertEquals(input, direct.getOriginValue());
            TapNumberValue nested = (TapNumberValue) ((Map<?,?>)((List<?>)copy.getAfter().get("nested")).get(0)).get("n");
            assertEquals(input, nested.numberValue());
        }
    }

    @Test void v2KeepsLegacyDoubleSlotAndIndependentExactPayload() throws Exception {
        ObjectSerializableImplV2 wire = new ObjectSerializableImplV2();
        // Decode the property stream with the pre-PR reader's value-only behavior.
        // Primitive decoding is unchanged; unknown properties were ignored by that reader.
        java.lang.reflect.Method read = ObjectSerializableImplV2.class.getDeclaredMethod(
                "toObjectPrivate", java.io.DataInputStream.class,
                io.tapdata.entity.utils.ObjectSerializable.ToObjectOptions.class);
        read.setAccessible(true);
        for (Number input : VALUES) {
            TapNumberValue original = TapNumberValue.ofNumber(input);
            for (boolean writeNull : new boolean[]{false, true}) {
                io.tapdata.entity.utils.ObjectSerializable.FromObjectOptions options =
                        new io.tapdata.entity.utils.ObjectSerializable.FromObjectOptions();
                options.setWriteNullValue(writeNull);
                byte[] bytes = wire.fromObject(original, options);
                try (java.io.DataInputStream in = new java.io.DataInputStream(new java.io.ByteArrayInputStream(bytes))) {
                    assertEquals(-128, in.readByte());
                    assertEquals(1, in.readByte());
                    assertEquals(ObjectSerializableImplV2.TYPE_TAP_VALUE, in.readByte());
                    assertEquals(TapNumberValue.class.getName(), in.readUTF());
                    Double legacyValue = null;
                    String exactValue = null;
                    while (in.available() > 1) { // final byte is the TapValue END marker
                        String key = (String) read.invoke(wire, in, null);
                        Object value = read.invoke(wire, in, null);
                        if ("value".equals(key)) legacyValue = (Double) value;
                        if ("exactValue".equals(key)) exactValue = (String) value;
                    }
                    assertEquals(input.doubleValue(), legacyValue);
                    assertEquals(original.getExactValue(), exactValue);
                    assertEquals(input, ((TapNumberValue) wire.toObject(bytes)).numberValue());
                }
            }
        }
    }

    @Test void oldDoubleJsonAndV2RemainReadable() {
        JsonParserImpl json = new JsonParserImpl();
        TapNumberValue value = json.fromJson("{\"value\":1.25}", TapNumberValue.class);
        assertEquals(1.25d, value.numberValue());
        assertFalse(json.toJson(value).contains("exactValue"));
        ObjectSerializableImplV2 wire = new ObjectSerializableImplV2();
        assertEquals(1.25d, ((TapNumberValue) wire.toObject(wire.fromObject(value))).numberValue());
    }
}
