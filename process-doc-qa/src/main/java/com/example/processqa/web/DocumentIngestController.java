package com.example.processqa.web;

import com.example.processqa.chroma.ChromaAccessException;
import com.example.processqa.service.DocumentIngestService;
import com.example.processqa.web.dto.IngestResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;

@RestController
@RequestMapping("/api")
public class DocumentIngestController {

    private final DocumentIngestService documentIngestService;

    public DocumentIngestController(DocumentIngestService documentIngestService) {
        this.documentIngestService = documentIngestService;
    }

    @PostMapping(value = "/documents", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    public ResponseEntity<IngestResponse> upload(@RequestParam("file") MultipartFile file)
            throws IOException {
        String name = file != null ? file.getOriginalFilename() : null;
        int n = documentIngestService.ingestMultipartFile(file);
        IngestResponse body = new IngestResponse();
        body.setFilename(name != null ? name : "");
        body.setChunkCount(n);
        body.setMessage("已解析并写入向量库，共 " + n + " 个分块，可在下方提问。");
        return ResponseEntity.ok(body);
    }

    @ExceptionHandler(IllegalStateException.class)
    public ResponseEntity<IngestResponse> illegalState(IllegalStateException e) {
        IngestResponse err = new IngestResponse();
        err.setFilename("");
        err.setChunkCount(0);
        err.setMessage(e.getMessage());
        return ResponseEntity.badRequest().body(err);
    }

    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<IngestResponse> badRequest(IllegalArgumentException e) {
        IngestResponse err = new IngestResponse();
        err.setFilename("");
        err.setChunkCount(0);
        err.setMessage(e.getMessage());
        return ResponseEntity.badRequest().body(err);
    }

    @ExceptionHandler(IOException.class)
    public ResponseEntity<IngestResponse> ioError(IOException e) {
        IngestResponse err = new IngestResponse();
        err.setFilename("");
        err.setChunkCount(0);
        err.setMessage("文件处理失败：" + e.getMessage());
        return ResponseEntity.status(500).body(err);
    }

    @ExceptionHandler(ChromaAccessException.class)
    public ResponseEntity<IngestResponse> chromaAccess(ChromaAccessException e) {
        IngestResponse err = new IngestResponse();
        err.setFilename("");
        err.setChunkCount(0);
        err.setMessage("向量库错误：" + e.getMessage());
        HttpStatus st = e.getStatusCode() >= 500 || e.getStatusCode() == 0
                ? HttpStatus.SERVICE_UNAVAILABLE
                : HttpStatus.BAD_GATEWAY;
        return ResponseEntity.status(st).body(err);
    }
}
