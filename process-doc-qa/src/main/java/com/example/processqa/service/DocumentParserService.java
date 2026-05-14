package com.example.processqa.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Locale;

/**
 * 文档解析：从 PDF / DOCX / Excel / 纯文本 提取内容，按双换行分段，再按固定窗口分块（512 字符、128 重叠）。
 */
@Service
public class DocumentParserService {

    public static final int CHUNK_SIZE = 512;
    public static final int CHUNK_OVERLAP = 128;

    /**
     * 根据文件路径提取纯文本（支持 .pdf、.docx、.xlsx、.xls、.txt）。
     */
    public String extractPlainText(Path filePath) throws IOException {
        if (filePath == null || !Files.isRegularFile(filePath)) {
            throw new IllegalArgumentException("文件不存在或不是普通文件: " + filePath);
        }
        String name = filePath.getFileName().toString().toLowerCase(Locale.ROOT);
        if (name.endsWith(".pdf")) {
            return extractPdfText(filePath);
        }
        if (name.endsWith(".docx")) {
            return extractDocxText(filePath);
        }
        if (name.endsWith(".xlsx") || name.endsWith(".xls")) {
            return extractExcelText(filePath);
        }
        if (name.endsWith(".txt")) {
            return extractUtf8Text(filePath);
        }
        throw new IllegalArgumentException("暂不支持的格式: " + name);
    }

    /**
     * 提取文本后按规则分块。
     */
    public List<String> parseAndChunk(Path filePath) throws IOException {
        String text = extractPlainText(filePath);
        return chunkNormalizedText(text);
    }

    /**
     * 对已是纯文本的内容分块（便于单测不依赖具体文件格式）。
     */
    public List<String> chunkNormalizedText(String rawText) {
        if (rawText == null || rawText.isEmpty()) {
            return Collections.emptyList();
        }
        String normalized = rawText.replace("\r\n", "\n").replace('\r', '\n');
        String[] paragraphs = normalized.split("\n\n", -1);
        List<String> allChunks = new ArrayList<>();
        for (String para : paragraphs) {
            String trimmed = para.trim();
            if (trimmed.isEmpty()) {
                continue;
            }
            allChunks.addAll(chunkSegment(trimmed, CHUNK_SIZE, CHUNK_OVERLAP));
        }
        return allChunks;
    }

    private String extractPdfText(Path filePath) throws IOException {
        try (PDDocument document = PDDocument.load(filePath.toFile())) {
            PDFTextStripper stripper = new PDFTextStripper();
            return stripper.getText(document);
        }
    }

    private String extractDocxText(Path filePath) throws IOException {
        try (InputStream in = Files.newInputStream(filePath);
             XWPFDocument doc = new XWPFDocument(in)) {
            StringBuilder sb = new StringBuilder();
            for (XWPFParagraph p : doc.getParagraphs()) {
                String t = p.getText();
                if (t != null && !t.trim().isEmpty()) {
                    if (sb.length() > 0) {
                        sb.append("\n\n");
                    }
                    sb.append(t.trim());
                }
            }
            return sb.toString();
        }
    }

    private String extractExcelText(Path filePath) throws IOException {
        DataFormatter formatter = new DataFormatter();
        try (InputStream in = Files.newInputStream(filePath);
             Workbook wb = WorkbookFactory.create(in)) {
            StringBuilder sb = new StringBuilder();
            for (int si = 0; si < wb.getNumberOfSheets(); si++) {
                Sheet sheet = wb.getSheetAt(si);
                if (sheet == null) {
                    continue;
                }
                if (sb.length() > 0) {
                    sb.append("\n\n");
                }
                sb.append("[").append(sheet.getSheetName()).append("]\n");
                for (Row row : sheet) {
                    if (row == null) {
                        continue;
                    }
                    StringBuilder line = new StringBuilder();
                    short lastCell = row.getLastCellNum();
                    if (lastCell < 0) {
                        continue;
                    }
                    for (int ci = 0; ci < (int) lastCell; ci++) {
                        Cell cell = row.getCell(ci);
                        String v = cell == null ? "" : formatter.formatCellValue(cell);
                        if (ci > 0) {
                            line.append('\t');
                        }
                        if (v != null) {
                            line.append(v.trim());
                        }
                    }
                    String trimmed = line.toString().trim();
                    if (!trimmed.isEmpty()) {
                        sb.append(trimmed).append('\n');
                    }
                }
            }
            return sb.toString().trim();
        }
    }

    private String extractUtf8Text(Path filePath) throws IOException {
        byte[] bytes = Files.readAllBytes(filePath);
        return new String(bytes, StandardCharsets.UTF_8);
    }

    /**
     * 单段内滑动窗口：每块最长 {@code maxLen}，相邻块重叠 {@code overlap}（步长 maxLen - overlap）。
     */
    List<String> chunkSegment(String segment, int maxLen, int overlap) {
        if (segment == null || segment.isEmpty()) {
            return Collections.emptyList();
        }
        if (overlap < 0 || overlap >= maxLen) {
            throw new IllegalArgumentException("overlap 必须满足 0 <= overlap < maxLen");
        }
        int step = maxLen - overlap;
        List<String> chunks = new ArrayList<>();
        int start = 0;
        int len = segment.length();
        while (start < len) {
            int end = Math.min(start + maxLen, len);
            chunks.add(segment.substring(start, end));
            if (end >= len) {
                break;
            }
            start += step;
        }
        return chunks;
    }
}
