package com.peppeosmio.lockate.common;

import static org.assertj.core.api.Assertions.assertThat;

import com.peppeosmio.lockate.common.exceptions.InvalidEncryptedDataException;
import com.peppeosmio.lockate.common.exceptions.NotFoundException;
import com.peppeosmio.lockate.common.exceptions.UnauthorizedException;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

  private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

  @Test
  void handleAccessDenied_returns401() {
    var response = handler.handleAccessDenied(new AccessDeniedException("denied"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody().error()).isEqualTo("access_denied");
  }

  @Test
  void handleNotFound_returns404() {
    var response = handler.handleNotFound(new NotFoundException("id"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.getBody().error()).isEqualTo("not_found");
  }

  @Test
  void handleBind_returns400() {
    var response = handler.handleBind(new BindException(new Object(), "query"));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().error()).isEqualTo("invalid_request");
  }

  @Test
  void handleTypeMismatch_malformedParameter_returns400() {
    var response =
        handler.handleTypeMismatch(
            new MethodArgumentTypeMismatchException("garbage", Instant.class, "from", null, null));

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().error()).isEqualTo("invalid_request");
  }

  @Test
  void handleUnauthorized_returns401() {
    var response = handler.handleUnauthorized(new UnauthorizedException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNAUTHORIZED);
    assertThat(response.getBody().error()).isEqualTo("unauthorized");
  }

  @Test
  void handleInvalidEncryptedData_returns400() {
    var response = handler.handleInvalidEncryptedData(new InvalidEncryptedDataException());

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    assertThat(response.getBody().error()).isEqualTo("invalid_encrypted_data");
  }

  @Test
  void handleException_unknownPath_returns404() {
    var request = new ServletWebRequest(new MockHttpServletRequest());
    var response =
        handler.handleException(
            new NoResourceFoundException(HttpMethod.GET, "/api/nothing", "api/nothing"), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
    assertThat(response.getBody().error()).isEqualTo("not_found");
  }

  @Test
  void handleException_springErrorResponse_keepsItsStatus() {
    var request = new ServletWebRequest(new MockHttpServletRequest());
    var response =
        handler.handleException(new HttpRequestMethodNotSupportedException("DELETE"), request);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
  }

  @Test
  void handleException_jsonAcceptHeader_returnsJsonBody() {
    var request = new MockHttpServletRequest();
    request.addHeader("Accept", "application/json");
    var webRequest = new ServletWebRequest(request);

    var response = handler.handleException(new RuntimeException("boom"), webRequest);

    assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    assertThat(response.getBody().error()).isEqualTo("boom");
  }
}
