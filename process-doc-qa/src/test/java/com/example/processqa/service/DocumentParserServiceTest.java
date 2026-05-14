package com.example.processqa.service;

import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.pdmodel.PDPage;
import org.apache.pdfbox.pdmodel.PDPageContentStream;
import org.apache.pdfbox.pdmodel.font.PDType1Font;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * 铸造工艺 PDF：测试中动态生成（Helvetica 可编码的 ASCII 工艺描述），验证解析与分块。
 */
public class DocumentParserServiceTest {

    private final DocumentParserService documentParserService = new DocumentParserService();

    @Test
    void castingProcessPdf_parseAndChunk_printsChunkCount(@TempDir Path tempDir) throws IOException {
        Path pdf = tempDir.resolve("casting-process.pdf");
        writeCastingProcessPdf(pdf);

        List<String> chunks = documentParserService.parseAndChunk(pdf);
        int chunkCount = chunks.size();

        System.out.println("铸造工艺 PDF 分块数: " + chunkCount);

        Assertions.assertTrue(chunkCount > 0, "分块数应大于 0");
        for (String c : chunks) {
            Assertions.assertTrue(c.length() <= DocumentParserService.CHUNK_SIZE,
                    "单块长度不应超过 " + DocumentParserService.CHUNK_SIZE);
        }
    }

    @Test
    void excelXlsx_extractAndChunk_containsCellText(@TempDir Path tempDir) throws IOException {
        Path xlsx = tempDir.resolve("casting-sheet.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook()) {
            Sheet sh = wb.createSheet("工艺参数");
            Row r0 = sh.createRow(0);
            r0.createCell(0).setCellValue("浇注温度");
            r0.createCell(1).setCellValue("1480-1520℃");
            Row r1 = sh.createRow(1);
            r1.createCell(0).setCellValue("造型材料");
            r1.createCell(1).setCellValue("石英砂");
            try (OutputStream out = Files.newOutputStream(xlsx)) {
                wb.write(out);
            }
        }

        String plain = documentParserService.extractPlainText(xlsx);
        Assertions.assertTrue(plain.contains("浇注温度"), "应包含表头文本");
        Assertions.assertTrue(plain.contains("1480"), "应包含数值单元格");

        List<String> chunks = documentParserService.parseAndChunk(xlsx);
        Assertions.assertFalse(chunks.isEmpty(), "Excel 应能分块");
    }

    @Test
    void plainUtf8Txt_parseAndChunk(@TempDir Path tempDir) throws IOException {
        Path txt = tempDir.resolve("note.txt");
        String content = "砂型铸造概述\n\n浇注温度 1480 至 1520 摄氏度。";
        Files.write(txt, content.getBytes(StandardCharsets.UTF_8));

        String plain = documentParserService.extractPlainText(txt);
        Assertions.assertTrue(plain.contains("1480"));

        List<String> chunks = documentParserService.parseAndChunk(txt);
        Assertions.assertFalse(chunks.isEmpty(), "TXT 应能分块");
    }

    private static String buildLongParagraph(String prefix, int minLength) {
        String unit = "Pouring 1500C; mold vent; gating 1:2; riser calc; shakeout 2h. ";
        StringBuilder sb = new StringBuilder(prefix);
        while (sb.length() < minLength) {
            sb.append(unit);
        }
        return sb.toString();
    }

    private static List<String> splitLines(String text, int maxChars) {
        List<String> lines = new ArrayList<>();
        for (int i = 0; i < text.length(); i += maxChars) {
            lines.add(text.substring(i, Math.min(i + maxChars, text.length())));
        }
        return lines;
    }

    private static void writeCastingProcessPdf(Path target) throws IOException {
        String p1 = buildLongParagraph("CASTING PARA1: ", 900);
        String p2 = buildLongParagraph("CASTING PARA2: ", 900);
        List<String> lines1 = splitLines(p1, 90);
        List<String> lines2 = splitLines(p2, 90);

        try (PDDocument doc = new PDDocument()) {
            float margin = 40;
            float lineHeight = 11;
            float x = margin;

            PDPage page = new PDPage();
            doc.addPage(page);
            float y = page.getMediaBox().getHeight() - margin;
            PDPageContentStream cs = new PDPageContentStream(doc, page);
            cs.beginText();
            cs.setFont(PDType1Font.HELVETICA, 10);
            cs.newLineAtOffset(x, y);

            for (String line : lines1) {
                if (y < margin + lineHeight) {
                    cs.endText();
                    cs.close();
                    page = new PDPage();
                    doc.addPage(page);
                    cs = new PDPageContentStream(doc, page);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 10);
                    y = page.getMediaBox().getHeight() - margin;
                    cs.newLineAtOffset(x, y);
                }
                cs.showText(line);
                cs.newLineAtOffset(0, -lineHeight);
                y -= lineHeight;
            }

            cs.newLineAtOffset(0, -lineHeight);
            cs.newLineAtOffset(0, -lineHeight);
            y -= 2 * lineHeight;

            for (String line : lines2) {
                if (y < margin + lineHeight) {
                    cs.endText();
                    cs.close();
                    page = new PDPage();
                    doc.addPage(page);
                    cs = new PDPageContentStream(doc, page);
                    cs.beginText();
                    cs.setFont(PDType1Font.HELVETICA, 10);
                    y = page.getMediaBox().getHeight() - margin;
                    cs.newLineAtOffset(x, y);
                }
                cs.showText(line);
                cs.newLineAtOffset(0, -lineHeight);
                y -= lineHeight;
            }

            cs.endText();
            cs.close();
            doc.save(target.toFile());
        }
    }
}
