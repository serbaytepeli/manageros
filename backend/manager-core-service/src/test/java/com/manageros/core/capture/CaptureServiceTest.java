package com.manageros.core.capture;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class CaptureServiceTest {

    @Test
    void openFollowUpsAreOnlySharedWhenTheNoteRefersToExistingWork() {
        assertThat(CaptureService.mentionsExistingFollowUp("Lisans yenileme onayı tamamlandı.")).isTrue();
        assertThat(CaptureService.mentionsExistingFollowUp("Ahmet'in ithalat işlemleri görevini pazartesiye ÖTELE")).isTrue();
        assertThat(CaptureService.mentionsExistingFollowUp("Bütçe onayını ertele")).isTrue();
        assertThat(CaptureService.mentionsExistingFollowUp("Ahmet'e ithalat işlemleriyle ilgili cumaya kadar bir görev verdim.")).isFalse();
        assertThat(CaptureService.mentionsExistingFollowUp("Mehmet bugün toplantıda çok proaktif davrandı.")).isFalse();
    }
}
