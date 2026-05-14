package com.example.processqa.service;

import org.springframework.stereotype.Service;
import org.springframework.web.multipart.MultipartFile;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/**
 * 上传文档 → 解析分块 → 写入向量库。
 */
@Service
public class DocumentIngestService {

    private final DocumentParserService documentParserService;
    private final VectorStoreService vectorStoreService;

    public DocumentIngestService(
            DocumentParserService documentParserService,
            VectorStoreService vectorStoreService) {
        this.documentParserService = documentParserService;
        this.vectorStoreService = vectorStoreService;
    }

    /**
     * 将上传的 PDF / DOCX / Excel / 纯文本 解析后追加写入当前 Chroma collection。
     *
     * @return 写入的分块数量
     */
    public int ingestMultipartFile(MultipartFile file) throws IOException {
        if (file == null || file.isEmpty()) {
            throw new IllegalArgumentException("请选择非空文件");
        }
        String original = file.getOriginalFilename();
        if (original == null || original.trim().isEmpty()) {
            original = "upload.bin";
        }
        String lower = original.toLowerCase(Locale.ROOT);
        if (!lower.endsWith(".pdf")
                && !lower.endsWith(".docx")
                && !lower.endsWith(".xlsx")
                && !lower.endsWith(".xls")
                && !lower.endsWith(".txt")) {
            throw new IllegalArgumentException("仅支持 .pdf、.docx、.xlsx、.xls、.txt 文件");
        }

        String suffix;
        if (lower.endsWith(".pdf")) {
            suffix = ".pdf";
        } else if (lower.endsWith(".docx")) {
            suffix = ".docx";
        } else if (lower.endsWith(".xlsx")) {
            suffix = ".xlsx";
        } else if (lower.endsWith(".xls")) {
            suffix = ".xls";
        } else {
            suffix = ".txt";
        }
        Path temp = Files.createTempFile("ingest-" + UUID.randomUUID().toString().substring(0, 8) + "-", suffix);
        try {
            file.transferTo(temp.toFile());
            List<String> chunks = documentParserService.parseAndChunk(temp);
            if (chunks.isEmpty()) {
                throw new IllegalArgumentException("文档未解析出有效文本，请检查文件内容或格式");
            }
            vectorStoreService.addTextChunks(chunks);
            return chunks.size();
        } finally {
            Files.deleteIfExists(temp);
        }
    }
}
