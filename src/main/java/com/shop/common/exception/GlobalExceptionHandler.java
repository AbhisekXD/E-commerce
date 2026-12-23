package com.shop.common.exception;

import com.shop.common.response.ErrorResponse;
import com.shop.common.util.StringUtils;
import jakarta.persistence.LockTimeoutException;
import jakarta.persistence.OptimisticLockException;
import jakarta.persistence.PessimisticLockException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import java.time.Clock;
import java.util.List;
import java.util.function.Consumer;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.MDC;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.OptimisticLockingFailureException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.AuthenticationException;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.validation.method.ParameterErrors;
import org.springframework.validation.method.ParameterValidationResult;
import org.springframework.web.HttpMediaTypeNotAcceptableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.ServletRequestBindingException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.HandlerMethodValidationException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.support.MissingServletRequestPartException;
import org.springframework.web.servlet.NoHandlerFoundException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

/** Maps every failure to one {@link ErrorResponse} shape. Stack traces are logged, never returned. */
@RestControllerAdvice
@Slf4j
@RequiredArgsConstructor
public class GlobalExceptionHandler {

  private static final Consumer<ErrorResponse.ErrorResponseBuilder> NOTHING = b -> {};

  private final Clock clock;

  @ExceptionHandler(AppException.class)
  ResponseEntity<ErrorResponse> app(AppException ex, HttpServletRequest req) {
    log.warn("{} at {}: {}", ex.getCode(), req.getRequestURI(), ex.getMessage());
    return build(ex.getCode(), ex.getMessage(), req, b -> b.details(ex.getDetails()));
  }

  @ExceptionHandler(MethodArgumentNotValidException.class)
  ResponseEntity<ErrorResponse> invalid(MethodArgumentNotValidException ex, HttpServletRequest req) {
    return build(ErrorCode.VALIDATION_FAILED, null, req, b -> ex.getBindingResult().getFieldErrors()
        .forEach(f -> b.fieldError(
            new ErrorResponse.FieldError(f.getField(), f.getDefaultMessage(), f.getRejectedValue()))));
  }

  /** Constraints placed directly on controller method parameters, e.g. a {@code @NotBlank} header. */
  @ExceptionHandler(HandlerMethodValidationException.class)
  ResponseEntity<ErrorResponse> invalidParameter(HandlerMethodValidationException ex, HttpServletRequest req) {
    if (ex.isForReturnValue()) {
      return unknown(ex, req); // our own response is invalid: a server bug, not a client error
    }
    return build(ErrorCode.VALIDATION_FAILED, null, req, b -> ex.getParameterValidationResults()
        .forEach(result -> fieldErrors(result).forEach(b::fieldError)));
  }

  /** A request body next to a constrained header also arrives here; its errors name the body's fields. */
  private static List<ErrorResponse.FieldError> fieldErrors(ParameterValidationResult result) {
    if (result instanceof ParameterErrors body) {
      return body.getFieldErrors().stream()
          .map(f -> new ErrorResponse.FieldError(f.getField(), f.getDefaultMessage(), f.getRejectedValue())).toList();
    }
    return result.getResolvableErrors().stream().map(e -> new ErrorResponse.FieldError(
        result.getMethodParameter().getParameterName(), e.getDefaultMessage(), result.getArgument())).toList();
  }

  /** ServletRequestBindingException covers missing parameters, headers, cookies and path variables. */
  @ExceptionHandler({
    ConstraintViolationException.class,
    HttpMessageNotReadableException.class,
    ServletRequestBindingException.class,
    MissingServletRequestPartException.class,
    MethodArgumentTypeMismatchException.class
  })
  ResponseEntity<ErrorResponse> badRequest(Exception ex, HttpServletRequest req) {
    log.debug("Malformed request at {}", req.getRequestURI(), ex);
    return build(ErrorCode.VALIDATION_FAILED, "Malformed request", req, NOTHING);
  }

  @ExceptionHandler({NoResourceFoundException.class, NoHandlerFoundException.class})
  ResponseEntity<ErrorResponse> noEndpoint(Exception ex, HttpServletRequest req) {
    return build(ErrorCode.RESOURCE_NOT_FOUND, null, req, NOTHING);
  }

  @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
  ResponseEntity<ErrorResponse> method(HttpRequestMethodNotSupportedException ex, HttpServletRequest req) {
    return build(ErrorCode.METHOD_NOT_ALLOWED, null, req, NOTHING, ex.getHeaders());
  }

  @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
  ResponseEntity<ErrorResponse> mediaType(HttpMediaTypeNotSupportedException ex, HttpServletRequest req) {
    return build(ErrorCode.UNSUPPORTED_MEDIA_TYPE, null, req, NOTHING, ex.getHeaders());
  }

  @ExceptionHandler(HttpMediaTypeNotAcceptableException.class)
  ResponseEntity<ErrorResponse> notAcceptable(HttpMediaTypeNotAcceptableException ex, HttpServletRequest req) {
    return build(ErrorCode.NOT_ACCEPTABLE, null, req, NOTHING, ex.getHeaders());
  }

  /** The JPA types arrive as they are when the entity manager is used directly. */
  @ExceptionHandler({OptimisticLockingFailureException.class, PessimisticLockingFailureException.class,
    OptimisticLockException.class, PessimisticLockException.class, LockTimeoutException.class})
  ResponseEntity<ErrorResponse> locking(Exception ex, HttpServletRequest req) {
    log.info("Lock conflict at {}: {}", req.getRequestURI(), ex.getClass().getSimpleName());
    return build(ErrorCode.CONCURRENT_MODIFICATION, null, req, NOTHING);
  }

  /** Usually an exhausted connection pool. A moment later there may be a free connection. */
  @ExceptionHandler(CannotCreateTransactionException.class)
  ResponseEntity<ErrorResponse> noConnection(CannotCreateTransactionException ex, HttpServletRequest req) {
    log.warn("No database transaction at {}", req.getRequestURI(), ex);
    var headers = new HttpHeaders();
    headers.set(HttpHeaders.RETRY_AFTER, "1");
    return build(ErrorCode.SERVICE_UNAVAILABLE, null, req, NOTHING, headers);
  }

  /** Unique or check constraint. The database message names columns, so it is logged and not returned. */
  @ExceptionHandler(DataIntegrityViolationException.class)
  ResponseEntity<ErrorResponse> integrity(DataIntegrityViolationException ex, HttpServletRequest req) {
    log.warn("Constraint violation at {}", req.getRequestURI(), ex);
    return build(ErrorCode.DUPLICATE_RESOURCE, null, req, NOTHING);
  }

  @ExceptionHandler(AuthenticationException.class)
  ResponseEntity<ErrorResponse> auth(AuthenticationException ex, HttpServletRequest req) {
    return build(ErrorCode.UNAUTHORIZED, ex.getMessage(), req, NOTHING);
  }

  @ExceptionHandler(AccessDeniedException.class)
  ResponseEntity<ErrorResponse> denied(AccessDeniedException ex, HttpServletRequest req) {
    log.warn("Access denied at {}: {}", req.getRequestURI(), ex.getMessage());
    return build(ErrorCode.FORBIDDEN, null, req, NOTHING);
  }

  @ExceptionHandler(Exception.class)
  ResponseEntity<ErrorResponse> unknown(Exception ex, HttpServletRequest req) {
    log.error("Unhandled error at {}", req.getRequestURI(), ex);
    return build(ErrorCode.INTERNAL_ERROR, null, req, NOTHING); // never leak internals
  }

  private ResponseEntity<ErrorResponse> build(ErrorCode code, String message, HttpServletRequest req,
                                              Consumer<ErrorResponse.ErrorResponseBuilder> extra) {
    return build(code, message, req, extra, HttpHeaders.EMPTY);
  }

  private ResponseEntity<ErrorResponse> build(ErrorCode code, String message, HttpServletRequest req,
                                              Consumer<ErrorResponse.ErrorResponseBuilder> extra,
                                              HttpHeaders headers) {
    var body = ErrorResponse.builder()
        .timestamp(clock.instant())
        .status(code.getStatus().value())
        .code(code.name())
        .message(StringUtils.defaultIfBlank(message, code.getDefaultMessage()))
        .path(req.getRequestURI())
        .traceId(MDC.get("traceId"));
    extra.accept(body);
    return ResponseEntity.status(code.getStatus())
        .headers(headers)
        .contentType(MediaType.APPLICATION_JSON) // fixed, so an odd Accept header cannot hide the error
        .body(body.build());
  }
}
