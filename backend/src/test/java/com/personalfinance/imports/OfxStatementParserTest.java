package com.personalfinance.imports;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.io.InputStream;
import java.time.LocalDate;

import static org.assertj.core.api.Assertions.assertThat;

class OfxStatementParserTest {

    private final OfxStatementParser parser = new OfxStatementParser();

    @Test
    void parsesCaixaSgmlOfxFixture() throws IOException {
        byte[] content = loadFixture("/fixtures/caixa_sample.ofx");
        var ctx = new StatementParser.ImportContext("caixa.ofx", ImportFormat.OFX, null, null, null, null, false);

        assertThat(parser.supports(ctx, content)).isTrue();
        var result = parser.parse(content, ctx);

        assertThat(result.detectedBank()).isEqualTo("CAIXA");
        assertThat(result.rows()).hasSize(3);
        assertThat(result.rows().get(0).fitId()).isEqualTo("FIT-ANONYM-001");
        assertThat(result.rows().get(0).amount()).isEqualByComparingTo("5000.00");
        assertThat(result.rows().get(0).date()).isEqualTo(LocalDate.of(2026, 12, 5));
        assertThat(result.rows().get(1).amount()).isEqualByComparingTo("-87.50");
        assertThat(result.rows().get(2).amount()).isEqualByComparingTo("-1250.00");
    }

    private byte[] loadFixture(String path) throws IOException {
        try (InputStream is = getClass().getResourceAsStream(path)) {
            assertThat(is).isNotNull();
            return is.readAllBytes();
        }
    }
}
