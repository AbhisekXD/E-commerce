package com.shop.platform.api;

import com.shop.common.response.ApiResponse;
import com.shop.platform.application.PlatformSummaryService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
class PlatformSummaryController {

  private final PlatformSummaryService summary;

  @GetMapping("/api/platform/summary")
  ApiResponse<PlatformSummaryService.Summary> summary() {
    return ApiResponse.ok(summary.summary());
  }
}
