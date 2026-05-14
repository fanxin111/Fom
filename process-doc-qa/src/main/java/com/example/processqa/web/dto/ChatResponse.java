package com.example.processqa.web.dto;

import java.util.List;

/**
 * POST /api/chat 响应体。
 */
public class ChatResponse {

    private String answer;
    private List<String> sources;

    public String getAnswer() {
        return answer;
    }

    public void setAnswer(String answer) {
        this.answer = answer;
    }

    public List<String> getSources() {
        return sources;
    }

    public void setSources(List<String> sources) {
        this.sources = sources;
    }
}
