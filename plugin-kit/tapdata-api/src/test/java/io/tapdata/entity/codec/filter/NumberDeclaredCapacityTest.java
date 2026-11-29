package io.tapdata.entity.codec.filter;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;
import io.tapdata.entity.conversion.impl.TableFieldTypesGeneratorImpl;
import io.tapdata.entity.mapping.DefaultExpressionMatchingMap;
import io.tapdata.entity.schema.TapField;
import io.tapdata.entity.schema.type.*;
import io.tapdata.entity.utils.DataMap;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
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

    @Test void declaredPrecisionCountsNegativeScaleIntegerDigits() throws Exception {
        TapNumber target = runtimeType("oracle-connector/", "NUMBER($precision)", "NUMBER(10)");
        for (boolean enforced : new boolean[]{false, true}) {
            for (String text : new String[]{"1E+10", "-1E+10", "1E+2147483647"})
                assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest
                        .throughFilters(enforced, new BigDecimal(text), target));
            for (String text : new String[]{"1E+9", "-1E+9", "9999999999", "0.1234567890", "0E+2147483647"}) {
                BigDecimal input = new BigDecimal(text);
                assertEquals(input, TapNumberFilterCompatibilityTest.throughFilters(enforced, input, target));
            }
            assertEquals(10000000000L, TapNumberFilterCompatibilityTest.throughFilters(enforced, 1E10d, target));
            BigDecimal manualValue = new BigDecimal("1E+10");
            assertEquals(manualValue, TapNumberFilterCompatibilityTest.throughFilters(
                    enforced, manualValue, new TapNumber().precision(10)));
        }
    }

    @Test void undeclaredScaleIgnoresTrailingZerosWithoutChangingPayload() throws Exception {
        for (boolean enforced : new boolean[]{false, true}) {
            for (String[] pair : new String[][]{{"1", "1.0"}, {"2", "12.000"},
                    {"10", "9999999999.0"}, {"2", "0.12000"}, {"1", "0.0000"}}) {
                TapNumber target = runtimeType("oracle-connector/", "NUMBER($precision)", "NUMBER(" + pair[0] + ")");
                BigDecimal input = new BigDecimal(pair[1]);
                assertEquals(input, TapNumberFilterCompatibilityTest.throughFilters(enforced, input, target));
            }
            TapNumber target = runtimeType("oracle-connector/", "NUMBER($precision)", "NUMBER(1)");
            for (String text : new String[]{"10.0", "1E+1", "1.2"})
                assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest
                        .throughFilters(enforced, new BigDecimal(text), target));
        }
    }

    @Test void declaredNegativeScaleCountsCoefficientDigitsAfterRounding() throws Exception {
        for (String connector : new String[]{"oracle-connector/", "dameng-connector/", "yashandb-connector/"}) {
            TapNumber target = runtimeType(connector, connector.equals("yashandb-connector/")
                    ? "NUMBER($precision,$scale)" : "NUMBER[($precision,$scale)]", "NUMBER(10,-2)");
            assertEquals(Boolean.TRUE, target.getPrecisionDeclared());
            assertEquals(Boolean.TRUE, target.getScaleDeclared());
            assertEquals(-2, target.getScale());
            for (boolean enforced : new boolean[]{false, true}) {
                for (String[] pair : new String[][]{
                        {"999999999900", "999999999900"}, {"-999999999900", "-999999999900"},
                        {"1E+10", "10000000000"}, {"0", "0"},
                        {"12345", "12300"}, {"12350", "12400"}, {"-12350", "-12400"},
                        {"999999999949", "999999999900"}}) {
                    BigDecimal expected = new BigDecimal(pair[1]).setScale(-2);
                    assertEquals(expected, TapNumberFilterCompatibilityTest.throughFilters(
                            enforced, new BigDecimal(pair[0]), target), connector + Arrays.toString(pair));
                }
                for (String text : new String[]{"1E+12", "-1E+12", "999999999950", "-999999999950"})
                    assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest
                            .throughFilters(enforced, new BigDecimal(text), target), connector + text);
            }
        }
    }

    @Test void literalScaleCeilingStillCountsExponentDigitsForDeclaredPrecision() throws Exception {
        TapNumber target = runtimeType("hana-connector/", "DECIMAL($precision)", "DECIMAL(34)");
        assertEquals(Boolean.TRUE, target.getPrecisionDeclared());
        assertEquals(Boolean.FALSE, target.getScaleDeclared());
        assertEquals(0, target.getScaleUpperLimit());
        for (boolean enforced : new boolean[]{false, true}) {
            assertEquals(new BigDecimal("1E+33"), TapNumberFilterCompatibilityTest
                    .throughFilters(enforced, new BigDecimal("1E+33"), target));
            assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest
                    .throughFilters(enforced, new BigDecimal("1E+34"), target));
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
        assertEquals(Boolean.FALSE, money.getScaleDeclared());
        assertEquals(2, money.getScaleUpperLimit());
    }

    @Test void decimalFloatCapacityUsesExponentRangeThroughBothFilters() throws Exception {
        // SAP HANA SQL numeric types and IBM Db2 numeric limits: precision counts
        // significant digits here, not the number of digits before the decimal point.
        String[][] cases = {
            {"hana-connector/", "SMALLDECIMAL", "9.999999999999999E+384", "1E+385"},
            {"hana-connector/", "DECIMAL", "9.999999999999999999999999999999999E+6144", "1E+6145"},
            {"db2-connector/", "DECFLOAT", "9.999999999999999999999999999999999E+6144", "1E+6145"}
        };
        for (String[] c : cases) {
            TapNumber target = runtimeType(c[0], c[1], c[1]);
            assertEquals(Boolean.FALSE, target.getPrecisionDeclared());
            assertEquals(Boolean.TRUE, target.getBoundsDeclared());
            for (boolean enforced : new boolean[]{false, true}) {
                for (String text : new String[]{"1.5", "1E-300", "1.234567890123456E+300", c[2], "-" + c[2]}) {
                    BigDecimal input = new BigDecimal(text);
                    Object result = TapNumberFilterCompatibilityTest.throughFilters(enforced, input, target);
                    assertInstanceOf(BigDecimal.class, result);
                    assertEquals(input, result, Arrays.toString(c));
                }
                for (String text : new String[]{c[3], "-" + c[3]})
                    assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest
                            .throughFilters(enforced, new BigDecimal(text), target));
                Object legacy = TapNumberFilterCompatibilityTest.throughFilters(enforced, 1.5d, target);
                assertEquals(1.5d, ((Number) legacy).doubleValue());
            }
        }
        TapNumber fixed = runtimeType("hana-connector/", "DECIMAL($precision,$scale)", "DECIMAL(34,0)");
        for (boolean enforced : new boolean[]{false, true})
            assertThrows(ArithmeticException.class, () -> TapNumberFilterCompatibilityTest
                    .throughFilters(enforced, new BigDecimal("1E+34"), fixed));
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
            assertEquals(Boolean.FALSE, target.getPrecisionDeclared());
            assertEquals(Boolean.FALSE, target.getScaleDeclared());
            assertEquals(i == 0 ? Integer.valueOf(2) : null, target.getScaleUpperLimit());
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

    @Test void literalPrecisionDoesNotOverrideExplicitStorageBounds() throws Exception {
        String[][] cases = {
            {"bigquery-connector/", "INT64", "INT64", "1723456789012"},
            {"bigquery-connector/", "INT64", "INT64", "9223372036854775807"},
            {"sybase-connector/", "bigint[($zerofill)]", "bigint", "1234"},
            {"sybase-connector/", "smallint[($zerofill)]", "smallint", "32767"},
            {"huawei-cloud-gaussdb-connector/", "money", "money", "92233720368547758.07"}
        };
        for (String[] c : cases) {
            TapNumber target = runtimeType(c[0], c[1], c[2]);
            for (boolean enforced : new boolean[]{false, true}) {
                BigDecimal expected = new BigDecimal(c[3]);
                Object actual = TapNumberFilterCompatibilityTest.throughFilters(enforced, expected, target);
                assertEquals(0, expected.compareTo(new BigDecimal(actual.toString())), Arrays.toString(c));
            }
        }
    }

    @Test void literalScaleNeverPadsAndSurvivesSchemaTransport() throws Exception {
        TapNumber mongo = runtimeType("mongodb-lower-connector/", "DECIMAL128", "DECIMAL128");
        TapNumber money = runtimeType("huawei-cloud-gaussdb-connector/", "money", "money");
        for (TapNumber target : Arrays.asList(mongo, money)) {
            TapNumber clone = (TapNumber) target.cloneTapType();
            TapNumber json = JSON.parseObject(JSON.toJSONString(target), TapNumber.class);
            assertEquals(target.getScaleUpperLimit(), clone.getScaleUpperLimit());
            assertEquals(target.getScaleUpperLimit(), json.getScaleUpperLimit());
            for (TapNumber transported : Arrays.asList(target, clone, json)) {
                for (boolean enforced : new boolean[]{false, true}) {
                    for (String text : new String[]{"12.34", "1.5", "1"}) {
                        BigDecimal expected = new BigDecimal(text);
                        Object actual = TapNumberFilterCompatibilityTest.throughFilters(enforced, expected, transported);
                        assertEquals(0, expected.compareTo(new BigDecimal(actual.toString())));
                        if (actual instanceof BigDecimal)
                            assertEquals(expected.scale(), ((BigDecimal) actual).scale());
                    }
                }
            }
        }
        assertNull(JSON.parseObject("{}", TapNumber.class).getScaleUpperLimit());
    }

    @Test void literalScaleZeroOnIntegerWidthStillTruncatesAndNarrows() {
        io.tapdata.entity.mapping.type.TapNumberMapping mapping = new io.tapdata.entity.mapping.type.TapNumberMapping();
        mapping.from(JSON.parseObject("{\"to\":\"TapNumber\",\"bit\":32,\"scale\":0}"));
        TapNumber target = (TapNumber) mapping.toTapType("INT", Collections.emptyMap());
        for (boolean enforced : new boolean[]{false, true}) {
            assertEquals(1000, TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("1e3"), target));
            assertEquals(12, TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("12.34"), target));
            assertEquals(-12, TapNumberFilterCompatibilityTest.throughFilters(enforced, new BigDecimal("-12.34"), target));
        }
    }

    @Test void decimalStorageBitsDoNotImplyIntegerTruncation() throws Exception {
        for (String connector : new String[]{"doris-connector/", "selectdb-connector/"}) {
            TapNumber unqualified = runtimeType(connector, "decimal[($precision,$scale)]", "decimal");
            assertEquals(Boolean.FALSE, unqualified.getBoundsDeclared());
            TapNumber declared = runtimeType(connector, "decimal[($precision,$scale)]", "decimal(10,0)");
            for (boolean enforced : new boolean[]{false, true}) {
                for (String text : new String[]{"2.9", "-2.9"}) {
                    BigDecimal exact = new BigDecimal(text);
                    assertEquals(exact, TapNumberFilterCompatibilityTest.throughFilters(enforced, exact, unqualified));
                    assertEquals(exact.setScale(0, java.math.RoundingMode.HALF_UP),
                            TapNumberFilterCompatibilityTest.throughFilters(enforced, exact, declared));
                }
            }
        }
    }

    private TapNumber runtimeType(String path, String expression, String ddl) throws Exception {
        JSONObject spec = NumberSpecFixture.find(path, expression);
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
