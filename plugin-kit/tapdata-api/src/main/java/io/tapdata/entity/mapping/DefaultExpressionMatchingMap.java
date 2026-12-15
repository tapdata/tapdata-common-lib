
package io.tapdata.entity.mapping;

import io.tapdata.entity.mapping.type.TapMapping;
import io.tapdata.entity.mapping.type.TapNumberMapping;
import io.tapdata.entity.utils.DataMap;
import io.tapdata.entity.utils.InstanceFactory;
import io.tapdata.entity.utils.JsonParser;
import io.tapdata.entity.utils.TypeHolder;

import java.util.Map;

public class DefaultExpressionMatchingMap extends ExpressionMatchingMap<DataMap> {
    public DefaultExpressionMatchingMap(Map<String, DataMap> map) {
        super(map);
        this.setValueFilter(defaultMap -> {
            TapMapping tapMapping = (TapMapping) defaultMap.get(TapMapping.FIELD_TYPE_MAPPING);
            if(tapMapping == null) {
                defaultMap.put(TapMapping.FIELD_TYPE_MAPPING, TapMapping.build(defaultMap));
            }
        });
    }

    public static DefaultExpressionMatchingMap map(String json) {
        return new DefaultExpressionMatchingMap(InstanceFactory.instance(JsonParser.class).fromJson(json, new TypeHolder<Map<String, DataMap>>(){}));
    }

    public static DefaultExpressionMatchingMap map(Map<String, DataMap> map) {
        return new DefaultExpressionMatchingMap(map);
    }

    @Override
    protected boolean hasConvertibleParameters(TypeExprResult<DataMap> result) {
        Object mapping = result.getValue().get(TapMapping.FIELD_TYPE_MAPPING);
        if (mapping == null || mapping.getClass() != TapNumberMapping.class) {
            return true;
        }

        Map<String, String> params = result.getParams();
        return isIntParameter(params.get(TapNumberMapping.KEY_PRECISION))
                && isIntParameter(params.get(TapNumberMapping.KEY_SCALE));
    }

    // Match Integer.parseInt(value.trim()), including signed scales, without throwing on a rejected candidate.
    private static boolean isIntParameter(String value) {
        if (value == null) {
            return true;
        }
        String digits = value.trim();
        if (digits.isEmpty()) {
            return false;
        }

        char first = digits.charAt(0);
        int start = first == '-' || first == '+' ? 1 : 0;
        long limit = first == '-' ? -(long) Integer.MIN_VALUE : Integer.MAX_VALUE;
        long magnitude = 0;
        for (int index = start; index < digits.length(); index++) {
            int digit = Character.digit(digits.charAt(index), 10);
            if (digit < 0) {
                return false;
            }
            magnitude = magnitude * 10 + digit;
            if (magnitude > limit) {
                return false;
            }
        }
        return start < digits.length();
    }
}
