package io.tapdata.pdk.core.api.impl.serialize;

import io.tapdata.entity.error.CoreException;
import io.tapdata.entity.error.TapAPIErrorCodes;
import io.tapdata.entity.utils.ObjectSerializable;
import io.tapdata.pdk.core.api.impl.JsonParserImpl;
import org.bson.BsonBinary;
import org.bson.BsonDocument;
import org.bson.BsonString;
import org.bson.RawBsonDocument;
import org.bson.codecs.BsonDocumentCodec;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.Field;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ObjectSerializableImplV2BsonTest {
    private final ObjectSerializableImplV2 codec = new ObjectSerializableImplV2();

    @BeforeEach
    void setUp() throws Exception {
        Field parser = ObjectSerializableImplV2.class.getDeclaredField("jsonParser");
        parser.setAccessible(true);
        parser.set(codec, new JsonParserImpl());
    }

    @Test
    void restoresBusinessAndIdleOffsetsWithoutChangingFieldOrder() {
        BsonDocument idle = new BsonDocument("_data", new BsonString("8266AABBCC"));
        assertEquals(idle, codec.toObject(codec.fromObject(idle)));
        for (byte type : new byte[]{0, 4, (byte) 0x80, (byte) 0xff}) {
            for (byte[] data : new byte[][]{{64}, {}, {0, -1, 127, -128}}) {
                BsonDocument token = idle.clone().append("_typeBits", new BsonBinary(type, data));
                Map<String, Object> envelope = new LinkedHashMap<>();
                envelope.put("cdcOffset", token);
                envelope.put("mongo_cdc_offset_flag", true);
                Map<?, ?> restored = (Map<?, ?>) codec.toObject(codec.fromObject(envelope), null, true);
                BsonDocument actual = (BsonDocument) restored.get("cdcOffset");
                assertIterableEquals(token.keySet(), actual.keySet());
                assertEquals(token, actual);
                assertEquals(type, actual.getBinary("_typeBits").getType());
                assertArrayEquals(data, actual.getBinary("_typeBits").getData());
            }
        }
    }

    @Test
    void restoresLegacyRawDocumentAsOrderedMap() {
        BsonDocument token = new BsonDocument("_data", new BsonString("8266AABBCC"))
                .append("_typeBits", new BsonBinary(new byte[]{64}));
        RawBsonDocument raw = new RawBsonDocument(token, new BsonDocumentCodec());
        Map<?, ?> restored = (Map<?, ?>) codec.toObject(codec.fromObject(raw));
        assertIterableEquals(token.keySet(), restored.keySet());
        assertEquals(token.get("_typeBits"), restored.get("_typeBits"));
    }

    @Test
    void readsOldJsonUsingTheConnectorClassLoader() throws Exception {
        URL resource = BsonBinary.class.getResource("BsonBinary.class");
        assertNotNull(resource, "BSON driver class resource is required for the isolated loader");
        URL driver = new URL(resource, "../../");
        try (URLClassLoader first = new URLClassLoader(new URL[]{driver}, null);
             URLClassLoader second = new URLClassLoader(new URL[]{driver}, null)) {
            byte[] bytes = legacyBinary("{\"bsonType\":\"BINARY\",\"data\":\"QA==\",\"type\":0}");
            for (ClassLoader plugin : new ClassLoader[]{first, second, first}) {
                Object restored = codec.toObject(bytes, new ObjectSerializable.ToObjectOptions().classLoader(plugin), true);
                assertSame(plugin.loadClass("org.bson.BsonBinary"), restored.getClass());
                assertArrayEquals(new byte[]{64}, (byte[]) restored.getClass().getMethod("getData").invoke(restored));
            }
            assertEquals(new BsonBinary(new byte[]{64}), codec.toObject(bytes));
        }
    }

    @Test
    void rejectsMalformedBinaryWithoutEchoingPayload() throws Exception {
        for (String json : new String[]{"{\"type\":0,\"data\":\"private-value", "null", "{}", "{\"type\":0}", "{\"data\":\"QA==\"}",
                "{\"type\":256,\"data\":\"QA==\"}", "{\"type\":1.5,\"data\":\"QA==\"}",
                "{\"type\":0,\"data\":123}", "{\"type\":0,\"data\":\"private-value!\"}"}) {
            byte[] bytes = legacyBinary(json);
            CoreException error = assertThrows(CoreException.class, () -> codec.toObject(bytes));
            assertEquals(TapAPIErrorCodes.PARSE_DOCUMENT_FAILED, error.getCode());
            assertFalse(error.getMessage().contains("private-value"));
            assertNull(error.getCause(), "The original parser exception may include stored offset data");
        }
    }

    // Freeze the V2 wire envelope independently of the current writer.
    private byte[] legacyBinary(String json) throws IOException {
        ByteArrayOutputStream buffer = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(buffer)) {
            out.writeByte(-128);
            out.writeByte(1);
            out.writeByte(ObjectSerializableImplV2.TYPE_JSON);
            out.writeUTF("org.bson.BsonBinary");
            byte[] data = json.getBytes(StandardCharsets.UTF_8);
            out.writeInt(data.length);
            out.write(data);
        }
        return buffer.toByteArray();
    }
}
