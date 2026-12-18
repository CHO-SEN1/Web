package org.campusflow;

import static org.campusflow.Inputs.*;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.*;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

@Component
class FilesStore {
    private final Db db;
    private final Path root;

    FilesStore(Db db, @Value("${campusflow.storage}") String directory) {
        this.db = db;
        this.root = Path.of(directory).toAbsolutePath().resolve("files");
    }

    String save(MultipartFile file, String user) {
        if (file == null || file.isEmpty()) return null;
        String name = file.getOriginalFilename();
        if (name == null || name.isBlank()) throw bad("附件缺少文件名");
        name = name.replace('\\','/');
        name = name.substring(name.lastIndexOf('/') + 1).replaceAll("[\\p{Cntrl}]", "");
        if (name.length() > 200 || name.isBlank()) throw bad("附件文件名无效");
        var id = Db.id();
        try {
            Files.createDirectories(root);
            try (var stream = file.getInputStream()) { Files.copy(stream, root.resolve(id)); }
        } catch (IOException ex) { throw new IllegalStateException("附件保存失败", ex); }
        db.exec("INSERT INTO media(id,filename,user_id) VALUES(?,?,?)",id,name,user);
        return id;
    }

    void saveTeachingMaterial(String id, String filename, String user, byte[] bytes) throws IOException {
        Files.createDirectories(root);
        Files.write(root.resolve(id), bytes);
        db.exec("INSERT INTO media(id,filename,user_id) VALUES(?,?,?)",id,filename,user);
    }

    ResponseEntity<FileSystemResource> download(String id) {
        var row = exists(db.one("SELECT filename FROM media WHERE id=?",id));
        var file = new FileSystemResource(root.resolve(id));
        if (!file.exists()) throw missing();
        return ResponseEntity.ok().contentType(MediaType.APPLICATION_OCTET_STREAM)
            .header(HttpHeaders.CONTENT_DISPOSITION, ContentDisposition.attachment()
                .filename(string(row,"filename"),StandardCharsets.UTF_8).build().toString()).body(file);
    }

    Path materialPath(String id) { return root.resolve(id); }
}
