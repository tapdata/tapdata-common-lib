package io.tapdata.entity.codec.filter;

import io.tapdata.entity.codec.TapCodecsRegistry;
import io.tapdata.entity.codec.impl.ToTapNumberCodec;
import io.tapdata.entity.schema.TapField;
import io.tapdata.entity.schema.TapTable;
import io.tapdata.entity.schema.type.TapNumber;
import io.tapdata.entity.schema.value.TapNumberValue;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.*;
import java.util.concurrent.atomic.AtomicReference;
import static org.junit.jupiter.api.Assertions.*;

class ExactNumberFilterTest {
    @Test void bothFiltersPreserveExactPayloadAndPassItToChecks() {
        for (boolean enforced : new boolean[]{false, true}) {
            for (Number number : new Number[]{5, 9007199254740993L, new BigDecimal("9007199254740993.00100")}) {
                TapCodecsRegistry registry = new TapCodecsRegistry();
                registry.registerToTapValue(number.getClass(), new ToTapNumberCodec());
                TapCodecsFilterManager manager = enforced ? new TapCodecsFilterManagerSchemaEnforced(registry)
                        : TapCodecsFilterManager.create(registry);
                Map<String, TapField> fields = Collections.singletonMap("n", new TapField("n", "NUMBER").tapType(new TapNumber()));
                TapTable table = new TapTable("numbers");
                table.setNameFieldMap(new LinkedHashMap<>(fields));
                Map<String, Object> record = new LinkedHashMap<>();
                record.put("n", number);
                if (enforced) ((TapCodecsFilterManagerSchemaEnforced) manager).transformToTapValueMap(record, table);
                else manager.transformToTapValueMap(record, fields);
                Number expected = number instanceof Integer ? Double.valueOf(number.doubleValue()) : number;
                assertEquals(expected, ((TapNumberValue) record.get("n")).numberValue());
                AtomicReference<Object> checked = new AtomicReference<>();
                ToTapValueCheck check = (key, value) -> { checked.set(value); return true; };
                record.put("n", number);
                if (enforced) ((TapCodecsFilterManagerSchemaEnforced) manager).transformToTapValueMap(record, table, check);
                else manager.transformToTapValueMap(record, fields, check);
                assertEquals(expected, checked.get());
            }
        }
    }
    @Test void exactOutputsDoNotApplyNewCapacityOrRoundingRules() {
        for (boolean enforced : new boolean[]{false, true}) {
            for (Number value : new Number[]{new BigDecimal("9007199254740993.00100"),
                    new java.math.BigInteger("999999999999999999999999999999999999"), 9007199254740993L}) {
                assertEquals(value, throughFilters(enforced, value, new TapNumber()));
                assertEquals(value, throughFilters(enforced, value, new TapNumber().precision(1).scale(2)));
            }
            TapNumber target = new TapNumber().scale(0).minValue(BigDecimal.valueOf(Long.MIN_VALUE))
                    .maxValue(BigDecimal.valueOf(Long.MAX_VALUE));
            assertEquals(9007199254740993L, throughFilters(enforced, new BigDecimal("9007199254740993.9"), target));
        }
    }

    @Test void exactOverflowKeepsLegacyIntegralSaturationAndNarrowing() {
        for (boolean enforced : new boolean[]{false, true}) {
            for (long[] bounds : new long[][]{{Byte.MIN_VALUE, Byte.MAX_VALUE},
                    {Short.MIN_VALUE, Short.MAX_VALUE}, {Integer.MIN_VALUE, Integer.MAX_VALUE},
                    {Long.MIN_VALUE, Long.MAX_VALUE}}) {
                TapNumber target = new TapNumber().scale(0).minValue(BigDecimal.valueOf(bounds[0]))
                        .maxValue(BigDecimal.valueOf(bounds[1]));
                for (String text : new String[]{"9223372036854775808", "-9223372036854775809",
                        "3000000000", "-3000000000", "128", "-129", "32768", "-32769"}) {
                    Object legacy = throughFilters(enforced, Double.valueOf(text), target);
                    assertEquals(legacy, throughFilters(enforced, new BigDecimal(text), target));
                    assertEquals(legacy, throughFilters(enforced, new java.math.BigInteger(text), target));
                }
            }
        }
    }

    @Test void exactDefaultTypeRetainsLegacyBounds() {
        TapNumber legacy = (TapNumber) new TapNumberValue(1d).createDefaultTapType();
        TapNumber exact = (TapNumber) TapNumberValue.ofNumber(new BigDecimal("1E309")).createDefaultTapType();
        assertEquals(legacy.getMinValue(), exact.getMinValue());
        assertEquals(legacy.getMaxValue(), exact.getMaxValue());
    }

    @Test void legacyInputsKeepTheirDoubleConversion() {
        ToTapNumberCodec codec = new ToTapNumberCodec();
        for (Object value : new Object[]{1, 2L, (short) 3, (byte) 4, 1.2f, 1.2d,
                "9007199254740993", "0x1.0p2", "NaN", "Infinity", "-0.0"}) {
            assertEquals(Double.valueOf(value.toString()), codec.toTapValue(value, null).numberValue());
            assertNull(codec.toTapValue(value, null).getExactValue());
        }
        assertEquals(1d, codec.toTapValue(true, null).numberValue());
        assertEquals(0d, codec.toTapValue(false, null).numberValue());
        assertNull(codec.toTapValue("not a number", null));
    }

    static Object throughFilters(boolean enforced, Object input, TapNumber targetType) {
        TapCodecsRegistry registry = new TapCodecsRegistry();
        registry.registerToTapValue(input.getClass(), new ToTapNumberCodec());
        // API module tests have no runner ClassFactory; install the same output codec explicitly.
        registry.registerFromTapValue(TapNumberValue.class, new io.tapdata.entity.codec.impl.FromTapNumberCodec());
        TapCodecsFilterManager manager = enforced ? new TapCodecsFilterManagerSchemaEnforced(registry)
                : TapCodecsFilterManager.create(registry);
        Map<String, TapField> source = Collections.singletonMap("n", new TapField("n", "NUMBER").tapType(new TapNumber()));
        Map<String, TapField> target = Collections.singletonMap("n", new TapField("n", "NUMBER").tapType(targetType));
        Map<String, Object> record = new LinkedHashMap<>();
        record.put("n", input);
        Set<String> transformed = null;
        if (enforced) {
            TapTable table = new TapTable("numbers");
            table.setNameFieldMap(new LinkedHashMap<>(source));
            transformed = ((TapCodecsFilterManagerSchemaEnforced) manager).transformToTapValueMap(record, table);
        } else {
            manager.transformToTapValueMap(record, source);
        }
        // Target schema attachment is performed by the engine between the two filters.
        ((TapNumberValue) record.get("n")).setTapType(targetType);
        if (enforced)
            ((TapCodecsFilterManagerSchemaEnforced) manager).transformFromTapValueMap(record, source, target, transformed);
        else
            manager.transformFromTapValueMap(record, source, target);
        return record.get("n");
    }
}
