package io.tapdata.pdk.core.api.impl.serialize;

import io.tapdata.entity.codec.impl.FromTapNumberCodec;
import io.tapdata.entity.codec.impl.ToTapNumberCodec;
import io.tapdata.entity.codec.TapCodecsRegistry;
import io.tapdata.entity.schema.type.TapNumber;
import io.tapdata.entity.schema.value.TapNumberValue;
import io.tapdata.entity.utils.JsonParser;
import io.tapdata.entity.utils.ObjectSerializable;
import io.tapdata.pdk.core.api.impl.JsonParserImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.*;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.*;

class TapNumberSerializationTest {
    public abstract static class HostValue {
        public String text;
    }
    public static class ConcreteHostValue extends HostValue {}
    public static class HostEnvelope {
        public HostValue host;
        public TapNumberValue number;
    }

    private com.alibaba.fastjson.parser.deserializer.ObjectDeserializer hostReader(String marker) {
        return new com.alibaba.fastjson.parser.deserializer.ObjectDeserializer() {
            @Override public <T> T deserialze(com.alibaba.fastjson.parser.DefaultJSONParser parser,
                                              java.lang.reflect.Type type, Object fieldName) {
                parser.parseObject();
                ConcreteHostValue result = new ConcreteHostValue();
                result.text = marker;
                return (T) result;
            }
            @Override public int getFastMatchToken() { return com.alibaba.fastjson.parser.JSONToken.LBRACE; }
        };
    }

    @Test void jsonReadsLiveHostRegistrationsAlongsideExactNumbers() {
        com.alibaba.fastjson.parser.ParserConfig global = com.alibaba.fastjson.parser.ParserConfig.getGlobalInstance();
        com.alibaba.fastjson.parser.deserializer.ObjectDeserializer previous = global.getDeserializers().get(HostValue.class);
        try {
            global.putDeserializer(HostValue.class, hostReader("beforeConstruction"));
            JsonParser parser = new JsonParserImpl();
            String marker = "afterConstruction";
            global.putDeserializer(HostValue.class, hostReader(marker));
            String json = "{\"host\":{},\"number\":{" +
                    "\"numberType\":\"BigDecimal\",\"value\":{\"number\":\"9007199254740993.00100\"}}}";
            for (HostEnvelope result : new HostEnvelope[]{parser.fromJson(json, HostEnvelope.class),
                    parser.fromJsonBytes(json.getBytes(java.nio.charset.StandardCharsets.UTF_8), HostEnvelope.class),
                    parser.fromJson(json, new io.tapdata.entity.utils.TypeHolder<HostEnvelope>() {})}) {
                assertEquals(marker, result.host.text);
                assertEquals(new BigDecimal("9007199254740993.00100"), result.number.getNumberValue());
            }
            assertEquals(marker, parser.fromJson("{}", HostValue.class).text);
            String typed = "{\"@type\":\"" + HostValue.class.getName() + "\",\"text\":\"input\"}";
            assertEquals(marker, ((HostValue) parser.fromJsonWithClass(typed)).text);
            assertEquals(marker, ((HostValue) parser.fromJsonWithClass(typed, getClass().getClassLoader())).text);
            global.putDeserializer(HostValue.class, hostReader("replacement"));
            assertEquals("replacement", parser.fromJson("{}", HostValue.class).text);
            assertEquals("replacement", ((HostValue) parser.fromJsonWithClass(typed)).text);
        } finally {
            global.putDeserializer(HostValue.class, previous);
        }
    }

    public static class NamingProbe { public String camelCase = "host"; }

    @Test void jsonWritesLiveHostRegistrationsAndGlobalNamingAlongsideExactNumbers() {
        com.alibaba.fastjson.serializer.SerializeConfig global = com.alibaba.fastjson.serializer.SerializeConfig.getGlobalInstance();
        com.alibaba.fastjson.serializer.ObjectSerializer previous = global.get(HostValue.class);
        com.alibaba.fastjson.serializer.ObjectSerializer concreteWriter = global.get(ConcreteHostValue.class);
        com.alibaba.fastjson.PropertyNamingStrategy naming = global.propertyNamingStrategy;
        com.alibaba.fastjson.serializer.ObjectSerializer numberWriter = global.get(TapNumberValue.class);
        try {
            global.put(HostValue.class, (serializer, object, fieldName, fieldType, features) -> serializer.write("before"));
            JsonParser parser = new JsonParserImpl();
            HostEnvelope event = new HostEnvelope();
            event.host = new ConcreteHostValue();
            event.number = TapNumberValue.ofNumber(new BigDecimal("9007199254740993.00100"));
            global.put(ConcreteHostValue.class, (serializer, object, fieldName, fieldType, features) -> serializer.write("after"));
            for (String json : new String[]{parser.toJson(event), parser.toJsonWithClass(event),
                    new String(parser.toJsonBytes(event), java.nio.charset.StandardCharsets.UTF_8)}) {
                assertEquals("after", com.alibaba.fastjson.JSON.parseObject(json, com.alibaba.fastjson.parser.Feature.DisableSpecialKeyDetect).getString("host"));
                assertTrue(json.contains("9007199254740993.00100"));
            }
            global.put(ConcreteHostValue.class, (serializer, object, fieldName, fieldType, features) -> serializer.write("replacement"));
            assertEquals("\"replacement\"", parser.toJson(event.host));
            global.propertyNamingStrategy = com.alibaba.fastjson.PropertyNamingStrategy.SnakeCase;
            assertEquals(com.alibaba.fastjson.JSON.toJSONString(new NamingProbe()), parser.toJson(new NamingProbe()));
            assertTrue(parser.toJson(new NamingProbe()).contains("camel_case"));
            assertSame(numberWriter, global.get(TapNumberValue.class));
        } finally {
            global.put(HostValue.class, previous);
            global.put(ConcreteHostValue.class, concreteWriter);
            global.propertyNamingStrategy = naming;
        }
    }

    @Test void binaryDeclarationSurvivesCloneJsonAndV2() {
        JsonParser parser = new JsonParserImpl();
        for (TapNumber schema : new TapNumber[]{new TapNumber(),
                new io.tapdata.entity.schema.type.TapFloat(), new io.tapdata.entity.schema.type.TapDouble()}) {
            for (Boolean flag : new Boolean[]{null, false, true}) {
                schema.binaryFloat(flag).fixed(false);
                TapNumber clone = (TapNumber) schema.cloneTapType();
                assertEquals(flag, clone.getBinaryFloat());
                assertEquals(false, clone.getFixed());
                TapNumberValue input = TapNumberValue.ofNumber(new BigDecimal("12345678901234567890.123456789"));
                input.setTapType(clone);
                TapNumberValue restored = parser.fromJson(parser.toJson(input), TapNumberValue.class);
                assertEquals(flag, restored.getTapType().getBinaryFloat());
                assertEquals(false, restored.getTapType().getFixed());
                assertEquals(schema.getClass(), restored.getTapType().getClass());
                ObjectSerializableImplV2 serializer = new ObjectSerializableImplV2();
                TapNumberValue recovered = (TapNumberValue) serializer.toObject(serializer.fromObject(input));
                assertEquals(flag, recovered.getTapType().getBinaryFloat());
                assertEquals(schema.getClass(), recovered.getTapType().getClass());
                assertEquals(new FromTapNumberCodec().fromTapValue(input),
                        new FromTapNumberCodec().fromTapValue(restored));
            }
        }
        TapNumber old = parser.fromJson("{\"fixed\":false}", TapNumber.class);
        assertNull(old.getBinaryFloat());
    }

    @Test void capacityProvenanceSurvivesCloneJsonAndV2() {
        JsonParser parser = new JsonParserImpl();
        for (TapNumber schema : new TapNumber[]{new TapNumber(),
                new io.tapdata.entity.schema.type.TapFloat(), new io.tapdata.entity.schema.type.TapDouble(),
                new io.tapdata.entity.schema.type.TapCoefficientFloat()}) {
            for (Boolean flag : new Boolean[]{null, false, true}) {
                schema.precisionDeclared(flag).scaleDeclared(flag).boundsDeclared(flag)
                        .scaleUpperLimit(flag == null ? null : 2);
                TapNumber clone = (TapNumber) schema.cloneTapType();
                TapNumberValue input = TapNumberValue.ofNumber(new BigDecimal("12345678901234567890.123456789"));
                input.setTapType(clone);
                ObjectSerializableImplV2 serializer = new ObjectSerializableImplV2();
                for (TapNumber restored : new TapNumber[]{clone,
                        parser.fromJson(parser.toJson(input), TapNumberValue.class).getTapType(),
                        ((TapNumberValue) serializer.toObject(serializer.fromObject(input))).getTapType()}) {
                    assertEquals(flag, restored.getPrecisionDeclared());
                    assertEquals(flag, restored.getScaleDeclared());
                    assertEquals(flag, restored.getBoundsDeclared());
                    assertEquals(schema.getScaleUpperLimit(), restored.getScaleUpperLimit());
                }
            }
        }
        TapNumber old = parser.fromJson("{\"precision\":20,\"scale\":8}", TapNumber.class);
        assertNull(old.getPrecisionDeclared());
        assertNull(old.getScaleDeclared());
        assertNull(old.getBoundsDeclared());
    }

    static Stream<Number> numbers() {
        return Stream.of(new BigDecimal("123456789012345678901234567890.123400"),
                new BigDecimal("1E+6144"), new BigDecimal("1E-6176"),
                new BigInteger("18446744073709551615"), Long.MAX_VALUE, Long.MIN_VALUE,
                9007199254740993L, 12, (short) 3, (byte) 4, 1.25f, 1.25d,
                Float.NaN, Float.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY, -0.0d);
    }

    private TapNumberValue value(Number number) {
        TapNumberValue value = TapNumberValue.ofNumber(number);
        value.setOriginValue("original");
        value.setOriginType("decimal128");
        value.setTapType(new TapNumber().precision(34));
        return value;
    }

    private void check(Number number, TapNumberValue restored) {
        assertEquals(number.getClass(), restored.getNumberValue().getClass());
        assertEquals(number, restored.getNumberValue());
        assertEquals("original", restored.getOriginValue());
        assertEquals("decimal128", restored.getOriginType());
        assertEquals(34, restored.getTapType().getPrecision());
        FromTapNumberCodec codec = new FromTapNumberCodec();
        // Serialization preserves metadata even when a payload exceeds its target constraints.
        if (number instanceof Float && !Float.isFinite(number.floatValue())
                || number instanceof BigDecimal && ((BigDecimal) number).precision() > 34) {
            assertThrows(ArithmeticException.class, () -> codec.fromTapValue(restored));
        } else {
            assertEquals(number, codec.fromTapValue(restored));
        }
        assertEquals(number, codec.fromTapValue(TapNumberValue.ofNumber(restored.getNumberValue())));
    }

    @ParameterizedTest @MethodSource("numbers")
    void v2NestedRoundTripAndRepeatedRecovery(Number number) {
        ObjectSerializableImplV2 serializer = new ObjectSerializableImplV2();
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("after", Collections.singletonList(value(number)));
        for (boolean writeNulls : new boolean[]{false, true}) {
            Object restored = event;
            for (int recovery = 0; recovery < 3; recovery++) {
                restored = serializer.toObject(serializer.fromObject(restored,
                        new ObjectSerializable.FromObjectOptions().writeNullValue(writeNulls)));
                check(number, (TapNumberValue) ((List<?>) ((Map<?, ?>) restored).get("after")).get(0));
            }
        }
    }

    @ParameterizedTest @MethodSource("numbers")
    void jsonRoundTrip(Number number) {
        JsonParser parser = new JsonParserImpl();
        String json = parser.toJson(value(number));
        check(number, parser.fromJson(json, TapNumberValue.class));
        String withClass = parser.toJsonWithClass(value(number));
        assertTrue(withClass.contains(TapNumberValue.class.getName()));
        check(number, parser.fromJson(withClass, TapNumberValue.class));
        assertFalse(withClass.contains("java.util.Collections$"));
        assertFalse(withClass.contains("java.util.LinkedHashMap"));
        check(number, (TapNumberValue) parser.fromJsonWithClass(withClass));
        Map<String, Object> event = new LinkedHashMap<>();
        event.put("n", value(number));
        Map<?, ?> restored = (Map<?, ?>) parser.fromJsonWithClass(parser.toJsonWithClass(event));
        check(number, (TapNumberValue) restored.get("n"));
    }

    @Test void defaultTargetRegistryUnwrapsExactNumbers() {
        TapCodecsRegistry source = new TapCodecsRegistry();
        source.registerToTapValue(BigDecimal.class, new ToTapNumberCodec());
        TapCodecsRegistry target = new TapCodecsRegistry();
        BigDecimal number = new BigDecimal("9007199254740993.00100");
        TapNumberValue wrapped = (TapNumberValue) source.getCustomToTapValueCodec(BigDecimal.class).toTapValue(number, null);
        assertSame(number, target.getValueFromDefaultTapValueCodec(wrapped));
    }

    @Test void legacyDoubleWireFormatRemainsIdentical() throws Exception {
        // Captured with the unmodified V2 serializer at a4bfa1d (origin/main).
        byte[] legacy;
        try (java.io.InputStream input = getClass().getResourceAsStream("/compat/tap-number-double-v2.base64")) {
            assertNotNull(input);
            legacy = Base64.getDecoder().decode(new String(input.readAllBytes(), java.nio.charset.StandardCharsets.US_ASCII).trim());
        }
        ObjectSerializableImplV2 serializer = new ObjectSerializableImplV2();
        assertEquals(1.25d, ((TapNumberValue) serializer.toObject(legacy)).getValue());
        assertArrayEquals(legacy, serializer.fromObject(new TapNumberValue(1.25d)));
    }

    public static class LegacyDoubleValue {
        private Double value;
        public Double getValue() { return value; }
        public void setValue(Double value) { this.value = value; }
    }

    @Test void exactJsonFailsInLegacyDoubleReaderInsteadOfRounding() {
        JsonParser parser = new JsonParserImpl();
        String json = parser.toJson(TapNumberValue.ofNumber(new BigDecimal("9007199254740993.001")));
        assertThrows(com.alibaba.fastjson.JSONException.class, () -> parser.fromJson(json, LegacyDoubleValue.class));
        assertEquals(1.25d, parser.fromJson(parser.toJson(new TapNumberValue(1.25d)), LegacyDoubleValue.class).getValue());
    }

    @Test void readsPreviousExactJsonWithCollectionClassMetadata() throws Exception {
        // Wire shape emitted by 89b9793 before collection metadata was removed.
        String json;
        try (java.io.InputStream input = getClass().getResourceAsStream("/compat/tap-number-89b9793.json")) {
            assertNotNull(input);
            json = new String(input.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
        JsonParser parser = new JsonParserImpl();
        BigDecimal expected = new BigDecimal("9007199254740993.00100");
        check(expected, parser.fromJson(json, TapNumberValue.class));
        check(expected, (TapNumberValue) parser.fromJsonWithClass(json));
    }

    @Test void readsLegacyJsonAndNulls() {
        JsonParser parser = new JsonParserImpl();
        assertEquals(1.5d, parser.fromJson("{\"value\":1.5}", TapNumberValue.class).getValue());
        assertNull(parser.fromJson(parser.toJson(new TapNumberValue()), TapNumberValue.class).getNumberValue());
        ObjectSerializableImplV2 serializer = new ObjectSerializableImplV2();
        assertNull(((TapNumberValue) serializer.toObject(serializer.fromObject(new TapNumberValue()))).getNumberValue());
    }
    @Test void jsonPreservesNumericSchemaSubtypes() {
        JsonParser parser = new JsonParserImpl();
        for (TapNumber type : new TapNumber[]{new io.tapdata.entity.schema.type.TapFloat(),
                new io.tapdata.entity.schema.type.TapDouble(), new io.tapdata.entity.schema.type.TapCoefficientFloat()}) {
            TapNumberValue value = TapNumberValue.ofNumber(new BigDecimal("1.25"));
            value.setTapType(type);
            for (String json : new String[]{parser.toJson(value), parser.toJsonWithClass(value)}) {
                TapNumberValue restored = parser.fromJson(json, TapNumberValue.class);
                assertEquals(type.getClass(), restored.getTapType().getClass());
                assertEquals(new BigDecimal("1.25"), restored.getNumberValue());
            }
        }
    }

    @Test void parserConstructionDoesNotInstallGlobalNumericAdapters() {
        Object writer = com.alibaba.fastjson.serializer.SerializeConfig.globalInstance.getObjectWriter(TapNumberValue.class);
        Object reader = com.alibaba.fastjson.parser.ParserConfig.global.getDeserializer(TapNumberValue.class);
        new JsonParserImpl();
        assertSame(writer, com.alibaba.fastjson.serializer.SerializeConfig.globalInstance.getObjectWriter(TapNumberValue.class));
        assertSame(reader, com.alibaba.fastjson.parser.ParserConfig.global.getDeserializer(TapNumberValue.class));
        // Direct Fastjson remains the legacy Double view; it must work without the runner adapter.
        assertDoesNotThrow(() -> com.alibaba.fastjson.JSON.toJSONString(TapNumberValue.ofNumber(BigDecimal.TEN)));
    }

    @Test void malformedTypedNumberHasExplicitError() {
        JsonParser parser = new JsonParserImpl();
        assertThrows(com.alibaba.fastjson.JSONException.class,
                () -> parser.fromJson("{\"numberType\":\"BigDecimal\"}", TapNumberValue.class));
    }

    @Test void localJsonAdaptersWorkForNestedGenericsAndBytes() {
        JsonParser parser = new JsonParserImpl();
        BigDecimal number = new BigDecimal("9007199254740993.00100");
        check(number, parser.fromJsonBytes(parser.toJsonBytes(value(number)), TapNumberValue.class));
        java.util.List<TapNumberValue> restored = parser.fromJson(parser.toJson(Collections.singletonList(value(number))),
                new io.tapdata.entity.utils.TypeHolder<java.util.List<TapNumberValue>>() {});
        check(number, restored.get(0));
        TapNumberValue normalized = new ToTapNumberCodec().toTapValue(new java.util.concurrent.atomic.AtomicLong(42), null);
        assertEquals(42d, normalized.getNumberValue());
        assertEquals(42d, parser.fromJson(parser.toJson(normalized), TapNumberValue.class).getNumberValue());
        ObjectSerializableImplV2 serializer = new ObjectSerializableImplV2();
        assertEquals(42d, ((TapNumberValue) serializer.toObject(serializer.fromObject(normalized))).getNumberValue());
    }

    @Test void beanJsonReadsExactPayloadThroughEveryRunnerEntryPoint() {
        JsonParser parser = new JsonParserImpl();
        BigDecimal exact = new BigDecimal("9007199254740993.00100");
        TapNumberValue input = value(exact);
        for (String json : new String[]{com.alibaba.fastjson.JSON.toJSONString(input),
                com.alibaba.fastjson.JSON.toJSONString(input, com.alibaba.fastjson.serializer.SerializerFeature.WriteClassName),
                "{\"value\":9.007199254740994E15,\"numberValue\":9007199254740993.00100}"}) {
            assertEquals(exact, parser.fromJson(json, TapNumberValue.class).getNumberValue());
            assertEquals(exact, parser.fromJsonBytes(json.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                    TapNumberValue.class).getNumberValue());
        }
        String typed = com.alibaba.fastjson.JSON.toJSONString(input,
                com.alibaba.fastjson.serializer.SerializerFeature.WriteClassName);
        assertEquals(exact, ((TapNumberValue) parser.fromJsonWithClass(typed)).getNumberValue());
        BigInteger integer = new BigInteger("18446744073709551615");
        assertEquals(integer, parser.fromJson(com.alibaba.fastjson.JSON.toJSONString(value(integer)),
                TapNumberValue.class).getNumberValue());
        assertEquals(1.5d, parser.fromJson("{\"numberValue\":null,\"value\":1.5}",
                TapNumberValue.class).getNumberValue());
    }

    @Test void typedOriginValuesRetainTheirTypesAndNestedPayloads() {
        JsonParser parser = new JsonParserImpl();
        java.sql.Timestamp timestamp = java.sql.Timestamp.valueOf("2026-01-01 12:34:56.123");
        Map<String, Object> map = new HashMap<>();
        map.put("timestamp", timestamp);
        map.put("number", value(new BigDecimal("9007199254740993.00100")));
        for (Object origin : new Object[]{timestamp, map, value(new BigDecimal("1.2300"))}) {
            TapNumberValue input = value(BigDecimal.TEN);
            input.setOriginValue(origin);
            String json = parser.toJsonWithClass(input);
            for (TapNumberValue restored : new TapNumberValue[]{parser.fromJson(json, TapNumberValue.class),
                    (TapNumberValue) parser.fromJsonWithClass(json)}) {
                Object actual = restored.getOriginValue();
                assertEquals(origin.getClass(), actual.getClass());
                if (origin instanceof TapNumberValue)
                    assertEquals(((TapNumberValue) origin).getNumberValue(), ((TapNumberValue) actual).getNumberValue());
                else if (origin instanceof Map) {
                    Map<?, ?> result = (Map<?, ?>) actual;
                    assertFalse(result.containsKey("@type"));
                    assertEquals(timestamp, result.get("timestamp"));
                    assertEquals(new BigDecimal("9007199254740993.00100"),
                            ((TapNumberValue) result.get("number")).getNumberValue());
                } else assertEquals(origin, actual);
            }
        }
    }

    @Test void numericMetadataHonorsHostNamingAndReadsBothSpellings() {
        com.alibaba.fastjson.serializer.SerializeConfig global = com.alibaba.fastjson.serializer.SerializeConfig.globalInstance;
        com.alibaba.fastjson.PropertyNamingStrategy previous = global.propertyNamingStrategy;
        try {
            JsonParser parser = new JsonParserImpl();
            TapNumberValue input = value(new BigDecimal("9007199254740993.00100"));
            for (com.alibaba.fastjson.PropertyNamingStrategy naming : com.alibaba.fastjson.PropertyNamingStrategy.values()) {
                global.propertyNamingStrategy = naming;
                for (String json : new String[]{parser.toJson(input), parser.toJsonWithClass(input),
                        new String(parser.toJsonBytes(input), java.nio.charset.StandardCharsets.UTF_8)}) {
                    assertTrue(json.contains(naming.translate("originType")));
                    assertTrue(json.contains(naming.translate("numberType")));
                    check(input.getNumberValue(), parser.fromJson(json, TapNumberValue.class));
                }
            }
            // Historical camelCase metadata remains readable under a changed host strategy.
            check(input.getNumberValue(), parser.fromJson("{\"originType\":\"decimal128\",\"originValue\":\"original\","
                    + "\"tapType\":{\"precision\":34},\"numberType\":\"BigDecimal\","
                    + "\"value\":{\"number\":\"9007199254740993.00100\"}}", TapNumberValue.class));
        } finally {
            global.propertyNamingStrategy = previous;
        }
    }

    @Test void warmTypeNameLookupStillHonorsSafeMode() {
        JsonParser parser = new JsonParserImpl();
        String json = parser.toJsonWithClass(value(BigDecimal.TEN));
        assertInstanceOf(TapNumberValue.class, parser.fromJsonWithClass(json));
        int previous = com.alibaba.fastjson.JSON.DEFAULT_PARSER_FEATURE;
        try {
            com.alibaba.fastjson.JSON.DEFAULT_PARSER_FEATURE |= com.alibaba.fastjson.parser.Feature.SafeMode.mask;
            assertThrows(com.alibaba.fastjson.JSONException.class, () -> parser.fromJsonWithClass(json));
        } finally {
            com.alibaba.fastjson.JSON.DEFAULT_PARSER_FEATURE = previous;
        }
    }

    public static class GlobalFirstBean { public TapNumberValue number; }
    public static class RunnerFirstBean { public TapNumberValue number; }
    public static class AcceptedHostBean { public int value; }
    public static class DeniedHostBean { public int value; }

    @Test void beanWriterCachesAreIsolatedInBothSerializationOrders() {
        JsonParser parser = new JsonParserImpl();
        GlobalFirstBean first = new GlobalFirstBean();
        first.number = TapNumberValue.ofNumber(new BigDecimal("9007199254740993.00100"));
        String host = com.alibaba.fastjson.JSON.toJSONString(first);
        for (String json : new String[]{parser.toJson(first), parser.toJsonWithClass(first),
                new String(parser.toJsonBytes(first), java.nio.charset.StandardCharsets.UTF_8)}) {
            assertTrue(json.contains("numberType"), json);
            assertTrue(json.contains("9007199254740993.00100"), json);
        }
        assertEquals(host, com.alibaba.fastjson.JSON.toJSONString(first));
        RunnerFirstBean second = new RunnerFirstBean();
        second.number = first.number;
        assertTrue(parser.toJson(second).contains("numberType"));
        assertFalse(com.alibaba.fastjson.JSON.toJSONString(second).contains("numberType"));
    }

    @Test void readsHonorLiveGlobalAutoTypePolicy() {
        com.alibaba.fastjson.parser.ParserConfig global = com.alibaba.fastjson.parser.ParserConfig.getGlobalInstance();
        JsonParser parser = new JsonParserImpl();
        boolean safe = global.isSafeMode();
        boolean auto = global.isAutoTypeSupport();
        try {
            global.addAccept(AcceptedHostBean.class.getName().replace('$', '.'));
            String accepted = "{\"@type\":\"" + AcceptedHostBean.class.getName() + "\",\"value\":7}";
            assertInstanceOf(AcceptedHostBean.class, parser.fromJson(accepted));
            global.setSafeMode(true);
            for (Runnable read : new Runnable[]{() -> parser.fromJson(accepted),
                    () -> parser.fromJsonObject(accepted), () -> parser.fromJsonWithClass(accepted),
                    () -> parser.fromJsonWithClass(parser.toJsonWithClass(TapNumberValue.ofNumber(BigDecimal.TEN))),
                    () -> parser.fromJson(accepted, Object.class),
                    () -> parser.fromJsonBytes(accepted.getBytes(java.nio.charset.StandardCharsets.UTF_8), Object.class),
                    () -> parser.fromJson("[" + accepted + "]", java.util.List.class),
                    () -> parser.fromJson(accepted, new io.tapdata.entity.utils.TypeHolder<Object>() {})})
                assertThrows(com.alibaba.fastjson.JSONException.class, read::run);
            global.setSafeMode(false);
            global.setAutoTypeSupport(true);
            global.addDeny(DeniedHostBean.class.getName().replace('$', '.'));
            String denied = "{\"@type\":\"" + DeniedHostBean.class.getName() + "\"}";
            assertThrows(com.alibaba.fastjson.JSONException.class, () -> parser.fromJson(denied));
        } finally {
            global.setSafeMode(safe);
            global.setAutoTypeSupport(auto);
        }
    }

    public static class CollisionHostA { public int value; }
    public static class CollisionHostB { public int value; }

    @Test void hostTypeResolutionDoesNotDependOnLocalDeserializerBuckets() throws Exception {
        JsonParserImpl parser = new JsonParserImpl();
        java.lang.reflect.Field configField = JsonParserImpl.class.getDeclaredField("numberParserConfig");
        configField.setAccessible(true);
        com.alibaba.fastjson.parser.ParserConfig local = (com.alibaba.fastjson.parser.ParserConfig) configField.get(parser);
        // Force all local registrations into one bucket to make the collision deterministic.
        java.lang.reflect.Field table = com.alibaba.fastjson.parser.ParserConfig.class.getDeclaredField("deserializers");
        table.setAccessible(true);
        table.set(local, new com.alibaba.fastjson.util.IdentityHashMap<java.lang.reflect.Type,
                com.alibaba.fastjson.parser.deserializer.ObjectDeserializer>(1));
        com.alibaba.fastjson.parser.ParserConfig global = com.alibaba.fastjson.parser.ParserConfig.getGlobalInstance();
        for (Class<?> type : new Class<?>[]{CollisionHostA.class, CollisionHostB.class}) {
            global.getDeserializer(type);
            global.register(type.getName(), type);
        }
        for (Class<?> type : new Class<?>[]{CollisionHostA.class, CollisionHostB.class, CollisionHostA.class})
            assertInstanceOf(type, parser.fromJsonWithClass("{\"@type\":\"" + type.getName() + "\",\"value\":1}"));
    }

    public static class ConfiguredBean { public int zero; public String label = "host"; public TapNumberValue number; }

    @Test void isolatedBeanWriterRetainsHostClassFeaturesAndLiveFilters() {
        com.alibaba.fastjson.serializer.SerializeConfig global = com.alibaba.fastjson.serializer.SerializeConfig.getGlobalInstance();
        com.alibaba.fastjson.serializer.ObjectSerializer previous = global.get(ConfiguredBean.class);
        try {
            JsonParser parser = new JsonParserImpl();
            ConfiguredBean bean = new ConfiguredBean();
            bean.number = TapNumberValue.ofNumber(new BigDecimal("1.2300"));
            global.config(ConfiguredBean.class, com.alibaba.fastjson.serializer.SerializerFeature.NotWriteDefaultValue, true);
            assertEquals(com.alibaba.fastjson.JSON.toJSONString(bean).contains("\"zero\""),
                    parser.toJson(bean).contains("\"zero\""));
            global.addFilter(ConfiguredBean.class, (com.alibaba.fastjson.serializer.NameFilter)
                    (object, name, value) -> name.equals("label") ? "renamed" : name);
            assertTrue(parser.toJson(bean).contains("\"renamed\":\"host\""));
            global.config(ConfiguredBean.class, com.alibaba.fastjson.serializer.SerializerFeature.NotWriteDefaultValue, false);
            assertEquals(com.alibaba.fastjson.JSON.toJSONString(bean).contains("\"zero\":0"),
                    parser.toJson(bean).contains("\"zero\":0"));
        } finally {
            global.put(ConfiguredBean.class, previous);
        }
    }

    public static class GlobalReadFirstBean { public TapNumberValue number; }
    public static class RunnerReadFirstBean { public TapNumberValue number; }

    @Test void beanReaderCachesAreIsolatedInBothDeserializationOrders() {
        JsonParser parser = new JsonParserImpl();
        String legacy = "{\"number\":{\"value\":1.5}}";
        String exact = "{\"number\":{\"numberType\":\"BigDecimal\",\"value\":{\"number\":\"9007199254740993.00100\"}}}";
        com.alibaba.fastjson.JSON.parseObject(legacy, GlobalReadFirstBean.class);
        assertEquals(new BigDecimal("9007199254740993.00100"), parser.fromJson(exact, GlobalReadFirstBean.class).number.getNumberValue());
        assertEquals(1.5d, com.alibaba.fastjson.JSON.parseObject(legacy, GlobalReadFirstBean.class).number.getValue());
        assertEquals(new BigDecimal("9007199254740993.00100"), parser.fromJson(exact, RunnerReadFirstBean.class).number.getNumberValue());
        assertEquals(1.5d, com.alibaba.fastjson.JSON.parseObject(legacy, RunnerReadFirstBean.class).number.getValue());
        assertEquals(new BigDecimal("9007199254740993.00100"), parser.fromJson(exact, RunnerReadFirstBean.class).number.getNumberValue());
    }

    @Test void explicitClassLoaderIsScopedToTheRead(@org.junit.jupiter.api.io.TempDir java.nio.file.Path directory) throws Exception {
        java.nio.file.Path source = directory.resolve("ScopedHost.java");
        java.nio.file.Files.write(source, "package loaderfixture; public class ScopedHost { public int value; }"
                .getBytes(java.nio.charset.StandardCharsets.UTF_8));
        assertEquals(0, javax.tools.ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-d", directory.toString(), source.toString()));
        com.alibaba.fastjson.parser.ParserConfig.getGlobalInstance().addAccept("loaderfixture.");
        JsonParser parser = new JsonParserImpl();
        ClassLoader previous = Thread.currentThread().getContextClassLoader();
        try (java.net.URLClassLoader loader = new java.net.URLClassLoader(new java.net.URL[]{directory.toUri().toURL()}, null)) {
            Object result = parser.fromJsonWithClass("{\"@type\":\"loaderfixture.ScopedHost\",\"value\":7}", loader);
            assertSame(loader, result.getClass().getClassLoader());
            assertEquals(7, result.getClass().getField("value").get(result));
            assertSame(previous, Thread.currentThread().getContextClassLoader());
            assertThrows(com.alibaba.fastjson.JSONException.class, () -> parser.fromJsonWithClass("{invalid", loader));
            assertSame(previous, Thread.currentThread().getContextClassLoader());
        }
    }

    public static class SafePolicyHost { public int value; }

    @Test void warmedReadsHonorGlobalSafeModeChanges() {
        com.alibaba.fastjson.parser.ParserConfig global = com.alibaba.fastjson.parser.ParserConfig.getGlobalInstance();
        boolean previous = global.isSafeMode();
        try {
            global.getDeserializer(SafePolicyHost.class);
            JsonParser parser = new JsonParserImpl();
            String json = "{\"@type\":\"" + SafePolicyHost.class.getName() + "\",\"value\":1}";
            assertInstanceOf(SafePolicyHost.class, parser.fromJson(json));
            global.setSafeMode(true);
            assertThrows(com.alibaba.fastjson.JSONException.class, () -> parser.fromJson(json));
            assertThrows(com.alibaba.fastjson.JSONException.class, () -> parser.fromJsonWithClass(json));
        } finally {
            global.setSafeMode(previous);
        }
    }

}
