package io.tapdata.entity.mapping;

import io.tapdata.entity.error.CoreException;
import io.tapdata.entity.mapping.type.TapMapping;
import io.tapdata.entity.schema.type.TapNumber;
import io.tapdata.entity.utils.DataMap;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NumberExpressionMatchingTest {
    private static final String SINGLE = "NUMBER($precision)";
    private static final String PAIR = "NUMBER[($precision,$scale)]";
    private static final String WILDCARD = "NUMBER(*,$scale)";

    @Test
    void oracleNumberSelectsAConvertibleRuleInEitherOrder() {
        assertOracleNumbers(oracleRules(WILDCARD, PAIR, SINGLE));
        assertOracleNumbers(oracleRules(SINGLE, PAIR, WILDCARD));
    }

    @Test
    void keepsTheOriginalCandidateWhenNoRuleCanConvertItsParameters() {
        DefaultExpressionMatchingMap map = oracleRules(SINGLE, PAIR, WILDCARD);
        String dataType = "NUMBER(2147483648)";
        TypeExprResult<DataMap> result = map.get(dataType);

        assertEquals(SINGLE, result.getExpression());
        CoreException error = assertThrows(CoreException.class, () -> mapping(result).toTapType(dataType, result.getParams()));
        assertTrue(error.getMessage().contains("Parse precision failed"));
    }

    @Test
    void mysqlDecimalAndEnumUseTheirExistingParameterRules() {
        Map<String, DataMap> rules = new LinkedHashMap<>();
        rules.put("DECIMAL($precision)", numberRule());
        rules.put("DECIMAL($precision,$scale)", numberRule());
        rules.put("ENUM($values)", DataMap.create().kv("to", "TapString").kv("byte", 64));
        DefaultExpressionMatchingMap map = DefaultExpressionMatchingMap.map(rules);

        assertNumber(map, "DECIMAL(20)", "DECIMAL($precision)", 20, null);
        assertNumber(map, "DECIMAL(20,2)", "DECIMAL($precision,$scale)", 20, 2);
        assertEquals("'north','south'", map.get("ENUM('north','south')").getParams().get("values"));
    }

    private static void assertOracleNumbers(DefaultExpressionMatchingMap map) {
        assertNumber(map, "NUMBER", PAIR, 20, 8);
        assertNumber(map, "NUMBER(20)", SINGLE, 20, null);
        assertNumber(map, "NUMBER(20,0)", PAIR, 20, 0);
        assertNumber(map, "NUMBER(20,-2)", PAIR, 20, -2);
        assertNumber(map, "NUMBER(*,2)", WILDCARD, 20, 2);
    }

    private static void assertNumber(DefaultExpressionMatchingMap map, String dataType, String expression,
                                     Integer precision, Integer scale) {
        TypeExprResult<DataMap> result = map.get(dataType);
        assertEquals(expression, result.getExpression(), dataType);
        TapNumber number = (TapNumber) mapping(result).toTapType(dataType, result.getParams());
        assertEquals(precision, number.getPrecision(), dataType);
        assertEquals(scale, number.getScale(), dataType);
    }

    private static DefaultExpressionMatchingMap oracleRules(String... order) {
        Map<String, DataMap> rules = new LinkedHashMap<>();
        for (String expression : order) {
            DataMap rule = numberRule().kv("preferPrecision", 20);
            if (!SINGLE.equals(expression)) {
                rule.kv("scale", Arrays.asList(-84, 127)).kv("preferScale", 8);
            }
            rules.put(expression, rule);
        }
        return DefaultExpressionMatchingMap.map(rules);
    }

    private static DataMap numberRule() {
        return DataMap.create().kv("to", "TapNumber").kv("precision", Arrays.asList(1, 38));
    }

    private static TapMapping mapping(TypeExprResult<DataMap> result) {
        return (TapMapping) result.getValue().get(TapMapping.FIELD_TYPE_MAPPING);
    }
}
