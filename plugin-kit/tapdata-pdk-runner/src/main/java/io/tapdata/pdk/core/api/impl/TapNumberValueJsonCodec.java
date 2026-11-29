package io.tapdata.pdk.core.api.impl;

import com.alibaba.fastjson.JSONObject;
import com.alibaba.fastjson.JSONException;
import com.alibaba.fastjson.PropertyNamingStrategy;
import com.alibaba.fastjson.parser.Feature;
import com.alibaba.fastjson.parser.JSONToken;
import com.alibaba.fastjson.parser.DefaultJSONParser;
import com.alibaba.fastjson.parser.deserializer.ObjectDeserializer;
import com.alibaba.fastjson.serializer.JSONSerializer;
import com.alibaba.fastjson.serializer.ObjectSerializer;
import com.alibaba.fastjson.serializer.SerializeConfig;
import io.tapdata.entity.schema.type.TapNumber;
import io.tapdata.entity.schema.value.TapNumberValue;

import java.io.IOException;
import java.lang.reflect.Type;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;

/** Uses the full numeric payload instead of the legacy Double getter. */
final class TapNumberValueJsonCodec implements ObjectSerializer, ObjectDeserializer {
    @Override
    public void write(JSONSerializer serializer, Object object, Object fieldName, Type fieldType, int features) throws IOException {
        if (object == null) {
            serializer.writeNull();
            return;
        }
        TapNumberValue value = (TapNumberValue) object;
        Number number = value.getNumberValue();
        Map<String, Object> fields = new LinkedHashMap<>();
        fields.put("originValue", value.getOriginValue());
        fields.put("originType", value.getOriginType());
        fields.put("tapType", value.getTapType());
        if (number == null || number instanceof Double) {
            fields.put("value", number);
            // JSON cannot represent non-finite values as numeric literals.
            if (number != null && (!Double.isFinite(number.doubleValue())
                    || Double.doubleToRawLongBits(number.doubleValue()) == Double.doubleToRawLongBits(-0.0d))) {
                fields.put("value", numberObject(number));
                fields.put("numberType", "Double");
            }
        } else {
            String type = number.getClass().getSimpleName();
            fields.put("value", numberObject(number));
            fields.put("numberType", type);
        }
        serializer.out.write('{');
        boolean comma = false;
        if (serializer.isEnabled(com.alibaba.fastjson.serializer.SerializerFeature.WriteClassName)) {
            serializer.out.writeFieldName("@type");
            serializer.write(TapNumberValue.class.getName());
            comma = true;
        }
        for (Map.Entry<String, Object> entry : fields.entrySet()) {
            if (entry.getValue() == null && !serializer.isEnabled(com.alibaba.fastjson.serializer.SerializerFeature.WriteMapNullValue))
                continue;
            if (comma) serializer.out.write(',');
            PropertyNamingStrategy naming = SerializeConfig.getGlobalInstance().propertyNamingStrategy;
            serializer.out.writeFieldName(naming == null ? entry.getKey() : naming.translate(entry.getKey()));
            if ("value".equals(entry.getKey()) && entry.getValue() instanceof Map) {
                // Keep the numeric envelope independent of Java collection implementation names.
                serializer.out.write('{');
                serializer.out.writeFieldName("number");
                serializer.write(((Map<?, ?>) entry.getValue()).get("number"));
                serializer.out.write('}');
            } else {
                serializer.write(entry.getValue());
            }
            comma = true;
        }
        serializer.out.write('}');
    }

    private static Map<String, Object> numberObject(Number number) {
        Map<String, Object> encoded = new LinkedHashMap<>();
        encoded.put("number", number.toString());
        return encoded;
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T> T deserialze(DefaultJSONParser parser, Type type, Object fieldName) {
        JSONObject fields = readFields(parser);
        if (fields == null) return null;
        String numberType = (String) field(fields, "numberType");
        JSONObject encoded = numberType == null ? null : (JSONObject) field(fields, "value");
        if (numberType != null && (encoded == null || encoded.getString("number") == null))
            throw new JSONException("Missing value.number for numeric representation " + numberType);
        Object beanNumber = field(fields, "numberValue");
        Number number = numberType != null ? parse(numberType, encoded.getString("number"))
                : beanNumber instanceof Number ? (Number) beanNumber : com.alibaba.fastjson.util.TypeUtils.castToDouble(field(fields, "value"));
        TapNumberValue value = TapNumberValue.ofNumber(number);
        value.setOriginValue(field(fields, "originValue"));
        value.setOriginType((String) field(fields, "originType"));
        JSONObject tapType = (JSONObject) field(fields, "tapType");
        if (tapType != null) {
            // Use a fixed allowlist; never instantiate arbitrary @type values.
            Class<? extends TapNumber> tapClass = TapNumber.class;
            String className = tapType.getString("@type");
            if (io.tapdata.entity.schema.type.TapFloat.class.getName().equals(className)
                    || "TapFloat".equals(field(tapType, "typeName")))
                tapClass = io.tapdata.entity.schema.type.TapFloat.class;
            else if (io.tapdata.entity.schema.type.TapDouble.class.getName().equals(className)
                    || "TapDouble".equals(field(tapType, "typeName")))
                tapClass = io.tapdata.entity.schema.type.TapDouble.class;
            else if (io.tapdata.entity.schema.type.TapCoefficientFloat.class.getName().equals(className)
                    || "TapCoefficientFloat".equals(field(tapType, "typeName")))
                tapClass = io.tapdata.entity.schema.type.TapCoefficientFloat.class;
            tapType.remove("@type");
            value.setTapType(tapType.toJavaObject(tapClass));
        }
        return (T) value;
    }

    private static Object field(JSONObject fields, String name) {
        if (fields.containsKey(name)) return fields.get(name);
        // Accept historical camelCase as well as the host's current bean naming strategy.
        for (PropertyNamingStrategy naming : PropertyNamingStrategy.values()) {
            String translated = naming.translate(name);
            if (fields.containsKey(translated)) return fields.get(translated);
        }
        return null;
    }

    private static JSONObject readFields(DefaultJSONParser parser) {
        if (parser.lexer.token() == JSONToken.NULL) {
            parser.lexer.nextToken(JSONToken.COMMA);
            return null;
        }
        if (parser.lexer.token() != JSONToken.LBRACE && parser.lexer.token() != JSONToken.COMMA)
            throw new JSONException("Expected numeric object");
        JSONObject fields = new JSONObject(true);
        // Consume the outer @type as an ordinary field. Nested originValue keeps the
        // normal host parser; only schema metadata and the numeric envelope are raw.
        for (;;) {
            String key = parser.lexer.scanSymbol(parser.getSymbolTable());
            if (key == null) {
                if (parser.lexer.token() == JSONToken.RBRACE) {
                    parser.lexer.nextToken(JSONToken.COMMA);
                    return fields;
                }
                if (parser.lexer.token() == JSONToken.COMMA && parser.lexer.isEnabled(Feature.AllowArbitraryCommas))
                    continue;
                throw new JSONException("Expected numeric field name");
            }
            parser.lexer.nextTokenWithColon();
            boolean disabled = parser.lexer.isEnabled(Feature.DisableSpecialKeyDetect);
            boolean useBigDecimal = parser.lexer.isEnabled(Feature.UseBigDecimal);
            boolean exactBeanNumber = isField(key, "numberValue");
            boolean raw = isField(key, "value") || isField(key, "tapType");
            if (exactBeanNumber) parser.lexer.config(Feature.UseBigDecimal, true);
            if (raw) parser.lexer.config(Feature.DisableSpecialKeyDetect, true);
            try {
                fields.put(key, parser.parse(key));
            } finally {
                if (raw) parser.lexer.config(Feature.DisableSpecialKeyDetect, disabled);
                if (exactBeanNumber) parser.lexer.config(Feature.UseBigDecimal, useBigDecimal);
            }
            if (parser.lexer.token() == JSONToken.RBRACE) {
                parser.lexer.nextToken(JSONToken.COMMA);
                return fields;
            }
            if (parser.lexer.token() != JSONToken.COMMA)
                throw new JSONException("Expected comma in numeric object");
        }
    }

    private static boolean isField(String key, String name) {
        if (key.equals(name)) return true;
        for (PropertyNamingStrategy naming : PropertyNamingStrategy.values())
            if (key.equals(naming.translate(name))) return true;
        return false;
    }

    private static Number parse(String type, String value) {
        if (value == null) return null;
        switch (type) {
            case "BigDecimal": return new BigDecimal(value);
            case "BigInteger": return new BigInteger(value);
            case "Long": return Long.valueOf(value);
            case "Integer": return Integer.valueOf(value);
            case "Short": return Short.valueOf(value);
            case "Byte": return Byte.valueOf(value);
            case "Float": return Float.valueOf(value);
            case "Double": return Double.valueOf(value);
            default: throw new IllegalArgumentException("Unsupported numeric representation: " + type);
        }
    }

    @Override
    public int getFastMatchToken() {
        return JSONToken.LBRACE;
    }
}
