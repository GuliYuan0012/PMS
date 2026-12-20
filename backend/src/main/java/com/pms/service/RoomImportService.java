package com.pms.service;

import com.pms.common.BizException;
import com.pms.common.ErrorCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.usermodel.WorkbookFactory;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.multipart.MultipartFile;

/** 房间 Excel 导入：模板下载 + 解析入库（逐行校验，返回成功/失败明细）。 */
@Service
public class RoomImportService {

    /** 模板表头（顺序固定） */
    public static final String[] HEADERS = {"房间号", "建筑面积", "户型", "房屋类型", "状态"};

    private final JdbcTemplate jdbc;
    private final PropertyStructureService structureService;

    public RoomImportService(JdbcTemplate jdbc, PropertyStructureService structureService) {
        this.jdbc = jdbc;
        this.structureService = structureService;
    }

    /** 生成导入模板（含表头与一行示例）。 */
    public byte[] buildTemplate() {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet("房间导入模板");
            CellStyle headStyle = wb.createCellStyle();
            Font font = wb.createFont();
            font.setBold(true);
            headStyle.setFont(font);

            Row head = sheet.createRow(0);
            for (int i = 0; i < HEADERS.length; i++) {
                Cell cell = head.createCell(i);
                cell.setCellValue(HEADERS[i]);
                cell.setCellStyle(headStyle);
                sheet.setColumnWidth(i, 16 * 256);
            }
            Row example = sheet.createRow(1);
            example.createCell(0).setCellValue("101");
            example.createCell(1).setCellValue(89.5);
            example.createCell(2).setCellValue("两室一厅");
            example.createCell(3).setCellValue("住宅");
            example.createCell(4).setCellValue("空置");
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw new BizException(ErrorCode.INTERNAL_ERROR, "生成模板失败");
        }
    }

    /**
     * 解析 Excel 并导入到指定单元。
     * 返回：{total, success, failed:[{row, reason}]}
     */
    // 逐行独立事务：单行校验失败只回滚该行，不影响已成功的行
    public Map<String, Object> importRooms(Long unitId, MultipartFile file) {
        if (unitId == null) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请先选择要导入的单元");
        }
        if (file == null || file.isEmpty()) {
            throw new BizException(ErrorCode.PARAM_REQUIRED, "请上传 Excel 文件");
        }
        String name = file.getOriginalFilename() == null ? "" : file.getOriginalFilename().toLowerCase();
        if (!name.endsWith(".xlsx") && !name.endsWith(".xls")) {
            throw new BizException(ErrorCode.PARAM_INVALID, "只支持 .xlsx / .xls 文件");
        }
        String ext = name.substring(name.lastIndexOf('.') + 1);
        if (!magicMatches(ext, readHead(file))) {
            throw new BizException(ErrorCode.BUSINESS_RULE, "文件内容与扩展名不符");
        }
        Integer unitExists = jdbc.queryForObject("select count(*) from unit where id = ?", Integer.class, unitId);
        if (unitExists == null || unitExists == 0) {
            throw new BizException(ErrorCode.NOT_FOUND, "单元不存在");
        }

        List<Map<String, Object>> failures = new ArrayList<>();
        int total = 0;
        int success = 0;

        try (Workbook wb = WorkbookFactory.create(file.getInputStream())) {
            Sheet sheet = wb.getSheetAt(0);
            int last = sheet.getLastRowNum();
            for (int r = 1; r <= last; r++) {
                Row row = sheet.getRow(r);
                if (row == null) {
                    continue;
                }
                String roomNo = text(row.getCell(0));
                String areaText = text(row.getCell(1));
                String layout = text(row.getCell(2));
                String typeText = text(row.getCell(3));
                String statusText = text(row.getCell(4));
                if (roomNo.isEmpty() && areaText.isEmpty()) {
                    continue;
                }
                total++;
                try {
                    if (roomNo.isEmpty()) {
                        throw new BizException(ErrorCode.PARAM_REQUIRED, "房间号不能为空");
                    }
                    BigDecimal area;
                    try {
                        area = new BigDecimal(areaText);
                    } catch (NumberFormatException ex) {
                        throw new BizException(ErrorCode.PARAM_INVALID, "建筑面积不是数字：" + areaText);
                    }
                    String type = mapType(typeText);
                    String status = mapStatus(statusText);
                    structureService.createRoom(unitId, roomNo, area, layout, type, status);
                    success++;
                } catch (BizException ex) {
                    failed(failures, r + 1, ex.getMessage());
                } catch (Exception ex) {
                    failed(failures, r + 1, "解析失败：" + ex.getMessage());
                }
            }
        } catch (IOException | RuntimeException ex) {
            if (ex instanceof BizException be) {
                throw be;
            }
            throw new BizException(ErrorCode.PARAM_INVALID, "Excel 解析失败，请检查文件格式");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("total", total);
        result.put("success", success);
        result.put("failed", failures);
        return result;
    }

    private void failed(List<Map<String, Object>> failures, int rowNo, String reason) {
        Map<String, Object> item = new LinkedHashMap<>();
        item.put("row", rowNo);
        item.put("reason", reason);
        failures.add(item);
    }

    private String text(Cell cell) {
        if (cell == null) {
            return "";
        }
        return switch (cell.getCellType()) {
            case STRING -> cell.getStringCellValue().trim();
            case NUMERIC -> {
                double v = cell.getNumericCellValue();
                yield v == Math.floor(v) ? String.valueOf((long) v) : String.valueOf(v);
            }
            case BOOLEAN -> String.valueOf(cell.getBooleanCellValue());
            default -> "";
        };
    }

    private String mapType(String text) {
        if (text == null || text.isBlank()) {
            return "RESIDENTIAL";
        }
        return switch (text.trim()) {
            case "住宅", "RESIDENTIAL" -> "RESIDENTIAL";
            case "商铺", "SHOP" -> "SHOP";
            case "车位", "PARKING" -> "PARKING";
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "房屋类型只能是 住宅/商铺/车位：" + text);
        };
    }

    private String mapStatus(String text) {
        if (text == null || text.isBlank()) {
            return "VACANT";
        }
        return switch (text.trim()) {
            case "空置", "VACANT" -> "VACANT";
            case "已入住", "OCCUPIED" -> "OCCUPIED";
            case "已售未入住", "SOLD_UNOCCUPIED" -> "SOLD_UNOCCUPIED";
            default -> throw new BizException(ErrorCode.PARAM_INVALID, "状态只能是 空置/已入住/已售未入住：" + text);
        };
    }

    private byte[] readHead(MultipartFile file) {
        try (java.io.InputStream in = file.getInputStream()) {
            return in.readNBytes(8);
        } catch (java.io.IOException ex) {
            throw new BizException(ErrorCode.PARAM_INVALID, "文件读取失败");
        }
    }

    /** Excel 文件头：xlsx 为 ZIP(PK..)，xls 为 OLE2(D0CF11E0A1B11AE1)。 */
    private boolean magicMatches(String ext, byte[] head) {
        if (head == null || head.length < 4) {
            return false;
        }
        if ("xlsx".equals(ext)) {
            return head[0] == 'P' && head[1] == 'K'
                    && ((head[2] == 3 && head[3] == 4) || (head[2] == 5 && head[3] == 6)
                    || (head[2] == 7 && head[3] == 8));
        }
        if ("xls".equals(ext)) {
            return head.length >= 8 && (head[0] & 0xFF) == 0xD0 && (head[1] & 0xFF) == 0xCF
                    && (head[2] & 0xFF) == 0x11 && (head[3] & 0xFF) == 0xE0
                    && (head[4] & 0xFF) == 0xA1 && (head[5] & 0xFF) == 0xB1
                    && (head[6] & 0xFF) == 0x1A && (head[7] & 0xFF) == 0xE1;
        }
        return false;
    }
}
