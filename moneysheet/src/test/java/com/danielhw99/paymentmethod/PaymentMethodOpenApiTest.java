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
        var api = new OpenAPI().components(new Components()).paths(new Paths()
                .addPathItem("/api/v1/payment-methods", new PathItem().get(get).post(post))
                .addPathItem("/api/v1/payment-methods/{id}", new PathItem().patch(patch)));
        new AuthOpenApiConfiguration().sessionAndCsrfDocumentation().customise(api);
        assertThat(get.getSecurity()).anySatisfy(requirement -> assertThat(requirement).containsKey("sessionCookie"));
        for (var operation : java.util.List.of(post, patch)) {
            assertThat(operation.getSecurity()).anySatisfy(requirement ->
                    assertThat(requirement).containsKeys("sessionCookie", "csrfToken"));
            assertThat(operation.getParameters()).anySatisfy(parameter -> {
                assertThat(parameter.getName()).isEqualTo("X-CSRF-TOKEN");
                assertThat(parameter.getRequired()).isTrue();
            });
        }
    }
}
