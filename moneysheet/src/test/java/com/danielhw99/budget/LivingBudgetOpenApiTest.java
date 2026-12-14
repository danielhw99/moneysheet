package com.danielhw99.budget;

import static org.assertj.core.api.Assertions.assertThat;
import com.danielhw99.budget.api.BudgetDtos;
import com.danielhw99.budget.api.LegacyBudgetOpenApi;
import io.swagger.v3.core.converter.AnnotatedType;
import io.swagger.v3.core.converter.ModelConverters;
import io.swagger.v3.oas.models.Components;
import io.swagger.v3.oas.models.OpenAPI;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import io.swagger.v3.oas.models.media.Content;
import io.swagger.v3.oas.models.media.MediaType;
import io.swagger.v3.oas.models.parameters.RequestBody;
import org.junit.jupiter.api.Test;

class LivingBudgetOpenApiTest {
    @Test void legacyAndCanonicalSchemasAreIndependentAndCustomizerIsIdempotent() {
        var resolved=ModelConverters.getInstance().resolveAsResolvedSchema(new AnnotatedType(BudgetDtos.SetupInput.class));
        var api=new OpenAPI().components(new Components().schemas(new java.util.LinkedHashMap<>(resolved.referencedSchemas)));
        for(String version:java.util.List.of("v1","v2")) {
            api.path("/api/"+version+"/months/{month}/budget-setup",new PathItem().put(new Operation()
                    .requestBody(new RequestBody().content(new Content().addMediaType("application/json",new MediaType().schema(new io.swagger.v3.oas.models.media.Schema<>().$ref("#/components/schemas/SetupInput")))))));
        }
        var customizer=new LegacyBudgetOpenApi().legacyBudgetSchemas();customizer.customise(api);
        var legacy=api.getComponents().getSchemas().get("LegacySetupInput");
        var canonical=api.getComponents().getSchemas().get("SetupInput");
        assertThat(legacy.getProperties()).containsKeys("food","foodStartDate").doesNotContainKeys("livingBudget","livingBudgetStartDate");
        assertThat(canonical.getProperties()).containsKeys("livingBudget","livingBudgetStartDate").doesNotContainKeys("food","foodStartDate");
        assertThat(api.getPaths().get("/api/v1/months/{month}/budget-setup").getPut().getRequestBody().getContent().get("application/json").getSchema().get$ref()).endsWith("/LegacySetupInput");
        assertThat(api.getPaths().get("/api/v2/months/{month}/budget-setup").getPut().getRequestBody().getContent().get("application/json").getSchema().get$ref()).endsWith("/SetupInput");
        int schemas=api.getComponents().getSchemas().size();customizer.customise(api);
        assertThat(api.getComponents().getSchemas()).hasSize(schemas);
    }
}
