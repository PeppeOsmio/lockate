package com.peppeosmio.lockate.api_key;

import com.peppeosmio.lockate.common.dto.ErrorResponseDto;
import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;
import tools.jackson.databind.ObjectMapper;

@Slf4j
@Component
@ConditionalOnProperty(name = "lockate.require-api-key", havingValue = "true")
public class ApiKeyAuthFilter extends OncePerRequestFilter {
  private static final String LINK_INVITES_PATH = "/api/v1/link-invites/";

  private final ApiKeyService apiKeyService;
  private final ObjectMapper objectMapper;

  public ApiKeyAuthFilter(ApiKeyService apiKeyService, ObjectMapper objectMapper) {
    this.apiKeyService = apiKeyService;
    this.objectMapper = objectMapper;
  }

  // An invitee may not have the server's API key yet: see docs/architecture/invites.md
  private static boolean isLinkInviteLookup(String method, String path) {
    return "GET".equals(method)
        && path.startsWith(LINK_INVITES_PATH)
        && path.indexOf('/', LINK_INVITES_PATH.length()) == -1;
  }

  @Override
  protected void doFilterInternal(
      HttpServletRequest request, HttpServletResponse response, FilterChain filterChain)
      throws ServletException, IOException {
    var path = request.getRequestURI();
    var whitelistPaths =
        List.of(
            "/api/v1/api-key/required",
            "/api/v1/health",
            "/api/version",
            "/api/v1/jobs/retention",
            "/api/v1/jobs/presence");
    // The admin API has its own key in the same header, checked by AdminAuthInterceptor; the jobs
    // have their own token, checked by JobsController
    if (whitelistPaths.contains(path)
        || path.startsWith("/api/v1/admin/")
        || isLinkInviteLookup(request.getMethod(), path)) {
      filterChain.doFilter(request, response);
      return;
    }

    var apiKey = request.getHeader("X-API-KEY");
    if (apiKey == null) {
      response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
      response.setHeader("content-type", "application/json");
      response
          .getWriter()
          .write(objectMapper.writeValueAsString(new ErrorResponseDto("missing_api_key")));
      return;
    }

    if (apiKeyService.verifyApiKey(apiKey)) {
      filterChain.doFilter(request, response);
      return;
    }

    response.setStatus(HttpServletResponse.SC_UNAUTHORIZED);
    response.setHeader("content-type", "application/json");
    response
        .getWriter()
        .write(objectMapper.writeValueAsString(new ErrorResponseDto("invalid_api_key")));
  }
}
