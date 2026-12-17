package com.danielhw99.auth;
import com.danielhw99.auth.security.AuthOpenApiConfiguration;
import com.danielhw99.common.config.OpenApiConfiguration;
import io.swagger.v3.oas.models.Operation;
import io.swagger.v3.oas.models.PathItem;
import org.junit.jupiter.api.Test;
import static org.assertj.core.api.Assertions.*;
class AuthOpenApiTest {
 @Test void adminActionsDeclareSessionAndWriteCsrfWhilePublicBannersRemainAnonymous() {
  var api=new OpenApiConfiguration().moneySheetOpenApi()
   .path("/api/v1/admin/me",new PathItem().get(new Operation()))
   .path("/api/v1/admin/banners",new PathItem().get(new Operation()).post(new Operation()))
   .path("/api/v1/admin/banners/{id}",new PathItem().get(new Operation()).put(new Operation()).delete(new Operation()))
   .path("/api/v1/admin/banners/{id}/visibility",new PathItem().patch(new Operation()))
   .path("/api/v1/banners",new PathItem().get(new Operation()))
   .path("/api/v1/banners/{id}/image",new PathItem().get(new Operation()));
  new AuthOpenApiConfiguration().sessionAndCsrfDocumentation().customise(api);
  api.getPaths().forEach((path,item)->item.readOperationsMap().forEach((method,operation)->{
   if(path.startsWith("/api/v1/admin/")) {
    assertThat(operation.getSecurity()).hasSize(1);
    if(method==PathItem.HttpMethod.GET) assertThat(operation.getSecurity().getFirst()).containsOnlyKeys("sessionCookie");
    else {
     assertThat(operation.getSecurity().getFirst()).containsOnlyKeys("sessionCookie","csrfToken");
     assertThat(operation.getParameters()).anyMatch(p->p.getName().equals("X-CSRF-TOKEN")&&Boolean.TRUE.equals(p.getRequired()));
    }
   } else assertThat(operation.getSecurity()).isNullOrEmpty();
  }));
 }
 @Test void cookieAndCsrfAreRequiredTogetherForLogout() {
  var api=new OpenApiConfiguration().moneySheetOpenApi()
    .path("/api/v1/auth/logout-all",new PathItem().post(new Operation()))
    .path("/api/v1/auth/logout",new PathItem().post(new Operation()))
    .path("/api/v1/auth/login",new PathItem().post(new Operation()))
    .path("/api/v1/me",new PathItem().get(new Operation()));
  new AuthOpenApiConfiguration().sessionAndCsrfDocumentation().customise(api);
  assertThat(api.getPaths().get("/api/v1/auth/logout-all").getPost().getSecurity().getFirst()).containsOnlyKeys("csrfToken","sessionCookie");
  assertThat(api.getPaths().get("/api/v1/auth/logout").getPost().getSecurity()).hasSize(1);
  assertThat(api.getPaths().get("/api/v1/auth/logout").getPost().getSecurity().getFirst()).containsKeys("csrfToken","sessionCookie");
  assertThat(api.getPaths().get("/api/v1/auth/login").getPost().getSecurity().getFirst()).containsOnlyKeys("csrfToken");
  assertThat(api.getPaths().get("/api/v1/me").getGet().getSecurity().getFirst()).containsOnlyKeys("sessionCookie");
 }
 @Test void summaryReadsDeclareSessionAuthenticationWithoutCsrf() {
  var api=new OpenApiConfiguration().moneySheetOpenApi();
  for(String route:java.util.List.of("daily","monthly","home")) api.path("/api/v2/summaries/"+route,new PathItem().get(new Operation()));
  new AuthOpenApiConfiguration().sessionAndCsrfDocumentation().customise(api);
  for(var path:api.getPaths().values()) {
   assertThat(path.getGet().getSecurity()).hasSize(1);
   assertThat(path.getGet().getSecurity().getFirst()).containsOnlyKeys("sessionCookie");
  }
 }
 @Test void accountWritesDeclareSessionAndCsrfTogether(){
  var api=new OpenApiConfiguration().moneySheetOpenApi()
   .path("/api/v1/me",new PathItem().patch(new Operation()))
   .path("/api/v1/me/password",new PathItem().put(new Operation()))
   .path("/api/v1/me/deletion",new PathItem().post(new Operation()));
  new AuthOpenApiConfiguration().sessionAndCsrfDocumentation().customise(api);
  api.getPaths().values().forEach(path->path.readOperations().forEach(operation->{assertThat(operation.getSecurity().getFirst()).containsOnlyKeys("sessionCookie","csrfToken");assertThat(operation.getParameters()).anyMatch(parameter->parameter.getName().equals("X-CSRF-TOKEN") && Boolean.TRUE.equals(parameter.getRequired()));}));
 }
}
