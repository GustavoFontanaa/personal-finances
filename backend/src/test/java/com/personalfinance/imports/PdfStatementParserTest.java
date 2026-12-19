package com.personalfinance.imports;

import com.personalfinance.common.ApiException;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.encryption.AccessPermission;
import org.apache.pdfbox.pdmodel.encryption.StandardProtectionPolicy;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.apache.pdfbox.pdmodel.font.Standard14Fonts;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class PdfStatementParserTest {

    private final PdfStatementParser parser = new PdfStatementParser();

    @Test
    void parsesNubankInvoiceTextFixture() {
        String sample = """
                Nu Pagamentos S.A. - Fatura Nubank
                Vencimento: 10/12/2026
                Total da fatura: R$ 1.250,40
                12 NOV iFood *Restaurante Demo 45,90
                18 NOV Loja Exemplo Parcela 2/5 120,00
                01 DEZ Pagamento recebido -1.250,00
                """;
        var ctx = new StatementParser.ImportContext("fatura_nu.pdf", ImportFormat.PDF, "NUBANK", null, null, null, true);
        var result = parser.parseExtractedText(sample, ctx, false);

        assertThat(result.detectedBank()).isEqualTo("NUBANK");
        assertThat(result.referenceMonth()).isEqualTo("2026-12");
        assertThat(result.statementTotal()).isEqualByComparingTo("1250.40");
        assertThat(result.rows()).hasSize(3);
        assertThat(result.rows().get(0).amount()).isEqualByComparingTo("-45.90");
        assertThat(result.rows().get(1).installmentNumber()).isEqualTo(2);
        assertThat(result.rows().get(1).installmentTotal()).isEqualTo(5);
    }

    @Test
    void decryptsPasswordProtectedPdfInMemory() throws IOException {
        byte[] encryptedPdf = buildPdf(List.of(
                "CAIXA ECONOMICA FEDERAL",
                "05/12/2026 SUPERMERCADO DEMO 180,50 D",
                "06/12/2026 CREDITO SALARIO 3.000,00 C"
        ), "123456");

        var wrongCtx = new StatementParser.ImportContext("caixa.pdf", ImportFormat.PDF, "CAIXA", "000000", null, null, false);
        assertThatThrownBy(() -> parser.parse(encryptedPdf, wrongCtx))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("Senha incorreta");

        var okCtx = new StatementParser.ImportContext("caixa.pdf", ImportFormat.PDF, "CAIXA", "123456", null, null, false);
        var result = parser.parse(encryptedPdf, okCtx);

        assertThat(result.encryptedPdf()).isTrue();
        assertThat(result.detectedBank()).isEqualTo("CAIXA");
        assertThat(result.rows()).hasSize(2);
        assertThat(result.rows().get(0).amount()).isEqualByComparingTo("-180.50");
        assertThat(result.rows().get(1).amount()).isEqualByComparingTo("3000.00");
    }

    private byte[] buildPdf(List<String> lines, String password) throws IOException {
        try (PDDocument doc = new PDDocument(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            PDPage page = new PDPage();
            doc.addPage(page);
            try (PDPageContentStream cs = new PDPageContentStream(doc, page)) {
                cs.beginText();
                cs.setFont(new PDType1Font(Standard14Fonts.FontName.HELVETICA), 11);
                cs.setLeading(16f);
                cs.newLineAtOffset(50, 720);
                for (String line : lines) {
                    cs.showText(line);
                    cs.newLine();
                }
                cs.endText();
            }
            if (password != null && !password.isBlank()) {
                AccessPermission ap = new AccessPermission();
                StandardProtectionPolicy spp = new StandardProtectionPolicy(password, password, ap);
                spp.setEncryptionKeyLength(128);
                doc.protect(spp);
            }
            doc.save(out);
            return out.toByteArray();
        }
    }
}
