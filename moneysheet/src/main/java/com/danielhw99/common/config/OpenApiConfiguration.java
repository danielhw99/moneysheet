package com.danielhw99.common.config;

import java.time.LocalDate;
import java.time.LocalTime;
import java.time.YearMonth;
import java.util.Collections;
import java.util.LinkedHashMap;

import com.danielhw99.common.error.ApiError;

import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.core.converter.ResolvedSchema;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.info.Info;

import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springdoc.core.models.GroupedOpenApi;
import org.springdoc.core.customizers.PropertyCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

@Configuration(proxyBeanMethods = false)
@Profile("local")
public class OpenApiConfiguration {

    @Bean
    public OpenAPI moneySheetOpenApi() {
        ResolvedSchema error = ModelConverters.getInstance().resolveAsResolvedSchema(new AnnotatedType(ApiError.class));
        Components components = new Components().schemas(new LinkedHashMap<>(
                error.referencedSchemas != null ? error.referencedSchemas : Collections.emptyMap()))
                .addSchemas("ApiError", error.schema);
        return new OpenAPI().info(new Info().title("MoneySheet API").version("v1 / v2")
                .description("개발용 API 문서입니다. 실제 구현된 API만 표시합니다. "
                        + "성공은 DTO 직접 반환, 오류는 code/message/fieldErrors/traceId 형식입니다. "
                        + "삭제 성공 204는 본문이 없습니다. 프로필 사진 삭제는 갱신 Profile을 200으로 반환합니다. UR07 카테고리 수정·삭제와 고정비 미분류를 포함합니다."))
                .components(components);
    }

    @Bean
    public GroupedOpenApi bannerDocumentation() {
        return GroupedOpenApi.builder().group("banners").pathsToMatch("/api/v1/banners", "/api/v1/banners/**").build();
    }

    @Bean
    public GroupedOpenApi bannerAdminDocumentation() {
        return GroupedOpenApi.builder().group("admin-banners").pathsToMatch("/api/v1/admin/**").build();
    }

    @Bean
    public GroupedOpenApi authDocumentation() {
        return GroupedOpenApi.builder().group("auth").pathsToMatch("/api/v1/auth/**", "/api/v1/me", "/api/v1/me/**").build();
    }

    @Bean
    public GroupedOpenApi categoryDocumentation() {
        return GroupedOpenApi.builder().group("categories").pathsToMatch("/api/v1/categories", "/api/v1/categories/**").build();
    }

    @Bean
    public GroupedOpenApi paymentMethodDocumentation() {
        return GroupedOpenApi.builder().group("payment-methods").pathsToMatch(
                "/api/v1/payment-methods", "/api/v1/payment-methods/**").build();
    }

    @Bean
    public GroupedOpenApi budgetDocumentation() {
        return GroupedOpenApi.builder().group("budgets").pathsToMatch(
                "/api/v1/months/*/budget", "/api/v2/months/*/budget", "/api/v1/months/*/budget-preparation", "/api/v2/months/*/budget-preparation",
                "/api/v1/months/*/budget-setup", "/api/v2/months/*/budget-setup", "/api/v1/months/*/food-budget", "/api/v2/months/*/food-budget", "/api/v1/months/*/living-budget", "/api/v2/months/*/living-budget",
                "/api/v1/months/*/budget-items", "/api/v2/months/*/budget-items", "/api/v1/months/*/budget-items/**", "/api/v2/months/*/budget-items/**").build();
    }

    @Bean
    public GroupedOpenApi transactionDocumentation() {
        return GroupedOpenApi.builder().group("transactions").pathsToMatch("/api/v1/months/*/transactions", "/api/v1/months/*/transactions/**").build();
    }

    @Bean
    public GroupedOpenApi memoDocumentation() {
        return GroupedOpenApi.builder().group("memos").pathsToMatch(
                "/api/v1/months/*/memos", "/api/v1/months/*/memos/**").build();
    }

    @Bean
    public GroupedOpenApi paymentDocumentation() {
        return GroupedOpenApi.builder().group("payments").pathsToMatch(
                "/api/v1/months/*/fixed-payments", "/api/v1/months/*/fixed-payments/**").build();
    }

    @Bean
    public GroupedOpenApi cashFlowDocumentation() {
        return GroupedOpenApi.builder().group("cash-flows").pathsToMatch(
                "/api/v1/months/*/cash-flows", "/api/v1/months/*/cash-flows/**").build();
    }

    @Bean
    public GroupedOpenApi analysisDocumentation() {
        return GroupedOpenApi.builder().group("analysis").pathsToMatch(
                "/api/v1/analysis/**", "/api/v2/analysis/**", "/api/v1/months/*/analysis", "/api/v2/months/*/analysis", "/api/v1/months/*/analysis/**", "/api/v2/months/*/analysis/**").build();
    }

    @Bean
    public GroupedOpenApi summaryDocumentation() {
        return GroupedOpenApi.builder().group("summaries").pathsToMatch("/api/v1/summaries/**", "/api/v2/summaries/**").build();
    }

    @Bean
    public GroupedOpenApi balanceCheckDocumentation() {
        return GroupedOpenApi.builder().group("balance-checks").pathsToMatch("/api/v1/daily-balance-checks/**").build();
    }

    @Bean
    public GlobalOpenApiCustomizer paymentMethodInputSchemas(
            @org.springframework.beans.factory.annotation.Value("${moneysheet.payment-methods.required:true}") boolean required) {
        return openApi -> {
            if (openApi.getComponents() == null || openApi.getComponents().getSchemas() == null) return;
            for (String name : java.util.List.of("TransactionInput", "PaymentInput", "MonthlyCashFlowInput")) {
                var schema = openApi.getComponents().getSchemas().get(name);
                if (schema == null || schema.getProperties() == null) continue;
                var property = (io.swagger.v3.oas.models.media.Schema<?>) schema.getProperties().get("paymentMethodId");
                if (property == null) continue;
                property.setNullable(!required);
                var fields = new java.util.ArrayList<String>();
                if (schema.getRequired() != null) fields.addAll(schema.getRequired());
                fields.remove("paymentMethodId");
                if (required) fields.add("paymentMethodId");
                schema.setRequired(fields);
            }
        };
    }

    @Bean
    public PropertyCustomizer temporalApiSchemas() {
        return (schema, type) -> {
            if (type.getType() == null) {
                return schema;
            }
            Class<?> rawType = Json.mapper().constructType(type.getType()).getRawClass();
            if (rawType == LocalTime.class) {
                schema.setType("string");
                schema.setFormat(null);
                schema.setPattern("^([01][0-9]|2[0-3]):[0-5][0-9]$");
                schema.setDescription("분 단위 사용 시각 (HH:mm)");
                schema.setExample("09:30");
            } else if (rawType == YearMonth.class) {
                schema.setType("string");
                schema.setPattern("^[0-9]{4}-(0[1-9]|1[0-2])$");
                schema.setDescription("관리 월 (yyyy-MM)");
                schema.setExample("2026-11");
            } else if (rawType == LocalDate.class) {
                schema.setPattern("^[0-9]{4}-[0-9]{2}-[0-9]{2}$");
            }
            return schema;
        };
    }

    @Bean
    public GlobalOpenApiCustomizer closedDtoSchemas() {
        return openApi -> {
            if (openApi.getComponents() == null) openApi.setComponents(new Components());
            ResolvedSchema error = ModelConverters.getInstance().resolveAsResolvedSchema(new AnnotatedType(ApiError.class));
            if (error.referencedSchemas != null) error.referencedSchemas.forEach(openApi.getComponents()::addSchemas);
            openApi.getComponents().addSchemas("ApiError", error.schema);
            if (openApi.getPaths() != null) openApi.getPaths().values().forEach(path -> path.readOperations().forEach(operation -> {
                if (operation.getResponses() == null) operation.setResponses(new io.swagger.v3.oas.models.responses.ApiResponses());
                for (String status : java.util.List.of("400", "401", "403", "404", "409", "429", "500")) {
                    if (!operation.getResponses().containsKey(status)) operation.getResponses().addApiResponse(status,
                            new io.swagger.v3.oas.models.responses.ApiResponse().description("공통 ApiError 응답")
                                    .content(new io.swagger.v3.oas.models.media.Content().addMediaType("application/json",
                                            new io.swagger.v3.oas.models.media.MediaType().schema(
                                                    new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/ApiError")))));
                }
            }));
            openApi.getComponents().getSchemas().values().forEach(schema -> {
                if (schema.getProperties() != null && !schema.getProperties().isEmpty()
                        && schema.getAdditionalProperties() == null) {
                    schema.setAdditionalProperties(false);
                }
            });
        };
    }

}
