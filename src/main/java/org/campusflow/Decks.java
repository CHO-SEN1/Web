package org.campusflow;

import static org.campusflow.Inputs.*;

import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.*;
import java.util.Comparator;
import java.util.Locale;
import javax.imageio.ImageIO;
import org.apache.pdfbox.Loader;
import org.apache.pdfbox.rendering.PDFRenderer;
import org.apache.poi.xslf.usermodel.XMLSlideShow;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
final class Decks {
    private final Path root;
    Decks(@Value("${campusflow.storage}") String location) {
        root = Path.of(location).toAbsolutePath().resolve("decks");
    }

    Path page(String deck, int page) { return root.resolve(deck).resolve(page + ".png"); }
    Path pageText(String deck, int page) { return root.resolve(deck).resolve(page + ".txt"); }

    String filename(MultipartFile file) {
        String original = file.getOriginalFilename();
        String clean = original == null ? "" : original.replace('\\','/');
        String name = clean.substring(clean.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "");
        if (name.length() > 200 || name.isBlank()) throw bad("课件文件名无效");
        return name;
    }

    synchronized int upload(String id, MultipartFile file) throws IOException {
        String filename = filename(file).toLowerCase(Locale.ROOT);
        if (file.isEmpty() || (!filename.endsWith(".pdf") && !filename.endsWith(".pptx"))) {
            throw bad("请选择 PPTX 或 PDF 课件");
        }
        Path folder = Files.createDirectories(root.resolve(id));
        try {
            if (filename.endsWith(".pptx")) {
                try (var stream = file.getInputStream(); var ppt = new XMLSlideShow(stream)) {
                    return render(id, ppt);
                }
            }
            try (var pdf = Loader.loadPDF(file.getBytes())) {
                int total = check(pdf.getNumberOfPages());
                PDFRenderer renderer = new PDFRenderer(pdf);
                for (int i = 0; i < total; i++) {
                    var crop = pdf.getPage(i).getCropBox();
                    var max = Math.max(crop.getWidth(), crop.getHeight());
                    if (!Float.isFinite(max) || max <= 0) throw bad("PDF 页面尺寸无效");
                    var image = renderer.renderImage(i, 1460 / max);
                    ImageIO.write(image, "png", page(id, i + 1).toFile());
                    image.flush();
                    try {
                        Files.writeString(pageText(id,i+1),AiMaterialText.pdfPage(pdf,i+1));
                    } catch (IOException | RuntimeException ex) {
                        org.slf4j.LoggerFactory.getLogger(Decks.class).warn("课件第 {} 页无法提取文字",i+1);
                    }
                }
                return total;
            }
        } catch (IOException | RuntimeException e) {
            clean(folder);
            if (e instanceof Problem p) throw p;
            throw bad("课件无法渲染。请确认文件可打开，也可以导出为 PDF 后上传");
        }
    }

    int render(String id, XMLSlideShow ppt) throws IOException {
        int total = check(ppt.getSlides().size());
        Files.createDirectories(root.resolve(id));
        var size = ppt.getPageSize();
        if (size.width < 16 || size.height < 16) throw bad("PPT 页面尺寸无效");
        double scale = 1500.0 / Math.max(size.width, size.height);
        for (int i = 0; i < total; i++) {
            var image = new BufferedImage(Math.max(1,(int) Math.ceil(size.width * scale)),
                Math.max(1,(int) Math.ceil(size.height * scale)), BufferedImage.TYPE_INT_RGB);
            Graphics2D graphics = image.createGraphics();
            try {
                graphics.setColor(Color.WHITE);
                graphics.fillRect(0, 0, image.getWidth(), image.getHeight());
                graphics.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
                graphics.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
                graphics.scale(scale, scale);
                ppt.getSlides().get(i).draw(graphics);
            } finally { graphics.dispose(); }
            ImageIO.write(image, "png", page(id, i + 1).toFile());
            image.flush();
            try {
                Files.writeString(pageText(id,i+1),AiMaterialText.pptPage(ppt,i+1));
            } catch (IOException | RuntimeException ex) {
                org.slf4j.LoggerFactory.getLogger(Decks.class).warn("课件第 {} 页无法提取文字",i+1);
            }
        }
        return total;
    }

    private static int check(int count) {
        if (count < 1 || count > 100) throw bad("课件需要包含 1–100 页");
        return count;
    }

    private static void clean(Path folder) throws IOException {
        try (var paths = Files.walk(folder)) {
            for (var file : paths.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(file);
        }
    }
}
