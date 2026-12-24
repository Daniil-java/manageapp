package com.kuklin.manageapp.bots.channelposter.video;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.kuklin.manageapp.aiconversation.models.enums.AiMessageType;
import com.kuklin.manageapp.aiconversation.providers.impl.OpenAiProviderProcessor;
import com.kuklin.manageapp.bots.channelposter.telegram.ChannelPosterBotKeyComponent;
import com.kuklin.manageapp.common.telegram.BotIdentifier;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** Запросы к ИИ для роликов: ответ — всегда разобранный JSON-объект, иначе исключение. */
@Component
@RequiredArgsConstructor
public class VideoAiClient {

    private final OpenAiProviderProcessor openAiProviderProcessor;
    private final ChannelPosterBotKeyComponent keys;
    private final ObjectMapper objectMapper;

    /** Оценки и разбор: одинаковые данные — одинаковый ответ. */
    public JsonNode fetchJson(String prompt, String logName) throws Exception {
        return parseObject(openAiProviderProcessor.fetchJsonResponse(
                keys.getAiKey(), prompt, BotIdentifier.CHANNEL_POSTER, logName, AiMessageType.TEXT));
    }

    /** Идеи и тексты: высокая температура, чтобы не повторялись. */
    public JsonNode fetchCreativeJson(String prompt, String logName) throws Exception {
        return parseObject(openAiProviderProcessor.fetchCreativeJsonResponse(
                keys.getAiKey(), prompt, BotIdentifier.CHANNEL_POSTER, logName, AiMessageType.TEXT));
    }

    private JsonNode parseObject(String raw) throws Exception {
        JsonNode root = raw == null || raw.isBlank() ? null : objectMapper.readTree(raw);
        if (root == null || !root.isObject()) {
            throw new IllegalArgumentException("ответ ИИ не похож на JSON-объект");
        }
        return root;
    }
}
