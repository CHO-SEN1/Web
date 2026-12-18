package org.campusflow;

import static org.campusflow.Inputs.string;

import java.io.IOException;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import org.springframework.stereotype.Component;

@Component
final class AiMaterialSearch {
    private static final Pattern WORDS = Pattern.compile("[a-z0-9]{2,}|[\\p{IsHan}]+");
    private final Db db;
    private final Decks decks;
    private final FilesStore files;

    AiMaterialSearch(Db db, Decks decks, FilesStore files) {
        this.db = db;
        this.decks = decks;
        this.files = files;
    }

    record Source(String title, String chapter, int page, String href) {}
    record Match(Source source, String text, int score) {}

    List<Match> search(String section, String question) {
        if (section == null) return List.of();
        Set<String> terms = terms(question);
        if (terms.isEmpty()) return List.of();
        var matches = new ArrayList<Match>();
        for (var row : db.list("""
            SELECT l.id AS lesson_id,l.title,d.id AS deck_id,d.name,d.pages
            FROM lessons l JOIN decks d ON d.id=l.deck_id AND d.section_id=l.section_id
            WHERE l.section_id=? AND l.state<>'planned' ORDER BY l.held_on DESC,l.id LIMIT 50
            """,section)) {
            for (int page=1; page<=((Number) row.get("pages")).intValue(); page++) {
                var path = decks.pageText(string(row,"deck_id"),page);
                try {
                    if (Files.isRegularFile(path)) {
                        var source = new Source(string(row,"name"),string(row,"title"),page,
                            "/api/live/"+string(row,"lesson_id")+"/slide/"+page);
                        add(matches,terms,source,Files.readString(path));
                    }
                } catch (IOException ignored) {}
            }
        }
        for (var row : db.list("""
            SELECT r.title,r.chapter,r.media_id,m.filename FROM resources r
            JOIN media m ON m.id=r.media_id WHERE r.section_id=? ORDER BY r.chapter,r.title,r.id LIMIT 50
            """,section)) {
            try {
                String media = string(row,"media_id");
                for (var page : AiMaterialText.read(files.materialPath(media),string(row,"filename"))) {
                    var source = new Source(string(row,"title")+" · "+string(row,"filename"),string(row,"chapter"),
                        page.number(),"/api/files/"+media+"?section="+section);
                    add(matches,terms,source,page.text());
                }
            } catch (IOException | RuntimeException ex) {
                org.slf4j.LoggerFactory.getLogger(AiMaterialSearch.class).debug("课程附件无法提取文字");
            }
        }
        return matches.stream().sorted(Comparator.comparingInt(Match::score).reversed()).limit(6).toList();
    }

    private static void add(List<Match> result, Set<String> terms, Source source, String text) {
        int length = Math.min(text.length(),100000);
        if (text.isBlank()) return;
        String heading = (source.title()+" "+source.chapter()).toLowerCase(Locale.ROOT);
        for (int start=0; start<length; start+=1000) {
            String chunk = text.substring(start,Math.min(length,start+1150)).strip();
            if (chunk.isEmpty()) continue;
            String lower = chunk.toLowerCase(Locale.ROOT);
            int score = 0;
            for (String term : terms) {
                if (lower.contains(term)) score += 3;
                if (heading.contains(term)) score += 1;
            }
            if (score>=3) result.add(new Match(source,chunk,score));
        }
    }

    private static Set<String> terms(String question) {
        var terms = new HashSet<String>();
        var words = WORDS.matcher(question.toLowerCase(Locale.ROOT));
        while (words.find() && terms.size()<120) {
            String word = words.group();
            if (Character.UnicodeScript.of(word.codePointAt(0)) == Character.UnicodeScript.HAN) {
                for (int i=0;i<word.length()-1 && terms.size()<120;i++) terms.add(word.substring(i,i+2));
            } else terms.add(word);
        }
        terms.removeAll(Set.of("什么","怎么","如何","一下","请问","这个","那个","帮我","解释","the","what","how","can"));
        return terms;
    }
}
