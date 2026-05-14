package com.example.processqa.web.dto;

/**
 * POST /api/chat 请求体。
 */
public class ChatRequest {

    private String question;

    public String getQuestion() {
        return question;
    }

    public void setQuestion(String question) {
        this.question = question;
    }
}
