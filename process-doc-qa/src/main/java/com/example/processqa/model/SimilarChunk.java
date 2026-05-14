package com.example.processqa.model;

import java.util.Collections;
import java.util.Map;

/**
 * 向量检索返回的相似文本块。
 */
public class SimilarChunk {

    private final String text;
    private final Map<String, Object> metadata;
    private final float distance;

    public SimilarChunk(String text, Map<String, Object> metadata, float distance) {
        this.text = text != null ? text : "";
        this.metadata = metadata != null ? metadata : Collections.<String, Object>emptyMap();
        this.distance = distance;
    }

    public String getText() {
        return text;
    }

    public Map<String, Object> getMetadata() {
        return metadata;
    }

    public float getDistance() {
        return distance;
    }
}
