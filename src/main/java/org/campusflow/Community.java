package org.campusflow;

import static org.campusflow.Inputs.*;

import jakarta.servlet.http.HttpServletRequest;
import java.awt.Color;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import javax.imageio.IIOImage;
import javax.imageio.ImageIO;
import javax.imageio.ImageReader;
import javax.imageio.ImageWriteParam;
import javax.imageio.ImageWriter;
import javax.imageio.stream.ImageInputStream;
import javax.imageio.stream.ImageOutputStream;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.FileSystemResource;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.multipart.MultipartFile;

/**
 * 校园社区：独立社区身份、动态、互动、关注、私信、提醒与举报管理。
 * 所有读写都通过 Db 完成，因此自动遵循学校数据空间隔离。
 */
@RestController
@RequestMapping("/api/community")
class Community {
    private static final int PAGE_SIZE = 20;
    private static final int HOT_DAYS = 7;
    private static final long MAX_IMAGE_BYTES = 8_000_000L;
    private static final Set<String> GENDERS = Set.of("", "male", "female", "other");
    private static final Set<String> POST_KINDS = Set.of("daily", "help", "lost");
    private static final Map<String, String> REPORT_REASONS = Map.of(
        "spam", "垃圾广告或引流",
        "abuse", "辱骂或人身攻击",
        "sexual", "色情低俗内容",
        "illegal", "违法违规内容",
        "privacy", "泄露隐私或侵权",
        "other", "其他不当内容");
    private static final AtomicLong MESSAGE_CLOCK = new AtomicLong();
    private static final Object MESSAGE_LOCK = new Object();
    private static final String POST_SELECT = """
        SELECT p.id,p.user_id,p.body,p.created,p.state,
          cp.nickname,cp.avatar_file_id,
          COALESCE(m.kind,'daily') AS post_kind,
          COALESCE(m.resolved,FALSE) AS post_resolved,
          COALESCE(m.location,'') AS post_location,
          m.accepted_comment_id AS accepted_comment_id,
          (SELECT COUNT(*) FROM community_likes l WHERE l.post_id=p.id) AS like_count,
          (SELECT COUNT(*) FROM community_comments c WHERE c.post_id=p.id AND c.state='published') AS comment_count,
          CASE WHEN EXISTS(SELECT 1 FROM community_likes l WHERE l.post_id=p.id AND l.user_id=?) THEN TRUE ELSE FALSE END AS liked,
          CASE WHEN EXISTS(SELECT 1 FROM community_favorites f WHERE f.post_id=p.id AND f.user_id=?) THEN TRUE ELSE FALSE END AS favorited,
          CASE WHEN EXISTS(SELECT 1 FROM community_follows f WHERE f.follower_id=? AND f.followee_id=p.user_id) THEN TRUE ELSE FALSE END AS following
        FROM community_posts p JOIN community_profiles cp ON cp.user_id=p.user_id
        LEFT JOIN community_post_meta m ON m.post_id=p.id
        """;

    private final Db db;
    private final Access access;
    private final Path avatars;
    private final Path postImages;

    Community(Db db, Access access, @Value("${campusflow.storage}") String directory) {
        this.db = db;
        this.access = access;
        Path root = Path.of(directory).toAbsolutePath().resolve("community");
        this.avatars = root.resolve("avatars");
        this.postImages = root.resolve("posts");
    }

    // ------------------------------------------------------------------ 身份与主页

    /** 启动时为每一所学校的现有账号补齐社区身份，已有资料保持不变。 */
    void install() {
        var missing = db.list("""
            SELECT u.id FROM users u
            WHERE u.active=TRUE AND NOT EXISTS(SELECT 1 FROM community_profiles p WHERE p.user_id=u.id)
            ORDER BY u.created,u.id
            """);
        for (var row : missing) provision(string(row, "id"));
    }

    private void provision(String userId) {
        db.exec("INSERT INTO community_profiles(user_id,nickname) VALUES(?,?) ON DUPLICATE KEY UPDATE user_id=VALUES(user_id)",
            userId, defaultNickname(userId));
    }

    private static String defaultNickname(String userId) {
        String clean = userId.replaceAll("[^A-Za-z0-9]", "");
        String suffix = clean.length() >= 4
            ? clean.substring(clean.length() - 4)
            : String.format("%04X", Math.abs(userId.hashCode()) & 0xffff);
        return "校园新朋友" + suffix.toUpperCase(Locale.ROOT);
    }

    private Map<String, Object> profileRow(String userId) {
        var row = db.one("SELECT * FROM community_profiles WHERE user_id=?", userId);
        if (row != null) return row;
        if (db.one("SELECT id FROM users WHERE id=?", userId) == null) {
            throw new Problem(HttpStatus.NOT_FOUND, "该社区成员不存在");
        }
        provision(userId);
        row = db.one("SELECT * FROM community_profiles WHERE user_id=?", userId);
        if (row == null) throw new Problem(HttpStatus.NOT_FOUND, "该社区成员不存在");
        return row;
    }

    private static String avatarUrl(String userId, String fileId) {
        return fileId == null || fileId.isBlank() ? null : "/api/community/avatars/" + userId + "?v=" + fileId;
    }

    private Map<String, Object> brief(String userId, String nickname, String avatarFileId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", userId);
        out.put("nickname", nickname);
        out.put("avatar", avatarUrl(userId, avatarFileId));
        return out;
    }

    private Map<String, Object> brief(String userId) {
        var p = profileRow(userId);
        return brief(userId, string(p, "nickname"), string(p, "avatar_file_id"));
    }

    private Map<String, Object> profileDto(String targetId, String viewerId) {
        var p = profileRow(targetId);
        boolean self = targetId.equals(viewerId);
        int postCount = db.count("SELECT COUNT(*) FROM community_posts WHERE user_id=? AND state='published'", targetId);
        int likeCount = db.count("""
            SELECT COUNT(*) FROM community_likes l JOIN community_posts p ON p.id=l.post_id
            WHERE p.user_id=? AND p.state='published'
            """, targetId);
        int followingCount = db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=?", targetId);
        int followerCount = db.count("SELECT COUNT(*) FROM community_follows WHERE followee_id=?", targetId);
        boolean following = !self && db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=? AND followee_id=?", viewerId, targetId) > 0;
        boolean followedBy = !self && db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=? AND followee_id=?", targetId, viewerId) > 0;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", targetId);
        out.put("nickname", string(p, "nickname"));
        out.put("avatar", avatarUrl(targetId, string(p, "avatar_file_id")));
        out.put("gender", string(p, "gender"));
        out.put("bio", string(p, "bio"));
        out.put("postCount", postCount);
        out.put("likeCount", likeCount);
        out.put("followingCount", followingCount);
        out.put("followerCount", followerCount);
        out.put("isSelf", self);
        out.put("following", following);
        out.put("followedBy", followedBy);
        out.put("mutual", following && followedBy);
        if (self) {
            out.put("favoriteCount", db.count("""
                SELECT COUNT(*) FROM community_favorites f JOIN community_posts p ON p.id=f.post_id
                WHERE f.user_id=? AND p.state='published'
                """, targetId));
        }
        return out;
    }

    @GetMapping("/profile")
    Map<String, Object> myProfile(HttpServletRequest req) {
        var actor = access.actor(req);
        return profileDto(actor.id(), actor.id());
    }

    @GetMapping("/users/{id}")
    Map<String, Object> member(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        return profileDto(id, actor.id());
    }

    @PostMapping("/profile")
    Map<String, Object> saveProfile(HttpServletRequest req, @RequestBody Map<String, Object> input) {
        var actor = access.actor(req);
        profileRow(actor.id());
        String nickname = text(input, "nickname", 20).replaceAll("\\s+", " ").strip();
        if (nickname.isEmpty()) throw bad("请填写社区昵称");
        if (nickname.codePoints().anyMatch(Character::isISOControl)) throw bad("社区昵称包含无效字符");
        String gender = text(input, "gender", 12);
        if (!GENDERS.contains(gender)) throw bad("请选择有效的性别选项");
        String bio = text(input, "bio", 200).replace("\r\n", "\n").replace('\r', '\n');
        db.exec("UPDATE community_profiles SET nickname=?,gender=?,bio=?,updated=CURRENT_TIMESTAMP WHERE user_id=?",
            nickname, gender, bio, actor.id());
        return profileDto(actor.id(), actor.id());
    }

    @PostMapping("/profile/avatar")
    Map<String, Object> putAvatar(HttpServletRequest req, @RequestParam MultipartFile file) throws IOException {
        var actor = access.actor(req);
        profileRow(actor.id());
        if (file == null || file.isEmpty() || file.getSize() > 5_000_000) {
            throw bad("请选择 5 MB 以内的 PNG、JPEG 或 GIF 图片");
        }
        final BufferedImage decoded;
        try (var bytes = file.getInputStream(); var input = ImageIO.createImageInputStream(bytes)) {
            if (input == null) throw bad("无法读取社区头像");
            var readers = ImageIO.getImageReaders(input);
            if (!readers.hasNext()) throw bad("无法读取社区头像图片");
            ImageReader reader = readers.next();
            try {
                reader.setInput(input);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > 4096 || height > 4096) throw bad("头像尺寸最大为 4096×4096");
                decoded = reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw bad("社区头像文件无法解码");
        }
        if (decoded == null) throw bad("社区头像文件无法解码");
        BufferedImage square = squareAvatar(decoded);
        decoded.flush();
        Files.createDirectories(avatars);
        String token = Db.id();
        ImageIO.write(square, "png", avatars.resolve(token + ".png").toFile());
        var old = db.one("SELECT avatar_file_id FROM community_profiles WHERE user_id=?", actor.id());
        db.exec("UPDATE community_profiles SET avatar_file_id=?,updated=CURRENT_TIMESTAMP WHERE user_id=?", token, actor.id());
        if (old != null && old.get("avatar_file_id") != null) {
            Files.deleteIfExists(avatars.resolve(string(old, "avatar_file_id") + ".png"));
        }
        return Map.of("ok", true);
    }

    private static BufferedImage squareAvatar(BufferedImage source) {
        BufferedImage out = new BufferedImage(256, 256, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = out.createGraphics();
        int size = Math.min(source.getWidth(), source.getHeight());
        int left = (source.getWidth() - size) / 2, top = (source.getHeight() - size) / 2;
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, 256, 256);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, 256, 256, left, top, left + size, top + size, null);
        } finally {
            graphics.dispose();
        }
        return out;
    }

    @PostMapping("/profile/avatar/reset")
    Map<String, Object> resetAvatar(HttpServletRequest req) throws IOException {
        var actor = access.actor(req);
        profileRow(actor.id());
        var old = db.one("SELECT avatar_file_id FROM community_profiles WHERE user_id=?", actor.id());
        db.exec("UPDATE community_profiles SET avatar_file_id=NULL,updated=CURRENT_TIMESTAMP WHERE user_id=?", actor.id());
        if (old != null && old.get("avatar_file_id") != null) {
            Files.deleteIfExists(avatars.resolve(string(old, "avatar_file_id") + ".png"));
        }
        return Map.of("ok", true);
    }

    @GetMapping("/avatars/{userId}")
    ResponseEntity<FileSystemResource> avatar(HttpServletRequest req, @PathVariable String userId) {
        access.actor(req);
        var row = profileRow(userId);
        String file = string(row, "avatar_file_id");
        if (file.isBlank()) throw missing();
        var image = new FileSystemResource(avatars.resolve(file + ".png"));
        if (!image.exists()) throw missing();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_PNG).body(image);
    }

    // ------------------------------------------------------------------ 动态与图片

    private Map<String, Object> postPage(String viewer, String clause, List<Object> clauseArgs, int page) {
        if (page < 0 || page > 500) throw bad("页码无效");
        List<Object> args = new ArrayList<>(List.of(viewer, viewer, viewer));
        args.addAll(clauseArgs);
        args.add(PAGE_SIZE + 1);
        args.add(page * PAGE_SIZE);
        var rows = db.list(POST_SELECT + " WHERE " + clause + " ORDER BY p.created DESC,p.id DESC LIMIT ? OFFSET ?", args.toArray());
        boolean more = rows.size() > PAGE_SIZE;
        List<Map<String, Object>> posts = new ArrayList<>();
        for (int i = 0; i < Math.min(rows.size(), PAGE_SIZE); i++) posts.add(postDto(rows.get(i), viewer, true));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("posts", posts);
        out.put("hasMore", more);
        out.put("page", page);
        return out;
    }

    @GetMapping("/feed")
    Map<String, Object> feed(HttpServletRequest req, @RequestParam(defaultValue = "all") String scope,
            @RequestParam(defaultValue = "0") int page, @RequestParam(defaultValue = "all") String kind) {
        var actor = access.actor(req);
        String kindClause = switch (kind) {
            case "all" -> "";
            case "daily", "help", "lost" -> " AND COALESCE(m.kind,'daily')='" + kind + "'";
            default -> throw bad("动态类型筛选无效");
        };
        Map<String, Object> out;
        if ("all".equals(scope)) {
            out = postPage(actor.id(), "p.state='published'" + kindClause, List.of(), page);
        } else if ("following".equals(scope)) {
            out = postPage(actor.id(),
                "p.state='published' AND EXISTS(SELECT 1 FROM community_follows f WHERE f.follower_id=? AND f.followee_id=p.user_id)" + kindClause,
                List.of(actor.id()), page);
        } else {
            throw bad("动态范围无效");
        }
        out.put("scope", scope);
        out.put("kind", kind);
        return out;
    }

    /** 校园热榜：本校近 7 天发布且当前可见的帖子，按（点赞数 + 评论数）降序，热度相同时新帖优先。 */
    @GetMapping("/hot")
    Map<String, Object> hot(HttpServletRequest req) {
        access.actor(req);
        LocalDateTime cutoff = Db.now().minusDays(HOT_DAYS);
        var rows = db.list("""
            SELECT id,body,created,like_count,comment_count
            FROM (
              SELECT p.id,p.body,p.created,
                (SELECT COUNT(*) FROM community_likes l WHERE l.post_id=p.id) AS like_count,
                (SELECT COUNT(*) FROM community_comments c WHERE c.post_id=p.id AND c.state='published') AS comment_count
              FROM community_posts p
              WHERE p.state='published' AND p.created >= ?
            ) h
            ORDER BY (like_count + comment_count) DESC,created DESC,id DESC
            LIMIT 5
            """, cutoff);
        List<Map<String, Object>> posts = new ArrayList<>();
        int rank = 1;
        for (var row : rows) {
            int likeCount = number(row, "like_count"), commentCount = number(row, "comment_count");
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("rank", rank++);
            item.put("id", string(row, "id"));
            item.put("excerpt", hotExcerpt(string(row, "body")));
            item.put("likeCount", likeCount);
            item.put("commentCount", commentCount);
            item.put("heat", likeCount + commentCount);
            item.put("created", row.get("created"));
            posts.add(item);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("posts", posts);
        out.put("days", HOT_DAYS);
        return out;
    }

    private static String hotExcerpt(String body) {
        String compact = body == null ? "" : body.replaceAll("\\s+", " ").strip();
        if (compact.isEmpty()) return "分享了一条图片动态";
        int chars = compact.codePointCount(0, compact.length());
        int limit = 72;
        if (chars <= limit) return compact;
        return compact.substring(0, compact.offsetByCodePoints(0, limit)) + "…";
    }

    private Map<String, Object> postDto(Map<String, Object> row, String viewer, boolean withPreview) {
        String id = string(row, "id"), authorId = string(row, "user_id");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        out.put("body", string(row, "body"));
        out.put("created", row.get("created"));
        out.put("state", string(row, "state"));
        out.put("kind", string(row, "post_kind"));
        out.put("resolved", truth(row, "post_resolved"));
        out.put("location", string(row, "post_location"));
        out.put("acceptedCommentId", string(row, "accepted_comment_id"));
        Map<String, Object> author = brief(authorId, string(row, "nickname"), string(row, "avatar_file_id"));
        author.put("gender", string(row, "gender"));
        author.put("bio", string(row, "bio"));
        out.put("author", author);
        out.put("likeCount", number(row, "like_count"));
        out.put("commentCount", number(row, "comment_count"));
        out.put("liked", truth(row, "liked"));
        out.put("favorited", truth(row, "favorited"));
        out.put("following", truth(row, "following"));
        out.put("isOwner", viewer.equals(authorId));
        out.put("images", imagesFor(id));
        if (withPreview) out.put("previewComments", previewComments(id));
        return out;
    }

    private static int number(Map<String, Object> row, String key) {
        Object value = row.get(key);
        return value instanceof Number number ? number.intValue() : 0;
    }

    private List<Map<String, Object>> imagesFor(String postId) {
        var rows = db.list("SELECT id,width,height FROM community_post_images WHERE post_id=? ORDER BY sort_order,id", postId);
        List<Map<String, Object>> images = new ArrayList<>();
        for (var row : rows) {
            Map<String, Object> image = new LinkedHashMap<>();
            image.put("id", string(row, "id"));
            image.put("url", "/api/community/images/" + string(row, "id"));
            image.put("width", number(row, "width"));
            image.put("height", number(row, "height"));
            images.add(image);
        }
        return images;
    }

    private List<Map<String, Object>> previewComments(String postId) {
        var rows = new ArrayList<>(db.list("""
            SELECT c.id,c.user_id,c.body,c.created,cp.nickname,cp.avatar_file_id
            FROM community_comments c JOIN community_profiles cp ON cp.user_id=c.user_id
            WHERE c.post_id=? AND c.state='published' AND c.parent_id IS NULL
            ORDER BY c.created DESC,c.id DESC LIMIT 2
            """, postId));
        Collections.reverse(rows);
        List<Map<String, Object>> result = new ArrayList<>();
        for (var row : rows) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", string(row, "id"));
            item.put("body", string(row, "body"));
            item.put("created", row.get("created"));
            item.put("author", brief(string(row, "user_id"), string(row, "nickname"), string(row, "avatar_file_id")));
            result.add(item);
        }
        return result;
    }

    @PostMapping(value = "/posts", consumes = MediaType.APPLICATION_JSON_VALUE)
    @Transactional
    Map<String, Object> textPost(HttpServletRequest req, @RequestBody Map<String, Object> input) throws IOException {
        var actor = access.actor(req);
        return newPost(actor, text(input, "body", 2000), List.of(), text(input, "kind", 16), text(input, "location", 120));
    }

    @PostMapping(value = "/posts", consumes = MediaType.MULTIPART_FORM_DATA_VALUE)
    @Transactional
    Map<String, Object> mediaPost(HttpServletRequest req, @RequestParam(name = "body", defaultValue = "") String body,
            @RequestParam(name = "images", required = false) List<MultipartFile> images,
            @RequestParam(name = "kind", defaultValue = "daily") String kind,
            @RequestParam(name = "location", defaultValue = "") String location) throws IOException {
        var actor = access.actor(req);
        return newPost(actor, body, images, kind, location);
    }

    private Map<String, Object> newPost(Access.Actor actor, String rawBody, List<MultipartFile> files,
            String rawKind, String rawLocation) throws IOException {
        String body = rawBody == null ? "" : rawBody.strip();
        if (body.length() > 2000) throw bad("动态正文最多 2000 个字符");
        String kind = rawKind == null ? "" : rawKind.strip();
        if (kind.isEmpty()) kind = "daily";
        if (!POST_KINDS.contains(kind)) throw bad("帖子类型无效");
        String location = rawLocation == null ? "" : rawLocation.strip();
        if (location.length() > 120) throw bad("地点最多 120 个字符");
        List<MultipartFile> uploads = files == null ? List.of()
            : files.stream().filter(file -> file != null && !file.isEmpty()).toList();
        if (uploads.size() > 9) throw bad("每条动态最多上传 9 张图片");
        if ("help".equals(kind) && body.isEmpty()) throw bad("求助问答需要填写问题描述");
        if ("lost".equals(kind) && body.isEmpty()) throw bad("失物招领需要填写物品描述");
        if (body.isEmpty() && uploads.isEmpty()) throw bad("写点文字或添加图片后再发布");
        if ("lost".equals(kind) && location.isEmpty()) throw bad("失物招领请填写丢失或拾到地点");
        if (!"lost".equals(kind)) location = "";
        profileRow(actor.id());
        List<EncodedImage> encoded = new ArrayList<>();
        for (var file : uploads) encoded.add(encodePostImage(file));
        String id = Db.id();
        db.exec("INSERT INTO community_posts(id,user_id,body) VALUES(?,?,?)", id, actor.id(), body);
        db.exec("INSERT INTO community_post_meta(post_id,kind,location) VALUES(?,?,?)", id, kind, location);
        Files.createDirectories(postImages);
        int order = 0;
        for (var image : encoded) {
            String imageId = Db.id();
            db.exec("INSERT INTO community_post_images(id,post_id,sort_order,width,height) VALUES(?,?,?,?,?)",
                imageId, id, order++, image.width(), image.height());
            Files.write(postImages.resolve(imageId + ".jpg"), image.bytes());
        }
        db.audit(actor.id(), "发布社区动态", id);
        return Map.of("id", id);
    }

    private record EncodedImage(byte[] bytes, int width, int height) {}

    private EncodedImage encodePostImage(MultipartFile file) {
        if (file.getSize() > MAX_IMAGE_BYTES) throw bad("单张图片不能超过 8 MB");
        final BufferedImage source;
        try (var in = file.getInputStream(); var imageInput = ImageIO.createImageInputStream(in)) {
            if (imageInput == null) throw bad("无法读取图片");
            var readers = ImageIO.getImageReaders(imageInput);
            if (!readers.hasNext()) throw bad("仅支持 PNG、JPEG 或 GIF 图片");
            ImageReader reader = readers.next();
            try {
                String format = reader.getFormatName().toLowerCase(Locale.ROOT);
                if (!(format.equals("png") || format.equals("jpeg") || format.equals("jpg") || format.equals("gif"))) {
                    throw bad("仅支持 PNG、JPEG 或 GIF 图片");
                }
                reader.setInput(imageInput, true, true);
                int width = reader.getWidth(0), height = reader.getHeight(0);
                if (width <= 0 || height <= 0 || width > 12000 || height > 12000 || (long) width * height > 40_000_000L) {
                    throw bad("图片尺寸过大，请压缩后重试");
                }
                source = reader.read(0);
            } finally {
                reader.dispose();
            }
        } catch (IOException ex) {
            throw bad("图片无法解码，请换一张图片");
        }
        if (source == null) throw bad("图片无法解码，请换一张图片");
        double scale = Math.min(1.0, Math.min(1600.0 / source.getWidth(), 4000.0 / source.getHeight()));
        int width = Math.max(1, (int) Math.round(source.getWidth() * scale));
        int height = Math.max(1, (int) Math.round(source.getHeight() * scale));
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_RGB);
        Graphics2D graphics = out.createGraphics();
        try {
            graphics.setColor(Color.WHITE);
            graphics.fillRect(0, 0, width, height);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC);
            graphics.setRenderingHint(RenderingHints.KEY_RENDERING, RenderingHints.VALUE_RENDER_QUALITY);
            graphics.drawImage(source, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
            source.flush();
        }
        var bytes = new ByteArrayOutputStream();
        ImageWriter writer = ImageIO.getImageWritersByFormatName("jpeg").next();
        try (ImageOutputStream output = ImageIO.createImageOutputStream(bytes)) {
            ImageWriteParam param = writer.getDefaultWriteParam();
            param.setCompressionMode(ImageWriteParam.MODE_EXPLICIT);
            param.setCompressionQuality(0.86f);
            writer.setOutput(output);
            writer.write(null, new IIOImage(out, null, null), param);
        } catch (IOException ex) {
            throw new IllegalStateException("图片处理失败", ex);
        } finally {
            writer.dispose();
            out.flush();
        }
        return new EncodedImage(bytes.toByteArray(), width, height);
    }

    @GetMapping("/images/{id}")
    ResponseEntity<FileSystemResource> image(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        var row = exists(db.one("""
            SELECT i.post_id,p.user_id,p.state FROM community_post_images i
            JOIN community_posts p ON p.id=i.post_id WHERE i.id=?
            """, id));
        String state = string(row, "state");
        if (!"published".equals(state) && !actor.is("admin") && !actor.id().equals(string(row, "user_id"))) {
            throw missing();
        }
        var image = new FileSystemResource(postImages.resolve(id + ".jpg"));
        if (!image.exists()) throw missing();
        return ResponseEntity.ok().contentType(MediaType.IMAGE_JPEG).body(image);
    }

    @GetMapping("/posts/{id}")
    Map<String, Object> post(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        List<Object> args = new ArrayList<>(List.of(actor.id(), actor.id(), actor.id(), id));
        var row = db.one(POST_SELECT + " WHERE p.id=?", args.toArray());
        if (row == null) throw missing();
        String state = string(row, "state"), author = string(row, "user_id");
        if (!"published".equals(state) && !actor.is("admin")
                && !(state.equals("deleted") && author.equals(actor.id()))) {
            throw new Problem(HttpStatus.NOT_FOUND, "帖子已删除或下架");
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("post", postDto(row, actor.id(), false));
        out.put("comments", commentThreads(id, actor));
        out.put("canModerate", actor.is("admin"));
        return out;
    }

    @GetMapping("/users/{id}/posts")
    Map<String, Object> userPosts(HttpServletRequest req, @PathVariable String id,
            @RequestParam(defaultValue = "0") int page) {
        var actor = access.actor(req);
        profileRow(id);
        Map<String, Object> out = postPage(actor.id(), "p.state='published' AND p.user_id=?", List.of(id), page);
        out.put("scope", "user");
        return out;
    }

    @GetMapping("/favorites")
    Map<String, Object> favorites(HttpServletRequest req, @RequestParam(defaultValue = "0") int page) {
        var actor = access.actor(req);
        Map<String, Object> out = postPage(actor.id(),
            "p.state='published' AND EXISTS(SELECT 1 FROM community_favorites f WHERE f.post_id=p.id AND f.user_id=?)",
            List.of(actor.id()), page);
        out.put("scope", "favorites");
        return out;
    }

    @PostMapping("/posts/{id}/delete")
    @Transactional
    Map<String, Object> deletePost(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        var row = exists(db.one("SELECT id,user_id,state FROM community_posts WHERE id=?", id));
        if (!actor.id().equals(string(row, "user_id"))) throw forbidden();
        if (!"published".equals(string(row, "state"))) throw bad("帖子已删除或下架");
        db.exec("UPDATE community_posts SET state='deleted',removed_by=?,removed_at=CURRENT_TIMESTAMP WHERE id=?", actor.id(), id);
        db.exec("DELETE FROM community_notifications WHERE post_id=?", id);
        db.exec("""
            UPDATE community_reports SET state='resolved',resolution='deleted',resolved_by=?,resolved_at=CURRENT_TIMESTAMP
            WHERE post_id=? AND state='pending'
            """, actor.id(), id);
        db.audit(actor.id(), "删除社区动态", id);
        return Map.of("ok", true);
    }

    @PostMapping("/posts/{id}/resolve")
    @Transactional
    Map<String, Object> toggleLostResolved(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        var post = db.one("""
            SELECT p.id,p.user_id,p.state,COALESCE(m.kind,'daily') AS post_kind,COALESCE(m.resolved,FALSE) AS post_resolved
            FROM community_posts p LEFT JOIN community_post_meta m ON m.post_id=p.id WHERE p.id=?
            """, id);
        if (post == null) throw missing();
        if (!actor.id().equals(string(post, "user_id"))) throw forbidden();
        if (!"published".equals(string(post, "state"))) throw bad("帖子已删除或下架");
        if (!"lost".equals(string(post, "post_kind"))) throw bad("只有失物招领帖可以标记找回状态");
        boolean next = !truth(post, "post_resolved");
        db.exec("""
            INSERT INTO community_post_meta(post_id,kind,resolved) VALUES(?,'lost',?)
            ON DUPLICATE KEY UPDATE resolved=VALUES(resolved),updated=CURRENT_TIMESTAMP
            """, id, next);
        return Map.of("resolved", next);
    }

    @PostMapping("/posts/{id}/accept")
    @Transactional
    Map<String, Object> acceptAnswer(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String, Object> input) {
        var actor = access.actor(req);
        var post = db.one("""
            SELECT p.id,p.user_id,p.state,COALESCE(m.kind,'daily') AS post_kind,m.accepted_comment_id AS accepted_comment_id
            FROM community_posts p LEFT JOIN community_post_meta m ON m.post_id=p.id WHERE p.id=?
            """, id);
        if (post == null) throw missing();
        if (!actor.id().equals(string(post, "user_id"))) throw forbidden();
        if (!"published".equals(string(post, "state"))) throw bad("帖子已删除或下架");
        if (!"help".equals(string(post, "post_kind"))) throw bad("只有求助帖可以采纳回答");
        String commentId = text(input, "commentId", 36);
        if (commentId.isEmpty()) throw bad("请选择要采纳的回答");
        var comment = db.one("SELECT id,user_id,state FROM community_comments WHERE id=? AND post_id=?", commentId, id);
        if (comment == null) throw new Problem(HttpStatus.NOT_FOUND, "回答不存在");
        if (!"published".equals(string(comment, "state"))) throw bad("该回答已删除或下架，无法采纳");
        if (actor.id().equals(string(comment, "user_id"))) throw bad("不能采纳自己的回答");
        String previous = string(post, "accepted_comment_id");
        boolean cancel = commentId.equals(previous);
        if (cancel) {
            db.exec("UPDATE community_post_meta SET accepted_comment_id=NULL,resolved=FALSE,updated=CURRENT_TIMESTAMP WHERE post_id=?", id);
            db.exec("DELETE FROM community_notifications WHERE kind='accept' AND post_id=? AND comment_id=?", id, commentId);
        } else {
            db.exec("UPDATE community_post_meta SET accepted_comment_id=?,resolved=TRUE,updated=CURRENT_TIMESTAMP WHERE post_id=?",
                commentId, id);
            if (!previous.isEmpty()) {
                db.exec("DELETE FROM community_notifications WHERE kind='accept' AND post_id=? AND comment_id=?", id, previous);
            }
            db.exec("DELETE FROM community_notifications WHERE kind='accept' AND post_id=? AND comment_id=?", id, commentId);
            notify(string(comment, "user_id"), actor.id(), "accept", id, commentId, null);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("resolved", !cancel);
        out.put("acceptedCommentId", cancel ? "" : commentId);
        return out;
    }

    // ------------------------------------------------------------------ 点赞 / 收藏 / 评论

    private void notify(String recipient, String actor, String kind, String postId, String commentId, String messageId) {
        if (recipient == null || recipient.equals(actor)) return;
        db.exec("""
            INSERT INTO community_notifications(id,user_id,actor_id,kind,post_id,comment_id,message_id)
            VALUES(?,?,?,?,?,?,?)
            """, Db.id(), recipient, actor, kind, postId, commentId, messageId);
    }

    @PostMapping("/posts/{id}/like")
    @Transactional
    Map<String, Object> like(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        var post = exists(db.one("SELECT id,user_id,state FROM community_posts WHERE id=?", id));
        if (!"published".equals(string(post, "state"))) throw new Problem(HttpStatus.NOT_FOUND, "帖子已删除或下架");
        boolean liked = db.count("SELECT COUNT(*) FROM community_likes WHERE post_id=? AND user_id=?", id, actor.id()) > 0;
        if (liked) {
            db.exec("DELETE FROM community_likes WHERE post_id=? AND user_id=?", id, actor.id());
            db.exec("DELETE FROM community_notifications WHERE kind='like' AND post_id=? AND actor_id=? AND user_id=?",
                id, actor.id(), post.get("user_id"));
        } else {
            db.exec("INSERT INTO community_likes(post_id,user_id) VALUES(?,?)", id, actor.id());
            notify(string(post, "user_id"), actor.id(), "like", id, null, null);
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("liked", !liked);
        out.put("likeCount", db.count("SELECT COUNT(*) FROM community_likes WHERE post_id=?", id));
        return out;
    }

    @PostMapping("/posts/{id}/favorite")
    @Transactional
    Map<String, Object> favorite(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        var post = exists(db.one("SELECT id,user_id,state FROM community_posts WHERE id=?", id));
        if (!"published".equals(string(post, "state"))) throw new Problem(HttpStatus.NOT_FOUND, "帖子已删除或下架");
        boolean favorited = db.count("SELECT COUNT(*) FROM community_favorites WHERE post_id=? AND user_id=?", id, actor.id()) > 0;
        if (favorited) {
            db.exec("DELETE FROM community_favorites WHERE post_id=? AND user_id=?", id, actor.id());
            db.exec("DELETE FROM community_notifications WHERE kind='favorite' AND post_id=? AND actor_id=? AND user_id=?",
                id, actor.id(), post.get("user_id"));
        } else {
            db.exec("INSERT INTO community_favorites(post_id,user_id) VALUES(?,?)", id, actor.id());
            notify(string(post, "user_id"), actor.id(), "favorite", id, null, null);
        }
        return Map.of("favorited", !favorited);
    }

    @PostMapping("/posts/{id}/comments")
    @Transactional
    Map<String, Object> comment(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String, Object> input) {
        var actor = access.actor(req);
        var post = exists(db.one("SELECT id,user_id,state FROM community_posts WHERE id=?", id));
        if (!"published".equals(string(post, "state"))) throw new Problem(HttpStatus.NOT_FOUND, "帖子已删除或下架");
        String body = text(input, "body", 1000).strip();
        if (body.isEmpty()) throw bad("评论内容不能为空");
        String targetId = text(input, "replyTo", 36);
        String parentId = null, replyToUser = null;
        if (!targetId.isEmpty()) {
            var target = db.one("SELECT id,user_id,parent_id,state FROM community_comments WHERE id=? AND post_id=?", targetId, id);
            if (target == null) throw new Problem(HttpStatus.NOT_FOUND, "被回复的评论不存在");
            if (!"published".equals(string(target, "state"))) throw bad("该评论已删除或下架，无法回复");
            parentId = target.get("parent_id") == null ? string(target, "id") : string(target, "parent_id");
            replyToUser = string(target, "user_id");
        }
        String commentId = Db.id();
        db.exec("INSERT INTO community_comments(id,post_id,user_id,parent_id,reply_to_user,body) VALUES(?,?,?,?,?,?)",
            commentId, id, actor.id(), parentId, replyToUser, body);
        if (replyToUser != null) notify(replyToUser, actor.id(), "reply", id, commentId, null);
        else notify(string(post, "user_id"), actor.id(), "comment", id, commentId, null);
        return Map.of("id", commentId);
    }

    @PostMapping("/comments/{id}/delete")
    @Transactional
    Map<String, Object> deleteComment(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        var row = exists(db.one("SELECT id,user_id,state FROM community_comments WHERE id=?", id));
        if (!actor.id().equals(string(row, "user_id"))) throw forbidden();
        if (!"published".equals(string(row, "state"))) throw bad("评论已删除或下架");
        db.exec("UPDATE community_comments SET state='deleted',removed_by=?,removed_at=CURRENT_TIMESTAMP WHERE id=?", actor.id(), id);
        clearAcceptedAnswer(id);
        db.exec("DELETE FROM community_notifications WHERE comment_id=?", id);
        db.exec("""
            UPDATE community_reports SET state='resolved',resolution='deleted',resolved_by=?,resolved_at=CURRENT_TIMESTAMP
            WHERE target_type='comment' AND target_id=? AND state='pending'
            """, actor.id(), id);
        db.audit(actor.id(), "删除社区评论", id);
        return Map.of("ok", true);
    }

    private List<Map<String, Object>> commentThreads(String postId, Access.Actor actor) {
        var post = db.one("""
            SELECT p.user_id AS post_user_id,p.state AS post_state,COALESCE(m.kind,'daily') AS post_kind,
              m.accepted_comment_id AS accepted_comment_id
            FROM community_posts p LEFT JOIN community_post_meta m ON m.post_id=p.id WHERE p.id=?
            """, postId);
        String acceptedId = post == null ? "" : string(post, "accepted_comment_id");
        boolean canAccept = post != null && actor.id().equals(string(post, "post_user_id"))
            && "help".equals(string(post, "post_kind")) && "published".equals(string(post, "post_state"));
        var rows = db.list("""
            SELECT c.id,c.post_id,c.user_id,c.parent_id,c.reply_to_user,c.body,c.state,c.created,
              cp.nickname,cp.avatar_file_id,ru.nickname AS reply_nickname
            FROM community_comments c JOIN community_profiles cp ON cp.user_id=c.user_id
            LEFT JOIN community_profiles ru ON ru.user_id=c.reply_to_user
            WHERE c.post_id=? ORDER BY c.created ASC,c.id ASC
            """, postId);
        Map<String, Map<String, Object>> roots = new LinkedHashMap<>();
        Map<String, List<Map<String, Object>>> replies = new LinkedHashMap<>();
        for (var row : rows) {
            if (row.get("parent_id") == null) {
                String commentId = string(row, "id");
                roots.put(commentId, commentDto(row, actor, acceptedId, canAccept));
                replies.put(commentId, new ArrayList<>());
            }
        }
        for (var row : rows) {
            String parentId = string(row, "parent_id");
            if (!parentId.isEmpty() && roots.containsKey(parentId)) replies.get(parentId).add(commentDto(row, actor, acceptedId, canAccept));
        }
        List<Map<String, Object>> result = new ArrayList<>();
        Map<String, Object> acceptedThread = null;
        for (var entry : roots.entrySet()) {
            var threadReplies = replies.get(entry.getKey());
            // 最佳回答若是楼中楼回复，也把对应回复移到该楼顶部；其所在主题移到评论区最前。
            threadReplies.sort((a, b) -> Boolean.compare(truth(b, "accepted"), truth(a, "accepted")));
            entry.getValue().put("replies", threadReplies);
            result.add(entry.getValue());
            if (string(entry.getValue(), "id").equals(acceptedId)) acceptedThread = entry.getValue();
            for (var reply : threadReplies) if (string(reply, "id").equals(acceptedId)) acceptedThread = entry.getValue();
        }
        if (acceptedThread != null) { result.remove(acceptedThread); result.add(0, acceptedThread); }
        return result;
    }

    private Map<String, Object> commentDto(Map<String, Object> row, Access.Actor actor, String acceptedId, boolean canAccept) {
        String state = string(row, "state"), authorId = string(row, "user_id");
        String commentId = string(row, "id");
        boolean admin = actor.is("admin"), own = actor.id().equals(authorId);
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", commentId);
        out.put("author", brief(authorId, string(row, "nickname"), string(row, "avatar_file_id")));
        out.put("body", state.equals("published") || admin ? string(row, "body") : "");
        out.put("state", state);
        out.put("created", row.get("created"));
        out.put("parentId", row.get("parent_id"));
        String replyTo = string(row, "reply_to_user");
        if (!replyTo.isEmpty()) {
            Map<String, Object> target = new LinkedHashMap<>();
            target.put("id", replyTo);
            target.put("nickname", string(row, "reply_nickname"));
            out.put("replyTo", target);
        }
        out.put("isOwner", own);
        out.put("canDelete", own && "published".equals(state));
        out.put("canReport", !own && "published".equals(state));
        out.put("accepted", commentId.equals(acceptedId));
        out.put("canAccept", canAccept && !own && "published".equals(state));
        return out;
    }

    // ------------------------------------------------------------------ 关注

    @PostMapping("/users/{id}/follow")
    @Transactional
    Map<String, Object> follow(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        if (actor.id().equals(id)) throw bad("不能关注自己");
        profileRow(id);
        boolean following = db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=? AND followee_id=?",
            actor.id(), id) > 0;
        if (following) {
            db.exec("DELETE FROM community_follows WHERE follower_id=? AND followee_id=?", actor.id(), id);
            db.exec("DELETE FROM community_notifications WHERE kind='follow' AND user_id=? AND actor_id=?", id, actor.id());
        } else {
            db.exec("INSERT INTO community_follows(follower_id,followee_id) VALUES(?,?)", actor.id(), id);
            notify(id, actor.id(), "follow", null, null, null);
        }
        boolean nowFollowing = !following;
        boolean followedBy = db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=? AND followee_id=?", id, actor.id()) > 0;
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("following", nowFollowing);
        out.put("followedBy", followedBy);
        out.put("mutual", nowFollowing && followedBy);
        out.put("followerCount", db.count("SELECT COUNT(*) FROM community_follows WHERE followee_id=?", id));
        out.put("followingCount", db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=?", id));
        return out;
    }

    @GetMapping("/users/{id}/following")
    Map<String, Object> followingList(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        Map<String, Object> profile = profileDto(id, actor.id());
        var rows = db.list("SELECT followee_id AS member_id FROM community_follows WHERE follower_id=? ORDER BY created DESC,followee_id", id);
        return connections(profile, rows, actor.id());
    }

    @GetMapping("/users/{id}/followers")
    Map<String, Object> followerList(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        Map<String, Object> profile = profileDto(id, actor.id());
        var rows = db.list("SELECT follower_id AS member_id FROM community_follows WHERE followee_id=? ORDER BY created DESC,follower_id", id);
        return connections(profile, rows, actor.id());
    }

    private Map<String, Object> connections(Map<String, Object> profile, List<Map<String, Object>> rows, String viewer) {
        List<Map<String, Object>> members = new ArrayList<>();
        for (var row : rows) members.add(profileDto(string(row, "member_id"), viewer));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("profile", profile);
        out.put("members", members);
        return out;
    }

    // ------------------------------------------------------------------ 私信

    private void markConversationRead(String me, String other) {
        db.exec("UPDATE community_messages SET read_at=CURRENT_TIMESTAMP WHERE recipient_id=? AND sender_id=? AND read_at IS NULL", me, other);
        db.exec("UPDATE community_notifications SET seen=TRUE WHERE user_id=? AND actor_id=? AND kind='message' AND seen=FALSE", me, other);
    }

    private Map<String, Object> unreadCounts(String userId) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("count", db.count("SELECT COUNT(*) FROM community_notifications WHERE user_id=? AND seen=FALSE", userId));
        out.put("messages", db.count("SELECT COUNT(*) FROM community_messages WHERE recipient_id=? AND read_at IS NULL", userId));
        return out;
    }

    @GetMapping("/unread")
    Map<String, Object> unread(HttpServletRequest req) {
        return unreadCounts(access.actor(req).id());
    }

    private record ConversationSummary(String other, Map<String, Object> last, int unread, long sent) {}

    @GetMapping("/conversations")
    List<Map<String, Object>> conversations(HttpServletRequest req) {
        var actor = access.actor(req);
        var rows = db.list("""
            SELECT id,sender_id,recipient_id,body,created,sent,read_at FROM community_messages
            WHERE sender_id=? OR recipient_id=? ORDER BY sent ASC,id ASC
            """, actor.id(), actor.id());
        Map<String, Map<String, Object>> latest = new LinkedHashMap<>();
        Map<String, Integer> unread = new LinkedHashMap<>();
        for (var row : rows) {
            String other = actor.id().equals(string(row, "sender_id")) ? string(row, "recipient_id") : string(row, "sender_id");
            latest.put(other, row);
            boolean incoming = actor.id().equals(string(row, "recipient_id"));
            if (incoming && row.get("read_at") == null) unread.merge(other, 1, Integer::sum);
        }
        List<ConversationSummary> summaries = new ArrayList<>();
        for (var entry : latest.entrySet()) {
            var row = entry.getValue();
            long sent = row.get("sent") instanceof Number n ? n.longValue() : 0L;
            summaries.add(new ConversationSummary(entry.getKey(), row, unread.getOrDefault(entry.getKey(), 0), sent));
        }
        summaries.sort((a, b) -> Long.compare(b.sent(), a.sent()));
        List<Map<String, Object>> result = new ArrayList<>();
        for (var summary : summaries) {
            var row = summary.last();
            Map<String, Object> last = new LinkedHashMap<>();
            last.put("id", string(row, "id"));
            last.put("body", string(row, "body"));
            last.put("created", row.get("created"));
            last.put("mine", actor.id().equals(string(row, "sender_id")));
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("user", profileDto(summary.other(), actor.id()));
            item.put("last", last);
            item.put("unread", summary.unread());
            result.add(item);
        }
        return result;
    }

    @GetMapping("/conversations/{otherId}")
    Map<String, Object> conversation(HttpServletRequest req, @PathVariable String otherId) {
        var actor = access.actor(req);
        if (actor.id().equals(otherId)) throw bad("不能和自己私信");
        Map<String, Object> other = profileDto(otherId, actor.id());
        var rows = db.list("""
            SELECT id,sender_id,recipient_id,body,created,sent,read_at FROM community_messages
            WHERE (sender_id=? AND recipient_id=?) OR (sender_id=? AND recipient_id=?)
            ORDER BY sent ASC,id ASC
            """, actor.id(), otherId, otherId, actor.id());
        List<Map<String, Object>> messages = new ArrayList<>();
        int unread = 0;
        for (var row : rows) {
            boolean mine = actor.id().equals(string(row, "sender_id"));
            if (!mine && row.get("read_at") == null) unread++;
            Map<String, Object> message = new LinkedHashMap<>();
            message.put("id", string(row, "id"));
            message.put("body", string(row, "body"));
            message.put("created", row.get("created"));
            message.put("mine", mine);
            messages.add(message);
        }
        boolean following = truth(other, "following"), followedBy = truth(other, "followedBy"), mutual = truth(other, "mutual");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("user", other);
        out.put("me", profileDto(actor.id(), actor.id()));
        out.put("messages", messages);
        out.put("unread", unread);
        out.put("mutual", mutual);
        out.put("following", following);
        out.put("followedBy", followedBy);
        out.put("canSend", mutual || rows.isEmpty());
        out.put("greetingUsed", !rows.isEmpty());
        return out;
    }

    @PostMapping("/conversations/{otherId}/read")
    Map<String, Object> readConversation(HttpServletRequest req, @PathVariable String otherId) {
        var actor = access.actor(req);
        markConversationRead(actor.id(), otherId);
        Map<String, Object> out = unreadCounts(actor.id());
        out.put("ok", true);
        return out;
    }

    private static long nextMessageTick() {
        return MESSAGE_CLOCK.updateAndGet(previous -> Math.max(previous + 1, System.currentTimeMillis()));
    }

    @PostMapping("/messages")
    Map<String, Object> sendMessage(HttpServletRequest req, @RequestBody Map<String, Object> input) {
        var actor = access.actor(req);
        String to = required(input, "to", 36);
        if (actor.id().equals(to)) throw bad("不能给自己发送私信");
        profileRow(to);
        String body = text(input, "body", 1000).strip();
        if (body.isEmpty()) throw bad("私信内容不能为空");
        synchronized (MESSAGE_LOCK) {
            boolean mutual = db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=? AND followee_id=?", actor.id(), to) > 0
                && db.count("SELECT COUNT(*) FROM community_follows WHERE follower_id=? AND followee_id=?", to, actor.id()) > 0;
            int total = db.count("""
                SELECT COUNT(*) FROM community_messages
                WHERE (sender_id=? AND recipient_id=?) OR (sender_id=? AND recipient_id=?)
                """, actor.id(), to, to, actor.id());
            if (!mutual && total > 0) {
                throw new Problem(HttpStatus.CONFLICT, "你们尚未互相关注，只能先发送一条打招呼消息，互关后即可继续聊天");
            }
            String messageId = Db.id();
            db.exec("INSERT INTO community_messages(id,sender_id,recipient_id,body,sent) VALUES(?,?,?,?,?)",
                messageId, actor.id(), to, body, nextMessageTick());
            notify(to, actor.id(), "message", null, null, messageId);
            markConversationRead(actor.id(), to);
            Map<String, Object> out = new LinkedHashMap<>();
            out.put("id", messageId);
            out.put("greeting", !mutual);
            return out;
        }
    }

    // ------------------------------------------------------------------ 消息提醒

    @GetMapping("/notifications")
    List<Map<String, Object>> notifications(HttpServletRequest req) {
        var actor = access.actor(req);
        var rows = db.list("""
            SELECT n.*,cp.nickname AS actor_nickname,cp.avatar_file_id AS actor_avatar_file_id,
              c.body AS comment_body,m.body AS message_body
            FROM community_notifications n
            JOIN community_profiles cp ON cp.user_id=n.actor_id
            LEFT JOIN community_comments c ON c.id=n.comment_id
            LEFT JOIN community_messages m ON m.id=n.message_id
            WHERE n.user_id=? ORDER BY n.created DESC,n.id DESC LIMIT 120
            """, actor.id());
        List<Map<String, Object>> result = new ArrayList<>();
        for (var row : rows) {
            String kind = string(row, "kind"), actorId = string(row, "actor_id");
            String nickname = string(row, "actor_nickname");
            String title = switch (kind) {
                case "like" -> nickname + " 赞了你的帖子";
                case "favorite" -> "有人收藏了你的帖子";
                case "comment" -> nickname + " 评论了你的帖子";
                case "reply" -> nickname + " 回复了你的评论";
                case "accept" -> nickname + " 采纳了你的回答";
                case "follow" -> nickname + " 关注了你";
                case "message" -> nickname + " 给你发了一条私信";
                default -> nickname + " 与你互动了";
            };
            String preview = switch (kind) {
                case "comment", "reply", "accept" -> string(row, "comment_body");
                case "message" -> string(row, "message_body");
                default -> "";
            };
            String link = switch (kind) {
                case "follow" -> "#community/user/" + actorId;
                case "message" -> "#community/messages/" + actorId;
                default -> {
                    String postId = string(row, "post_id"), commentId = string(row, "comment_id");
                    yield "#community/post/" + postId + (commentId.isEmpty() ? "" : "/comment/" + commentId);
                }
            };
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("id", string(row, "id"));
            item.put("kind", kind);
            item.put("actor", brief(actorId, nickname, string(row, "actor_avatar_file_id")));
            item.put("title", title);
            item.put("preview", preview.isBlank() ? null : preview);
            item.put("link", link);
            item.put("seen", truth(row, "seen"));
            item.put("created", row.get("created"));
            item.put("postId", row.get("post_id"));
            item.put("commentId", row.get("comment_id"));
            result.add(item);
        }
        return result;
    }

    @PostMapping("/notifications/{id}/read")
    Map<String, Object> readNotification(HttpServletRequest req, @PathVariable String id) {
        var actor = access.actor(req);
        var row = exists(db.one("SELECT id,user_id,kind,message_id FROM community_notifications WHERE id=?", id));
        if (!actor.id().equals(string(row, "user_id"))) throw forbidden();
        db.exec("UPDATE community_notifications SET seen=TRUE WHERE id=?", id);
        if ("message".equals(string(row, "kind")) && row.get("message_id") != null) {
            db.exec("UPDATE community_messages SET read_at=CURRENT_TIMESTAMP WHERE id=? AND recipient_id=? AND read_at IS NULL",
                row.get("message_id"), actor.id());
        }
        Map<String, Object> out = unreadCounts(actor.id());
        out.put("ok", true);
        return out;
    }

    @PostMapping("/notifications/read-all")
    @Transactional
    Map<String, Object> readAllNotifications(HttpServletRequest req) {
        var actor = access.actor(req);
        db.exec("UPDATE community_notifications SET seen=TRUE WHERE user_id=? AND seen=FALSE", actor.id());
        db.exec("UPDATE community_messages SET read_at=CURRENT_TIMESTAMP WHERE recipient_id=? AND read_at IS NULL", actor.id());
        return unreadCounts(actor.id());
    }

    // ------------------------------------------------------------------ 举报与社区管理

    @PostMapping("/reports")
    Map<String, Object> report(HttpServletRequest req, @RequestBody Map<String, Object> input) {
        var actor = access.actor(req);
        String type = option(input, "targetType", "post", "comment");
        String targetId = required(input, "targetId", 36);
        String reason = option(input, "reason", "spam", "abuse", "sexual", "illegal", "privacy", "other");
        String detail = text(input, "detail", 500);
        String postId;
        if ("post".equals(type)) {
            var post = db.one("SELECT id,user_id,state FROM community_posts WHERE id=?", targetId);
            if (post == null || !"published".equals(string(post, "state"))) throw bad("帖子已删除或下架，无需举报");
            if (actor.id().equals(string(post, "user_id"))) throw bad("不能举报自己的帖子");
            postId = targetId;
        } else {
            var comment = db.one("SELECT id,post_id,user_id,state FROM community_comments WHERE id=?", targetId);
            if (comment == null || !"published".equals(string(comment, "state"))) throw bad("评论已删除或下架，无需举报");
            if (actor.id().equals(string(comment, "user_id"))) throw bad("不能举报自己的评论");
            postId = string(comment, "post_id");
            if (db.count("SELECT COUNT(*) FROM community_posts WHERE id=? AND state='published'", postId) == 0) {
                throw bad("帖子已删除或下架，无需举报");
            }
        }
        if (db.count("""
            SELECT COUNT(*) FROM community_reports
            WHERE reporter_id=? AND target_type=? AND target_id=? AND state='pending'
            """, actor.id(), type, targetId) > 0) {
            throw bad("你已举报过该内容，请等待学校管理员处理");
        }
        db.exec("""
            INSERT INTO community_reports(id,reporter_id,target_type,target_id,post_id,reason,detail)
            VALUES(?,?,?,?,?,?,?)
            """, Db.id(), actor.id(), type, targetId, postId, reason, detail);
        return Map.of("ok", true);
    }

    @GetMapping("/reports")
    List<Map<String, Object>> reports(HttpServletRequest req) {
        access.role(req, "admin");
        var rows = db.list("""
            SELECT * FROM community_reports
            ORDER BY CASE WHEN state='pending' THEN 0 ELSE 1 END,created DESC,id DESC LIMIT 300
            """);
        List<Map<String, Object>> result = new ArrayList<>();
        for (var row : rows) result.add(reportDto(row));
        return result;
    }

    private Map<String, Object> reportDto(Map<String, Object> row) {
        String type = string(row, "target_type"), targetId = string(row, "target_id"), postId = string(row, "post_id");
        Map<String, Object> target = new LinkedHashMap<>();
        target.put("type", type);
        target.put("id", targetId);
        if ("post".equals(type)) {
            var post = db.one("""
                SELECT p.id,p.user_id,p.body,p.state,p.created,cp.nickname,cp.avatar_file_id
                FROM community_posts p JOIN community_profiles cp ON cp.user_id=p.user_id WHERE p.id=?
                """, targetId);
            if (post != null) {
                target.put("state", string(post, "state"));
                target.put("body", string(post, "body"));
                target.put("created", post.get("created"));
                target.put("author", brief(string(post, "user_id"), string(post, "nickname"), string(post, "avatar_file_id")));
                target.put("images", imagesFor(targetId));
            }
        } else {
            var comment = db.one("""
                SELECT c.id,c.post_id,c.user_id,c.body,c.state,c.created,c.parent_id,cp.nickname,cp.avatar_file_id
                FROM community_comments c JOIN community_profiles cp ON cp.user_id=c.user_id WHERE c.id=?
                """, targetId);
            if (comment != null) {
                target.put("state", string(comment, "state"));
                target.put("body", string(comment, "body"));
                target.put("created", comment.get("created"));
                target.put("parentId", comment.get("parent_id"));
                target.put("author", brief(string(comment, "user_id"), string(comment, "nickname"), string(comment, "avatar_file_id")));
                target.put("postId", string(comment, "post_id"));
                var post = db.one("""
                    SELECT p.body,p.state,p.user_id,cp.nickname,cp.avatar_file_id
                    FROM community_posts p JOIN community_profiles cp ON cp.user_id=p.user_id WHERE p.id=?
                    """, string(comment, "post_id"));
                if (post != null) {
                    target.put("postState", string(post, "state"));
                    target.put("postBody", string(post, "body"));
                    target.put("postAuthor", brief(string(post, "user_id"), string(post, "nickname"), string(post, "avatar_file_id")));
                }
            }
        }
        String reason = string(row, "reason");
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", string(row, "id"));
        out.put("reason", reason);
        out.put("reasonLabel", REPORT_REASONS.getOrDefault(reason, reason));
        out.put("detail", string(row, "detail"));
        out.put("state", string(row, "state"));
        out.put("resolution", string(row, "resolution"));
        out.put("created", row.get("created"));
        out.put("resolvedAt", row.get("resolved_at"));
        out.put("reporter", brief(string(row, "reporter_id")));
        out.put("target", target);
        return out;
    }

    @PostMapping("/reports/{id}/resolve")
    @Transactional
    Map<String, Object> resolveReport(HttpServletRequest req, @PathVariable String id, @RequestBody Map<String, Object> input) {
        var admin = access.role(req, "admin");
        var report = exists(db.one("SELECT * FROM community_reports WHERE id=? FOR UPDATE", id));
        if (!"pending".equals(string(report, "state"))) throw bad("该举报已处理");
        String action = option(input, "action", "remove", "dismiss");
        int handled = 1;
        if ("dismiss".equals(action)) {
            db.exec("""
                UPDATE community_reports SET state='resolved',resolution='dismissed',resolved_by=?,resolved_at=CURRENT_TIMESTAMP
                WHERE id=?
                """, admin.id(), id);
        } else {
            String type = string(report, "target_type"), targetId = string(report, "target_id"), postId = string(report, "post_id");
            if ("post".equals(type)) {
                var post = db.one("SELECT id,state FROM community_posts WHERE id=?", targetId);
                if (post == null || !"published".equals(string(post, "state"))) throw bad("内容已删除或下架，可直接驳回该举报");
                db.exec("UPDATE community_posts SET state='removed',removed_by=?,removed_at=CURRENT_TIMESTAMP WHERE id=?", admin.id(), targetId);
                db.exec("DELETE FROM community_notifications WHERE post_id=?", targetId);
                handled = db.exec("""
                    UPDATE community_reports SET state='resolved',resolution='removed',resolved_by=?,resolved_at=CURRENT_TIMESTAMP
                    WHERE post_id=? AND state='pending'
                    """, admin.id(), targetId);
                db.audit(admin.id(), "下架社区帖子", targetId);
            } else {
                var comment = db.one("SELECT id,post_id,state FROM community_comments WHERE id=?", targetId);
                if (comment == null || !"published".equals(string(comment, "state"))) throw bad("内容已删除或下架，可直接驳回该举报");
                db.exec("UPDATE community_comments SET state='removed',removed_by=?,removed_at=CURRENT_TIMESTAMP WHERE id=?", admin.id(), targetId);
                clearAcceptedAnswer(targetId);
                db.exec("DELETE FROM community_notifications WHERE comment_id=?", targetId);
                handled = db.exec("""
                    UPDATE community_reports SET state='resolved',resolution='removed',resolved_by=?,resolved_at=CURRENT_TIMESTAMP
                    WHERE target_type='comment' AND target_id=? AND state='pending'
                    """, admin.id(), targetId);
                db.audit(admin.id(), "下架社区评论", targetId);
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("action", action);
        out.put("resolved", handled);
        return out;
    }

    private void clearAcceptedAnswer(String commentId) {
        db.exec("""
            UPDATE community_post_meta SET accepted_comment_id=NULL,resolved=FALSE,updated=CURRENT_TIMESTAMP
            WHERE accepted_comment_id=?
            """, commentId);
        db.exec("DELETE FROM community_notifications WHERE kind='accept' AND comment_id=?", commentId);
    }
}
