package org.campusflow;

import static org.campusflow.Inputs.*;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.time.format.DateTimeFormatter;
import java.util.*;
import org.apache.poi.ss.usermodel.*;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.multipart.MultipartFile;

final class WorkbookFiles {
    record SheetType(String title, List<String> fields, List<String> headers) {
        SheetType(String title, String fields, String headers) { this(title, List.of(fields.split(" ")), List.of(headers.split(" "))); }
    }
    record RowData(String sheet, int line, Map<String, String> values) {}

    private WorkbookFiles() {}

    static List<RowData> read(MultipartFile file, List<SheetType> types) {
        if (file.isEmpty() || file.getSize() > 8_000_000) throw bad("请选择 8 MB 以内的 .xlsx 文件");
        List<RowData> rows = new ArrayList<>();
        try (var stream = file.getInputStream(); var workbook = new XSSFWorkbook(stream)) {
            var formatter = new DataFormatter(Locale.ROOT);
            for (SheetType type : types) {
                var sheet = workbook.getSheet(type.title());
                if (sheet == null || sheet.getPhysicalNumberOfRows() < 2) continue;
                if (sheet.getLastRowNum() > 5000) throw bad(type.title() + " 工作表超过 5000 行");
                var header = sheet.getRow(0);
                int columns=type.headers().size();
                if (header!=null && type.fields().get(columns-1).equals("initials")
                    && formatter.formatCellValue(header.getCell(columns-1)).isBlank()) columns--;
                for (int col = 0; col < columns; col++) {
                    if (header == null || !type.headers().get(col).equals(formatter.formatCellValue(header.getCell(col)).strip())) {
                        throw bad(type.title() + " 的列名与模板不一致");
                    }
                }
                for (int line = 1; line <= sheet.getLastRowNum(); line++) {
                    var row = sheet.getRow(line);
                    if (row == null) continue;
                    Map<String, String> values = new LinkedHashMap<>();
                    for (int col = 0; col < columns; col++) {
                        var cell = row.getCell(col);
                        if (cell != null && cell.getCellType() == CellType.FORMULA) throw bad(type.title() + " 第 " + (line+1) + " 行含公式，请粘贴成值");
                        String key = type.fields().get(col);
                        String value = formatter.formatCellValue(cell).strip();
                        if (cell != null && cell.getCellType() == CellType.NUMERIC && DateUtil.isCellDateFormatted(cell)) {
                            var valueTime = cell.getLocalDateTimeCellValue();
                            value = key.equals("starts") || key.equals("finishes")
                                ? valueTime.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm")) : valueTime.toLocalDate().toString();
                        }
                        values.put(key, value);
                    }
                    if (values.values().stream().anyMatch(v -> !v.isEmpty())) rows.add(new RowData(type.title(), line + 1, values));
                }
            }
        } catch (Problem p) { throw p; }
        catch (IOException | RuntimeException e) { throw bad("无法读取这个 Excel 文件，请使用下载的 .xlsx 模板"); }
        if (rows.isEmpty()) throw bad("工作簿里没有可导入的数据");
        if (rows.size() > 7500) throw bad("单批最多导入 7500 条，请分批处理");
        return rows;
    }

    static ResponseEntity<byte[]> download(String filename, List<SheetType> types, Map<String, ? extends List<? extends Map<String, ?>>> data) {
        try (var book = new XSSFWorkbook(); var output = new ByteArrayOutputStream()) {
            var style = book.createCellStyle();
            var font = book.createFont();
            font.setBold(true);
            font.setColor(IndexedColors.WHITE.getIndex());
            style.setFont(font);
            style.setFillForegroundColor(IndexedColors.DARK_TEAL.getIndex());
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
            var plain = book.createCellStyle();
            plain.setDataFormat(book.createDataFormat().getFormat("@"));
            for (SheetType type : types) {
                var sheet = book.createSheet(type.title());
                var header = sheet.createRow(0);
                for (int i = 0; i < type.headers().size(); i++) {
                    var cell = header.createCell(i);
                    cell.setCellValue(type.headers().get(i));
                    cell.setCellStyle(style);
                    sheet.setDefaultColumnStyle(i, plain);
                    sheet.setColumnWidth(i, 20 * 256);
                }
                sheet.createFreezePane(0, 1);
                int line = 1;
                var rows = data.get(type.title());
                if (rows == null) continue;
                for (var values : rows) {
                    var row = sheet.createRow(line++);
                    for (int i = 0; i < type.fields().size(); i++) {
                        Object v = values.get(type.fields().get(i));
                        if (v != null) row.createCell(i).setCellValue(v.toString());
                    }
                }
            }
            book.write(output);
            return ResponseEntity.ok().contentType(MediaType.parseMediaType("application/vnd.openxmlformats-officedocument.spreadsheetml.sheet"))
                .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment().filename(filename).build().toString())
                .body(output.toByteArray());
        } catch (IOException e) { throw new IllegalStateException("无法生成工作簿", e); }
    }
}
