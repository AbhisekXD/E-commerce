package com.shop.media.api;

import com.shop.common.response.ApiResponse;
import com.shop.media.application.MediaService;
import com.shop.media.application.MediaService.MediaView;
import com.shop.media.application.MediaService.UploadTicket;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin/media")
@RequiredArgsConstructor
class MediaAdminController {

  private final MediaService media;

  /** The file name is accepted for the contract but never used: the stored name is random. */
  record UploadUrlRequest(@NotNull Long productId, @Size(max = 255) String fileName, @NotBlank String contentType,
      @NotNull Long size) {}

  record ConfirmRequest(@NotNull Long productId, @NotBlank @Size(max = 255) String key, Long optionValueId) {}

  @PostMapping("/upload-url")
  ApiResponse<UploadTicket> uploadUrl(@Valid @RequestBody UploadUrlRequest request) {
    return ApiResponse.ok(media.uploadUrl(request.productId(), request.contentType(), request.size()));
  }

  @PostMapping("/confirm")
  @ResponseStatus(HttpStatus.CREATED)
  ApiResponse<MediaView> confirm(@Valid @RequestBody ConfirmRequest request) {
    return ApiResponse.ok(media.confirm(request.productId(), request.key(), request.optionValueId()));
  }

  @DeleteMapping("/{id}")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void delete(@PathVariable Long id) {
    media.delete(id);
  }
}
