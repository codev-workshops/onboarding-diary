package com.onboardingdiary.service;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class RecoveryCodeServiceTest {

    @Test
    void normalizeAcceptsSeparatorsCaseAndCrockfordLookalikes() {
        assertThat(RecoveryCodeService.normalize("abcde-12345")).isEqualTo("ABCDE12345");
        assertThat(RecoveryCodeService.normalize(" ABCDE 12345 ")).isEqualTo("ABCDE12345");
        assertThat(RecoveryCodeService.normalize("OIL00-12345")).isEqualTo("01100" + "12345");
        assertThat(RecoveryCodeService.normalize("ABCDE-1234")).isNull();
        assertThat(RecoveryCodeService.normalize("ABCDE-1234U")).isNull();
        assertThat(RecoveryCodeService.normalize(null)).isNull();
    }
}
