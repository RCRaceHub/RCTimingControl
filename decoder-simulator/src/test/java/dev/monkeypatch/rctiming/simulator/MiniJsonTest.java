package dev.monkeypatch.rctiming.simulator;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class MiniJsonTest {

    @SuppressWarnings("unchecked")
    @Test
    void readsObjectsArraysAndScalars() {
        Map<?, ?> m = (Map<?, ?>) MiniJson.parse(
                "{\"id\": 12, \"name\":\"A \\\"B\\\"\", \"ok\":true,\"none\":null,\"t\":[\"1\",\"2\"],\"e\":[],\"o\":{}}");
        assertThat(((Number) m.get("id")).longValue()).isEqualTo(12);
        assertThat(m.get("name")).isEqualTo("A \"B\"");
        assertThat(m.get("ok")).isEqualTo(true);
        assertThat(m.get("none")).isNull();
        assertThat((List<Object>) m.get("t")).containsExactly("1", "2");
    }

    @Test
    void rejectsBadInput() {
        assertThatThrownBy(() -> MiniJson.parse("{\"a\":}")).isInstanceOf(RuntimeException.class);
        assertThatThrownBy(() -> MiniJson.parse("[1] x")).isInstanceOf(IllegalArgumentException.class);
    }
}
