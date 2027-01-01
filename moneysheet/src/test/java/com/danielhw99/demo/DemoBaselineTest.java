package com.danielhw99.demo;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import jakarta.persistence.EntityManager;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.core.RowMapper;
import tools.jackson.databind.json.JsonMapper;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class DemoBaselineTest {
    @ParameterizedTest
    @ValueSource(ints = {0, 1})
    @SuppressWarnings("unchecked")
    void captureUsesPersistedJsonSizeAtEightMiBBoundary(int extraByte) {
        long owner = 7L;
        var jdbc = mock(JdbcTemplate.class);
        var compact = new AtomicReference<String>();
        when(jdbc.query(anyString(), any(RowMapper.class), eq(owner))).thenReturn(List.of());
        doAnswer(call -> {
            compact.set(call.getArgument(2, String.class));
            return 1;
        }).when(jdbc).update(anyString(), eq(owner), anyString());
        when(jdbc.queryForObject(anyString(), eq(String.class), eq(owner))).thenAnswer(call -> {
            String payload = compact.get();
            int padding = 8 * 1024 * 1024 - payload.getBytes(StandardCharsets.UTF_8).length + extraByte;
            // Valid JSON with additional formatting, representing the DB's normalized response.
            return payload + " ".repeat(padding);
        });
        var baseline = new DemoBaseline(jdbc, JsonMapper.builder().build(), mock(EntityManager.class));
        if (extraByte == 0) {
            assertThatCode(() -> baseline.capture(owner)).doesNotThrowAnyException();
        } else {
            assertThatThrownBy(() -> baseline.capture(owner)).isInstanceOf(ApiException.class)
                    .extracting("errorCode").isEqualTo(ErrorCode.VALIDATION);
        }
    }
}
