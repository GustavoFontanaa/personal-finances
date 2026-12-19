package com.personalfinance.imports;

import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

class InstallmentDetectorTest {

    @Test
    void detectsExplicitInstallmentPatterns() {
        assertThat(InstallmentDetector.detect("Loja Tech - Parcela 2/6"))
                .get()
                .extracting(InstallmentDetector.InstallmentInfo::number, InstallmentDetector.InstallmentInfo::total)
                .containsExactly(2, 6);

        assertThat(InstallmentDetector.detect("MOVEIS PARC 03/10"))
                .get()
                .extracting(InstallmentDetector.InstallmentInfo::number, InstallmentDetector.InstallmentInfo::total)
                .containsExactly(3, 10);

        assertThat(InstallmentDetector.detect("Curso Online PARCELA 4 de 12"))
                .get()
                .extracting(InstallmentDetector.InstallmentInfo::number, InstallmentDetector.InstallmentInfo::total)
                .containsExactly(4, 12);
    }

    @Test
    void avoidsDateFalsePositives() {
        assertThat(InstallmentDetector.detect("COMPRA 05/12 MERCADO")).isEmpty();
        assertThat(InstallmentDetector.detect("PAGAMENTO 12/06")).isEmpty();
    }
}
