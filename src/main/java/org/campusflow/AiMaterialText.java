package org.campusflow;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.apache.poi.xslf.usermodel.XSLFGroupShape;
import org.apache.poi.xslf.usermodel.XSLFShape;
import org.apache.poi.xslf.usermodel.XSLFTable;
import org.apache.poi.xslf.usermodel.XSLFTextShape;

final class AiMaterialText {
    private AiMaterialText() {}

    record Page(int number, String text) {}

    static String pdfPage(PDDocument pdf, int number) throws IOException {
        var reader = new PDFTextStripper();
        reader.setStartPage(number);
        reader.setEndPage(number);
        return reader.getText(pdf).strip();
    }

    static String pptPage(XMLSlideShow ppt, int number) {
        var text = new StringBuilder();
        appendShapes(ppt.getSlides().get(number - 1).getShapes(),text);
        return text.toString().strip();
    }

    private static void appendShapes(List<XSLFShape> shapes, StringBuilder text) {
        for (var shape : shapes) {
            if (shape instanceof XSLFTextShape block) text.append(block.getText()).append('\n');
            else if (shape instanceof XSLFGroupShape group) appendShapes(group.getShapes(),text);
            else if (shape instanceof XSLFTable table) {
                for (var row : table.getRows()) {
                    for (var cell : row.getCells()) text.append(cell.getText()).append(' ');
                    text.append('\n');
                }
            }
        }
    }

    static List<Page> read(Path file, String filename) throws IOException {
        if (!Files.isRegularFile(file) || Files.size(file) > 32L * 1024 * 1024) return List.of();
        String lower = filename.toLowerCase(Locale.ROOT);
        var pages = new ArrayList<Page>();
        if (lower.endsWith(".pdf")) {
            try (var pdf = Loader.loadPDF(file.toFile())) {
                for (int i = 1; i <= Math.min(pdf.getNumberOfPages(),100); i++)
                    pages.add(new Page(i,pdfPage(pdf,i)));
            }
        } else if (lower.endsWith(".pptx")) {
            try (var stream = Files.newInputStream(file); var ppt = new XMLSlideShow(stream)) {
                for (int i = 1; i <= Math.min(ppt.getSlides().size(),100); i++)
                    pages.add(new Page(i,pptPage(ppt,i)));
            }
        } else if (lower.endsWith(".txt") && Files.size(file) <= 1024 * 1024) {
            pages.add(new Page(0,Files.readString(file,StandardCharsets.UTF_8)));
        }
        return pages;
    }
}
