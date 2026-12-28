package com.peppeosmio.lockate.common;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.peppeosmio.lockate.common.exceptions.InvalidEncryptedDataException;
import com.peppeosmio.lockate.common.exceptions.NotFoundException;
import com.peppeosmio.lockate.common.exceptions.UnauthorizedException;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.PrintStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.validation.BindException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.context.request.ServletWebRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.mvc.method.annotation.ExceptionHandlerExceptionResolver;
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
  void handleException_anyOtherException_isLoggedAndKeptFromTheClient() {
    var request = new ServletWebRequest(new MockHttpServletRequest());
    var logger = (Logger) LoggerFactory.getLogger(GlobalExceptionHandler.class);
    var appender = new ListAppender<ILoggingEvent>();
    appender.start();
    logger.addAppender(appender);

    try {
      var response = handler.handleException(new RuntimeException("boom"), request);

      assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
      assertThat(response.getBody().error()).isEqualTo("internal_error");
    } finally {
      logger.detachAppender(appender);
    }

    assertThat(appender.list)
        .singleElement()
        .satisfies(event -> assertThat(event.getThrowableProxy().getMessage()).isEqualTo("boom"));
  }

  @RestController
  static class StreamController {
    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    String stream() throws AsyncRequestNotUsableException {
      throw new AsyncRequestNotUsableException(
          "disconnected client", new IOException("Broken pipe"));
    }
  }

  @Test
  void aClientThatClosedItsStream_isLeftAlone_withoutAStackTraceOrAWarning() throws Exception {
    var mvc =
        MockMvcBuilders.standaloneSetup(new StreamController())
            .setControllerAdvice(handler)
            .build();
    var logger = (Logger) LoggerFactory.getLogger(ExceptionHandlerExceptionResolver.class);
    var appender = new ListAppender<ILoggingEvent>();
    appender.start();
    logger.addAppender(appender);
    var stderr = new ByteArrayOutputStream();
    var originalStderr = System.err;
    System.setErr(new PrintStream(stderr, true, StandardCharsets.UTF_8));
    try {
      mvc.perform(get("/stream").accept(MediaType.TEXT_EVENT_STREAM))
          .andExpect(content().string(""));
    } finally {
      System.setErr(originalStderr);
      logger.detachAppender(appender);
    }

    assertThat(stderr.toString(StandardCharsets.UTF_8)).isEmpty();
    assertThat(appender.list).isEmpty();
  }
}
