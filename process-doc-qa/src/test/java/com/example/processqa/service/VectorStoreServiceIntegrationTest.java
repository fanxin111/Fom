package com.example.processqa.service;

import com.example.processqa.chroma.ChromaHttpV2Client;
import com.example.processqa.model.SimilarChunk;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.core.env.Environment;
import org.springframework.test.context.TestPropertySource;

import java.util.Arrays;
import java.util.List;
import java.util.stream.Collectors;

/**
 * 需本机 Chroma（如 localhost:9090）与有效 {@code DASHSCOPE_API_KEY}；不满足则跳过。
 */
@SpringBootTest
@TestPropertySource(properties = "vector.store.collection-name=casting_docs_it")
class VectorStoreServiceIntegrationTest {

    @Autowired
    private ChromaHttpV2Client chromaHttpV2Client;

    @Autowired
    private VectorStoreService vectorStoreService;

    @Autowired
    private Environment environment;

    @BeforeEach
    void assumeChromaAndApiKey() {
        try {
            chromaHttpV2Client.heartbeat();
        } catch (Throwable t) {
            Assumptions.assumeTrue(false, "Chroma 不可用（请先启动 chroma run 等）: " + t.getMessage());
        }
        String key = environment.getProperty("alibaba.dashscope.api-key", "");
        Assumptions.assumeTrue(key != null && !key.trim().isEmpty(),
                "未配置 DashScope API Key：请设置环境变量 DASHSCOPE_API_KEY 或 alibaba.dashscope.api-key");
    }

    @Test
    void addThreeChunks_queryTop3_returnsSimilarBlocks() throws Exception {
        vectorStoreService.resetCollectionForIntegrationTest();

        List<String> chunks = Arrays.asList(
                "砂型铸造工艺：使用石英砂造型，捣实压力约0.4MPa，注意排气。",
                "浇注温度控制在1480至1520摄氏度之间，避免过热氧化。",
                "冒口设计用于补缩，高度按模数法计算，兼顾清理成本。"
        );
        vectorStoreService.addTextChunks(chunks);

        String query = "熔炼与浇注温度应控制在什么范围";
        List<SimilarChunk> top = vectorStoreService.queryTop3(query);

        System.out.println("查询: " + query);
        System.out.println("Top3 命中数: " + top.size());
        for (int i = 0; i < top.size(); i++) {
            SimilarChunk c = top.get(i);
            System.out.println("--- rank " + (i + 1) + " distance=" + c.getDistance());
            System.out.println(c.getText());
            System.out.println("metadata: " + c.getMetadata());
        }

        Assertions.assertEquals(3, top.size(), "Top3 应返回 3 条");
        for (SimilarChunk c : top) {
            Assertions.assertFalse(c.getText() == null || c.getText().trim().isEmpty());
            Assertions.assertTrue(c.getMetadata().containsKey(VectorStoreService.META_ORIGINAL_TEXT));
        }

        String joined = top.stream().map(SimilarChunk::getText).collect(Collectors.joining("\n"));
        Assertions.assertTrue(joined.contains("1480") || joined.contains("1520"),
                "与温度相关的分块应出现在 Top3 中");
    }
}
