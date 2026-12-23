package com.shop.common.exception;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.ConstraintViolationException;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Map;
import java.util.Set;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.slf4j.MDC;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.transaction.CannotCreateTransactionException;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.resource.NoResourceFoundException;

class GlobalExceptionHandlerTest {

  private static final Instant NOW = Instant.parse("2026-01-02T03:04:05Z");

  private final FailingController controller = new FailingController();
  private final MockMvc mvc = MockMvcBuilders.standaloneSetup(controller)
      .setControllerAdvice(new GlobalExceptionHandler(Clock.fixed(NOW, ZoneOffset.UTC)))
      .build();

  @AfterEach
  void clearTrace() {
    MDC.clear();
  }

  @Test
  void appExceptionKeepsCodeMessageDetailsAndTrace() throws Exception {
    MDC.put("traceId", "abc123");
    controller.failure = () -> new NotFoundException("Order", 7);
    mvc.perform(get("/fail"))
        .andExpect(status().isNotFound())
        .andExpect(jsonPath("$.timestamp").exists())
        .andExpect(jsonPath("$.status").value(404))
        .andExpect(jsonPath("$.code").value("RESOURCE_NOT_FOUND"))
        .andExpect(jsonPath("$.message").value("Order 7 not found"))
        .andExpect(jsonPath("$.path").value("/fail"))
        .andExpect(jsonPath("$.traceId").value("abc123"))
        .andExpect(jsonPath("$.details.entity").value("Order"));
  }

  @Test
  void anExhaustedConnectionPoolAsksToRetry() throws Exception {
    controller.failure = () -> new CannotCreateTransactionException("secret");
    mvc.perform(get("/fail"))
        .andExpect(status().isServiceUnavailable())
        .andExpect(header().string("Retry-After", "1"))
        .andExpect(jsonPath("$.code").value("SERVICE_UNAVAILABLE"))
        .andExpect(content().string(not(containsString("secret"))));
  }

  static Stream<Arguments> mappedExceptions() {
    return Stream.of(
        Arguments.of(new ObjectOptimisticLockingFailureException("Order", 1), 409, "CONCURRENT_MODIFICATION"),
        Arguments.of(new jakarta.persistence.OptimisticLockException("secret"), 409, "CONCURRENT_MODIFICATION"),
        Arguments.of(new CannotAcquireLockException("secret"), 409, "CONCURRENT_MODIFICATION"),
        Arguments.of(new DataIntegrityViolationException("secret"), 409, "DUPLICATE_RESOURCE"),
        Arguments.of(new AccessDeniedException("secret"), 403, "FORBIDDEN"),
        Arguments.of(new ConstraintViolationException("secret", Set.of()), 400, "VALIDATION_FAILED"),
        Arguments.of(new NoResourceFoundException(HttpMethod.GET, "secret"), 404, "RESOURCE_NOT_FOUND"),
        Arguments.of(new IllegalStateException("secret"), 500, "INTERNAL_ERROR"));
  }

  @ParameterizedTest
  @MethodSource("mappedExceptions")
  void mapsToStatusAndCodeWithoutLeakingTheMessage(Exception ex, int status, String code) throws Exception {
    controller.failure = () -> ex;
    mvc.perform(get("/fail"))
        .andExpect(status().is(status))
        .andExpect(jsonPath("$.code").value(code))
        .andExpect(content().string(not(containsString("secret"))));
  }

  @Test
  void authenticationFailureIs401() throws Exception {
    controller.failure = () -> new BadCredentialsException("Invalid credentials");
    mvc.perform(get("/fail"))
        .andExpect(status().isUnauthorized())
        .andExpect(jsonPath("$.code").value("UNAUTHORIZED"))
        .andExpect(jsonPath("$.message").value("Invalid credentials"));
  }

  @Test
  void invalidBodyListsFieldErrors() throws Exception {
    mvc.perform(post("/items").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\" \",\"quantity\":0}"))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.fieldErrors.length()").value(2))
        .andExpect(jsonPath("$.fieldErrors[?(@.field=='quantity')].rejected").value(0));
  }

  @Test
  void invalidMethodParameterNamesTheParameter() throws Exception {
    mvc.perform(get("/header").header("Idempotency-Key", " "))
        .andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"))
        .andExpect(jsonPath("$.fieldErrors[0].field").value("key"));
  }

  @Test
  void invalidReturnValueIsAServerError() throws Exception {
    mvc.perform(get("/bad-return"))
        .andExpect(status().isInternalServerError())
        .andExpect(jsonPath("$.code").value("INTERNAL_ERROR"));
  }

  @Test
  void malformedInputsAre400() throws Exception {
    mvc.perform(post("/items").contentType(MediaType.APPLICATION_JSON).content("{oops"))
        .andExpect(status().isBadRequest()).andExpect(jsonPath("$.message").value("Malformed request"));
    mvc.perform(get("/items/abc")).andExpect(status().isBadRequest());
    mvc.perform(get("/param")).andExpect(status().isBadRequest());
    mvc.perform(get("/header")).andExpect(status().isBadRequest())
        .andExpect(jsonPath("$.code").value("VALIDATION_FAILED"));
  }

  @Test
  void wrongMethodIs405WithAllowHeader() throws Exception {
    mvc.perform(post("/fail"))
        .andExpect(status().isMethodNotAllowed())
        .andExpect(header().string("Allow", "GET"))
        .andExpect(jsonPath("$.code").value("METHOD_NOT_ALLOWED"));
  }

  @Test
  void wrongContentTypeIs415() throws Exception {
    mvc.perform(post("/items").contentType(MediaType.TEXT_PLAIN).content("x"))
        .andExpect(status().isUnsupportedMediaType())
        .andExpect(jsonPath("$.code").value("UNSUPPORTED_MEDIA_TYPE"));
  }

  @Test
  void unacceptableResponseTypeStillGetsAJsonError() throws Exception {
    mvc.perform(get("/param").param("q", "x").accept(MediaType.IMAGE_PNG))
        .andExpect(status().isNotAcceptable())
        .andExpect(content().contentType(MediaType.APPLICATION_JSON))
        .andExpect(jsonPath("$.code").value("NOT_ACCEPTABLE"));
  }

  record Item(@NotBlank String name, @Min(1) int quantity) {}

  @RestController
  static class FailingController {
    private Supplier<Exception> failure;

    @GetMapping("/fail")
    void fail() throws Exception {
      throw failure.get();
    }

    @PostMapping("/items")
    void create(@Valid @RequestBody Item item) {
      // validation runs before the body
    }

    @GetMapping("/items/{id}")
    long byId(@PathVariable("id") long id) {
      return id;
    }

    @GetMapping("/param")
    Map<String, String> param(@RequestParam("q") String q) {
      return Map.of("q", q);
    }

    @GetMapping("/header")
    String header(@RequestHeader("Idempotency-Key") @NotBlank String key) {
      return key;
    }

    @GetMapping("/bad-return")
    @NotBlank
    String badReturn() {
      return "";
    }
  }
}
