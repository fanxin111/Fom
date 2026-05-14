package com.example.processqa.embedding;

import com.example.processqa.dashscope.DashScopeApiKeys;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * 阿里云百炼 / DashScope OpenAI 兼容 Embeddings 接口。
 */
@Component
public class DashScopeEmbeddingFunction {

    private final RestTemplate restTemplate;
    private final ObjectMapper objectMapper;
    private final String apiKey;
    private final String embeddingUrl;
    private final String model;
    private final int dimensions;
    /** 百炼 Embeddings 单次 input 条数上限（报错 batch size larger than 10 时勿调大） */
    private final int maxBatchSize;

    public DashScopeEmbeddingFunction(
            RestTemplate restTemplate,
            ObjectMapper objectMapper,
            @Value("${alibaba.dashscope.api-key:}") String apiKey,
            @Value("${alibaba.dashscope.embedding.url:https://dashscope.aliyuncs.com/compatible-mode/v1/embeddings}") String embeddingUrl,
            @Value("${alibaba.dashscope.embedding.model:text-embedding-v4}") String model,
            @Value("${alibaba.dashscope.embedding.dimensions:1024}") int dimensions,
            @Value("${alibaba.dashscope.embedding.max-batch-size:10}") int maxBatchSize) {
        this.restTemplate = restTemplate;
        this.objectMapper = objectMapper;
        this.apiKey = DashScopeApiKeys.resolveConfiguredOrEnv(apiKey);
        this.embeddingUrl = embeddingUrl;
        this.model = model;
        this.dimensions = dimensions;
        int cap = maxBatchSize > 1 ? maxBatchSize : 10;
        if (cap > 10) {
            cap = 10;
        }
        this.maxBatchSize = cap;
    }

    public float[] embedOne(String text) {
        List<float[]> list = embedTexts(Collections.singletonList(text));
        return list.get(0);
    }

    public List<float[]> embedTexts(List<String> texts) {
        if (texts == null || texts.isEmpty()) {
            return Collections.emptyList();
        }
        if (apiKey.isEmpty()) {
            throw new IllegalStateException(
                    "未配置 DashScope API Key：请设置环境变量 DASHSCOPE_API_KEY，"
                            + "或在 application.properties 中配置 alibaba.dashscope.api-key；"
                            + "使用 IntelliJ 时请在 Run Configuration → Environment variables 中添加 DASHSCOPE_API_KEY。");
        }
        try {
            List<float[]> merged = new ArrayList<float[]>();
            for (int from = 0; from < texts.size(); from += maxBatchSize) {
                int to = Math.min(from + maxBatchSize, texts.size());
                List<String> batch = texts.subList(from, to);
                merged.addAll(callDashScope(batch));
            }
            return merged;
        } catch (RuntimeException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalStateException("DashScope 向量化失败", e);
        }
    }

    /** 单次请求；列表长度不得超过每批上限（百炼当前限制为 10）。 */
    private List<float[]> callDashScope(List<String> texts) throws Exception {
        Map<String, Object> body = new HashMap<String, Object>();
        body.put("model", model);
        body.put("input", texts);
        body.put("dimensions", dimensions);
        body.put("encoding_format", "float");

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        headers.setBearerAuth(apiKey);

        HttpEntity<Map<String, Object>> entity = new HttpEntity<Map<String, Object>>(body, headers);
        ResponseEntity<String> response = restTemplate.postForEntity(embeddingUrl, entity, String.class);

        if (!response.getStatusCode().is2xxSuccessful() || response.getBody() == null) {
            throw new IllegalStateException("DashScope 请求失败: HTTP " + response.getStatusCodeValue());
        }

        JsonNode root = objectMapper.readTree(response.getBody());
        if (root.has("error")) {
            throw new IllegalStateException("DashScope 错误: " + root.get("error").toString());
        }
        JsonNode data = root.get("data");
        if (data == null || !data.isArray()) {
            throw new IllegalStateException("DashScope 响应缺少 data 数组");
        }

        List<JsonNode> items = new ArrayList<JsonNode>();
        for (JsonNode n : data) {
            items.add(n);
        }
        items.sort(Comparator.comparingInt(n -> n.path("index").asInt(0)));

        List<float[]> embeddings = new ArrayList<float[]>();
        for (JsonNode item : items) {
            JsonNode emb = item.get("embedding");
            if (emb == null || !emb.isArray()) {
                throw new IllegalStateException("DashScope 响应缺少 embedding 向量");
            }
            float[] arr = new float[emb.size()];
            for (int i = 0; i < emb.size(); i++) {
                arr[i] = (float) emb.get(i).asDouble();
            }
            embeddings.add(arr);
        }
        if (embeddings.size() != texts.size()) {
            throw new IllegalStateException("向量条数与输入文本条数不一致: " + embeddings.size() + " != " + texts.size());
        }
        return embeddings;
    }
}
