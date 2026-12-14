package com.danielhw99.budget.api;

import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.lang.reflect.Type;
import java.util.Map;

import com.danielhw99.common.error.ApiException;
import com.danielhw99.common.error.ErrorCode;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpInputMessage;
import org.springframework.http.MediaType;
import org.springframework.http.converter.HttpMessageConverter;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.http.server.ServerHttpRequest;
import org.springframework.http.server.ServerHttpResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.servlet.mvc.method.annotation.RequestBodyAdviceAdapter;
import org.springframework.web.servlet.mvc.method.annotation.ResponseBodyAdvice;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;
import tools.jackson.databind.node.ObjectNode;

/** The only legacy JSON boundary. Domain DTOs and v2 use living-budget names. */
@ControllerAdvice
public class LegacyBudgetContract extends RequestBodyAdviceAdapter implements ResponseBodyAdvice<Object> {
    private static final Map<String,String> NAMES = Map.of(
            "food", "livingBudget", "foodSummary", "livingBudgetSummary",
            "foodStartDate", "livingBudgetStartDate", "foodStartDateEditable", "livingBudgetStartDateEditable",
            "foodBudget", "livingBudgetAmount", "remainingFood", "remainingLivingBudget");
    private final JsonMapper mapper;
    public LegacyBudgetContract(JsonMapper mapper) { this.mapper=mapper; }

    @Override public boolean supports(MethodParameter parameter, Type type,
            Class<? extends HttpMessageConverter<?>> converter) {
        return type == BudgetDtos.SetupInput.class;
    }
    @Override public HttpInputMessage beforeBodyRead(HttpInputMessage input, MethodParameter parameter,
            Type type, Class<? extends HttpMessageConverter<?>> converter) throws IOException {
        var contentType=input.getHeaders().getContentType();
        var charset=contentType==null?null:contentType.getCharset();
        JsonNode tree;
        try {
            tree=charset==null ? mapper.readTree(input.getBody())
                    : mapper.readTree(new InputStreamReader(input.getBody(),charset));
        } catch(JacksonException invalid) {
            throw new HttpMessageNotReadableException("Invalid budget JSON body",invalid,input);
        }
        if(tree instanceof ObjectNode object) {
            // Alias collisions are rejected, including explicit null; never silently pick a winner.
            for(var entry:NAMES.entrySet()) {
                if(object.has(entry.getKey()) && object.has(entry.getValue())) throw new ApiException(ErrorCode.VALIDATION);
            }
            var request=((org.springframework.web.context.request.ServletRequestAttributes)
                    org.springframework.web.context.request.RequestContextHolder.currentRequestAttributes()).getRequest();
            if(request.getRequestURI().startsWith(request.getContextPath()+"/api/v1/")) {
                for(var entry:NAMES.entrySet()) {
                    if(object.has(entry.getKey())) object.set(entry.getValue(),object.remove(entry.getKey()));
                }
            }
        }
        byte[] bytes=mapper.writeValueAsBytes(tree);
        var headers=new HttpHeaders();headers.putAll(input.getHeaders());headers.setContentLength(bytes.length);
        headers.setContentType(new MediaType(contentType==null?MediaType.APPLICATION_JSON:contentType,StandardCharsets.UTF_8));
        return new HttpInputMessage() {
            @Override public InputStream getBody() { return new ByteArrayInputStream(bytes); }
            @Override public HttpHeaders getHeaders() { return headers; }
        };
    }
    @Override public boolean supports(MethodParameter parameter, Class<? extends HttpMessageConverter<?>> converter) {
        return true;
    }
    @Override public Object beforeBodyWrite(Object body, MethodParameter parameter, MediaType contentType,
            Class<? extends HttpMessageConverter<?>> converter, ServerHttpRequest request, ServerHttpResponse response) {
        String path=request.getURI().getPath();
        if(body==null || !(path.matches(".*/api/v1/months/[^/]+/(budget.*|food-budget|living-budget|analysis.*)")
                || path.matches(".*/api/v1/summaries/.*"))) return body;
        return legacy(mapper.valueToTree(body));
    }
    private JsonNode legacy(JsonNode value) {
        if(value instanceof ObjectNode object) {
            // Only JSON property names and validation paths change; user-provided text is untouched.
            for(var entry:NAMES.entrySet()) {
                if(object.has(entry.getValue())) object.set(entry.getKey(),object.remove(entry.getValue()));
            }
            var field=object.get("field");
            if(field!=null && field.isString()) {
                for(var entry:NAMES.entrySet()) {
                    String name=field.asString();
                    if(name.equals(entry.getValue()) || name.startsWith(entry.getValue()+".")) {
                        object.put("field",entry.getKey()+name.substring(entry.getValue().length()));break;
                    }
                }
            }
            object.properties().forEach(entry->legacy(entry.getValue()));
        } else if(value.isArray()) value.forEach(this::legacy);
        return value;
    }
}
