package com.pms.common;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletResponse;

/** Excel 导出工具：分批拉取、流式写出、文件名时间戳。 */
class ExcelExportUtilTest {

    @Test
    @DisplayName("2500 行按 1000 一批分 3 次拉取，工作簿行数正确，文件名带时间戳")
    void exportInBatches() throws Exception {
        int total = 2500;
        List<Integer> offsets = new ArrayList<>();
        ExcelExportUtil.BatchSupplier supplier = (offset, limit) -> {
            offsets.add(offset);
            List<String[]> rows = new ArrayList<>();
            for (int i = offset; i < Math.min(offset + limit, total); i++) {
                rows.add(new String[]{String.valueOf(i + 1), "第 " + (i + 1) + " 行"});
            }
            return rows;
        };
        MockHttpServletResponse response = new MockHttpServletResponse();

        int rows = ExcelExportUtil.export(response, "test", "测试", new String[]{"序号", "内容"}, supplier);

        assertThat(rows).isEqualTo(total);
        assertThat(offsets).containsExactly(0, 1000, 2000);
        assertThat(response.getContentType()).contains("spreadsheetml.sheet");
        assertThat(response.getHeader("Content-Disposition"))
                .matches("attachment; filename=\"test_\\d{8}_\\d{6}\\.xlsx\"");
        assertThat(response.getHeader("X-Export-Rows")).isEqualTo("2500");

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("序号");
            assertThat(sheet.getRow(0).getCell(1).getStringCellValue()).isEqualTo("内容");
            assertThat(sheet.getLastRowNum()).isEqualTo(total);
            Row first = sheet.getRow(1);
            assertThat(first.getCell(0).getStringCellValue()).isEqualTo("1");
            assertThat(first.getCell(1).getStringCellValue()).isEqualTo("第 1 行");
            Row last = sheet.getRow(total);
            assertThat(last.getCell(0).getStringCellValue()).isEqualTo("2500");
        }
    }

    @Test
    @DisplayName("空数据：只写表头，返回 0 行")
    void exportEmpty() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();
        int rows = ExcelExportUtil.export(response, "empty", "空表", new String[]{"A"}, (offset, limit) -> List.of());
        assertThat(rows).isZero();
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(response.getContentAsByteArray()))) {
            Sheet sheet = wb.getSheetAt(0);
            assertThat(sheet.getLastRowNum()).isZero();
            assertThat(sheet.getRow(0).getCell(0).getStringCellValue()).isEqualTo("A");
        }
    }
}
