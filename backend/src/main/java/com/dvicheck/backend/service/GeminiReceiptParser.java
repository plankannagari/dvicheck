package com.dvicheck.backend.service;

import com.dvicheck.backend.util.LogSafe;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

@Service
@RequiredArgsConstructor
@Slf4j
public class GeminiReceiptParser {

    private static final String SYSTEM_PROMPT = """
        You are a receipt parser. Extract line items from receipt OCR text.
        Return ONLY a valid JSON array — no markdown, no explanation, nothing else.
        Each object must have: name (string), quantity (number), unitPrice (number), totalPrice (number).
        If quantity not shown assume 1. Prices are decimal numbers without currency symbols.
        Skip: store name, address, subtotal, tax, total, payment method, date, thank you messages.
        Skip any item where name is a currency code (USD, AUD, GBP, EUR, INR, CAD, SGD) or clearly not a product.
        If no items found return [].""";

    private final ReceiptParser receiptParser;
    private final ObjectMapper objectMapper;
    private final GeminiClient geminiClient;

    public List<ReceiptParser.ParsedLineItem> parse(String rawOcrText) {
        if (rawOcrText == null || rawOcrText.isBlank()) {
            return new ArrayList<>();
        }

        try {
            String userPrompt = "Extract all line items:\n\n" + rawOcrText;

            // Day 40: shared GeminiClient — thinking OFF (gemini-flash-latest is a thinking model and
            // blew OkHttp's 10 s default on real receipts), 5 s connect / 20 s per call, key in a
            // header, and truncated output (finishReason != STOP) throws -> heuristic fallback.
            String text = geminiClient.generate(SYSTEM_PROMPT, userPrompt, 0, 8192, true, 0);

            // responseMimeType: application/json means fences shouldn't appear, but strip
            // defensively in case Gemini wraps the output anyway.
            String cleanedJson = text.replaceAll("```json|```", "").trim();
            JsonNode itemsArray = objectMapper.readTree(cleanedJson);

            List<ReceiptParser.ParsedLineItem> items = new ArrayList<>();
            for (JsonNode itemNode : itemsArray) {
                String name = itemNode.path("name").asText();
                BigDecimal quantity = BigDecimal.valueOf(itemNode.path("quantity").asDouble(1.0));
                BigDecimal unitPrice = BigDecimal.valueOf(itemNode.path("unitPrice").asDouble(0.0));
                BigDecimal totalPrice = BigDecimal.valueOf(itemNode.path("totalPrice").asDouble(0.0));

                if (name.isBlank() || totalPrice.compareTo(BigDecimal.ZERO) <= 0) {
                    continue;
                }

                items.add(new ReceiptParser.ParsedLineItem(name, unitPrice, totalPrice, quantity));
            }

            if (items.isEmpty()) {
                log.warn("Gemini returned no usable line items");
                return fallback(rawOcrText);
            }

            log.info("GeminiReceiptParser extracted {} items", items.size());
            return items;
        } catch (Exception e) {
            // scrubbed: parse errors quote the model output (receipt items); URLs may carry ?key=
            log.warn("GeminiReceiptParser failed", LogSafe.scrubbed(e));
            return fallback(rawOcrText);
        }
    }

    private List<ReceiptParser.ParsedLineItem> fallback(String rawText) {
        log.warn("GeminiReceiptParser falling back to heuristic parser");
        return receiptParser.parse(rawText).items();
    }
}
