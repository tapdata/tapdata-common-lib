package io.tapdata.entity.codec.filter;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import io.tapdata.entity.conversion.impl.TableFieldTypesGeneratorImpl;
import io.tapdata.entity.mapping.DefaultExpressionMatchingMap;
import io.tapdata.entity.schema.TapField;
import io.tapdata.entity.schema.type.*;
import io.tapdata.entity.utils.DataMap;
import org.junit.jupiter.api.Test;
import java.io.InputStream;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class NumberDeclaredCapacityTest {
    // Expected values are written independently of the generated schema's hints.
    @Test void legalUnqualifiedTypesRetainExactValuesThroughRuntimeMappingAndBothFilters() throws Exception {
        String[][] cases = {
            {"oracle-connector/", "NUMBER[($precision,$scale)]", "NUMBER", "12345678901234.56"},
            {"oracle-connector/", "NUMBER[($precision,$scale)]", "NUMBER", "1234567890123456789"},
            {"oracle-connector/", "NUMBER(*,$scale)", "NUMBER(*,8)", "1234567890123456789.12345678"},
            {"json-connector/", "NUMBER", "NUMBER", "12345678901234.56"},
            {"kafka-connector/", "NUMBER", "NUMBER", "1234567890123456789"},
            {"csv-connector/", "NUMBER", "NUMBER", "12345678901234.56"},
            {"activemq-connector/", "NUMBER", "NUMBER", "12345678901234.56"},
            {"snowflake-connector/", "DECFLOAT", "DECFLOAT", "12345678901234567890.123456789"},
            {"mongodb-connector/", "DECIMAL128", "DECIMAL128", "123456789012345678901234567890"},
            {"hana-connector/", "DECIMAL", "DECIMAL", "2.9"}
        };
        for (String[] c : cases) {
            TapNumber target = runtimeType(c[0], c[1], c[2]);
            for (boolean enforced : new boolean[]{false, true}) {
                Object result = TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal(c[3]), target);
                assertInstanceOf(BigDecimal.class, result, Arrays.toString(c));
                assertEquals(0, new BigDecimal(c[3]).compareTo((BigDecimal) result), Arrays.toString(c));
            }
        }
    }

    @Test void declaredScaleAndPrecisionStillRoundAndRejectCarry() throws Exception {
        TapNumber decimal = runtimeType("oracle-connector/", "NUMBER[($precision,$scale)]", "NUMBER(4,2)");
        TapNumber scaleZero = runtimeType("oracle-connector/", "NUMBER[($precision,$scale)]", "NUMBER(10,0)");
        for (boolean enforced : new boolean[]{false, true}) {
            assertEquals(new BigDecimal("12.35"), TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("12.345"), decimal));
            assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("99.995"), decimal));
            assertEquals(new BigDecimal("3"), TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("2.9"), scaleZero));
            assertEquals(new BigDecimal("-3"), TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("-2.9"), scaleZero));
            assertEquals(new BigDecimal("9999999999"), TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("9999999999"), scaleZero));
            assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("9999999999.9"), scaleZero));
            TapNumber int32 = new TapNumber().bit(32).minValue(new BigDecimal("-2147483648")).maxValue(new BigDecimal("2147483647"));
            assertEquals(2, TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("2.9"), int32));
            assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("2147483648"), int32));
        }
    }

    @Test void unresolvedCoefficientFloatUsesBinaryWidthWithoutDeclaration() {
        for (boolean enforced : new boolean[]{false, true}) {
            TapNumber single = new TapCoefficientFloat().bit(32);
            TapNumber wide = new TapCoefficientFloat().bit(64);
            assertEquals(2.9f, TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("2.9"), single));
            assertEquals(2.9d, TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("2.9"), wide));
            assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("1e39"), single));
        }
    }

    @Test void preferredWidthDoesNotCreateStorageBoundsOrNarrowing() {
        io.tapdata.entity.mapping.type.TapNumberMapping mapping = new io.tapdata.entity.mapping.type.TapNumberMapping();
        mapping.from(JSON.parseObject("{\"to\":\"TapNumber\",\"preferBit\":8,\"fixed\":true}"));
        TapNumber target = (TapNumber) mapping.toTapType("NUMBER", Collections.emptyMap());
        for (boolean enforced : new boolean[]{false, true})
            assertEquals(new BigDecimal("123456.789"), TapNumberFilterCompatibilityTest.throughFilters(
                    enforced, new BigDecimal("123456.789"), target));
    }

    @Test void literalMoneyScalePreservesCentsThroughRuntimeMappingAndBothFilters() throws Exception {
        TapNumber money = runtimeType("huawei-cloud-gaussdb-connector/", "money", "money");
        assertEquals(2, money.getScale());
        for (boolean enforced : new boolean[]{false, true}) {
            for (String text : new String[]{"12.34", "-12.99", "123.45", "0.01"}) {
                BigDecimal expected = new BigDecimal(text);
                assertEquals(expected, TapNumberFilterCompatibilityTest.throughFilters(enforced, expected, money));
            }
            assertEquals(new BigDecimal("12.35"), TapNumberFilterCompatibilityTest.throughFilters(
                    enforced, new BigDecimal("12.345"), money));
        }
        assertEquals(Boolean.TRUE, money.getScaleDeclared());
    }

    @Test void literalPrecisionConstrainsCapacityWithoutApplyingPreferredScale() throws Exception {
        TapNumber decimal = runtimeType("hana-connector/", "DECIMAL", "DECIMAL");
        for (boolean enforced : new boolean[]{false, true}) {
            BigDecimal legal = new BigDecimal("1234567890123456789012345678901234");
            assertEquals(legal, TapNumberFilterCompatibilityTest.throughFilters(enforced, legal, decimal));
            assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest.throughFilters(
                    enforced, new BigDecimal("12345678901234567890123456789012345"), decimal));
        }
        assertEquals(Boolean.TRUE, decimal.getPrecisionDeclared());
        assertEquals(Boolean.FALSE, decimal.getScaleDeclared());
    }

    @Test void ignoredPositiveScaleDoesNotTurnDecimalIntoInteger() {
        TapNumber target = new TapNumber().bit(32).scale(2).scaleDeclared(false)
                .precisionDeclared(false).boundsDeclared(true);
        for (boolean enforced : new boolean[]{false, true}) {
            BigDecimal exact = new BigDecimal("12.34");
            assertEquals(exact, TapNumberFilterCompatibilityTest.throughFilters(enforced, exact, target));
        }
    }

    @Test void literalRangePreferAndDefaultSourcesRemainDistinct() {
        String[] entries = {
            "{\"to\":\"TapNumber\",\"precision\":20,\"scale\":2}",
            "{\"to\":\"TapNumber\",\"precision\":[1,20],\"scale\":[0,8]}",
            "{\"to\":\"TapNumber\",\"precision\":20,\"scale\":2,\"preferPrecision\":10,\"preferScale\":4}",
            "{\"to\":\"TapNumber\",\"precision\":20,\"scale\":2,\"defaultPrecision\":10,\"defaultScale\":4}"
        };
        for (int i = 0; i < entries.length; i++) {
            io.tapdata.entity.mapping.type.TapNumberMapping mapping = new io.tapdata.entity.mapping.type.TapNumberMapping();
            mapping.from(JSON.parseObject(entries[i]));
            TapNumber target = (TapNumber) mapping.toTapType("DECIMAL", Collections.emptyMap());
            assertEquals(i == 0, target.getPrecisionDeclared());
            assertEquals(i == 0, target.getScaleDeclared());
            Map<String, String> params = new HashMap<>();
            params.put("precision", "22");
            params.put("scale", "8");
            TapNumber explicit = (TapNumber) mapping.toTapType("DECIMAL(22,8)", params);
            assertEquals(Boolean.TRUE, explicit.getPrecisionDeclared());
            assertEquals(Boolean.TRUE, explicit.getScaleDeclared());
            for (boolean enforced : new boolean[]{false, true}) {
                assertEquals(new BigDecimal("12345678901234.00000000"),
                        TapNumberFilterCompatibilityTest.throughFilters(enforced,
                                new BigDecimal("12345678901234"), explicit));
            }
        }
    }

    private TapNumber runtimeType(String path, String expression, String ddl) throws Exception {
        List<JSONObject> specs;
        try (InputStream input = getClass().getResourceAsStream("/compat/number-specs.json")) {
            specs = JSON.parseArray(new String(com.google.common.io.ByteStreams.toByteArray(input), StandardCharsets.UTF_8), JSONObject.class);
        }
        JSONObject spec = specs.stream().filter(s -> s.getString("path").contains("/" + path)
                && expression.equals(s.getString("expression"))).findFirst().orElseThrow(AssertionError::new);
        DataMap entry = DataMap.create();
        entry.putAll(spec.getJSONObject("entry"));
        Map<String, DataMap> entries = new LinkedHashMap<>();
        entries.put(expression, entry);
        TapField field = new TapField("value", ddl);
        new TableFieldTypesGeneratorImpl().autoFill(field, DefaultExpressionMatchingMap.map(entries));
        assertInstanceOf(TapNumber.class, field.getTapType(), path + expression + " DDL=" + ddl);
        return (TapNumber) field.getTapType();
    }
}
