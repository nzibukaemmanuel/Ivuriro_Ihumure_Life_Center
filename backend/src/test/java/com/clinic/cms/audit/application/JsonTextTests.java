package com.clinic.cms.audit.application;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

class JsonTextTests {

    @Test
    void nullAndEmptyMapsProduceNoJson() {
        assertThat(JsonText.object(null)).isNull();
        assertThat(JsonText.object(Map.of())).isNull();
    }

    @Test
    void writesFlatObjectInInsertionOrder() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("b", "2");
        m.put("a", "1");
        assertThat(JsonText.object(m)).isEqualTo("{\"b\":\"2\",\"a\":\"1\"}");
    }

    @Test
    void escapesQuotesBackslashesAndControlCharacters() {
        String json = JsonText.object(Map.of("k", "say \"hi\" \\ \n\t\u0001"));
        assertThat(json).isEqualTo("{\"k\":\"say \\\"hi\\\" \\\\ \\n\\t\\u0001\"}");
    }

    @Test
    void writesNullValuesAsJsonNull() {
        Map<String, String> m = new LinkedHashMap<>();
        m.put("k", null);
        assertThat(JsonText.object(m)).isEqualTo("{\"k\":null}");
    }
}
