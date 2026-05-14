package com.example.processqa.model;

import java.util.Collections;
import java.util.List;

/**
 * 问答返回：模型答案 + 参与拼装的参考资料块原文列表。
 */
public class ChatResult {

    private final String answer;
    private final List<String> sources;

    public ChatResult(String answer, List<String> sources) {
        this.answer = answer != null ? answer : "";
        this.sources = sources != null ? sources : Collections.<String>emptyList();
    }

    public String getAnswer() {
        return answer;
    }

    public List<String> getSources() {
        return sources;
    }
}
