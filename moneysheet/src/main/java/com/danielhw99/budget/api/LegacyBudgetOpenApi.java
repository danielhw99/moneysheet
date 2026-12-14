package com.danielhw99.budget.api;

import java.util.LinkedHashMap;
import java.util.Map;
import io.swagger.v3.core.util.Json;
import io.swagger.v3.oas.models.media.Schema;
import org.springdoc.core.customizers.GlobalOpenApiCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;

/** Separate schema references keep the retained v1 wire format accurate in Swagger. */
@Configuration(proxyBeanMethods=false)
@Profile("local")
public class LegacyBudgetOpenApi {
    private static final Map<String,String> NAMES=Map.of(
            "livingBudget","food", "livingBudgetSummary","foodSummary",
            "livingBudgetStartDate","foodStartDate", "livingBudgetStartDateEditable","foodStartDateEditable",
            "livingBudgetAmount","foodBudget", "remainingLivingBudget","remainingFood");
    @Bean public GlobalOpenApiCustomizer legacyBudgetSchemas() {
        return api -> {
            if(api.getPaths()==null || api.getComponents()==null || api.getComponents().getSchemas()==null)return;
            var source=new LinkedHashMap<>(api.getComponents().getSchemas());
            var copies=new LinkedHashMap<String,Schema>();
            java.util.function.Consumer<com.fasterxml.jackson.databind.JsonNode> convert=new java.util.function.Consumer<>() {
                @Override public void accept(com.fasterxml.jackson.databind.JsonNode node) {
                    if(node instanceof com.fasterxml.jackson.databind.node.ObjectNode object) {
                        var ref=object.get("$ref");
                        if(ref!=null && ref.isTextual() && ref.asText().startsWith("#/components/schemas/")) {
                            String name=ref.asText().substring("#/components/schemas/".length());
                            if(!name.startsWith("Legacy") && source.containsKey(name)) {
                                object.put("$ref","#/components/schemas/Legacy"+name);
                                if(!copies.containsKey(name)) {
                                    copies.put(name,new Schema<>());
                                    var tree=Json.mapper().valueToTree(source.get(name));accept(tree);
                                    copies.put(name,Json.mapper().convertValue(tree,Schema.class));
                                }
                            }
                        }
                        var properties=object.get("properties");
                        if(properties instanceof com.fasterxml.jackson.databind.node.ObjectNode fields) {
                            NAMES.forEach((canonical,legacy)->{if(fields.has(canonical))fields.set(legacy,fields.remove(canonical));});
                        }
                        var required=object.get("required");
                        if(required instanceof com.fasterxml.jackson.databind.node.ArrayNode array) {
                            for(int i=0;i<array.size();i++)if(array.get(i).isTextual())array.set(i,
                                    com.fasterxml.jackson.databind.node.TextNode.valueOf(NAMES.getOrDefault(array.get(i).asText(),array.get(i).asText())));
                        }
                        object.elements().forEachRemaining(this);
                    } else if(node.isArray())node.forEach(this);
                }
            };
            api.getPaths().forEach((path,item)->{
                if(!(path.matches("/api/v1/months/[^/]+/(budget.*|food-budget|living-budget|analysis.*)") || path.startsWith("/api/v1/summaries/")))return;
                item.readOperations().forEach(operation->{
                    var tree=Json.mapper().valueToTree(operation);convert.accept(tree);
                    var copy=Json.mapper().convertValue(tree,io.swagger.v3.oas.models.Operation.class);
                    operation.setRequestBody(copy.getRequestBody());operation.setResponses(copy.getResponses());
                    operation.setDeprecated(true);
                });
            });
            copies.forEach((name,schema)->api.getComponents().addSchemas("Legacy"+name,schema));
        };
    }
}
