package com.pms.common;

import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.OutputStream;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.streaming.SXSSFWorkbook;

/**
 * Excel 导出工具：基于 POI 的 SXSSF 流式写出，按批拉取数据，避免一次性把大表读进内存。
 *
 * <ul>
 *   <li>分批：{@link BatchSupplier#fetch(int, int)} 每次取 {@link #DEFAULT_BATCH_SIZE} 行，循环写入；</li>
 *   <li>流式：SXSSFWorkbook 仅保留窗口内行，超出部分刷到临时文件；</li>
 *   <li>文件名：{@code <prefix>_yyyyMMdd_HHmmss.xlsx}（含时间戳，避免覆盖/便于追溯）。</li>
 * </ul>
 */
public final class ExcelExportUtil {

    public static final int DEFAULT_BATCH_SIZE = 1000;
    public static final String CONTENT_TYPE =
            "application/vnd.openxmlformats-officedocument.spreadsheetml.sheet";
    private static final DateTimeFormatter TS = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss");

    private ExcelExportUtil() {
    }

    /** 分页数据源：按 offset/limit 返回一批行的字符串单元格。 */
    @FunctionalInterface
    public interface BatchSupplier {
        List<String[]> fetch(int offset, int limit);
    }

    /** 使用默认批次大小导出。 */
    public static int export(HttpServletResponse response, String filePrefix, String sheetName,
                             String[] headers, BatchSupplier supplier) throws IOException {
        return export(response, filePrefix, sheetName, headers, supplier, DEFAULT_BATCH_SIZE);
    }

    /**
     * 导出并写入响应。
     *
     * @return 写入的数据行数（不含表头），供调用方记录审计
     */
    public static int export(HttpServletResponse response, String filePrefix, String sheetName,
                             String[] headers, BatchSupplier supplier, int batchSize) throws IOException {
        int size = batchSize <= 0 ? DEFAULT_BATCH_SIZE : batchSize;
        String fileName = filePrefix + "_" + LocalDateTime.now().format(TS) + ".xlsx";
        SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        try {
            workbook.setCompressTempFiles(true);
            Sheet sheet = workbook.createSheet(sheetName);
            Row head = sheet.createRow(0);
            for (int i = 0; i < headers.length; i++) {
                head.createCell(i).setCellValue(headers[i]);
            }
            int rowNum = 1;
            int offset = 0;
            int total = 0;
            while (true) {
                List<String[]> batch = supplier.fetch(offset, size);
                if (batch == null || batch.isEmpty()) {
                    break;
                }
                for (String[] cells : batch) {
                    Row row = sheet.createRow(rowNum++);
                    for (int c = 0; c < cells.length; c++) {
                        row.createCell(c).setCellValue(cells[c] == null ? "" : cells[c]);
                    }
                }
                total += batch.size();
                if (batch.size() < size) {
                    break;
                }
                offset += size;
            }
            response.setContentType(CONTENT_TYPE);
            response.setHeader("Content-Disposition", "attachment; filename=\"" + fileName + "\"");
            response.setHeader("X-Export-Filename",
                    URLEncoder.encode(fileName, StandardCharsets.UTF_8));
            response.setHeader("X-Export-Rows", String.valueOf(total));
            try (OutputStream out = response.getOutputStream()) {
                workbook.write(out);
                out.flush();
            }
            return total;
        } finally {
            workbook.dispose();
            workbook.close();
        }
    }

    /** 多工作表导出数据（聚合报表数据量小，rows 已在内存中）。 */
    public record SheetData(String name, String[] headers, List<String[]> rows) {
    }

    /**
     * 多工作表导出（财务报表等固定结构报表）。文件名同样带时间戳。
     *
     * @return 各工作表数据行总和（不含表头）
     */
    public static int exportSheets(HttpServletResponse response, String filePrefix, List<SheetData> sheets)
            throws IOException {
        String fileName = filePrefix + "_" + LocalDateTime.now().format(TS) + ".xlsx";
        SXSSFWorkbook workbook = new SXSSFWorkbook(200);
        try {
            workbook.setCompressTempFiles(true);
            int total = 0;
            int sheetIndex = 0;
            for (SheetData data : sheets) {
                Sheet sheet = workbook.createSheet(safeSheetName(data.name(), sheetIndex++, workbook));
                Row head = sheet.createRow(0);
                for (int i = 0; i < data.headers().length; i++) {
                    head.createCell(i).setCellValue(data.headers()[i]);
                }
                int rowNum = 1;
                for (String[] cells : data.rows()) {
                    Row row = sheet.createRow(rowNum++);
                    for (int c = 0; c < cells.length; c++) {
                        row.createCell(c).setCellValue(cells[c] == null ? "" : cells[c]);
                    }
                    total++;
                }
            }
            response.setContentType(CONTENT_TYPE);
            response.setHeader("Content-Disposition", "attachment; filename=\"" + fileName + "\"");
            response.setHeader("X-Export-Filename", URLEncoder.encode(fileName, StandardCharsets.UTF_8));
            response.setHeader("X-Export-Rows", String.valueOf(total));
            try (OutputStream out = response.getOutputStream()) {
                workbook.write(out);
                out.flush();
            }
            return total;
        } finally {
            workbook.dispose();
            workbook.close();
        }
    }

    private static String safeSheetName(String name, int index, SXSSFWorkbook workbook) {
        String n = (name == null || name.isBlank()) ? "Sheet" + (index + 1)
                : name.replaceAll("[\\\\/?*\\[\\]:]", "_");
        if (n.length() > 31) {
            n = n.substring(0, 31);
        }
        String base = n;
        int k = 1;
        while (workbook.getSheet(n) != null) {
            n = (base.length() > 28 ? base.substring(0, 28) : base) + "_" + (++k);
        }
        return n;
    }
}
