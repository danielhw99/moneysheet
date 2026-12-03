package com.danielhw99.paymentmethod;

import static org.assertj.core.api.Assertions.assertThat;
import com.danielhw99.auth.security.AuthOpenApiConfiguration;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.Paths;
import org.junit.jupiter.api.Test;

class PaymentMethodOpenApiTest {
    @Test void sessionAndWriteCsrfAreDocumentedForManagementEndpoints() {
        var get = new Operation();
        var post = new Operation();
        var patch = new Operation();
        var delete = new Operation();
        var api = new OpenAPI().components(new Components()).paths(new Paths()
                .addPathItem("/api/v1/payment-methods", new PathItem().get(get).post(post))
                .addPathItem("/api/v1/payment-methods/{id}", new PathItem().patch(patch).delete(delete)));
        new AuthOpenApiConfiguration().sessionAndCsrfDocumentation().customise(api);
        assertThat(get.getSecurity()).anySatisfy(requirement -> assertThat(requirement).containsKey("sessionCookie"));
        for (var operation : java.util.List.of(post, patch, delete)) {
            assertThat(operation.getSecurity()).anySatisfy(requirement ->
                    assertThat(requirement).containsKeys("sessionCookie", "csrfToken"));
            assertThat(operation.getParameters()).anySatisfy(parameter -> {
                assertThat(parameter.getName()).isEqualTo("X-CSRF-TOKEN");
                assertThat(parameter.getRequired()).isTrue();
            });
        }
    }
    @Test void inputRequirednessTracksExplicitTransitionSetting() {
        var converter = io.swagger.v3.core.converter.ModelConverters.getInstance();
        var input = converter.resolveAsResolvedSchema(new io.swagger.v3.core.converter.AnnotatedType(
                com.danielhw99.transaction.api.TransactionInput.class)).schema;
        var payment = converter.resolveAsResolvedSchema(new io.swagger.v3.core.converter.AnnotatedType(
                com.danielhw99.payment.api.PaymentInput.class)).schema;
        var api = new OpenAPI().components(new Components()
                .addSchemas("TransactionInput", input).addSchemas("PaymentInput", payment));
        for (boolean required : new boolean[] {false, true}) {
            new com.danielhw99.common.config.OpenApiConfiguration().paymentMethodInputSchemas(required).customise(api);
            for (var schema : java.util.List.of(input, payment)) {
                assertThat(schema.getRequired().contains("paymentMethodId")).isEqualTo(required);
                var property = (io.swagger.v3.oas.models.media.Schema<?>) schema.getProperties().get("paymentMethodId");
                assertThat(property.getNullable()).isEqualTo(!required);
                assertThat(schema.getRequired()).contains("date", "time", "amount");
            }
        }
    }
}
