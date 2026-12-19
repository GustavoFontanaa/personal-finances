package com.personalfinance.imports;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;

import static org.assertj.core.api.Assertions.assertThat;

class CsvParsersTest {

    private final NubankCardCsvParser nubankCardParser = new NubankCardCsvParser();
    private final NubankAccountCsvParser nubankAccountParser = new NubankAccountCsvParser();
    private final CaixaCsvParser caixaCsvParser = new CaixaCsvParser();

    @Test
    void parsesNubankCardCsvWithNegatedPurchasesAndInstallments() throws IOException {
        byte[] content = loadFixture("/fixtures/nubank_card_sample.csv");
        var ctx = new StatementParser.ImportContext("nubank_fatura.csv", ImportFormat.CSV, "NUBANK", null, null, null, true);

        assertThat(nubankCardParser.supports(ctx, content)).isTrue();
        var result = nubankCardParser.parse(content, ctx);

        assertThat(result.detectedBank()).isEqualTo("NUBANK");
        assertThat(result.rows()).hasSize(4);
        assertThat(result.rows().get(0).amount()).isEqualByComparingTo("-320.45");
        assertThat(result.rows().get(1).installmentNumber()).isEqualTo(2);
        assertThat(result.rows().get(1).installmentTotal()).isEqualTo(6);
        // Payment received becomes positive inflow on card account
        assertThat(result.rows().get(3).amount()).isEqualByComparingTo("1250.00");
    }

    @Test
    void parsesNubankAccountCsvWithFitId() throws IOException {
        byte[] content = loadFixture("/fixtures/nubank_account_sample.csv");
        var ctx = new StatementParser.ImportContext("nu_conta.csv", ImportFormat.CSV, "NUBANK", null, null, null, false);

        assertThat(nubankAccountParser.supports(ctx, content)).isTrue();
        var result = nubankAccountParser.parse(content, ctx);

        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0).fitId()).isEqualTo("nu-anon-001");
        assertThat(result.rows().get(0).amount()).isEqualByComparingTo("1500.00");
        assertThat(result.rows().get(1).amount()).isEqualByComparingTo("-45.90");
    }

    @Test
    void parsesCaixaCsvSkippingMetadataAndBalances() throws IOException {
        byte[] content = loadFixture("/fixtures/caixa_sample.csv");
        var ctx = new StatementParser.ImportContext("caixa_extrato.csv", ImportFormat.CSV, "CAIXA", null, null, null, false);

        assertThat(caixaCsvParser.supports(ctx, content)).isTrue();
        var result = caixaCsvParser.parse(content, ctx);

        assertThat(result.detectedBank()).isEqualTo("CAIXA");
        assertThat(result.rows()).hasSize(3);
        assertThat(result.rows().get(0).amount()).isEqualByComparingTo("-210.35");
        assertThat(result.rows().get(0).fitId()).isEqualTo("123456");
        assertThat(result.rows().get(1).amount()).isEqualByComparingTo("500.00");
        // Placeholder "000000" doc number must be ignored as fitId
        assertThat(result.rows().get(2).fitId()).isNull();
    }

    private byte[] loadFixture(String path) throws IOException {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            assertThat(is).isNotNull();
            return is.readAllBytes();
        }
    }
}
