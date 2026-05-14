package com.example.processqa.service;

import com.alibaba.dashscope.aigc.generation.Generation;
import com.alibaba.dashscope.aigc.generation.GenerationOutput;
import com.alibaba.dashscope.aigc.generation.GenerationParam;
import com.alibaba.dashscope.aigc.generation.GenerationResult;
import com.alibaba.dashscope.common.Message;
import com.alibaba.dashscope.common.Role;
import com.alibaba.dashscope.exception.InputRequiredException;
import com.alibaba.dashscope.exception.NoApiKeyException;
import com.example.processqa.dashscope.DashScopeApiKeys;
import com.example.processqa.model.ChatResult;
import com.example.processqa.model.SimilarChunk;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * 工艺问答：向量检索参考资料 + qwen-turbo 生成回答。
 */
@Service
public class ChatService {

    private static final int DEFAULT_TOP_K = 3;

    private final VectorStoreService vectorStoreService;
    private final String dashscopeApiKey;
    private final String chatModel;

    public ChatService(
            VectorStoreService vectorStoreService,
            @Value("${alibaba.dashscope.api-key:}") String dashscopeApiKey,
            @Value("${alibaba.dashscope.chat.model:qwen-turbo}") String chatModel) {
        this.vectorStoreService = vectorStoreService;
        this.dashscopeApiKey = DashScopeApiKeys.resolveConfiguredOrEnv(dashscopeApiKey);
        this.chatModel = chatModel;
    }

    /**
     * 使用 Top3 相关块回答用户问题。
     */
    public ChatResult chat(String question) {
        return chat(question, DEFAULT_TOP_K);
    }

    /**
     * 检索 topK 块 → 拼装 Prompt → 调用 qwen-turbo → 返回答案与 sources。
     */
    public ChatResult chat(String question, int topK) {
        if (question == null) {
            question = "";
        }
        if (dashscopeApiKey.isEmpty()) {
            throw new IllegalStateException(
                    "未配置 DashScope API Key：请设置环境变量 DASHSCOPE_API_KEY，"
                            + "或在 application.properties 中配置 alibaba.dashscope.api-key；"
                            + "使用 IntelliJ 时请在 Run Configuration → Environment variables 中添加 DASHSCOPE_API_KEY。");
        }

        List<SimilarChunk> chunks = vectorStoreService.query(question, topK);
        List<String> sources = new ArrayList<String>();
        StringBuilder refBlock = new StringBuilder();
        int n = 1;
        for (SimilarChunk c : chunks) {
            String body = chunkBody(c);
            if (body.isEmpty()) {
                continue;
            }
            sources.add(body);
            refBlock.append("[").append(n++).append("] ").append(body).append('\n');
        }

        String referencesSection = refBlock.length() > 0 ? refBlock.toString().trim() : "（无）";
        String prompt = buildUserPrompt(referencesSection, question.trim());

        String answer = callQwenTurbo(prompt);
        return new ChatResult(answer, sources);
    }

    private static String buildUserPrompt(String referencesSection, String question) {
        StringBuilder sb = new StringBuilder();
        sb.append("你是一个铸造业工艺专家。根据以下参考资料回答问题。\n");
        sb.append("如果参考资料不足以回答，请明确说\"资料中没有提到\"。\n\n");
        sb.append("参考资料：\n");
        sb.append(referencesSection).append('\n').append('\n');
        sb.append("问题：").append(question).append('\n');
        sb.append("答：");
        return sb.toString();
    }

    private String callQwenTurbo(String userContent) {
        try {
            GenerationParam param = GenerationParam.builder()
                    .model(chatModel)
                    .apiKey(dashscopeApiKey)
                    .messages(Collections.singletonList(
                            Message.builder()
                                    .role(Role.USER.getValue())
                                    .content(userContent)
                                    .build()))
                    .resultFormat(GenerationParam.ResultFormat.MESSAGE)
                    .build();

            Generation gen = new Generation();
            GenerationResult result = gen.call(param);
            GenerationOutput out = result != null ? result.getOutput() : null;
            if (out == null) {
                return "";
            }
            if (out.getChoices() != null && !out.getChoices().isEmpty()
                    && out.getChoices().get(0).getMessage() != null) {
                String content = out.getChoices().get(0).getMessage().getContent();
                return content != null ? content.trim() : "";
            }
            String text = out.getText();
            return text != null ? text.trim() : "";
        } catch (com.alibaba.dashscope.exception.ApiException | NoApiKeyException | InputRequiredException e) {
            throw new IllegalStateException("DashScope 大模型调用失败", e);
        }
    }

    private static String chunkBody(SimilarChunk c) {
        String t = c.getText();
        if (t != null && !t.trim().isEmpty()) {
            return t.trim();
        }
        Object o = c.getMetadata() != null ? c.getMetadata().get(VectorStoreService.META_ORIGINAL_TEXT) : null;
        if (o == null) {
            return "";
        }
        String s = String.valueOf(o);
        return s.trim();
    }
}
