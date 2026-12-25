package org.campusflow;

import static org.campusflow.Inputs.*;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;
import java.util.HashMap;
import javax.imageio.ImageIO;
import javax.imageio.ImageWriteParam;
import javax.imageio.IIOImage;
import javax.imageio.stream.MemoryCacheImageInputStream;
import javax.imageio.stream.MemoryCacheImageOutputStream;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.web.multipart.MultipartFile;

/** Validated image attachments, stored transactionally with successful chat turns. */
@Component
final class AiChatImages {
    static final int MAX_IMAGES=3;
    static final int MAX_BYTES=4*1024*1024;
    private final Db db;

    AiChatImages(Db db){this.db=db;}

    record Picture(String id,String mime,int width,int height,byte[] bytes) {
        Map<String,Object> block() {
            return Map.of("type","image_url","image_url",Map.of("url","data:"+mime+";base64,"+Base64.getEncoder().encodeToString(bytes)));
        }
    }

    List<Picture> prepare(List<MultipartFile> uploads) {
        if(uploads==null||uploads.isEmpty())return List.of();
        if(uploads.size()>MAX_IMAGES)throw bad("每条消息最多上传3张图片");
        return uploads.stream().map(this::decode).toList();
    }

    private Picture decode(MultipartFile file) {
        if(file.isEmpty()||file.getSize()>MAX_BYTES)throw bad("单张图片须在4 MB以内");
        try(var input=file.getInputStream();var imageInput=new MemoryCacheImageInputStream(input)) {
            var readers=ImageIO.getImageReaders(imageInput);
            if(!readers.hasNext())throw bad("仅支持PNG、JPEG图片");
            var reader=readers.next();
            try {
                reader.setInput(imageInput,true,true);
                String format=reader.getFormatName();
                boolean png="png".equalsIgnoreCase(format);
                if(!png&&!"jpeg".equalsIgnoreCase(format)&&!"jpg".equalsIgnoreCase(format))throw bad("仅支持PNG、JPEG图片");
                int width=reader.getWidth(0),height=reader.getHeight(0);
                if(width<1||height<1||width>4096||height>4096||(long)width*height>12_000_000)
                    throw bad("图片尺寸过大，请缩小后重试（最长边4096像素，总像素不超过1200万）");
                BufferedImage image=reader.read(0);
                if(image==null)throw bad("无法读取图片");
                // Re-encode to remove unneeded metadata and retain a browser-safe image type.
                if(!png&&image.getType()!=BufferedImage.TYPE_INT_RGB) {
                    var rgb=new BufferedImage(width,height,BufferedImage.TYPE_INT_RGB);
                    var graphics=rgb.createGraphics();
                    try {graphics.drawImage(image,0,0,null);}finally{graphics.dispose();}
                    image=rgb;
                }
                var output=new ByteArrayOutputStream();
                var writers=ImageIO.getImageWritersByFormatName(png?"png":"jpeg");
                if(!writers.hasNext())throw bad("无法处理此图片格式");
                var writer=writers.next();
                try(var encoded=new MemoryCacheImageOutputStream(output)) {
                    writer.setOutput(encoded);
                    var params=writer.getDefaultWriteParam();
                    if(!png){params.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);params.setCompressionQuality(0.92f);}
                    writer.write(null,new IIOImage(image,null,null),params);
                } finally {writer.dispose();}
                if(output.size()>MAX_BYTES)
                    throw bad("处理后的图片超过4 MB，请缩小图片后重试");
                return new Picture(Db.id(),png?"image/png":"image/jpeg",width,height,output.toByteArray());
            } finally {reader.dispose();}
        } catch(IOException ex){throw bad("图片损坏或无法读取，请重新选择");}
    }

    void save(String turn,List<Picture> pictures) {
        for(int i=0;i<pictures.size();i++) {
            var p=pictures.get(i);
            db.exec("INSERT INTO ai_chat_images(id,turn_id,sort_order,mime,width,height,image_data) VALUES(?,?,?,?,?,?,?)",p.id(),turn,i,p.mime(),p.width(),p.height(),p.bytes());
        }
    }

    void deleteConversation(String conversation) {
        db.exec("DELETE FROM ai_chat_images WHERE turn_id IN (SELECT id FROM ai_chat_turns WHERE conversation_id=?)",conversation);
    }

    Map<String,List<Map<String,Object>>> metadata(String conversation) {
        var result=new HashMap<String,List<Map<String,Object>>>();
        for(var row:db.list("""
            SELECT i.id,i.turn_id,i.mime,i.width,i.height FROM ai_chat_images i JOIN ai_chat_turns t ON t.id=i.turn_id
            WHERE t.conversation_id=? ORDER BY t.turn_no,i.sort_order
            """,conversation)) {
            String id=string(row,"id");
            result.computeIfAbsent(string(row,"turn_id"),key->new ArrayList<>()).add(Map.of("id",id,"mime",row.get("mime"),
                "width",row.get("width"),"height",row.get("height"),"url","/api/ai/conversations/"+conversation+"/images/"+id));
        }
        return result;
    }

    Map<String,List<Picture>> recent(String conversation,int firstTurn) {
        var result=new HashMap<String,List<Picture>>();
        // Retain the most recent picture-bearing turn in the bounded chat context.
        var rows=db.list("""
            SELECT i.id,i.turn_id,i.mime,i.width,i.height,i.image_data FROM ai_chat_images i
            WHERE i.turn_id=(SELECT t.id FROM ai_chat_turns t WHERE t.conversation_id=? AND t.turn_no>=?
                AND EXISTS(SELECT 1 FROM ai_chat_images x WHERE x.turn_id=t.id) ORDER BY t.turn_no DESC LIMIT 1)
            ORDER BY i.sort_order
            """,conversation,firstTurn);
        for(var row:rows)result.computeIfAbsent(string(row,"turn_id"),key->new ArrayList<>()).add(picture(row));
        return result;
    }

    private static Picture picture(Map<String,Object> row) {
        return new Picture(string(row,"id"),string(row,"mime"),((Number)row.get("width")).intValue(),((Number)row.get("height")).intValue(),(byte[])row.get("image_data"));
    }

    ResponseEntity<byte[]> download(String conversation,String id) {
        var row=exists(db.one("""
            SELECT i.id,i.mime,i.width,i.height,i.image_data FROM ai_chat_images i JOIN ai_chat_turns t ON t.id=i.turn_id
            WHERE t.conversation_id=? AND i.id=?
            """,conversation,id));
        var p=picture(row);
        return ResponseEntity.ok().cacheControl(CacheControl.noStore()).header("X-Content-Type-Options","nosniff")
            .contentType(MediaType.parseMediaType(p.mime())).body(p.bytes());
    }
}
