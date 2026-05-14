package com.example.processqa.web;

import com.example.processqa.chroma.ChromaAccessException;
import com.example.processqa.model.ChatResult;
import com.example.processqa.service.ChatService;
import com.example.processqa.web.dto.ChatRequest;
import com.example.processqa.web.dto.ChatResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Collections;

@RestController
@RequestMapping("/api")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping("/chat")
    public ResponseEntity<ChatResponse> chat(@RequestBody ChatRequest request) {
        String q = request != null && request.getQuestion() != null ? request.getQuestion() : "";
        ChatResult result = chatService.chat(q);
        ChatResponse body = new ChatResponse();
        body.setAnswer(result.getAnswer());
        body.setSources(result.getSources());
        return ResponseEntity.ok(body);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<ChatResponse> handleIllegalState(IllegalStateException e) {
        ChatResponse err = new ChatResponse();
        err.setAnswer("错误：" + e.getMessage());
        err.setSources(Collections.<String>emptyList());
        return ResponseEntity.badRequest().body(err);
    }

    @ExceptionHandler(ChromaAccessException.class)
    public ResponseEntity<ChatResponse> handleChromaAccess(ChromaAccessException e) {
        ChatResponse err = new ChatResponse();
        err.setAnswer("向量库错误：" + e.getMessage());
        err.setSources(Collections.<String>emptyList());
        HttpStatus st = e.getStatusCode() >= 500 || e.getStatusCode() == 0
                ? HttpStatus.SERVICE_UNAVAILABLE
                : HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(st).body(err);
    }
}
