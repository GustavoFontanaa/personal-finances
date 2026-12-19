package com.personalfinance.imports;

import com.personalfinance.cards.CardService;
import com.personalfinance.cards.CreditCard;
import com.personalfinance.ledger.Institution;
import com.personalfinance.reporting.ReportingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.mock.web.MockMultipartFile;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.io.IOException;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

@SpringBootTest
@ActiveProfiles("test")
@Transactional
class ImportFlowIntegrationTest {

    @Autowired private ImportService importService;
    @Autowired private CardService cardService;
    @Autowired private ReportingService reportingService;

    private static final UUID CAIXA_ACCOUNT_ID = UUID.fromString("10000000-0000-0000-0000-000000000002");

    @Test
    void fullImportDeduplicationConfirmAndRevertFlow() throws IOException {
        CreditCard card = cardService.createCard(
                "Cartão Roxinho Demo", Institution.NUBANK, "1234", 25, 5,
                new BigDecimal("5000.00"), "#8B5CF6"
        );

        byte[] ofxBytes = loadFixture("/fixtures/caixa_sample.ofx");
        byte[] csvBytes = loadFixture("/fixtures/nubank_card_sample.csv");

        var ofxFile = new MockMultipartFile("files", "caixa.ofx", "application/x-ofx", ofxBytes);
        var csvFile = new MockMultipartFile("files", "nubank_card.csv", "text/csv", csvBytes);

        // 1. Upload both files in one batch (staging)
        var batch = importService.createStagingBatch(
                List.of(ofxFile, csvFile),
                List.of(
                        new ImportService.UploadFileMeta(CAIXA_ACCOUNT_ID, null, "CAIXA", null),
                        new ImportService.UploadFileMeta(null, card.getId(), "NUBANK", null)
                )
        );
        assertThat(batch.status()).isEqualTo(BatchStatus.STAGING);
        assertThat(batch.totalRows()).isEqualTo(7);
        assertThat(batch.duplicateRows()).isZero();

        // Cross-file match: R$ 1.250,00 bill payment paired automatically!
        long matchedPayments = batch.rows().stream()
                .filter(r -> r.matchedCounterpartStagingId() != null)
                .count();
        assertThat(matchedPayments).isEqualTo(2);

        // 2. Confirm atomically
        var confirmed = importService.confirmBatch(batch.id());
        assertThat(confirmed.status()).isEqualTo(BatchStatus.CONFIRMED);

        var summary = reportingService.getMonthlySummary("2026-12");
        assertThat(summary.totalIncome()).isEqualByComparingTo("5000.00");
        // Bill payment (1250) must NOT count as expense! Only 87.50 + 320.45 + 199.90 + 55.90 = 663.75
        assertThat(summary.totalExpense()).isEqualByComparingTo("663.75");

        // 3. Re-uploading same OFX flags all rows as duplicate
        var dupBatch = importService.createStagingBatch(
                List.of(ofxFile),
                List.of(new ImportService.UploadFileMeta(CAIXA_ACCOUNT_ID, null, "CAIXA", null))
        );
        assertThat(dupBatch.duplicateRows()).isEqualTo(3);
        assertThat(dupBatch.files().getFirst().alreadyImported()).isTrue();

        // 4. Revert batch atomically — monthly totals return to zero!
        var reverted = importService.revertBatch(batch.id());
        assertThat(reverted.status()).isEqualTo(BatchStatus.REVERTED);

        var afterRevert = reportingService.getMonthlySummary("2026-12");
        assertThat(afterRevert.totalIncome()).isEqualByComparingTo("0.00");
        assertThat(afterRevert.totalExpense()).isEqualByComparingTo("0.00");
    }

    private byte[] loadFixture(String path) throws IOException {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            assertThat(is).isNotNull();
            return is.readAllBytes();
        }
    }
}
