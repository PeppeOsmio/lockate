package com.peppeosmio.lockate.common;

import com.peppeosmio.lockate.common.dto.ErrorResponseDto;
import com.peppeosmio.lockate.common.exceptions.InvalidEncryptedDataException;
import com.peppeosmio.lockate.common.exceptions.NotFoundException;
import com.peppeosmio.lockate.common.exceptions.UnauthorizedException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.validation.BindException;
import org.springframework.web.ErrorResponse;
import org.springframework.web.bind.annotation.ControllerAdvice;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.context.request.async.AsyncRequestNotUsableException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;

@Slf4j
@ControllerAdvice
public class GlobalExceptionHandler {
  @ExceptionHandler(AccessDeniedException.class)
  public ResponseEntity<ErrorResponseDto> handleAccessDenied(AccessDeniedException e) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(new ErrorResponseDto("access_denied"));
  }

  @ExceptionHandler(NotFoundException.class)
  public ResponseEntity<ErrorResponseDto> handleNotFound(NotFoundException e) {
    return ResponseEntity.status(HttpStatus.NOT_FOUND).body(new ErrorResponseDto("not_found"));
  }

  @ExceptionHandler(BindException.class)
  public ResponseEntity<ErrorResponseDto> handleBind(BindException e) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(new ErrorResponseDto("invalid_request"));
  }

  // a query or path value that doesn't parse, such as an instant or a UUID, is the client's error
  @ExceptionHandler(MethodArgumentTypeMismatchException.class)
  public ResponseEntity<ErrorResponseDto> handleTypeMismatch(
      MethodArgumentTypeMismatchException e) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(new ErrorResponseDto("invalid_request"));
  }

  @ExceptionHandler(InvalidEncryptedDataException.class)
  public ResponseEntity<ErrorResponseDto> handleInvalidEncryptedData(
      InvalidEncryptedDataException e) {
    return ResponseEntity.status(HttpStatus.BAD_REQUEST)
        .body(new ErrorResponseDto("invalid_encrypted_data"));
  }

  @ExceptionHandler(UnauthorizedException.class)
  public ResponseEntity<ErrorResponseDto> handleUnauthorized(UnauthorizedException e) {
    return ResponseEntity.status(HttpStatus.UNAUTHORIZED)
        .body(new ErrorResponseDto("unauthorized"));
  }

  // The client went away, usually an app closing its SSE stream: nobody is left to answer, and an
  // error body can't be written on a text/event-stream response anyway
  @ExceptionHandler(AsyncRequestNotUsableException.class)
  public ResponseEntity<Void> handleClientGone(AsyncRequestNotUsableException e) {
    return null;
  }

  @ExceptionHandler(Exception.class)
  public ResponseEntity<ErrorResponseDto> handleException(Exception e, WebRequest request) {
    // Spring's own errors (unknown path, wrong method...) carry their status: without this an
    // unknown path answered 500, and a client couldn't tell an endpoint it lacks from a failure
    if (e instanceof ErrorResponse errorResponse) {
      var status = errorResponse.getStatusCode();
      return ResponseEntity.status(status)
          .body(
              new ErrorResponseDto(
                  status.value() == HttpStatus.NOT_FOUND.value() ? "not_found" : e.getMessage()));
    }
    log.error("Unhandled exception", e);
    return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
        .body(new ErrorResponseDto("internal_error"));
  }
}
