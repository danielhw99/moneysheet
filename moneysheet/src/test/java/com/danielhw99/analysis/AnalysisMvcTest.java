package com.danielhw99.analysis;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.util.List;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.auth.security.SecurityConfiguration;
import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.auth.security.SessionExpiryFilter;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.common.config.ApiJsonConfiguration;
import com.danielhw99.common.web.TraceIdFilter;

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

@WebMvcTest(com.danielhw99.analysis.api.AnalysisController.class)
@Import({SecurityConfiguration.class,com.danielhw99.auth.remember.RememberCookies.class, SecurityErrorWriter.class, ApiJsonConfiguration.class, TraceIdFilter.class})
class AnalysisMvcTest {
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.danielhw99.auth.remember.RememberLoginService remember;

 @org.springframework.test.context.bean.override.mockito.MockitoBean com.danielhw99.idempotency.IdempotentWrites writes;
 @org.springframework.test.context.bean.override.mockito.MockitoBean com.danielhw99.user.repository.UserRepository sessionUsers;
 @org.junit.jupiter.api.BeforeEach void activeSessionUser(){
  org.mockito.Mockito.when(sessionUsers.findById(org.mockito.ArgumentMatchers.anyLong())).thenAnswer(call->{
   var user=org.mockito.Mockito.mock(com.danielhw99.user.entity.User.class);
   org.mockito.Mockito.when(user.getId()).thenReturn(call.getArgument(0));
   return java.util.Optional.of(user);
  });
 }

    @Autowired
    MockMvc mvc;
    @MockitoBean
    com.danielhw99.analysis.service.AnalysisService service;
    @MockitoBean
    AuthRateLimiter limiter;

    final java.time.YearMonth month=java.time.YearMonth.of(2026,12);
    final String path="/api/v1/months/2026-12/analysis";
    @Test void authenticatedGetReturnsDirectNoStoreDtosAndExplicitNulls() throws Exception {
        when(service.months(7L)).thenReturn(new com.danielhw99.analysis.api.AnalysisDtos.Months(List.of()));
        mvc.perform(get("/api/v1/analysis/months").session(session(7L))).andExpect(status().isOk())
                .andExpect(header().string("Cache-Control","no-store")).andExpect(jsonPath("$.items").isEmpty());
        when(service.transactions(7L,month,com.danielhw99.transaction.api.TransactionDirectionValue.EXPENSE,
                com.danielhw99.analysis.api.TransactionAnalysisGroup.PAYMENT_METHOD)).thenReturn(
                new com.danielhw99.analysis.api.AnalysisDtos.Transactions(month,com.danielhw99.transaction.api.TransactionDirectionValue.EXPENSE,
                        com.danielhw99.analysis.api.TransactionAnalysisGroup.PAYMENT_METHOD,10,List.of(new com.danielhw99.analysis.api.AnalysisDtos.Group(null,"미지정",10))));
        mvc.perform(get(path+"/transactions").session(session(7L)).param("direction","expense").param("groupBy","paymentMethod"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.direction").value("expense")).andExpect(jsonPath("$.groupBy").value("paymentMethod"))
                .andExpect(jsonPath("$.rows[0].id").hasJsonPath()).andExpect(jsonPath("$.rows[0].id").value(org.hamcrest.Matchers.nullValue()));
        when(service.fixedPayments(7L,month,com.danielhw99.analysis.api.FixedAnalysisGroup.PAYMENT_METHOD)).thenReturn(
                new com.danielhw99.analysis.api.AnalysisDtos.FixedPayments(month,com.danielhw99.analysis.api.FixedAnalysisGroup.PAYMENT_METHOD,
                        100,10,90,List.of(new com.danielhw99.analysis.api.AnalysisDtos.FixedGroup(new ApiId(5L),"Cash",10,null,null))));
        mvc.perform(get(path+"/fixed-payments").session(session(7L)).param("groupBy","paymentMethod"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control","no-store"))
                .andExpect(jsonPath("$.rows[0].id").value("5")).andExpect(jsonPath("$.rows[0].budget").value(org.hamcrest.Matchers.nullValue()));
    }
    @Test void everyRouteRequiresAuthentication() throws Exception {
        for(String route:List.of("/api/v1/analysis/months",path,path+"/transactions?direction=expense&groupBy=category",path+"/fixed-payments?groupBy=budgetItem"))
            mvc.perform(get(route)).andExpect(status().isUnauthorized());
    }
    @Test void queryParametersAndMonthsUseStrictContract() throws Exception {
        for(String query:List.of("?groupBy=category","?direction=expense","?direction=EXPENSE&groupBy=category",
                "?direction=expense&groupBy=CATEGORY","?direction=income&groupBy=budgetItem"))
            mvc.perform(get(path+"/transactions"+query).session(session(7L))).andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
        for(String selected:List.of("2026-13","2026-2","26-12"))
            mvc.perform(get(path.replace("2026-12",selected)).session(session(7L))).andExpect(status().isBadRequest());
        mvc.perform(get(path+"/fixed-payments").session(session(7L))).andExpect(status().isBadRequest());
        mvc.perform(get(path+"/fixed-payments").session(session(7L)).param("groupBy","category")).andExpect(status().isBadRequest());
    }
    @Test void notReadyRetains409ErrorContract() throws Exception {
        when(service.overview(7L,month)).thenThrow(new com.danielhw99.common.error.ApiException(com.danielhw99.common.error.ErrorCode.BUDGET_NOT_READY));
        mvc.perform(get(path).session(session(7L))).andExpect(status().isConflict()).andExpect(jsonPath("$.code").value("BUDGET_NOT_READY"));
    }
    private MockHttpSession session(Long userId) {
        var principal = new AuthPrincipal(userId, "user@example.com", "User");
        var context = SecurityContextHolder.createEmptyContext();
        context.setAuthentication(UsernamePasswordAuthenticationToken.authenticated(principal, null, List.of()));
        var session = new MockHttpSession();
        session.setAttribute(HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY, context);
        session.setAttribute(SessionExpiryFilter.LOGIN_AT, Instant.now());
        session.setAttribute(SessionExpiryFilter.LAST_SEEN, Instant.now());
        return session;
    }
}
