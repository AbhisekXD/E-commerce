package com.shop.platform.api;

import com.shop.common.response.ApiResponse;
import com.shop.platform.application.DeadLetterService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/platform/dlt")
@RequiredArgsConstructor
class DeadLetterController {

  private final DeadLetterService deadLetters;

  record Replayed(int messages) {}

  @PostMapping("/{topic}/replay")
  ApiResponse<Replayed> replay(@PathVariable String topic) {
    return ApiResponse.ok(new Replayed(deadLetters.replay(topic)));
  }
}
