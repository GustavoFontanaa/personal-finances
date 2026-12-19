package com.personalfinance.imports;

import com.personalfinance.common.ApiException;
import org.springframework.stereotype.Component;

import java.util.Comparator;
import java.util.List;

@Component
public class StatementParserRegistry {

    private final List<StatementParser> parsers;

    public StatementParserRegistry(List<StatementParser> parsers) {
        this.parsers = parsers.stream()
                .sorted(Comparator.comparingInt(StatementParser::order))
                .toList();
    }

    public StatementParser resolve(StatementParser.ImportContext context, byte[] content) {
        byte[] sample = content.length <= 1024 ? content : java.util.Arrays.copyOf(content, 1024);
        return parsers.stream()
                .filter(p -> p.supports(context, sample))
                .findFirst()
                .orElseThrow(() -> ApiException.badRequest(
                        "Formato de arquivo não suportado (" + context.filename() + "). Envie OFX, CSV ou PDF."
                ));
    }
}
