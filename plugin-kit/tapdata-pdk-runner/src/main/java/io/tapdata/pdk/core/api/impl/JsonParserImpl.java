package io.tapdata.pdk.core.api.impl;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.parser.Feature;
import com.alibaba.fastjson.parser.ParserConfig;
import com.alibaba.fastjson.parser.deserializer.ObjectDeserializer;
import com.alibaba.fastjson.parser.deserializer.JavaBeanDeserializer;
import com.alibaba.fastjson.serializer.SerializerFeature;
import com.alibaba.fastjson.serializer.ObjectSerializer;
import com.alibaba.fastjson.serializer.JavaBeanSerializer;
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
import java.util.concurrent.ConcurrentHashMap;

@Implementation(JsonParser.class)
public class JsonParserImpl implements JsonParser {
    // Numeric adapters stay local; other adapters come from live host registrations.
    private final SerializeConfig numberSerializeConfig = new SerializeConfig() {
        private final java.util.Map<ObjectSerializer, ObjectSerializer> beans = new ConcurrentHashMap<>();
        @Override
        public ObjectSerializer getObjectWriter(Class<?> clazz) {
            return getObjectWriter(clazz, true);
        }

        @Override
        public ObjectSerializer getObjectWriter(Class<?> clazz, boolean create) {
            if (clazz == TapNumberValue.class) return get(clazz);
            SerializeConfig global = SerializeConfig.getGlobalInstance();
            ObjectSerializer writer = global.getObjectWriter(clazz, create);
            // FieldSerializer caches the runtime writer: sharing a bean writer would
            // let the first caller choose numeric adapters for both configurations.
            if (writer != null && (writer.getClass() == JavaBeanSerializer.class
                    || writer.getClass().getName().startsWith("com.alibaba.fastjson.serializer.ASMSerializer_")))
                return beans.computeIfAbsent(writer, key -> new LocalBeanWriter((JavaBeanSerializer) key));
            return writer;
        }
    };
    private final ParserConfig numberParserConfig = newNumberParserConfig();
    private static final String TAG = JsonParserImpl.class.getSimpleName();

    private static ParserConfig newNumberParserConfig() {
        // Consult live host registrations before local bean caches.
        ParserConfig config = new ParserConfig() {
            private final java.util.Map<ObjectDeserializer, ObjectDeserializer> beans = new ConcurrentHashMap<>();

            private ObjectDeserializer localReader(ObjectDeserializer reader) {
                if (reader.getClass() == JavaBeanDeserializer.class
                        || reader.getClass().getName().startsWith("com.alibaba.fastjson.parser.deserializer.FastjsonASMDeserializer_"))
                    return beans.computeIfAbsent(reader, key -> new JavaBeanDeserializer(this,
                            ((JavaBeanDeserializer) key).beanInfo));
                return reader;
            }

            @Override
            public Class<?> checkAutoType(String typeName, Class<?> expectClass, int features) {
                // Use the host policy on every read, including changes made after construction.
                // The local numeric codec supplies a known expected class, without
                // registering a numeric adapter or allowlist in the host config.
                Class<?> expected = expectClass == null && TapNumberValue.class.getName().equals(typeName)
                        ? TapNumberValue.class : expectClass;
                return ParserConfig.getGlobalInstance().checkAutoType(typeName, expected, features);
            }

            @Override
            public ObjectDeserializer getDeserializer(Type type) {
                if (type == TapNumberValue.class) return super.getDeserializer(type);
                return localReader(ParserConfig.getGlobalInstance().getDeserializer(type));
            }

            @Override
            public ObjectDeserializer getDeserializer(Class<?> clazz, Type type) {
                if (clazz == TapNumberValue.class) return super.getDeserializer(clazz, type);
                return localReader(ParserConfig.getGlobalInstance().getDeserializer(clazz, type));
            }
        };
        config.putDeserializer(TapNumberValue.class, new TapNumberValueJsonCodec());
        return config;
    }

    private static final class LocalBeanWriter implements ObjectSerializer {
        // Fastjson 1.2.83 has no metadata/filter snapshot API. Copy only host
        // metadata and filter references; never share its runtime field caches.
        private static final java.lang.reflect.Field BEAN_INFO;
        private static final java.lang.reflect.Field[] FILTERS;
        static {
            try {
                BEAN_INFO = JavaBeanSerializer.class.getDeclaredField("beanInfo");
                BEAN_INFO.setAccessible(true);
                String[] names = {"beforeFilters", "afterFilters", "nameFilters", "propertyPreFilters",
                        "propertyFilters", "valueFilters", "contextValueFilters", "labelFilters", "writeDirect"};
                FILTERS = new java.lang.reflect.Field[names.length];
                for (int i = 0; i < names.length; i++) {
                    FILTERS[i] = com.alibaba.fastjson.serializer.SerializeFilterable.class.getDeclaredField(names[i]);
                    FILTERS[i].setAccessible(true);
                }
            } catch (ReflectiveOperationException e) {
                throw new ExceptionInInitializerError(e);
            }
        }

        private final JavaBeanSerializer host;
        private final ObjectSerializer local;

        LocalBeanWriter(JavaBeanSerializer host) {
            this.host = host;
            try {
                local = SerializeConfig.getGlobalInstance().createJavaBeanSerializer(
                        (com.alibaba.fastjson.serializer.SerializeBeanInfo) BEAN_INFO.get(host));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot isolate Fastjson bean writer", e);
            }
        }

        @Override
        public void write(com.alibaba.fastjson.serializer.JSONSerializer serializer, Object object,
                          Object fieldName, Type fieldType, int features) throws java.io.IOException {
            try {
                // Read fields directly: host get*Filters() lazily allocates lists and
                // disables ASM, which would itself change the host's output behavior.
                for (java.lang.reflect.Field field : FILTERS) field.set(local, field.get(host));
            } catch (IllegalAccessException e) {
                throw new IllegalStateException("Cannot retain Fastjson host filters", e);
            }
            local.write(serializer, object, fieldName, fieldType, features);
        }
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
        if (classLoader == null)
            return JSON.parseObject(json, DataMap.class, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
        // Host type checks use Fastjson's context-loader fallback. Scope an explicit
        // loader to this call without mutating the shared/global ParserConfig.
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try {
            thread.setContextClassLoader(classLoader);
            return JSON.parseObject(json, DataMap.class, numberParserConfig, Feature.OrderedField, Feature.DisableCircularReferenceDetect);
        } finally {
            thread.setContextClassLoader(previous);
        }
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
