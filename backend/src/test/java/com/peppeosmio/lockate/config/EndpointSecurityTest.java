package com.peppeosmio.lockate.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.peppeosmio.lockate.admin.security.AdminAuthInterceptor;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthInterceptor;
import com.peppeosmio.lockate.anonymous_group.security.AGMemberAuthenticator;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.ClassPathScanningCandidateComponentProvider;
import org.springframework.core.type.filter.AnnotationTypeFilter;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.util.ClassUtils;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.support.StaticWebApplicationContext;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;
import org.springframework.web.util.ServletRequestPathUtils;
import tools.jackson.databind.ObjectMapper;

/** Nothing but the interceptors of {@link WebConfig} keeps a caller without credentials out. */
class EndpointSecurityTest {

  private static final String[] PUBLIC_ENDPOINTS = {
    "GET /api/version",
    "GET /api/v1/health",
    "GET /api/v1/api-key/required",
    // checked by ApiKeyAuthFilter, on the servers that require a key
    "GET /api/v1/api-key/test",
    "GET /api/v1/link-invites/{lookupId}",
    // checked by JobsController
    "POST /api/v1/jobs/retention",
    "POST /api/v1/anonymous-groups",
    "POST /api/v1/anonymous-groups/{anonymousGroupId}/members/join",
  };

  private static class Interceptors extends InterceptorRegistry {
    List<Object> all() {
      return getInterceptors();
    }
  }

  private static List<Object> interceptors() {
    var objectMapper = new ObjectMapper();
    var registry = new Interceptors();
    new WebConfig(
            new AGMemberAuthInterceptor(mock(AGMemberAuthenticator.class), objectMapper),
            new AdminAuthInterceptor("admin-key", objectMapper))
        .addInterceptors(registry);
    return registry.all();
  }

  private static RequestMappingHandlerMapping everyEndpoint() throws Exception {
    var context = new StaticWebApplicationContext();
    var scanner = new ClassPathScanningCandidateComponentProvider(false);
    scanner.addIncludeFilter(new AnnotationTypeFilter(RestController.class));
    for (var candidate : scanner.findCandidateComponents("com.peppeosmio.lockate")) {
      var type = ClassUtils.forName(candidate.getBeanClassName(), null);
      // the nested ones are the stubs of other tests
      if (!type.isMemberClass()) {
        context.getBeanFactory().registerSingleton(type.getName(), mock(type));
      }
    }
    var mapping = new RequestMappingHandlerMapping();
    // before the context, which is when the mapping reads them
    mapping.setInterceptors(interceptors().toArray());
    mapping.setApplicationContext(context);
    mapping.afterPropertiesSet();
    return mapping;
  }

  private static boolean letsIn(RequestMappingHandlerMapping mapping, String method, String path)
      throws Exception {
    var request =
        new MockHttpServletRequest(
            method, path.replaceAll("\\{\\w+}", UUID.randomUUID().toString()));
    ServletRequestPathUtils.parseAndCache(request);
    var chain = mapping.getHandler(request);
    for (HandlerInterceptor interceptor : chain.getInterceptorList()) {
      if (!interceptor.preHandle(request, new MockHttpServletResponse(), chain.getHandler())) {
        return false;
      }
    }
    return true;
  }

  @Test
  void onlyThePublicEndpoints_letInACallerWithoutCredentials() throws Exception {
    var mapping = everyEndpoint();
    var open = new ArrayList<String>();

    for (var info : mapping.getHandlerMethods().keySet()) {
      var methods = info.getMethodsCondition().getMethods();
      // a mapping without a method answers all of them
      for (var method : methods.isEmpty() ? Set.of(RequestMethod.GET) : methods) {
        for (var path : info.getPatternValues()) {
          if (letsIn(mapping, method.name(), path)) {
            open.add(method + " " + path);
          }
        }
      }
    }

    assertThat(mapping.getHandlerMethods()).hasSizeGreaterThan(PUBLIC_ENDPOINTS.length);
    assertThat(open).containsExactlyInAnyOrder(PUBLIC_ENDPOINTS);
  }
}
