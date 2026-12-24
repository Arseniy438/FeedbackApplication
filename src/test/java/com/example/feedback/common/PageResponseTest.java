package com.example.feedback.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;

class PageResponseTest {
  @Test
  void emptyAndIntermediatePageFlagsFollowTheContract() {
    var empty = PageResponse.from(new PageImpl<>(List.of(), PageRequest.of(0, 20), 0));
    assertThat(empty.first()).isTrue();
    assertThat(empty.last()).isTrue();
    assertThat(empty.totalPages()).isZero();
    var middle = PageResponse.from(new PageImpl<>(List.of("item"), PageRequest.of(1, 1), 3));
    assertThat(middle.first()).isFalse();
    assertThat(middle.last()).isFalse();
    assertThat(middle.totalPages()).isEqualTo(3);
  }

  @Test
  void lastFlagDoesNotOverflowForMaximumPageNumber() {
    var page =
        PageResponse.from(new PageImpl<>(List.of(), PageRequest.of(Integer.MAX_VALUE, 100), 3));
    assertThat(page.content()).isEmpty();
    assertThat(page.page()).isEqualTo(Integer.MAX_VALUE);
    assertThat(page.totalElements()).isEqualTo(3);
    assertThat(page.first()).isFalse();
    assertThat(page.last()).isTrue();
  }
}
