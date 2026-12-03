package com.danielhw99.paymentmethod;

import static org.mockito.Mockito.*;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.csrf;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.auth.security.SecurityConfiguration;
import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.auth.security.SessionExpiryFilter;
import com.danielhw99.auth.remember.RememberCookies;
import com.danielhw99.auth.remember.RememberLoginService;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.config.ApiJsonConfiguration;
import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import com.danielhw99.common.web.TraceIdFilter;
import com.danielhw99.paymentmethod.api.PaymentMethodController;
import com.danielhw99.paymentmethod.api.PaymentMethodResponse;
import com.danielhw99.paymentmethod.service.PaymentMethodService;
import com.danielhw99.user.entity.User;
import com.danielhw99.user.repository.UserRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.mock.web.MockHttpSession;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

@WebMvcTest(PaymentMethodController.class)
@Import({SecurityConfiguration.class, RememberCookies.class, SecurityErrorWriter.class,
        ApiJsonConfiguration.class, TraceIdFilter.class})
class PaymentMethodMvcTest {
    @Autowired MockMvc mvc;
    @MockitoBean PaymentMethodService methods;
    @MockitoBean UserRepository users;
    @MockitoBean RememberLoginService remember;
    @MockitoBean AuthRateLimiter limiter;

    @BeforeEach void activeUser() {
        when(users.findById(7L)).thenAnswer(call -> {
            User user = mock(User.class);
            when(user.getId()).thenReturn(7L);
            return Optional.of(user);
        });
    }

    @Test void listUsesAuthenticatedOwnerAndReturnsItemsAndStringIdWithoutCache() throws Exception {
        when(methods.list(7L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE)).thenReturn(List.of(new PaymentMethodResponse(new ApiId(10L), "신용카드")));
        mvc.perform(get("/api/v1/payment-methods").param("direction", "expense").session(session()))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.items[0].id").value("10"))
                .andExpect(jsonPath("$.items[0].name").value("신용카드"));
        when(methods.list(7L, com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE)).thenReturn(List.of());
        mvc.perform(get("/api/v1/payment-methods").param("direction", "expense").session(session()))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
    }

    @Test void postAndPatchBindNameAndPrincipalAndReturn200() throws Exception {
        var result = new PaymentMethodResponse(new ApiId(10L), "Cash");
        when(methods.createOrReuse(7L, "Cash", com.danielhw99.paymentmethod.api.PaymentMethodDirection.EXPENSE)).thenReturn(result);
        when(methods.update(7L, 10L, "Cash")).thenReturn(result);
        mvc.perform(post("/api/v1/payment-methods").session(session()).with(csrf())
                .contentType("application/json").content("{\"name\":\"Cash\",\"direction\":\"expense\"}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.id").value("10"));
        mvc.perform(patch("/api/v1/payment-methods/10").session(session()).with(csrf())
                .contentType("application/json").content("{\"name\":\"Cash\"}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.name").value("Cash"));
    }

    @Test void malformedBodiesAndIdsNeverReachService() throws Exception {
        for (String body : List.of("{}", "{\"name\":null}", "{\"name\":\"\"}",
                "{\"name\":123}", "{\"name\":\"Cash\",\"userId\":8}")) {
            mvc.perform(post("/api/v1/payment-methods").session(session()).with(csrf())
                    .contentType("application/json").content(body)).andExpect(status().isBadRequest());
        }
        for (String id : List.of("0", "01", "nope", "9223372036854775808")) {
            mvc.perform(patch("/api/v1/payment-methods/" + id).session(session()).with(csrf())
                    .contentType("application/json").content("{\"name\":\"Cash\"}"))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(methods);
    }

    @Test void authenticationAndWriteCsrfAreRequired() throws Exception {
        mvc.perform(get("/api/v1/payment-methods")).andExpect(status().isUnauthorized());
        mvc.perform(post("/api/v1/payment-methods").session(session())
                .contentType("application/json").content("{\"name\":\"Cash\"}"))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        mvc.perform(patch("/api/v1/payment-methods/10").session(session())
                .contentType("application/json").content("{\"name\":\"Cash\"}"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(methods);
    }

    @Test void duplicateRenameUsesCommonFieldErrorResponse() throws Exception {
        when(methods.update(7L, 10L, "Cash"))
                .thenThrow(new ApiException(ErrorCode.CONFLICT, "name", "이미 사용 중인 이름입니다."));
        mvc.perform(patch("/api/v1/payment-methods/10").session(session()).with(csrf())
                .contentType("application/json").content("{\"name\":\"Cash\"}"))
                .andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("CONFLICT"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("name"))
                .andExpect(jsonPath("$.traceId").isNotEmpty());
    }

    @Test void deleteReturnsNoContentWithoutCacheAndUsesAuthenticatedOwner() throws Exception {
        mvc.perform(delete("/api/v1/payment-methods/10").session(session()).with(csrf()))
                .andExpect(status().isNoContent()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(content().string(""));
        verify(methods).delete(7L, 10L);
    }

    @Test void deleteRequiresAuthenticationCsrfAndCanonicalId() throws Exception {
        mvc.perform(delete("/api/v1/payment-methods/10").with(csrf()))
                .andExpect(status().isUnauthorized());
        mvc.perform(delete("/api/v1/payment-methods/10").session(session()))
                .andExpect(status().isForbidden()).andExpect(jsonPath("$.code").value("CSRF_INVALID"));
        for (String id : List.of("0", "01", "nope", "9223372036854775808")) {
            mvc.perform(delete("/api/v1/payment-methods/" + id).session(session()).with(csrf()))
                    .andExpect(status().isBadRequest());
        }
        verifyNoInteractions(methods);
    }

    @Test void deleteDoesNotExposeForeignOrMissingMethods() throws Exception {
        doThrow(new ApiException(ErrorCode.NOT_FOUND)).when(methods).delete(7L, 99L);
        mvc.perform(delete("/api/v1/payment-methods/99").session(session()).with(csrf()))
                .andExpect(status().isNotFound()).andExpect(jsonPath("$.code").value("NOT_FOUND"));
    }

    private MockHttpSession session() {
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
                new AuthPrincipal(7L, "owner@example.com", "Owner"), null, List.of()));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        session.setAttribute(SessionExpiryFilter.LOGIN_AT, Instant.now());
        session.setAttribute(SessionExpiryFilter.LAST_SEEN, Instant.now());
        return session;
    }
}
