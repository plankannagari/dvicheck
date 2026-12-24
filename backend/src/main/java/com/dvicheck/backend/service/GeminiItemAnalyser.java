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
public class GeminiItemAnalyser {

    private static final String SYSTEM_PROMPT = """
        You are a spending analyst. Analyse grocery/utility line items and categorise each one.
        Return ONLY a valid JSON array — no markdown, no explanation.
        Categories: ESSENTIAL (staple foods, medications, basics), REDUCIBLE (branded item with cheaper alternative), AVOIDABLE (impulse/luxury/recently bought again), DUPLICATE (bought very recently).
        For each item include: name, category, reason (max 15 words), suggestion (max 20 words or null), savingEstimate (number or null), confidence (0.0-1.0).
        Be direct and specific. Never vague. Consider household size for portion estimates.""";

    private final ObjectMapper objectMapper;
    private final GeminiClient geminiClient;

    // Reuses ClaudeItemAnalyser.ItemAnalysis rather than declaring its own record, so
    // BillScanController can switch between the two analysers via config with no code change.
    public List<ClaudeItemAnalyser.ItemAnalysis> analyseItems(
            List<ReceiptParser.ParsedLineItem> items, int householdSize) {
        if (items == null || items.isEmpty()) {
            return new ArrayList<>();
        }

        try {
            List<Map<String, Object>> itemPayload = items.stream()
                .map(item -> Map.<String, Object>of("name", item.name(), "price", item.totalPrice()))
                .toList();
            String itemsJson = objectMapper.writeValueAsString(itemPayload);

            String userPrompt = "Household size: " + householdSize + " people.\n"
                + "Analyse these grocery items and categorise each:\n" + itemsJson;

            // Day 40: shared GeminiClient — thinking OFF (gemini-flash-latest is a thinking model and
            // blew OkHttp's 10 s default on real receipts), 5 s connect / 20 s per call, key in a
            // header, and truncated output (finishReason != STOP) throws -> ESSENTIAL fallback.
            String text = geminiClient.generate(SYSTEM_PROMPT, userPrompt, 0, 8192, true, 0);

            // responseMimeType: application/json means fences shouldn't appear, but strip
            // defensively in case Gemini wraps the output anyway.
            String cleanedJson = text.replaceAll("```json|```", "").trim();
            JsonNode analysisArray = objectMapper.readTree(cleanedJson);

            List<ClaudeItemAnalyser.ItemAnalysis> analyses = new ArrayList<>();
            for (JsonNode node : analysisArray) {
                String name = node.path("name").asText();
                String category = node.path("category").asText("ESSENTIAL");
                String reason = node.path("reason").asText("");
                String suggestion = node.hasNonNull("suggestion") ? node.path("suggestion").asText() : null;
                BigDecimal savingEstimate = node.hasNonNull("savingEstimate")
                    ? BigDecimal.valueOf(node.path("savingEstimate").asDouble())
                    : null;
                double confidence = node.path("confidence").asDouble(0.5);

                analyses.add(new ClaudeItemAnalyser.ItemAnalysis(
                    name, category, reason, suggestion, savingEstimate, confidence));
            }

            if (analyses.isEmpty()) {
                log.warn("Gemini returned no usable item analyses");
                return fallback(items);
            }

            log.info("GeminiItemAnalyser: analysed {} items", analyses.size());
            return analyses;
        } catch (Exception e) {
            // scrubbed: parse errors quote the model output (receipt items); URLs may carry ?key=
            log.warn("GeminiItemAnalyser failed", LogSafe.scrubbed(e));
            return fallback(items);
        }
    }

    private List<ClaudeItemAnalyser.ItemAnalysis> fallback(List<ReceiptParser.ParsedLineItem> items) {
        log.warn("GeminiItemAnalyser falling back to default ESSENTIAL categorisation");
        return items.stream()
            .map(item -> new ClaudeItemAnalyser.ItemAnalysis(
                item.name(),
                "ESSENTIAL",
                "Default categorisation — AI analysis unavailable",
                null,
                null,
                0.5))
            .toList();
    }
}
