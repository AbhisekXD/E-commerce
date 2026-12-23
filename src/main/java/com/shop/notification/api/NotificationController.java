package com.shop.notification.api;

import com.shop.common.response.ApiResponse;
import com.shop.common.response.PageResponse;
import com.shop.common.util.PageUtils;
import com.shop.customer.application.CustomerResolver;
import com.shop.notification.application.NotificationService;
import com.shop.notification.domain.Notification;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/notifications")
@PreAuthorize("hasRole('CUSTOMER')")
@RequiredArgsConstructor
class NotificationController {

  private final NotificationService notifications;
  private final CustomerResolver customers;

  record NotificationView(Long id, String title, String link, boolean read, Instant createdAt) {
    static NotificationView of(Notification n) {
      return new NotificationView(n.getId(), n.getTitle(), n.getLink(), n.isRead(), n.getCreatedAt());
    }
  }

  @GetMapping
  ApiResponse<PageResponse<NotificationView>> list(Pageable page) {
    Pageable safe = PageUtils.safe(page);
    Pageable newestFirst = PageRequest.of(safe.getPageNumber(), safe.getPageSize()); // the order is fixed
    return ApiResponse.ok(PageResponse.from(
        notifications.list(customers.currentCustomerId(), newestFirst).map(NotificationView::of)));
  }

  @PostMapping("/{id}/read")
  @ResponseStatus(HttpStatus.NO_CONTENT)
  void read(@PathVariable Long id) {
    notifications.markRead(customers.currentCustomerId(), id);
  }
}
