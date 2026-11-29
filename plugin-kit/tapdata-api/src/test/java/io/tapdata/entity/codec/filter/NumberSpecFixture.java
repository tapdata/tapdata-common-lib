package io.tapdata.entity.codec.filter;

import com.alibaba.fastjson.JSON;
import com.alibaba.fastjson.JSONObject;

import java.io.IOException;
import java.io.InputStream;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

/** One connector-spec inventory shared by the matrix and focused regression tests. */
final class NumberSpecFixture {
    private NumberSpecFixture() {}

    static List<JSONObject> load() {
        try (InputStream input = NumberSpecFixture.class.getResourceAsStream("/compat/number-specs.json")) {
            assertNotNull(input, "Missing numeric spec inventory");
            List<JSONObject> specs = JSON.parseArray(new String(input.readAllBytes(), StandardCharsets.UTF_8), JSONObject.class);
            assertEquals(771, specs.size(), "Regenerate the inventory when connector specs change");
            return specs;
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }

    static JSONObject find(String path, String expression) {
        return load().stream().filter(spec -> spec.getString("path").contains("/" + path)
                && expression.equals(spec.getString("expression"))).findFirst()
                .orElseThrow(() -> new AssertionError("Missing numeric spec: " + path + expression));
    }
}
