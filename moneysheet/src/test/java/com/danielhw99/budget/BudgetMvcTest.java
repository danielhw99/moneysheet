package com.danielhw99.budget;

import static org.mockito.Mockito.when;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.argThat;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.mockito.ArgumentMatchers.any;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.time.Instant;
import java.time.YearMonth;
import java.util.List;

import com.danielhw99.auth.security.AuthPrincipal;
import com.danielhw99.auth.security.AuthRateLimiter;
import com.danielhw99.auth.security.SecurityConfiguration;
import com.danielhw99.auth.security.SecurityErrorWriter;
import com.danielhw99.auth.security.SessionExpiryFilter;
import com.danielhw99.common.api.ApiId;
import com.danielhw99.budget.api.BudgetController;
import com.danielhw99.budget.api.BudgetDtos;
import com.danielhw99.budget.service.BudgetService;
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
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors;

@WebMvcTest(BudgetController.class)
@Import({SecurityConfiguration.class,com.danielhw99.auth.remember.RememberCookies.class, SecurityErrorWriter.class, ApiJsonConfiguration.class, TraceIdFilter.class})
class BudgetMvcTest {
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
    BudgetService budgets;
    @MockitoBean
    AuthRateLimiter limiter;

    @Test void invalidJsonReturnsValidationOnBothSetupContracts() throws Exception {
        for(String version:List.of("v1","v2")) {
            for(String body:List.of("{", "{\"items\":}", "not-json")) {
                mvc.perform(put("/api/"+version+"/months/2026-11/budget-setup").session(session(7L))
                        .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON)
                        .content(body)).andExpect(status().isBadRequest())
                        .andExpect(jsonPath("$.code").value("VALIDATION"));
            }
        }
        verifyNoInteractions(budgets);
    }

    @Test void setupPreservesNamesWhenRewritingExplicitRequestCharsets() throws Exception {
        for(String version:List.of("v1","v2")) {
            for(var charset:List.of(java.nio.charset.StandardCharsets.UTF_8,
                    java.nio.charset.Charset.forName("EUC-KR"),java.nio.charset.StandardCharsets.UTF_16LE)) {
                org.mockito.Mockito.clearInvocations(budgets);
                String key=version.equals("v1")?"food":"livingBudget";
                String input="{\"items\":[{\"id\":null,\"name\":\"관리비 한글\",\"categoryId\":null,\"amount\":100}],\""+key+"StartDate\":\"2026-11-01\",\""+key+"\":{\"paymentMode\":\"monthStart\",\"weekday\":1,\"saturday\":2,\"sunday\":3}}";
                mvc.perform(put("/api/"+version+"/months/2026-11/budget-setup").session(session(7L))
                        .with(SecurityMockMvcRequestPostProcessors.csrf())
                        .contentType(new MediaType(MediaType.APPLICATION_JSON,charset))
                        .content(input.getBytes(charset))).andExpect(status().isOk());
                verify(budgets).setup(eq(7L),eq(YearMonth.of(2026,11)),
                        argThat(value->value.items().getFirst().name().equals("관리비 한글")
                                && value.livingBudget().weekday()==1L
                                && value.livingBudgetStartDate().equals(java.time.LocalDate.of(2026,11,1))));
            }
        }
    }

    @Test void bothApiGenerationsStillRequireSessionAndCsrf() throws Exception {
        for(String version:List.of("v1","v2")) {
            mvc.perform(get("/api/"+version+"/months/2026-11/budget")).andExpect(status().isUnauthorized());
            mvc.perform(put("/api/"+version+"/months/2026-11/living-budget").session(session(7L))
                    .contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        verifyNoInteractions(budgets);
    }

    @Test void legacySetupAndResponseKeepOldNamesWhileV2UsesCanonicalNames() throws Exception {
        var month=YearMonth.of(2026,11);
        var result=new BudgetDtos.Summary("2026-11","ready",List.of(),
                new BudgetDtos.LivingBudget(1L,2L,3L),0L,
                new BudgetDtos.LivingBudgetSummary(60L,List.of(20L,20L,20L)),month.atDay(1));
        when(budgets.setup(eq(7L),eq(month),any())).thenReturn(result);
        when(budgets.get(7L,month)).thenReturn(result);
        mvc.perform(put("/api/v1/months/2026-11/budget-setup").session(session(7L))
                .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[],\"foodStartDate\":\"2026-11-01\",\"food\":{\"paymentMode\":\"threeInstallments\",\"weekday\":1,\"saturday\":2,\"sunday\":3}}"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.food.weekday").value(1))
                .andExpect(jsonPath("$.foodSummary.total").value(60))
                .andExpect(jsonPath("$.livingBudget").doesNotExist());
        mvc.perform(get("/api/v2/months/2026-11/budget").session(session(7L)))
                .andExpect(status().isOk()).andExpect(jsonPath("$.livingBudget.weekday").value(1))
                .andExpect(jsonPath("$.livingBudgetSummary.total").value(60))
                .andExpect(jsonPath("$.food").doesNotExist());
    }

    @Test void conflictingAliasesAndLegacyFieldsOnV2AreRejectedBeforeService() throws Exception {
        String values="{\"paymentMode\":\"monthStart\",\"weekday\":1,\"saturday\":1,\"sunday\":1}";
        for(String path:List.of("/api/v1/","/api/v2/")) {
            mvc.perform(put(path+"months/2026-11/budget-setup").session(session(7L))
                    .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON)
                    .content("{\"items\":[],\"livingBudgetStartDate\":\"2026-11-01\",\"food\":"+values+",\"livingBudget\":"+values+"}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
        }
        mvc.perform(put("/api/v2/months/2026-11/budget-setup").session(session(7L))
                .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"items\":[],\"foodStartDate\":\"2026-11-01\",\"food\":"+values+"}"))
                .andExpect(status().isBadRequest());
        verifyNoInteractions(budgets);
    }

    @Test void setupRejectsMissingIdBeforeCallingService() throws Exception {
        mvc.perform(put("/api/v2/months/2026-11/budget-setup")
                .session(session(7L)).with(SecurityMockMvcRequestPostProcessors.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"livingBudgetStartDate\":\"2026-11-01\",\"items\":[{\"name\":\"Rent\",\"categoryId\":\"1\",\"amount\":100}],\"livingBudget\":{\"paymentMode\":\"threeInstallments\",\"weekday\":1,\"saturday\":1,\"sunday\":1}}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
        verifyNoInteractions(budgets);
    }

    @Test void setupAcceptsExplicitNullIdForNewItem() throws Exception {
        mvc.perform(put("/api/v2/months/2026-11/budget-setup")
                .session(session(7L)).with(SecurityMockMvcRequestPostProcessors.csrf())
                .contentType(MediaType.APPLICATION_JSON)
                .content("{\"livingBudgetStartDate\":\"2026-11-01\",\"items\":[{\"id\":null,\"name\":\"Rent\",\"categoryId\":\"1\",\"amount\":100}],\"livingBudget\":{\"paymentMode\":\"threeInstallments\",\"weekday\":1,\"saturday\":1,\"sunday\":1}}"))
                .andExpect(status().isOk()).andExpect(header().string("Cache-Control", "no-store"));
        verify(budgets).setup(eq(7L),
                eq(YearMonth.of(2026, 11)),
                argThat(input -> input.items().get(0).id() == null));
    }

    @Test void writesRequireCsrfAndReadsRequireAuthentication() throws Exception {
        mvc.perform(get("/api/v2/months/2026-11/budget"))
                .andExpect(status().isUnauthorized()).andExpect(jsonPath("$.code").value("UNAUTHENTICATED"));
        for (String path : List.of("budget-setup", "living-budget", "budget-items/1")) {
            mvc.perform(put("/api/v1/months/2026-11/" + path)
                    .session(session(7L)).contentType(MediaType.APPLICATION_JSON).content("{}"))
                    .andExpect(status().isForbidden());
        }
        mvc.perform(post("/api/v2/months/2026-11/budget-preparation").session(session(7L)))
                .andExpect(status().isForbidden());
        mvc.perform(post("/api/v2/months/2026-11/budget-items").session(session(7L)))
                .andExpect(status().isForbidden());
        mvc.perform(delete("/api/v2/months/2026-11/budget-items/1")
                .session(session(7L))).andExpect(status().isForbidden());
        verifyNoInteractions(budgets);
    }

    @Test void itemCreationSerializesStringIdAndDeletionHasNoBody() throws Exception {
        when(budgets.createItem(eq(7L), any(), any()))
                .thenReturn(new BudgetDtos.Item(new ApiId(101L), "Rent", new ApiId(1L), 100L));
        mvc.perform(post("/api/v2/months/2026-11/budget-items").session(session(7L))
                .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON)
                .content("{\"name\":\"Rent\",\"categoryId\":\"1\",\"amount\":100}"))
                .andExpect(status().isCreated()).andExpect(header().string("Cache-Control", "no-store"))
                .andExpect(jsonPath("$.id").value("101")).andExpect(jsonPath("$.kind").doesNotExist());
        mvc.perform(delete("/api/v2/months/2026-11/budget-items/101")
                .session(session(7L)).with(SecurityMockMvcRequestPostProcessors.csrf()))
                .andExpect(status().isNoContent()).andExpect(content().string(""));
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

    @Test void livingBudgetInputUsesStrictBooleanAndPaymentModeAndRequiresExplicitChoice() throws Exception {
        for(String input:List.of(
            "{\"enabled\":\"false\",\"paymentMode\":\"threeInstallments\",\"weekday\":null,\"saturday\":null,\"sunday\":null}",
            "{\"enabled\":false,\"paymentMode\":\"MONTH_START\",\"weekday\":null,\"saturday\":null,\"sunday\":null}",
            "{\"paymentMode\":\"threeInstallments\",\"weekday\":null,\"saturday\":null,\"sunday\":null}")) {
            mvc.perform(put("/api/v2/months/2026-11/living-budget").session(session(7L))
                .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON).content(input))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
        }
        verifyNoInteractions(budgets);
    }
    @Test void livingBudgetModeUsesTheSameLowerCamelCaseValueInRequestsAndResponses() throws Exception {
        var mode=com.danielhw99.budget.entity.LivingBudgetPaymentMode.MONTH_START;
        when(budgets.updateLivingBudget(eq(7L),eq(YearMonth.of(2026,11)),any()))
            .thenReturn(new BudgetDtos.Summary("2026-11","ready",List.of(),new BudgetDtos.LivingBudget(mode,1L,1L,1L),0L,new BudgetDtos.LivingBudgetSummary(30L,List.of(30L,0L,0L)),java.time.LocalDate.of(2026,11,1)));
        mvc.perform(put("/api/v2/months/2026-11/living-budget").session(session(7L))
            .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON)
            .content("{\"paymentMode\":\"monthStart\",\"weekday\":1,\"saturday\":1,\"sunday\":1}"))
            .andExpect(status().isOk()).andExpect(jsonPath("$.livingBudget.enabled").doesNotExist())
            .andExpect(jsonPath("$.livingBudget.paymentMode").value("monthStart"));
        verify(budgets).updateLivingBudget(eq(7L),eq(YearMonth.of(2026,11)),argThat(livingBudget ->livingBudget.paymentMode()==mode&&livingBudget.weekday()==1L));
    }
    @Test void livingBudgetAmountTypesAndRangesAreRejectedBeforeService() throws Exception {
        for(String value:List.of("null","0","-1","1.5","true","\"11000\"","10000000000")) {
            String livingBudget="{\"paymentMode\":\"monthStart\",\"weekday\":"+value+",\"saturday\":1,\"sunday\":1}";
            for(String endpoint:List.of("living-budget","budget-setup")) {
                String body=endpoint.equals("living-budget")?livingBudget:"{\"livingBudgetStartDate\":\"2026-11-01\",\"items\":[],\"livingBudget\":"+livingBudget+"}";
                mvc.perform(put("/api/v1/months/2026-11/"+endpoint).session(session(7L))
                    .with(SecurityMockMvcRequestPostProcessors.csrf()).contentType(MediaType.APPLICATION_JSON).content(body))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
            }
        }
        verifyNoInteractions(budgets);
    }


    @Test void setupRequiresStrictStartDateAndLivingBudgetUpdateCannotChangeIt() throws Exception {
        String livingBudget="{\"paymentMode\":\"threeInstallments\",\"weekday\":1,\"saturday\":1,\"sunday\":1}";
        for(String date:List.of("null","true","20261101","\"2026-02-30\"","\"2026-11-1\"")) {
            mvc.perform(put("/api/v2/months/2026-11/budget-setup").session(session(7L)).with(SecurityMockMvcRequestPostProcessors.csrf())
                .contentType(MediaType.APPLICATION_JSON).content("{\"items\":[],\"livingBudget\":"+livingBudget+",\"livingBudgetStartDate\":"+date+"}"))
                .andExpect(status().isBadRequest()).andExpect(jsonPath("$.code").value("VALIDATION"));
        }
        mvc.perform(put("/api/v2/months/2026-11/living-budget").session(session(7L)).with(SecurityMockMvcRequestPostProcessors.csrf())
            .contentType(MediaType.APPLICATION_JSON).content(livingBudget.substring(0,livingBudget.length()-1)+",\"livingBudgetStartDate\":\"2026-11-01\"}"))
            .andExpect(status().isBadRequest());
        verifyNoInteractions(budgets);
    }
}
