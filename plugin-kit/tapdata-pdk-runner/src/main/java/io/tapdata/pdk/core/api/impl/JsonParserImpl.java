package io.tapdata.pdk.core.api.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.parser.Feature;
import com.alibaba.fastjson.parser.ParserConfig;
import com.alibaba.fastjson.parser.deserializer.ObjectDeserializer;
import com.alibaba.fastjson.serializer.SerializerFeature;
import com.alibaba.fastjson.serializer.ObjectSerializer;
import com.alibaba.fastjson.serializer.SerializeConfig;
import io.tapdata.entity.schema.value.TapNumberValue;
import io.tapdata.entity.annotations.Implementation;
import io.tapdata.entity.logger.TapLogger;
import io.tapdata.entity.schema.type.TapType;
import io.tapdata.entity.utils.DataMap;
import io.tapdata.entity.utils.JsonParser;
import io.tapdata.entity.utils.TypeHolder;
import io.tapdata.pdk.core.utils.TapConstants;

import java.lang.reflect.Type;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

@Implementation(JsonParser.class)
public class JsonParserImpl implements JsonParser {
    // Numeric adapters stay local; other adapters come from live host registrations.
    private final SerializeConfig numberSerializeConfig = new SerializeConfig() {
        @Override
        public ObjectSerializer getObjectWriter(Class<?> clazz) {
            return getObjectWriter(clazz, true);
        }

        @Override
        public ObjectSerializer getObjectWriter(Class<?> clazz, boolean create) {
            // Delegate bean creation as well as adapter lookup so the host's naming
            // strategy, filters and live writer replacements retain their old behavior.
            return clazz == TapNumberValue.class ? get(clazz)
                    : SerializeConfig.getGlobalInstance().getObjectWriter(clazz, create);
        }
    };
    private final ParserConfig numberParserConfig = newNumberParserConfig();
    private static final String TAG = JsonParserImpl.class.getSimpleName();

    private static ParserConfig newNumberParserConfig() {
        // Consult live host registrations before local bean caches.
        ParserConfig config = new ParserConfig() {
            private final Set<String> resolvedNames = ConcurrentHashMap.newKeySet();

            @Override
            public Class<?> checkAutoType(String typeName, Class<?> expectClass, int features) {
                // Mirror a host registration only on first resolution, never on the hot
                // path. Keep Fastjson's safety/expected-class checks on every read.
                if (typeName != null && !resolvedNames.contains(typeName)) {
                    synchronized (this) {
                        if (!resolvedNames.contains(typeName)) {
                            ParserConfig global = ParserConfig.getGlobalInstance();
                            Class<?> registered = global.getDeserializers().findClass(typeName);
                            if (registered != null && registered != TapNumberValue.class)
                                putDeserializer(registered, global.getDeserializers().get(registered));
                            Class<?> resolved = super.checkAutoType(typeName, expectClass, features);
                            if (resolved != null) resolvedNames.add(typeName);
                            return resolved;
                        }
                    }
                }
                return super.checkAutoType(typeName, expectClass, features);
            }

            @Override
            public ObjectDeserializer getDeserializer(Type type) {
                if (type == TapNumberValue.class) return super.getDeserializer(type);
                ObjectDeserializer registered = ParserConfig.getGlobalInstance().getDeserializers().get(type);
                return registered != null ? registered : super.getDeserializer(type);
            }

            @Override
            public ObjectDeserializer getDeserializer(Class<?> clazz, Type type) {
                if (clazz == TapNumberValue.class) return super.getDeserializer(clazz, type);
                ObjectDeserializer registered = ParserConfig.getGlobalInstance().getDeserializers().get(type);
                if (registered == null)
                    registered = ParserConfig.getGlobalInstance().getDeserializers().get(clazz);
                return registered != null ? registered : super.getDeserializer(clazz, type);
            }
        };
        config.putDeserializer(TapNumberValue.class, new TapNumberValueJsonCodec());
        return config;
    }

    public JsonParser configGlobalAbstractClassDetectors(Class<?> type, List<AbstractClassDetector> abstractClassDetectors) {
        ParserConfig.global.putDeserializer(type, new AbstractResultDeserializer(abstractClassDetectors));
        return this;
    }

    public JsonParserImpl() {
        configGlobalAbstractClassDetectors(TapType.class, TapConstants.abstractClassDetectors);
        ParserConfig.global.putDeserializer(Instant.class, new InstantDeserialize());
        TapNumberValueJsonCodec numberCodec = new TapNumberValueJsonCodec();
        numberSerializeConfig.put(TapNumberValue.class, numberCodec);
    }

    @Override
    public String toJsonWithClass(Object obj) {
        return JSON.toJSONString(obj, numberSerializeConfig, SerializerFeature.WriteClassName, SerializerFeature.DisableCircularReferenceDetect);
    }

    @Override
    public Object fromJsonWithClass(String json) {
        return fromJsonWithClass(json, null);
    }

    @Override
    public Object fromJsonWithClass(String json, ClassLoader classLoader) {
        // Keep per-call class loaders out of the shared config.
        ParserConfig parserConfig = classLoader == null ? numberParserConfig : newNumberParserConfig();
        if (classLoader != null)
            parserConfig.setDefaultClassLoader(classLoader);
        return JSON.parseObject(json, DataMap.class, parserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    @Override
    public String toJson(Object obj, ToJsonFeature... features) {
        List<SerializerFeature> features1 = new ArrayList<>();
        features1.add(SerializerFeature.DisableCircularReferenceDetect);
        if(features != null) {
            for(ToJsonFeature feature : features) {
                switch (feature) {
                    case PrettyFormat:
                        features1.add(SerializerFeature.PrettyFormat);
                        break;
                    case WriteMapNullValue:
                        features1.add(SerializerFeature.WriteMapNullValue);
                        break;
                    default:
                        TapLogger.warn(TAG, "Unsupported ToJsonFeature {}", feature);
                        break;
                }
            }
        }
        SerializerFeature[] serializerFeatures = new SerializerFeature[features1.size()];
        features1.toArray(serializerFeatures);
        return JSON.toJSONString(obj, numberSerializeConfig, serializerFeatures);
    }

    @Override
    public byte[] toJsonBytes(Object obj, ToJsonFeature... features) {
        if (features != null && features.length > 0) {
            return JSON.toJSONBytes(obj, numberSerializeConfig, SerializerFeature.DisableCircularReferenceDetect, SerializerFeature.WriteMapNullValue);
        } else {
            return JSON.toJSONBytes(obj, numberSerializeConfig, SerializerFeature.DisableCircularReferenceDetect);
        }
    }

    @Override
    public <T> T fromJsonBytes(byte[] jsonBytes, Class<T> clazz) {
        return JSON.parseObject(jsonBytes, java.nio.charset.StandardCharsets.UTF_8, clazz, numberParserConfig, null, JSON.DEFAULT_PARSER_FEATURE, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    @Override
    public DataMap fromJsonObject(String json) {
        return JSON.parseObject(json, DataMap.class, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }
    @Override
    public List<?> fromJsonArray(String json) {
        return JSON.parseObject(json, List.class, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    @Override
    public Object fromJson(String json) {
        return JSON.parseObject(json, Object.class, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    @Override
    public <T> T fromJson(String json, Type clazz) {
        return JSON.parseObject(json, clazz, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    @Override
    public <T> T fromJson(String json, Class<T> clazz) {
        return JSON.parseObject(json, clazz, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    /**
     * Recommend to use JsonParser#configGlobalAbstractClassDetectors for better performance.
     * And use the fromJson method without List<AbstractClassDetector> abstractClassDetectors
     *
     * @param json
     * @param clazz
     * @param abstractClassDetectors
     * @return
     * @param <T>
     */
    @Override
    @Deprecated
    public <T> T fromJson(String json, Class<T> clazz, List<AbstractClassDetector> abstractClassDetectors) {
        return JSON.parseObject(json, clazz, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    @Override
    public <T> T fromJson(String json, TypeHolder<T> typeHolder) {
        return JSON.parseObject(json, typeHolder.getType(), numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

    @Override
    public <T> T fromJson(String json, TypeHolder<T> typeHolder, List<AbstractClassDetector> abstractClassDetectors) {
        return JSON.parseObject(json, typeHolder.getType(), numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
    }

}
