package com.shop.payment.infrastructure;

import static org.assertj.core.api.Assertions.assertThat;

import com.shop.payment.infrastructure.RazorpayProperties.Credentials;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RazorpayPropertiesTest {

  private static RazorpayProperties with(Map<String, Credentials> shops) {
    return new RazorpayProperties("http://localhost", "id", "platform-secret", "hook", shops);
  }

  @Test
  void aShopUsesItsOwnAccountAndNeverFallsBackFromAnIncompleteOne() {
    var own = new Credentials("own", "own-secret", "own-hook");
    var props = with(Map.of("own", own, "half", new Credentials("half", "", null)));
    assertThat(props.forShop("own")).contains(own);
    assertThat(props.forShop("other")).get().extracting(Credentials::keyId).isEqualTo("id");
    assertThat(props.forShop("half")).isEmpty();
    assertThat(with(null).forShop("own")).isPresent();
    assertThat(new RazorpayProperties("", "", "", "", null).forShop("own")).isEmpty();
  }

  @Test
  void secretsNeverAppearInLogs() {
    var own = new Credentials("own", "own-secret", "own-hook");
    assertThat(with(Map.of("own", own)).toString() + own).doesNotContain("secret", "hook");
  }
}
