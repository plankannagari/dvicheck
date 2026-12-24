package com.dvicheck.backend.service;

import com.dvicheck.backend.util.LogSafe;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
@RequiredArgsConstructor
@Slf4j
public class SpendingNarrativeService {

    private static final String FALLBACK_NARRATIVE =
        "Your weekly spending summary is ready. Check your top items below.";

    private static final String SYSTEM_PROMPT = """
        You are a friendly personal spending coach for a household budget app.
        Write a 2-3 sentence weekly spending summary that is encouraging, specific, and actionable.
        Use the spending data provided. Be warm but direct. Never generic.
        Focus on one key insight and one specific actionable suggestion.
        Do not use bullet points. Plain conversational sentences only.
        Do not mention app names or refer to yourself as an AI.""";

    private final GeminiClient geminiClient;
    private final Map<String, String> narrativeCache = new ConcurrentHashMap<>();

    public String generateNarrative(NarrativeContext ctx, UUID userId, LocalDate weekStart) {
        String cacheKey = userId + "_" + weekStart;
        if (narrativeCache.containsKey(cacheKey)) {
            log.debug("Returning cached narrative");
            return narrativeCache.get(cacheKey);
        }

        String narrative = fetchNarrative(ctx);
        if (narrative == null) {
            // Day 40: don't cache a failure — the next visit retries instead of being stuck on
            // the fallback for the rest of the week
            return FALLBACK_NARRATIVE;
        }
        narrativeCache.put(cacheKey, narrative);
        return narrative;
    }

    public void clearCache() {
        narrativeCache.clear();
    }

    private String fetchNarrative(NarrativeContext ctx) {
        try {
            String userPrompt = buildUserPrompt(ctx);

            // Day 40: shared GeminiClient — thinking OFF, 5 s connect / 20 s per call, key in a header,
            // truncated output throws. Prose, not JSON, so jsonResponse=false.
            // 2048, not ~400: with a system prompt this model sometimes thinks anyway (600-900 tokens,
            // measured Day 40) and thinking shares the output cap.
            String text = geminiClient.generate(SYSTEM_PROMPT, userPrompt, 0, 2048, false, 0);
            String narrative = text.trim();
            log.info("SpendingNarrativeService: generated narrative ({} chars)", narrative.length());
            return narrative;
        } catch (Exception e) {
            // scrubbed: parse errors quote the model output (receipt items); URLs may carry ?key=
            log.warn("SpendingNarrativeService failed", LogSafe.scrubbed(e));
            return null;
        }
    }

    private String buildUserPrompt(NarrativeContext ctx) {
        double avoidablePercent = ctx.totalSpent().compareTo(BigDecimal.ZERO) > 0
            ? ctx.avoidableSpend().doubleValue() / ctx.totalSpent().doubleValue() * 100
            : 0.0;
        String topItems = ctx.topItemNames() == null || ctx.topItemNames().isEmpty()
            ? "none"
            : String.join(", ", ctx.topItemNames());

        return """
            Weekly spending data:
            Total spent this week: $%.2f
            Avoidable spend: $%.2f (%.0f%% of total)
            vs last week: %+.1f%%
            Bills scanned: %d
            Household size: %d people
            Most bought this week: %s
            Biggest spend category: %s

            Write a 2-3 sentence personalised spending summary.
            """.formatted(
                ctx.totalSpent(),
                ctx.avoidableSpend(),
                avoidablePercent,
                ctx.vsLastWeekPercent(),
                ctx.billsScanned(),
                ctx.householdSize(),
                topItems,
                ctx.topCategory()
            );
    }

    public record NarrativeContext(
            BigDecimal totalSpent,
            BigDecimal avoidableSpend,
            BigDecimal prevWeekTotal,
            double vsLastWeekPercent,
            int billsScanned,
            int householdSize,
            String topCategory,
            List<String> topItemNames
    ) {}
}
