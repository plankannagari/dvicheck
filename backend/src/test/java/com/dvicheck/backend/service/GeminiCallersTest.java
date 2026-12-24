package com.dvicheck.backend.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.math.BigDecimal;
import java.net.SocketTimeoutException;
import java.time.LocalDate;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/** Day 40: receipt parsing, item analysis and the narrative go through GeminiClient with thinking off. */
class GeminiCallersTest {

    private final GeminiClient gemini = mock(GeminiClient.class);
    private final ObjectMapper mapper = new ObjectMapper();

    @Test
    void parser_callsGeminiWithThinkingOff_andParsesItems() throws IOException {
        when(gemini.generate(anyString(), anyString(), anyDouble(), anyInt(), eq(true), eq(0)))
                .thenReturn("[{\"name\":\"Milk 2L\",\"quantity\":1,\"unitPrice\":2.2,\"totalPrice\":2.2}]");
        var parser = new GeminiReceiptParser(mock(ReceiptParser.class), mapper, gemini);

        var items = parser.parse("MILK 2L 2.20");

        assertThat(items).hasSize(1);
        assertThat(items.get(0).name()).isEqualTo("Milk 2L");
        verify(gemini).generate(anyString(), anyString(), eq(0.0), anyInt(), eq(true), eq(0));
    }

    @Test
    void parser_timeout_fallsBackToHeuristic() throws IOException {
        when(gemini.generate(anyString(), anyString(), anyDouble(), anyInt(), any(Boolean.class), any()))
                .thenThrow(new SocketTimeoutException("timeout"));
        ReceiptParser heuristic = mock(ReceiptParser.class);
        when(heuristic.parse(anyString())).thenReturn(
                new ReceiptParser.ParsedReceipt(null, List.of(), null));

        new GeminiReceiptParser(heuristic, mapper, gemini).parse("SOME TEXT");

        verify(heuristic).parse("SOME TEXT");
    }

    @Test
    void analyser_timeout_fallsBackToEssential() throws IOException {
        when(gemini.generate(anyString(), anyString(), anyDouble(), anyInt(), any(Boolean.class), any()))
                .thenThrow(new SocketTimeoutException("timeout"));
        var item = new ReceiptParser.ParsedLineItem("Bread", BigDecimal.ONE, BigDecimal.ONE, BigDecimal.ONE);

        var result = new GeminiItemAnalyser(mapper, gemini).analyseItems(List.of(item), 2);

        assertThat(result).hasSize(1);
        assertThat(result.get(0).category()).isEqualTo("ESSENTIAL");
    }

    @Test
    void narrative_failureIsNotCached_nextCallRetries() throws IOException {
        when(gemini.generate(anyString(), anyString(), anyDouble(), anyInt(), eq(false), eq(0)))
                .thenThrow(new SocketTimeoutException("timeout"))
                .thenReturn("You spent less this week.");
        var svc = new SpendingNarrativeService(gemini);
        var ctx = new SpendingNarrativeService.NarrativeContext(
                BigDecimal.TEN, BigDecimal.ONE, BigDecimal.TEN, 0.0, 1, 1, "ESSENTIAL", List.of());
        UUID user = UUID.randomUUID();
        LocalDate week = LocalDate.of(2026, 12, 21);

        String first = svc.generateNarrative(ctx, user, week);
        String second = svc.generateNarrative(ctx, user, week);
        String third = svc.generateNarrative(ctx, user, week);

        assertThat(first).isNotEqualTo("You spent less this week."); // fallback, not cached
        assertThat(second).isEqualTo("You spent less this week.");
        assertThat(third).isEqualTo(second);                          // success is cached
        verify(gemini, times(2)).generate(anyString(), anyString(), anyDouble(), anyInt(), eq(false), eq(0));
    }
}
