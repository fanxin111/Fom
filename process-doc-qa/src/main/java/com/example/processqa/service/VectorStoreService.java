package com.example.processqa.service;

import com.example.processqa.chroma.ChromaHttpV2Client;
import com.example.processqa.embedding.DashScopeEmbeddingFunction;
import com.example.processqa.model.SimilarChunk;
import com.fasterxml.jackson.databind.JsonNode;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * Chroma 向量库（HTTP v2）：创建 collection、写入分块（DashScope 向量 + 原文 metadata）、相似检索。
 */
@Service
public class VectorStoreService {

    public static final String DEFAULT_COLLECTION = "casting_docs";
    public static final String META_ORIGINAL_TEXT = "original_text";

    private final ChromaHttpV2Client chromaHttpV2Client;
    private final DashScopeEmbeddingFunction dashScopeEmbedding;
    private final String collectionName;

    private volatile String cachedCollectionId;

    public VectorStoreService(
            ChromaHttpV2Client chromaHttpV2Client,
            DashScopeEmbeddingFunction dashScopeEmbeddingFunction,
            @Value("${vector.store.collection-name:casting_docs}") String collectionName) {
        this.chromaHttpV2Client = chromaHttpV2Client;
        this.dashScopeEmbedding = dashScopeEmbeddingFunction;
        this.collectionName = collectionName;
    }

    /**
     * 创建或获取 collection（幂等）。
     */
    public void ensureCollection() {
        getOrCreateCollectionId();
    }

    private String getOrCreateCollectionId() {
        if (cachedCollectionId != null) {
            return cachedCollectionId;
        }
        synchronized (this) {
            if (cachedCollectionId != null) {
                return cachedCollectionId;
            }
            Map<String, Object> metadata = new LinkedHashMap<String, Object>();
            metadata.put("description", "casting process documents");
            cachedCollectionId = chromaHttpV2Client.getOrCreateCollectionId(collectionName, metadata);
            return cachedCollectionId;
        }
    }

    /**
     * 删除集合并清空缓存后重新创建（供集成测试使用）。
     */
    public void resetCollectionForIntegrationTest() {
        synchronized (this) {
            chromaHttpV2Client.deleteCollectionIfExists(collectionName);
            cachedCollectionId = null;
        }
        getOrCreateCollectionId();
    }

    /**
     * 对每个分块：DashScope 向量化后写入 Chroma；documents 存正文，metadata 同步存原文等字段。
     */
    public void addTextChunks(List<String> chunks) {
        if (chunks == null || chunks.isEmpty()) {
            return;
        }
        String collectionId = getOrCreateCollectionId();
        List<float[]> embeddings = dashScopeEmbedding.embedTexts(chunks);

        List<Map<String, String>> metadatas = new ArrayList<Map<String, String>>();
        List<String> ids = new ArrayList<String>();
        for (int i = 0; i < chunks.size(); i++) {
            String text = chunks.get(i);
            Map<String, String> meta = new LinkedHashMap<String, String>();
            meta.put(META_ORIGINAL_TEXT, text);
            meta.put("chunk_index", String.valueOf(i));
            metadatas.add(meta);
            ids.add("chunk-" + i + "-" + UUID.randomUUID().toString());
        }

        chromaHttpV2Client.addRecords(collectionId, embeddings, chunks, metadatas, ids);
    }

    public List<SimilarChunk> query(String question, int topK) {
        return querySimilar(question, topK);
    }

    public List<SimilarChunk> querySimilar(String queryText, int topK) {
        if (queryText == null || queryText.trim().isEmpty()) {
            return Collections.emptyList();
        }
        String collectionId = getOrCreateCollectionId();
        float[] qv = dashScopeEmbedding.embedOne(queryText.trim());
        JsonNode root = chromaHttpV2Client.query(
                collectionId,
                qv,
                topK,
                new ArrayList<String>() {
                    {
                        add("documents");
                        add("metadatas");
                        add("distances");
                    }
                });
        return unpackQueryJson(root);
    }

    public List<SimilarChunk> queryTop3(String queryText) {
        return querySimilar(queryText, 3);
    }

    private static List<SimilarChunk> unpackQueryJson(JsonNode root) {
        if (root == null || root.isNull()) {
            return Collections.emptyList();
        }
        JsonNode docsOuter = root.path("documents");
        if (!docsOuter.isArray() || docsOuter.size() == 0) {
            return Collections.emptyList();
        }
        JsonNode docRow = docsOuter.get(0);
        if (docRow == null || !docRow.isArray()) {
            return Collections.emptyList();
        }

        JsonNode distOuter = root.path("distances");
        JsonNode distRow = (distOuter.isArray() && distOuter.size() > 0) ? distOuter.get(0) : null;

        JsonNode metaOuter = root.path("metadatas");
        JsonNode metaRow = (metaOuter.isArray() && metaOuter.size() > 0) ? metaOuter.get(0) : null;

        List<SimilarChunk> out = new ArrayList<SimilarChunk>();
        for (int i = 0; i < docRow.size(); i++) {
            JsonNode d = docRow.get(i);
            String text = d.isNull() ? "" : d.asText();
            float dist = 0f;
            if (distRow != null && distRow.isArray() && i < distRow.size() && !distRow.get(i).isNull()) {
                dist = (float) distRow.get(i).asDouble();
            }
            Map<String, Object> meta = new LinkedHashMap<String, Object>();
            if (metaRow != null && metaRow.isArray() && i < metaRow.size()) {
                JsonNode m = metaRow.get(i);
                if (m != null && m.isObject()) {
                    java.util.Iterator<String> fn = m.fieldNames();
                    while (fn.hasNext()) {
                        String k = fn.next();
                        JsonNode v = m.get(k);
                        if (v == null || v.isNull()) {
                            meta.put(k, null);
                        } else if (v.isTextual()) {
                            meta.put(k, v.asText());
                        } else if (v.isNumber()) {
                            meta.put(k, v.numberValue());
                        } else if (v.isBoolean()) {
                            meta.put(k, v.asBoolean());
                        } else {
                            meta.put(k, v.toString());
                        }
                    }
                }
            }
            out.add(new SimilarChunk(text, meta, dist));
        }
        return out;
    }
}
