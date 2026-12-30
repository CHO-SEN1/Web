package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import javax.imageio.ImageIO;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.multipart.MultipartFile;

@RestController
@RequestMapping("/api/profile")
class Profiles {
    private final Db db;
    private final Access access;
    private final Path avatars;

    Profiles(Db db, Access access, @Value("${campusflow.storage}") String directory) {
        this.db=db;this.access=access;
        avatars=Path.of(directory).toAbsolutePath().resolve("avatars");
    }

    @PostMapping("/avatar")
    Map<String,Object> putAvatar(HttpServletRequest req,@RequestParam MultipartFile file) throws IOException {
        var actor=access.actor(req);
        if(file.isEmpty()||file.getSize()>5_000_000) throw bad("请选择 5 MB 以内的 PNG、JPEG 或 GIF 图片");
        final java.awt.image.BufferedImage decoded;
        try(var bytes=file.getInputStream();var input=ImageIO.createImageInputStream(bytes)){
            if(input==null) throw bad("无法读取头像");
            var readers=ImageIO.getImageReaders(input);
            if(!readers.hasNext()) throw bad("无法读取头像图片");
            var reader=readers.next();
            try {
                reader.setInput(input);
                if(reader.getWidth(0)>4096||reader.getHeight(0)>4096) throw bad("头像尺寸最大为 4096×4096");
                decoded=reader.read(0);
            } finally { reader.dispose(); }
        } catch(IOException e) { throw bad("头像文件无法解码"); }
        var out=new java.awt.image.BufferedImage(256,256,java.awt.image.BufferedImage.TYPE_INT_RGB);
        var graphics=out.createGraphics();
        int size=Math.min(decoded.getWidth(),decoded.getHeight());
        int left=(decoded.getWidth()-size)/2,top=(decoded.getHeight()-size)/2;
        try {
            graphics.setColor(java.awt.Color.WHITE);
            graphics.fillRect(0,0,256,256);
            graphics.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,java.awt.RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.drawImage(decoded,0,0,256,256,left,top,left+size,top+size,null);
        } finally { graphics.dispose();decoded.flush(); }
        Files.createDirectories(avatars);
        String token=Db.id();
        ImageIO.write(out,"png",avatars.resolve(token+".png").toFile());
        var old=db.one("SELECT file_id FROM avatars WHERE user_id=?",actor.id());
        db.exec("INSERT INTO avatars(user_id,file_id) VALUES(?,?) ON DUPLICATE KEY UPDATE file_id=VALUES(file_id)",actor.id(),token);
        if(old!=null) Files.deleteIfExists(avatars.resolve(string(old,"file_id")+".png"));
        return Map.of("avatar",token);
    }

    @GetMapping("/avatar")
    ResponseEntity<FileSystemResource> avatar(HttpServletRequest req) {
        var row=exists(db.one("SELECT file_id FROM avatars WHERE user_id=?",access.actor(req).id()));
        var image=new FileSystemResource(avatars.resolve(string(row,"file_id")+".png"));
        if(!image.exists()) throw missing();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(image);
    }
}
