package com.shop.media.application.port;

public interface RenditionPort {

  /** Creates the resized copies of a confirmed image. Safe to call twice. */
  void createFor(Long mediaId);
}
